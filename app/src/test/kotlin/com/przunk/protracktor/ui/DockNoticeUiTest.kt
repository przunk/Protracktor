// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import com.przunk.protracktor.R
import com.przunk.protracktor.player.*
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

/** B79: a notice stands in the tune's place in the dock, moves nothing, and ends by itself. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], qualifiers = "en-w360dp-h800dp-xhdpi")
class DockNoticeUiTest {
    private class Host : org.junit.rules.ExternalResource() {
        lateinit var controller: ActivityController<ComponentActivity>
        override fun before() { controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible() }
        override fun after() { controller.close() }
    }
    private val host = Host()
    @get:Rule val compose: ComposeContentTestRule = AndroidComposeTestRule(host) { host.controller.get() }
    private val tune = TrackRef("song", "Battle of honour", fileName = "battle.it", author = "Treks")
    // Played from a search, so that the dock offers its heart.
    private val state = mutableStateOf(PlayerUiState(queue = PlayQueue(listOf(tune)).startAt(0), playing = true))
    private val collapsed = mutableStateOf(false)
    private val message = mutableStateOf<Message?>(null)
    private val place = mutableStateOf("playlist")
    private val calls = mutableListOf<String>()
    private fun text(id: Int) = host.controller.get().getString(id)

    private fun frame(ms: Long = 300) {
        // Compose hears of a state written here by itself only in the first test of a process.
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(ms)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun show() {
        compose.mainClock.autoAdvance = false
        compose.setContent { MaterialTheme {
            val end: (Long) -> Unit = { id -> if (message.value?.id == id) { calls += "end"; message.value = null } }
            val notice = rememberDockNotice(message.value, { calls += "undo" }, end)
            NoticeTimer(message.value, place.value, end)
            PlayerDock(state.value, onSeek = {}, onKeep = {}, onExpand = { calls += "nowPlaying" }, onBrowse = {},
                onPlayPause = {}, onPrevious = { calls += "previous" }, onPreviousFile = {}, onNext = { calls += "next" }, onNextFile = {}, onShuffle = {},
                onRepeat = {}, collapsed = collapsed.value, onCollapsedChange = { collapsed.value = it }, notice = notice)
        } }
        frame()
    }

    private fun say(said: Message) { message.value = said; frame() }
    private fun height() = compose.onNodeWithTag("player-dock").fetchSemanticsNode().size.height

    @Test fun `a notice takes the tune's place in both docks, moves nothing, and gives it back`() {
        show()
        for (small in listOf(false, true)) {
            collapsed.value = small
            frame(600)
            val before = height()
            say(Message("Added to queue: Space Debris"))
            compose.onNodeWithText("Added to queue: Space Debris").assertIsDisplayed()
            compose.onNodeWithText("Battle of honour").assertDoesNotExist()
            assertEquals(before, height())
            frame(NoticeTime.SHORT_MILLIS)
            compose.onNodeWithTag("dock-notice").assertDoesNotExist()
            compose.onNodeWithText("Battle of honour", useUnmergedTree = true).assertExists()
            assertEquals(before, height())
        }
        assertEquals(listOf("end", "end"), calls)
    }

    @Test fun `Undo is pressed in either dock, and ends its own notice`() {
        show()
        for (small in listOf(false, true)) {
            collapsed.value = small
            frame(600)
            calls.clear()
            say(Message("Removed Space Debris", PlaybackController.UNDO))
            compose.onNodeWithText(text(R.string.action_undo)).assertIsDisplayed().performTouchInput { click() }
            frame()
            assertEquals(listOf("undo", "end"), calls)
            compose.onNodeWithTag("dock-notice").assertDoesNotExist()
        }
    }

    @Test fun `what can be pressed or has gone wrong stays longer`() {
        show()
        for (long in listOf(Message("Removed", PlaybackController.UNDO), Message("Could not read it", failure = true))) {
            calls.clear()
            say(long)
            frame(NoticeTime.SHORT_MILLIS + 500)
            compose.onNodeWithText(long.text).assertIsDisplayed()
            frame(NoticeTime.LONG_MILLIS - NoticeTime.SHORT_MILLIS)
            assertEquals(listOf("end"), calls)
        }
    }

    @Test fun `pushed either way in either dock it goes, without its Undo and without changing the tune`() {
        show()
        for (small in listOf(false, true)) for (by in listOf(120f, -120f)) {
            collapsed.value = small
            frame(600)
            calls.clear()
            say(Message("Removed Space Debris", PlaybackController.UNDO))
            // Slowly, so that it is the distance that counts and not a flick.
            compose.onNodeWithTag("dock-notice").performTouchInput { swipe(center, center + Offset(by * 2, 0f), 800) }
            frame(600)
            assertEquals("small=$small by=$by", listOf("end"), calls)
            compose.onNodeWithTag("dock-notice").assertDoesNotExist()
        }
    }

    @Test fun `pushed a little it comes back, and a drag up is still the dock's`() {
        show()
        collapsed.value = true
        frame(600)
        say(Message("Removed Space Debris", PlaybackController.UNDO))
        compose.onNodeWithTag("dock-notice").performTouchInput { swipe(center, center + Offset(50f, 0f), 800) }
        frame(300)
        assertTrue(calls.isEmpty())
        compose.onNodeWithText("Removed Space Debris").assertIsDisplayed()
        compose.onNodeWithTag("dock-notice").performTouchInput { swipe(center, center + Offset(0f, -160f), 400) }
        frame(600)
        assertFalse(collapsed.value)
        assertTrue(calls.isEmpty())
    }

    @Test fun `changing the tab ends a notice, and one said by the change itself stays`() {
        show()
        say(Message("Removed", PlaybackController.UNDO))
        frame(1_000)
        place.value = "settings"
        frame()
        assertEquals(listOf("end"), calls)

        calls.clear()
        message.value = Message("Nothing is indexed yet", failure = true)
        frame(100)
        place.value = "random"
        frame()
        assertTrue(calls.isEmpty())
        compose.onNodeWithText("Nothing is indexed yet").assertIsDisplayed()
        // The new screen is its home now, so leaving that one ends it.
        frame(1_000)
        place.value = "playlist"
        frame()
        assertEquals(listOf("end"), calls)
    }

    @Test fun `leaving the app ends a notice, so none waits for the return`() {
        show()
        say(Message("Removed", PlaybackController.UNDO))
        host.controller.pause().stop()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("end"), calls)
    }

    @Test fun `a text cut short opens whole, one that fits leaves the press to the dock`() {
        show()
        val long = "Cannot read this track. " + "The service may be unavailable or have a different file. ".repeat(4)
        say(Message(long, failure = true))
        compose.onNodeWithText(long).performTouchInput { click() }
        frame()
        compose.onNodeWithTag("dock-notice-whole").assertExists()
        assertTrue(calls.isEmpty())
        compose.onNodeWithText(text(R.string.action_close)).performTouchInput { click() }
        frame()
        compose.onNodeWithTag("dock-notice-whole").assertDoesNotExist()

        say(Message("History cleared."))
        compose.onNodeWithText("History cleared.").performTouchInput { click() }
        frame()
        assertEquals(listOf("nowPlaying"), calls)
    }
}
