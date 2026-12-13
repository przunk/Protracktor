// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.app.Application
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.przunk.protracktor.Appearance
import com.przunk.protracktor.data.ProtracktorDatabase
import com.przunk.protracktor.player.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.util.ReflectionHelpers

/** Real shell/VM/controller/SQLite with preset playback, never a native audio device. */
abstract class PlaybackShellTest {
    @get:Rule val compose = createEmptyComposeRule()
    protected lateinit var activity: ActivityController<ComponentActivity>
    protected lateinit var controller: PlaybackController
    protected val application get() = ApplicationProvider.getApplicationContext<Application>()
    protected val player get() = ReflectionHelpers.getField<MutableStateFlow<PlayerUiState>>(controller, "_state")
    protected val browse get() = ReflectionHelpers.getField<MutableStateFlow<BrowseState>>(controller, "_browse")
    protected val tune = TrackRef("content://navigation.test/current.mod", "Current tune", author = "Known author")

    /** The window in pixels, portrait unless a test class says otherwise (C144). */
    protected open val windowPx: Pair<Int, Int> = 720 to 1600

    /**
     * Whether the one-time hints (B50) count as already seen. True for every test about something
     * else, so a hint does not shift what they measure; the hints' own tests start from none.
     */
    protected open val hintsAlreadySeen: Boolean = true

    /** Whether the welcome screen (B50) counts as answered: true for every test about something else. */
    protected open val welcomeAlreadySeen: Boolean = true

    /** What the launch opened from outside, as `MainActivity` hands it over; null for a plain launch. */
    protected open val externalOpen: android.net.Uri? = null

    /** Runs before the shell starts: for a test that needs the phone to hold something already. */
    protected open fun beforeShell() {}

    @Before fun startShell() {
        Appearance.selectCacheAhead(application, CacheAhead.OFF)
        Appearance.selectHintsSeen(application, if (hintsAlreadySeen) Hint.entries.map { it.key }.toSet() else emptySet())
        Appearance.selectWelcomeSeen(application, welcomeAlreadySeen)
        beforeShell()
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        controller = PlaybackController.get(application)
        activity.get().setContent { MaterialTheme { ProtracktorApp(viewModel = PlayerViewModel(application),
            externalOpen = externalOpen) } }
        val view = activity.get().window.decorView
        val (width, height) = windowPx
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            controller.state.value.restored && controller.browse.value.knowsWhatIsHeld
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    @After fun stopShell() {
        if (::controller.isInitialized) {
            val scope = ReflectionHelpers.getField<CoroutineScope>(controller, "scope")
            scope.cancel()
            compose.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idle()
                scope.coroutineContext[Job]!!.isCompleted
            }
            controller.release()
            ReflectionHelpers.getField<ExecutorCoroutineDispatcher>(controller, "backgroundWork").close()
            ReflectionHelpers.getField<ExecutorCoroutineDispatcher>(controller, "scanWork").close()
            ReflectionHelpers.setStaticField(PlaybackController::class.java, "instance", null)
        }
        if (::activity.isInitialized) activity.close()
        ProtracktorDatabase.of(application).close()
    }

    protected fun frame(milliseconds: Long = 32) {
        shadowOf(Looper.getMainLooper()).idle()
        compose.runOnIdle { Snapshot.sendApplyNotifications() }
        compose.mainClock.advanceTimeBy(milliseconds)
        compose.waitForIdle()
    }

    /** Settings through the navigation bar's More (redesign E1), as a person reaches it. */
    protected fun openSettings() {
        compose.onNodeWithTag("nav-more").performClick()
        frame(500)
        compose.onNode(hasText(application.getString(com.przunk.protracktor.R.string.settings_title)) and
            hasAnyAncestor(hasTestTag("more-sheet"))).performClick()
        frame(600)
    }

    /**
     * Swipes Settings up until [matcher] shows between the top and the dock. Not
     * `performScrollToNode`: it waits for this harness's clock, which moves only when told, and
     * never returns. The swipe starts above the dock, which takes a vertical drag as its own, and
     * moves a fifth of the screen at a time so a row is not swept past.
     */
    protected fun scrollSettingsTo(matcher: SemanticsMatcher) {
        repeat(20) {
            val node = compose.onAllNodes(matcher).fetchSemanticsNodes().firstOrNull()
            val dockTop = compose.onAllNodesWithTag("player-dock").fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
                ?: Float.MAX_VALUE
            // A node with no size is one the list composed ahead of the screen and has not placed: its
            // rectangle is all zeros, which used to pass for "in view" and left the tap on nothing.
            if (node != null && node.boundsInRoot.height > 0f && node.boundsInRoot.top >= 0f &&
                node.boundsInRoot.bottom <= dockTop) return
            compose.onNode(hasScrollToNodeAction()).performTouchInput {
                swipeUp(startY = bottom * 0.55f, endY = bottom * 0.35f, durationMillis = 300)
            }
            frame(600)
        }
        throw AssertionError("Not reached in Settings: ${matcher.description}")
    }
}
