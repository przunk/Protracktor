// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.net.Modland
import com.przunk.protracktor.player.PlayQueue
import com.przunk.protracktor.player.PlayerUiState
import com.przunk.protracktor.player.TrackRef
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** B76: the playlist and the queue say the same of one tune, worded by one function. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h800dp-xhdpi")
class TrackRowLinesUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var activity: ActivityController<ComponentActivity>
    @Before fun start() {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        Settings.Global.putFloat(activity.get().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }
    @After fun stop() { activity.get().setContent { }; compose.waitForIdle(); activity.close() }

    private fun modland(path: String, title: String, author: String = Modland.authorKeyOf(path), subsongs: Int = 1) =
        TrackRef(Modland.urlFor(path), title, subtitle = "Modland/" + path.substringBeforeLast('/'),
            author = author, fileName = path.substringAfterLast('/'), subsongs = subsongs)

    private val tracks = listOf(
        // As an older build stored it: the file's own text in place of the archive's folder.
        modland("Spectrum/Pro Tracker 3/Macros/exp-2.pt3", "2DN BLIN", author = "I PREFERE TO BE AT SHADOW"),
        modland("Spectrum/Pro Tracker 2/- unknown/intro sux.pt2", "INTRO SUX"),
        modland("Spectrum/ST Song Compiler/Yerzmyey/hard.stc", "HARD", subsongs = 3),
        TrackRef("https://api.modarchive.org/downloads.php?moduleid=37812#elysium.mod", "elysium",
            subtitle = "The Mod Archive/MOD", fileName = "elysium.mod", author = "Jester"),
    )
    private val lines = listOf("Macros \u00b7 PT3 \u00b7 Modland", "PT2 \u00b7 Modland",
        "Yerzmyey \u00b7 STC \u00b7 Modland \u00b7 3 tunes", "Jester \u00b7 MOD \u00b7 The Mod Archive")
    private val state = PlayerUiState(queue = PlayQueue(tracks).startAt(0), restored = true)

    private fun assertLines() {
        compose.waitForIdle()
        lines.forEach { compose.onNodeWithText(it).assertExists() }
    }

    @Test fun `the playlist's rows`() {
        activity.get().setContent { MaterialTheme {
            PlaylistScreen(state = state, listState = rememberLazyListState(), onPlayAt = {}, onRemoveAt = {},
                onMove = { _, _ -> }, onShowNeighbours = {}, onShareFile = {}, onShareAudio = {}, onShareLink = {},
                onSendToWeb = {}, onBrowse = {}, onPickDownloads = {}, canBrowse = true, stateKnown = true,
                contentPadding = PaddingValues())
        } }
        assertLines()
    }

    @Test fun `the queue's rows`() {
        activity.get().setContent { MaterialTheme {
            QueueScreen(state, {}, onEnqueue = { _, _, _ -> }, onPlayPending = {}, onRemovePending = {}, onRemoveContext = {},
                onClear = {}, onMovePending = { _, _ -> })
        } }
        assertLines()
    }
}
