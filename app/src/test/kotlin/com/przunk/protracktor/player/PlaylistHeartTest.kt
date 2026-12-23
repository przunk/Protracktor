// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.data.SavedPlaylist
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test

class PlaylistHeartTest {
    private val first = TrackRef("first", "First")
    private val played = TrackRef("remote", "Played", fileName = "song.mod", sizeBytes = 42)
    private fun state() = PlayerUiState(restored = true, activePlaylistId = 7,
        playlists = listOf(SavedPlaylist(7, "My list")),
        queue = PlayQueue(listOf(first)).startAt(0), playback = randomPlayback(played),
        playing = true, positionSeconds = 12.0, subsong = 2)

    private class Fixture(initial: PlayerUiState) {
        val player = MutableStateFlow(initial)
        val writes = mutableListOf<Pair<Long, List<TrackRef>>>()
        val notices = mutableListOf<Pair<PlaylistHeartSave.Outcome, PlaylistHeart?>>()
        var completion: ((Boolean) -> Unit)? = null
        var resolutions = 0
        val saver = PlaylistHeartSave(player, save = { done ->
            writes += player.value.activePlaylistId to player.value.queue.tracks.toList()
            completion = done
        }, resolveMetadata = { resolutions++ }, notice = { result, heart -> notices += result to heart })
        fun press() = saver.add(PlaylistHeart.of(player.value)?.request)
        fun complete(success: Boolean) { completion!!.invoke(success) }
    }

    @Test fun `missing restored selected or loaded track offers no heart`() {
        assertNull(PlaylistHeart.of(PlayerUiState()))
        assertNull(PlaylistHeart.of(state().copy(restored = false)))
        assertNull(PlaylistHeart.of(state().copy(activePlaylistId = 0)))
        assertNull(PlaylistHeart.of(state().copy(playlists = emptyList())))
        assertNull(PlaylistHeart.of(state().copy(loadingTrack = true, loadingSlow = true)))
        // It does not go and come back over a moment's wait; the request names the tune all the same (C155).
        assertEquals(PlaylistHeart.of(state()), PlaylistHeart.of(state().copy(loadingTrack = true)))
        assertNull(PlaylistHeart.of(state().copy(queue = PlayQueue(emptyList()), playback = null)))
    }

    @Test fun `random adds and immediately saves all existing working edits without transport changes`() {
        val edit = TrackRef("edit", "Prior edit")
        val before = state().copy(queue = PlayQueue(listOf(edit)).startAt(0), dirty = true)
        val f = Fixture(before)
        f.press()
        assertEquals(listOf(7L to listOf(edit, played)), f.writes)
        assertTrue(f.player.value.notificationPlaylistSaving)
        assertTrue(f.player.value.dirty)
        assertTrue(f.notices.isEmpty())
        assertEquals(played, f.player.value.current)
        assertEquals(before.transient, f.player.value.transient)
        assertEquals(before.positionSeconds, f.player.value.positionSeconds, 0.0)
        assertEquals(before.playing, f.player.value.playing)
        assertEquals(before.subsong, f.player.value.subsong)
        assertEquals(edit, f.player.value.queue.current)
        assertEquals(1, f.resolutions)
        f.complete(true)
        assertFalse(f.player.value.notificationPlaylistSaving)
        assertEquals(PlaylistHeartSave.Outcome.ADDED_AND_SAVED, f.notices.single().first)
    }

    @Test fun `browse saves the played result not the playlist cursor`() {
        val f = Fixture(state().copy(playback = collectionPlayback(PlayQueue(listOf(played)).startAt(0))))
        f.press()
        assertEquals(listOf(first, played), f.writes.single().second)
        assertEquals(played, f.player.value.resultsQueue?.current)
        assertEquals(first, f.player.value.queue.current)
    }

