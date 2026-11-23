// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.net

import java.io.File

/**
 * **The AMP modules to play with VBlank timing**, one path a line, written with its index (B70).
 *
 * ProTracker modules play with CIA timing unless told otherwise, and a module written for VBlank
 * then runs far too slowly -- Komeplipop under CIA lasts over 14 minutes, under VBlank about 6. The
 * file cannot say which it was written for; AMP measures and listens, and its map records the
 * answer. A handful of modules, so a small file beside the module numbers rather than a column on
 * every one of 177,000 rows (and no database migration for it). No file, or a path not in it, is CIA.
 */
internal class AmpVblank(private val file: File) {
    @Volatile private var cached: Pair<Long, Set<String>>? = null

    /** Writes the whole list; false when it could not be written. */
    fun write(paths: Collection<String>): Boolean {
        val text = paths.filter { '\n' !in it }.distinct().sorted().joinToString("") { "$it\n" }
        return AtomicFileWrite.write(file, text.toByteArray(Charsets.UTF_8)).also { cached = null }
    }

    fun has(path: String): Boolean = paths().contains(path)

    private fun paths(): Set<String> {
        if (!file.isFile) return emptySet()
        val stamp = file.lastModified() xor (file.length() shl 40)
        cached?.takeIf { it.first == stamp }?.let { return it.second }
        val read = runCatching { file.readLines(Charsets.UTF_8).filter { it.isNotEmpty() }.toHashSet() }
            .getOrDefault(emptySet())
        cached = stamp to read
        return read
    }
}
