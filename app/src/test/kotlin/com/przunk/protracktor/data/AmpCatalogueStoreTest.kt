// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.data

import org.junit.Assume.assumeTrue
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.przunk.protracktor.net.Amp
import com.przunk.protracktor.net.CatalogueEntry
import com.przunk.protracktor.net.Modland
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class AmpCatalogueStoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val entry = CatalogueEntry("A/Artist/MOD.song.gz", "MOD", "Artist", "MOD.song", 42)

    @Before fun reset() {
        Amp.access.setEnabled(true)
        ProtracktorDatabase.of(context).writableDatabase.delete("catalogues", null, null)
    }

    @After fun restore() { Amp.access.setEnabled(true) }

    @Test fun `a retired AMP write cannot replace an existing index after an off-on cycle`() = runBlocking {
        assumeTrue("an AMP-enabled build; listed in app/src/test/amp-enabled-only.txt", Amp.ENABLED)
        val store = CatalogueStore(context)
        store.replaceIndex(Amp, listOf(entry), "test")
        val ticket = Amp.access.capture()!!
        Amp.access.setEnabled(false)
        Amp.access.setEnabled(true)
        val error = runCatching {
            store.replaceIndex(Amp, listOf(entry.copy(path = "A/Artist/MOD.late.gz")), "test", ticket)
        }.exceptionOrNull()
        assertTrue(error is kotlinx.coroutines.CancellationException)
        assertEquals(entry.path, store.tracks(Amp.id, "MOD", "Artist").single().path)
    }

    @Test fun `an old folder name finds the author most of its modules go under (C147)`() = runBlocking {
        assumeTrue("an AMP-enabled build; listed in app/src/test/amp-enabled-only.txt", Amp.ENABLED)
        val store = CatalogueStore(context)
        var n = 0
        fun at(folder: String, author: String, format: String = "MOD") =
            CatalogueEntry("X/$folder/$format.tune${++n}.gz", format, author, "$format.tune$n", 1)
        val odd = listOf("100%", "a_b", "It's \"me\"", "Zażółć(PL)", "0-9")
        store.replaceIndex(Amp, listOf(
            at("Assasin", "The Assassin"), at("Assasin", "The Assassin"), at("Assasin", "Deltex & The Assassin"),
            at("Tied", "B"), at("Tied", "A"),
            at("Assasin2", "Wrong"), at("assasin", "Wrong"), at("Assasin", "MED author", "MED"),
            at("axb", "Wrong"), at("100x", "Wrong"),
        ) + odd.map { at(it, "author of $it") }, "test")
        assertEquals(mapOf("Assasin" to "The Assassin", "Tied" to "A"),
            store.authorsOfAmpFolders("MOD", setOf("Assasin", "Tied", "Gone", "", "X/Assasin")))
        assertEquals(mapOf("Assasin" to "MED author"), store.authorsOfAmpFolders("MED", setOf("Assasin")))
        assertEquals(odd.associateWith { "author of $it" }, store.authorsOfAmpFolders("MOD", odd.toSet()))
        // More names than one statement takes.
        assertEquals(setOf("Tied"), store.authorsOfAmpFolders("MOD", (1..250).map { "no$it" }.toSet() + "Tied").keys)
        Amp.access.setEnabled(false)
        assertTrue(store.authorsOfAmpFolders("MOD", setOf("Tied")).isEmpty())
    }

    @Test fun `turning off and pruning preserves playlists History and bookmarks`() = runBlocking {
        assumeTrue("an AMP-enabled build; listed in app/src/test/amp-enabled-only.txt", Amp.ENABLED)
        val catalogues = CatalogueStore(context)
        catalogues.replaceIndex(Amp, listOf(entry), "test")
        val ref = com.przunk.protracktor.player.TrackRef(
            Amp.urlFor(entry.path), entry.title, fileName = entry.title, author = entry.author,
        )
        val library = LibraryStore(context)
        val playlist = library.createPlaylist("AMP trial")
        library.replaceTracks(playlist, listOf(ref))
        val history = HistoryStore(context)
        history.record(ref.id, ref.title, "AMP", ref.fileName, ref.author, 42)
        val places = SavedPlacesStore(context)
        val place = com.przunk.protracktor.player.SavedPlace(
            com.przunk.protracktor.player.SavedPlaceKey(Amp.id, "MOD", "Artist"), Amp.displayName, 1,
        )
        places.save(place)
        Amp.access.setEnabled(false)
        catalogues.pruneUnknownCatalogues()
        assertEquals(listOf(ref.id), library.tracksIn(playlist).map { it.id })
        assertTrue(history.page(0, 100).any { it.trackId == ref.id })
        assertTrue(places.list().any { it.key == place.key })
        ProtracktorDatabase.of(context).close()
        assertEquals(listOf(ref.id), LibraryStore(context).tracksIn(playlist).map { it.id })
    }

    @Test fun `off excludes retained AMP rows from every query and on restores them without reindexing`() = runBlocking {
        assumeTrue("an AMP-enabled build; listed in app/src/test/amp-enabled-only.txt", Amp.ENABLED)
        val store = CatalogueStore(context)
        store.replaceIndex(Amp, listOf(entry), "test")
        store.replaceIndex(Modland, listOf(entry.copy(path = "Protracker/Artist/MOD.other", title = "MOD.other")), "test")
        assertEquals(2, store.countMatches("", emptySet()))
        assertEquals(2, store.platformCounts()["amiga"])
        assertEquals(listOf("MOD"), store.formats(Amp.id).map { it.name })
        assertEquals(1, store.tracks(Amp.id, "MOD", "Artist").size)
        Amp.access.setEnabled(false)
        assertFalse(store.summaries().any { it.id == Amp.id })
        assertEquals(listOf(Modland.id), store.search("", emptySet(), 100).map { it.catalogueId })
        assertEquals(1, store.countMatches("", emptySet()))
        assertEquals(0, store.countMatches("", setOf(Amp.id)))
        assertEquals(1, store.platformCounts()["amiga"])
        assertTrue(store.search("", setOf(Amp.id), 100).isEmpty())
        assertEquals(listOf(Modland.id), store.randomSample(10).map { it.catalogueId })
        assertTrue(store.randomSample(10, setOf(Amp.id)).isEmpty())
        assertTrue(store.formats(Amp.id).isEmpty())
        assertTrue(store.authors(Amp.id, "MOD").isEmpty())
        assertTrue(store.tracks(Amp.id, "MOD", "Artist").isEmpty())
        assertFalse(store.hasGroup(Amp.id, "MOD", "Artist"))
        assertNull(store.locate(Amp.id, entry.path))
        store.pruneUnknownCatalogues()
        Amp.access.setEnabled(true)
        assertEquals(2, store.countMatches("", emptySet()))
        assertTrue(store.summaries().any { it.id == Amp.id && it.indexed })
        assertEquals(entry.path, store.locate(Amp.id, entry.path)?.path)
    }
}
