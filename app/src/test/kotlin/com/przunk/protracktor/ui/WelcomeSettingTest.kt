// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/** B50: Settings' Show again opens the welcome screen. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class WelcomeSettingTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun `Show again opens the welcome`() {
        var opened = 0
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { MaterialTheme { Surface { WelcomeSetting { opened++ } } } }
        compose.onNodeWithTag("settings-welcome-again").performClick()
        compose.waitForIdle()
        assertEquals(1, opened)
    }
}
