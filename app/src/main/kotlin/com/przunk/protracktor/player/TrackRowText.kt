// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.net.Catalogue

/**
 * The line under a title in a list of tunes (B76): author, format, and the archive or folder it is
 * from -- `Macros · PT3 · Modland`.
 *
 * **One function for the queue, the playlist and Random**, because the three were written apart and
 * said three different things about one tune: the queue named the archive, the playlist did not, and
 * the author came out differently again. Browse's rows keep their path: there the folder is what is
 * being browsed. The whole path is still in each row's information.
 */
internal object TrackRowText {

    /**
     * One line per track. Rows that would look the same say which file they are, and rows whose files
     * have one name too say the whole place. The same file listed twice is left alone: it is the same.
     *
     * [fileNames] adds the file's name wherever it differs from the title (Random, whose titles are
     * often what a tune calls itself), and [tunes] words the count of a file holding several.
     */
    fun lines(tracks: List<TrackRef>, fileNames: Boolean = false, tunes: (Int) -> String = { "" }): List<String> {
        val short = tracks.map(::short)
        val alike = tracks.indices.groupBy { tracks[it].title to short[it] }
            .filterValues { rows -> rows.distinctBy { tracks[it].id }.size > 1 }
        val named = alike.values.flatten().toSet()
        val sameFile = alike.values.flatMap { rows ->
            rows.groupBy { tracks[it].fileNameOrTitle }.values
                .filter { same -> same.distinctBy { tracks[it].id }.size > 1 }.flatten()
        }.toSet()
        return tracks.mapIndexed { i, track ->
            val count = if (track.subsongs > 1) tunes(track.subsongs) else ""
            val file = track.fileNameOrTitle.takeIf { fileNames && it != track.title }.orEmpty()
            when (i) {
                in sameFile -> join(track.displayAuthor, track.subtitle.trimEnd('/') + "/" + track.fileNameOrTitle, count)
                in named -> join(short[i], count, track.fileNameOrTitle)
                else -> join(short[i], count, file)
            }
        }
    }

    private fun short(track: TrackRef): String =
        join(track.displayAuthor, SupportedFormats.labelFor(track.fileNameOrTitle), place(track))

    /** "AMP", not "AMP (Amiga Music Preservation)"; for a file of one's own, the folder it is in. */
    private fun place(track: TrackRef): String =
        Catalogue.owning(track.id)?.displayName?.substringBefore(" (")
            ?: track.subtitle.trimEnd('/').substringAfterLast('/')

    private fun join(vararg parts: String) =
        parts.map(String::trim).filter(String::isNotEmpty).distinctBy(String::lowercase).joinToString(" \u00b7 ")
}
