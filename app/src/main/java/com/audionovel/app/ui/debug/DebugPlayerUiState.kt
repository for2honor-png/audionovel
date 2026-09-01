package com.audionovel.app.ui.debug

import com.audionovel.app.audio.PlaybackSpeeds
import com.audionovel.app.domain.model.GenerationStatus

/**
 * State for the temporary M4 debug player screen. **Removed in M5** when the real
 * Library / Player screens land.
 */
data class DebugPlayerUiState(
    val books: List<BookRow> = emptyList(),
    val apiKeySet: Boolean = false,
    val generating: Boolean = false,
    val generateError: String? = null,
    val player: PlayerSnapshot = PlayerSnapshot(),
)

data class BookRow(
    val id: Long,
    val title: String,
    val status: GenerationStatus,
    val durationMs: Long,
) {
    val playable: Boolean get() = status == GenerationStatus.DONE
}

/** A snapshot of the connected `MediaController`, refreshed on events and by polling. */
data class PlayerSnapshot(
    val hasContent: Boolean = false,
    val isPlaying: Boolean = false,
    val speed: Float = PlaybackSpeeds.DEFAULT,
    val chapterTitle: String = "",
    val bookTitle: String = "",
    val chapterIndex: Int = 0,
    val chapterCount: Int = 0,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
)
