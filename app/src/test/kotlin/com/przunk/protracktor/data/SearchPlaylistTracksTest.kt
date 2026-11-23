// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.przunk.protracktor.player.TrackRef
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/** RV-B022, variant b: Search offers the tunes in a playlist; a tune in none stays stored, unoffered. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class SearchPlaylistTracksTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @After fun close() { ProtracktorDatabase.of(context).close() }

    @Test fun `a tune taken out of its last playlist is no longer offered, and is not deleted`() = runBlocking {
        val store = LibraryStore(context)
        val kept = TrackRef("content://t/kept.mod", "Kept", fileName = "kept.mod")
        val dropped = TrackRef("content://t/dropped.mod", "Dropped", fileName = "dropped.mod")
        val one = store.createPlaylist("One")
        val two = store.createPlaylist("Two")
        store.replaceTracks(one, listOf(kept, dropped))
        store.replaceTracks(two, listOf(dropped))
        assertEquals(listOf("Dropped", "Kept"), store.tracksInPlaylists().map { it.title })
        // Out of one playlist: still in the other, still offered.
        store.replaceTracks(two, emptyList())
        assertEquals(listOf("Dropped", "Kept"), store.tracksInPlaylists().map { it.title })
        // Out of its last: not offered -- and its row is still there.
        store.replaceTracks(one, listOf(kept))
        assertEquals(listOf("Kept"), store.tracksInPlaylists().map { it.title })
        assertEquals(listOf("Dropped", "Kept"), store.allTracks().map { it.title })
    }
}
