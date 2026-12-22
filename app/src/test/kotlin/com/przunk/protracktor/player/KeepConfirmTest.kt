// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** B71 and B78: the floating heart arms on the first tap and acts on the second, adding or removing. */
class KeepConfirmTest {
    private val heart = PlaylistHeart(PlaylistHeart.Request("song", 7), TrackRef("song", "Song"), "My list", false, false)
    private fun tap(armed: KeepConfirm?, heart: PlaylistHeart?, now: Long) = KeepConfirm.tap(armed, heart, now, 3_000)
    private fun armed() = requireNotNull(tap(null, heart, 100).armed)

    @Test fun `the first tap saves nothing, the second saves what was armed and disarms`() {
        val first = tap(null, heart, 100)
        assertNull(first.change)
        val second = tap(first.armed, heart, 2_000)
        assertEquals(PlaylistHeart.Change(heart.request, remove = false), second.change)
        assertNull(second.armed)
        assertNull(tap(second.armed, heart, 2_001).change) // a third tap starts over
    }

    @Test fun `it lapses, and a late tap arms again instead of saving`() {
        assertTrue(armed().holds(heart, 3_099))
        assertFalse(armed().holds(heart, 3_100))
        val late = tap(armed(), heart, 3_100)
        assertNull(late.change)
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
            assertNull("$other", tap.change)
            assertTrue("$other", tap.armed!!.holds(other, 201))
        }
    }

    @Test fun `nothing to keep, or a save under way, takes no tap`() {
        for (none in listOf(null, heart.copy(saving = true))) {
            assertFalse(armed().holds(none, 200))
            assertEquals(KeepConfirm.Tap(null, null), tap(armed(), none, 200))
        }
    }

    @Test fun `a tune on the playlist is removed, and asks the same way`() {
        val member = heart.copy(member = true)
        val first = tap(null, member, 100)
        assertNull(first.change)
        assertEquals(PlaylistHeart.Change(member.request, remove = true), tap(first.armed, member, 200).change)
    }

    private val member = heart.copy(member = true)
    private fun KeepArm.tapAt(now: Long, heart: PlaylistHeart) = tap(heart, now, 3_000)

    @Test fun `quick taps after adding never remove, however many there are`() {
        val arm = KeepArm()
        assertNull(arm.tapAt(0, heart))
        assertEquals(PlaylistHeart.Change(heart.request, remove = false), arm.tapAt(300, heart))
        // On the playlist from here on: every one of these would arm or confirm a removal.
        var now = 300L
        repeat(20) { now += 1_900; assertNull("tap $it", arm.tapAt(now, member)); assertNull(arm.armed) }
        assertNotNull(arm.done)
        // Two seconds without a tap, and the count starts from nothing.
        now += KeepArm.QUIET_MILLIS
        assertNull(arm.tapAt(now, member))
        assertNull(arm.done)
        assertEquals(PlaylistHeart.Change(heart.request, remove = true), arm.tapAt(now + 300, member))
    }

    @Test fun `the pause outlasts the tune, so the next one is not touched either`() {
        val arm = KeepArm()
        arm.tapAt(0, member); arm.tapAt(300, member)
        val next = member.copy(request = PlaylistHeart.Request("next", 7))
        assertNull(arm.tapAt(600, next)); assertNull(arm.tapAt(900, next))
        assertNull(arm.armed)
        assertEquals("what was removed, not what plays now", member, arm.done!!.heart)
    }

    @Test fun `a change that was not written ends the pause at once`() {
        val arm = KeepArm()
        arm.tapAt(0, heart); arm.tapAt(300, heart)
        arm.settle()
        assertNull(arm.tapAt(400, member))
        assertNotNull(arm.armed)
    }
}
