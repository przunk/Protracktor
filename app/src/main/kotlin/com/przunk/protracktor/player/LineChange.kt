// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

/**
 * How the line under a title passes from one text to the next: what both begin with stays as it is, and
 * the rest of the old one gives way to the rest of the new (C156).
 *
 * Opening a file mostly adds to the line, the year for one. Its author and platform have been on the
 * screen since the press, and putting them out to bring them in again reads as a blink.
 */
internal object LineChange {
    const val DURATION_MILLIS = 400

    /** How much of what is new can be seen, 0 to 1, at [progress] of the change. */
    fun coming(progress: Float): Float = ((progress - .25f) / .75f).coerceIn(0f, 1f)

    /** How much of what goes can: it is faint before the new can be read, for two names in one place are a smudge. */
    fun leaving(progress: Float): Float = (1f - progress / .5f).coerceIn(0f, 1f)

    /** Between an author and a platform, and between the folders of a place. */
    private val SEPARATORS = listOf(" \u00b7 ", "/")

    /** How many characters of [to] stand as they stood in [from]: whole parts only, never half a name. */
    fun stays(from: String, to: String): Int {
        fun String.partEnds(at: Int) = at == length || SEPARATORS.any { startsWith(it, at) }
        var end = from.commonPrefixWith(to).length
        while (end > 0 && !(from.partEnds(end) && to.partEnds(end))) end--
        return end
    }
}
