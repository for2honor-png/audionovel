package com.audionovel.app.audio

/**
 * Where in a book's playlist to resume. [mediaItemIndex] is the position in the
 * ordered list of chapter `MediaItem`s; [positionMs] is the offset into that item.
 */
data class ResumeTarget(
    val mediaItemIndex: Int,
    val positionMs: Long,
)

/**
 * Turns a saved `progress` row into a [ResumeTarget] against the playlist that is
 * actually about to load. Framework-free (primitives in, no `PlaybackProgress`
 * import) so it unit-tests on the JVM.
 *
 * Falls back to the start of the book when there is no saved progress, or when the
 * saved chapter is no longer in the playlist (it was deleted or re-generated).
 */
object ResumeResolver {

    fun resolve(
        chapterIds: List<Long>,
        savedChapterId: Long?,
        savedPositionMs: Long,
    ): ResumeTarget {
        if (savedChapterId == null) return ResumeTarget(0, 0)
        val index = chapterIds.indexOf(savedChapterId)
        if (index < 0) return ResumeTarget(0, 0)
        return ResumeTarget(index, savedPositionMs.coerceAtLeast(0))
    }
}
