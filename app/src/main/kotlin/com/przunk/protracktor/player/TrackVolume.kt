// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

/**
 * **How loud each track plays** (B74, 2026-12-06), one setting in place of the normalisation switch.
 *
 * - [MAXIMISED] uses recurring peaks to set gain and limits isolated transients to -1 dBFS.
 * - [EVEN] aims at -18 LUFS with a -2 dBFS sample ceiling.
 * - [AS_DECODED]: nothing changed.
 */
enum class TrackVolume(val stored: String) {
    AS_DECODED("as-decoded"),
    MAXIMISED("maximised"),
    EVEN("even");

    /** Whether the normaliser runs at all. */
    val adjusts: Boolean get() = this != AS_DECODED

    companion object {
        fun fromStored(value: String?): TrackVolume? = entries.firstOrNull { it.stored == value }

        /**
         * Before B74 there was a switch, normalisation On or Off. On stays [EVEN], what it was; Off -- or
         * never set -- becomes [MAXIMISED], the new default.
         */
        fun fromOldSwitch(normalizationOn: Boolean): TrackVolume = if (normalizationOn) EVEN else MAXIMISED
    }
}
