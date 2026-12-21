// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

/**
 * Random's "Not heard yet" (B76): a draw that gives only tunes I have not listened to.
 *
 * History holds a tune's address and the index its path, so no one query compares them. Instead a
 * sample is drawn and checked, and drawn again larger when too much of it was heard.
 */
internal object UnheardDraw {
    /** [scopeHasTunes] tells "all of it is heard" from "there is nothing in this filter". */
    data class Result(val picks: List<TrackRef>, val scopeHasTunes: Boolean)

    /**
     * Fewer than [count] come back only when the whole scope has been looked through: a sample smaller
     * than its limit is everything there is. A sample holds no tune twice, so one larger than
     * everything ever heard ([heardInAll]) must hold enough, which keeps this to two draws.
     */
    suspend fun draw(
        count: Int,
        sample: suspend (Int) -> List<TrackRef>,
        heardAmong: suspend (Set<String>) -> Set<String>,
        heardInAll: suspend () -> Int,
    ): Result {
        var limit = count * FIRST_SAMPLE
        while (true) {
            val drawn = sample(limit)
            val heard = heardAmong(drawn.mapTo(mutableSetOf()) { it.id })
            val unheard = drawn.filter { it.id !in heard }
            if (unheard.size >= count || drawn.size < limit) return Result(unheard.take(count), drawn.isNotEmpty())
            limit = maxOf(limit * 2, heardInAll() + count)
        }
    }

    private const val FIRST_SAMPLE = 4
}
