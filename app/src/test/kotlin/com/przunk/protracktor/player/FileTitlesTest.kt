// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.net.Modland
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** B85: which files are read for their titles, in what order, how often, and when the lists hear of it. */
@OptIn(ExperimentalCoroutinesApi::class)
class FileTitlesTest {
    private fun file(name: String) = TrackRef("content://t/$name", name, fileName = name)
    private val a = file("a.mod"); private val b = file("b.mod"); private val c = file("c.mod")

    /** A phone with files on it; each takes [cost] milliseconds to read, and answers "Title of <name>". */
    private inner class Phone {
        val rows = MutableStateFlow<List<TrackRef>>(emptyList())
        val opening = MutableStateFlow(false)
        /** Everything that happened, in order. */
        val log = mutableListOf<String>()
        val stored = mutableMapOf<String, FileTitle>()
        val failures = mutableListOf<Throwable>()
        var now = 0L
        val cost = mutableMapOf<String, Long>()
        val untitled = mutableSetOf<String>()
        val gates = mutableMapOf<String, CompletableDeferred<Unit>>()
        var reading: (String) -> FileTitle? = { FileTitle(if (it in untitled) "" else "Title of $it") }
        var keeping: () -> Unit = {}
        /** What is known is looked up at once, and the answer arrives when this opens. */
        var answers: CompletableDeferred<Unit>? = null
        val titles = FileTitles(
            known = { ids -> ids.filterTo(mutableSetOf()) { it in stored }.also { answers?.await() } },
            read = { track ->
                log += track.title
                gates[track.title]?.await()
                now += cost[track.title] ?: 5
                reading(track.title)
            },
            keep = { found -> keeping(); stored += found; log += "kept ${found.size}" },
            learned = { ids -> log += "learned " + ids.map { it.substringAfterLast('/') } },
            opening = opening,
            elapsedRealtime = { now },
            failed = { failures += it },
        )

        fun TestScope.starts() { backgroundScope.launch { titles.follow(rows) }; runCurrent() }
        fun reads() = log.filter { it.endsWith(".mod") }
    }

    private fun phone(body: suspend TestScope.(Phone) -> Unit) = runTest { Phone().let { with(it) { starts() }; body(it) } }

    @Test fun `a screenful is read in its order and shown at once`() = phone { phone ->
        phone.untitled += "b.mod"
        phone.rows.value = listOf(a, b, c)
        runCurrent()
        // That a file has no title is kept as well, and nothing morphs for it.
        assertEquals(listOf("a.mod", "b.mod", "c.mod", "kept 3", "learned [a.mod, c.mod]"), phone.log)
        assertEquals(1, phone.titles.revision.value)
        assertEquals("", phone.stored.getValue(b.id).title)
    }

    @Test fun `a file that takes long does not keep the others waiting`() = phone { phone ->
        phone.cost["b.mod"] = FileTitles.GATHER_MILLIS
        phone.rows.value = listOf(a, b, c)
        runCurrent()
        assertEquals(listOf("a.mod", "b.mod", "kept 2", "learned [a.mod, b.mod]", "c.mod", "kept 1", "learned [c.mod]"), phone.log)
        assertEquals(2, phone.titles.revision.value)
    }

    @Test fun `what is known is not read, now or when the list is opened again`() = phone { phone ->
        phone.stored[a.id] = FileTitle("Known")
        phone.rows.value = listOf(a, b)
        runCurrent()
        assertEquals(listOf("b.mod"), phone.reads())
        phone.rows.value = emptyList(); runCurrent()
        phone.rows.value = listOf(a, b); runCurrent()
        assertEquals(listOf("b.mod"), phone.reads())
        assertEquals("Known", phone.stored.getValue(a.id).title)
    }

    @Test fun `a folder left behind is dropped, but for the file already being read`() = phone { phone ->
        phone.gates["a.mod"] = CompletableDeferred()
        phone.rows.value = listOf(a, b)
        runCurrent()
        phone.rows.value = listOf(c)
        runCurrent()
        assertEquals(listOf("a.mod"), phone.reads())
        phone.gates.getValue("a.mod").complete(Unit)
        runCurrent()
        assertEquals(listOf("a.mod", "c.mod"), phone.reads())
        assertEquals("the file read meanwhile is not read for nothing", setOf(a.id, c.id), phone.stored.keys)
    }

    @Test fun `a file landing beside another being read does not start it over`() = phone { phone ->
        phone.gates["a.mod"] = CompletableDeferred()
        phone.rows.value = listOf(a)
        runCurrent()
        // The one that lands stands before it in the list.
        phone.rows.value = listOf(c, a, b)
        runCurrent()
        phone.gates.getValue("a.mod").complete(Unit)
        runCurrent()
        assertEquals(listOf("a.mod", "c.mod", "b.mod"), phone.reads())
        assertEquals(3, phone.stored.size)
    }

