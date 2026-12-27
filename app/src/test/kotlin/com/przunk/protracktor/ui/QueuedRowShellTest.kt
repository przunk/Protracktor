// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.app.Application
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.player.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

/** B82, from the row's own menu to the mark on the row. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en-w360dp-h800dp-xhdpi")
class QueuedRowShellTest : PlaybackShellTest() {
    private val first = TrackRef("content://queued.test/first.mod", "First tune", author = "Someone")
    private val mark = hasContentDescription("Now playing, from the queue") and hasAnyAncestor(hasTestTag("player-dock")).not()

    private fun playlist() {
        compose.runOnIdle {
            val rows = PlayQueue(listOf(first, tune)).startAt(0)
            player.value = player.value.copy(queue = rows,
                playback = ActiveQueue(QueueSource.Playlist(player.value.activePlaylistId), rows))
        }
        frame()
    }

    private fun queueFromItsMenu() {
        compose.onNodeWithContentDescription("Actions for Current tune").performClick()
        frame(200)
        compose.onNodeWithText("Add to queue").performClick()
        frame(200)
    }

    /** As Next does it, without a decoder: the step is taken, and nothing is opened. */
    private fun next() {
        compose.runOnIdle {
            val now = player.value
            player.value = now.copy(schedule = (now.schedule.next(now.activePlayback) as ScheduledStep.Select).schedule)
        }
        frame(400)
    }

    private fun browseHistory() {
        compose.onNodeWithText("Browse").performClick()
        frame()
        compose.runOnIdle { browse.value = browse.value.copy(domain = BrowseDomain.HISTORY, tracks = listOf(tune), historyTotal = 1) }
        frame()
    }

    private fun rowOf(title: String) = compose.onNode(hasText(title) and hasAnyAncestor(hasTestTag("player-dock")).not() and
        hasAnyAncestor(hasTestTagStarting("enqueue-row-"))).fetchSemanticsNode().boundsInRoot

    private fun hasTestTagStarting(start: String) = SemanticsMatcher("tag from $start") {
        it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)?.startsWith(start) == true
    }

    @Test fun `a tune queued from the playlist is marked on its row there, and the place it goes on from on its own`() {
        playlist()
        queueFromItsMenu()
        compose.onNode(mark).assertDoesNotExist()
        next()
        val icon = compose.onNode(mark, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("on the queued tune's row: $icon in ${rowOf("Current tune")}", rowOf("Current tune").contains(icon.center))
        compose.onNodeWithText("Goes on from here", substring = true).assertExists()
        // History lists the same file, and it was not queued from there.
        browseHistory()
        compose.onNodeWithContentDescription("Actions for Current tune").assertExists()
        compose.onNode(mark, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun `a tune queued from History is marked there and not on the playlist that holds it`() {
        playlist()
        browseHistory()
        queueFromItsMenu()
        next()
        compose.onNode(mark, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Playlist").performClick()
        frame(400)
        compose.onNodeWithText("Goes on from here", substring = true).assertExists()
        compose.onNode(mark, useUnmergedTree = true).assertDoesNotExist()
    }
}
