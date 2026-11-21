// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** B50: one record of the hints seen -- marked once, written through, shown again on request. */
class HintsTest {
    @Test fun `a hint is seen once, stored, and shown again only when asked`() {
        var stored = emptySet<String>()
        var writes = 0
        val hints = Hints(read = { stored }, write = { stored = it; writes++ })
        assertTrue(hints.unseen(Hint.DOCK))
        hints.markSeen(Hint.DOCK)
        hints.markSeen(Hint.DOCK)
        assertFalse(hints.unseen(Hint.DOCK))
        assertEquals(setOf("dock"), stored)
        assertEquals(1, writes)
        // Read back as a new start would.
        assertFalse(Hints(read = { stored }, write = { stored = it }).unseen(Hint.DOCK))
        hints.showAgain()
        assertTrue(hints.unseen(Hint.DOCK))
        assertEquals(emptySet<String>(), stored)
    }
}
