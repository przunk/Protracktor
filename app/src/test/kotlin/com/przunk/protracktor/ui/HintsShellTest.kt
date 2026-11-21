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
import androidx.activity.compose.setContent
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.doubleClick
import com.przunk.protracktor.Appearance
import com.przunk.protracktor.R
import com.przunk.protracktor.player.ActiveQueue
import com.przunk.protracktor.player.PlayQueue
import com.przunk.protracktor.player.QueueSource
import com.przunk.protracktor.player.TrackRef
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

/** B50 stage 3: the remaining hints through the real shell -- one at a time, in order, each put away. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en-w360dp-h800dp-xhdpi")
class HintsShellTest : PlaybackShellTest() {
    override val hintsAlreadySeen = false
    private val tunes = (1..5).map { TrackRef("content://hints.test/t$it.mod", "Tune $it", author = "Someone") }

    override fun beforeShell() = kotlinx.coroutines.runBlocking {
        val store = com.przunk.protracktor.data.LibraryStore(application)
        val id = store.playlists().firstOrNull()?.id ?: store.createPlaylist("Favorites")
        store.replaceTracks(id, tunes)
    }

    private fun shown(hint: Hint) = compose.onAllNodesWithTag("hint-${hint.key}").fetchSemanticsNodes().isNotEmpty()

    private fun play() {
        val queue = PlayQueue(listOf(tune)).startAt(0)
        player.value = player.value.copy(queue = queue,
            playback = ActiveQueue(QueueSource.Playlist(player.value.activePlaylistId), queue),
            playing = true, durationSeconds = 200.0, positionSeconds = 20.0)
        frame(500)
    }

    private fun gotIt() {
        compose.onNodeWithText(application.getString(R.string.hint_got_it)).performClick()
        frame(400)
    }

    @Test fun `one at a time, in order, and a swipe that queues puts the swipe hint away`() {
        frame(600)
        // A playlist of tunes and nothing playing: the swipe hint, on the first row.
        assertTrue(shown(Hint.SWIPE))
        assertFalse(shown(Hint.DOCK))
        play()
        // The dock's comes first once it applies; never two at once.
        assertTrue(shown(Hint.DOCK))
        assertFalse(shown(Hint.SWIPE))
        gotIt()
        assertTrue(shown(Hint.SWIPE))
        compose.onNodeWithTag("enqueue-row-0").performTouchInput { swipeRight() }
        frame(600)
        assertFalse(shown(Hint.SWIPE))
        assertFalse(Hints.of(application).unseen(Hint.SWIPE))
    }

    @Test fun `the Queue explains itself the first time it opens`() {
        Appearance.selectHintsSeen(application, setOf(Hint.DOCK.key, Hint.SWIPE.key))
        activity.get().setContent { androidx.compose.material3.MaterialTheme { ProtracktorApp(viewModel = com.przunk.protracktor.player.PlayerViewModel(application)) } }
        play()
        compose.onNodeWithTag("queue-toggle").performClick()
        frame(700)
        assertTrue(shown(Hint.QUEUE))
        gotIt()
        assertFalse(shown(Hint.QUEUE))
    }

    @Test fun `Random's dice hint shows by the dice and a double tap puts it away`() {
        Appearance.selectHintsSeen(application, setOf(Hint.DOCK.key, Hint.SWIPE.key, Hint.QUEUE.key))
        activity.get().setContent { androidx.compose.material3.MaterialTheme { ProtracktorApp(viewModel = com.przunk.protracktor.player.PlayerViewModel(application)) } }
        frame(500)
        compose.onNodeWithTag("nav-random").performClick()
        frame(800)
        assertTrue(shown(Hint.DICE))
        compose.onNodeWithTag("random-dice").performTouchInput { doubleClick() }
        frame(600)
        assertFalse(shown(Hint.DICE))
    }
}
