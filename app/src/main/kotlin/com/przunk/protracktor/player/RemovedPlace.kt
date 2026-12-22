// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

/**
 * **Where the playing tune stood on the playlist a heart took it off** (B78, 2026-12-22). It plays on,
 * and adding it again while it does puts it back there rather than at the end. Good for that one
 * playing only: a later one, or another playlist, adds at the end like any tune.
 */
data class RemovedPlace(
    private val playlistId: Long,
    private val occurrence: Long?,
    private val trackId: String,
    private val removed: List<TrackEditing.Removed>,
    /** The playlist's cursor stood on it, so it goes back to it as well. */
    private val underCursor: Boolean,
) {
    private fun holds(state: PlayerUiState) = state.activePlaylistId == playlistId &&
        state.schedule.current?.id == occurrence && state.current?.id == trackId

    companion object {
        /** [tune], the one playing, off its playlist and still sounding. */
        fun remove(state: PlayerUiState, tune: TrackRef): PlayerUiState {
            // A tune shown but not started yet lives only in the cursor, which is about to move.
            val held = if (state.schedule.current != null) state else state.copy(
                schedule = state.schedule.contextSelected(state.activePlayback, SchedulePlacement.APPEND))
            val queue = held.queue
            val rows = queue.tracks.indices.filterTo(mutableSetOf()) { queue.tracks[it].sameFileAs(tune) }
            val place = RemovedPlace(held.activePlaylistId, held.schedule.current?.id, tune.id,
                TrackEditing.remove(queue.tracks, rows).second, underCursor = queue.currentIndex in rows)
            return held.withEditorQueue(queue.without(rows)).copy(removedPlace = place)
        }

        /** [track] back where it was, with its row; null when it has no such place now. */
        fun giveBack(state: PlayerUiState, track: TrackRef): Pair<PlayerUiState, Int>? {
            val place = state.removedPlace?.takeIf { it.holds(state) } ?: return null
            if (place.removed.none { it.track.sameFileAs(track) } || state.queue.tracks.any { it.sameFileAs(track) }) return null
            val tracks = TrackEditing.restore(state.queue.tracks, place.removed)
            val index = tracks.indexOfFirst { it.sameFileAs(track) }
            val back = state.withEditorQueue(
                if (place.underCursor) state.queue.withReturned(tracks, index) else state.queue.withTracks(tracks),
            ).copy(removedPlace = null)
            val sounding = back.schedule.current
            // Its row is a new entry of the list; without this it would play unmarked on the screen.
            val linked = if (!place.underCursor || sounding == null || sounding.manual ||
                !sounding.context.belongsTo(place.playlistId)) back
            else back.copy(schedule = back.schedule.copy(current = sounding.copy(context = back.activePlayback)))
            return linked to index
        }
    }
}
