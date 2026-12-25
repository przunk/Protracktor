// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.player

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.przunk.protracktor.Appearance
import com.przunk.protracktor.data.ProtracktorDatabase
import com.przunk.protracktor.data.SongDbMetadata
import com.przunk.protracktor.net.Modland
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.util.ReflectionHelpers

/**
 * B76, C154 and B77: what the real controller keeps of a tune -- its author, title and length -- once
 * its file is opened. Called at the
 * method a played or background-read file goes through, with what the decoder and songdb would give:
 * the host decodes no audio, so the opening itself is not run here.
 */
@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en")
class LearnedAuthorControllerTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var controller: PlaybackController
    private val state get() = ReflectionHelpers.getField<MutableStateFlow<PlayerUiState>>(controller, "_state")

    private val exp = "Spectrum/Pro Tracker 3/Macros/exp-2.pt3".let { path ->
        TrackRef(Modland.urlFor(path), "exp-2.pt3", subtitle = "Modland/Spectrum/Pro Tracker 3/Macros",
            fileName = "exp-2.pt3", author = Modland.authorKeyOf(path))
    }
    private val elysium = TrackRef("https://api.modarchive.org/downloads.php?moduleid=37812#elysium.mod", "elysium",
        subtitle = "The Mod Archive/MOD", fileName = "elysium.mod")

    @Before fun start() {
        // One database for the whole test process: earlier tests' rows would answer for these.
        ProtracktorDatabase.of(app).writableDatabase.apply {
            delete("playlist_tracks", null, null); delete("tracks", null, null); delete("play_history", null, null)
            delete("learned_lengths", null, null)
        }
        Appearance.selectCacheAhead(app, CacheAhead.OFF)
        controller = PlaybackController.get(app)
        await { controller.state.value.restored }
        val queue = PlayQueue(listOf(exp, elysium)).startAt(0)
        state.value = state.value.copy(queue = queue,
            playback = ActiveQueue(QueueSource.Playlist(state.value.activePlaylistId), queue), playing = false)
    }

    @After fun stop() {
        if (::controller.isInitialized) {
            val scope = ReflectionHelpers.getField<CoroutineScope>(controller, "scope")
            scope.cancel()
            await { scope.coroutineContext[Job]!!.isCompleted }
            controller.release()
            ReflectionHelpers.getField<ExecutorCoroutineDispatcher>(controller, "backgroundWork").close()
            ReflectionHelpers.getField<ExecutorCoroutineDispatcher>(controller, "scanWork").close()
            ReflectionHelpers.setStaticField(PlaybackController::class.java, "instance", null)
        }
        ProtracktorDatabase.of(app).close()
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(5)
        }
        fail("Controller did not reach the expected host state")
    }

    private fun open(ref: TrackRef, described: Map<String, String>, songdbAuthor: String?, lengthMs: Long = 0,
        subsongs: Int = 0): TrackRef =
        ReflectionHelpers.callInstanceMethod(controller, "adoptTitleFrom",
            ReflectionHelpers.ClassParameter.from(Map::class.java, described),
            ReflectionHelpers.ClassParameter.from(SongDbMetadata.Entry::class.java,
                songdbAuthor?.let { SongDbMetadata.Entry("0123456789ab", it, "", "", "") }),
            ReflectionHelpers.ClassParameter.from(TrackRef::class.java, ref),
            ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType, lengthMs),
            ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, subsongs))

    private fun learnt(before: PlayerUiState, after: PlayerUiState) = ReflectionHelpers.callInstanceMethod<Unit>(controller,
        "rememberLearntLength", ReflectionHelpers.ClassParameter.from(PlayerUiState::class.java, before),
        ReflectionHelpers.ClassParameter.from(PlayerUiState::class.java, after))

    /** B77: a length UADE measured while the tune played times its row, when it is the tune the file starts at. */
    @Test fun `a length measured for the starting tune reaches every list, another subsong's does not`() {
        val other = runBlocking { store.createPlaylist("Other").also { store.replaceTracks(it, listOf(elysium)) } }
        runBlocking { com.przunk.protracktor.data.HistoryStore(app).record(elysium.id, "elysium", "", "elysium.mod", "", 0) }
        state.value = state.value.copy(queue = PlayQueue(listOf(elysium)).startAt(0))
        ReflectionHelpers.setField(controller, "openMd5", "0123456789abcdef0123456789abcdef")
        ReflectionHelpers.setField(controller, "openSongLengths", emptyList<Double>())
        ReflectionHelpers.setField(controller, "openStartSubsong", 1)
        val playing = state.value.copy(metadata = mapOf("format" to "Delta Music (UADE)"), subsong = 0, durationSeconds = 0.0)
        learnt(playing, playing.copy(durationSeconds = 30.0))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0L, state.value.queue.tracks.single().lengthMs)
        val started = playing.copy(subsong = 1)
        learnt(started, started.copy(durationSeconds = 95.5))
        assertEquals(95_500L, state.value.queue.tracks.single().lengthMs)
        await { runBlocking { store.tracksIn(other) }.single().lengthMs == 95_500L }
        await { runBlocking { com.przunk.protracktor.data.HistoryStore(app).page(0, 1) }.single().lengthMs == 95_500L }
    }

    /** B77: a playlist file already on the phone is timed from the length databases, without playing it. */
    @Test fun `a file on the phone is timed from what is known of its tune`() {
        // A SID whose header starts it at its second song.
        val bytes = ByteArray(0x7C).also { "PSID".toByteArray().copyInto(it); it[0x0F] = 3; it[0x11] = 2; it[0x7B] = 42 }
        val file = java.io.File(app.filesDir, "b77.sid").apply { writeBytes(bytes) }
        // With an author, so the title pass -- which reads files of its own -- leaves these alone.
        val local = TrackRef(android.net.Uri.fromFile(file).toString(), "b77.sid", fileName = "b77.sid", author = "B77")
        val playlist = state.value.activePlaylistId
        runBlocking {
            store.replaceTracks(playlist, listOf(local))
            com.przunk.protracktor.data.LearnedLengthStore(app).remember(com.przunk.protracktor.data.Md5.of(bytes), 0, 10.0)
            com.przunk.protracktor.data.LearnedLengthStore(app).remember(com.przunk.protracktor.data.Md5.of(bytes), 1, 61.288)
        }
        // Every read the pass makes, seen: a fetch is a failure whatever it would have returned.
        val real = ReflectionHelpers.getField<TrackFiles.Access>(controller, "trackFileAccess")
        val reads = java.util.Collections.synchronizedList(mutableListOf<String>())
        val watched = object : TrackFiles.Access by real {
            override suspend fun fetch(url: String): ByteArray? { reads += "fetch:$url"; return null }
            override suspend fun fetchBounded(url: String, maxBytes: Int): ByteArray? { reads += "fetch:$url"; return null }
            override fun readDocument(id: String): ByteArray? { reads += "document:$id"; return real.readDocument(id) }
        }
        ReflectionHelpers.setField(controller, "trackFiles", TrackFiles(watched, kotlinx.coroutines.Dispatchers.IO) {})
        val unknown = java.io.File(app.filesDir, "b77.mod").apply { writeBytes(ByteArray(64) { 7 }) }
        val untimed = TrackRef(android.net.Uri.fromFile(unknown).toString(), "b77.mod", fileName = "b77.mod", author = "B77")
        state.value = state.value.copy(queue = PlayQueue(listOf(local, elysium, untimed)).startAt(1))
        ReflectionHelpers.callInstanceMethod<Unit>(controller, "resolveLengthsInBackground")
        await { state.value.queue.tracks.first().lengthMs == 61_288L }
        await { ReflectionHelpers.getField<Job?>(controller, "lengthJob")?.isCompleted == true }
        // Elysium is not on the phone: nothing fetched it, nothing timed it.
        assertEquals(0L, state.value.queue.tracks[1].lengthMs)
        await { runBlocking { store.tracksIn(playlist) }.single().lengthMs == 61_288L }
        // A file the databases do not know is read once a session, not at every change of the list.
        ReflectionHelpers.callInstanceMethod<Unit>(controller, "resolveLengthsInBackground")
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertEquals(listOf("document:${local.id}", "document:${untimed.id}"), reads.toList())
    }

    /** B77: GME or ASAP finding a tune's end while it plays times its row too, though nothing stores it by hash. */
    @Test fun `a length any backend finds for the starting tune reaches the row`() {
        val other = runBlocking { store.createPlaylist("Other").also { store.replaceTracks(it, listOf(elysium)) } }
        state.value = state.value.copy(queue = PlayQueue(listOf(elysium)).startAt(0))
        ReflectionHelpers.setField(controller, "openMd5", "0123456789abcdef0123456789abcdef")
        ReflectionHelpers.setField(controller, "openSongLengths", emptyList<Double>())
        ReflectionHelpers.setField(controller, "openStartSubsong", 0)
        val playing = state.value.copy(metadata = mapOf("format" to "NES Sound Format"), subsong = 0, durationSeconds = 0.0)
        learnt(playing, playing.copy(durationSeconds = 29.4))
        assertEquals(29_400L, state.value.queue.tracks.single().lengthMs)
        await { runBlocking { store.tracksIn(other) }.single().lengthMs == 29_400L }
        assertTrue(runBlocking { com.przunk.protracktor.data.LearnedLengthStore(app).forMd5("0123456789abcdef0123456789abcdef") }.isEmpty())
    }

    /** B77: History keeps the length a play learnt, and its rows show it. */
    @Test fun `History records a played tune's length and shows it`() {
        val writes = ReflectionHelpers.getField<HistoryWrites>(controller, "historyWrites")
        writes.record(elysium.copy(lengthMs = 222_000, subsongs = 3), writes.generation)
        await { runBlocking { com.przunk.protracktor.data.HistoryStore(app).page(0, 1) }.singleOrNull()?.lengthMs == 222_000L }
        controller.openDomain(BrowseDomain.HISTORY)
        await { controller.browse.value.tracks.singleOrNull()?.let { it.lengthMs == 222_000L && it.subsongs == 3 } == true }
    }

    /** B77: opening a tune times its row, in the list on screen and in a playlist that is not open. */
    @Test fun `what opening a tune times reaches every list`() {
        val other = runBlocking { store.createPlaylist("Other").also { store.replaceTracks(it, listOf(elysium)) } }
        state.value = state.value.copy(queue = PlayQueue(listOf(elysium)).startAt(0))
        val learnt = open(elysium, emptyMap(), null, lengthMs = 222_000, subsongs = 3)
        assertEquals(222_000L, learnt.lengthMs)
        assertEquals(3, learnt.subsongs)
        assertEquals(222_000L, state.value.queue.tracks.single().lengthMs)
        await { runBlocking { store.tracksIn(other) }.single().let { it.lengthMs == 222_000L && it.subsongs == 3 } }
    }

    private val store get() = ReflectionHelpers.getField<com.przunk.protracktor.data.LibraryStore>(controller, "store")

    /** B80: only a title read out of the file just now is new; one the row had is not, whatever else was learned. */
    @Test fun `a title just read is marked as learned, an author or a length alone is not`() {
        open(exp, mapOf("title" to exp.title), "Someone", lengthMs = 5_000)
        assertEquals(null, state.value.justLearned)
        open(elysium, mapOf("title" to "elysium (remix)"), null)
        assertEquals(setOf(elysium.id), state.value.justLearned?.at?.keys)
        assertEquals("elysium (remix)", state.value.queue.tracks[1].title)
    }

    /** C154: learned once, kept with the tune -- in a playlist that is not the open one too. */
    @Test fun `what opening a tune teaches reaches a playlist that is not open`() {
        val other = runBlocking { store.createPlaylist("Other").also { store.replaceTracks(it, listOf(elysium)) } }
        open(elysium, mapOf("title" to "elysium (remix)"), "Jester")
        await { runBlocking { store.tracksIn(other) }.single().let { it.title == "elysium (remix)" && it.author == "Jester" } }
    }

    /** C154: added again from a list that knows less, it still shows what was learned, and keeps it. */
    @Test fun `a tune added with less shows and keeps what was learned`() {
        val other = runBlocking { store.createPlaylist("Other").also { store.replaceTracks(it, listOf(elysium.copy(author = "Jester"))) } }
        val bare = elysium.copy(id = elysium.id, title = "elysium.mod")
        state.value = state.value.copy(queue = PlayQueue(listOf(exp)).startAt(0))
        controller.addToPlaylist(listOf(bare))
        await { state.value.queue.tracks.any { it.id == bare.id && it.displayAuthor == "Jester" && it.title == "elysium" } }
        await { runBlocking { store.tracksIn(other) }.single().author == "Jester" }
    }

    @Test fun `opening a tune keeps the archive's author and learns songdb's where it gave none`() {
        val pt3 = open(exp, mapOf("title" to "2DN BLIN (some rmx by Macros)", "artist" to "I PREFERE TO BE AT SHADOW"), null)
        val mod = open(elysium, mapOf("title" to "elysium"), "Jester")
        assertEquals("Macros", pt3.displayAuthor)
        assertEquals("2DN BLIN (some rmx by Macros)", pt3.title)
        assertEquals("Jester", mod.displayAuthor)
        // And it is what the queue, the playlist and the details then read.
        assertEquals(listOf("Macros", "Jester"), state.value.queue.tracks.map { it.displayAuthor })
        assertEquals(listOf("Macros", "Jester"), state.value.activePlayback.order.tracks.map { it.displayAuthor })
    }
}
