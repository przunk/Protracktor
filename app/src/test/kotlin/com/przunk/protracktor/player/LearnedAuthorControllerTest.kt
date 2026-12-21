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
 * B76: what the real controller keeps of a tune's author once its file is opened. Called at the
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

    private fun open(ref: TrackRef, described: Map<String, String>, songdbAuthor: String?): TrackRef =
        ReflectionHelpers.callInstanceMethod(controller, "adoptTitleFrom",
            ReflectionHelpers.ClassParameter.from(Map::class.java, described),
            ReflectionHelpers.ClassParameter.from(SongDbMetadata.Entry::class.java,
                songdbAuthor?.let { SongDbMetadata.Entry("0123456789ab", it, "", "", "") }),
            ReflectionHelpers.ClassParameter.from(TrackRef::class.java, ref))

    private val store get() = ReflectionHelpers.getField<com.przunk.protracktor.data.LibraryStore>(controller, "store")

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
