// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import com.przunk.protracktor.player.JustLearned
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
                Text("Jester", modifier = androidx.compose.ui.Modifier.comesInWith(morph))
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
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Text)).assertCountEquals(2)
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
}
