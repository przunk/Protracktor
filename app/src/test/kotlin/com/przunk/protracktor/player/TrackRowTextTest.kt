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

    @Test fun `the count of tunes in a file, and no file name beside a known title (B83)`() {
        val sid = modland("HVSC/MUSICIANS/H/Hubbard_Rob/Commando.sid", "Commando", author = "Rob Hubbard").copy(subsongs = 3)
        assertEquals("Rob Hubbard \u00b7 SID \u00b7 Modland \u00b7 3 tunes",
            TrackRowText.lines(listOf(sid)) { "$it tunes" }.single())
        assertEquals("ALX \u00b7 MOD \u00b7 AMP", line(TrackRef("amp://A/ALX/MOD.more%20juice.gz", "More Juice!",
            subtitle = "AMP (Amiga Music Preservation)/A/ALX", author = "ALX", fileName = "MOD.more juice")))
    }

    private val known = modland("Protracker/4-Mat/one.mod", "Known")

    @Test fun `Browse names the file of a known tune only beside its double`() {
        val double = modland("Protracker/4-Mat/two.mod", "Known")
        assertEquals(emptySet<String>(), TrackRowText.needFileName(listOf(known, modland("Protracker/4-Mat/two.mod"))))
        assertEquals(setOf(known.id, double.id), TrackRowText.needFileName(listOf(known, double)))
        assertEquals("one file listed twice is the same", emptySet<String>(), TrackRowText.needFileName(listOf(known, known)))
        assertEquals("another place already tells them apart", emptySet<String>(),
            TrackRowText.needFileName(listOf(known, modland("Soundtracker/4-Mat/one.mod", "Known"))))
    }

    @Test fun `and where a search found it by nothing else the row shows`() {
        fun asked(query: String) = TrackRowText.needFileName(listOf(known), query).isNotEmpty()
        assertEquals(true, asked("ONE.mod"))
        assertEquals("one word in the place, the other only in the file", true, asked("4-mat one"))
        assertEquals("the title has it", false, asked("known"))
        assertEquals("the place has it", false, asked("4-mat"))
        assertEquals("the file does not have it either", false, asked("somebody else"))
        assertEquals(false, asked(" "))
        assertEquals("its title is the file's name", emptySet<String>(),
            TrackRowText.needFileName(listOf(modland("Protracker/4-Mat/one.mod")), "one"))
    }

    /** Reported from the phone with APK 1807: rows of History wrote their places in different ways (B83). */
    @Test fun `History's rows say when, and then what every mixed list says`() {
        fun history(vararg rows: TrackRef, query: String = "") =
            TrackRowText.history(rows.toList(), query, { "$it tunes" }) { if (it.id == known.id) "" else "21:14" }
        assertEquals(listOf("21:14 \u00b7 ALX \u00b7 MOD \u00b7 AMP", "21:14 \u00b7 LMan \u00b7 SID \u00b7 Modland \u00b7 3 tunes", "21:14 \u00b7 Me \u00b7 MOD \u00b7 Suno"),
            history(TrackRef("amp://A/ALX/MOD.x.gz", "X", subtitle = "AMP (Amiga Music Preservation)/A/ALX", author = "ALX", fileName = "MOD.x"),
                modland("HVSC/MUSICIANS/L/LMan/a.sid", "A", author = "LMan").copy(subsongs = 3),
                TrackRef("content://x/1", "Song", subtitle = "Music/Suno", fileName = "song.mod", author = "Me")))
        assertEquals("nothing is said of a time nobody kept", listOf("4-Mat \u00b7 MOD \u00b7 Modland"), history(known))
        assertEquals("found by its file's name alone", listOf("one.mod \u00b7 4-Mat \u00b7 MOD \u00b7 Modland"), history(known, query = "one"))
        assertEquals("found by its title", listOf("4-Mat \u00b7 MOD \u00b7 Modland"), history(known, query = "known"))
    }

    @Test fun `a time that History once wrote into a tune's place is not shown as its folder`() {
        val own = TrackRef("content://x/1", "Song", subtitle = "19 Dec 2026, 21:14 \u00b7 Suno", fileName = "song.mod")
        assertEquals("Suno \u00b7 MOD", line(own))
        assertEquals("MOD", line(own.copy(subtitle = "")))
    }

    @Test fun `rows that would look the same name their files`() {
        val a = modland("Protracker/4-Mat/one.mod", "Same"); val b = modland("Protracker/4-Mat/two.mod", "Same")
        assertEquals(listOf("one.mod \u00b7 4-Mat \u00b7 MOD \u00b7 Modland", "two.mod \u00b7 4-Mat \u00b7 MOD \u00b7 Modland",
            "4-Mat \u00b7 MOD \u00b7 Modland"), TrackRowText.lines(listOf(a, b, a.copy(id = a.id + "x", title = "Other"))))
    }

    /** B86: without the format two files can be called the same, and the letters typed can be the format's. */
    @Test fun `tunes called by their files say the whole name where the format mattered`() {
        val own = { name: String -> TrackRef("content://x/$name", name, subtitle = "Music", fileName = name) }
        val rows = listOf(own("time.xm"), own("time.mod"), own("other.mod"))
        assertEquals(setOf(rows[0].id, rows[1].id), TrackRowText.needFileName(rows))
        assertEquals("time.xm \u00b7 Music", LearnedTitles.sourceLine(rows[0]))
        assertEquals(setOf(rows[2].id), TrackRowText.needFileName(rows.drop(2), "her.mod"))
        assertEquals(emptySet<String>(), TrackRowText.needFileName(rows.drop(2), "other"))
        // The mixed lists say the format anyway.
        assertEquals(listOf("Music \u00b7 XM", "Music \u00b7 MOD", "Music \u00b7 MOD"), TrackRowText.lines(rows))
    }

    @Test fun `files of one name say the whole place, and one file listed twice does not`() {
        val a = modland("Protracker/4-Mat/one.mod"); val b = modland("Soundtracker/4-Mat/one.mod")
        assertEquals(listOf("4-Mat \u00b7 Modland/Protracker/4-Mat/one.mod", "4-Mat \u00b7 Modland/Soundtracker/4-Mat/one.mod"),
            TrackRowText.lines(listOf(a, b)))
        assertEquals(listOf("4-Mat \u00b7 MOD \u00b7 Modland", "4-Mat \u00b7 MOD \u00b7 Modland"), TrackRowText.lines(listOf(a, a)))
    }
}
