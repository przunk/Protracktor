// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import org.junit.Assert.assertEquals
import org.junit.Test

/** B76: the queue's line says who, what and where in a few words, and tells look-alikes apart. */
class QueueRowTextTest {
    private fun line(track: TrackRef) = QueueRowText.lines(listOf(track)).single()
    private fun modland(path: String, title: String = path.substringAfterLast('/'), author: String = "4-Mat") =
        TrackRef("https://modland.com/pub/modules/$path", title, subtitle = "Modland/" + path.substringBeforeLast('/'),
            author = author, fileName = path.substringAfterLast('/'))

    @Test fun `author, format and the archive's short name`() {
        assertEquals("4-Mat \u00b7 MOD \u00b7 Modland", line(modland("Protracker/4-Mat/elysium.mod")))
        assertEquals("Dax \u00b7 MOD \u00b7 AMP", line(TrackRef("amp://D/Dax/MOD.song.gz", "Song",
            subtitle = "AMP (Amiga Music Preservation)/D/Dax", author = "Dax", fileName = "MOD.song")))
        assertEquals("XM \u00b7 The Mod Archive", line(TrackRef(
            "https://api.modarchive.org/downloads.php?moduleid=1#a.xm", "A", subtitle = "The Mod Archive/XM", fileName = "a.xm")))
    }

    @Test fun `a file of one's own shows its folder, once`() {
        val own = TrackRef("content://x/1", "Song", subtitle = "Music/Suno", fileName = "song.mod")
        assertEquals("Suno \u00b7 MOD", line(own))
        assertEquals("Me \u00b7 MOD \u00b7 Suno", line(own.copy(author = "Me")))
        assertEquals("MOD", line(own.copy(subtitle = "")))
    }

    @Test fun `rows that would look the same name their files`() {
        val a = modland("Protracker/4-Mat/one.mod", "Same"); val b = modland("Protracker/4-Mat/two.mod", "Same")
        assertEquals(listOf("4-Mat \u00b7 MOD \u00b7 Modland \u00b7 one.mod", "4-Mat \u00b7 MOD \u00b7 Modland \u00b7 two.mod",
            "4-Mat \u00b7 MOD \u00b7 Modland"), QueueRowText.lines(listOf(a, b, a.copy(id = a.id + "x", title = "Other"))))
    }

    @Test fun `files of one name say the whole place, and one file queued twice does not`() {
        val a = modland("Protracker/4-Mat/one.mod"); val b = modland("Soundtracker/4-Mat/one.mod")
        assertEquals(listOf("4-Mat \u00b7 Modland/Protracker/4-Mat/one.mod", "4-Mat \u00b7 Modland/Soundtracker/4-Mat/one.mod"),
            QueueRowText.lines(listOf(a, b)))
        assertEquals(listOf("4-Mat \u00b7 MOD \u00b7 Modland", "4-Mat \u00b7 MOD \u00b7 Modland"), QueueRowText.lines(listOf(a, a)))
    }
}
