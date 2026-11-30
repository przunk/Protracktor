// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** B71: Keep on the floating panel arms on the first tap and saves on the second. */
class KeepConfirmTest {
    private val heart = PlaylistHeart(PlaylistHeart.Request("song", 7), TrackRef("song", "Song"), "My list", false, false)
    private fun tap(armed: KeepConfirm?, heart: PlaylistHeart?, now: Long) = KeepConfirm.tap(armed, heart, now, 3_000)
    private fun armed() = requireNotNull(tap(null, heart, 100).armed)

    @Test fun `the first tap saves nothing, the second saves what was armed and disarms`() {
        val first = tap(null, heart, 100)
        assertNull(first.save)
        val second = tap(first.armed, heart, 2_000)
        assertEquals(heart.request, second.save)
        assertNull(second.armed)
        assertNull(tap(second.armed, heart, 2_001).save) // a third tap starts over
    }

    @Test fun `it lapses, and a late tap arms again instead of saving`() {
        assertTrue(armed().holds(heart, 3_099))
        assertFalse(armed().holds(heart, 3_100))
        val late = tap(armed(), heart, 3_100)
        assertNull(late.save)
        assertNotNull(late.armed)
        assertTrue(late.armed!!.holds(heart, 6_099))
    }

    @Test fun `another tune, playlist or membership is never what was armed`() {
        for (other in listOf(
            heart.copy(request = PlaylistHeart.Request("other", 7)),
            heart.copy(request = PlaylistHeart.Request("song", 8)),
            heart.copy(member = true),
        )) {
            assertFalse(armed().holds(other, 200))
            val tap = tap(armed(), other, 200)
            assertNull("$other", tap.save)
            assertTrue("$other", tap.armed!!.holds(other, 201))
        }
    }

    @Test fun `nothing to keep, or a save under way, takes no tap`() {
        for (none in listOf(null, heart.copy(saving = true))) {
            assertFalse(armed().holds(none, 200))
            assertEquals(KeepConfirm.Tap(null, null), tap(armed(), none, 200))
        }
    }

    @Test fun `a tune already on the playlist asks too, its save writes earlier edits`() {
        val member = heart.copy(member = true)
        val first = tap(null, member, 100)
        assertNull(first.save)
        assertEquals(member.request, tap(first.armed, member, 200).save)
    }
}
