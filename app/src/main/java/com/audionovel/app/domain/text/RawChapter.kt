package com.audionovel.app.domain.text

/**
 * A chapter as it comes out of chapterisation or the EPUB parser: a title and a
 * body of cleaned prose, not yet chunked. The chunker turns each of these into a
 * [com.audionovel.app.domain.model.Chapter].
 */
data class RawChapter(
    val index: Int,
    val title: String,
    val body: String,
)
