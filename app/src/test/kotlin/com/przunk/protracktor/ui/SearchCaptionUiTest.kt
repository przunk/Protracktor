// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.app.Application
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.R
import com.przunk.protracktor.data.CatalogueGroup
import com.przunk.protracktor.data.CatalogueSummary
import com.przunk.protracktor.data.CatalogueStore
import com.przunk.protracktor.data.GrantedFolder
import com.przunk.protracktor.net.CatalogueEntry
import com.przunk.protracktor.net.Modland
import com.przunk.protracktor.player.BrowseDomain
import com.przunk.protracktor.player.LocalTree
import com.przunk.protracktor.player.TrackRef
import org.junit.Assert.assertEquals
import org.robolectric.Shadows.shadowOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import androidx.compose.ui.test.onAllNodesWithText

/**
 * C146: the search's "showing N of about M matches" is the search's own line. Left in the state after
 * a search with 450,000 matches, it showed under an AMP author's one tune, where it is untrue.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en-w360dp-h800dp-xhdpi")
class SearchCaptionUiTest : PlaybackShellTest() {
    private val amp = CatalogueSummary(id = "amp", displayName = "AMP", trackCount = 9, indexedAt = 1L)
    private val swanTune = TrackRef("amp://F/Swan(Poland)/FST.tune.gz", "FST.tune", author = "Swan(Poland)", fileName = "FST.tune.gz")

    private fun captionShown(): Boolean {
        val line = application.getString(R.string.browse_search_capped, 1, 450_000)
        return compose.onAllNodesWithText(line).fetchSemanticsNodes().isNotEmpty()
    }

    private fun show(state: (com.przunk.protracktor.player.BrowseState) -> com.przunk.protracktor.player.BrowseState) {
        compose.onNodeWithText(application.getString(R.string.action_browse)).performClick()
        frame()
        compose.runOnIdle { browse.value = state(browse.value) }
        frame(300)
    }

    @Test fun `an author's folder does not carry the last search's count`() {
        show {
            it.copy(domain = BrowseDomain.ONLINE, openCatalogue = amp, openFormat = "FST", openAuthor = "Swan(Poland)",
                groups = emptyList(), tracks = listOf(swanTune), loading = false, searchMatches = 450_000)
        }
        compose.onNodeWithText("FST.tune").assertExists()
        org.junit.Assert.assertFalse(captionShown())
    }

    @Test fun `search results still say how many they show of how many`() {
        show {
            it.copy(domain = BrowseDomain.SEARCH, query = "a", searched = true, tracks = listOf(swanTune),
                loading = false, searchMatches = 450_000)
        }
        org.junit.Assert.assertTrue(captionShown())
    }
}
