// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.data.SavedPlaylist
import org.junit.Assert.*
import org.junit.Test

class FloatingControlsStateTest {
    private val tracks = (1..3).map { TrackRef("song-$it", "Song $it") }
    private fun state() = PlayerUiState(queue = PlayQueue(tracks).startAt(1),
        restored = true, activePlaylistId = 7, playlists = listOf(SavedPlaylist(7, "My list")))

    @Test fun `controls follow the active source rather than the editor playlist cursor`() {
        val state = state().copy(playback = ActiveQueue(QueueSource.Collection(SessionSource.Search("query")),
            PlayQueue(tracks).startAt(0)))
        val shown = FloatingControlsState.of(state)
        assertFalse(shown.previous)
        assertTrue(shown.next)
        assertEquals(state.canGoPreviousFile, shown.previousFile)
        assertEquals(state.canGoNextFile, shown.nextFile)
        assertEquals(PlaylistHeart.of(state), shown.heart)
    }

    @Test fun `the tune's line is the dock's title and author, whatever is known of them (B71)`() {
        fun line(ref: TrackRef?, change: (PlayerUiState) -> PlayerUiState = { it }) = FloatingControlsState.of(change(
            state().copy(queue = if (ref == null) PlayQueue(emptyList()) else PlayQueue(listOf(ref)).startAt(0)))).tune
        assertEquals("Space Debris \u00b7 Captain", line(TrackRef("a", "Space Debris", author = "Captain")))
        assertEquals("Space Debris", line(TrackRef("a", "Space Debris")))
        assertEquals("Captain", line(TrackRef("a", "", author = "Captain")))
        assertEquals("called by its file (B86)", "space_debris \u00b7 Captain", line(TrackRef("a", "space_debris.mod", author = "Captain")))
        assertEquals("", line(null))
        assertEquals("Space Debris", line(TrackRef("a", "Space Debris")) { it.copy(loadingTrack = true) })
    }

    /** A tune of 200 s, described: the bar is its length. */
    private fun playing(position: Double) = state().copy(metadata = mapOf("title" to "Song 2"),
        durationSeconds = 200.0, positionSeconds = position)

    @Test fun `a tick inside one step of the line leaves the panel as it is, a step redraws it (B75)`() {
        val step = 200.0 / FloatingControlsState.PROGRESS_STEPS
        assertEquals(FloatingControlsState.of(playing(100.0)), FloatingControlsState.of(playing(100.0 + step * .9)))
        assertNotEquals(FloatingControlsState.of(playing(100.0)), FloatingControlsState.of(playing(100.0 + step)))
        assertNotEquals(FloatingControlsState.of(playing(100.0)), FloatingControlsState.of(playing(100.0).copy(playing = true)))
    }

    @Test fun `the line runs against the dock's bar, and is empty or absent when there is nothing to show (B75)`() {
        assertEquals(.5f, FloatingControlsState.of(playing(100.0)).progress!!, 0f)
        assertEquals("past the end stays at the end", 1f, FloatingControlsState.of(playing(250.0)).progress!!, 0f)
        // No length known: to where playback will stop, as the dock's bar runs.
        val unknown = state().copy(metadata = mapOf("title" to "Song 2"), positionSeconds = 60.0, fallbackLengthSeconds = 240)
        assertEquals(.25f, FloatingControlsState.of(unknown).progress!!, 0f)
        assertEquals("not yet described", 0f, FloatingControlsState.of(state().copy(positionSeconds = 60.0)).progress!!, 0f)
        assertEquals("loading", 0f, FloatingControlsState.of(playing(100.0).copy(loadingTrack = true)).progress!!, 0f)
        assertNull("no tune, no line", FloatingControlsState.of(PlayerUiState()).progress)
    }

    @Test fun `pending saves and loading retain fixed semantic slots`() {
        val state = state()
        val pending = FloatingControlsState.of(state.copy(notificationPlaylistSaving = true))
        assertTrue(pending.heart!!.saving)
        assertEquals(PlaylistHeart.of(state)!!.request, pending.heart.request)
        val loading = FloatingControlsState.of(state.copy(loadingTrack = true, loadingSlow = true))
        assertTrue(loading.loading)
        assertFalse(loading.playing)
        assertNull(loading.heart)
        // A moment's wait between two tunes leaves the panel as it was (C155).
        val moment = FloatingControlsState.of(state.copy(playing = false, loadingTrack = true))
        assertEquals(FloatingControlsState.of(state.copy(playing = true)).copy(progress = moment.progress), moment)
    }

    @Test fun `subsong transport availability and an absent playlist reuse existing rules`() {
        val state = state().copy(subsong = 1, subsongCount = 3, playAllSubsongs = true,
            queue = PlayQueue(listOf(tracks[0])).startAt(0), playlists = emptyList())
        val shown = FloatingControlsState.of(state)
        assertTrue(shown.previous)
        assertTrue(shown.next)
        assertFalse(shown.previousFile)
        assertFalse(shown.nextFile)
        assertNull(shown.heart)
        assertFalse(FloatingControlsState.of(PlayerUiState()).hasTrack)
    }
}
