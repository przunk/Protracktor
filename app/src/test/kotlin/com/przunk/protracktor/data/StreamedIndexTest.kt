// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.przunk.protracktor.net.Modland
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** RV-B012: Modland's index read from its zip line by line and stored as it is read. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class StreamedIndexTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @After fun close() { ProtracktorDatabase.of(context).close() }

    private fun zip(lines: Sequence<String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("allmods.txt"))
            val writer = zip.bufferedWriter()
            lines.forEach { writer.write(it); writer.write("\n") }
            writer.flush()
            zip.closeEntry()
        }
    }.toByteArray()

    private val rows = 30_000
    private fun modlandList() = zip((1..rows).asSequence().map { i -> "${1000 + i}\tProtracker/Author ${i % 300}/tune$i.mod" })

    @Test fun `the parser hands every row on as it reads, without returning them`() {
        var seen = 0
        Modland.parseIndexInto(modlandList()) { seen++ }
        assertEquals(rows, seen)
    }

    @Test fun `a streamed index is stored whole, and its counts are what was read`() = runBlocking {
        val store = CatalogueStore(context)
        val bytes = modlandList()
        val counts = store.replaceIndexFrom(Modland, "test") { sink -> Modland.parseIndexInto(bytes, sink) }
        assertEquals(rows, counts.listed)
        assertEquals(rows, counts.playable)
        assertEquals(rows, store.countMatches("tune", setOf(Modland.id)))
    }

    @Test fun `a streamed download with no rows replaces nothing`() = runBlocking {
        val store = CatalogueStore(context)
        val bytes = modlandList()
        store.replaceIndexFrom(Modland, "test") { sink -> Modland.parseIndexInto(bytes, sink) }
        val empty = zip(sequenceOf("<html>maintenance</html>"))
        val counts = store.replaceIndexFrom(Modland, "test") { sink -> Modland.parseIndexInto(empty, sink) }
        assertEquals(CatalogueStore.IndexCounts(0, 0), counts)
        assertEquals(rows, store.countMatches("tune", setOf(Modland.id)))
    }
}
