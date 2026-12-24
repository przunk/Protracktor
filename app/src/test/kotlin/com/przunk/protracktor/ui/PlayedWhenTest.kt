// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** B83: a row of History has room for a few letters about when. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "en-rUS")
class PlayedWhenTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int) =
        LocalDateTime.of(year, month, day, hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    /** Just after midnight, where "today" and "less than a day ago" part. */
    private val now = at(2026, 12, 24, 0, 30)
    private fun short(millis: Long) = PlayedWhen.short(context, millis, now).replace('\u202f', ' ')

    @Test fun `the hour today, a word for yesterday, then the day, and the year when it is another`() {
        assertEquals("12:05 AM", short(at(2026, 12, 24, 0, 5)))
        assertEquals("Yesterday", short(at(2026, 12, 23, 23, 50)))
        assertEquals("Yesterday", short(at(2026, 12, 23, 0, 10)))
        assertEquals("Dec 22", short(at(2026, 12, 22, 23, 59)))
        assertEquals("Jan 1", short(at(2026, 1, 1, 8, 0)))
        assertEquals("12/31/2025", short(at(2025, 12, 31, 8, 0)))
    }

    @Test @Config(qualifiers = "pl-rPL") fun `in Polish`() {
        assertEquals("Wczoraj", short(at(2026, 12, 23, 23, 50)))
        assertEquals("22 gru", short(at(2026, 12, 22, 23, 59)))
        assertTrue(short(at(2025, 12, 31, 8, 0)), short(at(2025, 12, 31, 8, 0)).endsWith("2025"))
    }

    @Test fun `in full on the row's information`() {
        val full = PlayedWhen.full(context, at(2026, 12, 23, 21, 14)).replace('\u202f', ' ')
        assertTrue(full, listOf("December 23, 2026", "9:14 PM").all { it in full })
    }
}
