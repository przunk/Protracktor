// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

/** How long the dock says a notice instead of the tune (B79). 4 and 8 s were tried on the phone: too long. */
internal object NoticeTime {
    const val SHORT_MILLIS = 3_000L
    const val LONG_MILLIS = 5_000L

    /** More than this is not read in [SHORT_MILLIS]. */
    const val LONG_TEXT = 70

    /**
     * A screen that changes this soon after the notice came belongs to the same press -- "nothing to
     * send", said while More closes -- and does not end it.
     */
    const val SETTLE_MILLIS = 700L

    /** Longer where there is something to press, to put right, or simply to read. */
    fun millis(message: Message): Long =
        if (message.actionLabel != null || message.failure || message.text.length > LONG_TEXT) LONG_MILLIS else SHORT_MILLIS
}