    @Test fun `filled heart saves prior edits without removing or duplicating the file`() {
        val localAlias = played.copy(id = "content://alias", title = "Old title")
        val f = Fixture(state().copy(queue = PlayQueue(listOf(localAlias)), dirty = true))
        assertTrue(PlaylistHeart.of(f.player.value)!!.member)
        f.press()
        assertEquals(listOf(localAlias), f.writes.single().second)
        assertEquals(0, f.resolutions)
        f.complete(true)
        assertEquals(PlaylistHeartSave.Outcome.ALREADY_AND_SAVED, f.notices.single().first)
    }

    @Test fun `playlist playback remains unchanged when its own filled heart is pressed`() {
        val f = Fixture(state().copy(playback = null))
        f.press()
        assertEquals(listOf(first), f.player.value.queue.tracks)
        assertEquals(first, f.player.value.current)
        f.complete(true)
        assertEquals(PlaylistHeartSave.Outcome.ALREADY_AND_SAVED, f.notices.single().first)
    }

    @Test fun `stale track playlist missing and loading requests never save`() {
        val f = Fixture(state())
        f.saver.add(PlaylistHeart.Request("other", 7))
        f.saver.add(PlaylistHeart.Request(played.id, 8))
        f.saver.add(null)
        f.player.value = f.player.value.copy(loadingTrack = true, loadingSlow = true)
        f.saver.add(PlaylistHeart.Request(played.id, 7))
        assertTrue(f.writes.isEmpty())
        assertEquals(listOf(first), f.player.value.queue.tracks)
        assertEquals(4, f.notices.size)
        assertTrue(f.notices.all { it.first == PlaylistHeartSave.Outcome.STALE })
    }

    @Test fun `a second press while saving cannot enqueue a second write`() {
        val f = Fixture(state())
        f.press()
        f.press()
        assertEquals(1, f.writes.size)
        assertEquals(PlaylistHeartSave.Outcome.SAVING, f.notices.single().first)
    }

    @Test fun `failure retains an unsaved addition and retry persists it without duplicates`() {
        val f = Fixture(state())
        f.press()
        f.complete(false)
        assertTrue(f.player.value.dirty)
        assertFalse(f.player.value.notificationPlaylistSaving)
        assertEquals(PlaylistHeartSave.Outcome.FAILED, f.notices.single().first)
        f.press()
        assertEquals(listOf(first, played), f.writes.last().second)
        assertEquals(2, f.writes.size)
        f.complete(true)
        assertEquals(PlaylistHeartSave.Outcome.ALREADY_AND_SAVED, f.notices.last().first)
    }

    @Test fun `paused playback stays paused when saving`() {
        val f = Fixture(state().copy(playing = false))
        f.press()
        f.complete(true)
        assertFalse(f.player.value.playing)
        assertEquals(12.0, f.player.value.positionSeconds, 0.0)
    }

    @Test fun `completion names the accepted destination even after navigation`() {
        val f = Fixture(state())
        f.press()
        f.player.value = f.player.value.copy(activePlaylistId = 9,
            playlists = listOf(SavedPlaylist(9, "Another")), queue = PlayQueue(listOf(first)))
        f.complete(true)
        assertEquals(7L, f.writes.single().first)
        assertEquals("My list", f.notices.single().second?.playlistName)
        assertEquals(9L, f.player.value.activePlaylistId)
        assertEquals(listOf(first), f.player.value.queue.tracks)
    }

    private val names = listOf("a", "b", "c", "d")
    private fun onPlaylist(playing: Int) = PlayerUiState(restored = true, activePlaylistId = 7,
        playlists = listOf(SavedPlaylist(7, "My list")), playing = true, positionSeconds = 12.0,
        queue = PlayQueue(names.map { TrackRef(it, it) }).startAt(playing)).let {
            it.copy(schedule = it.schedule.contextSelected(it.activePlayback, SchedulePlacement.APPEND))
        }
    private fun Fixture.change(done: (Boolean) -> Unit = {}) = saver.change(PlaylistHeart.of(player.value)!!.change, done)
    private fun Fixture.ids() = player.value.queue.tracks.map { it.id }

