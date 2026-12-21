// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

/**
 * How long a playlist lasts, as far as its rows know, for its header (B77).
 *
 * **A sum of what is known, with the rest counted, never estimated.** A tune nobody has timed is
 * left out and said to be left out -- "(5 without length)" -- because adding the length Settings
 * stops an endless tune at would make a figure that looks like a fact and is a guess.
 */
data class PlaylistTotal(val knownMs: Long, val untimed: Int) {
    /** Nothing to say when nothing is timed: "0 min" beside 42 tunes would be wrong, not empty. */
    val shown: Boolean get() = knownMs > 0

    /** Whole hours and minutes, the minutes rounded; under a minute, seconds instead. */
    val hours: Long get() = rounded / 60
    val minutes: Long get() = rounded % 60
    val seconds: Long get() = knownMs / 1000
    val underAMinute: Boolean get() = knownMs < 60_000
    private val rounded: Long get() = (knownMs + 30_000) / 60_000

    companion object {
        val NONE = PlaylistTotal(0, 0)

        fun of(tracks: List<TrackRef>): PlaylistTotal =
            PlaylistTotal(tracks.sumOf { it.lengthMs.coerceAtLeast(0) }, tracks.count { it.lengthMs <= 0 })
    }
}
