// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.net.Modland
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** C154: a row being written keeps what opening its file taught before, and gives up nothing to less. */
class KnownTracksTest {
    private val archive = TrackRef("https://api.modarchive.org/downloads.php?moduleid=37812#elysium.mod", "elysium.mod",
        subtitle = "The Mod Archive/MOD", fileName = "elysium.mod")
    private val path = "Spectrum/Pro Tracker 2/- unknown/intro sux.pt2"
    private val modland = TrackRef(Modland.urlFor(path), "intro sux.pt2", subtitle = "Modland/Spectrum/Pro Tracker 2/- unknown",
        fileName = "intro sux.pt2", author = Modland.authorKeyOf(path))

    @Test fun `a file name and no author take what was learned`() {
        val merged = KnownTracks.merge(archive, listOf(archive.copy(title = "elysium", author = "Jester")))
        assertEquals("elysium", merged.title)
        assertEquals("Jester", merged.displayAuthor)
        assertEquals("elysium.mod", merged.fileName)
    }

    @Test fun `the first record that knows wins, and one that knows nothing is passed over`() {
        val known = listOf(archive, archive.copy(title = "elysium", author = "- unknown"), archive.copy(title = "x", author = "Jester"))
        val merged = KnownTracks.merge(archive, known)
        assertEquals("elysium", merged.title)
        assertEquals("Jester", merged.author)
    }

    @Test fun `Browse's folder is not something learned`() {
        val learned = modland.copy(title = "INTRO SUX", author = "Lav")
        assertEquals("Lav", KnownTracks.merge(learned, listOf(modland)).author)
        assertEquals("Lav", KnownTracks.merge(modland, listOf(learned)).author)
    }

    @Test fun `an archive's own credit stays, and nothing known leaves the row alone`() {
        val amp = TrackRef("amp://D/Dax/MOD.song.gz", "MOD.song", subtitle = "AMP (Amiga Music Preservation)/D/Dax",
            author = "Dax", fileName = "MOD.song")
        assertEquals("Dax", KnownTracks.merge(amp, listOf(amp.copy(author = "greetings to all"))).author)
        assertSame(archive, KnownTracks.merge(archive, emptyList()))
        assertSame(archive, KnownTracks.merge(archive, listOf(archive)))
    }
}
