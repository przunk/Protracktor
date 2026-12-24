// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.screenshot

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import android.app.Application
import androidx.activity.compose.setContent
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.AppTheme
import com.przunk.protracktor.engine.ShadowNativeEngine
import com.przunk.protracktor.player.*
import com.przunk.protracktor.ui.PlaybackShellTest
import com.przunk.protracktor.ui.ProtracktorApp
import com.przunk.protracktor.ui.theme.ProtracktorTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import org.robolectric.util.ReflectionHelpers

/**
 * The redesigned shell as the app draws it -- the real playlist, dock and navigation, in the app's
 * own theme -- in each state the redesign changed, to look at before an APK goes out.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en-w360dp-h800dp-xhdpi")
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
class ShellScreensTest : PlaybackShellTest() {
    private val tracks = listOf("Battle of honour" to "Treks", "Studium Fałszu" to "Jakim", "Space Ninja" to "Lotus 3",
        "Elysium" to "Jester", "Stardust Memories" to "Jester", "Hybris" to "Mr. Man", "Enigma" to "Phenomena",
        "Space Debris" to "Captain").mapIndexed { i, (title, author) ->
        TrackRef("content://shell.screens/$i.mod", title, author = author, fileName = "$i.mod")
    }

    private fun shell(theme: AppTheme) {
        val catalogues = ReflectionHelpers.getField<CatalogueBrowser>(controller, "catalogueBrowser")
        ReflectionHelpers.setField(catalogues, "backends", { "host-fixture" })
        com.przunk.protracktor.Appearance.selectDockCollapsed(application, false)
        compose.runOnIdle {
            activity.get().setContent { ProtracktorTheme(theme, dynamicColour = false) { ProtracktorApp(PlayerViewModel(application)) } }
        }
        frame(500)
        compose.runOnIdle {
            player.value = player.value.copy(queue = PlayQueue(tracks).startAt(0), playback = null, playing = true,
                positionSeconds = 64.0, durationSeconds = 200.0, metadata = mapOf("title" to tracks[0].title))
        }
        frame(400)
    }

    private fun shot(name: String, after: Long = 400) {
        frame(after)
        val view = activity.get().window.decorView
        android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            .also { view.draw(android.graphics.Canvas(it)) }.saveAs(name)
    }

    /** B76: the empty playlist and the empty Random, with a catalogue here and without one. */
    private fun firstSteps(locale: String) {
        val held = com.przunk.protracktor.data.CatalogueSummary("modland", "Modland", trackCount = 9, indexedAt = 1L)
        for (theme in listOf(AppTheme.LIGHT, AppTheme.DARK)) {
            shell(theme)
            for (catalogues in listOf(listOf(held), emptyList())) {
                val suffix = "${if (catalogues.isEmpty()) "nothing" else "catalogue"}-$locale-${theme.name.lowercase()}"
                compose.onNodeWithTag("nav-playlist").performClick()
                compose.runOnIdle {
                    player.value = PlayerUiState(restored = true, randomExhausted = true)
                    browse.value = browse.value.copy(catalogues = catalogues, knowsWhatIsHeld = true,
                        randomScope = RandomScope.OnPlatform("c64"))
                }
                shot("b76-playlist-$suffix")
                compose.onNodeWithTag("nav-random").performClick()
                frame(400)
                compose.runOnIdle { player.value = PlayerUiState(restored = true, randomExhausted = true) }
                shot("b76-random-$suffix")
            }
        }
    }

    @Test fun `first steps`() = firstSteps("en")
    @Test @Config(qualifiers = "pl-w360dp-h800dp-xhdpi") fun `first steps in Polish`() = firstSteps("pl")

    /**
     * B76, stage 2, and C153: the queue and the playlist with the tunes from the phone check of APK 1752,
     * look-alikes among them, and the details of the two tunes whose authors were wrong.
     */
    private fun reading(locale: String) {
        fun modland(path: String, title: String, author: String = com.przunk.protracktor.net.Modland.authorKeyOf(path),
            subsongs: Int = 1) = TrackRef(com.przunk.protracktor.net.Modland.urlFor(path), title,
            subtitle = "Modland/" + path.substringBeforeLast('/'), author = author, fileName = path.substringAfterLast('/'),
            subsongs = subsongs)
        fun archive(id: Int, file: String, title: String, author: String = "") = TrackRef(
            "https://api.modarchive.org/downloads.php?moduleid=$id#$file", title,
            subtitle = "The Mod Archive/" + file.substringAfterLast('.').uppercase(), fileName = file, author = author)
        // As older builds stored them: the file's own text where the archive's folder belongs.
        val exp = modland("Spectrum/Pro Tracker 3/Macros/exp-2.pt3", "2DN BLIN (some rmx by Macros)",
            author = "I PREFERE TO BE AT SHADOW")
        val elysium = archive(37812, "elysium.mod", "elysium", author = "Jester")
        val queue = listOf(
            exp,
            modland("Spectrum/Pro Tracker 3/Nik-O/stone.pt3", "STONE", author = "iCe /PoWeR PrOjEcT/ for stone!.?"),
            modland("Spectrum/ST Song Compiler/Yerzmyey/hard.stc", "HARD", subsongs = 3),
            modland("Protracker/Cons/cons-tune.mod", "cons tune"),
            archive(1, "space.it", "Space"),
            modland("AHX/Gavin Lucas/drift.ahx", "Drift"),
            modland("Spectrum/Pro Tracker 2/- unknown/intro sux.pt2", "INTRO SUX"),
            TrackRef("amp://B/Biggin_Neil/MOD.sunset.gz", "Sunset", subtitle = "AMP (Amiga Music Preservation)/B/Biggin_Neil",
                author = "Neil Biggin", fileName = "MOD.sunset"),
            elysium,
            modland("Protracker/4-Mat/untitled-1.mod", "untitled"),
            modland("Protracker/4-Mat/untitled-2.mod", "untitled"),
            TrackRef("content://shell.screens/own.mod", "Night drive", subtitle = "Music/Suno", fileName = "night drive.mod"),
        )
        for (theme in listOf(AppTheme.LIGHT, AppTheme.DARK)) {
            val suffix = "$locale-${theme.name.lowercase()}"
            shell(theme)
            val playing = player.value.copy(queue = PlayQueue(queue).startAt(0), playback = null,
                metadata = mapOf("title" to exp.title, "artist" to "I PREFERE TO BE AT SHADOW", "format" to "Pro Tracker 3",
                    "channels" to "3"))
            compose.runOnIdle { player.value = playing }
            frame(400)
            shot("c153-playlist-$suffix")
            compose.onNodeWithTag("queue-toggle").performClick()
            shot("b76-queue-$suffix")
            compose.onNodeWithTag("playback-list").performScrollToIndex(queue.lastIndex)
            shot("b76-queue-end-$suffix")
            for ((name, state) in listOf("pt3" to playing, "elysium" to playing.copy(queue = PlayQueue(queue).startAt(8),
                metadata = mapOf("title" to "elysium", "artist" to "Jester", "year" to "1991", "format" to "ProTracker MOD",
                    "channels" to "4")))) {
                compose.runOnIdle {
                    activity.get().setContent {
                        ProtracktorTheme(theme, dynamicColour = false) {
                            androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize()) {
                                com.przunk.protracktor.ui.NowPlaying(state = state, onSeek = {}, onShowInPlaylist = {},
                                    onShowNeighbours = {}, onShareFile = {}, onShareAudio = {}, onShareLink = {},
                                    onUseForAlarms = {}, onAddToOtherPlaylist = {})
                            }
                        }
                    }
                }
                shot("b76-details-$name-$suffix")
            }
        }
    }

    /** B77: lengths at the right of the rows, one unknown, and the playlist's total in its header. */
    private fun lengths(locale: String) {
        fun modland(path: String, title: String, lengthMs: Long, subsongs: Int = 1) =
            TrackRef(com.przunk.protracktor.net.Modland.urlFor(path), title, subtitle = "Modland/" + path.substringBeforeLast('/'),
                author = com.przunk.protracktor.net.Modland.authorKeyOf(path), fileName = path.substringAfterLast('/'),
                subsongs = subsongs, lengthMs = lengthMs)
        val queue = listOf(
            modland("Protracker/Jester/elysium.mod", "Elysium", 222_400),
            modland("Protracker/Lizardking/l.k's tunnel vision.mod", "L.K's tunnel vision but with a far longer title", 401_000),
            modland("Spectrum/ST Song Compiler/Yerzmyey/hard.stc", "HARD", 95_000, subsongs = 3),
            modland("NES Sound Format/Tim Follin/silver surfer.nsf", "Silver Surfer", 0, subsongs = 14),
            modland("Protracker/Captain/space debris.mod", "Space Debris", 4_503_000),
            modland("AHX/Gavin Lucas/drift.ahx", "Drift", 61_000),
            modland("Fasttracker 2/Purple Motion/starshine.xm", "Starshine", 312_000),
        )
        for (theme in listOf(AppTheme.LIGHT, AppTheme.DARK)) {
            val suffix = "$locale-${theme.name.lowercase()}"
            shell(theme)
            compose.runOnIdle {
                player.value = player.value.copy(queue = PlayQueue(queue).startAt(1), playback = null,
                    metadata = mapOf("title" to queue[1].title))
            }
            frame(400)
            shot("b77-playlist-$suffix")
            compose.onNodeWithText(queue[2].title).performTouchInput { longClick() }; shot("b77-selecting-$suffix")
            compose.runOnIdle { activity.get().onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithTag("queue-toggle").performClick()
            shot("b77-queue-$suffix")
            // Queue stays open across the next pass's new content otherwise.
            compose.onNodeWithTag("queue-toggle").performClick(); frame(300)
        }
    }

    /**
     * B85 and B84: a folder and a search whose files are on the phone, but for a few, before their titles are
     * read and as they arrive. Files of Modland as they are, with the titles they hold.
     */
    private fun titlesOutOfFiles(locale: String) {
        fun modland(path: String) = CatalogueTracks.referenceOf(com.przunk.protracktor.data.CatalogueTrack("modland", path,
            path.substringBefore('/'), com.przunk.protracktor.net.Modland.authorKeyOf(path), path.substringAfterLast('/'), 40_000))
        val folder = mapOf("01 - title.spc" to "Title Screen", "02 - story.spc" to "The Story So Far", "08 - boss.spc" to "Boss Battle",
            "12 - congratulations!.spc" to "Congratulations!", "13 - staff roll.spc" to "Staff Roll", "bdaman-20.spc" to "",
            "bdaman-21.spc" to null).mapKeys { modland("Nintendo SPC/Kenyuu Nukita/Bomberman B-Daman/${it.key}") }
        val found = mapOf("Gameboy Sound System/Jonathan Dunn/robocop.gbs" to "Robocop",
            "Protracker/Barry Leitch/lotus3-1.mod" to "metal machine",
            "Gameboy Sound System/_unknown/ranma 1-2 part 2.gbs" to "Ranma 1/2 Part 2",
            "Nintendo Sound Format/Kenzo Kumei/8 eyes.nsf" to "8Eye's",
            "Nintendo Sound Format/_unknown/pachi com.nsf" to "Pachi Com",
            "Protracker/4-Mat/eternity.mod" to "eternity", "Protracker/Jester/elysium.mod" to "elysium",
            "Fasttracker 2/Purple Motion/satellite one.xm" to null,
            "HES/_unknown/startling odyssey.hes" to "Startling Odyssey").mapKeys { modland(it.key) }
        for (theme in listOf(AppTheme.LIGHT, AppTheme.DARK)) {
            shell(theme)
            compose.onNodeWithTag("nav-browse").performClick(); frame(400)
            for ((name, files) in listOf("browse" to folder, "search" to found)) {
                val suffix = "$name-$locale-${theme.name.lowercase()}"
                files.forEach { (row, title) ->
                    if (title != null) controller.keepDownload(row.id, row.fileName.encodeToByteArray())
                    if (!title.isNullOrEmpty()) ShadowNativeEngine.titles[row.fileName] = title
                }
                val rows = files.keys.toList()
                compose.runOnIdle {
                    com.przunk.protracktor.data.ProtracktorDatabase.of(application).writableDatabase.delete("file_titles", null, null)
                    ReflectionHelpers.getField<FileTitles>(controller, "fileTitles").forget()
                    // A tune on its way holds the reading back until the first picture is taken.
                    player.value = player.value.copy(loadingTrack = true)
                    browse.value = if (name == "browse") browse.value.copy(domain = BrowseDomain.ONLINE, openFormat = "Nintendo SPC",
                        openCatalogue = com.przunk.protracktor.data.CatalogueSummary("modland", "Modland", 455_000, 1L),
                        openAuthor = "Kenyuu Nukita", groups = emptyList(), tracks = rows, loading = false)
                    else browse.value.copy(domain = BrowseDomain.SEARCH, query = "o", searched = true, tracks = rows, loading = false, searchMatches = rows.size)
                }
                compose.waitUntil(10_000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); browse.value.cachedHere.size == files.count { it.value != null } }
                shot("b85-$suffix-0-names")
                compose.runOnIdle { player.value = player.value.copy(loadingTrack = false) }
                compose.waitUntil(10_000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); player.value.learnedTitles.size == files.count { !it.value.isNullOrEmpty() } }
                for ((at, step) in listOf(250 to 250L, 550 to 300L, 850 to 300L, 1300 to 450L)) shot("b85-$suffix-$at-ms", step)
            }
        }
    }

    @Test @Config(shadows = [ShadowNativeEngine::class]) fun `titles out of files`() = titlesOutOfFiles("en")
    @Test @Config(qualifiers = "pl-w360dp-h800dp-xhdpi", shadows = [ShadowNativeEngine::class])
    fun `titles out of files in Polish`() = titlesOutOfFiles("pl")

    @Test fun `track lengths`() = lengths("en")
    @Test @Config(qualifiers = "pl-w360dp-h800dp-xhdpi") fun `track lengths in Polish`() = lengths("pl")

    @Test fun `reading a tune`() = reading("en")
    @Test @Config(qualifiers = "pl-w360dp-h800dp-xhdpi") fun `reading a tune in Polish`() = reading("pl")

    private fun pictures(locale: String) {
        for (theme in listOf(AppTheme.LIGHT, AppTheme.DARK)) {
            val suffix = "$locale-${theme.name.lowercase()}"
            shell(theme)
            shot("e4-playlist-$suffix")
            // How many wait in the queue, on Queue's button (B66).
            compose.runOnIdle {
                var schedule = player.value.schedule
                repeat(3) { i -> schedule = schedule.enqueue(tracks[(i + 3) % tracks.size].copy(id = "queued-$i"), false) }
                player.value = player.value.copy(schedule = schedule)
            }
            shot("q-count-$suffix")
            compose.runOnIdle { player.value = player.value.copy(schedule = com.przunk.protracktor.player.PlaybackSchedule()) }
            com.przunk.protracktor.Appearance.selectDockCollapsed(application, true)
            compose.runOnIdle { activity.get().setContent { ProtracktorTheme(theme, dynamicColour = false) { ProtracktorApp(PlayerViewModel(application)) } } }
            shot("e4-collapsed-$suffix")
            com.przunk.protracktor.Appearance.selectDockCollapsed(application, false)
            compose.runOnIdle { activity.get().setContent { ProtracktorTheme(theme, dynamicColour = false) { ProtracktorApp(PlayerViewModel(application)) } } }
            frame(400)
            compose.onNodeWithText(tracks[2].title).performTouchInput { longClick() }; shot("e4-selecting-$suffix")
            compose.runOnIdle { activity.get().onBackPressedDispatcher.onBackPressed() }
            compose.runOnIdle { player.value = player.value.copy(dirty = true) }; shot("e4-editing-$suffix")
            compose.runOnIdle { player.value = player.value.copy(dirty = false) }
            compose.onNodeWithTag("nav-browse").performClick(); shot("e4-browse-$suffix")
            compose.onNodeWithTag("nav-search").performClick(); shot("e4-search-$suffix")
            compose.onNodeWithTag("nav-random").performClick(); shot("e4-random-$suffix")
            // History with two pages (2026-11-12): its paging, its rows, Clear all at the foot.
            if (theme == AppTheme.LIGHT) {
                val writes = ReflectionHelpers.getField<com.przunk.protracktor.player.HistoryWrites>(controller, "historyWrites")
                compose.runOnIdle { repeat(130) { i -> writes.record(tracks[i % tracks.size].copy(id = "history-$i"), writes.generation) } }
                frame(1500)
            }
            compose.onNodeWithTag("nav-browse").performClick(); frame(400)
            // Opened as its row opens it; the row sits under the fold of Browse's start.
            compose.runOnIdle { controller.openDomain(com.przunk.protracktor.player.BrowseDomain.HISTORY) }
            frame(500)
            // Shown once the writes have landed on the database's own thread.
            for (i in 0 until 50) { if (browse.value.historyTotal >= 130 && !browse.value.loading) break; frame(200) }
            frame(400); shot("h-history-$suffix")
            // Selecting, in English only: the second run's database already holds these entries
            // and goes on reordering them under the hold (selecting in Polish is a shell test).
            if (locale == "en") {
                // Let late writes finish reordering the list before holding a row.
                frame(2500)
                // Whichever tune is on top: the order follows when each was recorded.
                val onTop = tracks.mapNotNull { t ->
                    compose.onAllNodesWithText(t.title).fetchSemanticsNodes().map { it.boundsInRoot.top }
                        .filter { it > 140f }.minOrNull()?.let { t to it }
                }.minBy { it.second }.first
                compose.onAllNodesWithText(onTop.title).onFirst().performTouchInput { longClick() }; shot("h-history-selecting-$suffix")
                compose.onNodeWithTag("top-selection-exit").performClick(); frame(300)
            }
            compose.onNodeWithTag("nav-playlist").performClick(); frame(400)
            // The playlists sheet (2026-11-14), with lists of every size and the open one among them.
            compose.runOnIdle {
                val open = player.value.activePlaylistId
                player.value = player.value.copy(playlists = listOf(
                    com.przunk.protracktor.data.SavedPlaylist(open, "Playlist", 8),
                    com.przunk.protracktor.data.SavedPlaylist(open + 100, "Chiptunes for the train", 128),
                    com.przunk.protracktor.data.SavedPlaylist(open + 101, "Jester", 23),
                    com.przunk.protracktor.data.SavedPlaylist(open + 102, "Crack intros", 1),
                    com.przunk.protracktor.data.SavedPlaylist(open + 103, "Empty", 0),
                ))
            }
            // The sheet is a window of its own, which this capture cannot draw; so the picture lays
            // the same switcher over the app in a frame drawn as Material's bottom sheet draws it.
            val playlists = player.value.playlists
            val open = player.value.activePlaylistId
            compose.runOnIdle {
                activity.get().setContent {
                    ProtracktorTheme(theme, dynamicColour = false) {
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                            ProtracktorApp(PlayerViewModel(application))
                            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()
                                .background(androidx.compose.material3.MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)))
                            androidx.compose.material3.Surface(
                                modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter).fillMaxWidth(),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                                color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                androidx.compose.foundation.layout.Column {
                                    androidx.compose.material3.BottomSheetDefaults.DragHandle(
                                        androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally))
                                    com.przunk.protracktor.ui.PlaylistSwitcher(playlists, open, {}, {}, { _, _ -> }, {}, {}, {})
                                }
                            }
                        }
                    }
                }
            }
            shot("p-playlists-$suffix")
            // Now Playing with every action it can offer (2026-11-14), in the same drawn sheet frame.
            val playing = player.value.copy(metadata = mapOf("title" to tracks[0].title, "format" to "ProTracker MOD",
                "tracker" to "ProTracker 2.3", "artist" to "Treks", "channels" to "4", "patterns" to "38",
                "instruments" to "21", "seekable" to "1"))
            compose.runOnIdle {
                activity.get().setContent {
                    ProtracktorTheme(theme, dynamicColour = false) {
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                            ProtracktorApp(PlayerViewModel(application))
                            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()
                                .background(androidx.compose.material3.MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)))
                            androidx.compose.material3.Surface(
                                modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter).fillMaxWidth()
                                    .padding(top = 48.dp),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                                color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                androidx.compose.foundation.layout.Column {
                                    androidx.compose.material3.BottomSheetDefaults.DragHandle(
                                        androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally))
                                    com.przunk.protracktor.ui.NowPlaying(state = playing, onSeek = {}, onShowInPlaylist = {},
                                        onShowNeighbours = {}, onShareFile = {}, onShareAudio = {}, onShareLink = {},
                                        onUseForAlarms = {}, onAddToOtherPlaylist = {})
                                }
                            }
                        }
                    }
                }
            }
            shot("n-nowplaying-$suffix")
            compose.onNodeWithTag("action-row-forward").performClick(); frame(600)
            shot("n-nowplaying-scrolled-$suffix")
            compose.runOnIdle { activity.get().setContent { ProtracktorTheme(theme, dynamicColour = false) { ProtracktorApp(PlayerViewModel(application)) } } }
            frame(400)
        }
    }

    @Test fun english() = pictures("en")
    @Test @Config(sdk = [29], application = Application::class, qualifiers = "pl-w360dp-h800dp-xhdpi")
    fun polish() = pictures("pl")
}
