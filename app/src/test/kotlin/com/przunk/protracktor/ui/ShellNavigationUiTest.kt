// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.R
import com.przunk.protracktor.player.BrowseDomain
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import org.robolectric.util.ReflectionHelpers

/** Redesign E1: the navigation bar and More, in the real shell. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en-w360dp-h800dp-xhdpi")
class ShellNavigationUiTest : PlaybackShellTest() {
    // Search reads the catalogues, which ask the native decoders what they play; the host has none.
    @org.junit.Before fun hostDecoders() {
        val catalogues = ReflectionHelpers.getField<com.przunk.protracktor.player.CatalogueBrowser>(controller, "catalogueBrowser")
        ReflectionHelpers.setField(catalogues, "backends", { "host-fixture" })
    }

    private fun tab(name: String) = compose.onNodeWithTag("nav-$name")
    private fun open(name: String) { tab(name).performClick(); frame(500) }
    private fun marked(name: String) = tab(name).assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
    private fun back() { compose.runOnIdle { activity.get().onBackPressedDispatcher.onBackPressed() }; frame(500) }
    private fun more(label: Int) = compose.onNode(hasText(application.getString(label)) and hasAnyAncestor(hasTestTag("more-sheet")))
    private fun atPlaylist() { compose.onNodeWithTag("playlist-chooser").assertIsDisplayed(); marked("playlist") }

    @Test fun `each tab opens its place and marks itself, and Back from it returns to the playlist`() {
        atPlaylist()
        open("browse")
        compose.onNodeWithText("Online catalogues").assertIsDisplayed()
        marked("browse")
        back()
        atPlaylist()

        open("search")
        compose.runOnIdle { assertEquals(BrowseDomain.SEARCH, browse.value.domain) }
        marked("search")
        // The bar above says where this is: Search, not Browse's own title.
        compose.onNode(hasText(application.getString(R.string.nav_search)) and !hasAnyAncestor(hasTestTag("shell-navigation")))
            .assertExists()
        compose.onNode(hasText(application.getString(R.string.browse_title)) and !hasAnyAncestor(hasTestTag("shell-navigation")))
            .assertDoesNotExist()
        // Search's top is the tab's top: Back leaves, rather than walking to Browse's start.
        back()
        atPlaylist()
        compose.onNodeWithText("Online catalogues").assertDoesNotExist()

        open("random")
        marked("random")
        compose.onNodeWithTag("random-dice").assertExists()
        back()
        atPlaylist()
    }

    @Test fun `a tab replaces where you were, and Playlist leaves everything`() {
        open("browse")
        open("random")
        marked("random")
        open("playlist")
        atPlaylist()
        // Nothing left underneath: Back from the playlist does not reopen Random or Browse.
        back()
        compose.onNodeWithTag("random-dice").assertDoesNotExist()
        compose.onNodeWithText("Online catalogues").assertDoesNotExist()
    }

    @Test fun `More holds Alarms, WEB and Settings, and opens again after one is used`() {
        open("more")
        // History and Saved places are Browse's, not More's.
        more(R.string.domain_history_title).assertDoesNotExist()
        more(R.string.saved_places_title).assertDoesNotExist()
        more(R.string.settings_title).performClick()
        frame(500)
        marked("more")
        back()
        atPlaylist()
        open("more")
        compose.onNodeWithTag("more-sheet").assertExists()
        more(R.string.settings_title).performClick()
        frame(500)
        back()
        atPlaylist()
    }

    @Test fun `History opened from Browse is Browse's, and Back returns to Browse's start`() {
        open("browse")
        compose.onNode(hasText(application.getString(R.string.domain_history_title)) and !hasAnyAncestor(hasTestTag("shell-navigation")))
            .performClick()
        frame(500)
        compose.runOnIdle { assertEquals(BrowseDomain.HISTORY, browse.value.domain) }
        marked("browse")
        back()
        compose.onNodeWithText("Online catalogues").assertIsDisplayed()
        marked("browse")
    }

    @Test fun `the top row has no Browse, WEB or Settings any more`() {
        listOf(R.string.action_send_to_browser, R.string.settings_title).forEach { id ->
            compose.onNode(hasText(application.getString(id)) and !hasAnyAncestor(hasTestTag("more-sheet")))
                .assertDoesNotExist()
        }
        // Browse is only the tab.
        compose.onAllNodesWithText(application.getString(R.string.action_browse)).assertCountEquals(1)
        compose.onNode(hasText(application.getString(R.string.action_browse)) and hasAnyAncestor(hasTestTag("shell-navigation")))
            .assertExists()
    }

    @Test fun `WEB in More sends the playlist, here saying there is nothing to send`() {
        open("more")
        more(R.string.action_send_to_browser).performClick()
        frame(500)
        compose.onNodeWithTag("more-sheet").assertDoesNotExist()
        compose.onNodeWithText(application.getString(R.string.notice_nothing_to_send)).assertExists()
        // It belongs to the tab it was said on (B79).
        frame(1_000)
        open("browse")
        compose.onNodeWithTag("dock-notice").assertDoesNotExist()
    }

    private fun openScanner() {
        open("more")
        more(R.string.action_send_to_browser).performTouchInput { longClick() }
        frame(800)
        compose.onNodeWithText(application.getString(R.string.action_send_as_link)).assertExists()
    }

    @Test fun `holding WEB in More opens the scanner with both bars kept, and Back closes it`() {
        openScanner()
        // The bar stays, with More marked, as in any other place (2026-11-12); so does the dock.
        compose.onNodeWithTag("shell-navigation").assertIsDisplayed()
        marked("more")
        compose.onNodeWithTag("player-dock").assertIsDisplayed()
        back()
        compose.onNodeWithText(application.getString(R.string.action_send_as_link)).assertDoesNotExist()
        atPlaylist()
    }

    @Test fun `a tab leaves the scanner like any other place`() {
        openScanner()
        open("playlist")
        compose.onNodeWithText(application.getString(R.string.action_send_as_link)).assertDoesNotExist()
        atPlaylist()
    }

    @Test fun `History's search is on the top bar, and Back closes it and clears its words before leaving`() {
        open("browse")
        compose.onNode(hasText(application.getString(R.string.domain_history_title)) and !hasAnyAncestor(hasTestTag("shell-navigation")))
            .performClick()
        frame(500)
        compose.onNodeWithTag("browse-filter-field").assertDoesNotExist()
        compose.onNodeWithTag("history-search-action").performClick()
        frame(300)
        compose.onNodeWithTag("browse-filter-field").assertIsDisplayed()
        compose.onNodeWithText(application.getString(R.string.history_search_label)).assertExists()
        compose.onNodeWithTag("history-search-action").assertDoesNotExist()
        compose.onNodeWithTag("browse-filter-field").performTextInput("jester")
        frame(500)
        compose.runOnIdle { assertEquals("jester", browse.value.historyQuery) }
        back()
        compose.onNodeWithTag("browse-filter-field").assertDoesNotExist()
        compose.runOnIdle { assertEquals("", browse.value.historyQuery) }
        compose.runOnIdle { assertEquals(BrowseDomain.HISTORY, browse.value.domain) }
        compose.onNodeWithTag("clear-history").assertExists()
    }

    private fun openHistoryWith(entries: Int) {
        val writes = ReflectionHelpers.getField<com.przunk.protracktor.player.HistoryWrites>(controller, "historyWrites")
        compose.runOnIdle {
            repeat(entries) { i -> writes.record(com.przunk.protracktor.player.TrackRef("history-$i", "History tune $i"), writes.generation) }
        }
        frame(1500)
        open("browse")
        compose.onNode(hasText(application.getString(R.string.domain_history_title)) and !hasAnyAncestor(hasTestTag("shell-navigation")))
            .performClick()
        // The writes land on the database's own thread; History shows them once they have.
        repeat(50) {
            // A frame more once they are counted, so the rows are drawn too.
            if (browse.value.historyTotal >= entries && !browse.value.loading) { frame(300); return }
            frame(200)
        }
        throw AssertionError("History did not show $entries entries: ${browse.value.historyTotal}")
    }

    @Test fun `in History nothing stands above the first tune, and selecting is said on the top bar`() {
        openHistoryWith(3)
        compose.onNodeWithTag("browse-tracks-header").assertDoesNotExist()
        val first = compose.onNodeWithText("History tune 2").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText("History tune 2").performTouchInput { longClick() }
        frame(500)
        // The bar takes the selection over: the way out, how many, Select all; the list did not move.
        compose.onNodeWithTag("top-selection-count").assertTextEquals("1 selected")
        compose.onNodeWithTag("browse-tracks-header").assertDoesNotExist()
        assertEquals(first, compose.onNodeWithText("History tune 2").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithTag("history-search-action").assertDoesNotExist()
        compose.onNodeWithTag("top-select-all").performClick()
        frame(300)
        compose.onNodeWithTag("top-selection-count").assertTextEquals("3 selected")
        compose.onNodeWithTag("top-selection-exit").performClick()
        frame(300)
        compose.onNodeWithTag("top-selection-count").assertDoesNotExist()
        compose.onNodeWithText(application.getString(R.string.domain_history_title)).assertIsDisplayed()
        compose.onNodeWithTag("history-search-action").assertExists()
    }

    @Test
    @Config(sdk = [29], application = Application::class, qualifiers = "pl-w360dp-h800dp-xhdpi")
    fun `in Polish too, a held History row starts the selection on the top bar`() {
        openHistoryWith(3)
        compose.onNodeWithText("History tune 2").performTouchInput { longClick() }
        frame(500)
        compose.onNodeWithTag("top-selection-count").assertTextEquals("1 zaznaczony")
    }
}
