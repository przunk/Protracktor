// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal data class PlaylistHeart(
    val request: Request,
    val track: TrackRef,
    val playlistName: String,
    val member: Boolean,
    val saving: Boolean,
) {
    data class Request(val trackId: String, val playlistId: Long)

    /** What the floating heart does (B78): with a plus it adds the tune, with a minus it removes it. */
    data class Change(val request: Request, val remove: Boolean)

    val change: Change get() = Change(request, remove = member)

    companion object {
        fun of(state: PlayerUiState): PlaylistHeart? {
            val track = state.current ?: return null
            val name = state.activePlaylistName ?: return null
            if (!state.restored || state.activePlaylistId <= 0 || state.loadingTrack) return null
            return PlaylistHeart(Request(track.id, state.activePlaylistId), track, name,
                state.queue.tracks.any { it.sameFileAs(track) }, state.notificationPlaylistSaving)
        }
    }
}

/** A heart's save intentionally commits earlier edits as well as its own addition or removal (B48). */
internal class PlaylistHeartSave(
    private val player: MutableStateFlow<PlayerUiState>,
    private val save: ((Boolean) -> Unit) -> Unit,
    private val resolveMetadata: () -> Unit,
    private val notice: (Outcome, PlaylistHeart?) -> Unit,
) {
    enum class Outcome { ADDED_AND_SAVED, REMOVED_AND_SAVED, ALREADY_AND_SAVED, STALE, FAILED, SAVING }

    /** The notification's heart: a tune already on the playlist is only saved, never removed (Q16). */
    fun add(request: PlaylistHeart.Request?) = run(request, remove = false, quiet = false) {}

    /** The floating controls' heart; [done] hears whether the playlist was written. */
    fun change(change: PlaylistHeart.Change, done: (Boolean) -> Unit) = run(change.request, change.remove, quiet = true, done)

    private fun run(request: PlaylistHeart.Request?, remove: Boolean, quiet: Boolean, done: (Boolean) -> Unit) {
        var accepted: PlaylistHeart? = null
        player.update { state ->
            val heart = PlaylistHeart.of(state)
            if (request == null || heart == null || heart.request != request || heart.saving ||
                remove && !heart.member) {
                accepted = null
                state
            } else {
                accepted = heart
                val changed = when {
                    remove -> RemovedPlace.remove(state, heart.track)
                    heart.member -> state
                    else -> RemovedPlace.giveBack(state, heart.track)?.first
                        ?: state.withEditorQueue(state.queue.withTracks(state.queue.tracks + heart.track))
                }
                changed.copy(
                    dirty = state.dirty || remove || !heart.member,
                    notificationPlaylistSaving = true,
                )
            }
        }
        val heart = accepted
        if (heart == null) {
            notice(if (player.value.notificationPlaylistSaving) Outcome.SAVING else Outcome.STALE, null)
            done(false)
            return
        }
        // Save captures its playlist snapshot synchronously, before metadata or navigation changes.
        save { written ->
            player.update { it.copy(notificationPlaylistSaving = false) }
            // The floating button says its own success where the finger is (B79).
            if (!written || !quiet) notice(when {
                !written -> Outcome.FAILED
                remove -> Outcome.REMOVED_AND_SAVED
                heart.member -> Outcome.ALREADY_AND_SAVED
                else -> Outcome.ADDED_AND_SAVED
            }, heart)
            done(written)
        }
        if (!heart.member) resolveMetadata()
    }
}
