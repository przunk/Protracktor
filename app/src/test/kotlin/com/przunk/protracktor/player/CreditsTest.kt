// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.data.SongDbMetadata
import com.przunk.protracktor.net.Amp
import com.przunk.protracktor.net.Asma
import com.przunk.protracktor.net.Modland
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B76: one rule names a tune's author everywhere -- the archive's credit, then songdb's, then the
 * file's own field, then a local file's folder. The cases are the ones found on the phone with APK
 * 1752 and paths from Modland's whole index, measured on 2026-12-20.
 */
class CreditsTest {
    /** A Modland tune as Browse gives it: the author column is the folder between root and file. */
    private fun modland(path: String, author: String = Modland.authorKeyOf(path)) = TrackRef(
        Modland.urlFor(path), path.substringAfterLast('/'), subtitle = "Modland/" + path.substringBeforeLast('/'),
        author = author, fileName = path.substringAfterLast('/'))

    private fun songdb(author: String) = SongDbMetadata.Entry("0123456789ab", author, "", "", "")

    private val archive = TrackRef("https://api.modarchive.org/downloads.php?moduleid=37812#elysium.mod", "elysium",
        subtitle = "The Mod Archive/MOD", fileName = "elysium.mod")

    @Test fun `the archive's folder outranks the file's own author field`() {
        val exp = modland("Spectrum/Pro Tracker 3/Macros/exp-2.pt3")
        assertEquals("Macros", exp.displayAuthor)
        val described = mapOf("title" to "2DN BLIN (some rmx by Macros)", "artist" to "I PREFERE TO BE AT SHADOW")
        val opened = exp.copy(author = Credits.adopted(exp, described, null))
        assertEquals("Macros", opened.displayAuthor)
        // A playlist that learned it the old way still reads right: the folder is in the address.
        assertEquals("Macros", exp.copy(author = "I PREFERE TO BE AT SHADOW").displayAuthor)
    }

    @Test fun `a tracker, a format or a machine before the author is not the author`() {
        assertEquals("Yerzmyey", modland("Spectrum/ST Song Compiler/Yerzmyey/a.stc").displayAuthor)
        assertEquals("Frank Klepacki", modland("Ad Lib/ADL/Frank Klepacki/dune ii - 00.adl").displayAuthor)
        assertEquals("Adam Salkeld", modland("Video Game Music/Sega 32X/Adam Salkeld/Darxide/17.vgz").displayAuthor)
    }

    @Test fun `a game below the author is not an author, a co-author is`() {
        assertEquals("4-Mat", modland("Nintendo SPC/4-Mat/Micro Machines/01 - main theme.spc").displayAuthor)
        assertEquals("911 & Mark", modland("Protracker/911/coop-Mark/saturday.mod").displayAuthor)
        assertEquals("Ian Howe & Alastair Lindsay, Kevin Saville",
            modland("Protracker/Ian Howe/coop Alastair Lindsay, Kevin Saville/floaty.mod").displayAuthor)
        assertEquals("Cons", modland("Protracker/Cons/a.mod").displayAuthor)
    }

    @Test fun `an unknown author is nobody, until something names one`() {
        for (path in listOf("Spectrum/Pro Tracker 2/- unknown/intro.pt2", "Spectrum/Pro Tracker 2/_unknown/intro.pt2",
            "Fasttracker 2/_unknown/not by Necros/dash!.xm", "Protracker/a.mod", "Spectrum/Pro Tracker 2/b.pt2")) {
            assertEquals(path, "", modland(path).displayAuthor)
        }
        val unknown = modland("Spectrum/Pro Tracker 2/_unknown/intro.pt2")
        assertEquals("Lav", unknown.copy(author = Credits.adopted(unknown, mapOf("artist" to "Lav"), null)).displayAuthor)
        assertEquals("Ryan", unknown.copy(author = Credits.adopted(unknown, mapOf("artist" to "Lav"), songdb("Ryan"))).displayAuthor)
        // What an older build learned gives way to songdb, which ranks above it.
        val learnedOld = unknown.copy(author = "Lav")
        assertEquals("Ryan", Credits.adopted(learnedOld, emptyMap(), songdb("Ryan")))
    }

    @Test fun `The Mod Archive names nobody, and songdb fills it in`() {
        assertEquals("", archive.displayAuthor)
        val opened = archive.copy(author = Credits.adopted(archive, emptyMap(), songdb("Jester")))
        assertEquals("Jester", opened.displayAuthor)
        // songdb before the file's own field.
        assertEquals("Jester", Credits.adopted(archive, mapOf("artist" to "someone typed this"), songdb("Jester")))
        assertEquals("someone typed this", Credits.adopted(archive, mapOf("artist" to "someone typed this"), null))
        // What an older build learned from the file gives way to songdb: the archive itself credits nobody.
        assertEquals("Jester", Credits.adopted(archive.copy(author = "someone typed this"), emptyMap(), songdb("Jester")))
        // C143's format-as-author is still nobody, and gives way.
        assertEquals("", archive.copy(author = "MOD").displayAuthor)
        assertEquals("Jester", Credits.adopted(archive.copy(author = "MOD"), emptyMap(), songdb("Jester")))
    }

