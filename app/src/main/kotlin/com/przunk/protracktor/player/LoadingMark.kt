// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * When the screens say that a tune is loading (C155): once the wait has lasted, and not before.
 *
 * A tune read ahead opens in a moment. With the mark on for every opening, each Next onto such a tune
 * swapped Pause for Stop and the author for "Loading…" and back again, which read as a tune that had
 * not been fetched. The player itself goes by [PlayerUiState.loadingTrack], on from the press to the
 * first sound; what is drawn goes by [PlayerUiState.loadingShown] and [PlayerUiState.playingShown].
 */
internal object LoadingMark {

    /**
     * Longer than a seek's ([SeekProgress.SPINNER_AFTER_MS]): opening a tune that is already here takes
     * some emulators a good part of that, and a mark that comes on just before the music is a blink too.
     */
    const val SHOWN_AFTER_MS = 500L

    /**
     * Keeps [PlayerUiState.loadingSlow]. It watches the state rather than being told by each place that
     * starts a wait, so a new one cannot forget to. A wait that passes from one tune to the next, as
     * when Next is pressed over a tune still loading, is one wait.
     */
    suspend fun follow(player: MutableStateFlow<PlayerUiState>) {
        player.map { it.loadingTrack }.distinctUntilChanged().collectLatest { loading ->
            if (loading) delay(SHOWN_AFTER_MS)
            player.update { it.copy(loadingSlow = loading) }
        }
    }
}
