// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.R
import com.przunk.protracktor.player.PlayQueue
import com.przunk.protracktor.player.PlayerUiState
import com.przunk.protracktor.player.TrackRef
import org.junit.After
import org.junit.Assert.assertTrue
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
class NowPlayingSharedTextUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var activity: ActivityController<ComponentActivity>
    @Before fun start() {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        Settings.Global.putFloat(activity.get().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }
    @After fun stop() { activity.get().setContent { }; compose.waitForIdle(); activity.close() }

    @Test fun `actual dock uses the shared author platform year and loading statuses`() {
        val state = mutableStateOf(PlayerUiState(queue = PlayQueue(listOf(
            TrackRef("song", "Song title", fileName = "song.mod", author = "Author"))).startAt(0),
            metadata = mapOf("year" to "1992")))
        activity.get().setContent { MaterialTheme { PlayerDock(state.value,
            onSeek = {}, onKeep = {}, onExpand = {}, onBrowse = {}, onPlayPause = {},
            onPrevious = {}, onPreviousFile = {}, onNext = {}, onNextFile = {}, onShuffle = {}, onRepeat = {}) } }
        compose.onNodeWithText("Song title").assertIsDisplayed()
        compose.onNodeWithText("Author · Amiga · 1992").assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(loadingTrack = true) }
        compose.onNodeWithText("Author · Amiga · 1992").assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(loadingSlow = true) }
        compose.onNodeWithText(activity.get().getString(R.string.dock_loading)).assertIsDisplayed()
    }

    private fun details(track: TrackRef, vararg metadata: Pair<String, String>, known: Map<String, String> = emptyMap()) {
        activity.get().setContent { MaterialTheme { NowPlaying(PlayerUiState(queue = PlayQueue(listOf(track)).startAt(0),
            metadata = mapOf(*metadata), learnedTitles = known), onSeek = {}, onShowInPlaylist = {}, onShowNeighbours = {}, onShareFile = {},
            onShareAudio = {}, onShareLink = {}) } }
        compose.waitForIdle()
    }
    private fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    @Test fun `the details say who, on what and when under the title, and the file below the actions`() {
        details(TrackRef("song", "Song title", subtitle = "Modland/Protracker/Treks", fileName = "song.mod", author = "Treks"),
            "year" to "1992", "artist" to "Treks", "format" to "ProTracker MOD")
        compose.onNodeWithText("Treks \u00b7 Amiga \u00b7 1992").assertIsDisplayed()
        val file = top("Modland/Protracker/Treks/song.mod")
        assertTrue(top("Song title") < top("Treks \u00b7 Amiga \u00b7 1992"))
        assertTrue(top(activity.get().getString(R.string.np_short_show_in_playlist)) < file)
        assertTrue(file < top("ProTracker MOD"))
        // Said once: the author and the year have no row of their own.
        compose.onNodeWithText("Treks").assertDoesNotExist()
        compose.onNodeWithText("1992").assertDoesNotExist()
    }

    /** B80: a catalogue's row brings only the file's name, while History knows the title. */
    @Test fun `a tune heard before is under its title before its file is opened`() {
        details(TrackRef("song", "elysium.mod", subtitle = "Modland/Protracker/Jester", author = "Jester"),
            known = mapOf("song" to "Elysium"))
        compose.onNodeWithText("Elysium").assertIsDisplayed()
        compose.onNodeWithText("elysium.mod").assertDoesNotExist()
        compose.onNodeWithText("Modland/Protracker/Jester/elysium.mod").assertExists()
    }

    @Test fun `an artist the file names differently keeps its row, and nothing known leaves no line`() {
        details(TrackRef("song", "Song title", subtitle = "Modland/Protracker/4-Mat", fileName = "song.mod", author = "4-Mat"),
            "artist" to "Matthew Simmonds")
        compose.onNodeWithText("4-Mat \u00b7 Amiga").assertIsDisplayed()
        compose.onNodeWithText("Matthew Simmonds").assertExists()
        details(TrackRef("content://x", "Song title", fileName = "song.zzz"))
        compose.onNodeWithTag("now-playing-about").assertDoesNotExist()
    }

    /** B76, the two tunes from the phone with APK 1752. */
    @Test fun `the archive's author leads the line and the file's own text keeps its row`() {
        val path = "Spectrum/Pro Tracker 3/Macros/exp-2.pt3"
        details(TrackRef(com.przunk.protracktor.net.Modland.urlFor(path), "2DN BLIN (some rmx by Macros)",
            subtitle = "Modland/Spectrum/Pro Tracker 3/Macros", fileName = "exp-2.pt3", author = "I PREFERE TO BE AT SHADOW"),
            "artist" to "I PREFERE TO BE AT SHADOW")
        compose.onNodeWithText("Macros \u00b7 ZX Spectrum").assertIsDisplayed()
        compose.onNodeWithText("I PREFERE TO BE AT SHADOW").assertExists()
        // The Mod Archive's elysium, with songdb's author learned on opening it.
        details(TrackRef("https://api.modarchive.org/downloads.php?moduleid=37812#elysium.mod", "elysium",
            subtitle = "The Mod Archive/MOD", fileName = "elysium.mod", author = "Jester"),
            "artist" to "Jester", "year" to "1991")
        compose.onNodeWithText("Jester \u00b7 Amiga \u00b7 1991").assertIsDisplayed()
        compose.onNodeWithText("Jester").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "pl-w360dp-h800dp-xhdpi")
    fun `actual dock retains the Polish idle subtitle`() {
        activity.get().setContent { MaterialTheme { PlayerDock(PlayerUiState(),
            onSeek = {}, onKeep = {}, onExpand = {}, onBrowse = {}, onPlayPause = {},
            onPrevious = {}, onPreviousFile = {}, onNext = {}, onNextFile = {}, onShuffle = {}, onRepeat = {}) } }
        compose.onNodeWithText(activity.get().getString(R.string.dock_idle_subtitle)).assertIsDisplayed()
    }
}
