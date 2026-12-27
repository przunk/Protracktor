// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.data.CatalogueSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** B82: a tune from the queue is marked in the list it was put there from, and in no other. */
class QueuedFromListTest {
    private val tune = TrackRef("content://queued.test/a.mod", "A")
    private val modland = CatalogueSummary("modland", "Modland", 0, null)
    private val context = ActiveQueue(QueueSource.Playlist(1, "Evening"), PlayQueue(listOf(TrackRef("content://queued.test/b.mod", "B"))).startAt(0))

    private fun playing(list: QueueSource?): PlaybackSchedule {
        val waiting = PlaybackSchedule().enqueue(tune, list = list)
        assertNull("nothing is marked while it waits", waiting.queuedFrom(list))
        return waiting.playRequest(waiting.pending.single().id, context)!!.schedule
    }

    @Test fun `the list it was queued from has it, and no other`() {
        val from = playing(QueueSource.Playlist(1))
        assertEquals("a playlist by any name is itself", tune.id, from.queuedFrom(QueueSource.Playlist(1, "Renamed")))
        assertNull(from.queuedFrom(QueueSource.Playlist(2)))
        assertNull(from.queuedFrom(QueueSource.RANDOM_LIST))
        assertNull(from.queuedFrom(null))
        assertEquals(tune.id, playing(QueueSource.RANDOM_LIST).queuedFrom(QueueSource.RANDOM_LIST))
    }

    @Test fun `one queued from no list, or over, is marked nowhere`() {
        assertNull(playing(null).queuedFrom(null))
        assertNull(playing(QueueSource.Playlist(1)).finishCurrent().queuedFrom(QueueSource.Playlist(1)))
        assertNull(PlaybackSchedule().contextSelected(context, SchedulePlacement.REPLACE).queuedFrom(QueueSource.Playlist(1)))
    }

    @Test fun `Browse is the same list while its words change, and another one elsewhere`() {
        val search = BrowseState(domain = BrowseDomain.SEARCH, query = "elysium")
        assertEquals(SessionSource.listOn(search), SessionSource.listOn(search.copy(query = "elysiu")))
        val folder = BrowseState(domain = BrowseDomain.ONLINE, openCatalogue = modland, openFormat = "Protracker", openAuthor = "4-Mat")
        val history = BrowseState(domain = BrowseDomain.HISTORY)
        assertNotEquals(SessionSource.listOn(folder), SessionSource.listOn(folder.copy(openAuthor = "Jester")))
        assertNotEquals(SessionSource.listOn(folder), SessionSource.listOn(history))
        // Tunes Browse's Search found below a level, where no author is open.
        val level = folder.copy(openAuthor = null)
        assertEquals(QueueSource.Collection(SessionSource.Found("Modland / Protracker", "")), SessionSource.listOn(level))
        assertNull(SessionSource.listOn(BrowseState(domain = BrowseDomain.ROOT)))
    }

    /** A row of the queue's own panel is queued again from the list the queue is playing. */
    @Test fun `what plays from a list was queued from that list`() {
        for (browse in listOf(BrowseState(domain = BrowseDomain.SEARCH, query = "elysium"), BrowseState(domain = BrowseDomain.HISTORY)))
            assertEquals(SessionSource.listOn(browse), QueueSource.Collection(SessionSource.of(browse)!!).asList())
        assertEquals(QueueSource.RANDOM_LIST, QueueSource.Random(7).asList())
        assertNull(QueueSource.External.asList())
    }
}
