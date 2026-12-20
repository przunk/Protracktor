// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.net.Catalogue

/**
 * The line under a title in the queue (B76): author, format, and the archive or folder it is from.
 *
 * The whole path stood here and was cut at the edge of the screen, before the part that differs. It is
 * still in the row's information.
 */
internal object QueueRowText {

    /**
     * One line per track. Rows that would look the same say which file they are, and rows whose files
     * have one name too say the whole place. The same file queued twice is left alone: it is the same.
     */
    fun lines(tracks: List<TrackRef>): List<String> {
        val short = tracks.map(::short)
        val alike = tracks.indices.groupBy { tracks[it].title to short[it] }
            .filterValues { rows -> rows.distinctBy { tracks[it].id }.size > 1 }
        val named = alike.values.flatten().toSet()
        val sameFile = alike.values.flatMap { rows ->
            rows.groupBy { tracks[it].fileNameOrTitle }.values
                .filter { same -> same.distinctBy { tracks[it].id }.size > 1 }.flatten()
        }.toSet()
        return tracks.mapIndexed { i, track ->
            when (i) {
                in sameFile -> join(track.displayAuthor, track.subtitle.trimEnd('/') + "/" + track.fileNameOrTitle)
                in named -> join(short[i], track.fileNameOrTitle)
                else -> short[i]
            }
        }
    }

    private fun short(track: TrackRef): String =
        join(track.displayAuthor, SupportedFormats.labelFor(track.fileNameOrTitle), place(track))

    /** "AMP", not "AMP (Amiga Music Preservation)"; for a file of one's own, the folder it is in. */
    private fun place(track: TrackRef): String =
        Catalogue.known.firstOrNull { it.pathFrom(track.id) != null }?.displayName?.substringBefore(" (")
            ?: track.subtitle.trimEnd('/').substringAfterLast('/')

    private fun join(vararg parts: String) =
        parts.map(String::trim).filter(String::isNotEmpty).distinctBy(String::lowercase).joinToString(" \u00b7 ")
}
