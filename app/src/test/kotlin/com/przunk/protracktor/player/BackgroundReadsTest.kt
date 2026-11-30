// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** RV-B024: a background title pass downloads only where "cache ahead" lets the app fetch ahead. */
@RunWith(RobolectricTestRunner::class)
class BackgroundReadsTest {
    private val link = "https://example.org/tune.mod"
    private val pair = "https://example.org/songs/mdat.turrican"
    private val other = "https://example.org/songs/smpl.turrican"

    /** The real answer to "is it on the phone", over a cache holding [cached]. */
    private fun allowed(id: String, mode: CacheAhead, metered: Boolean, cached: Set<String> = emptySet()): Boolean {
        val cache = BrowseCache(object : BrowseCache.Files {
            override fun isCached(url: String) = url in cached
            override fun hasArchive(catalogueId: String) = catalogueId in cached
            override suspend fun fetch(url: String) = error("asking must not fetch")
        }, { metered }, object : BrowseCache.Progress {
            override fun clear() = Unit
            override fun started(url: String) = Unit
            override fun finished(url: String, cached: Boolean) = Unit
        })
        return runBlocking { BackgroundReads.allowed(id, mode, { metered }, cache::onPhoneOf) }
    }

    @Test fun `a link is downloaded only where the setting allows the network`() {
        val allowedOn = CacheAhead.entries.associateWith { mode -> allowed(link, mode, true) to allowed(link, mode, false) }
        assertEquals(mapOf(
            CacheAhead.WIFI_ONLY to (false to true),
            CacheAhead.ALWAYS to (true to true),
            CacheAhead.OFF to (false to false),
        ), allowedOn)
    }

    @Test fun `what is on the phone is read on any network, the setting off included`() {
        for (id in listOf("content://tree/tune.mod", "file:///tune.mod", "content://tree/mdat.turrican"))
            assertTrue(id, allowed(id, CacheAhead.OFF, metered = true))
        assertTrue(allowed(link, CacheAhead.OFF, metered = true, cached = setOf(link)))
        assertTrue(allowed("asma://Composers/tune.sap", CacheAhead.OFF, metered = true, cached = setOf("asma")))
    }

    @Test fun `a song of two files is on the phone only with both`() {
        assertEquals(listOf(other), Companions.siblingPaths(pair)) // or this test says nothing
        assertFalse(allowed(pair, CacheAhead.WIFI_ONLY, metered = true, cached = setOf(pair)))
        assertTrue(allowed(pair, CacheAhead.WIFI_ONLY, metered = true, cached = setOf(pair, other)))
        assertTrue(allowed(pair, CacheAhead.WIFI_ONLY, metered = false, cached = setOf(pair)))
    }
}
