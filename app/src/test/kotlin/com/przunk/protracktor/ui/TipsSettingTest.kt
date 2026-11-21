// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/** B50: Settings' Show again puts every hint back, and then says there is nothing more to do. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class TipsSettingTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun `Show again brings the hints back and says so`() {
        var stored = setOf(Hint.DOCK.key)
        val hints = Hints(read = { stored }, write = { stored = it })
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { MaterialTheme { Surface { TipsSetting(hints) } } }
        compose.onNodeWithTag("settings-tips-again").assertIsEnabled().performClick()
        compose.waitForIdle()
        assertTrue(hints.unseen(Hint.DOCK))
        assertTrue(stored.isEmpty())
        compose.onNodeWithTag("settings-tips-detail", useUnmergedTree = true).assertTextEquals(activity.getString(R.string.settings_tips_all_shown))
        compose.onNodeWithTag("settings-tips-again").assertIsNotEnabled()
    }
}
