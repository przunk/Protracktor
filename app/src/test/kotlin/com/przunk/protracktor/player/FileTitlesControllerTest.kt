// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.data.HistoryStore
import com.przunk.protracktor.engine.ShadowNativeEngine
import com.przunk.protracktor.net.Modland
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.util.ReflectionHelpers

/** B85 in the app: a list names the tunes whose files are on the phone without playing them, and asks for no others. */
class FileTitlesControllerTest : HostPlaybackTest() {
    private val local = TrackRef("content://titles.test/wizzy.nsf", "wizzy.nsf", fileName = "wizzy.nsf")
    private fun modland(name: String) = TrackRef(Modland.urlFor("Protracker/Someone/$name"), name, fileName = name, author = "Someone")
    private val downloaded = modland("here.mod")
    private val away = modland("away.mod")

    override fun files(real: TrackFiles.Access) = object : Files(real) {
        override fun readDocument(id: String) = contents(id.substringAfterLast('/'))
    }

    private fun download(ref: TrackRef) = controller.keepDownload(ref.id, contents(ref.fileName))

    private fun list(vararg rows: TrackRef) {
        ShadowNativeEngine.titles += mapOf("wizzy.nsf" to "Wizzy Does It", "here.mod" to "Here At Last", "away.mod" to "Not Asked For")
        val browse = ReflectionHelpers.getField<MutableStateFlow<BrowseState>>(controller, "_browse")
        browse.value = browse.value.copy(tracks = rows.toList())
    }

    @Test fun `a list takes the titles of the files that are here, and no other is asked for`() {
        download(downloaded)
        list(local, downloaded, away)
        await { now.learnedTitles == mapOf(local.id to "Wizzy Does It", downloaded.id to "Here At Last") }
        settle()
        assertEquals("they morph, as a title learned by playing does", setOf(local.id, downloaded.id), now.justLearned?.at?.keys)
        assertEquals(setOf(100_000L), setOf(local, downloaded).map { now.learnedLengths[it.id] }.toSet())
        assertEquals(listOf("wizzy.nsf", "here.mod"), ShadowNativeEngine.opened.toList())
        assertTrue("nothing is played", ShadowNativeEngine.started.isEmpty())
        assertTrue("and nothing fetched", reads.isEmpty())
        // The rows themselves are the catalogue's.
        assertEquals(listOf("wizzy.nsf", "here.mod", "away.mod"), controller.browse.value.tracks.map { it.title })
    }

    @Test fun `while a tune plays as well, after the one that is being opened`() {
        val arriving = CompletableDeferred<Unit>().also { gates["a.mod"] = it }
        controller.playFromResults(listOf(track("a.mod")), 0)
        await { "a.mod" in reads }
        list(local)
        // It has looked at the list, so the next thing it would do is open the file.
        await { local.id in ReflectionHelpers.getField<Set<String>>(ReflectionHelpers.getField<FileTitles>(controller, "fileTitles"), "asked") }
        settle()
        assertEquals("the tune somebody is waiting for goes first", emptyList<String>(), ShadowNativeEngine.opened.toList())
        arriving.complete(Unit)
        await { now.learnedTitles[local.id] == "Wizzy Does It" }
        assertTrue(playing("a.mod"))
        assertEquals(listOf("a.mod", "wizzy.nsf"), ShadowNativeEngine.opened.toList())
        assertEquals(listOf("a.mod"), ShadowNativeEngine.started.toList())
    }

    @Test fun `a file read once is not opened again, the app started anew included`() {
        list(local)
        await { local.id in now.learnedTitles }
        list(); await { now.learnedTitles.isEmpty() }
        list(local); await { local.id in now.learnedTitles }
        assertEquals(1, ShadowNativeEngine.opened.size)
        close()
        launch()
        list(local)
        await { now.learnedTitles[local.id] == "Wizzy Does It" }
        settle()
        assertTrue(ShadowNativeEngine.opened.isEmpty())
        assertEquals("known already, so nothing morphs", null, now.justLearned)
    }

    /** A list would open it each time its folder is, and take the app down with it each time. */
    @Test fun `a file the app did not come back from is not opened for a list again`() {
        val mark = java.io.File(app.noBackupFilesDir, "open-for-title")
        var marked: String? = null
        ShadowNativeEngine.opening = { marked = mark.takeIf { it.exists() }?.readText() }
        list(local)
        await { local.id in now.learnedTitles }
        assertEquals("written down before the decoder has it", local.id, marked)
        assertFalse("and wiped after", mark.exists())
        // The same, had the app ended there: nothing kept, and the name still there.
        runBlocking { com.przunk.protracktor.data.FileTitleStore(app).clear() }
        close()
        mark.writeText(local.id)
        launch()
        download(downloaded)
        list(local, downloaded)
        await { downloaded.id in now.learnedTitles }
        settle()
        assertEquals(listOf("here.mod"), ShadowNativeEngine.opened.toList())
        assertEquals(setOf(downloaded.id), now.learnedTitles.keys)
        assertFalse("told once", mark.exists())
    }

    @Test fun `titles go with the downloaded files, and come back from what is still here`() {
        download(downloaded)
        list(local, downloaded)
        await { now.learnedTitles.size == 2 }
        controller.clearFetchedCache()
        await { now.learnedTitles == mapOf(local.id to "Wizzy Does It") && ShadowNativeEngine.opened.count { it == "wizzy.nsf" } == 2 }
        settle()
        assertEquals(1, ShadowNativeEngine.opened.count { it == "here.mod" })
    }

    @Test fun `what History knew the file still says once History is cleared`() {
        runBlocking { HistoryStore(app).record(local.id, "Heard Before", "", local.fileName, "", 0) }
        list(local)
        await { now.learnedTitles[local.id] == "Heard Before" }
        settle()
        assertTrue("known from playing it", ShadowNativeEngine.opened.isEmpty())
        controller.clearHistory()
        await { now.learnedTitles[local.id] == "Wizzy Does It" }
    }
}
