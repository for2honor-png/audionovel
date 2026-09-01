package com.audionovel.app.audio

/**
 * The custom `SessionCommand` actions the debug screen sends to [PlayerService] and
 * the `Bundle` keys their arguments travel under. Registered in the session's
 * `onConnect` so a connected `MediaController` is allowed to send them.
 */
object PlaybackCommands {

    /** Load a book's chapters and start playback from its saved position. Arg: [ARG_BOOK_ID]. */
    const val PLAY_BOOK = "com.audionovel.app.PLAY_BOOK"

    /** Flush the current position to `progress` immediately. No args. */
    const val SAVE_NOW = "com.audionovel.app.SAVE_NOW"

    /** Auto-pause after N minutes. Arg: [ARG_SLEEP_MINUTES] (0 or negative cancels). */
    const val SET_SLEEP_TIMER = "com.audionovel.app.SET_SLEEP_TIMER"

    const val ARG_BOOK_ID = "bookId"
    const val ARG_SLEEP_MINUTES = "minutes"

    val ALL: List<String> = listOf(PLAY_BOOK, SAVE_NOW, SET_SLEEP_TIMER)
}
