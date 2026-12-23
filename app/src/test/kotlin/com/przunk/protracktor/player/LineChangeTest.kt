// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** C156: what of the line under a title stays where it is when the line changes. */
class LineChangeTest {
    private fun staying(from: String, to: String) = to.take(LineChange.stays(from, to))

    @Test fun `what a line only adds to stays`() {
        assertEquals("4-Mat · Amiga", staying("4-Mat · Amiga", "4-Mat · Amiga · 1992"))
        assertEquals("Amiga", staying("Amiga", "Amiga · 1992"))
        assertEquals("4-Mat · Amiga", staying("4-Mat · Amiga", "4-Mat · Amiga"))
        // In Browse the place gets the file's name once the title is no longer that.
        assertEquals("Modland/Protracker/Jester", staying("Modland/Protracker/Jester", "Modland/Protracker/Jester/elysium.mod"))
    }

    @Test fun `what a line loses goes, and the rest stays`() {
        assertEquals("4-Mat · Amiga", staying("4-Mat · Amiga · 1992", "4-Mat · Amiga"))
    }

    @Test fun `half a name does not stay`() {
        assertEquals("", staying("Andy · Amiga", "Andrew · Amiga"))
        assertEquals("", staying("4-Mat", "4-Mat & Uncle Tom · Amiga"))
        assertEquals("MOD", staying("MOD · Amiga", "MOD · Atari ST"))
        assertEquals("Modland", staying("Modland/Protracker", "Modland/Protracker 2"))
    }

    @Test fun `what goes is faint before what comes can be read, and the place is never empty`() {
        assertEquals(1f, LineChange.leaving(0f), 0f)
        assertEquals(0f, LineChange.coming(0f), 0f)
        assertEquals(0f, LineChange.leaving(1f), 0f)
        assertEquals(1f, LineChange.coming(1f), 0f)
        for (i in 0..100) {
            val (goes, comes) = LineChange.leaving(i / 100f) to LineChange.coming(i / 100f)
            assertTrue("two at once at $i%: $goes and $comes", minOf(goes, comes) <= .2f)
            assertTrue("nothing at $i%: $goes and $comes", maxOf(goes, comes) >= .2f - .001f)
        }
    }

    @Test fun `nothing stays of another line or of none`() {
        assertEquals("", staying("Loading…", "4-Mat · Amiga"))
        assertEquals("", staying("", "4-Mat · Amiga"))
        assertEquals("", staying("4-Mat · Amiga", ""))
        // The platform is in both, but not in the same place: it moves, so it cannot stand still.
        assertEquals("", staying("Amiga", "4-Mat · Amiga"))
    }
}
