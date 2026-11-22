// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.AppTheme
import com.przunk.protracktor.R
import com.przunk.protracktor.player.ActiveQueue
import com.przunk.protracktor.player.BrowseState
import com.przunk.protracktor.player.Platforms
import com.przunk.protracktor.player.PlayQueue
import com.przunk.protracktor.player.PlayerUiState
import com.przunk.protracktor.player.QueueSource
import com.przunk.protracktor.player.RepeatMode
import com.przunk.protracktor.player.SearchScope
import com.przunk.protracktor.player.TrackRef
import com.przunk.protracktor.ui.PlayerDock
import com.przunk.protracktor.ui.PlayerIcons
import com.przunk.protracktor.ui.SearchScopePanel
import com.przunk.protracktor.ui.theme.ProtracktorTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Mock-ups for RV-B037 (state shown by colour alone): how "on" could look for the dock's shuffle and
 * repeat, the search scope tiles and the filter chips. Each picture puts **today** -- the real
 * component -- above the variants, which are sketched here and used nowhere in the app. Pictures to
 * choose from (`dist/evidence/rv-b037-mockups/`), not the change.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h800dp-xhdpi")
class StateMockupsTest {
    /** The compact tile's height, as `SearchScopePanel` draws it once a scope is chosen. */
    private val TILE_COMPACT = 44.dp

    private enum class Look { LIGHT, DARK, PURPLE }
    private enum class Toggle { TODAY, FILLED, FILLED_DOT }
    private enum class Tile { TODAY, CHECK, CHECK_OUTLINE }

    /** Close to the dynamic purple of the 2026-11-15 store screenshots; the host has no wallpaper. */
    private val purple: ColorScheme = darkColorScheme(
        primary = Color(0xFFF08AE8), onPrimary = Color(0xFF4A0047),
        primaryContainer = Color(0xFF6A2C6E), onPrimaryContainer = Color(0xFFFFD6F8),
        secondary = Color(0xFFD9BFD8), onSecondary = Color(0xFF3C2B3D),
        secondaryContainer = Color(0xFF5E2E7A), onSecondaryContainer = Color(0xFFF5D9FF),
        background = Color(0xFF17091F), onBackground = Color(0xFFEFDDF0),
        surface = Color(0xFF17091F), onSurface = Color(0xFFEFDDF0),
        surfaceVariant = Color(0xFF3A2440), onSurfaceVariant = Color(0xFFD3BFD6),
        outline = Color(0xFF9C899F),
        surfaceContainerLowest = Color(0xFF120619), surfaceContainerLow = Color(0xFF1F0F28),
        surfaceContainer = Color(0xFF2A1733), surfaceContainerHigh = Color(0xFF33203D),
        surfaceContainerHighest = Color(0xFF3A2440),
    )