    @Test fun `a heart with a minus takes the tune off, saves with earlier edits, and it plays on (B78)`() {
        val f = Fixture(onPlaylist(2).copy(dirty = true))
        val heard = mutableListOf<Boolean>()
        f.change { heard += it }
        assertEquals(listOf("a", "b", "d"), f.writes.single().second.map { it.id })
        assertTrue(f.player.value.notificationPlaylistSaving)
        f.complete(true)
        assertTrue("the button says it itself (B79)", f.notices.isEmpty())
        assertEquals(listOf(true), heard)
        val now = f.player.value
        assertEquals("c", now.current!!.id)
        assertTrue(now.playing)
        assertEquals(12.0, now.positionSeconds, 0.0)
        assertFalse(PlaylistHeart.of(now)!!.member)
        assertTrue("the dock offers to add it", now.awayFromPlaylist)
        assertNull("no row on the playlist is the one playing", now.sourcePlaybackIndex)
        assertEquals("nothing to look up again", 0, f.resolutions)
    }

    @Test fun `the floating heart's failed save is still said (B79)`() {
        val f = Fixture(onPlaylist(2))
        val heard = mutableListOf<Boolean>()
        f.change { heard += it }
        f.complete(false)
        assertEquals(PlaylistHeartSave.Outcome.FAILED, f.notices.single().first)
        assertEquals(listOf(false), heard)
    }

    @Test fun `added again while it plays, it is back in its place and is the playing row (B78)`() {
        for (at in names.indices) {
            val f = Fixture(onPlaylist(at))
            f.change(); f.complete(true)
            f.change(); f.complete(true)
            assertEquals(names, f.ids())
            val now = f.player.value
            assertEquals(at, now.sourcePlaybackIndex)
            assertFalse(now.awayFromPlaylist)
            assertEquals(names.getOrNull(at + 1), now.queue.upcoming?.id)
        }
    }

    @Test fun `once another tune has played, it goes to the end like any other (B78)`() {
        val f = Fixture(onPlaylist(1))
        f.change(); f.complete(true)
        val b = TrackRef("b", "b")
        f.player.value = f.player.value.let { it.copy(schedule =
            it.schedule.enqueue(b).let { s -> (s.next(it.activePlayback) as ScheduledStep.Select).schedule }) }
        assertEquals("b", f.player.value.current!!.id)
        f.change(); f.complete(true)
        assertEquals(listOf("a", "c", "d", "b"), f.ids())
    }

    @Test fun `a tune playing from Random leaves the playlist's own place alone (B78)`() {
        val f = Fixture(onPlaylist(3).copy(playback = randomPlayback(TrackRef("b", "b"))).let {
            it.copy(schedule = it.schedule.contextSelected(it.activePlayback, SchedulePlacement.REPLACE)) })
        f.change(); f.complete(true)
        assertEquals("d", f.player.value.queue.current!!.id)
        assertEquals("b", f.player.value.current!!.id)
        f.change(); f.complete(true)
        assertEquals(names, f.ids())
        assertEquals("d", f.player.value.queue.current!!.id)
    }

    @Test fun `a minus for a tune no longer on the playlist changes nothing and says so (B78)`() {
        val f = Fixture(state())
        val heard = mutableListOf<Boolean>()
        f.saver.change(PlaylistHeart.Change(PlaylistHeart.of(f.player.value)!!.request, remove = true)) { heard += it }
        assertTrue(f.writes.isEmpty())
        assertEquals(listOf(false), heard)
        assertEquals(PlaylistHeartSave.Outcome.STALE, f.notices.single().first)
    }

    @Test fun `the notification's heart still never removes (Q16, B78)`() {
        val f = Fixture(onPlaylist(1))
        f.press(); f.complete(true)
        assertEquals(names, f.ids())
        assertEquals(PlaylistHeartSave.Outcome.ALREADY_AND_SAVED, f.notices.single().first)
    }
}