    @Test fun `it gives way to a tune being opened, and shows what it has first`() = phone { phone ->
        phone.opening.value = true
        phone.rows.value = listOf(a, b)
        runCurrent()
        assertEquals(emptyList<String>(), phone.log)
        phone.gates["a.mod"] = CompletableDeferred()
        phone.opening.value = false
        runCurrent()
        phone.opening.value = true
        phone.gates.getValue("a.mod").complete(Unit)
        runCurrent()
        assertEquals(listOf("a.mod", "kept 1", "learned [a.mod]"), phone.log)
        phone.opening.value = false
        runCurrent()
        assertEquals(listOf("a.mod", "b.mod"), phone.reads())
    }

    @Test fun `a file that cannot be read is left alone while it is listed, and tried when it comes back`() = phone { phone ->
        var there = false
        phone.reading = { name -> if (name == "a.mod" && !there) null else FileTitle(name.uppercase()) }
        phone.rows.value = listOf(a); runCurrent()
        phone.rows.value = listOf(a, b); runCurrent()
        assertEquals(listOf("a.mod", "b.mod"), phone.reads())
        assertEquals("nothing is kept about it", setOf(b.id), phone.stored.keys)
        there = true
        phone.rows.value = listOf(b); runCurrent()
        phone.rows.value = listOf(a, b); runCurrent()
        assertEquals(listOf("a.mod", "b.mod", "a.mod"), phone.reads())
        assertEquals("A.MOD", phone.stored.getValue(a.id).title)
    }

    @Test fun `a decoder or a database that fails stops neither the others nor the next list`() = phone { phone ->
        phone.reading = { name -> if (name == "a.mod") error("broken file") else FileTitle("Fine") }
        phone.keeping = { error("disk full") }
        phone.rows.value = listOf(a, b); runCurrent()
        assertEquals(listOf("broken file", "disk full"), phone.failures.map { it.message })
        assertEquals("the lists are not told of what was not kept", listOf("a.mod", "b.mod"), phone.log)
        assertEquals(0, phone.titles.revision.value)
        phone.keeping = {}
        phone.rows.value = listOf(c); runCurrent()
        assertEquals("Fine", phone.stored.getValue(c.id).title)
    }

    @Test fun `once the downloaded files are deleted, what is still here is read again`() = phone { phone ->
        phone.rows.value = listOf(a, b); runCurrent()
        phone.stored.clear()
        phone.titles.forget()
        runCurrent()
        assertEquals(listOf("a.mod", "b.mod", "a.mod", "b.mod"), phone.reads())
        assertEquals(2, phone.stored.size)
    }

    /** Else the file would stay unread until the app is started again: what was known is gone, and it counts as known. */
    @Test fun `an answer from before the forgetting is asked for again`() = phone { phone ->
        phone.stored[a.id] = FileTitle("Known")
        val late = CompletableDeferred<Unit>().also { phone.answers = it }
        phone.rows.value = listOf(a); runCurrent()
        phone.stored.clear(); phone.titles.forget(); runCurrent()
        phone.answers = null
        late.complete(Unit); runCurrent()
        assertEquals(listOf("a.mod"), phone.reads())
        assertEquals("Title of a.mod", phone.stored.getValue(a.id).title)
    }

    @Test fun `only files on the phone that are still called by their names`() {
        fun modland(path: String) = Modland.urlFor(path).let { TrackRef(it, path.substringAfterLast('/'), fileName = path.substringAfterLast('/')) }
        val here = modland("Nintendo SNES/a.nsf")
        val remote = modland("Protracker/X/b.mod")
        val titled = modland("Protracker/X/c.mod").copy(title = "Known title")
        // Only UADE plays this one, and it starts a program for each file.
        val custom = modland("Jason Page/X/d.jp").copy(title = "cust.d", fileName = "cust.d")
        val below = modland("Protracker/Y/e.mod")
        val browse = BrowseState(tracks = listOf(here, remote, titled, custom), below = TunesFound("X", "e", listOf(below)),
            cachedHere = setOf(here.id, titled.id, custom.id, below.id))
        assertTrue(SupportedFormats.needsUade("cust.d"))
        assertEquals(listOf(here, below), browse.untitledOnPhone())
        assertEquals(emptyList<TrackRef>(), browse.copy(cachedHere = emptySet()).untitledOnPhone())
    }
}