    @Composable private fun Themed(look: Look, content: @Composable () -> Unit) {
        val inner: @Composable () -> Unit = {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) { content() }
            }
        }
        when (look) {
            Look.LIGHT -> ProtracktorTheme(AppTheme.LIGHT, dynamicColour = false, content = inner)
            Look.DARK -> ProtracktorTheme(AppTheme.DARK, dynamicColour = false, content = inner)
            Look.PURPLE -> MaterialTheme(colorScheme = purple, content = inner)
        }
    }

    @Composable private fun Title(text: String) {
        Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 2.dp))
    }

    @Composable private fun Caption(text: String) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp))
    }

    // --- shuffle and repeat -----------------------------------------------------------------------

    private val tunes = (1..6).map { TrackRef("t$it", "Tune $it", "Modland", fileName = "tune$it.mod", author = "Someone") }

    private fun dockState(shuffle: Boolean, repeat: RepeatMode): PlayerUiState {
        val queue = PlayQueue(tunes).startAt(1).withShuffle(shuffle, seed = 1L).withRepeat(repeat)
        return PlayerUiState(queue = queue, playback = ActiveQueue(QueueSource.Playlist(1L), queue),
            playing = true, durationSeconds = 200.0, positionSeconds = 64.0)
    }

    /** The dock's transport row as drawn today, sizes copied: 48 dp buttons, 30 dp glyphs. */
    @Composable private fun TransportRow(shuffle: Boolean, repeat: RepeatMode, style: Toggle) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            ToggleMock(PlayerIcons.Shuffle, shuffle, style)
            Icon(PlayerIcons.SkipPrevious, null, Modifier.size(30.dp))
            Box(Modifier.size(64.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                Icon(PlayerIcons.Pause, null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.onPrimary)
            }
            Icon(PlayerIcons.SkipNext, null, Modifier.size(30.dp))
            ToggleMock(if (repeat == RepeatMode.ONE) PlayerIcons.RepeatOne else PlayerIcons.Repeat, repeat != RepeatMode.OFF, style)
        }
    }

    @Composable private fun ToggleMock(icon: ImageVector, on: Boolean, style: Toggle) {
        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            if (on && style != Toggle.TODAY) {
                Box(Modifier.size(46.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape))
            }
            Icon(icon, null, Modifier.size(30.dp), tint = when {
                style == Toggle.TODAY && on -> MaterialTheme.colorScheme.primary
                on -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            })
            if (on && style == Toggle.FILLED_DOT) {
                Box(Modifier.offset(y = 21.dp).size(5.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            }
        }
    }

    @Composable private fun Variant(style: Toggle) {
        Title(when (style) {
            Toggle.TODAY -> "Today (colour only)"
            Toggle.FILLED -> "A: a filled background when on"
            Toggle.FILLED_DOT -> "B: a filled background and a dot when on"
        })
        Caption("shuffle off, repeat off")
        TransportRow(false, RepeatMode.OFF, style)
        Caption("shuffle on, repeat all")
        TransportRow(true, RepeatMode.PLAYLIST, style)
        Caption("shuffle on, repeat one")
        TransportRow(true, RepeatMode.ONE, style)
    }

    /** Two pictures, each within the host window's 800 dp: today, then the two variants. */
    private fun transport(look: Look) {
        render(720, 1600) {
            Themed(look) {
                Column {
                    Title("Today, the real dock: shuffle on, repeat all")
                    PlayerDock(dockState(true, RepeatMode.PLAYLIST), {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, insetBottom = false)
                    HorizontalDivider()
                    Variant(Toggle.TODAY)
                }
            }
        }.saveAs("rv-b037-transport-${look.name.lowercase()}-1-today")
        render(720, 1600) {
            Themed(look) {
                Column {
                    Variant(Toggle.FILLED)
                    HorizontalDivider(Modifier.padding(top = 8.dp))
                    Variant(Toggle.FILLED_DOT)
                }
            }
        }.saveAs("rv-b037-transport-${look.name.lowercase()}-2-variants")
    }

    @Test fun `transport, light`() = transport(Look.LIGHT)
    @Test fun `transport, dark`() = transport(Look.DARK)
    @Test fun `transport, purple`() = transport(Look.PURPLE)

    // --- search scope tiles and filter chips ------------------------------------------------------

    private val browseByPlatform = BrowseState(
        searchScope = SearchScope.ByPlatform(setOf("amiga", "c64")),
        platformCounts = Platforms.all.associate { it.id to 100 },
    )

    /** A scope tile as `SearchScopePanel` draws it today, with the variants' marks added. */
    @Composable private fun TileMock(icon: ImageVector, label: String, selected: Boolean, style: Tile, modifier: Modifier) {
        val shape = RoundedCornerShape(12.dp)
        Card(
            modifier = modifier.height(TILE_COMPACT)
                .then(if (selected && style == Tile.CHECK_OUTLINE) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier),
            shape = shape,
            colors = CardDefaults.cardColors(
                containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        ) {
            Box(Modifier.fillMaxSize()) {
                // As the real panel draws a chosen scope: compact, the icon alone (its name for TalkBack).
                Column(Modifier.fillMaxSize().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Icon(icon, label, Modifier.size(24.dp))
                }
                if (selected && style != Tile.TODAY) {
                    Icon(PlayerIcons.Check, null, Modifier.align(Alignment.TopEnd).padding(4.dp).size(16.dp))
                }
            }
        }
    }

    @Composable private fun TilesMock(style: Tile) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TileMock(PlayerIcons.Folder, stringResource(R.string.scope_local), false, style, Modifier.weight(1f))
            TileMock(PlayerIcons.Cloud, stringResource(R.string.scope_online), false, style, Modifier.weight(1f))
            TileMock(PlayerIcons.Joystick, stringResource(R.string.scope_platform), true, style, Modifier.weight(1f))
        }
    }

    @Composable private fun ChipsMock(checked: Boolean) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((name, selected) in listOf("Amiga" to true, "C64" to true, "Atari ST" to false)) {
                FilterChip(
                    selected = selected, onClick = {}, label = { Text(name) },
                    leadingIcon = if (checked && selected) {
                        { Icon(PlayerIcons.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }
                    } else null,
                )
            }
        }
    }

    private fun scope(look: Look, name: String) {
        render(720, 1250) {
            Themed(look) {
                Column {
                    Title("Today, the real panel: By platform chosen, Amiga and C64 on")
                    SearchScopePanel(browseByPlatform, {}, {}, {})
                    HorizontalDivider(Modifier.padding(top = 8.dp))
                    Title("Tiles today (colour only)")
                    TilesMock(Tile.TODAY)
                    Title("Tiles A: a check on the chosen tile")
                    TilesMock(Tile.CHECK)
                    Title("Tiles B: a check and an outline")
                    TilesMock(Tile.CHECK_OUTLINE)
                    HorizontalDivider(Modifier.padding(top = 8.dp))
                    Title("Chips today (fill only) -- the same chips in Browse")
                    ChipsMock(checked = false)
                    Title("Chips A: Material's check on a chosen chip")
                    ChipsMock(checked = true)
                }
            }
        }.saveAs(name)
    }

    @Test fun `scope, light`() = scope(Look.LIGHT, "rv-b037-scope-light")
    @Test fun `scope, dark`() = scope(Look.DARK, "rv-b037-scope-dark")
    @Test fun `scope, purple`() = scope(Look.PURPLE, "rv-b037-scope-purple")

    @Config(qualifiers = "pl-w360dp-h800dp-xhdpi")
    @Test fun `scope, purple, Polish`() = scope(Look.PURPLE, "rv-b037-scope-purple-pl")
}
