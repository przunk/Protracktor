// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/** B50: the hold hint points at a hold in the main window, never at one inside a dialog. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class HoldHintWindowTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun show(inDialog: Boolean): Hints {
        val hints = Hints(read = { emptySet() }, write = {})
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible().get()
        activity.setContent {
            CompositionLocalProvider(LocalHints provides hints, LocalShellView provides LocalView.current) {
                MaterialTheme {
                    val hold = @androidx.compose.runtime.Composable {
                        HoldToConfirm(PlayerIcons.Remove, "Delete", onConfirm = {}, askFirst = false)
                    }
                    if (inDialog) Dialog(onDismissRequest = {}) { hold() } else hold()
                }
            }
        }
        compose.waitForIdle()
        return hints
    }

    @Test fun `in the main window the hold is the hint's anchor`() {
        assertNotNull(show(inDialog = false).anchorOf(Hint.HOLD))
    }

    @Test fun `in a dialog it is not`() {
        assertNull(show(inDialog = true).anchorOf(Hint.HOLD))
    }
}
