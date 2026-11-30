// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * **Keep on the floating panel in two steps** (B71, 2026-11-30): the first tap arms it, the second
 * confirms. The panel floats over other apps, where a stray tap is easy, and a save writes the
 * playlist with every earlier unsaved edit -- also when the tune is already on it, so that tap asks
 * too. What is armed is one tune for one playlist: anything else on the panel is not what was asked.
 */
internal data class KeepConfirm(
    private val request: PlaylistHeart.Request,
    private val member: Boolean,
    private val until: Long,
) {
    /** Whether a tap now would save exactly what was armed. */
    fun holds(heart: PlaylistHeart?, now: Long): Boolean =
        heart != null && !heart.saving && heart.request == request && heart.member == member && now < until

    /** What a tap does: [armed] is the state after it, [save] what it saves, if it was the second. */
    data class Tap(val armed: KeepConfirm?, val save: PlaylistHeart.Request?)

    companion object {
        /** Long enough to read two words and tap; with touch exploration a tap takes far longer. */
        const val WINDOW_MILLIS = 3_000L
        const val TOUCH_EXPLORATION_WINDOW_MILLIS = 10_000L

        fun tap(armed: KeepConfirm?, heart: PlaylistHeart?, now: Long, windowMillis: Long): Tap = when {
            heart == null || heart.saving -> Tap(null, null)
            armed?.holds(heart, now) == true -> Tap(null, armed.request)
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

    /** @return what to save now, if this was the second tap. */
    fun tap(heart: PlaylistHeart?, now: Long, windowMillis: Long): PlaylistHeart.Request? =
        KeepConfirm.tap(armed, heart, now, windowMillis).also { armed = it.armed }.save

    fun disarm() { armed = null }
}
