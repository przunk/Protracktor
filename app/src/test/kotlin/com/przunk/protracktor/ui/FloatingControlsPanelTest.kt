// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.activity.ComponentActivity
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.player.FloatingControlsState
import com.przunk.protracktor.player.PlaylistHeart
import com.przunk.protracktor.player.TrackRef
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h800dp-xhdpi")
class FloatingControlsPanelTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var activity: ActivityController<ComponentActivity>
    private val heart = PlaylistHeart(PlaylistHeart.Request("song", 7), TrackRef("song", "Song"), "My list", false, false)
    private val model = mutableStateOf(FloatingControlsState(true, true, false, true, true, heart, true, true))
    private val events = mutableListOf<String>()
    private val moves = mutableListOf<Pair<Int, Int>>()
    private var ends = 0
    private var starts = 0
    private val cancellations = mutableListOf<Boolean>()
    private lateinit var root: FloatingDragContainer
    private var now = 1_000L
    private var written: ((Boolean) -> Unit)? = null
    private val keep = com.przunk.protracktor.player.KeepArm()

    @Before fun start() { activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible() }
    @After fun stop() { root.cancelGesture(notify = false); activity.close() }

    private fun show(scale: Float = 1f, live: androidx.compose.runtime.State<Float> = mutableStateOf(scale)) {
        root = FloatingDragContainer(activity.get(), {}, {}, { starts++; keep.disarm() },
            { x, y, _, _ -> moves += x to y }, { cancelled -> ends++; cancellations += cancelled })
        val content = ComposeView(activity.get()).apply { setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, live.value)) {
                MaterialTheme {
                    FloatingControlsPanel(model.value,
                        { events += "previous" }, { events += "play" }, { events += "next" },
                        { change, done -> events += "${if (change.remove) "remove" else "heart"}:${change.request.playlistId}:${change.request.trackId}"; written = done }, { events += "hide" },
                        { x, y -> moves += x to y }, { ends++ },
                        { events += "previousFile"; model.value = model.value.copy(playing = !model.value.playing) },
                        { events += "nextFile"; model.value = model.value.copy(playing = !model.value.playing) },
                        Modifier.width(288.dp), keep = keep, clock = { now })
                }
            }
        } }
        root.addView(content, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT))
        activity.get().setContentView(root)
        compose.waitForIdle()
    }

    // Inject through the native parent, as WindowManager does. Direct Compose injection skips it.
    private fun gesture(tag: String, delta: Offset = Offset.Zero, holdMillis: Long = 0,
                        cancel: Boolean = false) {
        val point = compose.onNodeWithTag("floating-$tag").fetchSemanticsNode().boundsInRoot.center
        val downTime = SystemClock.uptimeMillis()
        fun send(action: Int, at: Offset) {
            compose.runOnIdle {
                val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, at.x, at.y, 0)
                try { root.dispatchTouchEvent(event) } finally { event.recycle() }
            }
            compose.mainClock.advanceTimeBy(16)
        }
        send(MotionEvent.ACTION_DOWN, point)
        if (delta != Offset.Zero) send(MotionEvent.ACTION_MOVE, point + delta)
        if (holdMillis > 0) compose.mainClock.advanceTimeBy(holdMillis)
        send(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, point + delta)
        compose.waitForIdle()
    }

    @Test fun `physical taps dispatch all actions without moving the panel`() {
        show()
        for (tag in listOf("previous", "play", "next", "heart")) {
            compose.onNodeWithTag("floating-$tag").assertHeightIsAtLeast(64.dp).assertWidthIsAtLeast(56.dp)
        }
        for (tag in listOf("previous", "play", "next", "heart", "heart")) gesture(tag)
        assertEquals(listOf("previous", "play", "next", "heart:7:song"), events)
        compose.onNodeWithTag("floating-hide").assertDoesNotExist()
        compose.onNodeWithTag("floating-drag").assertDoesNotExist()
        assertTrue(moves.isEmpty())
        assertEquals(0, ends)
    }

    @Test fun `dragging a transport button moves the whole panel and cancels its click and hold`() {
        show()
        gesture("next", Offset(40f, 0f), holdMillis = 900)
        assertTrue(events.isEmpty())
        assertTrue(moves.any { it.first != 0 || it.second != 0 })
        assertEquals(1, ends)
        assertEquals(1, starts)
        assertEquals(listOf(false), cancellations)
    }

    @Test fun `stationary holds skip files once while ordinary taps retain subsong transport`() {
        show()
        gesture("next", holdMillis = 1400)
        gesture("previous", holdMillis = 1400)
        assertEquals(listOf("nextFile", "previousFile"), events)
        gesture("next")
        gesture("previous")
        assertEquals(listOf("nextFile", "previousFile", "next", "previous"), events)
        assertTrue(moves.isEmpty())
    }

    @Test fun `unavailable file holds do not fall through to a subsong click`() {
        show()
        compose.runOnIdle { model.value = model.value.copy(previousFile = false, nextFile = false) }
        gesture("next", holdMillis = 700)
        gesture("previous", holdMillis = 700)
        assertTrue(events.isEmpty())
        gesture("next")
        assertEquals(listOf("next"), events)
    }

    @Test fun `disabled buttons still drag and cancellation cannot dispatch playback`() {
        show()
        compose.runOnIdle { model.value = model.value.copy(previous = false) }
        gesture("previous", Offset(-50f, 70f), cancel = true)
        assertTrue(events.isEmpty())
        assertTrue(moves.isNotEmpty())
        assertEquals(listOf(true), cancellations)
    }

    @Test fun `small finger movement remains a tap rather than a drag`() {
        show()
        gesture("play", Offset(1f, 1f))
        assertEquals(listOf("play"), events)
        assertTrue(moves.isEmpty())
        assertEquals(0, starts)
    }

    @Test fun `pending save retains every button slot and a second heart tap cannot become Next`() {
        show()
        val tags = listOf("previous", "play", "next", "heart")
        fun bounds() = tags.map { compose.onNodeWithTag("floating-$it").fetchSemanticsNode().boundsInRoot }
        val before = bounds()
        repeat(2) {
            compose.onNodeWithTag("floating-heart").performTouchInput { click() }
            compose.waitForIdle()
            assertEquals(before, bounds()) // armed or not, nothing moves
        }
        compose.runOnIdle { model.value = model.value.copy(heart = heart.copy(member = true, saving = true)) }
        compose.onNodeWithTag("floating-heart").performTouchInput { click() }
        assertEquals(before, bounds())
        assertEquals(listOf("heart:7:song"), events)
        compose.runOnIdle { model.value = model.value.copy(heart = heart.copy(member = true)) }
        settle()
        repeat(2) { compose.onNodeWithTag("floating-heart").performTouchInput { click() }; compose.waitForIdle() }
        assertEquals(listOf("heart:7:song", "remove:7:song"), events)
        assertEquals(before, bounds())
    }

    private fun panelHeight() = compose.onNodeWithTag("floating-panel").fetchSemanticsNode().size.height
    private fun tune(text: String) { compose.runOnIdle { model.value = model.value.copy(tune = text) }; compose.waitForIdle() }

    @Test fun `the tune is one quiet line above the buttons, and no line without one (B71)`() {
        show()
        val without = panelHeight()
        compose.onNodeWithTag("floating-tune").assertDoesNotExist()
        tune("Space Debris \u00b7 Captain")
        val line = compose.onNodeWithTag("floating-tune").assertIsDisplayed()
            .assertTextEquals("Space Debris \u00b7 Captain").assertHasNoClickAction().fetchSemanticsNode()
        for (tag in listOf("previous", "play", "next", "heart")) {
            val button = compose.onNodeWithTag("floating-$tag").fetchSemanticsNode().boundsInRoot
            assertTrue(tag, line.boundsInRoot.bottom <= button.top)
        }
        compose.onNodeWithTag("floating-tune").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { get ->
            val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            assertTrue(get(results))
            assertTrue("a short title, or this says nothing", results.single().getLineRight(0) < results.single().size.width / 2f + 40)
            assertEquals("starts at the left", 0f, results.single().getLineLeft(0), .5f)
        }
        val added = (panelHeight() - without) / activity.get().resources.displayMetrics.density
        assertTrue("$added dp", added in 10f..20f)
        tune("")
        assertEquals(without, panelHeight())
    }

    @Test fun `a long, an enlarged and a right-to-left tune keep one line inside the panel`() {
        val scale = mutableStateOf(1f)
        show(1f, scale)
        for (text in listOf("A very long title ".repeat(20), "مقطوعة موسيقية طويلة جدا ".repeat(12)))
            for (size in listOf(1f, 1.25f, 2f)) {
                compose.runOnIdle { scale.value = size }
                tune(text)
                val panel = compose.onNodeWithTag("floating-panel").fetchSemanticsNode().boundsInRoot
                val node = compose.onNodeWithTag("floating-tune")
                val bounds = node.fetchSemanticsNode().boundsInRoot
                assertTrue(bounds.left >= panel.left && bounds.right <= panel.right)
                node.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { get ->
                    val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    assertTrue(get(results))
                    assertEquals(1, results.single().lineCount)
                    assertTrue(results.single().isLineEllipsized(0))
                }
            }
    }

    private fun progress(value: Float?) { compose.runOnIdle { model.value = model.value.copy(progress = value) }; compose.waitForIdle() }

    @Test fun `the progress line sits under the buttons, 2 dp, and only while there is one (B75)`() {
        show()
        compose.onNodeWithTag("floating-progress").assertDoesNotExist()
        val without = panelHeight()
        progress(.5f)
        val line = compose.onNodeWithTag("floating-progress", useUnmergedTree = true).assertExists()
        val bounds = line.fetchSemanticsNode().boundsInRoot
        val panel = compose.onNodeWithTag("floating-panel").fetchSemanticsNode().boundsInRoot
        val density = activity.get().resources.displayMetrics.density
        assertEquals(2f, bounds.height / density, .01f)
        assertTrue(bounds.left >= panel.left && bounds.right <= panel.right && bounds.bottom <= panel.bottom)
        for (tag in listOf("previous", "play", "next", "heart"))
            assertTrue(tag, compose.onNodeWithTag("floating-$tag").fetchSemanticsNode().boundsInRoot.bottom <= bounds.top)
        assertTrue("the line adds little", (panelHeight() - without) / density <= 5f)

        progress(0f)
        compose.onNodeWithTag("floating-progress", useUnmergedTree = true).assertExists()
        progress(null)
        assertEquals(without, panelHeight())
    }

    @Test fun `the progress line is no stop for TalkBack, has nothing to press and drags the panel (B75)`() {
        show()
        progress(.5f)
        compose.onNodeWithTag("floating-progress", useUnmergedTree = true).assertHasNoClickAction()
        val node = compose.onNodeWithTag("floating-progress", useUnmergedTree = true).fetchSemanticsNode()
        assertTrue("says nothing", node.config.none { it.key.name != "TestTag" })
        gesture("progress")
        assertTrue(events.isEmpty() && moves.isEmpty())
        gesture("progress", Offset(40f, 0f))
        assertTrue(moves.any { it.first != 0 })
        assertTrue(events.isEmpty())
    }

    @Test fun `the tune's line drags the panel and a tap on it does nothing`() {
        show()
        tune("Space Debris")
        gesture("tune")
        assertTrue(events.isEmpty() && moves.isEmpty())
        gesture("tune", Offset(40f, 0f))
        assertTrue(moves.any { it.first != 0 })
        assertEquals(1, starts)
    }

    private fun armed() = compose.onAllNodesWithText("Add?").fetchSemanticsNodes().isNotEmpty()
    private fun arm() {
        gesture("heart")
        assertTrue("the first tap must show it is armed", armed())
        assertTrue(events.isEmpty())
    }

    @Test fun `Keep arms, says what the second tap does, and lapses after its time`() {
        show()
        arm()
        val node = compose.onNodeWithTag("floating-heart").fetchSemanticsNode()
        assertEquals("Tap again to add this tune to My list and save it",
            node.config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription])
        assertTrue(node.config.contains(androidx.compose.ui.semantics.SemanticsProperties.LiveRegion))
        compose.mainClock.advanceTimeBy(2_900)
        assertTrue(armed())
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        assertFalse(armed())
        assertTrue(events.isEmpty())
        gesture("heart") // after that a tap is a first tap again
        assertTrue(events.isEmpty())
        assertTrue(armed())
    }

    @Test fun `another button, a drag and a hide take the armed Keep back`() {
        show()
        for (tag in listOf("previous", "play", "next")) {
            arm(); gesture(tag); assertFalse(tag, armed()); events.clear()
        }
        arm(); gesture("next", holdMillis = 1400); assertFalse("hold", armed()); events.clear()
        arm(); gesture("play", Offset(40f, 0f)); assertFalse("drag", armed()); assertTrue(events.isEmpty())
        arm(); compose.runOnIdle { keep.disarm() }; compose.waitForIdle(); assertFalse("hide", armed())
        arm(); gesture("heart"); assertEquals(listOf("heart:7:song"), events)
    }

    @Test fun `a tune that changes under an armed Keep is not saved, nor armed when it comes back`() {
        show()
        arm()
        val other = heart.copy(request = PlaylistHeart.Request("other", 7))
        compose.runOnIdle { model.value = model.value.copy(heart = other) }
        compose.waitForIdle()
        assertFalse(armed())
        compose.runOnIdle { model.value = model.value.copy(heart = heart) }
        compose.waitForIdle()
        assertFalse(armed())
        gesture("heart")
        assertTrue(events.isEmpty())
    }

    @Test fun `with touch exploration the armed Keep waits longer`() {
        val manager = activity.get().getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        org.robolectric.Shadows.shadowOf(manager).setTouchExplorationEnabled(true)
        show()
        arm()
        compose.mainClock.advanceTimeBy(9_500)
        assertTrue(armed())
        compose.mainClock.advanceTimeBy(700)
        compose.waitForIdle()
        assertFalse(armed())
    }

    /** Two seconds without a tap. */
    private fun settle() {
        now += 2_000
        compose.mainClock.advanceTimeBy(2_100)
        compose.waitForIdle()
    }
    private fun caption(text: String) = compose.onNodeWithTag("floating-heart").assertTextEquals(text)
    private fun said() = compose.onNodeWithTag("floating-heart").fetchSemanticsNode()
        .config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription]
    private fun mark(text: String?) = compose.onNodeWithTag("floating-heart-taps", useUnmergedTree = true).let {
        if (text == null) it.assertDoesNotExist() else it.assertExists()
    }

    @Test fun `the heart says at every step what it does and how many taps it needs (B78)`() {
        show()
        for ((member, words) in listOf(
            false to listOf("Add", "Tap twice to add this tune to My list", "Add?", "Added", "Added to My list"),
            true to listOf("Remove", "Tap twice to remove this tune from My list", "Remove?", "Removed", "Removed from My list"),
        )) {
            compose.runOnIdle { model.value = model.value.copy(heart = heart.copy(member = member)) }
            compose.waitForIdle()
            caption(words[0]); assertEquals(words[1], said()); mark("2")
            gesture("heart"); caption(words[2]); mark("1")
            gesture("heart")
            // The save is under way, then written, and the tune's membership has turned over.
            compose.runOnIdle { model.value = model.value.copy(heart = heart.copy(member = !member, saving = true)) }
            compose.waitForIdle(); caption("Saving…"); mark(null)
            compose.runOnIdle { model.value = model.value.copy(heart = heart.copy(member = !member)); written!!(true) }
            compose.waitForIdle(); caption(words[3]); assertEquals(words[4], said()); mark(null)
            settle()
            caption(if (member) "Add" else "Remove")
        }
        assertEquals(listOf("heart:7:song", "remove:7:song"), events)
    }

    @Test fun `taps right after adding keep the pause going and remove nothing (B78)`() {
        show()
        arm(); gesture("heart")
        compose.runOnIdle { model.value = model.value.copy(heart = heart.copy(member = true)) }
        repeat(6) { now += 1_500; compose.mainClock.advanceTimeBy(1_500); gesture("heart"); caption("Added") }
        assertEquals(listOf("heart:7:song"), events)
        settle()
        caption("Remove")
    }

    @Test fun `a change that was not written is not called done (B78)`() {
        show()
        arm(); gesture("heart")
        compose.runOnIdle { model.value = model.value.copy(heart = heart.copy(member = true)); written!!(false) }
        compose.waitForIdle()
        caption("Remove")
    }

    private fun heartCaptionsFit(vararg texts: Pair<String, Boolean>) {
        val scale = mutableStateOf(1f)
        show(scale.value, scale)
        val misfits = mutableListOf<String>()
        for (size in listOf(1f, 1.15f, 1.25f, 1.5f, 2f)) for (member in listOf(false, true)) {
            compose.runOnIdle { scale.value = size; keep.disarm(); keep.settle(); model.value = model.value.copy(heart = heart.copy(member = member)) }
            compose.waitForIdle()
            texts.filter { it.second == member }.forEachIndexed { step, (text, _) ->
                if (step > 0) gesture("heart")
                compose.onNodeWithText(text).performSemanticsAction(
                    androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { get ->
                    val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    assertTrue(get(results))
                    val layout = results.single()
                    if (layout.lineCount != 1 || layout.hasVisualOverflow)
                        misfits += "$text at $size: ${layout.size} needs ${layout.multiParagraph.intrinsics.maxIntrinsicWidth}"
                }
            }
        }
        assertEquals(emptyList<String>(), misfits)
    }
    @Test fun `the heart's captions fit in English at every text size (B78)`() = heartCaptionsFit(
        "Add" to false, "Add?" to false, "Added" to false, "Remove" to true, "Remove?" to true, "Removed" to true)
    @Test @Config(qualifiers = "pl-w360dp-h800dp-xhdpi")
    fun `the heart's captions fit in Polish at every text size (B78)`() = heartCaptionsFit(
        "Dodaj" to false, "Dodać?" to false, "Dodano" to false, "Usuń" to true, "Usunąć?" to true, "Usunięto" to true)

    @Test fun `loading offers Stop and an unavailable heart keeps its place`() {
        show()
        val before = compose.onNodeWithTag("floating-heart").fetchSemanticsNode().boundsInRoot
        compose.runOnIdle { model.value = model.value.copy(loading = true, heart = null, previous = false) }
        compose.onNodeWithText("Stop").assertIsDisplayed().performTouchInput { click() }
        compose.onNodeWithText("Loading…").assertIsDisplayed()
        compose.onNodeWithTag("floating-previous").assertIsNotEnabled()
        assertEquals(before, compose.onNodeWithTag("floating-heart").fetchSemanticsNode().boundsInRoot)
        assertEquals(listOf("play"), events)
    }

    @Test @Config(qualifiers = "pl-w360dp-h800dp-xhdpi")
    fun `large Polish captions remain visible with accessible move actions`() {
        show(scale = 2f)
        for (text in listOf("Wstecz", "Pauza", "Dalej", "Dodaj")) {
            compose.onNodeWithText(text).assertIsDisplayed()
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { get ->
                    val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    assertTrue(get(results))
                    val layout = results.single()
                    assertEquals(text, 1, layout.lineCount)
                    assertFalse("$text: size=${layout.size}, paragraphWidth=${layout.multiParagraph.width}", layout.hasVisualOverflow)
                }
        }
        val actions = compose.onNodeWithTag("floating-panel").fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsActions.CustomActions]
        assertEquals(5, actions.size)
        compose.runOnIdle { assertTrue(actions.first().action()) }
        assertTrue(moves.single().first < 0)
        assertEquals(1, ends)
        compose.runOnIdle { assertTrue(actions.last().action()) }
        assertEquals(listOf("hide"), events)
    }
}
