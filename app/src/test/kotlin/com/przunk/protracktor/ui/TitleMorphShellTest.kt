// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.app.Application
import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import com.przunk.protracktor.Appearance
import com.przunk.protracktor.data.HistoryStore
import com.przunk.protracktor.data.ProtracktorDatabase
import com.przunk.protracktor.player.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

/** B80 in the real shell: every place that lists the tune whose title was just read morphs it, once. */
@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en-w360dp-h800dp-xhdpi")
class TitleMorphShellTest : PlaybackShellTest() {
    /** An address of its own: a row it left in History would answer for the tune the other shell tests play. */
    private val file = TrackRef("content://morph.test/elysium.mod", "elysium.mod", fileName = "elysium.mod",
        subtitle = "Modland/Protracker/Jester", author = "Known author")
    private val other = file.copy(id = "content://morph.test/other.mod", title = "other.mod", fileName = "other.mod")
    /** The one History always knows here ([browsing]). */
    private val asked = file.copy(id = "content://morph.test/asked.mod", title = "asked.mod", fileName = "asked.mod")
    private val named = file.copy(title = "Elysium")
    private val morphs get() = compose.onAllNodesWithTag("title-morph", useUnmergedTree = true)

    /** The database is one for the whole test process, so neither inherit rows nor leave any. */
    override fun beforeShell() = forget()
    @After fun forget() { ProtracktorDatabase.of(application).writableDatabase.delete("play_history", null, null) }

    private fun playing() {
        compose.runOnIdle { player.value = player.value.copy(queue = PlayQueue(listOf(file)).startAt(0), playback = null) }
        frame(400)
    }

    private fun learn(known: Boolean = false) {
        compose.runOnIdle {
            player.value = player.value.withLearnedTrack(named).copy(justLearned = JustLearned(file.id).takeIf { !known })
        }
        frame(200)
    }

    @Test fun `the dock and the playlist's row morph together, and it ends`() {
        playing()
        morphs.assertCountEquals(0)
        learn()
        morphs.assertCountEquals(2)
        frame(1_200)
        morphs.assertCountEquals(0)
        compose.onAllNodesWithText("Elysium", useUnmergedTree = true).assertCountEquals(2)
    }

    @Test fun `until its title is known a tune is called by its file without the format, everywhere it is (B86)`() {
        fun called(times: Int) {
            compose.onAllNodesWithText("elysium", useUnmergedTree = true).assertCountEquals(times)
            compose.onAllNodesWithText("elysium.mod", useUnmergedTree = true).assertCountEquals(0)
        }
        playing()
        called(2)
        compose.onNodeWithTag("queue-toggle").performClick()
        frame(600)
        called(3)
    }

    @Test fun `a title that was only looked up changes without it`() {
        playing()
        learn(known = true)
        morphs.assertCountEquals(0)
    }

    @Test fun `the queue's row morphs too`() {
        playing()
        compose.onNodeWithTag("queue-toggle").performClick()
        frame(600)
        learn()
        // The dock's, the row's in the panel, and the playlist's own under it.
        compose.onAllNodes(hasTestTag("title-morph") and hasAnyAncestor(hasTestTag("playback-panel")), useUnmergedTree = true).assertCountEquals(1)
    }

