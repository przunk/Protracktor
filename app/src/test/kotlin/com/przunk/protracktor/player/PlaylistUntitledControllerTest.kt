// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.engine.ShadowNativeEngine
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.robolectric.util.ReflectionHelpers

/** C160: the open playlist opens its untitled files by itself at every start, one that ends the app included. */
class PlaylistUntitledControllerTest : HostPlaybackTest() {
    private fun local(name: String) = TrackRef("content://untitled.test/$name", name, fileName = name)
    private val damaged = local("damaged.mod")
    private val sound = local("sound.mod")
    private val mark get() = File(app.noBackupFilesDir, "open-for-title")

    override fun files(real: TrackFiles.Access) = object : Files(real) {
        override fun readDocument(id: String) = contents(id.substringAfterLast('/'))
    }

    @After fun empty() = open()

    /** What the playlist holds, as adding files to it leaves it. */
    private fun open(vararg rows: TrackRef) {
        val state = ReflectionHelpers.getField<MutableStateFlow<PlayerUiState>>(controller, "_state")
        state.value = state.value.copy(queue = PlayQueue(rows.toList()))
    }

    private fun name() = ReflectionHelpers.callInstanceMethod<Unit>(controller, "resolveMetadataInBackground")

    /** The pass waits between files on a clock that stands still here. */
    private fun until(condition: () -> Boolean) = await { pass(200); condition() }

    @Test fun `the file being opened is written down, so that the next start knows it`() {
        val marked = mutableListOf<String?>()
        ShadowNativeEngine.opening = { synchronized(marked) { marked += mark.takeIf(File::exists)?.readText() } }
        open(damaged, sound); name()
        until { ShadowNativeEngine.opened.size == 2 && !mark.exists() }
        assertEquals(listOf<String?>(damaged.id, sound.id), marked)
    }

    @Test fun `a file the app did not come back from is left alone, and the rest are named`() {
        close()
        mark.writeText(damaged.id)
        launch()
        ShadowNativeEngine.titles["sound.mod"] = "Sound At Last"
        open(damaged, sound); name()
        until { now.queue.tracks.any { it.title == "Sound At Last" } }
        name(); pass(2_000); settle()
        assertEquals(listOf("sound.mod"), ShadowNativeEngine.opened.toList())
        assertFalse(mark.exists())
        // And at every start after that one.
        close(); launch()
        open(damaged, local("another.mod")); name()
        until { "another.mod" in ShadowNativeEngine.opened }
        assertEquals(listOf("another.mod"), ShadowNativeEngine.opened.toList())
    }

    /** One mark holds one name, so a list and the playlist never open a file each. */
    @Test fun `a list and the playlist do not open their files at once`() {
        val inside = CountDownLatch(1); val go = CountDownLatch(1)
        ShadowNativeEngine.opening = { if (it == "damaged.mod") { inside.countDown(); go.await(5, TimeUnit.SECONDS) } }
        open(damaged); name()
        until { inside.count == 0L }
        val browse = ReflectionHelpers.getField<MutableStateFlow<BrowseState>>(controller, "_browse")
        browse.value = browse.value.copy(tracks = listOf(sound))
        pass(500); settle()
        assertEquals(damaged.id, mark.readText())
        assertEquals(emptyList<String>(), ShadowNativeEngine.opened.toList())
        go.countDown()
        until { ShadowNativeEngine.opened.toList() == listOf("damaged.mod", "sound.mod") }
    }
}
