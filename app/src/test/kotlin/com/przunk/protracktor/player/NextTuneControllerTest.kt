// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import android.os.Looper
import com.przunk.protracktor.engine.ShadowNativeEngine
import com.przunk.protracktor.net.Amp
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

/**
 * From one tune to the next through the real controller, down to the native calls (C155): what is read, and
 * what everyone who follows the state is told on the way. The dice is given its picks, since no index is here.
 */
class NextTuneControllerTest : HostPlaybackTest() {
    /** AMP is asked for a tune by its number, which here is its place in this list. */
    private val amp = listOf("MOD.a.gz", "MOD.b.gz", "MOD.c.gz", "MOD.d.gz")
    override fun nameOf(url: String) = super.nameOf(url).let { if (url == Amp.downloadUrl(it.toLongOrNull() ?: 0)) amp[it.toInt() - 1] else it }
    override fun files(real: TrackFiles.Access) = object : Files(real) {
        override fun ampModuleId(path: String) = (amp.indexOf(path.substringAfterLast('/')) + 1L).takeIf { it > 0 }
    }
    private val seen = Collections.synchronizedList(mutableListOf<PlayerUiState>())

    private val tunes = listOf("a.mod", "b.mod", "c.mod", "d.mod").map(::track)
    private fun roll(picks: List<TrackRef> = tunes) = ReflectionHelpers.callInstanceMethod<Unit>(controller, "startRandomSession",
        ReflectionHelpers.ClassParameter.from(List::class.java, picks))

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
        reads.clear()
        assertSteady(watching { controller.nextFile(); await { playing("b.mod") } })
        // And so on, for as many as were ready.
        await { held() == setOf("c.mod", "d.mod") }
        assertSteady(watching { controller.nextFile(); await { playing("c.mod") } })
        assertEquals("what was read ahead was read again", emptyList<String>(), reads.toList())
    }

    @Test fun `a pick from AMP plays at once as well (B81)`() {
        assumeTrue("an AMP-enabled build; listed in app/src/test/amp-enabled-only.txt", Amp.ENABLED)
        roll(amp.map { TrackRef("amp://S/Someone/$it", it, fileName = it, author = "Someone") })
        await { playing("MOD.a.gz") && held() == amp.drop(1).toSet() }
        reads.clear()
        assertSteady(watching { controller.nextFile(); await { playing("MOD.b.gz") } })
        assertEquals("what was read ahead was read again", emptyList<String>(), reads.toList())
    }

    @Test fun `under Not heard yet Next looks first, and does not blink either`() {
        controller.setRandomUnheard(true)
        roll()
        await { playing("a.mod") && held() == setOf("b.mod", "c.mod", "d.mod") }
        reads.clear()
        assertSteady(watching { controller.nextFile(); await { playing("b.mod") } })
        assertEquals(emptyList<String>(), reads.toList())
    }

    @Test fun `Next through a list does not blink either`() {
        controller.playFromResults(tunes, 0)
        await { playing("a.mod") && held() == setOf("b.mod") }
        reads.clear()
        assertSteady(watching { controller.nextFile(); await { playing("b.mod") } })
        assertEquals(0, reads.count { it == "b.mod" })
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
