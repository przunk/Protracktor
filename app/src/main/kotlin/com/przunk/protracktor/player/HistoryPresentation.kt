// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

/** History supplies presentation only; catalogue ordering and playback references stay untouched. */
data class HistoryPresentation(val title: String, val listened: Boolean, val lengthMs: Long = 0)

internal object LearnedTitles {
    /**
     * [track] with the title History learnt for it, and the length (B77) where the row has none: a
     * catalogue row knows no length until its tune has been played.
     */
    fun display(track: TrackRef, titles: Map<String, String>, lengths: Map<String, Long> = emptyMap()): TrackRef {
        val length = lengths[track.id]?.takeIf { it > 0 && track.lengthMs <= 0 }
        val title = titles[track.id]?.trim()?.takeIf { it.isNotEmpty() }
        if (title == null && length == null) return track
        return track.copy(title = title ?: track.title, fileName = track.fileNameOrTitle, lengthMs = length ?: track.lengthMs)
    }

    /**
     * [track]'s place with its file's name, for a row that has to say it ([TrackRowText.needFileName]).
     * **The name in front**: it is what tells the row apart or why it was found, and after a place such as
     * "Modland/Protracker/Barry Leitch" a phone's width cut it off.
     */
    fun sourceLine(track: TrackRef): String {
        val file = track.fileNameOrTitle
        if (track.title == file) return track.subtitle
        val place = track.subtitle.trimEnd('/').let { if (it == file) "" else it.removeSuffix("/$file") }
        return if (place.isBlank()) file else "$file \u00b7 $place"
    }
}
