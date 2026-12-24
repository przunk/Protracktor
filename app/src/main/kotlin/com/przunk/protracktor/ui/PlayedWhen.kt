// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import android.content.Context
import android.text.format.DateUtils
import com.przunk.protracktor.R
import java.time.Instant
import java.time.ZoneId

/** When a tune in History was played, in the user's language and clock format. */
internal object PlayedWhen {
    /**
     * For a row: `21:14` today, "yesterday", then `19 Dec`, and `12/19/2025` in another year.
     *
     * **As short as it can be**, because the rest of the line answers "which tune was that" and the full
     * date and time, which stood here first, left it five or six letters. Those are in [full], on the
     * row's information.
     */
    fun short(context: Context, millis: Long, now: Long = System.currentTimeMillis()): String {
        fun day(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
        val played = day(millis)
        val today = day(now)
        return DateUtils.formatDateTime(context, millis, when {
            played == today -> DateUtils.FORMAT_SHOW_TIME
            played == today.minusDays(1) -> return context.getString(R.string.history_yesterday)
            played.year == today.year -> DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR
            else -> DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_NUMERIC_DATE
        })
    }

    fun full(context: Context, millis: Long): String = DateUtils.formatDateTime(context, millis,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME)
}
