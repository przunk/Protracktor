// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.przunk.protracktor.player.FileTitle
import com.przunk.protracktor.player.TrackRef
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/** C154: what opening a tune taught is kept with the tune, in every playlist, against any later write. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class LearnedRowsStoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val partial = TrackRef("https://api.modarchive.org/downloads.php?moduleid=37812#elysium.mod", "elysium.mod",
        subtitle = "The Mod Archive/MOD", fileName = "elysium.mod")
    private val learned = partial.copy(title = "elysium", author = "Jester")

    @Before fun clear() {
        // One database for the whole test process (`ProtracktorDatabase.of`).
        ProtracktorDatabase.of(context).writableDatabase.apply {
            delete("playlist_tracks", null, null); delete("tracks", null, null); delete("play_history", null, null)
            delete("library_index", null, null); delete("file_titles", null, null)
        }
    }

    @After fun close() { ProtracktorDatabase.of(context).close() }

    @Test fun `a tune added again with less keeps what was learned, in every playlist`() = runBlocking {
        val store = LibraryStore(context)
        val one = store.createPlaylist("One"); val two = store.createPlaylist("Two")
        store.replaceTracks(one, listOf(learned))
        store.replaceTracks(two, listOf(partial))
        assertEquals(listOf("elysium" to "Jester"), store.tracksIn(one).map { it.title to it.author })
        assertEquals(listOf("elysium" to "Jester"), store.tracksIn(two).map { it.title to it.author })
    }

    @Test fun `learning a tune reaches every playlist that holds it`() = runBlocking {
        val store = LibraryStore(context)
        val one = store.createPlaylist("One"); val two = store.createPlaylist("Two")
        store.replaceTracks(one, listOf(partial)); store.replaceTracks(two, listOf(partial))
        store.learn(partial.id, "elysium", "Jester")
        assertEquals(listOf("elysium" to "Jester"), store.tracksIn(two).map { it.title to it.author })
        // A field not learned is left as it is.
        store.learn(partial.id, null, "Someone")
        assertEquals(listOf("elysium" to "Someone"), store.tracksIn(one).map { it.title to it.author })
    }

    @Test fun `a playlist written before History learned a tune is mended when read, and keeps it`() = runBlocking {
        val store = LibraryStore(context)
        val one = store.createPlaylist("One")
        store.replaceTracks(one, listOf(partial))
        HistoryStore(context).record(learned.id, learned.title, learned.subtitle, learned.fileName, learned.author, 0)
        assertEquals(listOf("elysium" to "Jester"), store.tracksIn(one).map { it.title to it.author })
        // Kept with the row: History cleared, the playlist still says it.
        ProtracktorDatabase.of(context).writableDatabase.delete("play_history", null, null)
        assertEquals(listOf(Triple("elysium", "Jester", "elysium.mod")),
            store.tracksIn(one).map { Triple(it.title, it.author, it.fileName) })
    }

    @Test fun `a row that knew its file only as its title keeps the name when a title is learned`() = runBlocking {
        val store = LibraryStore(context)
        val one = store.createPlaylist("One")
        store.replaceTracks(one, listOf(partial))
        ProtracktorDatabase.of(context).writableDatabase.execSQL("UPDATE tracks SET file_name = ''")
        store.learn(partial.id, "elysium", null)
        assertEquals(listOf("elysium" to "elysium.mod"), store.tracksIn(one).map { it.title to it.fileName })
    }

    /** B77: a length learnt by playing reaches every playlist; History's mends an old one; a scan's too. */
    @Test fun `a learnt length reaches every playlist, and History and a folder's scan fill the rest`() = runBlocking {
        val store = LibraryStore(context)
        val one = store.createPlaylist("One"); val two = store.createPlaylist("Two")
        val local = TrackRef("content://folder/a.mod", "a.mod", fileName = "a.mod")
        val heard = TrackRef("content://folder/b.mod", "b.mod", fileName = "b.mod")
        store.replaceTracks(one, listOf(partial, local, heard)); store.replaceTracks(two, listOf(partial))
        store.learn(partial.id, null, null, 222_000, 3)
        assertEquals(listOf(222_000L to 3), store.tracksIn(two).map { it.lengthMs to it.subsongs })
        HistoryStore(context).record(heard.id, "b", "", "b.mod", "", 0, 95_000, 1)
        ProtracktorDatabase.of(context).writableDatabase.execSQL(
            "INSERT INTO library_index (uri, folder_uri, file_name, duration_ms, subsongs, indexed_at) " +
                "VALUES ('${local.id}', 'content://folder', 'a.mod', 61000, 2, 1)")
        assertEquals(listOf(222_000L, 61_000L, 95_000L), store.tracksIn(one).map { it.lengthMs })
        assertEquals(2, store.tracksIn(one)[1].subsongs)
        // Kept in the rows: with History and the index gone, the playlist still says it.
        ProtracktorDatabase.of(context).writableDatabase.apply { delete("play_history", null, null); delete("library_index", null, null) }
        assertEquals(listOf(222_000L, 61_000L, 95_000L), store.tracksIn(one).map { it.lengthMs })
        // A write with no length takes none away.
        store.replaceTracks(one, listOf(partial, local, heard))
        assertEquals(listOf(222_000L, 61_000L, 95_000L), store.tracksIn(one).map { it.lengthMs })
        // A row new to the database keeps the length it arrives with.
        val timed = TrackRef("content://folder/c.mod", "c.mod", fileName = "c.mod", lengthMs = 5_000, subsongs = 2)
        store.replaceTracks(two, listOf(timed))
        assertEquals(listOf(5_000L to 2), store.tracksIn(two).map { it.lengthMs to it.subsongs })
    }

    /** B85: what a list read out of the file counts as learned too, but playing knows better. */
    @Test fun `a tune whose file a list has read arrives in a playlist with its title`() = runBlocking {
        val store = LibraryStore(context)
        val heard = partial.copy(id = partial.id + "2")
        FileTitleStore(context).keep(mapOf(partial.id to FileTitle("elysium", "Jester", 222_000, 2),
            heard.id to FileTitle("from the file", "Nobody", 1_000, 1)), 7)
        HistoryStore(context).record(heard.id, "from playing", "", heard.fileName, "Somebody", 0, 95_000, 1)
        val one = store.createPlaylist("One")
        store.replaceTracks(one, listOf(partial, heard))
        assertEquals(listOf("elysium by Jester, 222000, elysium.mod", "from playing by Somebody, 95000, elysium.mod"),
            store.tracksIn(one).map { "${it.title} by ${it.author}, ${it.lengthMs}, ${it.fileName}" })
        assertEquals(2, store.tracksIn(one).first().subsongs)
    }

    @Test fun `a tune heard before it was in any playlist arrives with what History learned`() = runBlocking {
        val store = LibraryStore(context)
        HistoryStore(context).record(learned.id, learned.title, learned.subtitle, learned.fileName, learned.author, 0)
        val one = store.createPlaylist("One")
        store.replaceTracks(one, listOf(partial))
        assertEquals(listOf("elysium" to "Jester"), store.tracksIn(one).map { it.title to it.author })
        assertEquals(listOf("elysium" to "Jester"), store.known(listOf(partial.id)).getValue(partial.id).map { it.title to it.author }.distinct())
    }
}
