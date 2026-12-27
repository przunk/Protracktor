// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.player.*
import com.przunk.protracktor.screenshot.render
import com.przunk.protracktor.ui.theme.ProtracktorLightColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** B76: the row that plays is readable on its own background, in every list that has one. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "en-w360dp-h800dp-xhdpi")
class PlayingRowColoursTest {
    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + .05f) / (dark + .05f)
    }

    private val schemes: Map<String, ColorScheme> by lazy {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        mapOf("light" to ProtracktorLightColors, "dark" to darkColorScheme(),
            "light wallpaper" to dynamicLightColorScheme(context), "dark wallpaper" to dynamicDarkColorScheme(context))
    }

    @Test fun `the title and the description keep 4,5 to 1`() {
        for ((name, scheme) in schemes) {
            lateinit var colours: androidx.compose.material3.ListItemColors
            render(100, 100) { MaterialTheme(scheme) { colours = playingRowColours() } }
            assertEquals(name, scheme.secondaryContainer, colours.containerColor)
            for ((what, colour) in mapOf("title" to colours.headlineColor, "description" to colours.supportingTextColor,
                "leading" to colours.leadingIconColor, "trailing" to colours.trailingIconColor)) {
                val ratio = contrast(colour, colours.containerColor)
                assertTrue("$name: $what $ratio", ratio >= 4.5f)
            }
        }
    }

    private val tune = TrackRef("content://playing.row/a.mod", "Tune", subtitle = "Music/Folder", author = "Author", fileName = "a.mod")

    /**
     * Drawn with the ordinary row's description colour made one nothing else here has: if any of it lies
     * on the playing row's background, that list is not using the shared colours.
     */
    private fun ordinaryColourOnPlayingRow(list: @Composable () -> Unit): Int {
        val scheme = darkColorScheme().copy(onSurfaceVariant = Color.Red, secondaryContainer = Color.Blue,
            onSecondaryContainer = Color.White)
        val bitmap = render(720, 1200, atMillis = 500) { MaterialTheme(scheme) { list() } }
        var rows = 0; var red = 0
        for (y in 0 until bitmap.height) {
            if (bitmap.getPixel(3, y) != Color.Blue.toArgb()) continue
            rows++
            for (x in 0 until bitmap.width) {
                val p = bitmap.getPixel(x, y)
                if (android.graphics.Color.red(p) > 150 && android.graphics.Color.green(p) < 60) red++
            }
        }
        assertTrue("the playing row is drawn", rows > 60)
        return red
    }

    private val state = PlayerUiState(queue = PlayQueue(listOf(tune)).startAt(0), restored = true)

    @Test fun `the playlist's playing row`() = assertEquals(0, ordinaryColourOnPlayingRow {
        PlaylistScreen(state = state, listState = rememberLazyListState(), onPlayAt = {}, onRemoveAt = {},
            onMove = { _, _ -> }, onShowNeighbours = {}, onShareFile = {}, onShareAudio = {}, onShareLink = {},
            onSendToWeb = {}, onBrowse = {}, onPickDownloads = {}, canBrowse = true, stateKnown = true,
            contentPadding = PaddingValues())
    })

    @Test fun `Browse's playing row, with its marks`() = assertEquals(0, ordinaryColourOnPlayingRow {
        BrowseScreen(
            browse = BrowseState(domain = BrowseDomain.HISTORY, tracks = listOf(tune), historyTotal = 1,
                listenedHere = setOf(tune.id), cachedHere = setOf(tune.id)),
            playlistName = "Playlist", contentPadding = PaddingValues(),
            onOpenDomain = {}, onPickFolder = {}, onPickFiles = {}, onOpenFolder = {},
            onForgetFolder = {}, onScanFolder = {}, onIndexCatalogue = {},
            onDownloadSongMetadata = {}, onDownloadReplayRoutines = {}, onOpenCatalogue = {},
            onOpenGroup = {}, onRandom = {}, onChooseRandomScope = {}, onQueryChange = {},
            onScope = {}, onToggleCatalogue = {}, onTogglePlatform = {}, onSearch = {},
            recentQueries = emptyList(), onSearchSuggestion = {},
            onClearHistory = {}, onHistoryQueryChange = {}, playingId = tune.id, loadingId = null,
            onShowNeighbours = {}, onShareFile = {}, onShareAudio = {}, onShareLink = {},
            onSendToWeb = {}, onPlay = {}, onAdd = {},
        )
    })

    @Test fun `the queue's playing row`() = assertEquals(0, ordinaryColourOnPlayingRow {
        QueueScreen(state, {}, onEnqueue = { _, _, _ -> }, onPlayPending = {}, onRemovePending = {}, onRemoveContext = {},
            onClear = {}, onMovePending = { _, _ -> })
    })
}
