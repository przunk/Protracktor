// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.przunk.protracktor.Appearance
import com.przunk.protracktor.data.ProtracktorDatabase
import com.przunk.protracktor.engine.ShadowNativeEngine
import com.przunk.protracktor.net.Amp
import java.time.Duration
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers

/**
 * From one tune to the next through the real controller, down to the native calls (C155): what is read, and
 * what everyone who follows the state is told on the way. The dice is given its picks, since no index is here.
 */
@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en", shadows = [ShadowNativeEngine::class])
class NextTuneControllerTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var controller: PlaybackController
    private val now get() = controller.state.value

    /** Names of the files read, in order, whether ahead or for playing. */
    private val reads = Collections.synchronizedList(mutableListOf<String>())
    /** AMP is asked for a tune by its number, which here is its place in this list. */
    private val amp = listOf("MOD.a.gz", "MOD.b.gz", "MOD.c.gz", "MOD.d.gz")
    /** A file that waits here is on its way for as long as the test says. */
    private val gates = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val missing = ConcurrentHashMap.newKeySet<String>()
    private val seen = Collections.synchronizedList(mutableListOf<PlayerUiState>())

    @Before fun start() {
        ShadowNativeEngine.reset()
        // The app's own, given at installation; without it nothing here may listen for unplugged headphones.
        shadowOf(app).grantPermissions("${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        Appearance.selectCacheAhead(app, CacheAhead.OFF)
        clearHistory()
        controller = PlaybackController.get(app)
        await { now.restored && controller.browse.value.knowsWhatIsHeld }
        val real = ReflectionHelpers.getField<TrackFiles.Access>(controller, "trackFileAccess")
        val files = object : TrackFiles.Access by real {
            override suspend fun fetch(url: String): ByteArray? {
                val name = url.substringAfterLast('/').let { if (url == Amp.downloadUrl(it.toLongOrNull() ?: 0)) amp[it.toInt() - 1] else it }
                reads += name
                gates[name]?.await()
                return if (name in missing) null else contents(name)
            }
            override suspend fun fetchBounded(url: String, maxBytes: Int) = fetch(url)
            override fun ampModuleId(path: String) = (amp.indexOf(path.substringAfterLast('/')) + 1L).takeIf { it > 0 }
            override fun usfLibraryNames(bytes: ByteArray) =
                if (bytes.contentEquals(contents("logo.miniusf"))) listOf("game.usflib") else emptyList()
        }
        // The read-ahead asks the field each time, so it goes through these too.
        ReflectionHelpers.setField(controller, "trackFiles", TrackFiles(files, Dispatchers.IO) {})
    }

    @After fun stop() {
        val scope = ReflectionHelpers.getField<CoroutineScope>(controller, "scope")
        scope.cancel()
        await { scope.coroutineContext[Job]!!.isCompleted }
        controller.release()
        ReflectionHelpers.getField<ExecutorCoroutineDispatcher>(controller, "backgroundWork").close()
        ReflectionHelpers.getField<ExecutorCoroutineDispatcher>(controller, "scanWork").close()
        ReflectionHelpers.setStaticField(PlaybackController::class.java, "instance", null)
        clearHistory()
        ProtracktorDatabase.of(app).close()
    }

    /** The database is one for the whole run, and what is played here is no other test's business. */
    private fun clearHistory() { ProtracktorDatabase.of(app).writableDatabase.delete("play_history", null, null) }

    private fun contents(name: String): ByteArray =
        (if (name.endsWith("usf") || name.endsWith("usflib")) "PSF!" else "tune").encodeToByteArray() + name.encodeToByteArray()

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000L
        while (System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(2)
        }
        throw IllegalStateException("not reached: ${now.current?.title} playing=${now.playing} loading=${now.loadingTrack} said=${now.message?.text} " +
            "reads=$reads held=${held()} opened=${ShadowNativeEngine.opened}", failure())
    }

    /** What the player's own work ran into. It is caught and logged, so a test has to look there. */
    private fun failure(): Throwable? = ShadowLog.getLogsForTag("Protracktor").mapNotNull { it.throwable }.lastOrNull()

    /** Lets [ms] pass on the main thread's clock, which otherwise stands still. */
    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun track(name: String) = TrackRef("https://files.test/$name", name, fileName = name, author = "Someone")
    private val tunes = listOf("a.mod", "b.mod", "c.mod", "d.mod").map(::track)
    private fun roll(picks: List<TrackRef> = tunes) = ReflectionHelpers.callInstanceMethod<Unit>(controller, "startRandomSession",
        ReflectionHelpers.ClassParameter.from(List::class.java, picks))

    private fun held(): Set<String> = ReflectionHelpers.getField<Map<String, ByteArray>>(
        ReflectionHelpers.getField<PlaybackReadAhead>(controller, "readAhead"), "prefetched").keys.map { it.substringAfterLast('/') }.toSet()
    private fun playing(name: String) = now.playing && now.current?.title == name

    /** Everything the state says while [step] runs, to a follower as quick as the notification's. */
    private fun watching(step: () -> Unit): List<PlayerUiState> {
        seen.clear()
        val follower = CoroutineScope(Dispatchers.Unconfined).launch { controller.state.collect { seen += it } }
        step()
        follower.cancel()
        return seen.toList()
    }

    /** Pause stays, nothing says "Loading…", and there is a tune on screen all the way. */
    private fun assertSteady(states: List<PlayerUiState>) {
        assertTrue("nothing was seen", states.size > 1)
        states.forEach {
            val at = "${it.current?.title} playing=${it.playing} loading=${it.loadingTrack} slow=${it.loadingSlow}"
            assertTrue("Pause went away: $at", it.playingShown)
            assertFalse("said to be loading: $at", it.loadingShown)
            assertFalse("said to be loading: $at", NowPlayingText.subtitle(it, "Loading…", "Idle") == "Loading…")
            assertNotNull("no tune", it.current)
        }
    }

    @Test fun `Next in Random plays the pick read ahead at once, and nothing blinks (C155)`() {
        roll()
        await { playing("a.mod") && held() == setOf("b.mod", "c.mod", "d.mod") }
        assertSteady(watching { controller.nextFile(); await { playing("b.mod") } })
        assertEquals("what was read ahead was read again", listOf("a.mod", "b.mod", "c.mod", "d.mod"), reads.sorted())
        // And so on, for as many as were ready.
        await { held() == setOf("c.mod", "d.mod") }
        assertSteady(watching { controller.nextFile(); await { playing("c.mod") } })
        assertEquals(4, reads.size)
    }

    @Test fun `a pick from AMP plays at once as well (B81)`() {
        assumeTrue("an AMP-enabled build; listed in app/src/test/amp-enabled-only.txt", Amp.ENABLED)
        roll(amp.map { TrackRef("amp://S/Someone/$it", it, fileName = it, author = "Someone") })
        await { playing("MOD.a.gz") && held() == amp.drop(1).toSet() }
        assertSteady(watching { controller.nextFile(); await { playing("MOD.b.gz") } })
        assertEquals("what was read ahead was read again", amp, reads.toList())
    }

    @Test fun `under Not heard yet Next looks first, and does not blink either`() {
        controller.setRandomUnheard(true)
        roll()
        await { playing("a.mod") && held() == setOf("b.mod", "c.mod", "d.mod") }
        assertSteady(watching { controller.nextFile(); await { playing("b.mod") } })
        assertEquals(4, reads.size)
    }

    @Test fun `Next through a list does not blink either`() {
        controller.playFromResults(tunes, 0)
        await { playing("a.mod") && held() == setOf("b.mod") }
        assertSteady(watching { controller.nextFile(); await { playing("b.mod") } })
        assertEquals(1, reads.count { it == "b.mod" })
    }

    @Test fun `a pick that is not here yet is said to be loading once the wait has lasted`() {
        val arriving = CompletableDeferred<Unit>().also { gates["b.mod"] = it }
        roll()
        await { playing("a.mod") && held() == setOf("c.mod", "d.mod") }
        controller.nextFile()
        await { now.current?.title == "b.mod" }
        pass(LoadingMark.SHOWN_AFTER_MS - 1)
        assertTrue(now.loadingTrack)
        assertTrue(now.playingShown)
        assertFalse(now.loadingShown)
        pass(1)
        assertTrue(now.loadingShown)
        assertFalse(now.playingShown)
        val states = watching { arriving.complete(Unit); await { playing("b.mod") } }
        assertTrue("said to be loading while it played", states.none { it.playing && it.loadingTrack })
        assertFalse(now.loadingTrack)
        assertFalse(now.loadingShown)
        assertFalse("the next wait would start already said", now.loadingSlow)
    }

    @Test fun `Next over a pick still on its way is one wait`() {
        listOf("b.mod", "c.mod").forEach { gates[it] = CompletableDeferred() }
        roll()
        await { playing("a.mod") && held() == setOf("d.mod") }
        controller.nextFile()
        await { now.current?.title == "b.mod" }
        pass(LoadingMark.SHOWN_AFTER_MS - 100)
        val states = watching { controller.nextFile(); await { now.current?.title == "c.mod" } }
        assertTrue("the wait broke off in between", states.all { it.loadingTrack })
        assertFalse(now.loadingShown)
        pass(100)
        assertTrue("the wait began again", now.loadingShown)
        gates.getValue("c.mod").complete(Unit)
        await { playing("c.mod") }
        assertEquals(listOf("a.mod", "c.mod"), ShadowNativeEngine.opened.toList())
    }

    @Test fun `a USF tune counts as loading until its library is here`() {
        val library = CompletableDeferred<Unit>().also { gates["game.usflib"] = it }
        controller.playFromResults(listOf(track("logo.miniusf")), 0)
        await { "game.usflib" in reads }
        pass(LoadingMark.SHOWN_AFTER_MS)
        assertTrue(now.loadingShown)
        library.complete(Unit)
        await { playing("logo.miniusf") }
        assertFalse(now.loadingTrack)
    }

    @Test fun `a pick that cannot be read is passed over without a gap`() {
        missing += "b.mod"
        roll()
        await { playing("a.mod") && held() == setOf("c.mod", "d.mod") }
        val states = watching { controller.nextFile(); await { playing("c.mod") } }
        assertTrue("neither playing nor on its way", states.all { it.playingShown || it.loadingShown })
        assertFalse(now.loadingTrack)
        assertEquals(listOf("a.mod", "c.mod"), ShadowNativeEngine.opened.toList())
    }

    @Test fun `a tune in a list that cannot be read ends its loading and says why`() {
        missing += "a.mod"
        controller.playFromResults(tunes, 0)
        await { now.message != null && !now.loadingTrack }
        assertFalse(now.playingShown)
        assertFalse(now.loadingShown)
        assertEquals("a.mod", now.current?.title)
    }

    @Test fun `while a pick is on its way Pause calls it off, and Play from a headset does not`() {
        val arriving = CompletableDeferred<Unit>().also { gates["b.mod"] = it }
        roll()
        await { playing("a.mod") && held() == setOf("c.mod", "d.mod") }
        controller.nextFile()
        await { now.current?.title == "b.mod" }
        controller.togglePlayPauseTo(play = true)
        assertTrue("Play called it off", now.loadingTrack)
        controller.togglePlayPause()
        assertFalse(now.loadingTrack)
        assertFalse(now.playingShown)
        arriving.complete(Unit)
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(2) }
        assertFalse(now.playing)
        assertEquals(listOf("a.mod"), ShadowNativeEngine.opened.toList())
    }

    @Test fun `a tune that ends moves Random on by one, however often the end is looked at (C35)`() {
        roll()
        await { playing("a.mod") && held().size == 3 }
        val arriving = CompletableDeferred<Unit>().also { gates["b.mod"] = it }
        ShadowNativeEngine.ended += "a.mod"
        repeat(10) { pass(200) }
        arriving.complete(Unit)
        await { playing("b.mod") }
        repeat(10) { pass(200) }
        assertTrue(playing("b.mod"))
        assertEquals(listOf("a.mod", "b.mod"), ShadowNativeEngine.opened.toList())
    }
}
