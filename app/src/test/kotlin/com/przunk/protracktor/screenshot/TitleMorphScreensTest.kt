// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.AppTheme
import com.przunk.protracktor.ui.MorphingTitle
import com.przunk.protracktor.ui.RunningMorph
import com.przunk.protracktor.ui.theme.ProtracktorTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** B80: fourteen moments of one second, a line each, for two titles. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "pl-w360dp-h800dp-xhdpi")
class TitleMorphScreensTest {
    private fun film(name: String, theme: AppTheme, from: String, to: String) = render(720, 1000, atMillis = 64) {
        ProtracktorTheme(theme, dynamicColour = false) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(16.dp)) {
                    for (moment in 0..13) MorphingTitle(to, RunningMorph(from, to, moment / 13f), Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }.saveAs("title-morph-$name")

    @Test fun moments() {
        film("dark", AppTheme.DARK, "elysium.mod", "Elysium (remix)")
        film("light", AppTheme.LIGHT, "elysium.mod", "Elysium (remix)")
        film("long", AppTheme.DARK, "bth.xm", "Beyond the Horizon, the very long extended remix")
    }
}
