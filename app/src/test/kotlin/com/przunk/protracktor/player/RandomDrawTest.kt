// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.player

import android.app.Application
import android.os.Looper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import androidx.test.core.app.ApplicationProvider
import com.przunk.protracktor.Appearance
import com.przunk.protracktor.net.Amp
import com.przunk.protracktor.data.ProtracktorDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.util.ReflectionHelpers

/** B76: Random looks for a tune before it stops the one playing. Real controller and SQLite, no audio. */
@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en")
class RandomDrawTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var controller: PlaybackController
    private val state get() = ReflectionHelpers.getField<MutableStateFlow<PlayerUiState>>(controller, "_state")
    private fun track(name: String) = TrackRef("content://manual.queue.test/$name.mod", name, author = "Known author")
    private val tracks = listOf("A", "B", "C").map(::track)

    @Before fun start() {
        // An earlier trial's user preference must never override the compiled catalogue gate.
        app.getSharedPreferences("protracktor_preferences", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("amp_enabled", false).remove("random_unheard").commit()
        Amp.access.setEnabled(true)
        Appearance.selectCacheAhead(app, CacheAhead.OFF)
        // The process keeps one database, so the last test's heard tunes would still be heard here.
        ProtracktorDatabase.of(app).writableDatabase.delete("play_history", null, null)
        open()
    }

    private fun open() {
        controller = PlaybackController.get(app)
        await { controller.state.value.restored && controller.browse.value.knowsWhatIsHeld }
        val before = state.value
        val queue = PlayQueue(tracks).startAt(1)
        state.value = before.copy(queue = queue,
            playback = ActiveQueue(QueueSource.Playlist(before.activePlaylistId), queue),
            playing = true, positionSeconds = 12.5, metadata = mapOf("title" to "B"))
    }

    @After fun stop() = close()

    private fun close() {
        Amp.access.setEnabled(true)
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
        val now = state.value
        fail("Controller did not reach the expected host state: said=${now.message?.text} rolling=${now.rolling} " +
            "loading=${now.loadingTrack} playing=${now.playing} picks=${now.randomPicks.map { it.title }} at=${now.randomIndex}")
    }

    private val session get() = ReflectionHelpers.getField<Long>(controller, "randomSession")
    private val epoch get() = ReflectionHelpers.getField<Long>(controller, "playbackEpoch")

    /** One playable row whose address opens nothing, so a pick is made and no network is asked. */
    private fun index() {
        val db = ProtracktorDatabase.of(app).writableDatabase
        db.execSQL("INSERT INTO catalogues(id, display_name, indexed_at) VALUES('draw-test', 'Draw test', 1)")
        db.execSQL("INSERT INTO catalogue_tracks(catalogue_id, path, format, author, title, size) " +
            "VALUES('draw-test', 'content://random.draw.test/pick.mod', 'Protracker', 'Someone', 'pick.mod', 1)")
    }
    /**
     * Runs [block] while a draw is under way. Every IO thread is held, because a query quick enough
     * answers before `withContext` suspends, and then there is no "during" to look at.
     */
    private fun duringDraw(start: () -> Unit, block: () -> Unit) {
        val threads = maxOf(64, Runtime.getRuntime().availableProcessors())
        val held = CountDownLatch(threads)
        val release = CountDownLatch(1)
        val holders = CoroutineScope(Dispatchers.IO)
        repeat(threads) { holders.launch { held.countDown(); release.await() } }
        try {
            assertTrue(held.await(10, TimeUnit.SECONDS))
            start()
            assertTrue(state.value.rolling)
            block()
        } finally {
            release.countDown()
        }
    }
    private fun drawn() = await { !state.value.rolling && !state.value.loadingTrack }
    /**
     * The one pick opens nothing, so the dice walks past it, drawing the same row again, until it
     * gives up. Only then is the list still; looking earlier sees one pick or several.
     */
    private fun settled() = await {
        state.value.message?.text == app.getString(com.przunk.protracktor.R.string.notice_random_gave_up) &&
            !state.value.loadingTrack && !state.value.rolling
    }
    private fun assertUntouched(before: PlayerUiState) {
        assertEquals(before.current, state.value.current)
        assertEquals(before.activePlayback, state.value.activePlayback)
        assertTrue(state.value.playing)
        assertEquals(12.5, state.value.positionSeconds, 0.0)
        assertEquals(before.metadata, state.value.metadata)
    }

    @Test fun `with nothing indexed the music goes on and the reason is said`() {
        val before = state.value
        duringDraw(controller::openRandom) { assertUntouched(before) }
        drawn()
        assertUntouched(before)
        assertTrue(state.value.randomExhausted)
        assertEquals(app.getString(com.przunk.protracktor.R.string.notice_random_nothing_indexed), state.value.message!!.text)
        assertEquals(0L, session)
    }

    @Test fun `a first entry that found nothing draws again on the next one`() {
        controller.openRandom()
        drawn()
        index()
        controller.openRandom()
        settled()
        assertEquals(9, state.value.randomPicks.size)
        assertEquals(setOf("pick.mod"), state.value.randomPicks.map { it.title }.toSet())
        assertEquals(1L, session)
        assertFalse(state.value.randomExhausted)
    }

    @Test fun `the tune plays on during the draw and gives way to the pick`() {
        index()
        val before = state.value
        duringDraw(controller::openRandom) { assertUntouched(before) }
        await { state.value.randomPicks.isNotEmpty() }
        assertEquals("content://random.draw.test/pick.mod", state.value.current!!.id)
        assertTrue(state.value.randomMode)
        assertFalse(state.value.rolling)
    }

    @Test fun `a reroll that finds nothing keeps the Random list it had`() {
        index()
        controller.openRandom()
        settled()
        ProtracktorDatabase.of(app).writableDatabase.execSQL("DELETE FROM catalogue_tracks")
        val before = state.value
        controller.playRandom()
        drawn()
        assertEquals(before.randomPicks, state.value.randomPicks)
        assertEquals(before.activePlayback, state.value.activePlayback)
        assertEquals(1L, session)
    }

    @Test fun `something else started during the draw wins`() {
        index()
        duringDraw(controller::openRandom) { controller.playAt(0) }
        drawn()
        assertEquals("A", state.value.current!!.title)
        assertFalse(state.value.randomMode)
        assertTrue(state.value.randomPicks.isEmpty())
        assertEquals(0L, session)
    }

    /** B76 review: the draw is called off at once, so a filter changed then does not bring Random back. */
    @Test fun `something else started during the draw stays, whatever the filter does next`() {
        index()
        duringDraw(controller::openRandom) {
            controller.playAt(0)
            assertFalse(state.value.rolling)
            controller.setRandomUnheard(true)
            assertFalse(state.value.rolling)
        }
        drawn()
        repeat(40) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertEquals("A", state.value.current!!.title)
        assertFalse(state.value.randomMode)
        assertEquals(0L, session)
    }

    @Test fun `pausing during the draw calls it off`() {
        index()
        var at = 0L
        duringDraw(controller::openRandom) {
            controller.pause()
            assertFalse(state.value.rolling)
            at = epoch
        }
        repeat(40) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertEquals("B", state.value.current!!.title)
        assertEquals(at, epoch)
        assertEquals(0L, session)
    }

    @Test fun `the tune ending during the draw waits for what the draw finds`() {
        val before = state.value
        duringDraw(controller::openRandom) {
            ReflectionHelpers.callInstanceMethod<Unit>(controller, "handleTrackEnded",
                ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, true))
            assertUntouched(before)
        }
        drawn()
        ReflectionHelpers.callInstanceMethod<Unit>(controller, "handleTrackEnded",
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, true))
        assertEquals("C", state.value.current!!.title)
    }

    @Test fun `a filter changed during the draw draws again under the new one`() {
        index()
        duringDraw(controller::openRandom) {
            controller.setRandomScope(RandomScope.OnPlatform("c64"))
            assertTrue(state.value.rolling)
        }
        drawn()
        assertTrue(state.value.randomPicks.isEmpty())
        assertEquals(app.getString(com.przunk.protracktor.R.string.notice_random_nothing_for_platform), state.value.message!!.text)
        assertEquals("B", state.value.current!!.title)
    }

    // --- "Not heard yet" (stage 3) ---

    private fun string(id: Int) = app.getString(id)
    private fun address(name: String) = "content://random.draw.test/$name.mod"
    private fun index(vararg names: String) {
        val db = ProtracktorDatabase.of(app).writableDatabase
        db.execSQL("INSERT OR IGNORE INTO catalogues(id, display_name, indexed_at) VALUES('draw-test', 'Draw test', 1)")
        for (name in names) db.execSQL("INSERT INTO catalogue_tracks(catalogue_id, path, format, author, title, size) " +
            "VALUES('draw-test', '${address(name)}', 'Protracker', 'Someone', '$name.mod', 1)")
    }
    private fun hear(vararg names: String) = kotlinx.coroutines.runBlocking {
        val store = com.przunk.protracktor.data.HistoryStore(app)
        for (name in names) { store.record(address(name), name, "", "$name.mod", "", 0); store.qualify(address(name)) }
    }
    private fun drawnTitles() = state.value.randomPicks.map { it.title }.toSet()
    private fun said(id: Int) = await { state.value.message?.text == string(id) && !state.value.rolling && !state.value.loadingTrack }
    /** Random after its picks would not open, with the last one made to play. */
    private fun playingRandom() {
        controller.openRandom()
        settled()
        state.value = state.value.copy(playing = true, positionSeconds = 12.5, message = null)
    }

    @Test fun `heard tunes are drawn until the switch, and then left out`() {
        index("heard-1", "fresh", "heard-2"); hear("heard-1", "heard-2")
        controller.openRandom()
        settled()
        assertEquals(setOf("heard-1.mod", "fresh.mod", "heard-2.mod"), drawnTitles())
        controller.setRandomUnheard(true)
        state.value = state.value.copy(message = null)
        controller.playRandom()
        settled()
        assertEquals(setOf("fresh.mod"), drawnTitles())
    }

    @Test fun `with everything heard the music goes on, and the notice can include heard tunes`() {
        index("one", "two"); hear("one", "two")
        controller.setRandomUnheard(true)
        val before = state.value
        controller.openRandom()
        said(com.przunk.protracktor.R.string.notice_random_all_heard)
        assertUntouched(before)
        assertTrue(state.value.randomExhausted && state.value.randomAllHeard)
        assertEquals(string(com.przunk.protracktor.R.string.random_play_heard_anyway), state.value.message!!.actionLabel)
        state.value.message!!.action!!()
        settled()
        assertEquals(setOf("one.mod", "two.mod"), drawnTitles())
        assertFalse(controller.browse.value.randomUnheard)
        assertFalse(Appearance.randomUnheard(app))
    }

    @Test fun `an empty filter is not called heard`() {
        controller.setRandomUnheard(true)
        controller.openRandom()
        said(com.przunk.protracktor.R.string.notice_random_nothing_indexed)
        assertFalse(state.value.randomAllHeard)
    }

    @Test fun `Next with nothing unheard left keeps the tune that plays`() {
        index("one")
        controller.setRandomUnheard(true)
        playingRandom()
        hear("one")
        val before = state.value
        controller.nextFile()
        said(com.przunk.protracktor.R.string.notice_random_all_heard)
        assertUntouched(before)
        assertEquals(before.randomPicks, state.value.randomPicks)
    }

    @Test fun `a tune that ends with nothing unheard left stops and says so once`() {
        index("one")
        controller.setRandomUnheard(true)
        playingRandom()
        hear("one")
        ReflectionHelpers.callInstanceMethod<Unit>(controller, "handleTrackEnded",
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, true))
        said(com.przunk.protracktor.R.string.notice_random_all_heard)
        assertFalse(state.value.playing)
        assertFalse(state.value.rolling)
    }

    @Test fun `a pick read ahead and heard since is not played`() {
        index("one", "two")
        controller.setRandomUnheard(true)
        playingRandom()
        val before = state.value.randomPicks.size
        val record = ReflectionHelpers.getField<RandomHistory>(controller, "randomHistory")
        record.changeScope()
        // Not blocking: the player's own read-ahead may hold the record, and needs this thread to let go.
        val filled = CoroutineScope(Dispatchers.Main).launch {
            record.fill(1, 1) { listOf(TrackRef(address("one"), "one.mod")) }
        }
        await { filled.isCompleted }
        assertEquals(listOf("one.mod"), record.upcoming(5).map { it.title })
        hear("one")
        controller.nextFile()
        settled()
        assertEquals(setOf("two.mod"), state.value.randomPicks.drop(before).map { it.title }.toSet())
    }

    @Test fun `the switch survives a restart, and a cleared History makes everything unheard`() {
        index("one"); hear("one")
        controller.setRandomUnheard(true)
        close()
        open()
        index("one") // the start removes a catalogue it does not know
        assertTrue(controller.browse.value.randomUnheard)
        controller.openRandom()
        said(com.przunk.protracktor.R.string.notice_random_all_heard)
        controller.clearHistory()
        said(com.przunk.protracktor.R.string.notice_history_cleared)
        controller.playRandom()
        settled()
        assertEquals(setOf("one.mod"), drawnTitles())
        assertTrue(controller.browse.value.randomUnheard)
    }

    @Test fun `switched during a draw, the same draw starts again under the switch`() {
        index("one"); hear("one")
        duringDraw(controller::openRandom) {
            controller.setRandomUnheard(true)
            assertTrue(state.value.rolling)
        }
        said(com.przunk.protracktor.R.string.notice_random_all_heard)
        assertTrue(state.value.randomPicks.isEmpty())
        assertEquals("B", state.value.current!!.title)
    }

    @Test fun `switched during a Next, it is Next again and not a new list`() {
        index("one", "two")
        controller.setRandomUnheard(true)
        playingRandom()
        hear("one", "two")
        val session = session
        duringDraw(controller::nextFile) { controller.setRandomUnheard(false); assertTrue(state.value.rolling) }
        settled()
        assertEquals(session, this.session)
    }
}
