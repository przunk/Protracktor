// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

/**
 * **Whether a file nobody has played may be read now, in the background** (RV-B024).
 *
 * What is on the phone may. What would have to be downloaded follows the "cache ahead" setting, which
 * is where the app asks what may be fetched before it is wanted: the pass that reads titles used to
 * fetch on mobile data while that setting said Wi-Fi only. A song of several files is on the phone
 * only when all of them are, because opening it reads them all.
 */
internal object BackgroundReads {
    suspend fun allowed(
        id: String,
        mode: CacheAhead,
        networkIsMetered: () -> Boolean,
        onPhoneOf: suspend (List<String>) -> Set<String>,
    ): Boolean {
        val files = listOf(id) + Companions.siblingPaths(id)
        return onPhoneOf(files).containsAll(files) || mode.allows(metered = networkIsMetered())
    }
}
