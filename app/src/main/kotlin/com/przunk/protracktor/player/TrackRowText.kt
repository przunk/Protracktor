// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.data.SearchTerms
import com.przunk.protracktor.net.Catalogue

/**
 * The line under a title in a list of tunes (B76): author, format, and the archive or folder it is
 * from -- `Macros · PT3 · Modland`.
 *
 * **One function for the queue, the playlist and Random**, because the three were written apart and
 * said three different things about one tune: the queue named the archive, the playlist did not, and
 * the author came out differently again. History is a mixed list too, and says the same after when a tune
 * was played ([history]); each of its rows used to repeat what the list it was played from had said.
 * Browse's rows keep their path: there the folder is what is being browsed.
 *
 * **No list names the file of a tune whose title is known** (B83), unless the row says too little
 * without it. Now Playing and each row's information name the file and its whole path.
 */
internal object TrackRowText {

    /**
     * One line per track. Rows that would look the same say which file they are, and rows whose files
     * have one name too say the whole place. The same file listed twice is left alone: it is the same.
     * The file's name comes first, or it is the part a phone's width cuts off.
     *
     * A row that [query] found by its file's name alone names the file too, as in Browse ([needFileName]).
     * [tunes] words the count of a file holding several.
     */
    fun lines(tracks: List<TrackRef>, query: String = "", tunes: (Int) -> String = { "" }): List<String> {
        val short = tracks.map(::short)
        val alike = tracks.indices.groupBy { tracks[it].title to short[it] }
            .filterValues { rows -> rows.distinctBy { tracks[it].id }.size > 1 }
        val words = SearchTerms.of(query)
        val named = (alike.values.flatten() + tracks.indices.filter { foundByFile(words, tracks[it], short[it]) }).toSet()
        val sameFile = alike.values.flatMap { rows ->
            rows.groupBy { tracks[it].fileNameOrTitle }.values
                .filter { same -> same.distinctBy { tracks[it].id }.size > 1 }.flatten()
        }.toSet()
        return tracks.mapIndexed { i, track ->
            val count = if (track.subsongs > 1) tunes(track.subsongs) else ""
            when (i) {
                in sameFile -> join(track.displayAuthor, track.subtitle.trimEnd('/') + "/" + track.fileNameOrTitle, count)
                in named -> join(track.fileNameOrTitle, short[i], count)
                else -> join(short[i], count)
            }
        }
    }

    /** History's rows: [played] says when, briefly, and the rest is what every mixed list says. */
    fun history(tracks: List<TrackRef>, query: String, tunes: (Int) -> String, played: (TrackRef) -> String): List<String> =
        lines(tracks, query, tunes).mapIndexed { i, line -> join(played(tracks[i]), line) }

    /**
     * The rows of Browse and Search, as [shown], that have to name their file before the
     * place: those that would look the same as another tune's, and those [query] found by the file's
     * name alone. A result with nothing of what was typed in it reads as a mistake.
     *
     * The title is compared with the file's name first: for most rows they are one, and this is asked
     * again at every letter typed.
     */
    fun needFileName(shown: List<TrackRef>, query: String = ""): Set<String> {
        val alike = shown.groupBy { it.title to it.subtitle }.values
            .filter { rows -> rows.distinctBy { it.id }.size > 1 }.flatten()
        val words = SearchTerms.of(query)
        return (alike + shown.filter { foundByFile(words, it, it.subtitle) }).mapTo(mutableSetOf()) { it.id }
    }

    /** Whether [words] need the file's name of [track] to be found on its row, whose second line is [line]. */
    private fun foundByFile(words: List<String>, track: TrackRef, line: String): Boolean {
        if (words.isEmpty() || track.title == track.fileNameOrTitle) return false
        val seen = SearchTerms.fold(track.title + "\n" + line)
        val missing = words.filterNot(seen::contains)
        return missing.isNotEmpty() && SearchTerms.fold(track.fileNameOrTitle).let { file -> missing.all(file::contains) }
    }

    private fun short(track: TrackRef): String =
        join(track.displayAuthor, SupportedFormats.labelFor(track.fileNameOrTitle), place(track))

    /**
     * "AMP", not "AMP (Amiga Music Preservation)"; for a file of one's own, the folder it is in. History
     * used to write when a tune was played in front of its folder, and a tune added from there kept it.
     */
    private fun place(track: TrackRef): String =
        Catalogue.owning(track.id)?.displayName?.substringBefore(" (")
            ?: track.subtitle.trimEnd('/').substringAfterLast('/').substringAfterLast(" \u00b7 ")

    private fun join(vararg parts: String) =
        parts.map(String::trim).filter(String::isNotEmpty).distinctBy(String::lowercase).joinToString(" \u00b7 ")
}
