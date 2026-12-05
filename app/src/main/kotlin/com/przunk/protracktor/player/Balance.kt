// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

/**
 * **Left and right volume** (B72, 2026-12-05): -100 to 100, 0 the centre; towards a side, the other
 * side gets quieter. For a seat nearer one speaker -- the driver's in a car. The engine applies it
 * (`native/engine/stereo_mix.h`); this is the range and the step the setting moves in.
 */
object Balance {
    const val CENTRE = 0
    const val STEP = 5
    val RANGE = -100..100

    /** A stored or dragged value as the engine takes it: in range, on a step. */
    fun of(value: Int): Int = (Math.round(value.coerceIn(RANGE) / STEP.toFloat()) * STEP).coerceIn(RANGE)
}
