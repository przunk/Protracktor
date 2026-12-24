// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.przunk.protracktor.player.FileTitle
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/** B85: what files said of themselves is kept, their silence too, until other decoders are there to ask. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class FileTitleStoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val store get() = FileTitleStore(context)
    @Before fun clear() = runBlocking { store.clear() }
    @After fun close() { ProtracktorDatabase.of(context).close() }

    @Test fun `what is kept comes back, a file without a title among it`() = runBlocking {
        val found = mapOf("a" to FileTitle("Title", "Author", 61_000, 3), "b" to FileTitle(""))
        store.keep(found, 1)
        assertEquals(found, store.among(listOf("a", "b", "c")))
        assertEquals(setOf("a", "b"), store.readAmong(listOf("a", "b", "c"), 1))
        store.clear()
        assertEquals(emptyMap<String, FileTitle>(), store.among(listOf("a", "b")))
    }

    @Test fun `other decoders are asked again, and until then the old answer is shown`() = runBlocking {
        store.keep(mapOf("a" to FileTitle("Old")), 1)
        assertEquals(emptySet<String>(), store.readAmong(listOf("a"), 2))
        assertEquals("Old", store.among(listOf("a")).getValue("a").title)
        store.keep(mapOf("a" to FileTitle("New")), 2)
        assertEquals("New", store.among(listOf("a")).getValue("a").title)
        assertEquals(setOf("a"), store.readAmong(listOf("a"), 2))
    }

    @Test fun `a folder of thousands can be asked about at once`() = runBlocking {
        val ids = (1..1_200).map { "t$it" }
        store.keep(ids.associateWith { FileTitle("Title of $it") }, 1)
        assertEquals(1_200, store.among(ids).size)
        assertEquals(1_200, store.readAmong(ids, 1).size)
    }
}
