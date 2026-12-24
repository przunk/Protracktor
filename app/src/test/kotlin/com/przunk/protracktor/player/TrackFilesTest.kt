// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import org.junit.Assume.assumeTrue
import com.przunk.protracktor.net.UnExoticA
import com.przunk.protracktor.net.Amp
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackFilesTest {
    @Test fun `AMP main and companion reads are blocked when disabled including retained refs`() = runBlocking {
        val access = Access(byteArrayOf(1, 2, 3))
        val files = files(access)
        Amp.access.setEnabled(false)
        try {
            assertNull(files.read(track("amp://A/Artist/MOD.song.gz")))
            assertTrue(files.companions(track("amp://A/Artist/mdat.song.gz", "mdat.song")).isEmpty())
            assertTrue(access.calls.isEmpty())
        } finally { Amp.access.setEnabled(true) }
    }

    @Test fun `AMP gzip uses its module URL and decoder receives unpacked bytes`() = runBlocking {
        assumeTrue("an AMP-enabled build; listed in app/src/test/amp-enabled-only.txt", Amp.ENABLED)
        val original = byteArrayOf(1, 2, 3)
        val packed = java.io.ByteArrayOutputStream().also { output ->
            java.util.zip.GZIPOutputStream(output).use { it.write(original) }
        }.toByteArray()
        val access = Access(packed).apply { ampIds = mapOf("A/Artist/MOD.song.gz" to 49993L) }
        org.junit.Assert.assertArrayEquals(original, files(access).read(track("amp://A/Artist/MOD.song.gz", "MOD.song")))
        assertEquals(listOf("fetch:https://amp.dascene.net/module/49993", "refreshed"), access.calls)
        // The new site serves the file already unpacked; that plays the same.
        val plain = Access(original).apply { ampIds = mapOf("A/Artist/MOD.song.gz" to 49993L) }
        org.junit.Assert.assertArrayEquals(original, files(plain).read(track("amp://A/Artist/MOD.song.gz", "MOD.song")))
    }
    @Test fun `an AMP path without a number in the map is not fetched at all`() = runBlocking {
        assumeTrue("an AMP-enabled build; listed in app/src/test/amp-enabled-only.txt", Amp.ENABLED)
        val access = Access(payload)
        assertEquals(null, files(access).read(track("amp://A/Artist/MOD.gone.gz", "MOD.gone")))
        assertEquals(emptyList<String>(), access.calls)
    }
    private val payload = byteArrayOf(1, 2, 3)
    private fun track(id: String, name: String = id.substringAfterLast('/')) =
        TrackRef(id = id, title = name, fileName = name)

    private class Access(val bytes: ByteArray) : TrackFiles.Access {
        val calls = mutableListOf<String>()
        var fetched: ByteArray? = bytes
        var extracted: ByteArray? = bytes
        var document: ByteArray? = bytes
        var fetchFailure: CancellationException? = null
        var readThread: Thread? = null
        var extractThread: Thread? = null
        var ampIds: Map<String, Long> = emptyMap()
        var usfReferences: Map<ByteArray, List<String>> = emptyMap()
        val cachedFiles = mutableMapOf<String, ByteArray>()
        val cacheReads = mutableListOf<String>()
        var namings = 0
        override fun usfLibraryNames(bytes: ByteArray) = usfReferences[bytes].orEmpty().also { namings++ }
        override fun cachedBytes(url: String, maxBytes: Int) = cachedFiles[url].also { cacheReads += url }
        override fun ampModuleId(path: String) = ampIds[path]
        var vblankPaths: Set<String> = emptySet()
        override fun ampVblank(path: String) = path in vblankPaths

        var onFetch: (String) -> Unit = {}
        val siblings = mutableMapOf<Pair<String, String>, ByteArray>()
        override fun readDocumentSibling(id: String, name: String, maxBytes: Int): ByteArray? {
            calls += "sibling:$name"
            return siblings[id to name]
        }

        override suspend fun fetch(url: String): ByteArray? {
            onFetch(url)
            calls += "fetch:$url"
            fetchFailure?.let { throw it }
            return fetched
        }

        override suspend fun fetchBounded(url: String, maxBytes: Int): ByteArray? =
            fetch(url)?.also { if (it.size > maxBytes) throw com.przunk.protracktor.net.ReadLimitExceeded() }

        override suspend fun readArchive(catalogueId: String, entry: String): ByteArray? {
            calls += "archive:$catalogueId:$entry"
            return bytes
        }

        override fun readDocument(id: String): ByteArray? {
            readThread = Thread.currentThread()
            calls += "document:$id"
            return document
        }

        override fun readDocumentCompanions(id: String): List<Pair<String, ByteArray>> {
            readThread = Thread.currentThread()
            calls += "companions:$id"
            return listOf("smpl.song" to bytes)
        }

        override fun decodeFileName(name: String): String {
            calls += "decode:$name"
            return name.replace("%20", " ")
        }

        override fun extractLha(archive: ByteArray, member: String): ByteArray? {
            assertSame(bytes, archive)
            extractThread = Thread.currentThread()
            calls += "extract:$member"
            return extracted
        }

        override fun reportMissingMember(archiveUrl: String, member: String) {
            calls += "missing:$archiveUrl:$member"
        }
    }

    private fun files(access: Access) = TrackFiles(access, Dispatchers.Unconfined) { access.calls += "refreshed" }

    /** B77: the background length pass reads what is on the phone and nothing else. */
    @Test
    fun `a held read never fetches`() = runBlocking {
        val access = Access(payload)
        val files = files(access)
        val url = "https://ftp.modland.com/pub/modules/Delta%20Music/A/a.dm"
        assertNull(files.readHeld(track(url)))
        access.cachedFiles[url] = payload
        assertSame(payload, files.readHeld(track(url)))
        assertSame(payload, files.readHeld(track("asma://Composers/Song.sap")))
        assertSame(payload, files.readHeld(track("content://folder/a.mod")))
        assertEquals(listOf("archive:asma:Composers/Song.sap", "document:content://folder/a.mod"), access.calls)
        assertEquals(listOf(url, url), access.cacheReads)
        // Larger than a folder's scan opens: left alone, as nobody is waiting for it.
        assertNull(files.readHeld(track("content://folder/a.mod").copy(sizeBytes = MediaScanner.MAX_PROBE_BYTES + 1)))
        assertEquals(2, access.calls.size)
    }

    /** B85: a tune of a packed archive is read out of what is here, and nothing is asked of the archive. */
    @Test
    fun `a held read opens what AMP and UnExoticA sent before`() = runBlocking {
        val access = Access(payload).apply { ampIds = mapOf("A/Artist/MOD.song.gz" to 49993L) }
        val files = files(access)
        val amp = track("amp://A/Artist/MOD.song.gz", "MOD.song")
        val game = track("unexotica://Game/Title.lha/Music/mod.song")
        assertNull(files.readHeld(amp))
        assertNull(files.readHeld(game))
        val packed = java.io.ByteArrayOutputStream().also { output ->
            java.util.zip.GZIPOutputStream(output).use { it.write(byteArrayOf(4, 5)) }
        }.toByteArray()
        access.cachedFiles["https://amp.dascene.net/module/49993"] = packed
        access.cachedFiles[UnExoticA.archiveUrlFor("Game/Title.lha/Music/mod.song")!!] = payload
        if (Amp.ENABLED) org.junit.Assert.assertArrayEquals(byteArrayOf(4, 5), files.readHeld(amp))
        assertSame(payload, files.readHeld(game))
        assertEquals("nothing fetched, nor the marks asked again", listOf("extract:Music/mod.song"), access.calls)
        Amp.access.setEnabled(false)
        try { assertNull(files.readHeld(amp)) } finally { Amp.access.setEnabled(true) }
    }

    @Test
    fun `VBlank timing is asked of AMP for AMP's modules only (B70)`() {
        val access = Access(payload).apply { vblankPaths = setOf("S/Superbee/MOD.komeplipop.gz") }
        val files = files(access)
        assertTrue(files.vblank(track("amp://S/Superbee/MOD.komeplipop.gz", "MOD.komeplipop")))
        assertFalse(files.vblank(track("amp://M/Monty/MOD.komeplipop-5.0.gz", "MOD.komeplipop-5.0")))
        // The same path anywhere else is not AMP's to time.
        assertFalse(files.vblank(track("modland://S/Superbee/MOD.komeplipop.gz", "MOD.komeplipop")))
        assertFalse(files.vblank(track("content://S/Superbee/MOD.komeplipop.gz", "MOD.komeplipop")))
    }

    @Test
    fun `an HTTP read refreshes after success on the caller thread`() = runBlocking {
        val access = Access(payload)
        val caller = Thread.currentThread()
        val files = TrackFiles(access, Dispatchers.Unconfined) {
            assertSame(caller, Thread.currentThread())
            access.calls += "refreshed"
        }
        assertSame(payload, files.read(track("https://example.org/song.mod")))
        assertEquals(listOf("fetch:https://example.org/song.mod", "refreshed"), access.calls)
    }

    @Test
    fun `failed or cancelled downloads do not refresh and cancellation propagates`() = runBlocking {
        val access = Access(payload).apply { fetched = null }
        assertNull(files(access).read(track("http://example.org/song.mod")))
        val cancellation = CancellationException("caller left")
        access.fetchFailure = cancellation
        val failure = runCatching { files(access).read(track("https://example.org/song.mod")) }.exceptionOrNull()
        assertSame(cancellation, failure)
        assertTrue(access.calls.all { it.startsWith("fetch:") })
    }

    @Test
    fun `a downloaded catalogue reads its stored archive without fetching or refreshing`() = runBlocking {
        val access = Access(payload)
        assertSame(payload, files(access).read(track("asma://Composers/Song.sap")))
        assertEquals(listOf("archive:asma:Composers/Song.sap"), access.calls)
    }

    @Test
    fun `local reads use IO and leave cache marks alone including on failure`() = runBlocking {
        val access = Access(payload)
        val id = "content://music/document/42"
        assertSame(payload, files(access).read(track(id)))
        assertNotSame(Thread.currentThread(), access.readThread)
        access.document = null
        assertNull(files(access).read(track(id)))
        assertEquals(listOf("document:$id", "document:$id"), access.calls)
    }

    @Test
    fun `UnExoticA extracts on the supplied archive dispatcher then refreshes on the caller`() = runBlocking {
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { archiveWork ->
            val archiveThread = withContext(archiveWork) { Thread.currentThread() }
            val access = Access(payload)
            val path = "Game/Artist/Title.lha/Music/mod.song"
            val caller = Thread.currentThread()
            val files = TrackFiles(access, archiveWork) {
                assertSame(caller, Thread.currentThread())
                access.calls += "refreshed"
            }
            assertSame(payload, files.read(track("unexotica://$path")))
            assertSame(archiveThread, access.extractThread)
            assertEquals(listOf("fetch:${UnExoticA.archiveUrlFor(path)}", "extract:Music/mod.song", "refreshed"), access.calls)
        }
    }

    @Test
    fun `bad archive paths and failed fetches stop before extraction`() = runBlocking {
        val access = Access(payload)
        assertNull(files(access).read(track("unexotica://Game/mod.song")))
        assertTrue(access.calls.isEmpty())
        access.fetched = null
        assertNull(files(access).read(track("unexotica://Game/Title.lha/mod.song")))
        assertEquals(listOf("fetch:${UnExoticA.archiveUrlFor("Game/Title.lha/mod.song")}"), access.calls)
    }

    @Test
    fun `an absent main archive member is reported without refreshing`() = runBlocking {
        val access = Access(payload).apply { extracted = null }
        val path = "Game/Title.lha/mod.song"
        val url = UnExoticA.archiveUrlFor(path)
        assertNull(files(access).read(track("unexotica://$path")))
        assertEquals(listOf("fetch:$url", "extract:mod.song", "missing:$url:mod.song"), access.calls)
    }

    @Test
    fun `single-file formats do not perform any companion IO`() = runBlocking {
        val access = Access(payload)
        for (id in listOf("https://example.org/song.mod", "asma://song.sap", "unexotica://Game/Title.lha/mod.song")) {
            assertTrue(files(access).companions(track(id)).isEmpty())
        }
        assertTrue(access.calls.isEmpty())
    }

    @Test
    fun `HTTP companions use encoded sibling URLs and decoded names without refreshing`() = runBlocking {
        val access = Access(payload)
        val result = files(access).companions(track("https://example.org/Music/mdat.a%20song", "mdat.a song"))
        assertEquals("smpl.a song", result.single().first)
        assertSame(payload, result.single().second)
        assertEquals(listOf("fetch:https://example.org/Music/smpl.a%20song", "decode:smpl.a%20song"), access.calls)
        access.calls.clear()
        access.fetched = null
        assertTrue(files(access).companions(track("https://example.org/mdat.song")).isEmpty())
        assertEquals(listOf("fetch:https://example.org/smpl.song"), access.calls)
    }

    @Test
    fun `USF recursively fetches escaped sibling names once per track`() = runBlocking {
        val main = ByteArray(16).apply {
            "PSF!".encodeToByteArray().copyInto(this)
        }
        val library = main.copyOf()
        val access = Access(library).apply {
            usfReferences = mapOf(main to listOf("Base #1.usflib"), library to listOf("BASE #1.usflib", "Common.usflib"))
        }
        val ref = track("https://example.org/N64%20Game/title.miniusf?track=2", "title.miniusf")
        val companions = files(access).companions(ref, main)
        assertEquals(listOf("Base #1.usflib", "Common.usflib"), companions.map { it.first })
        assertEquals(listOf(
            "fetch:https://example.org/N64%20Game/Base%20%231.usflib",
            "fetch:https://example.org/N64%20Game/Common.usflib",
        ), access.calls)
    }

    private fun usfTrack() = ByteArray(16).apply { "PSF!".encodeToByteArray().copyInto(this) }

    @Test
    fun `opening a USF track brings its library with it`() = runBlocking {
        val main = usfTrack()
        val library = usfTrack().also { it[15] = 1 }
        val access = Access(main).apply {
            usfReferences = mapOf(main to listOf("bk64.usflib"))
            onFetch = { url -> fetched = if (url.endsWith(".usflib")) library else main }
        }
        val opening = files(access).readForOpening(track("https://example.org/BK/logo.miniusf"), null)
        assertTrue(opening is TrackFiles.Opening.Files)
        assertEquals(listOf("bk64.usflib"), (opening as TrackFiles.Opening.Files).companions.map { it.first })
        assertSame(library, opening.companions.single().second)
    }

    @Test
    fun `a read-ahead copy is not read again, only a USF track's library is`() = runBlocking {
        val main = usfTrack()
        val access = Access(main).apply { usfReferences = mapOf(main to listOf("bk64.usflib")) }
        files(access).readForOpening(track("https://example.org/BK/logo.miniusf"), main)
        assertEquals(listOf("fetch:https://example.org/BK/bk64.usflib"), access.calls)

        val plain = Access(payload)
        val opening = files(plain).readForOpening(track("https://example.org/tune.mod"), payload)
        assertSame(payload, (opening as TrackFiles.Opening.Files).bytes)
        assertTrue(plain.calls.isEmpty())
    }

    @Test
    fun `an unreadable track or an oversized library says which it was`() = runBlocking {
        val gone = Access(payload).apply { fetched = null }
        assertEquals(TrackFiles.Opening.Unreadable, files(gone).readForOpening(track("https://example.org/gone.mod"), null))

        val main = usfTrack()
        val huge = Access(main).apply { usfReferences = mapOf(main to listOf("big.usflib")) }
        val opening = TrackFiles(huge, Dispatchers.Unconfined) {}.let { files ->
            huge.onFetch = { url -> if (url.endsWith(".usflib")) huge.fetched = ByteArray(33 * 1024 * 1024) }
            files.readForOpening(track("https://example.org/N64/t.miniusf"), null)
        }
        assertEquals(TrackFiles.Opening.LibraryTooLarge("big.usflib"), opening)
    }

    @Test
    fun `a local USF track reads its library from the same folder and reports one that is missing`() = runBlocking {
        val main = usfTrack()
        val library = usfTrack().also { it[15] = 2 }
        val id = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2Flogo.miniusf"
        val access = Access(main).apply {
            usfReferences = mapOf(main to listOf("bk64.usflib"))
            siblings[id to "bk64.usflib"] = library
        }
        val files = files(access)
        val found = files.usfCompanions(id, main)
        assertEquals(listOf("bk64.usflib"), found.files.map { it.first })
        assertSame(library, found.files.single().second)
        assertTrue(found.complete)

        access.siblings.clear()
        val missing = files.usfCompanions(id, main)
        assertTrue(missing.files.isEmpty())
        assertFalse(missing.complete)
        assertEquals(listOf("sibling:bk64.usflib", "sibling:bk64.usflib"), access.calls)
    }

    @Test
    fun `one pass reads a library its tunes share once and still sees one that is gone`() = runBlocking {
        val base = "https://example.org/BK/"
        val library = usfTrack().also { it[15] = 3 }
        val tunes = (1..20).map { "$base$it.miniusf" to usfTrack().also { b -> b[14] = it.toByte() } }
        val access = Access(payload).apply {
            usfReferences = tunes.associate { it.second to listOf("bk64.usflib") } + (library to emptyList())
            tunes.forEach { (url, bytes) -> cachedFiles[url] = bytes }
            cachedFiles[base + "bk64.usflib"] = library
        }
        val files = files(access)
        val pass = TrackFiles.UsfCacheCheck()
        assertTrue(tunes.all { (url, _) -> files.completeUsfCache(url, pass) })
        assertEquals(1, access.cacheReads.count { it.endsWith(".usflib") })
        assertEquals(20 + 1, access.namings)

        access.cachedFiles.remove(base + "bk64.usflib")
        access.cacheReads.clear()
        val next = TrackFiles.UsfCacheCheck()
        assertFalse(tunes.any { (url, _) -> files.completeUsfCache(url, next) })
        assertEquals(1, access.cacheReads.count { it.endsWith(".usflib") })
        assertTrue(access.calls.isEmpty())
    }

    @Test
    fun `USF cache availability follows the shared library without accessing the network`() = runBlocking {
        val base = "https://example.org/N64/"
        val track = ByteArray(16).apply { "PSF!".encodeToByteArray().copyInto(this) }
        val library = track.copyOf()
        val access = Access(track).apply {
            usfReferences = mapOf(track to listOf("score.usflib"))
            cachedFiles[base + "first.miniusf"] = track
            cachedFiles[base + "second.miniusf"] = track
            cachedFiles[base + "score.usflib"] = library
        }
        val files = files(access)
        assertTrue(files.completeUsfCache(base + "first.miniusf"))
        assertTrue(files.completeUsfCache(base + "second.miniusf"))
        access.cachedFiles.remove(base + "score.usflib")
        assertFalse(files.completeUsfCache(base + "first.miniusf"))
        assertFalse(files.completeUsfCache(base + "second.miniusf"))
        assertTrue(access.calls.isEmpty())
    }

    @Test
    fun `LHA companions preserve the member directory and run on the archive dispatcher`() = runBlocking {
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { archiveWork ->
            val archiveThread = withContext(archiveWork) { Thread.currentThread() }
            val access = Access(payload)
            val path = "Game/Title.lha/Music/mdat.song"
            val files = TrackFiles(access, archiveWork) { error("Companions must not refresh") }
            val result = files.companions(track("unexotica://$path"))
            assertEquals("smpl.song", result.single().first)
            assertSame(payload, result.single().second)
            assertSame(archiveThread, access.extractThread)
            assertEquals(listOf("fetch:${UnExoticA.archiveUrlFor(path)}", "extract:Music/smpl.song"), access.calls)
            access.calls.clear()
            access.extracted = null
            assertTrue(files.companions(track("unexotica://$path")).isEmpty())
            assertTrue(access.calls.none { it.startsWith("missing:") })
        }
    }

    @Test
    fun `a document companion can be requested by display name even when its URI is opaque`() = runBlocking {
        val access = Access(payload)
        val id = "content://music/document/42"
        val result = files(access).companions(track(id, "mdat.song"))
        assertEquals("smpl.song", result.single().first)
        assertSame(payload, result.single().second)
        assertEquals(listOf("companions:$id"), access.calls)
        assertNotSame(Thread.currentThread(), access.readThread)
    }

    @Test
    fun `the URI can request a companion even when the title cannot and unsupported sources are skipped`() = runBlocking {
        val access = Access(payload)
        assertEquals(1, files(access).companions(track("https://example.org/mdat.song", "Song")).size)
        access.calls.clear()
        assertTrue(files(access).companions(track("file:///Music/mdat.song")).isEmpty())
        assertTrue(files(access).companions(track("unexotica://Game/mdat.song")).isEmpty())
        assertTrue(access.calls.isEmpty())
    }
}
