// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.screenshot

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.AppTheme
import com.przunk.protracktor.player.FloatingControlsState
import com.przunk.protracktor.player.KeepArm
import com.przunk.protracktor.player.PlaylistHeart
import com.przunk.protracktor.player.TrackRef
import com.przunk.protracktor.ui.FloatingControlsPanel
import com.przunk.protracktor.ui.FloatingPanelColours
import com.przunk.protracktor.ui.theme.ProtracktorTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** B71's colour variants on the real panel, over something like a map; host previews, not a phone. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "pl-w360dp-h1100dp-xhdpi")
class FloatingColoursScreensTest {
    private val heart = PlaylistHeart(PlaylistHeart.Request("song", 7), TrackRef("song", "Song"), "Ulubione", false, false)
    private val state = FloatingControlsState(true, true, false, true, true, heart, true, true, "Space Debris · Captain")
    private val toArm = mutableListOf<KeepArm>()
    private val darkPanel = Color(0xDC101820)

    private fun today(scheme: ColorScheme) = FloatingPanelColours(darkPanel, Color.White, Color.White.copy(alpha = .8f),
        Color.White.copy(alpha = .08f), Color.White, scheme.primary, Color.White.copy(alpha = .2f))
    private fun darkAccent(scheme: ColorScheme) = FloatingPanelColours(darkPanel, Color.White, Color.White.copy(alpha = .8f),
        scheme.secondaryContainer, scheme.onSecondaryContainer, scheme.primary, Color.White.copy(alpha = .2f))
    private fun darkLine(scheme: ColorScheme) = today(scheme).copy(tune = scheme.primary)

    @Composable private fun Map(dark: Boolean) = Canvas(Modifier.fillMaxSize()) {
        fun c(light: Long, night: Long) = Color(if (dark) night else light)
        drawRect(c(0xFFE8EAE0, 0xFF1B2430))
        drawRect(c(0xFFBFE3B4, 0xFF1F3A2E), Offset(size.width * .55f, 0f), Size(size.width * .45f, size.height * .4f))
        drawRect(c(0xFFA9D3F0, 0xFF12304A), Offset(0f, size.height * .68f), Size(size.width, size.height * .12f))
        for (n in 0..9) {
            val y = size.height * n / 9f
            drawLine(c(0xFFFFFFFF, 0xFF3B4756), Offset(0f, y), Offset(size.width, y - 160f), 16f)
            drawLine(c(0xFFF7D77E, 0xFF6A5A2C), Offset(size.width * n / 9f, 0f), Offset(size.width * n / 9f + 90f, size.height), 10f)
        }
    }

    @Composable private fun Row(label: String, colours: FloatingPanelColours, dark: Boolean) = Column(Modifier.padding(top = 10.dp)) {
        Text(label, color = if (dark) Color.White else Color.Black, style = MaterialTheme.typography.labelMedium)
        for (armed in listOf(false, true)) {
            val keep = remember { KeepArm().also { if (armed) toArm += it } }
            FloatingControlsPanel(state, {}, {}, {}, { _, _ -> }, {}, { _, _ -> }, {}, {}, {},
                Modifier.width(288.dp).padding(top = 4.dp), keep = keep, colours = colours, clock = { 0L })
        }
    }

    private fun picture(name: String, theme: AppTheme, dynamic: Boolean) {
        val dark = theme == AppTheme.DARK
        toArm.clear()
        render(720, 2040, atMillis = 400, gesture = {
            toArm.forEach { it.tap(heart, 0, 60_000) }
            Snapshot.sendApplyNotifications()
        }) {
            Box(Modifier.fillMaxSize().background(Color.Gray)) {
                Map(dark)
                Column(Modifier.padding(horizontal = 36.dp)) {
                    ProtracktorTheme(theme, dynamic) {
                        val scheme = MaterialTheme.colorScheme
                        Row("Dziś (zawsze ciemny)", today(scheme), dark)
                        Row("A: motyw i kolory aplikacji", FloatingPanelColours.of(scheme), dark)
                        Row("B: ciemny, przyciski w kolorze", darkAccent(scheme), dark)
                        Row("C: ciemny, w kolorze tylko utwór", darkLine(scheme), dark)
                    }
                }
            }
        }.saveAs("b71-$name")
    }

    // One test: Compose draws again, so the armed button appears, only in the first test of a process.
    @Test fun variants() {
        picture("light-own", AppTheme.LIGHT, false)
        picture("dark-own", AppTheme.DARK, false)
        picture("light-wallpaper", AppTheme.LIGHT, true)
        picture("dark-wallpaper", AppTheme.DARK, true)
    }
}
