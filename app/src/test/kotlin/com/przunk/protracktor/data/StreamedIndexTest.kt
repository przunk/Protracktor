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

    // --- AMP (RV-B012 2/2) ---------------------------------------------------------------------------

    private fun ampMap(count: Int) = buildString {
        append("{\"generated_at\":\"x\",\"modules\":[")
        for (i in 1..count) {
            if (i > 1) append(',')
            append("{\"module_id\":$i,\"file_name\":\"MOD.tune$i.gz\",\"file_size\":100,\"path\":\"A/Author ${i % 50}/MOD.tune$i.gz\"}")
        }
        append("]}")
    }.toByteArray()

    @Test fun `AMP's map is handed on module by module, and a map that breaks off throws`() {
        var seen = 0
        com.przunk.protracktor.net.Amp.parseIndexInto(ampMap(5_000)) { seen++ }
        assertEquals(5_000, seen)
        val broken = ampMap(10).copyOf(200)
        val thrown = runCatching { com.przunk.protracktor.net.Amp.parseIndexInto(broken) { } }.exceptionOrNull()
        org.junit.Assert.assertNotNull("a broken map must not look like a short one", thrown)
        // The list form still answers empty for it, as before.
        assertEquals(0, com.przunk.protracktor.net.Amp.parseIndex(broken).size)
    }
}
