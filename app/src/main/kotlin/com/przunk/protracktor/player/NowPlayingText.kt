// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

/** One subtitle policy for the dock and platform playback surfaces; callers supply localised statuses. */
internal object NowPlayingText {
    fun subtitle(state: PlayerUiState, loading: String, idle: String): String {
        // With no tune yet there is nothing else to say, so then it is said at once.
        if (state.loadingShown || state.loadingTrack && state.current == null) return loading
        val track = state.current ?: return idle
        // With neither an author nor a platform the format says what it can.
        val format = state.metadata["format"].orEmpty()
            .takeIf { track.displayAuthor.isBlank() && Platforms.forFileName(track.fileName) == null }
        return listOfNotNull(format, about(state)).filter(String::isNotBlank).joinToString(SEPARATOR)
    }

    /** Author, platform and year of the current tune, each only when known (B76). */
    fun about(state: PlayerUiState): String {
        val track = state.current ?: return ""
        return listOfNotNull(track.displayAuthor, Platforms.forFileName(track.fileName)?.name, state.releaseYear)
            .filter(String::isNotBlank).joinToString(SEPARATOR)
    }

    private const val SEPARATOR = " \u00b7 "
}