    /**
     * [rows] in Browse, once the controller's own read of History has answered for them: it runs beside the
     * test, and an answer coming later would replace the titles a test sets. That [asked] has its title says
     * the answer is in.
     */
    private fun browsing(vararg rows: TrackRef) {
        runBlocking { HistoryStore(application).record(asked.id, "Asked", "", asked.fileName, "", 0) }
        compose.onNodeWithTag("nav-browse").performClick()
        frame(500)
        compose.runOnIdle {
            // A folder of a catalogue: History words its rows in its own way (B83).
            browse.value = browse.value.copy(domain = BrowseDomain.ONLINE, openFormat = "Protracker", openAuthor = "Jester",
                openCatalogue = com.przunk.protracktor.data.CatalogueSummary("modland", "Modland", 455_000, 1L),
                groups = emptyList(), tracks = rows.toList() + asked, loading = false)
        }
        compose.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); player.value.learnedTitles[asked.id] == "Asked" }
        frame(400)
    }

    private fun hears(learned: JustLearned, vararg titles: Pair<String, String>) {
        compose.runOnIdle {
            player.value = player.value.copy(justLearned = learned, learnedTitles = player.value.learnedTitles + titles)
        }
        frame(200)
    }

    @Test fun `Browse's row morphs when it hears of the title, and only that row`() {
        browsing(file, other)
        compose.onNodeWithText("elysium").assertExists()
        compose.onNodeWithText("other").assertExists()
        hears(JustLearned(file.id), file.id to "Elysium", other.id to "Known before")
        compose.onNodeWithText("Known before").assertExists()
        morphs.assertCountEquals(1)
    }

    @Test fun `a tune heard before is under its title from the first moment, in both docks`() {
        runBlocking { HistoryStore(application).record(file.id, "Elysium", "", "elysium.mod", "", 0) }
        browsing(file)
        assertEquals("Elysium", player.value.learnedTitles[file.id])
        // As a tap in Browse plays it: the catalogue's own row, which knows no more than the file's name.
        compose.runOnIdle {
            player.value = player.value.withPlayback(ActiveQueue(
                QueueSource.Collection(SessionSource.Search("elysium")), PlayQueue(listOf(file)).startAt(0)))
        }
        fun nowhereByItsFile() = compose.onAllNodesWithText("elysium", useUnmergedTree = true).assertCountEquals(0)
        frame(400)
        nowhereByItsFile()
        try {
            compose.onNodeWithTag("player-dock").performTouchInput {
                down(Offset(centerX, 20f)); moveBy(Offset(0f, 60f)); moveBy(Offset(0f, 60f)); up()
            }
            frame(500)
            compose.onNodeWithTag("dock-collapsed").assertExists()
            nowhereByItsFile()
            learn()
            morphs.assertCountEquals(0)
        } finally { Appearance.selectDockCollapsed(application, false) }
    }

    /** What is not seen in full of every line under a title that says [words], place by place. */
    private fun faint(words: String, where: SemanticsMatcher = isEnabled() or isNotEnabled()): List<String> =
        compose.onAllNodes(hasText(words, substring = true) and where, useUnmergedTree = true).fetchSemanticsNodes().map { node ->
            val drawn = node.config[SemanticsProperties.Text].single()
            drawn.spanStyles.filter { it.item.color.alpha < 1f }.joinToString { drawn.text.substring(it.start, it.end) }
        }.sorted()

    /** The file is open: its title, and the year. */
    private fun opened() {
        compose.runOnIdle {
            player.value = player.value.withLearnedTrack(named)
                .copy(justLearned = JustLearned(file.id), metadata = mapOf("year" to "1992"))
        }
        frame(100)
    }
    private fun collapsed(test: () -> Unit) = try {
        compose.onNodeWithTag("player-dock").performTouchInput {
            down(Offset(centerX, 20f)); moveBy(Offset(0f, 60f)); moveBy(Offset(0f, 60f)); up()
        }
        frame(500)
        compose.onNodeWithTag("dock-collapsed").assertExists()
        test()
    } finally { Appearance.selectDockCollapsed(application, false) }

    @Test fun `the author stands still while the title is learned, and only the year comes in (C156)`() {
        playing()
        opened()
        // The playlist's row, which has no year, and the dock.
        assertEquals(listOf("", " · 1992"), faint("Known author"))
        compose.onAllNodesWithTag("line-leaving", useUnmergedTree = true).assertCountEquals(0)
        frame(500)
        assertEquals(listOf("", ""), faint("Known author"))
        compose.onNodeWithText("Known author · Amiga · 1992", useUnmergedTree = true).assertExists()
    }

    @Test fun `so it does in the small dock`() {
        playing()
        collapsed { opened(); assertEquals(listOf("", " · 1992"), faint("Known author")) }
    }

    /** A tune with no author anywhere, a folder being where one is looked for next, and then with one. */
    private fun credited(read: Boolean, queueOpen: Boolean = false) {
        val nobodys = file.copy(author = "", subtitle = "Downloads")
        compose.runOnIdle { player.value = player.value.copy(queue = PlayQueue(listOf(nobodys)).startAt(0), playback = null) }
        frame(400)
        if (queueOpen) { compose.onNodeWithTag("queue-toggle").performClick(); frame(600) }
        compose.onAllNodesWithText("Jester", substring = true, useUnmergedTree = true).assertCountEquals(0)
        compose.runOnIdle {
            player.value = player.value.withLearnedTrack(nobodys.copy(title = "Elysium", author = "Jester"))
                .copy(justLearned = JustLearned(file.id).takeIf { read })
        }
        frame(100)
    }
    private val row = hasAnyAncestor(hasTestTag("enqueue-row-0"))
    private val queueRow = hasAnyAncestor(hasTestTag("playback-panel"))

    @Test fun `an author the playlist did not have comes in with the title`() {
        credited(read = true)
        assertEquals(listOf("Jester · MOD · Downloads"), faint("Jester ·", row))
        frame(500)
        assertEquals(listOf(""), faint("Jester ·", row))
    }

    @Test fun `and so it does in the queue`() {
        credited(read = true, queueOpen = true)
        assertEquals(listOf("Jester · MOD · Downloads"), faint("Jester ·", queueRow))
    }

    @Test fun `an author that was only looked up is in the playlist at once`() {
        credited(read = false)
        assertEquals(listOf(""), faint("Jester ·", row))
    }

    @Test fun `and at once in the queue`() {
        credited(read = false, queueOpen = true)
        assertEquals(listOf(""), faint("Jester ·", queueRow))
    }

    @Test fun `in Browse nothing under a title moves while it is learned`() {
        browsing(file, other)
        hears(JustLearned(file.id), file.id to "Elysium", other.id to "Known before")
        assertEquals(listOf("", "", ""), faint("Modland/Protracker/Jester"))
        compose.onAllNodesWithText("elysium.mod", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun `two tunes of one name in one place say their files first, and only the new row's comes in`() {
        browsing(file, other)
        hears(JustLearned(file.id), file.id to "Elysium", other.id to "Elysium")
        assertEquals("the other row is not new", listOf("", "elysium.mod \u00b7 Modland/Protracker/Jester"), faint(".mod \u00b7 Modland/Protracker/Jester"))
    }

    @Test fun `a folder left and opened again does not morph the tune a second time`() {
        browsing(file)
        compose.onNodeWithText("elysium").assertExists()
        hears(JustLearned(file.id, System.currentTimeMillis() - 4_000), file.id to "Elysium")
        compose.onNodeWithText("Elysium").assertExists()
        morphs.assertCountEquals(0)
    }
}
