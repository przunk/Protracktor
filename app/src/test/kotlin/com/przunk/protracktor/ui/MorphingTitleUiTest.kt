// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import com.przunk.protracktor.player.JustLearned
import com.przunk.protracktor.player.PlayQueue
import com.przunk.protracktor.player.PlayerUiState
import com.przunk.protracktor.player.TrackRef
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** B80: when a title morphs, and when it must not. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], qualifiers = "en-w360dp-h800dp-xhdpi")
class MorphingTitleUiTest {
    private class Host : org.junit.rules.ExternalResource() {
        lateinit var controller: ActivityController<ComponentActivity>
        override fun before() { controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible() }
        override fun after() { controller.close() }
    }
    private val host = Host()
    @get:Rule val compose: ComposeContentTestRule = AndroidComposeTestRule(host) { host.controller.get() }
    private val tune = mutableStateOf("a")
    private val title = mutableStateOf("elysium.mod")
    private val learned = mutableStateOf<JustLearned?>(null)
    private val listed = mutableStateOf(true)
    private var running: RunningMorph? = null
    private val line = mutableStateOf("Jester")
    private val animates = mutableStateOf(true)
    private var passing: RunningLine? = null

    private fun frame(ms: Long) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(ms)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun show() {
        compose.mainClock.autoAdvance = false
        compose.setContent { MaterialTheme { CompositionLocalProvider(LocalJustLearned provides learned.value) {
            if (listed.value) Column {
                val morph = rememberTitleMorph(tune.value, title.value)
                running = morph
                MorphingTitle(title.value, morph)
                LineUnderTitle(line.value, rememberLineChange(tune.value, line.value, animates.value).also { passing = it })
            }
        } } }
        frame(100)
    }

    @Test fun `a title just learned morphs for a second, and a reader has it at once`() {
        show()
        assertNull(running)
        learned.value = JustLearned("a")
        title.value = "Elysium"
        frame(100)
        val morph = requireNotNull(running)
        assertEquals("elysium.mod" to "Elysium", morph.from to morph.to)
        assertTrue("${morph.progress}", morph.progress in .01f..<.5f)
        compose.onNodeWithText("Elysium").assertExists()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).assertCountEquals(2)
        frame(1_100)
        assertEquals(1f, morph.progress, 0f)
    }

    /** Compose hands the phone's own setting to an animation as this scale. */
    @Test fun `with animations off the title is there at the first frame`() {
        fun frames(scale: Float): Int = runBlocking {
            var count = 0
            val clock = object : MonotonicFrameClock {
                override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(++count * 16_000_000L)
            }
            val setting = object : MotionDurationScale { override val scaleFactor = scale }
            val morph = RunningMorph("elysium.mod", "Elysium")
            withContext(clock + setting) { morph.run() }
            assertEquals(1f, morph.progress, 0f)
            count
        }
        assertEquals(1, frames(0f))
        assertTrue("${frames(1f)}", frames(1f) in 60..66)
    }

    @Test fun `a known title reaching a list being opened does not`() {
        show()
        title.value = "Elysium"
        frame(100)
        assertNull("nothing was learned", running)
        learned.value = JustLearned("b")
        title.value = "Elysium II"
        frame(100)
        assertNull("another tune was", running)
    }

    @Test fun `neither does another tune in the same place, nor the same one coming back to the screen`() {
        show()
        learned.value = JustLearned("b")
        tune.value = "b"
        title.value = "Space Debris"
        frame(100)
        assertNull(running)
        listed.value = false
        frame(100)
        title.value = "Space Debris, learned"
        listed.value = true
        frame(100)
        assertNull(running)
    }

    /** What of the line now on the screen is not seen in full, and how much of it is. */
    private fun faint(): List<Pair<String, Float>> {
        val drawn = compose.onNodeWithText(line.value, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].single()
        return drawn.spanStyles.map { drawn.text.substring(it.start, it.end) to it.item.color.alpha }
    }
    private val leaving get() = compose.onAllNodesWithTag("line-leaving", useUnmergedTree = true)

    @Test fun `what the line said stays while the title morphs, and only the year comes in (C156)`() {
        line.value = "Jester · Amiga"
        show()
        learned.value = JustLearned("a")
        title.value = "Elysium"
        line.value = "Jester · Amiga · 1992"
        val year = mutableListOf<Float>()
        repeat(30) {
            frame(16)
            val now = faint()
            assertTrue("went out: $now", now.all { it.first == " · 1992" })
            year += now.singleOrNull()?.second ?: 1f
            leaving.assertCountEquals(0)
        }
        assertNotNull(running)
        assertTrue("there at once: $year", year.first() < .2f)
        assertEquals("not steadily", year.sorted(), year)
        assertEquals("never whole", 1f, year.last(), 0f)
    }

    @Test fun `Now Playing keeps its line too, and only the year comes in`() {
        val state = mutableStateOf(PlayerUiState(queue = PlayQueue(listOf(TrackRef("a", "elysium.mod", fileName = "elysium.mod", author = "Jester"))).startAt(0)))
        compose.mainClock.autoAdvance = false
        compose.setContent { MaterialTheme { NowPlaying(state.value, onSeek = {}, onShowInPlaylist = {}, onShowNeighbours = {},
            onShareFile = {}, onShareAudio = {}, onShareLink = {}) } }
        frame(100)
        state.value = state.value.copy(metadata = mapOf("year" to "1992"))
        frame(200)
        val about = compose.onNodeWithTag("now-playing-about", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].single()
        assertEquals("Jester · Amiga · 1992", about.text)
        assertEquals(listOf(" · 1992"), about.spanStyles.map { about.text.substring(it.start, it.end) })
    }

    @Test fun `a line that says the same takes no part in the morph`() {
        show()
        learned.value = JustLearned("a")
        title.value = "Elysium"
        repeat(12) { frame(100); assertEquals(emptyList<Any>(), faint()); assertNull(passing) }
    }

    @Test fun `another author comes in as the old one goes`() {
        line.value = "Unknown · Amiga"
        show()
        line.value = "Jester · Amiga · 1992"
        repeat(20) {
            frame(16)
            val change = requireNotNull(passing)
            leaving.assertCountEquals(if (change.leaving > 0f) 1 else 0)
            assertEquals(line.value, faint().single().first)
        }
        frame(200)
        leaving.assertCountEquals(0)
        assertEquals(emptyList<Any>(), faint())
    }

    @Test fun `a line overtaken on its way in goes from where it was`() {
        show()
        line.value = "Loading…"
        frame(200)
        val reached = requireNotNull(passing).coming
        assertTrue("$reached", reached in .1f..<.5f)
        line.value = "Jester · 1992"
        frame(16)
        // It may have gone on coming in for a frame or two before it was overtaken.
        val goes = requireNotNull(passing).leaving
        assertTrue("flashed up from $reached to $goes", goes <= reached + .15f)
    }

    @Test fun `a list being opened gets its better lines at once, and another tune its own`() {
        animates.value = false
        show()
        line.value = "Jester · Amiga"
        frame(16)
        assertNull(passing)
        assertEquals(emptyList<Any>(), faint())
        animates.value = true
        tune.value = "b"
        line.value = "Purple Motion"
        frame(16)
        assertNull(passing)
        assertEquals(emptyList<Any>(), faint())
    }
}
