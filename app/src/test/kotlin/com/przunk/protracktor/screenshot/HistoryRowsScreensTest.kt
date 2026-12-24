// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.screenshot

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.AppTheme
import com.przunk.protracktor.data.CatalogueTrack
import com.przunk.protracktor.data.HistoryStore
import com.przunk.protracktor.data.ProtracktorDatabase
import com.przunk.protracktor.net.Modland
import com.przunk.protracktor.player.BrowseState
import com.przunk.protracktor.player.CatalogueTracks
import com.przunk.protracktor.player.PlaybackController
import com.przunk.protracktor.player.TrackRef
import com.przunk.protracktor.ui.BrowseScreen
import com.przunk.protracktor.ui.theme.ProtracktorTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import org.robolectric.util.ReflectionHelpers

/** History with a tune of every source, recorded as that source records it, and read by the real controller (B83). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(qualifiers = "en-w360dp-h800dp-xhdpi", application = Application::class)
class HistoryRowsScreensTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var controller: PlaybackController

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (System.nanoTime() < deadline) {
            // A search waits a moment for the next letter, on the clock that only moves when told.
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20))
            if (condition()) return
            Thread.sleep(5)
        }
        fail("The controller did not reach the expected state")
    }

    private fun catalogue(id: String, path: String, author: String, title: String, subsongs: Int = 1, lengthMs: Long = 0) =
        CatalogueTracks.referenceOf(CatalogueTrack(id, path, path.substringBefore('/'), author, path.substringAfterLast('/'), 40_000))
            .copy(title = title, subsongs = subsongs, lengthMs = lengthMs)

    /** Played this many minutes ago. */
    private val plays: List<Pair<Int, TrackRef>> = listOf(
        4 to catalogue("amp", "MOD/ALX/MOD.more juice", "ALX", "more juice", lengthMs = 192_000),
        50 to catalogue("modland", "Protracker/4-Mat/elysium.mod", "4-Mat", "elysium", lengthMs = 213_000),
        200 to catalogue("modland", "HVSC/MUSICIANS/L/LMan/Pixelated_Neon_Nights.sid", "MUSICIANS/L/LMan", "Pixelated Neon Nights", lengthMs = 241_000),
        1_300 to TrackRef("https://api.modarchive.org/downloads.php?moduleid=42#lotus.mod", "Lotus III", "The Mod Archive/MOD", fileName = "lotus.mod"),
        1_500 to catalogue("modland", "Protracker/Barry Leitch/lotus3-1.mod", "Barry Leitch", "metal machine", lengthMs = 251_000),
        1_600 to catalogue("asma", "Composers/Miker/Misty_Day.sap", "Miker", "The Misty Day", lengthMs = 181_000),
        // From a playlist it had been added to out of History.
        2_900 to TrackRef(Modland.urlFor("Protracker/Jester/stardust memories.mod"), "stardust memories",
            "19 Dec 2026, 21:14 · Modland/Protracker/Jester", fileName = "stardust memories.mod", author = "Jester", lengthMs = 263_000),
        // Recorded from an imported playlist before C143.
        4_300 to TrackRef(Modland.urlFor("SNDH/Jess/My_ST_Suntans_in_Brazil.sndh"), "My ST suntans in Brazil",
            "https://modland.com/pub/modules/SNDH/Jess", fileName = "My_ST_Suntans_in_Brazil.sndh", author = "Jess", subsongs = 3, lengthMs = 162_000),
        5_800 to TrackRef("content://tree/1", "space debris", "Music/mods/captain", fileName = "space debris.mod", author = "Captain", lengthMs = 301_000),
        20_200 to TrackRef("content://doc/2", "Second Reality", "Download", fileName = "2ND_PM.S3M", lengthMs = 612_000),
        31_700 to TrackRef("content://mail/3", "sent by a friend", "", fileName = "friend.xm"),
    )

    @Before fun start() {
        ProtracktorDatabase.of(app).writableDatabase.delete("play_history", null, null)
        val now = System.currentTimeMillis()
        runBlocking {
            for ((minutes, ref) in plays) {
                HistoryStore(app).record(ref.id, ref.title, ref.subtitle, ref.fileNameOrTitle, ref.author, ref.sizeBytes, ref.lengthMs, ref.subsongs)
                ProtracktorDatabase.of(app).writableDatabase.execSQL("UPDATE play_history SET played_at = ? WHERE track_id = ?",
                    arrayOf<Any>(now - minutes * 60_000L, ref.id))
            }
        }
        controller = PlaybackController.get(app)
        await { controller.state.value.restored }
    }

    @After fun stop() {
        ProtracktorDatabase.of(app).writableDatabase.delete("play_history", null, null)
        val scope = ReflectionHelpers.getField<CoroutineScope>(controller, "scope")
        scope.cancel()
        await { scope.coroutineContext[Job]!!.isCompleted }
        controller.release()
        ReflectionHelpers.getField<ExecutorCoroutineDispatcher>(controller, "backgroundWork").close()
        ReflectionHelpers.getField<ExecutorCoroutineDispatcher>(controller, "scanWork").close()
        ReflectionHelpers.setStaticField(PlaybackController::class.java, "instance", null)
        ProtracktorDatabase.of(app).close()
    }

    private fun picture(name: String, query: String = "") {
        controller.openHistory()
        await { controller.browse.value.tracks.size == plays.size }
        if (query.isNotEmpty()) {
            controller.setHistoryQuery(query)
            await { !controller.browse.value.loading && controller.browse.value.tracks.size < plays.size }
        }
        val shown: BrowseState = controller.browse.value
        for (dark in listOf(false, true)) render(720, 1720) {
            ProtracktorTheme(theme = if (dark) AppTheme.DARK else AppTheme.LIGHT, dynamicColour = false) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                        BrowseScreen(
                            browse = shown, playlistName = "Saved playlist", contentPadding = PaddingValues(),
                            onOpenDomain = {}, onPickFolder = {}, onPickFiles = {}, onOpenFolder = {},
                            onForgetFolder = {}, onScanFolder = {}, onIndexCatalogue = {},
                            onDownloadSongMetadata = {}, onDownloadReplayRoutines = {}, onOpenCatalogue = {},
                            onOpenGroup = {}, onRandom = {}, onChooseRandomScope = {}, onQueryChange = {},
                            onScope = {}, onToggleCatalogue = {}, onTogglePlatform = {}, onSearch = {},
                            recentQueries = emptyList(), onSearchSuggestion = {},
                            onClearHistory = {}, onHistoryQueryChange = {}, playingId = null, loadingId = null,
                            onShowNeighbours = {}, onShareFile = {}, onShareAudio = {}, onShareLink = {},
                            onSendToWeb = {}, onPlay = {}, onAdd = {},
                        )
                    }
                }
            }
        }.saveAs("history-rows-$name-${if (dark) "dark" else "light"}")
    }

    @Test fun english() = picture("en")
    /** Found by its file's name alone, by its title and by its author: only the first has to say its file (B83). */
    @Test fun `a search in it`() = picture("search-en", "lotus")
    @Test @Config(qualifiers = "pl-w360dp-h800dp-xhdpi")
    fun polish() = picture("pl")
}
