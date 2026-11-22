// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.player.ActiveQueue
import com.przunk.protracktor.player.BrowseState
import com.przunk.protracktor.player.Platforms
import com.przunk.protracktor.player.PlayQueue
import com.przunk.protracktor.player.PlayerUiState
import com.przunk.protracktor.player.QueueSource
import com.przunk.protracktor.player.RepeatMode
import com.przunk.protracktor.player.SearchScope
import com.przunk.protracktor.player.TrackRef
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/** RV-B037: "on" and "chosen" are told by more than colour -- a shape a test can see. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en-w360dp-h800dp-xhdpi")
class StateMarksTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val tunes = (1..4).map { TrackRef("t$it", "Tune $it", fileName = "t$it.mod") }

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        activity.setContent { MaterialTheme { Surface { content() } } }
        compose.waitForIdle()
    }

    private fun lit() = compose.onAllNodesWithTag("toggle-lit", useUnmergedTree = true).fetchSemanticsNodes().size

    private fun dock(shuffle: Boolean, repeat: RepeatMode) {
        val queue = PlayQueue(tunes).startAt(0).withShuffle(shuffle, seed = 1L).withRepeat(repeat)
        show {
            PlayerDock(PlayerUiState(queue = queue, playback = ActiveQueue(QueueSource.Playlist(1L), queue), playing = true),
                {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, insetBottom = false)
        }
    }

    @Test fun `shuffle and repeat that are off have no background`() { dock(false, RepeatMode.OFF); assertEquals(0, lit()) }
    @Test fun `shuffle on has one`() { dock(true, RepeatMode.OFF); assertEquals(1, lit()) }
    @Test fun `shuffle and repeat on have one each`() { dock(true, RepeatMode.PLAYLIST); assertEquals(2, lit()) }

    @Test fun `the chosen scope tile says it is selected`() {
        show {
            SearchScopePanel(BrowseState(searchScope = SearchScope.ByPlatform(setOf("amiga")),
                platformCounts = Platforms.all.associate { it.id to 10 }), {}, {}, {})
        }
        val selected = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true), useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertEquals(2, selected.size) // the By platform tile, and the Amiga chip
    }

    @Test fun `a chip keeps its width when chosen, and says it is selected`() {
        var chosen by androidx.compose.runtime.mutableStateOf(false)
        show {
            androidx.compose.foundation.layout.Row {
                StateChip(selected = chosen, onClick = {}, label = { Text("Amiga") })
            }
        }
        val before = compose.onAllNodes(androidx.compose.ui.test.hasText("Amiga")).fetchSemanticsNodes().single().boundsInRoot.width
        chosen = true
        compose.waitForIdle()
        val node = compose.onAllNodes(androidx.compose.ui.test.hasText("Amiga")).fetchSemanticsNodes().single()
        assertEquals(before, node.boundsInRoot.width, 0.5f) // nothing beside it moves
        assertEquals(true, node.config.getOrElseNullable(SemanticsProperties.Selected) { null })
    }
}
