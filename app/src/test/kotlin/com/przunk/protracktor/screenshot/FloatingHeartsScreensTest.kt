// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.AppTheme
import com.przunk.protracktor.player.FloatingControlsState
import com.przunk.protracktor.player.KeepArm
import com.przunk.protracktor.player.PlaylistHeart
import com.przunk.protracktor.player.TrackRef
import com.przunk.protracktor.ui.FloatingControlsPanel
import com.przunk.protracktor.ui.theme.ProtracktorTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every state of the floating heart (B78), a panel each: adding, then removing, at rest, armed and done. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "pl-w360dp-h800dp-xhdpi")
class FloatingHeartsScreensTest {
    private fun picture(name: String, theme: AppTheme) {
        val taps = mutableListOf<() -> Unit>()
        render(720, 1500, atMillis = 400, gesture = { taps.forEach { it() }; Snapshot.sendApplyNotifications() }) {
            ProtracktorTheme(theme, dynamicColour = false) {
                Column(Modifier.fillMaxSize().background(Color(0xFFE5E8DF)).padding(horizontal = 36.dp)) {
                    for (member in listOf(false, true)) for (count in 0..2) {
                        val heart = PlaylistHeart(PlaylistHeart.Request("song", 7), TrackRef("song", "Song"), "Ulubione", member, false)
                        val keep = remember { KeepArm().also { arm -> repeat(count) { taps += { arm.tap(heart, 0, 60_000) } } } }
                        FloatingControlsPanel(FloatingControlsState(true, true, false, true, true, heart, true, true,
                            "Space Debris \u00b7 Captain", .35f), {}, {}, {}, { _, _ -> }, {}, { _, _ -> }, {}, {}, {},
                            Modifier.padding(top = 12.dp).width(288.dp), keep = keep, clock = { 0L })
                    }
                }
            }
        }.saveAs("floating-hearts-$name")
    }

    // One test: Compose draws again, so the tapped buttons appear, only in the first test of a process.
    @Test fun states() {
        picture("dark", AppTheme.DARK)
        picture("light", AppTheme.LIGHT)
        film("dark", AppTheme.DARK)
        film("light", AppTheme.LIGHT)
    }

    /** The dock's burst, moment by moment, twice its size. */
    private fun film(name: String, theme: AppTheme) = render(720, 640, atMillis = 200) {
        ProtracktorTheme(theme, dynamicColour = false) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                androidx.compose.ui.unit.Density(density.density * 2f, 1f)) {
                Column(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer)) {
                    for (row in 0..2) androidx.compose.foundation.layout.Row {
                        for (column in 0..3) com.przunk.protracktor.ui.HeartBurst({ FILM[row * 4 + column] },
                            Modifier.padding(start = 0.dp).size(44.dp))
                    }
                }
            }
        }
    }.saveAs("dock-heart-$name")
    private val FILM = listOf(.02f, .12f, .26f, .32f, .36f, .4f, .45f, .5f, .56f, .62f, .8f, .94f)
}
