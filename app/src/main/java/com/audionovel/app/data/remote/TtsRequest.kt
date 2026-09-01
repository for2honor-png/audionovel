package com.audionovel.app.data.remote

/**
 * Everything the client needs to synthesize one chunk. All four values are chosen per
 * book and frozen on its `books` row (M3); the client never supplies a default or a
 * literal for any of them, so a book's narration can't drift between chunks.
 */
data class TtsRequest(
    val text: String,
    val voice: String,
    val stylePrompt: String,
    val model: String,
)
