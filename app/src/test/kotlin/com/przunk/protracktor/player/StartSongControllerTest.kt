// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.data.HistoryStore
import com.przunk.protracktor.data.LearnedLengthStore
import com.przunk.protracktor.engine.ShadowNativeEngine
import com.przunk.protracktor.data.Md5
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** C157: a file of eight tunes that names its last as the one to start at, with and without *Play every tune in a file*. */
class StartSongControllerTest : HostPlaybackTest() {
    private val sid = track("talladega.sid")

    private fun plays(all: Boolean) {
        ShadowNativeEngine.songs[sid.title] = 8 to 7
        runBlocking { LearnedLengthStore(app).remember(Md5.of(contents(sid.title)), 7, 61.0) }
        if (now.playAllSubsongs != all) controller.toggleAllSubsongs()
        controller.playFromResults(listOf(sid, track("b.mod")), 0)
        await { playing(sid.title) }
        assertEquals(8, now.subsongCount)
    }

    /** The tune plays to its end, and so does each after it in the same file. */
    private fun heardOut() {
        ShadowNativeEngine.ended += sid.title
        await { pass(200); playing("b.mod") }
    }

    private fun rowLength(): Long? = runBlocking { HistoryStore(app).presentationAmong(setOf(sid.id))[sid.id]?.lengthMs }

    @Test fun `on, it plays from its first tune to its last, then moves on`() {
        plays(all = true)
        assertEquals(0, now.subsong)
        assertEquals("the first tune's own length is not known, and the eighth's is not its", 0.0, now.durationSeconds, 0.0)
        heardOut()
        assertEquals((1..7).toList(), ShadowNativeEngine.selected.toList())
        await { rowLength() == 61_000L }
    }

    @Test fun `off, it plays the tune it starts at and moves on`() {
        plays(all = false)
        assertEquals(7, now.subsong)
        assertEquals(61.0, now.durationSeconds, 0.0)
        heardOut()
        assertTrue(ShadowNativeEngine.selected.isEmpty())
        await { rowLength() == 61_000L }
    }
}
