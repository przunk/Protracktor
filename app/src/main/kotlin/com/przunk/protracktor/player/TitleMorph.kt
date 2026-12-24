// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import kotlin.math.roundToInt

/**
 * The tunes whose real titles the app has only just read out of their files (B80), each with when.
 *
 * A list also changes a file name into a title when it is opened, as the titles already known reach its
 * rows a moment after them. That is nothing new being learned, and a whole screen would flicker; so a
 * title morphs only for the tunes named here. One when a tune is played, several when a list's files are
 * read without playing them (B85).
 */
data class JustLearned(val at: Map<String, Long>) {
    constructor(id: String, atMillis: Long = System.currentTimeMillis()) : this(mapOf(id to atMillis))

    fun covers(tune: String?, nowMillis: Long): Boolean = at[tune]?.let { nowMillis - it in 0..FRESH_MILLIS } == true

    companion object {
        /**
         * Browse hears of a title through History, a moment after the player does. No longer than that: a
         * folder left and opened again shows file names for a moment too, and would morph the tune once more.
         */
        const val FRESH_MILLIS = 3_000L

        /** [ids] as well as those of [before] that are still fresh, so that none stops another halfway. */
        fun adding(before: JustLearned?, ids: Collection<String>, nowMillis: Long = System.currentTimeMillis()): JustLearned? =
            if (ids.isEmpty()) before
            else JustLearned(before?.at.orEmpty().filterValues { nowMillis - it in 0..FRESH_MILLIS } + ids.associateWith { nowMillis })
    }
}

/**
 * How a file name turns into a title: its letters break into changing signs, and the title settles out of
 * them from left to right (B80). Pure: a [Frame] for a moment between 0 and 1.
 *
 * What has settled stands still, because everything before it is settled too: the signs are of different
 * widths, and one changing in front of a letter would push it about.
 */
internal object TitleMorph {
    const val DURATION_MILLIS = 1_000

    /** Each sign lives this long, some 20 a second: at every frame of the screen they would be a grey blur. */
    const val SIGN_MILLIS = 50

    /** Latin, and none of the very narrow or very wide, so the line keeps its length while it changes. */
    const val SIGNS = "0123456789ABCDEFHKNPRSTUXZ#$%&*+=<>?/"

    private const val BROKEN_BY = .22f
    private const val SETTLES_FROM = .22f
    private const val SETTLES_BY = .94f

    /** A title longer than a phone is wide settles as if it ended here: the rest is out of sight. */
    private const val SEEN = 32

    /** [text], of which the first [settled] characters are the title's own. */
    data class Frame(val text: String, val settled: Int)

    fun frame(from: String, to: String, progress: Float): Frame {
        if (progress >= 1f || from == to) return Frame(to, to.length)
        val at = progress.coerceAtLeast(0f)
        val settled = settled(to, at)
        val growth = ((at - BROKEN_BY) / (SETTLES_BY - BROKEN_BY)).coerceIn(0f, 1f)
        val length = maxOf(settled, (from.length + (to.length - from.length) * growth).roundToInt())
        val text = buildString(length) {
            append(to, 0, settled)
            for (i in settled until length) append(when {
                // The file name goes sign by sign, not all in one frame.
                unbroken(from, i, at) -> from[i]
                // The title's words show through before its letters do.
                at >= BROKEN_BY && to.getOrNull(i) == ' ' -> ' '
                else -> sign(i, at, from.hashCode())
            })
        }
        return Frame(text, settled)
    }

    /** How long ago the title's character [index] settled, 0 to 1 over a short while, for its colour. */
    fun rest(to: String, index: Int, progress: Float): Float =
        if (progress >= 1f) 1f else ((progress - settles(to, index)) / .15f).coerceIn(0f, 1f)

    /** Whether the file name's character [index] is still itself, and so in the title's own colour. */
    fun unbroken(from: String, index: Int, progress: Float): Boolean = index < from.length && progress < breaks(index, from.hashCode())

    private fun settled(to: String, at: Float): Int {
        var count = 0
        while (count < to.length && at >= settles(to, count)) count++
        // Never half of a character that takes two.
        return if (count in 1 until to.length && Character.isHighSurrogate(to[count - 1])) count - 1 else count
    }

    private fun settles(to: String, index: Int): Float {
        val last = minOf(to.length, SEEN) - 1
        return if (last <= 0) SETTLES_BY else SETTLES_FROM + (SETTLES_BY - SETTLES_FROM) * minOf(index, last) / last
    }

    /**
     * [name] stands for the file's: each breaks its own way. Ten rows of a list morph together (B85), and with
     * the same signs in every one of them the screen flickered in columns.
     */
    private fun breaks(index: Int, name: Int): Float = BROKEN_BY * (mix(index, name + 7) % 100) / 100f

    /** Every place changes on its own beat, or the whole line would blink at once. */
    private fun sign(index: Int, at: Float, name: Int): Char {
        val millis = (at * DURATION_MILLIS).toInt() + mix(index, name + 3) % SIGN_MILLIS
        return SIGNS[mix(index, name + 100 + millis / SIGN_MILLIS) % SIGNS.length]
    }

    /** Scattered, and the same each time, so that a moment can be drawn and tested. */
    private fun mix(a: Int, b: Int): Int {
        var h = a * 374_761_393 + b * 668_265_263
        h = (h xor (h ushr 13)) * 1_274_126_177
        return (h xor (h ushr 16)) and Int.MAX_VALUE
    }
}
