// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** B77: a playlist's length is the sum of what is known, with the rest counted, never guessed. */
class PlaylistTotalTest {
    private fun tune(ms: Long) = TrackRef("t$ms-${counter++}", "t", lengthMs = ms)
    private var counter = 0

    @Test fun `the known lengths are added and the unknown ones counted`() {
        val total = PlaylistTotal.of(listOf(tune(3_600_000), tune(1_380_000), tune(0), tune(0)))
        assertEquals(4_980_000L, total.knownMs)
        assertEquals(2, total.untimed)
        assertEquals(1L to 23L, total.hours to total.minutes)
        assertTrue(total.shown)
    }

    @Test fun `minutes are rounded, and under a minute is said in seconds`() {
        assertEquals(0L to 3L, PlaylistTotal.of(listOf(tune(209_000))).let { it.hours to it.minutes })
        assertEquals(0L to 4L, PlaylistTotal.of(listOf(tune(210_000))).let { it.hours to it.minutes })
        assertEquals(1L to 0L, PlaylistTotal.of(listOf(tune(3_570_000))).let { it.hours to it.minutes })
        PlaylistTotal.of(listOf(tune(45_000))).let { assertTrue(it.underAMinute); assertEquals(45L, it.seconds) }
    }

    @Test fun `nothing timed says nothing`() {
        val total = PlaylistTotal.of(listOf(tune(0), tune(0)))
        assertFalse(total.shown)
        assertEquals(2, total.untimed)
    }
}
