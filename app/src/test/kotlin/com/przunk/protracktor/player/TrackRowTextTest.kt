// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.net.Modland
import org.junit.Assert.assertEquals
import org.junit.Test

/** B76: a row's line says who, what and where in a few words, and tells look-alikes apart. */
class TrackRowTextTest {
    private fun line(track: TrackRef) = TrackRowText.lines(listOf(track)).single()
    private fun modland(path: String, title: String = path.substringAfterLast('/'), author: String = Modland.authorKeyOf(path)) =
        TrackRef(Modland.urlFor(path), title, subtitle = "Modland/" + path.substringBeforeLast('/'),
            author = author, fileName = path.substringAfterLast('/'))

    @Test fun `author, format and the archive's short name`() {
        assertEquals("4-Mat \u00b7 MOD \u00b7 Modland", line(modland("Protracker/4-Mat/elysium.mod")))
        assertEquals("Dax \u00b7 MOD \u00b7 AMP", line(TrackRef("amp://D/Dax/MOD.song.gz", "Song",
            subtitle = "AMP (Amiga Music Preservation)/D/Dax", author = "Dax", fileName = "MOD.song")))
        assertEquals("XM \u00b7 The Mod Archive", line(TrackRef(
            "https://api.modarchive.org/downloads.php?moduleid=1#a.xm", "A", subtitle = "The Mod Archive/XM", fileName = "a.xm")))
    }

    /** The rows reported from the phone with APK 1752, as they read now. */
    @Test fun `the queue's rows from the phone`() {
        assertEquals("Macros \u00b7 PT3 \u00b7 Modland",
            line(modland("Spectrum/Pro Tracker 3/Macros/exp-2.pt3", "2DN BLIN", author = "I PREFERE TO BE AT SHADOW")))
        assertEquals("Yerzmyey \u00b7 STC \u00b7 Modland", line(modland("Spectrum/ST Song Compiler/Yerzmyey/a.stc")))
        assertEquals("PT2 \u00b7 Modland", line(modland("Spectrum/Pro Tracker 2/- unknown/intro.pt2")))
        assertEquals("Jester \u00b7 MOD \u00b7 The Mod Archive", line(TrackRef(
            "https://api.modarchive.org/downloads.php?moduleid=37812#elysium.mod", "elysium",
            subtitle = "The Mod Archive/MOD", fileName = "elysium.mod", author = "Jester")))
    }

    @Test fun `a file of one's own shows its folder, once`() {
        val own = TrackRef("content://x/1", "Song", subtitle = "Music/Suno", fileName = "song.mod")
        assertEquals("Suno \u00b7 MOD", line(own))
        assertEquals("Me \u00b7 MOD \u00b7 Suno", line(own.copy(author = "Me")))
        assertEquals("MOD", line(own.copy(subtitle = "")))
    }

    @Test fun `the count of tunes in a file, and Random's file names`() {
        val sid = modland("HVSC/MUSICIANS/H/Hubbard_Rob/Commando.sid", "Commando", author = "Rob Hubbard").copy(subsongs = 3)
        assertEquals("Rob Hubbard \u00b7 SID \u00b7 Modland \u00b7 3 tunes",
            TrackRowText.lines(listOf(sid)) { "$it tunes" }.single())
        assertEquals("Rob Hubbard \u00b7 SID \u00b7 Modland \u00b7 3 tunes \u00b7 Commando.sid",
            TrackRowText.lines(listOf(sid), fileNames = true) { "$it tunes" }.single())
        val same = modland("Protracker/4-Mat/elysium.mod")
        assertEquals("4-Mat \u00b7 MOD \u00b7 Modland", TrackRowText.lines(listOf(same), fileNames = true).single())
    }

    @Test fun `rows that would look the same name their files`() {
        val a = modland("Protracker/4-Mat/one.mod", "Same"); val b = modland("Protracker/4-Mat/two.mod", "Same")
        assertEquals(listOf("4-Mat \u00b7 MOD \u00b7 Modland \u00b7 one.mod", "4-Mat \u00b7 MOD \u00b7 Modland \u00b7 two.mod",
            "4-Mat \u00b7 MOD \u00b7 Modland"), TrackRowText.lines(listOf(a, b, a.copy(id = a.id + "x", title = "Other"))))
    }

    @Test fun `files of one name say the whole place, and one file listed twice does not`() {
        val a = modland("Protracker/4-Mat/one.mod"); val b = modland("Soundtracker/4-Mat/one.mod")
        assertEquals(listOf("4-Mat \u00b7 Modland/Protracker/4-Mat/one.mod", "4-Mat \u00b7 Modland/Soundtracker/4-Mat/one.mod"),
            TrackRowText.lines(listOf(a, b)))
        assertEquals(listOf("4-Mat \u00b7 MOD \u00b7 Modland", "4-Mat \u00b7 MOD \u00b7 Modland"), TrackRowText.lines(listOf(a, a)))
    }
}
