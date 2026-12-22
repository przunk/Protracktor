// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** B77: a list row times the tune the file starts at, chosen as the decoders choose it. */
class StartLengthTest {
    private fun sid(magic: String, startSong: Int) = ByteArray(0x7C).also { bytes ->
        magic.toByteArray(Charsets.ISO_8859_1).copyInto(bytes)
        bytes[0x10] = (startSong shr 8).toByte()
        bytes[0x11] = startSong.toByte()
    }

    @Test fun `a SID starts at the song its header names`() {
        assertEquals(2, StartLength.sidStart(sid("PSID", 3)))
        assertEquals(0, StartLength.sidStart(sid("RSID", 1)))
        assertEquals(0, StartLength.sidStart(sid("PSID", 0)))
        assertNull(StartLength.sidStart("M.K.".toByteArray() + ByteArray(40)))
        assertNull(StartLength.sidStart(ByteArray(4)))
        assertEquals(61_288L, StartLength.of(listOf(235.594, 6.0, 61.288), sidStart = 2))
    }

    @Test fun `an Amiga tune starts past leading subsongs that end within two seconds`() {
        // `reach for the skies-german.avp`: half a second of silence, then the music.
        assertEquals(185_000L, StartLength.of(listOf(0.5, 185.0, 30.0), sidStart = null))
        assertEquals(120_000L, StartLength.of(listOf(120.0, 0.5), sidStart = null))
        // Nothing but short ones: UADE plays the first anyway.
        assertEquals(1_000L, StartLength.of(listOf(1.0, 1.5), sidStart = null))
        // More than eight short ones: the first.
        assertEquals(500L, StartLength.of(List(9) { 0.5 } + 100.0, sidStart = null))
    }

    @Test fun `a length nobody knows is no length`() {
        assertEquals(0L, StartLength.of(emptyList(), sidStart = null))
        assertEquals(0L, StartLength.of(listOf(0.0, 120.0), sidStart = null))
        assertEquals(0L, StartLength.of(listOf(120.0), sidStart = 4))
    }
}
