package com.audionovel.app.domain.text

import com.audionovel.app.domain.model.Chapter

/**
 * The output of the text pipeline: cleaned, chapterised, chunked text plus the
 * numbers the Import screen shows before generation (chapter count, word count).
 *
 * [detectedLanguage] is a coarse hint (`"ar"` / `"en"`) from a script check, for
 * display only.
 */
data class ImportResult(
    val sourceType: com.audionovel.app.domain.model.SourceType,
    val detectedLanguage: String,
    val chapters: List<Chapter>,
    val wordCount: Int,
) {
    val chapterCount: Int get() = chapters.size
}
