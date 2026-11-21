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
import androidx.activity.compose.setContent
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.przunk.protracktor.Appearance
import com.przunk.protracktor.R
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

/** B50: the welcome screen on a fresh install, through the real shell. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en-w360dp-h800dp-xhdpi")
class WelcomeShellTest : PlaybackShellTest() {
    override val welcomeAlreadySeen = false

    private fun welcomeShown() = compose.onAllNodesWithTag("welcome").fetchSemanticsNodes().isNotEmpty()

    @Test fun `a fresh install is welcomed, and Later puts it away for good`() {
        frame(500)
        assertTrue(welcomeShown())
        compose.onNodeWithTag("welcome-later").performClick()
        frame(500)
        assertFalse(welcomeShown())
        assertTrue(Appearance.welcomeSeen(application))
        // The app started again does not greet again.
        activity.get().setContent { androidx.compose.material3.MaterialTheme { ProtracktorApp(viewModel = com.przunk.protracktor.player.PlayerViewModel(application)) } }
        frame(500)
        assertFalse(welcomeShown())
    }

    @Test fun `Online catalogues opens the download picker`() {
        frame(500)
        compose.onNodeWithTag("welcome-online").performClick()
        frame(800)
        assertFalse(welcomeShown())
        assertTrue(Appearance.welcomeSeen(application))
        assertTrue(compose.onAllNodesWithText(application.getString(R.string.download_pick_title)).fetchSemanticsNodes().isNotEmpty())
    }
}

/** B50: an install already in use, updated, is never greeted as new. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en-w360dp-h800dp-xhdpi")
class WelcomeInUseShellTest : PlaybackShellTest() {
    override val welcomeAlreadySeen = false

    override fun beforeShell() = kotlinx.coroutines.runBlocking {
        val store = com.przunk.protracktor.data.LibraryStore(application)
        val id = store.createPlaylist("Favorites")
        store.replaceTracks(id, listOf(tune))
    }

    @Test fun `a phone with a playlist of tunes is not welcomed, and that is recorded`() {
        frame(800)
        assertFalse(compose.onAllNodesWithTag("welcome").fetchSemanticsNodes().isNotEmpty())
        assertTrue(Appearance.welcomeSeen(application))
    }
}

/** B50: a first launch that opens a file from outside is about that file; the welcome waits. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en-w360dp-h800dp-xhdpi")
class WelcomeFromOutsideShellTest : PlaybackShellTest() {
    override val welcomeAlreadySeen = false
    override val externalOpen: android.net.Uri = android.net.Uri.parse("content://welcome.test/tune.mod")

    @Test fun `opened from outside, the welcome waits for a plain launch, unrecorded`() {
        frame(800)
        assertFalse(compose.onAllNodesWithTag("welcome").fetchSemanticsNodes().isNotEmpty())
        assertFalse(Appearance.welcomeSeen(application))
    }
}
