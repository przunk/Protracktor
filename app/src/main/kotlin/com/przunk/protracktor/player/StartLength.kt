// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

/**
 * The length of the tune a file starts at, from the length databases alone, for a list row (B77).
 *
 * A file on the phone can be timed without opening it: HVSC (SID), songdb (the Amiga formats) and
 * this phone's own measurements are all keyed by the file's hash. What they give is one length per
 * subsong, and a row times **the one playing starts at**, which is not always the first. This picks
 * it the way the decoders do; playing the file once replaces the answer with the decoder's own.
 */
internal object StartLength {

    /**
     * The subsong a SID's header names to start at, counted from zero, or null for a file that is not
     * a SID. libsidplayfp opens there (`engine.cpp`, RV-B003), and HVSC lists a length for each.
     */
    fun sidStart(bytes: ByteArray): Int? {
        if (bytes.size < 0x12) return null
        val magic = String(bytes, 0, 4, Charsets.ISO_8859_1)
        if (magic != "PSID" && magic != "RSID") return null
        val start = ((bytes[0x10].toInt() and 0xFF) shl 8) or (bytes[0x11].toInt() and 0xFF)
        return (start - 1).coerceAtLeast(0)
    }

    /**
     * The starting tune's length in milliseconds, or 0 when [known] (one per subsong, 0 where unknown)
     * does not say. A SID starts at [sidStart]. Anything else is UADE's, which opens past leading
     * subsongs that end silent within two seconds, at most eight of them (`skipEmptyLeadingSubsongs`):
     * a subsong the databases time under two seconds is taken as one of those.
     */
    fun of(known: List<Double>, sidStart: Int?): Long {
        // The first that is not known to be that short; when all are, UADE plays the first anyway.
        val at = sidStart ?: (0 until minOf(known.size, MAX_SKIPPED))
            .firstOrNull { known[it] <= 0.0 || known[it] >= SILENT_LEAD_SECONDS } ?: 0
        val seconds = known.getOrNull(at)?.takeIf { it > 0.0 } ?: return 0
        return (seconds * 1000).toLong()
    }

    private const val MAX_SKIPPED = 8
    private const val SILENT_LEAD_SECONDS = 2.0
}
