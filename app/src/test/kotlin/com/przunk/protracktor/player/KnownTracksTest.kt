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

    /** B77: the length and the count of tunes come along; one the row brings is the freshest. */
    @Test fun `a length and a count of tunes are filled, and the row's own wins`() {
        val merged = KnownTracks.merge(archive, listOf(archive.copy(lengthMs = 0), archive.copy(lengthMs = 222_000, subsongs = 3)))
        assertEquals(222_000L, merged.lengthMs)
        assertEquals(3, merged.subsongs)
        // The length alone is enough to make a new row.
        assertEquals(95_000L, KnownTracks.merge(archive, listOf(archive.copy(lengthMs = 95_000))).lengthMs)
        val fresh = archive.copy(lengthMs = 180_000)
        assertEquals(180_000L, KnownTracks.merge(fresh, listOf(archive.copy(lengthMs = 222_000))).lengthMs)
        // Zero in a record means nobody said, not "no tunes".
        assertEquals(1, KnownTracks.merge(archive, listOf(archive.copy(subsongs = 0))).subsongs)
        assertSame(archive, KnownTracks.merge(archive, listOf(archive.copy(subsongs = 0))))
    }

    @Test fun `an archive's own credit stays, and nothing known leaves the row alone`() {
        val amp = TrackRef("amp://D/Dax/MOD.song.gz", "MOD.song", subtitle = "AMP (Amiga Music Preservation)/D/Dax",
            author = "Dax", fileName = "MOD.song")
        assertEquals("Dax", KnownTracks.merge(amp, listOf(amp.copy(author = "greetings to all"))).author)
        assertSame(archive, KnownTracks.merge(archive, emptyList()))
        assertSame(archive, KnownTracks.merge(archive, listOf(archive)))
    }
}
