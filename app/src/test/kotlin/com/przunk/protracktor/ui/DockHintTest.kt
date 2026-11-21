// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.data.CatalogueSummary
import com.przunk.protracktor.data.GrantedFolder
import com.przunk.protracktor.player.*
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import org.robolectric.util.ReflectionHelpers
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.activity.compose.setContent
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsDisplayed
import com.przunk.protracktor.Appearance
import com.przunk.protracktor.R
import com.przunk.protracktor.player.ActiveQueue
import com.przunk.protracktor.player.PlayQueue
import com.przunk.protracktor.player.QueueSource

/** B50: the dock's hint, once, the first time the dock has a tune; through the real shell. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en-w360dp-h800dp-xhdpi")
class DockHintTest : PlaybackShellTest() {
    override val hintsAlreadySeen = false

    // Only the dock's hint here: the others, which follow it in turn, have their own test.
    override fun beforeShell() {
        Appearance.selectHintsSeen(application, Hint.entries.filter { it != Hint.DOCK }.map { it.key }.toSet())
    }

    private fun play() {
        val queue = PlayQueue(listOf(tune)).startAt(0)
        player.value = player.value.copy(queue = queue,
            playback = ActiveQueue(QueueSource.Playlist(player.value.activePlaylistId), queue),
            playing = true, durationSeconds = 200.0, positionSeconds = 20.0)
        frame(500)
    }

    private fun hintShown() = compose.onAllNodesWithTag("hint-dock").fetchSemanticsNodes().isNotEmpty()

    @Test fun `no hint before there is a tune, then once, and Got it puts it away for good`() {
        frame(300)
        org.junit.Assert.assertFalse(hintShown())
        play()
        compose.onNodeWithTag("hint-dock").assertIsDisplayed()
        compose.onNodeWithText(application.getString(R.string.hint_got_it)).performClick()
        frame(300)
        org.junit.Assert.assertFalse(hintShown())
        org.junit.Assert.assertTrue(Hint.DOCK.key in Appearance.hintsSeen(application))
        // A new shell -- the app started again -- does not bring it back.
        activity.get().setContent { androidx.compose.material3.MaterialTheme { ProtracktorApp(viewModel = com.przunk.protracktor.player.PlayerViewModel(application)) } }
        frame(500)
        org.junit.Assert.assertFalse(hintShown())
    }

    @Test fun `while the hint shows the rest is dimmed, and the first press there only puts it away`() {
        play()
        org.junit.Assert.assertTrue(compose.onAllNodesWithTag("hint-dimming").fetchSemanticsNodes().isNotEmpty())
        // Browse, on the dimmed navigation bar: the first press does nothing but put the hint away.
        compose.onNodeWithTag("nav-more").performClick()
        frame(600)
        org.junit.Assert.assertFalse(hintShown())
        org.junit.Assert.assertTrue(compose.onAllNodesWithTag("more-sheet").fetchSemanticsNodes().isEmpty())
        org.junit.Assert.assertTrue(compose.onAllNodesWithTag("hint-dimming").fetchSemanticsNodes().isEmpty())
        // The next press is a press.
        compose.onNodeWithTag("nav-more").performClick()
        frame(600)
        org.junit.Assert.assertTrue(compose.onAllNodesWithTag("more-sheet").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun `the dock itself stays live under the hint`() {
        play()
        compose.onNodeWithTag("queue-toggle").performClick()
        frame(600)
        // The press reached the dock's Queue, not a shield: the queue opened.
        org.junit.Assert.assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText(application.getString(R.string.queue_title)))
            .fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun `in Settings the hint waits, and shows when the playlist is back`() {
        // The state Show again leaves: a hint due while Settings is open, the dock there too.
        openSettings()
        play()
        org.junit.Assert.assertFalse(hintShown())
        org.junit.Assert.assertTrue(compose.onAllNodesWithTag("hint-dimming").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag("nav-playlist").performClick()
        frame(600)
        org.junit.Assert.assertTrue(hintShown())
    }

    @Test fun `doing what the hint describes puts it away too`() {
        play()
        org.junit.Assert.assertTrue(hintShown())
        val collapse = application.getString(R.string.dock_collapse)
        val dock = compose.onAllNodesWithTag("player-dock").fetchSemanticsNodes().single()
        val action = dock.config[androidx.compose.ui.semantics.SemanticsActions.CustomActions].single { it.label == collapse }
        compose.runOnIdle { action.action() }
        frame(600)
        org.junit.Assert.assertFalse(hintShown())
    }
}
