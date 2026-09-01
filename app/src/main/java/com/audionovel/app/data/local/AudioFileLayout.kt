package com.audionovel.app.data.local

import java.io.File
import java.util.Locale

/**
 * Every on-device audio path lives here. Rooted at `filesDir/books/` (internal
 * storage — no runtime permissions). One directory per book:
 *
 * ```
 * <root>/<bookId>/ch00_chunk00.pcm   temp PCM per chunk (deleted after the chapter muxes)
 * <root>/<bookId>/chapter_00.m4a     the encoded chapter, kept
 * ```
 *
 * Pure `java.io.File` so the repositories that use it unit-test on the JVM with a
 * temp dir; Hilt supplies the real `File(context.filesDir, "books")` root.
 */
class AudioFileLayout(private val root: File) {

    fun bookDir(bookId: Long): File = File(root, bookId.toString()).apply { mkdirs() }

    fun chunkPcm(bookId: Long, chapterIndex: Int, chunkIndex: Int): File =
        File(bookDir(bookId), fileName("ch%02d_chunk%02d.pcm", chapterIndex, chunkIndex))

    fun chapterM4a(bookId: Long, chapterIndex: Int): File =
        File(bookDir(bookId), fileName("chapter_%02d.m4a", chapterIndex))

    /** Remove a book's whole directory — call alongside deleting its rows. */
    fun deleteBook(bookId: Long) {
        File(root, bookId.toString()).deleteRecursively()
    }

    /** Bytes on disk for one book. */
    fun bookBytes(bookId: Long): Long = sizeUnder(File(root, bookId.toString()))

    /** Bytes on disk across every book — the Settings "storage used" figure. */
    fun totalBytes(): Long = sizeUnder(root)

    private fun sizeUnder(dir: File): Long =
        if (!dir.exists()) {
            0L
        } else {
            dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
        }

    private fun fileName(format: String, vararg args: Any): String =
        String.format(Locale.ROOT, format, *args)
}