    @Test fun `HVSC, SNDH and ASMA keep their credit in the file, so the file's comes first there`() {
        val sid = modland("HVSC/MUSICIANS/H/Hubbard_Rob/Commando.sid")
        assertEquals("Hubbard_Rob", sid.displayAuthor)
        assertEquals("Rob Hubbard", Credits.adopted(sid, mapOf("artist" to "Rob Hubbard"), songdb("Hubbard_Rob")))
        assertEquals("Rob Hubbard", sid.copy(author = "Rob Hubbard").displayAuthor)
        val sndh = modland("SNDH/Mad_Max/Wings_of_Death.sndh")
        assertEquals("Mad_Max", sndh.displayAuthor)
        assertEquals("Jochen Hippel", Credits.adopted(sndh, mapOf("artist" to "Jochen Hippel"), null))
        assertEquals("", modland("SNDH/Unknown_Composer/a.sndh").displayAuthor)
        val sap = TrackRef(Asma.urlFor("asma/Composers/Hubbard_Rob/Warhawk.sap"), "Warhawk.sap",
            subtitle = "ASMA (Atari 8-bit)/asma/Composers/Hubbard_Rob", author = "Hubbard_Rob", fileName = "Warhawk.sap")
        assertEquals("Hubbard_Rob", sap.displayAuthor)
        assertEquals("Rob Hubbard", sap.copy(author = Credits.adopted(sap, mapOf("artist" to "Rob Hubbard"), null)).displayAuthor)
    }

    /** Until a file is opened its folder is shown, and only a folder that is an author's (B76 review). */
    @Test fun `a letter, a game or a set of tunes is not shown as an author`() {
        assertEquals("", modland("HVSC/GAMES/0-9/007_Car_Chase.sid").displayAuthor)
        assertEquals("", modland("HVSC/DEMOS/0-9/10_Orbyte.sid").displayAuthor)
        assertEquals("", modland("HVSC/DEMOS/UNKNOWN/Master_Composer/16_Ldi_E_C.sid").displayAuthor)
        assertEquals("20CC", modland("HVSC/MUSICIANS/0-9/20CC/Paul_Falco/Bomberboy.sid").displayAuthor)
        assertEquals("Blues_Muz", modland("HVSC/MUSICIANS/B/Blues_Muz/Gallefoss_Glenn/Worktunes/Armascary_6.sid").displayAuthor)
        assertEquals("505", modland("SNDH/505/DMA/Again.sndh").displayAuthor)
        assertEquals("Mad_Max", modland("SNDH/Mad_Max/Demos/Best_In_Galaxy/Ace_2.sndh").displayAuthor)
        val game = TrackRef(Asma.urlFor("asma/Games/Boulder_Dash/Title.sap"), "Title.sap",
            subtitle = "ASMA (Atari 8-bit)/asma/Games/Boulder_Dash", author = "Boulder_Dash", fileName = "Title.sap")
        assertEquals("", game.displayAuthor)
        // Opened, the file names its author there as anywhere.
        assertEquals("Rob Hubbard", game.copy(author = Credits.adopted(game, mapOf("artist" to "Rob Hubbard"), null)).displayAuthor)
    }

    @Test fun `AMP's composer stays against the file and songdb`() {
        val amp = TrackRef(Amp.urlFor("D/Dax/MOD.song.gz"), "Song", subtitle = "AMP (Amiga Music Preservation)/D/Dax",
            author = "Dax", fileName = "MOD.song")
        assertEquals("Dax", amp.displayAuthor)
        assertEquals("Dax", Credits.adopted(amp, mapOf("artist" to "greetings to all"), songdb("Someone")))
        assertEquals("Someone", Credits.adopted(amp.copy(author = ""), emptyMap(), songdb("Someone")))
    }

    @Test fun `a file of one's own takes songdb, then its field, then its folder`() {
        val own = TrackRef("content://doc/1", "tucano '91.mod", subtitle = "Music/Blo", fileName = "tucano '91.mod")
        assertEquals("Blo", own.displayAuthor)
        assertEquals("Lizardking", Credits.adopted(own, mapOf("artist" to "lzk"), songdb("Lizardking")))
        assertEquals("lzk", Credits.adopted(own, mapOf("artist" to "lzk"), null))
        assertEquals("Blo", own.copy(author = "Unknown").displayAuthor)
        assertEquals(null, Credits.learned(null, mapOf("artist" to "-", "composer" to "  "), songdb("_unknown")))
        assertEquals("Kim", Credits.learned(null, mapOf("artist" to "?", "composer" to "Kim"), null))
    }

    @Test fun `the ways archives write nobody`() {
        for (nobody in listOf("", " ", "-", "- unknown", "_unknown", "UNKNOWN", "Unknown_Composer", "Unknown Artist", "?", "n/a"))
            assertFalse(nobody, Credits.known(nobody))
        for (name in listOf("4-Mat", "Jester", "-=Hz=-", "Unknown Pleasures Crew", "Mad_Max")) assertTrue(name, Credits.known(name))
    }
}
