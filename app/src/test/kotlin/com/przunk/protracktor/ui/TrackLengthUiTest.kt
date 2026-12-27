// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.player.LearnedTitles
import com.przunk.protracktor.player.PlayQueue
import com.przunk.protracktor.player.PlayerUiState
import com.przunk.protracktor.player.TrackRef
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** B77: a row shows its tune's length at the right when something knows it, and nothing when not. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h800dp-xhdpi")
class TrackLengthUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var activity: ActivityController<ComponentActivity>
    @Before fun start() {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        Settings.Global.putFloat(activity.get().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }
    @After fun stop() { activity.get().setContent { }; compose.waitForIdle(); activity.close() }

    private val tracks = listOf(
        TrackRef("content://t/a.mod", "Alpha", fileName = "a.mod", lengthMs = 222_400),
        TrackRef("content://t/b.mod", "Beta", fileName = "b.mod"),
        TrackRef("content://t/c.mod", "Gamma", fileName = "c.mod", lengthMs = 4_503_000),
    )
    private val state = PlayerUiState(queue = PlayQueue(tracks).startAt(0), restored = true)

    private fun assertLengths() {
        compose.waitForIdle()
        compose.onNodeWithText("3:42").assertExists()
        compose.onNodeWithText("75:03").assertExists()
        // Beta's length is unknown: no third figure, no dashes.
        compose.onAllNodesWithTag("track-length", useUnmergedTree = true).assertCountEquals(2)
        compose.onNodeWithContentDescription("Length 3:42", useUnmergedTree = true).assertExists()
    }

    @Test fun `the playlist's rows`() {
        activity.get().setContent { MaterialTheme {
            PlaylistScreen(state = state, listState = rememberLazyListState(), onPlayAt = {}, onRemoveAt = {},
                onMove = { _, _ -> }, onShowNeighbours = {}, onShareFile = {}, onShareAudio = {}, onShareLink = {},
                onSendToWeb = {}, onBrowse = {}, onPickDownloads = {}, canBrowse = true, stateKnown = true,
                contentPadding = PaddingValues())
        } }
        assertLengths()
    }

    @Test fun `the queue's rows`() {
        activity.get().setContent { MaterialTheme {
            QueueScreen(state, {}, onEnqueue = { _, _, _ -> }, onPlayPending = {}, onRemovePending = {}, onRemoveContext = {},
                onClear = {}, onMovePending = { _, _ -> })
        } }
        assertLengths()
    }

    @Test fun `the playlist's header says how long it lasts, and how many it could not time`() {
        activity.get().setContent { MaterialTheme {
            PlaylistSearchHeader(name = "Mine", count = 3, searchOpen = false, query = "", onChoosePlaylist = {},
                onSearch = {}, onQueryChange = {}, onClose = {}, onDone = {}, onFocus = {}, onBounds = {},
                total = com.przunk.protracktor.player.PlaylistTotal.of(tracks))
        } }
        compose.waitForIdle()
        compose.onNodeWithText("3 tracks \u00b7 1 h 19 min (1 without length)").assertExists()
    }

    /** Browse, Search and Random rows know no length until History does. */
    @Test fun `History's length fills a row that has none, and does not replace one`() {
        val row = TrackRef("modland://x", "x.mod", fileName = "x.mod")
        assertEquals(95_000L, LearnedTitles.display(row, emptyMap(), mapOf(row.id to 95_000L)).lengthMs)
        assertEquals(10L, LearnedTitles.display(row.copy(lengthMs = 10), emptyMap(), mapOf(row.id to 95_000L)).lengthMs)
        assertEquals(row, LearnedTitles.display(row, emptyMap(), emptyMap()))
    }
}
