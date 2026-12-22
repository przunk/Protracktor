// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * **The floating heart in two steps** (B71, 2026-11-30): the first tap arms it, the second confirms.
 * The panel floats over other apps, where a stray tap is easy, and either heart writes the playlist
 * with every earlier unsaved edit. Removing asks the same way as adding (B78); holding was declined
 * for one tune. What is armed is one tune for one playlist: anything else on the panel is not what
 * was asked.
 */
internal data class KeepConfirm(
    private val request: PlaylistHeart.Request,
    private val member: Boolean,
    private val until: Long,
) {
    /** Whether a tap now would do exactly what was armed. */
    fun holds(heart: PlaylistHeart?, now: Long): Boolean =
        heart != null && !heart.saving && heart.request == request && heart.member == member && now < until

    /** What a tap does: [armed] is the state after it, [change] what it does, if it was the second. */
    data class Tap(val armed: KeepConfirm?, val change: PlaylistHeart.Change?)

    companion object {
        /** Long enough to read two words and tap; with touch exploration a tap takes far longer. */
        const val WINDOW_MILLIS = 3_000L
        const val TOUCH_EXPLORATION_WINDOW_MILLIS = 10_000L

        fun tap(armed: KeepConfirm?, heart: PlaylistHeart?, now: Long, windowMillis: Long): Tap = when {
            heart == null || heart.saving -> Tap(null, null)
            armed?.holds(heart, now) == true -> Tap(null, heart.change)
            else -> Tap(KeepConfirm(heart.request, heart.member, now + windowMillis), null)
        }
    }
}

/**
 * What Keep is armed for, held outside the panel's drawing so that a drag or a hide takes it back at
 * once: a tap can follow before the panel is drawn again.
 */
internal class KeepArm {
    var armed: KeepConfirm? by mutableStateOf(null)
        private set

    /** What was just done, while taps are ignored. Null the rest of the time. */
    var done: Done? by mutableStateOf(null)
        private set

    /** [heart] is as it was before: on the playlist means it was removed. */
    data class Done(val heart: PlaylistHeart, val until: Long)

    /** @return what to do now, if this was the second tap. */
    fun tap(heart: PlaylistHeart?, now: Long, windowMillis: Long): PlaylistHeart.Change? {
        done?.takeIf { now < it.until }?.let { done = it.copy(until = now + QUIET_MILLIS); return null }
        done = null
        val tap = KeepConfirm.tap(armed, heart, now, windowMillis)
        armed = tap.armed
        if (heart != null && tap.change != null) done = Done(heart, now + QUIET_MILLIS)
        return tap.change
    }

    fun disarm() { armed = null }

    /** The pause is over, or nothing was written after all. */
    fun settle() { done = null }

    companion object {
        /**
         * How long after the last tap the heart listens again (B78). Without it four quick taps, made
         * without looking, would add a tune and then take it off.
         */
        const val QUIET_MILLIS = 2_000L
    }
}
