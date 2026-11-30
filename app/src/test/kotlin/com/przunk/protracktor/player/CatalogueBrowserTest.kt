// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.data.CatalogueGroup
import com.przunk.protracktor.data.CatalogueSummary
import com.przunk.protracktor.data.CatalogueTrack
import com.przunk.protracktor.net.Catalogue
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogueBrowserTest {
    @Test(timeout = 5_000)
    fun `obsolete catalogue reads cannot replace a later visit even to the same catalogue`() = runBlocking {
        for (destination in listOf("first", "second")) {
            val f = Fixture(this)
            val entered = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            var first = true
            f.before = { if (it == "formats:first" && first) {
                first = false
                entered.complete(Unit)
                withContext(NonCancellable) { gate.await() }
            } }
            f.browser.openCatalogue(catalogue("first"))
            entered.await()
            f.browser.openCatalogue(catalogue(destination))
            yield()
            val expected = f.browse.value.copy(groups = listOf(CatalogueGroup("latest", 1)), loading = true)
            f.browse.value = expected
            gate.complete(Unit)
            drain()
            assertEquals(expected, f.browse.value)
        }
    }

    @Test(timeout = 5_000)
    fun `leaving and revisiting a catalogue retires its old reader`() = runBlocking {
        val f = Fixture(this)
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        f.before = { if (it.startsWith("formats:")) { entered.complete(Unit); gate.await() } }
        f.browser.openCatalogue(catalogue())
        entered.await()
        f.browse.value = BrowseNavigation.enteringDomain(f.browse.value, BrowseDomain.LOCAL)
        f.browse.value = BrowseNavigation.enteringDomain(f.browse.value, BrowseDomain.ONLINE)
            .copy(openCatalogue = catalogue(), groups = listOf(CatalogueGroup("restored", 1)))
        val expected = f.browse.value
        gate.complete(Unit)
        drain()
        assertEquals(expected, f.browse.value)
    }

    private fun catalogue(id: String = "modland") = CatalogueSummary(id, id, 7, 1L)
    private fun track(id: String) = TrackRef(id, id)
    private suspend fun CoroutineScope.drain() {
        while (coroutineContext.job.children.any()) coroutineContext.job.children.toList().joinAll()
    }

    private class Fixture(scope: CoroutineScope) : CatalogueBrowser.Indexes, CatalogueBrowser.Files {
        val browse = MutableStateFlow(BrowseState())
        val state = CatalogueBrowseState(browse)
        val calls = Collections.synchronizedList(mutableListOf<Pair<String, Thread>>())
        val events: List<String> get() = synchronized(calls) { calls.map { it.first } }
        val browser = CatalogueBrowser(scope, this, this, state) { note("backends"); fingerprint() }
        var before: suspend (String) -> Unit = {}
        var fingerprint: () -> String = { "test-backends" }
        var summaries = listOf(CatalogueSummary("modland", "Modland", 7, 1L))
        val groups = listOf(CatalogueGroup("Group", 3))
        var rows = listOf(CatalogueTrack("modland", "Protracker/Artist/tune.mod", "Protracker", "Artist", "Displayed", 123))
        val platforms = mapOf("amiga" to 11)
        val held = HeldSets(songLengths = true, trackMetadata = false, songDbLengths = true, replays = true, players = true)

        private fun note(name: String) { calls += name to Thread.currentThread() }
        private suspend fun read(name: String) { note(name); before(name) }
        override suspend fun hasSongLengths(): Boolean { read("has-lengths"); return true }
        override suspend fun hasTrackMetadata(): Boolean { read("has-metadata"); return false }
        override suspend fun hasSongDbLengths(): Boolean { read("has-songdb"); return true }
        override suspend fun summaries(): List<CatalogueSummary> { read("summaries"); return summaries }
        override suspend fun songLengthCount(): Int { read("lengths"); return 5 }
        override suspend fun trackMetadataCount(): Int { read("metadata"); return 7 }
        override suspend fun songDbLengthCount(): Int { read("songdb"); return 11 }
        override suspend fun playableFavourites(): Int { read("playable"); return 13 }
        override suspend fun listedFavourites(): Int { read("listed"); return 17 }
        override suspend fun platformCounts(): Map<String, Int> { read("platforms"); return platforms }
        override suspend fun formats(catalogueId: String): List<CatalogueGroup> { read("formats:$catalogueId"); return groups }
        override suspend fun authors(catalogueId: String, format: String): List<CatalogueGroup> {
            read("authors:$catalogueId:$format"); return groups
        }
        override suspend fun tracks(catalogueId: String, format: String, author: String): List<CatalogueTrack> {
            read("tracks:$catalogueId:$format:$author"); return rows
        }
        override suspend fun hasGroup(catalogueId: String, format: String, author: String): Boolean =
            rows.any { it.catalogueId == catalogueId && it.format == format && it.author == author }
        var ampFolders: Map<String, String> = emptyMap()
        override suspend fun authorsOfAmpFolders(format: String, folders: Set<String>): Map<String, String> {
            read("folders:$format:${folders.sorted()}"); return ampFolders.filterKeys { it in folders }
        }
        override fun replayCount(): Int { note("replay-count"); return 3 }
        override fun replayBytes(): Long { note("replay-bytes"); return 29 }
        override fun playersPresent(): Boolean { note("players-present"); return true }
        override fun playerCount(): Int { note("player-count"); return 2 }
        override fun playerBytes(): Long { note("player-bytes"); return 31 }
        override fun pairedBrowser(): Boolean { note("paired"); return true }
        override fun cacheBytes(): Long { note("cache"); return 19 }
        override fun permanentBytes(): Long { note("permanent"); return 23 }
        override fun archiveBytes(catalogueId: String): Long { note("archive:$catalogueId"); return if (catalogueId == "asma") 37 else 0 }
        override fun databaseBytes(): Long { note("database"); return 41 }
    }

    @Test
    fun `construction does not read a store file or fingerprint or change Browse`() = runBlocking {
        val f = Fixture(this)
        yield()
        assertTrue(f.events.isEmpty())
        assertEquals(BrowseState(), f.browse.value)
        assertTrue(coroutineContext.job.children.none())
    }

    @Test fun `saved route resolves exact keys against current contents and Back has a list destination`() = runBlocking {
        val f = Fixture(this)
        val key = SavedPlaceKey("modland", "Protracker", "Artist")
        val old = f.browser.resolveSavedPlace(key) as SavedPlaceDestination.Found
        f.rows = listOf(f.rows.single().copy(path = "new.mod", title = "New index contents"))
        val fresh = f.browser.resolveSavedPlace(key) as SavedPlaceDestination.Found
        assertEquals("New index contents", fresh.tracks.single().title)
        assertFalse(old.tracks == fresh.tracks)
        assertTrue(f.events.contains("tracks:modland:Protracker:Artist"))
        f.browser.showSavedPlace(key, fresh)
        assertEquals(BrowseDomain.ONLINE, f.browse.value.domain)
        assertEquals(key, f.browse.value.saveablePlace())
        assertEquals(fresh.tracks, f.browse.value.tracks)
        assertTrue(f.browse.value.returnToSavedPlaces)
    }

    @Test fun `saved places distinguish missing index group and disabled catalogue`() = runBlocking {
        val f = Fixture(this)
        val key = SavedPlaceKey("modland", "Protracker", "Artist")
        val place = SavedPlace(key, "Modland", 1)
        assertEquals(SavedPlaceAvailability.AVAILABLE, f.browser.savedPlaceRows(listOf(place)).single().availability)
        assertEquals(SavedPlaceAvailability.GROUP_MISSING,
            f.browser.savedPlaceRows(listOf(place.copy(key = key.copy(format = "Other")))).single().availability)
        f.rows = emptyList()
        assertEquals(SavedPlaceDestination.Unavailable(SavedPlaceAvailability.GROUP_MISSING), f.browser.resolveSavedPlace(key))
        f.summaries = listOf(f.summaries.single().copy(trackCount = 0))
        assertEquals(SavedPlaceDestination.Unavailable(SavedPlaceAvailability.INDEX_MISSING), f.browser.resolveSavedPlace(key))
        f.summaries = emptyList()
        assertEquals(SavedPlaceDestination.Unavailable(SavedPlaceAvailability.CATALOGUE_UNAVAILABLE), f.browser.resolveSavedPlace(key))
        assertEquals(SavedPlaceAvailability.CATALOGUE_UNAVAILABLE, f.browser.savedPlaceRows(listOf(place)).single().availability)
    }

    private fun Fixture.withAmp() {
        summaries = summaries + CatalogueSummary("amp", "AMP", 7, 1L)
        rows = listOf(CatalogueTrack("amp", "D/DeeJay Jones/MOD.one.gz", "MOD", "Deejay Jones", "MOD.one", 1))
        ampFolders = mapOf("DeeJay Jones" to "Deejay Jones")
    }

    @Test fun `an AMP bookmark under an old folder name opens the author its modules went to (C147)`() = runBlocking {
        val f = Fixture(this); f.withAmp()
        val old = SavedPlaceKey("amp", "MOD", "DeeJay Jones")
        val today = old.copy(author = "Deejay Jones")
        val row = f.browser.savedPlaceRows(listOf(SavedPlace(old, "AMP", 1))).single()
        assertEquals(SavedPlaceAvailability.AVAILABLE, row.availability)
        assertEquals(old, row.place.key) // the saved row keeps its own key
        assertEquals(today, row.opensAs)
        val found = f.browser.resolveSavedPlace(old) as SavedPlaceDestination.Found
        assertEquals(today, found.opensAs)
        assertTrue(f.events.contains("tracks:amp:MOD:Deejay Jones"))
        f.browser.showSavedPlace(found.opensAs, found)
        assertEquals(today, f.browse.value.saveablePlace())
    }

    @Test fun `an AMP group that still exists, and a folder with nothing, are not looked up elsewhere`() = runBlocking {
        val f = Fixture(this); f.withAmp()
        f.ampFolders = mapOf("Deejay Jones" to "Someone else")
        val present = SavedPlaceKey("amp", "MOD", "Deejay Jones")
        assertEquals(present, f.browser.savedPlaceRows(listOf(SavedPlace(present, "AMP", 1))).single().opensAs)
        assertFalse(f.events.any { it.startsWith("folders:") })
        val gone = present.copy(author = "Nobody")
        assertEquals(SavedPlaceAvailability.GROUP_MISSING,
            f.browser.savedPlaceRows(listOf(SavedPlace(gone, "AMP", 1))).single().availability)
        assertEquals(SavedPlaceDestination.Unavailable(SavedPlaceAvailability.GROUP_MISSING), f.browser.resolveSavedPlace(gone))
    }

    @Test fun `another catalogue's missing group is never looked up by folder`() = runBlocking {
        val f = Fixture(this); f.withAmp()
        val key = SavedPlaceKey("modland", "MOD", "DeeJay Jones")
        assertEquals(SavedPlaceAvailability.GROUP_MISSING,
            f.browser.savedPlaceRows(listOf(SavedPlace(key, "Modland", 1))).single().availability)
        assertFalse(f.events.any { it.startsWith("folders:") })
    }

    @Test fun `missing AMP places are asked for once a format`() = runBlocking {
        val f = Fixture(this); f.withAmp()
        f.browser.savedPlaceRows(listOf("MOD" to "A", "MOD" to "B", "XM" to "A").map { (format, author) ->
            SavedPlace(SavedPlaceKey("amp", format, author), "AMP", 1) })
        assertEquals(listOf("folders:MOD:[A, B]", "folders:XM:[A]"), f.events.filter { it.startsWith("folders:") }.sorted())
    }

    @Test
    fun `Random filters read every count anew without trusting or overwriting Browse`() = runBlocking {
        val f = Fixture(this)
        val stale = f.browse.value.copy(platformCounts = mapOf("old" to 99), favouriteCount = 0)
        f.browse.value = stale
        repeat(2) {
            assertEquals(RandomFilterAvailability(f.platforms, 13, 17), f.browser.randomFilterAvailability())
        }
        assertEquals(listOf("platforms", "playable", "listed", "platforms", "playable", "listed"), f.events)
        assertEquals(stale, f.browse.value)
    }

    @Test(timeout = 5_000)
    fun `overview publishes held flags first and retains ordered counts and unrelated state`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val f = Fixture(this).apply {
            browse.value = browse.value.copy(query = "kept", domain = BrowseDomain.SEARCH, tracks = listOf(track("shown")))
            before = { if (it == "summaries") { entered.complete(Unit); gate.await() } }
        }
        f.browser.refreshCatalogues()
        entered.await()
        assertEquals(f.held, f.browse.value.held)
        assertFalse(f.browse.value.heldCountsKnown)
        assertEquals(0, f.browse.value.songLengthCount)
        val during = f.browse.value.copy(query = "changed while reading")
        f.browse.value = during
        gate.complete(Unit)
        drain()
        assertEquals(during.copy(
            catalogues = f.summaries, songLengthCount = 5, trackMetadataCount = 7, songDbLengthCount = 11,
            favouriteCount = 13, favouritesListed = 17, pairedBrowser = true, storageBytes = 19L to 23L,
            archiveBytes = mapOf("asma" to 37L), databaseBytes = 41, replayCount = 3, replayBytes = 29,
            playerCount = 2, playerBytes = 31, heldCountsKnown = true, backends = "test-backends", platformCounts = f.platforms,
        ), f.browse.value)
        assertEquals(
            listOf("has-lengths", "has-metadata", "has-songdb", "replay-count", "players-present", "summaries",
                "lengths", "metadata", "songdb", "playable", "listed", "paired", "cache", "permanent") +
                Catalogue.all.map { "archive:${it.id}" } +
                listOf("database", "replay-count", "replay-bytes", "player-count", "player-bytes", "backends"),
            f.events.filter { it != "platforms" },
        )
    }

    @Test(timeout = 5_000)
    fun `file counts remain on IO while pairing and fingerprint remain on the caller thread`() = runBlocking {
        val caller = Thread.currentThread()
        val f = Fixture(this)
        f.browser.refreshCatalogues()
        drain()
        val fileNames = setOf("replay-count", "players-present", "cache", "permanent", "database", "replay-bytes", "player-count", "player-bytes")
        val io = f.calls.filter { it.first in fileNames || it.first.startsWith("archive:") }
        assertEquals(fileNames + Catalogue.all.map { "archive:${it.id}" }, io.map { it.first }.toSet())
        assertTrue(io.all { it.second !== caller })
        assertSame(caller, f.calls.single { it.first == "paired" }.second)
        assertSame(caller, f.calls.single { it.first == "backends" }.second)
    }

    @Test(timeout = 5_000)
    fun `overview completes independently of a suspended platform count and that count publishes later`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val overview = CompletableDeferred<Unit>()
        val f = Fixture(this).apply {
            before = { if (it == "platforms") { entered.complete(Unit); gate.await() } }
            fingerprint = { overview.complete(Unit); "ready" }
        }
        f.browser.refreshCatalogues()
        entered.await()
        overview.await()
        assertTrue(f.browse.value.heldCountsKnown)
        assertTrue(f.browse.value.platformCounts.isEmpty())
        f.browse.value = f.browse.value.copy(query = "later")
        gate.complete(Unit)
        drain()
        assertEquals(f.platforms, f.browse.value.platformCounts)
        assertEquals("later", f.browse.value.query)
    }

    @Test
    fun `platform refresh alone does not query overview sources`() = runBlocking {
        val f = Fixture(this)
        val before = f.browse.value.copy(query = "kept", favouriteCount = 99)
        f.browse.value = before
        f.browser.refreshPlatformCounts()
        drain()
        assertEquals(listOf("platforms"), f.events)
        assertEquals(before.copy(platformCounts = f.platforms), f.browse.value)
    }

    @Test(timeout = 5_000)
    fun `favourite counts publish together after both reads without replacing other state`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val f = Fixture(this).apply { before = { if (it == "listed") { entered.complete(Unit); gate.await() } } }
        f.browser.refreshFavouriteCount()
        entered.await()
        assertEquals(0, f.browse.value.favouriteCount)
        val during = f.browse.value.copy(query = "during", favouriteCount = 91, favouritesListed = 92)
        f.browse.value = during
        gate.complete(Unit)
        drain()
        assertEquals(listOf("playable", "listed"), f.events)
        assertEquals(during.copy(favouriteCount = 13, favouritesListed = 17), f.browse.value)
    }

    @Test(timeout = 5_000)
    fun `catalogue opening changes only its loading fields then publishes groups into current state`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val f = Fixture(this).apply {
            before = { if (it == "formats:modland") { entered.complete(Unit); gate.await() } }
            browse.value = browse.value.copy(openFormat = "old", openAuthor = "old", arrivedByJump = true,
                tracks = listOf(track("old")), groups = listOf(CatalogueGroup("previous", 9)), query = "kept")
        }
        val before = f.browse.value
        val summary = catalogue()
        f.browser.openCatalogue(summary)
        entered.await()
        assertEquals(before.copy(openCatalogue = summary, openFormat = null, openAuthor = null,
            arrivedByJump = false, tracks = emptyList(), loading = true,
            navigationVisit = before.navigationVisit + 1), f.browse.value)
        val during = f.browse.value.copy(query = "during")
        f.browse.value = during
        gate.complete(Unit)
        drain()
        assertEquals(listOf("formats:modland"), f.events)
        assertEquals(during.copy(groups = f.groups, loading = false), f.browse.value)
    }

    @Test
    fun `format opening captures its catalogue but cannot publish into a changed route`() = runBlocking {
        val f = Fixture(this)
        f.browser.openFormat("ignored")
        drain()
        assertTrue(f.events.isEmpty())
        f.browse.value = f.browse.value.copy(openCatalogue = catalogue(), openAuthor = "old", arrivedByJump = true, tracks = listOf(track("old")))
        f.browser.openFormat("Protracker")
        f.browse.value = f.browse.value.copy(openCatalogue = catalogue("changed"), query = "later")
        drain()
        assertEquals(listOf("authors:modland:Protracker"), f.events)
        assertEquals("changed", f.browse.value.openCatalogue?.id)
        assertEquals("Protracker", f.browse.value.openFormat)
        assertEquals(null, f.browse.value.openAuthor)
        assertFalse(f.browse.value.arrivedByJump)
        assertTrue(f.browse.value.loading)
        assertTrue(f.browse.value.tracks.isEmpty())
        assertTrue(f.browse.value.groups.isEmpty())
        assertEquals("later", f.browse.value.query)
    }

    @Test
    fun `author opening captures both levels but cannot publish into a changed route`() = runBlocking {
        val f = Fixture(this)
        f.browser.openAuthor("ignored")
        f.browse.value = f.browse.value.copy(openCatalogue = catalogue())
        f.browser.openAuthor("ignored")
        drain()
        assertTrue(f.events.isEmpty())
        f.browse.value = f.browse.value.copy(openFormat = "Protracker", arrivedByJump = true)
        f.browser.openAuthor("Artist")
        f.browse.value = f.browse.value.copy(openCatalogue = catalogue("changed"), openFormat = "changed", query = "later")
        drain()
        assertEquals(listOf("tracks:modland:Protracker:Artist"), f.events)
        assertEquals("Artist", f.browse.value.openAuthor)
        assertEquals("changed", f.browse.value.openFormat)
        assertEquals("changed", f.browse.value.openCatalogue?.id)
        assertTrue(f.browse.value.tracks.isEmpty())
        assertTrue(f.browse.value.loading)
        assertFalse(f.browse.value.arrivedByJump)
        assertEquals("later", f.browse.value.query)
    }

    @Test(timeout = 5_000)
    fun `overlapping catalogue reads preserve the newer publication and loading state`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val f = Fixture(this).apply {
            before = { if (it == "formats:first") { entered.complete(Unit); gate.await() } }
        }
        f.browser.openCatalogue(catalogue("first"))
        entered.await()
        f.browser.openCatalogue(catalogue("second"))
        yield()
        assertEquals("second", f.browse.value.openCatalogue?.id)
        assertFalse(f.browse.value.loading)
        f.browse.value = f.browse.value.copy(groups = listOf(CatalogueGroup("newer", 1)), loading = true)
        gate.complete(Unit)
        drain()
        assertEquals("second", f.browse.value.openCatalogue?.id)
        assertEquals(listOf(CatalogueGroup("newer", 1)), f.browse.value.groups)
        assertTrue(f.browse.value.loading)
        assertEquals(listOf("formats:first", "formats:second"), f.events)
    }

    @Test(timeout = 5_000)
    fun `overview failure propagates after held publication without replacing the previous counts`() = runBlocking {
        val failures = mutableListOf<Throwable>()
        val owner = CoroutineScope(coroutineContext + SupervisorJob() + CoroutineExceptionHandler { _, e -> failures += e })
        try {
            val failure = IllegalStateException("database unavailable")
            val f = Fixture(owner).apply {
                browse.value = browse.value.copy(songLengthCount = 99, heldCountsKnown = true)
                before = { if (it == "lengths") throw failure }
            }
            f.browser.refreshCatalogues()
            owner.drain()
            assertSame(failure, failures.single())
            assertEquals(f.held, f.browse.value.held)
            assertEquals(99, f.browse.value.songLengthCount)
            assertTrue(f.browse.value.heldCountsKnown)
            assertEquals(f.platforms, f.browse.value.platformCounts)
            assertFalse("metadata" in f.events)
            assertFalse("backends" in f.events)
        } finally { owner.cancel() }
    }

    @Test(timeout = 5_000)
    fun `cancelling an author read retains the existing loading state without publishing tracks`() = runBlocking {
        val owner = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val entered = CompletableDeferred<Unit>()
            val f = Fixture(owner).apply {
                browse.value = browse.value.copy(openCatalogue = catalogue(), openFormat = "Protracker", tracks = listOf(track("old")))
                before = { if (it.startsWith("tracks:")) { entered.complete(Unit); awaitCancellation() } }
            }
            f.browser.openAuthor("Artist")
            entered.await()
            val waiting = f.browse.value
            owner.cancel()
            owner.coroutineContext.job.join()
            assertSame(waiting, f.browse.value)
            assertTrue(waiting.loading)
            assertTrue(waiting.tracks.isEmpty())
            assertEquals("Artist", waiting.openAuthor)
        } finally { owner.cancel() }
    }

    @Test
    fun `fingerprint is evaluated within the atomic overview update and retried with current state`() {
        val browse = MutableStateFlow(BrowseState(query = "before"))
        val state = CatalogueBrowseState(browse)
        val overview = CatalogueOverview(emptyList(), 1, 2, 3, 4, 5, false, 0L to 0L, emptyMap(), 0L, 0 to 0L, 0 to 0L)
        var calls = 0
        state.showOverview(overview) {
            calls++
            if (calls == 1) browse.value = browse.value.copy(query = "during")
            "fingerprint-$calls"
        }
        assertEquals(2, calls)
        assertEquals("during", browse.value.query)
        assertEquals("fingerprint-2", browse.value.backends)
        assertEquals(3, browse.value.songDbLengthCount)
    }
}
