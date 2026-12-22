// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.AppTheme
import com.przunk.protracktor.player.FloatingControlsState
import com.przunk.protracktor.screenshot.render
import com.przunk.protracktor.ui.theme.ProtracktorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** In the ordinary suite, not the screenshots: what the line draws is the whole of what it does. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h800dp-xhdpi")
class FloatingProgressLineTest {
    /**
     * B75: the played part of the line is drawn to the fraction. Pixels, because the line says
     * nothing to TalkBack and has no other trace to test: the longest run of the played colour in any
     * row is the played part. The line is 288 dp less the panel's 6 dp and the line's 8 dp each side.
     */
    @Test fun `the progress line's played part is as long as the tune has played`() {
        fun run(progress: Float): Int {
            var played = Color.Unspecified
            val bitmap = render(720, 400) {
                ProtracktorTheme(AppTheme.DARK, dynamicColour = false) {
                    played = androidx.compose.material3.MaterialTheme.colorScheme.primary
                    Box(Modifier.fillMaxSize().background(Color.Black)) {
                        FloatingControlsPanel(FloatingControlsState(true, true, false, true, true, null, true, true,
                            progress = progress), {}, {}, {}, { _, _ -> }, {}, { _, _ -> }, {}, {}, {}, Modifier.width(288.dp))
                    }
                }
            }
            val target = played.toArgb()
            fun near(pixel: Int) = listOf(16, 8, 0).all { kotlin.math.abs((pixel shr it and 255) - (target shr it and 255)) <= 6 }
            return (0 until bitmap.height).maxOf { y ->
                var best = 0; var now = 0
                for (x in 0 until bitmap.width) { now = if (near(bitmap.getPixel(x, y))) now + 1 else 0; best = maxOf(best, now) }
                best
            }
        }
        val line = (288 - 2 * 6 - 2 * 8) * 2 // xhdpi
        assertEquals(line * .5f, run(.5f).toFloat(), 4f)
        assertEquals(line * .9f, run(.9f).toFloat(), 4f)
        assertTrue("an empty line draws no played part", run(0f) < 4)
    }

}
