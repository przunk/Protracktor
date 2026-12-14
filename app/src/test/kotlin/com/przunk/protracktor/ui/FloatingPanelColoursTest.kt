// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.ui.theme.ProtracktorLightColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** B71: the floating panel in the app's colours reads over whatever it covers, black and white included. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class FloatingPanelColoursTest {
    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + .05f) / (dark + .05f)
    }

    private val schemes: Map<String, ColorScheme> by lazy {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        mapOf("light" to ProtracktorLightColors, "dark" to darkColorScheme(),
            "light wallpaper" to dynamicLightColorScheme(context), "dark wallpaper" to dynamicDarkColorScheme(context))
    }

    @Test fun `the tune and the captions keep 4,5 to 1 over black and over white`() {
        for ((name, scheme) in schemes) {
            val colours = FloatingPanelColours.of(scheme)
            assertEquals("$name: the buttons let nothing through", 1f, colours.button.alpha, 0f)
            for (under in listOf(Color.Black, Color.White)) {
                val panel = colours.panel.compositeOver(under)
                for ((what, ratio) in mapOf("tune" to contrast(colours.tune.compositeOver(panel), panel),
                    "text" to contrast(colours.onPanel.compositeOver(panel), panel),
                    "caption" to contrast(colours.onButton, colours.button)))
                    assertTrue("$name over $under: $what $ratio", ratio >= 4.5f)
            }
        }
    }

    /** 3 to 1 is the measure for shapes rather than text: the played part must stand out from both. */
    @Test fun `the progress line's played part stands out from the panel and from the rest of the line (B75)`() {
        for ((name, scheme) in schemes) {
            val colours = FloatingPanelColours.of(scheme)
            for (under in listOf(Color.Black, Color.White)) {
                val panel = colours.panel.compositeOver(under)
                val rest = colours.unplayed.compositeOver(panel)
                val played = colours.played.compositeOver(panel)
                for ((what, ratio) in mapOf("panel" to contrast(played, panel), "rest" to contrast(played, rest)))
                    assertTrue("$name over $under: played against $what $ratio", ratio >= 3f)
            }
        }
    }

    @Test fun `each scheme gives its own panel`() {
        assertEquals(schemes.size, schemes.values.map { FloatingPanelColours.of(it).panel }.toSet().size)
    }
}
