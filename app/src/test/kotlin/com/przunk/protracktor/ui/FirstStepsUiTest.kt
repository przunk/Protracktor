// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import android.app.Application
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.R
import com.przunk.protracktor.data.CatalogueSummary
import com.przunk.protracktor.net.ModArchive
import com.przunk.protracktor.player.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import org.robolectric.util.ReflectionHelpers

/** B76: the first steps, in the real shell: The Mod Archive's row and the two empty screens. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en-w360dp-h800dp-xhdpi")
class FirstStepsUiTest : PlaybackShellTest() {
    private val held = CatalogueSummary("modland", "Modland", trackCount = 9, indexedAt = 1L)
    private val live = CatalogueSummary(ModArchive.id, ModArchive.displayName, trackCount = 0, indexedAt = null, isOnlineOnly = true)
    private fun text(id: Int) = application.getString(id)
    private fun inScreen(id: Int) = compose.onNode(
        hasText(text(id)) and hasClickAction() and !hasAnyAncestor(hasTestTag("shell-navigation")))

    // Search reads the catalogues, which ask the native decoders what they play; the host has none.
    @org.junit.Before fun hostDecoders() {
        val catalogues = ReflectionHelpers.getField<CatalogueBrowser>(controller, "catalogueBrowser")
        ReflectionHelpers.setField(catalogues, "backends", { "host-fixture" })
    }

    private fun show(vararg catalogues: CatalogueSummary) {
        compose.runOnIdle {
            player.value = PlayerUiState(restored = true)
            browse.value = browse.value.copy(catalogues = catalogues.toList(), knowsWhatIsHeld = true)
        }
        frame(300)
    }

    @Test fun `The Mod Archive's row opens Search on it, ready to type, and Back returns to the list`() {
        compose.onNodeWithTag("nav-browse").performClick()
        frame(300)
        compose.runOnIdle { browse.value = browse.value.copy(domain = BrowseDomain.ONLINE, catalogues = listOf(live)) }
        frame(300)
        compose.onNode(hasText(ModArchive.displayName) and hasClickAction()).performClick()
        frame(500)
        compose.runOnIdle {
            assertEquals(BrowseDomain.SEARCH, browse.value.domain)
            assertEquals(SearchScope.Online(setOf(ModArchive.id)), browse.value.searchScope)
        }
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.runOnIdle { activity.get().onBackPressedDispatcher.onBackPressed() }
        frame(500)
        compose.runOnIdle { assertEquals(BrowseDomain.ONLINE, browse.value.domain) }
        compose.onNodeWithText(ModArchive.displayName).assertExists()
    }

    @Test fun `a local folder's own folders do not follow into Search, History or a catalogue`() {
        for (tab in listOf("search", "history")) {
            compose.onNodeWithTag("nav-browse").performClick()
            frame(300)
            compose.runOnIdle {
                browse.value = browse.value.copy(domain = BrowseDomain.LOCAL,
                    openFolder = com.przunk.protracktor.data.GrantedFolder("content://first.steps/Suno", "Suno"),
                    folderAll = listOf("Suno/Chiptune" to tune), folderRoot = "Suno", folderAt = "Suno",
                    subfolders = listOf(LocalTree.Folder("Chiptune", "Suno/Chiptune", 42)), loading = false)
            }
            frame(300)
            compose.onNodeWithText("Chiptune").assertIsDisplayed()
            compose.runOnIdle { controller.openDomain(if (tab == "search") BrowseDomain.SEARCH else BrowseDomain.HISTORY) }
            frame(500)
            compose.onNodeWithText("Chiptune").assertDoesNotExist()
        }
    }

    @Test fun `an empty playlist with a catalogue here offers its music`() {
        show(held)
        compose.onNodeWithText(text(R.string.playlist_empty_body_catalogue)).assertIsDisplayed()
        inScreen(R.string.action_browse).assertIsDisplayed()
        inScreen(R.string.nav_random).assertIsDisplayed().performClick()
        frame(300)
        compose.onNodeWithTag("random-dice").assertExists()
    }

    @Test fun `an empty playlist with nothing here offers the download`() {
        show(live)
        compose.onNodeWithText(text(R.string.playlist_empty_body_nothing_held)).assertIsDisplayed()
        inScreen(R.string.download_pick_open).assertIsDisplayed()
        inScreen(R.string.nav_random).assertDoesNotExist()
    }

    private fun emptyRandom(scope: RandomScope, vararg catalogues: CatalogueSummary) {
        compose.onNodeWithTag("nav-random").performClick()
        frame(300)
        compose.runOnIdle {
            player.value = PlayerUiState(restored = true, randomExhausted = true)
            browse.value = browse.value.copy(catalogues = catalogues.toList(), knowsWhatIsHeld = true, randomScope = scope)
        }
        frame(300)
    }

    @Test fun `Random with nothing here offers the download`() {
        emptyRandom(RandomScope.Everything, live)
        compose.onNodeWithText(text(R.string.random_nothing_held)).assertIsDisplayed()
        inScreen(R.string.download_pick_open).assertIsDisplayed()
        inScreen(R.string.nav_random).assertDoesNotExist()
    }

    @Test fun `Random that a filter left empty says so and can be tried again`() {
        emptyRandom(RandomScope.OnPlatform("c64"), held)
        compose.onNodeWithText(text(R.string.random_nothing_to_pick)).assertIsDisplayed()
        inScreen(R.string.random_filter).assertIsDisplayed()
        inScreen(R.string.nav_random).assertIsDisplayed()
        inScreen(R.string.download_pick_open).assertDoesNotExist()
    }

    @Test fun `another filter chosen over an empty Random draws at once`() {
        emptyRandom(RandomScope.OnPlatform("c64"), held)
        inScreen(R.string.random_filter).performClick()
        frame(500)
        inScreen(R.string.random_scope_everything).performClick()
        repeat(100) { if (player.value.message == null) { Thread.sleep(5); frame() } }
        // The host's own database holds no index, so the draw it made says so.
        assertEquals(text(R.string.notice_random_nothing_indexed), player.value.message?.text)
    }

    @Test fun `Random says it is rolling while another tune still plays`() {
        emptyRandom(RandomScope.Everything, held)
        compose.runOnIdle {
            player.value = player.value.copy(queue = PlayQueue(listOf(tune)).startAt(0), playing = true,
                rolling = true, randomExhausted = false)
        }
        frame(300)
        // One node: the list's own. The dock names the tune that plays.
        compose.onNodeWithText(text(R.string.random_rolling)).assertIsDisplayed()
        inScreen(R.string.nav_random).assertDoesNotExist()
    }

    @Test fun `Random says its switch is on, and with everything heard offers to include heard tunes`() {
        emptyRandom(RandomScope.Everything, held)
        compose.onNodeWithText("Everything").assertIsDisplayed()
        compose.runOnIdle {
            player.value = player.value.copy(randomAllHeard = true)
            browse.value = browse.value.copy(randomUnheard = true)
        }
        frame(300)
        compose.onNodeWithText("Everything · not heard yet").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.random_all_heard)).assertIsDisplayed()
        inScreen(R.string.random_include_heard).performClick()
        frame(300)
        compose.runOnIdle { org.junit.Assert.assertFalse(browse.value.randomUnheard) }
    }
}
