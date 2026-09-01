package com.audionovel.app.ui.debug

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.audionovel.app.audio.PlaybackCommands
import com.audionovel.app.audio.PlaybackSpeeds
import com.audionovel.app.data.repository.GenerationRepository
import com.audionovel.app.data.repository.LibraryRepository
import com.audionovel.app.data.repository.SettingsRepository
import com.audionovel.app.debug.SampleBookFactory
import com.audionovel.app.domain.model.Book
import com.audionovel.app.domain.model.SourceType
import com.audionovel.app.domain.model.TtsConfig
import com.audionovel.app.domain.text.TextImporter
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Drives the temporary M4 debug player screen. Holds a [MediaController] bound to
 * [PlayerService] and exposes book + player state. **Removed in M5.**
 *
 * The two "add content" paths are deliberately independent: [addToneSample] is
 * fully offline; [generateFromText] is the only method here that touches the
 * network.
 */
@HiltViewModel
class DebugPlayerViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val libraryRepository: LibraryRepository,
    private val generationRepository: GenerationRepository,
    private val settingsRepository: SettingsRepository,
    private val sampleBookFactory: SampleBookFactory,
    private val ttsConfig: TtsConfig,
) : ViewModel() {

    private val importer = TextImporter.create()

    private val local = MutableStateFlow(LocalState(apiKeySet = settingsRepository.getApiKey() != null))

    val uiState: StateFlow<DebugPlayerUiState> =
        combine(libraryRepository.observeBooks(), local) { books, s ->
            DebugPlayerUiState(
                books = books.map { BookRow(it.id, it.title, it.status, it.totalDurationMs) },
                apiKeySet = s.apiKeySet,
                generating = s.generating,
                generateError = s.generateError,
                player = s.player,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DebugPlayerUiState())

    private var controller: MediaController? = null
    private val controllerFuture: ListenableFuture<MediaController> =
        MediaController.Builder(
            context,
            SessionToken(context, ComponentName(context, PLAYER_SERVICE_CLASS)),
        ).buildAsync()

    private val playerEvents = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = pushPlayerState()
    }

    init {
        controllerFuture.addListener(
            {
                controller = controllerFuture.get().also {
                    it.addListener(playerEvents)
                    pushPlayerState()
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    override fun onCleared() {
        MediaController.releaseFuture(controllerFuture)
        controller = null
    }

    // --- content ------------------------------------------------------

    fun addToneSample() = viewModelScope.launch {
        local.update { it.copy(generateError = null) }
        runCatching { sampleBookFactory.create() }
            .onFailure { e -> local.update { it.copy(generateError = "Sample failed: ${e.message}") } }
    }

    fun saveApiKey(key: String) {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return
        settingsRepository.setApiKey(trimmed)
        local.update { it.copy(apiKeySet = true) }
    }

    /** The only network path in M4: import → persist → generate via Gemini. */
    fun generateFromText(raw: String) = viewModelScope.launch {
        if (raw.isBlank()) return@launch
        if (settingsRepository.getApiKey() == null) {
            local.update { it.copy(generateError = "Enter an API key first") }
            return@launch
        }
        local.update { it.copy(generating = true, generateError = null) }
        runCatching {
            val imported = importer.importText(raw)
            require(imported.chapters.isNotEmpty()) { "no chapters detected in the pasted text" }
            val book = Book(
                title = "Pasted — ${imported.wordCount} words",
                voice = ttsConfig.voice,
                stylePrompt = ttsConfig.stylePrompt,
                model = ttsConfig.model,
                sourceType = SourceType.PASTE,
                language = imported.detectedLanguage,
            )
            val bookId = libraryRepository.createBook(book, imported.chapters)
            generationRepository.generateBook(bookId)
        }.onSuccess { outcome ->
            local.update {
                it.copy(
                    generateError = if (outcome.complete) null
                    else "generated with ${outcome.failedChunks} failed chunk(s)",
                )
            }
        }.onFailure { e ->
            local.update { it.copy(generateError = e.message ?: e.javaClass.simpleName) }
        }
        local.update { it.copy(generating = false) }
    }

    // --- transport ------------------------------------------------------

    fun playBook(bookId: Long) = controller?.sendCustomCommand(
        SessionCommand(PlaybackCommands.PLAY_BOOK, Bundle.EMPTY),
        Bundle().apply { putLong(PlaybackCommands.ARG_BOOK_ID, bookId) },
    )

    fun playPause() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun seekBack() = controller?.seekBack() ?: Unit
    fun seekForward() = controller?.seekForward() ?: Unit
    fun seekTo(positionMs: Long) = controller?.seekTo(positionMs) ?: Unit
    fun nextChapter() = controller?.seekToNextMediaItem() ?: Unit
    fun prevChapter() = controller?.seekToPreviousMediaItem() ?: Unit

    fun setSpeed(speed: Float) {
        controller?.setPlaybackSpeed(PlaybackSpeeds.clamp(speed))
        pushPlayerState()
    }

    fun setSleepTimer(minutes: Int) = controller?.sendCustomCommand(
        SessionCommand(PlaybackCommands.SET_SLEEP_TIMER, Bundle.EMPTY),
        Bundle().apply { putInt(PlaybackCommands.ARG_SLEEP_MINUTES, minutes) },
    )

    /** Called by the screen ~2×/s so the scrubber tracks playback between events. */
    fun tick() = pushPlayerState()

    private fun pushPlayerState() {
        val c = controller ?: return
        local.update {
            it.copy(
                player = PlayerSnapshot(
                    hasContent = c.mediaItemCount > 0,
                    isPlaying = c.isPlaying,
                    speed = c.playbackParameters.speed,
                    chapterTitle = c.mediaMetadata.title?.toString().orEmpty(),
                    bookTitle = c.mediaMetadata.artist?.toString().orEmpty(),
                    chapterIndex = c.currentMediaItemIndex,
                    chapterCount = c.mediaItemCount,
                    positionMs = c.currentPosition.coerceAtLeast(0L),
                    durationMs = c.duration.let { d -> if (d == C.TIME_UNSET) 0L else d },
                ),
            )
        }
    }

    private data class LocalState(
        val apiKeySet: Boolean = false,
        val generating: Boolean = false,
        val generateError: String? = null,
        val player: PlayerSnapshot = PlayerSnapshot(),
    )

    private companion object {
        // Referenced by name so this ViewModel needs no media3 @UnstableApi opt-in.
        const val PLAYER_SERVICE_CLASS = "com.audionovel.app.audio.PlayerService"
    }
}
