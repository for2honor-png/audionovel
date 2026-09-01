package com.audionovel.app.audio

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.audionovel.app.R
import com.audionovel.app.data.repository.LibraryRepository
import com.audionovel.app.data.repository.PlaybackRepository
import com.audionovel.app.domain.model.GenerationStatus
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * The offline audiobook player. One [ExoPlayer] behind a [MediaSession], hosted by a
 * `MediaSessionService` so playback (and its notification / lock-screen controls)
 * survive the Activity being destroyed.
 *
 * The service owns everything that must outlive the UI:
 * - **book loading** — a `PLAY_BOOK` custom command resolves the chapter `.m4a`
 *   files and metadata and seeks to the saved position ([ResumeResolver]);
 * - **position saving** — every 5 s while loaded, and on pause, chapter change,
 *   end of book, `onTaskRemoved` and `onDestroy` → `progress` (AT4);
 * - **sleep timer** — auto-pause after N minutes.
 *
 * Nothing here streams: URIs are `file://` paths under `filesDir`, wake mode is
 * `LOCAL`. See `docs/architecture.md` §6.
 */
@UnstableApi
@AndroidEntryPoint
class PlayerService : MediaSessionService() {

    @Inject
    lateinit var playbackRepository: PlaybackRepository

    @Inject
    lateinit var libraryRepository: LibraryRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaSession

    private var loaded: LoadedBook? = null
    private var saveJob: Job? = null
    private var sleepJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        player = PlayerFactory.build(this).apply { addListener(PlayerEvents()) }
        mediaSession = MediaSession.Builder(this, player)
            .setCallback(SessionCallback())
            .build()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelName(R.string.playback_channel_name)
                .build(),
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveBlocking()
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        saveBlocking()
        scope.cancel()
        mediaSession.release()
        player.release()
        super.onDestroy()
    }

    // --- custom commands ------------------------------------------------------

    private inner class SessionCallback : MediaSession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val base = super.onConnect(session, controller)
            val commands = base.availableSessionCommands.buildUpon()
            PlaybackCommands.ALL.forEach { commands.add(SessionCommand(it, Bundle.EMPTY)) }
            return MediaSession.ConnectionResult.accept(
                commands.build(),
                base.availablePlayerCommands,
            )
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                PlaybackCommands.PLAY_BOOK ->
                    launchLogged("loadBook") { loadBook(args.getLong(PlaybackCommands.ARG_BOOK_ID)) }
                PlaybackCommands.SAVE_NOW ->
                    launchLogged("saveNow") { saveNow() }
                PlaybackCommands.SET_SLEEP_TIMER ->
                    setSleepTimer(args.getInt(PlaybackCommands.ARG_SLEEP_MINUTES))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    // --- book loading ------------------------------------------------------

    private suspend fun loadBook(bookId: Long) {
        // Flush the previously loaded book before swapping the playlist.
        saveJob?.cancel()
        saveNow()

        val book = libraryRepository.getBook(bookId)
        if (book == null) {
            Log.w(TAG, "loadBook($bookId): no such book")
            return
        }
        val chapters = libraryRepository.getChapters(bookId)
            .filter { it.status == GenerationStatus.DONE && it.filePath != null }
        Log.d(TAG, "loadBook($bookId): ${chapters.size} playable chapter(s)")
        if (chapters.isEmpty()) return

        val items = chapters.map { chapter ->
            MediaItem.Builder()
                .setUri(Uri.fromFile(File(chapter.filePath!!)))
                .setMediaId("book:$bookId:ch:${chapter.index}")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(chapter.title)
                        .setArtist(book.title)
                        .setIsBrowsable(false)
                        .setIsPlayable(true)
                        .build(),
                )
                .build()
        }

        val chapterIds = chapters.map { it.id }
        loaded = LoadedBook(bookId, chapterIds)

        val progress = playbackRepository.getProgress(bookId)
        val target = ResumeResolver.resolve(
            chapterIds = chapterIds,
            savedChapterId = progress?.chapterId,
            savedPositionMs = progress?.positionMs ?: 0L,
        )

        player.setMediaItems(items, target.mediaItemIndex, target.positionMs)
        player.playWhenReady = true
        player.prepare()
        Log.d(TAG, "loadBook($bookId): playlist set, resume ${target.mediaItemIndex}/${target.positionMs}ms")

        startSaveLoop()
    }

    // --- position saving ------------------------------------------------------

    private fun startSaveLoop() {
        saveJob?.cancel()
        saveJob = scope.launch {
            while (isActive) {
                delay(POSITION_SAVE_INTERVAL_MS)
                saveNow()
            }
        }
    }

    private suspend fun saveNow() {
        val book = loaded ?: return
        val index = player.currentMediaItemIndex
        if (index !in book.chapterIds.indices) return
        // Best-effort: a failed write (e.g. the book was deleted while loaded) must
        // never crash playback.
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        try {
            playbackRepository.saveProgress(book.bookId, book.chapterIds[index], positionMs)
            Log.d(TAG, "saveNow: book ${book.bookId} ch ${book.chapterIds[index]} @ ${positionMs}ms")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "saveNow: dropping progress write for book ${book.bookId}", e)
        }
    }

    /** Synchronous flush for lifecycle callbacks (already on the main thread). */
    private fun saveBlocking() {
        val book = loaded ?: return
        val index = player.currentMediaItemIndex
        if (index !in book.chapterIds.indices) return
        val chapterId = book.chapterIds[index]
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        try {
            runBlocking {
                withTimeoutOrNull(SAVE_BLOCKING_TIMEOUT_MS) {
                    playbackRepository.saveProgress(book.bookId, chapterId, positionMs)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "saveBlocking: dropping progress write for book ${book.bookId}", e)
        }
    }

    private inner class PlayerEvents : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) scope.launch { saveNow() }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            scope.launch { saveNow() }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) scope.launch { saveNow() }
        }
    }

    // --- sleep timer ------------------------------------------------------

    private fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        sleepJob = null
        if (minutes <= 0) return
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            player.pause()
            saveNow()
        }
    }

    /** `scope.launch` that logs a failure instead of silently dropping it (a bare
     *  `SupervisorJob` scope swallows child exceptions). */
    private fun launchLogged(what: String, block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "$what failed", e)
            }
        }
    }

    private data class LoadedBook(val bookId: Long, val chapterIds: List<Long>)

    private companion object {
        const val TAG = "PlayerService"
        const val POSITION_SAVE_INTERVAL_MS = 5_000L
        const val SAVE_BLOCKING_TIMEOUT_MS = 1_000L
    }
}
