// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import com.przunk.protracktor.data.CatalogueSummary
import com.przunk.protracktor.data.GrantedFolder
import com.przunk.protracktor.data.SavedPlaylist
import com.przunk.protracktor.ui.WelcomeRule.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** B50: when the welcome screen shows, as one rule. */
class WelcomeRuleTest {
    @Test fun `shown on a plain first launch, and only then`() {
        assertEquals(Decision.SHOW, WelcomeRule.decide(seen = false, known = true, inUse = false, openedFromOutside = false))
        assertEquals(Decision.NONE, WelcomeRule.decide(seen = true, known = true, inUse = false, openedFromOutside = false))
        assertEquals(Decision.WAIT, WelcomeRule.decide(seen = false, known = false, inUse = false, openedFromOutside = false))
        assertEquals(Decision.MARK_SEEN, WelcomeRule.decide(seen = false, known = true, inUse = true, openedFromOutside = false))
        assertEquals(Decision.NONE, WelcomeRule.decide(seen = false, known = true, inUse = false, openedFromOutside = true))
        // An install in use is recorded even when it was opened from outside.
        assertEquals(Decision.MARK_SEEN, WelcomeRule.decide(seen = false, known = true, inUse = true, openedFromOutside = true))
    }

    @Test fun `an install in use is one with tunes, an index or a folder -- not an empty default playlist`() {
        assertFalse(WelcomeRule.inUse(listOf(SavedPlaylist(1, "Favorites", trackCount = 0)), emptyList(), emptyList()))
        assertTrue(WelcomeRule.inUse(listOf(SavedPlaylist(1, "Favorites", trackCount = 3)), emptyList(), emptyList()))
        assertTrue(WelcomeRule.inUse(emptyList(), listOf(CatalogueSummary("modland", "Modland", 500_000, 1L)), emptyList()))
        assertFalse(WelcomeRule.inUse(emptyList(), listOf(CatalogueSummary("modland", "Modland", 0, null)), emptyList()))
        assertTrue(WelcomeRule.inUse(emptyList(), emptyList(), listOf(GrantedFolder("content://tree/x", "Music"))))
    }
}
