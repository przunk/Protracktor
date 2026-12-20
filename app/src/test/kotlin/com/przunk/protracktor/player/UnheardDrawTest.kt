// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.przunk.protracktor.data.CatalogueStore
import com.przunk.protracktor.data.HistoryStore
import com.przunk.protracktor.data.ProtracktorDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/** B76: "Not heard yet" gives only unheard tunes, and says none are left only after looking at them all. */
@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class)
class UnheardDrawTest {
    /** The process keeps one database for every test here. */
    @org.junit.Before fun empty() {
        ProtracktorDatabase.of(ApplicationProvider.getApplicationContext()).writableDatabase.run {
            for (table in listOf("catalogue_tracks", "catalogues", "modland_favourites", "play_history")) delete(table, null, null)
        }
    }

    private fun tune(i: Int) = TrackRef("tune-$i", "Tune $i")
    private var draws = 0

    private fun draw(count: Int, scope: List<TrackRef>, heard: Set<String>, elsewhere: Int = 0) = runBlocking {
        draws = 0
        UnheardDraw.draw(count, { limit -> draws++; scope.shuffled().take(limit) }, { it intersect heard }, { heard.size + elsewhere })
    }

    @Test fun `the one unheard tune among two thousand is found in two draws`() {
        val scope = (1..2000).map(::tune)
        val heard = scope.map { it.id }.toSet() - "tune-1234"
        repeat(20) {
            assertEquals(listOf("tune-1234"), draw(3, scope, heard).picks.map { it.id })
            assertTrue("$draws draws", draws <= 2)
        }
    }

    @Test fun `a heard scope is told apart from an empty one`() {
        val scope = (1..50).map(::tune)
        val all = draw(3, scope, scope.map { it.id }.toSet(), elsewhere = 500)
        assertTrue(all.picks.isEmpty()); assertTrue(all.scopeHasTunes)
        val none = draw(3, emptyList(), setOf("tune-1"))
        assertTrue(none.picks.isEmpty()); assertFalse(none.scopeHasTunes)
    }

    @Test fun `nothing heard comes back, and enough does when there is enough`() {
        val scope = (1..40).map(::tune)
        val heard = (1..35).map { "tune-$it" }.toSet()
        repeat(50) {
            val picks = draw(3, scope, heard).picks.map { it.id }
            assertEquals(3, picks.toSet().size)
            assertTrue(picks.none { it in heard })
        }
    }

    /** Everything, one platform and Favourites, from the real tables. */
    @Test fun `each scope leaves out its heard tunes and only with the switch`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = ProtracktorDatabase.of(app).writableDatabase
        db.execSQL("INSERT INTO catalogues(id, display_name, indexed_at) VALUES('modland', 'Modland', 1)")
        for ((path, platform) in listOf("a/one.mod" to "amiga", "a/two.mod" to "amiga", "s/one.sid" to "c64", "s/two.sid" to "c64"))
            db.execSQL("INSERT INTO catalogue_tracks(catalogue_id, path, format, author, title, size, platform) " +
                "VALUES('modland', '$path', 'x', 'Someone', '$path', 1, '$platform')")
        for (path in listOf("a/one.mod", "s/two.sid")) db.execSQL("INSERT INTO modland_favourites(path) VALUES('$path')")
        val history = HistoryStore(app)
        val store = CatalogueStore(app)
        suspend fun sample(limit: Int, platforms: Set<String>, favourites: Boolean) =
            store.randomSample(limit, platforms = platforms, favouritesOnly = favourites).map(CatalogueTracks::referenceOf)
        val ids = sample(10, emptySet(), false).associate { it.fileNameOrTitle + it.id.substringAfter("modules/").take(2) to it.id }
        assertEquals(4, ids.size)
        for (id in ids.values.filter { it.endsWith("one.mod") || it.endsWith("one.sid") }) {
            history.record(id, "t", "", "f", "", 0); history.qualify(id)
        }
        // Opened but not listened to: five seconds were not reached.
        history.record(ids.values.first { it.endsWith("two.mod") }, "t", "", "f", "", 0)
        assertEquals(2, history.listenedCount())
        suspend fun ends(platforms: Set<String>, favourites: Boolean) = UnheardDraw.draw(4, { sample(it, platforms, favourites) },
            history::listenedAmong, history::listenedCount).picks.map { it.id.substringAfterLast('/') }.sorted()
        assertEquals(listOf("two.mod", "two.sid"), ends(emptySet(), false))
        assertEquals(listOf("two.mod"), ends(setOf("amiga"), false))
        assertEquals(listOf("two.sid"), ends(emptySet(), true))
        assertEquals(2, sample(4, setOf("amiga"), false).size)
        assertEquals(2, sample(4, emptySet(), true).size)
    }

    private fun index(rows: Int) {
        val db = ProtracktorDatabase.of(ApplicationProvider.getApplicationContext()).writableDatabase
        db.beginTransaction()
        db.execSQL("INSERT INTO catalogues(id, display_name, indexed_at) VALUES('modland', 'Modland', 1)")
        db.compileStatement("INSERT INTO catalogue_tracks(catalogue_id, path, format, author, title, size) " +
            "VALUES('modland', ?, 'Protracker', 'Someone', 'a tune with an ordinary name', 1)").use { insert ->
            for (i in 0 until rows) { insert.bindString(1, "Protracker/Some author with a long name/tune $i.mod"); insert.executeInsert() }
        }
        db.setTransactionSuccessful(); db.endTransaction()
    }

    /** A result over about 2 MB is read in parts, and Android runs the query again for each of them. */
    @Test fun `a sample too large for one read repeats nothing and misses nothing`() = runBlocking {
        index(40_000)
        val store = CatalogueStore(ApplicationProvider.getApplicationContext())
        val all = store.randomSample(50_000).map { it.path }
        assertEquals(40_000, all.size)
        assertEquals(40_000, all.toSet().size)
    }

    @Test fun `every tune is drawn about as often as any other, in no fixed order`() = runBlocking {
        index(100)
        val store = CatalogueStore(ApplicationProvider.getApplicationContext())
        val times = mutableMapOf<String, Int>()
        val pairs = mutableSetOf<Set<String>>()
        var equalSteps = 0
        repeat(4000) {
            val drawn = store.randomSample(3).map { it.path }
            assertEquals(3, drawn.toSet().size)
            drawn.forEach { path -> times[path] = (times[path] ?: 0) + 1 }
            pairs += drawn.take(2).toSet()
            val at = drawn.map { it.substringAfterLast(' ').substringBefore('.').toInt() }
            if (at[1] - at[0] == at[2] - at[1]) equalSteps++
        }
        // 120 expected of each, with a spread of about 11: six of those each way.
        assertEquals(100, times.size)
        assertTrue("${times.values.min()}..${times.values.max()}", times.values.all { it in 54..186 })
        // 4,950 pairs there are; 4,000 fair draws see about 2,740 of them.
        assertTrue("${pairs.size} pairs", pairs.size > 2500)
        // About one fair draw in two hundred.
        assertTrue("$equalSteps at equal steps", equalSteps < 100)
    }

    @After fun close() { ProtracktorDatabase.of(ApplicationProvider.getApplicationContext()).close() }
}
