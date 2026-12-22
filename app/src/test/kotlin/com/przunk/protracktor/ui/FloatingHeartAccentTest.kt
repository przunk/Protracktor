// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.AppTheme
import com.przunk.protracktor.player.FloatingControlsState
import com.przunk.protracktor.player.KeepArm
import com.przunk.protracktor.player.PlaylistHeart
import com.przunk.protracktor.player.TrackRef
import com.przunk.protracktor.screenshot.render
import com.przunk.protracktor.ui.theme.ProtracktorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** B78: a heart waiting for its second tap takes Play's colour, and only then. Its own class: Compose draws again only in a process's first test. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "en-w360dp-h800dp-xhdpi")
class FloatingHeartAccentTest {
    private val heart = PlaylistHeart(PlaylistHeart.Request("song", 7), TrackRef("song", "Song"), "My list", false, false)

    /** Pixels of the theme's strong colour, after [taps] on the heart. */
    private fun strong(taps: Int): Int {
        var primary = Color.Unspecified
        val keep = KeepArm()
        val picture = render(720, 300, atMillis = 300, gesture = {
            repeat(taps) { keep.tap(heart, 0, 60_000) }; Snapshot.sendApplyNotifications()
        }) {
            ProtracktorTheme(AppTheme.DARK, dynamicColour = false) {
                primary = androidx.compose.material3.MaterialTheme.colorScheme.primary
                FloatingControlsPanel(FloatingControlsState(true, true, false, true, true, heart, true, true),
                    {}, {}, {}, { _, _ -> }, {}, { _, _ -> }, {}, {}, {}, Modifier.width(288.dp), keep = keep, clock = { 0L })
            }
        }
        val wanted = primary.toArgb()
        val pixels = IntArray(picture.width * picture.height)
        picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
        return pixels.count { it == wanted }
    }

    @Test fun accent() {
        assertEquals("at rest", 0, strong(0))
        // The button is about 63 x 76 dp at two pixels a dp; the icon and the caption take some of it.
        val armed = strong(1)
        assertTrue("$armed", armed > 10_000)
        assertEquals("done", 0, strong(2))
    }
}
