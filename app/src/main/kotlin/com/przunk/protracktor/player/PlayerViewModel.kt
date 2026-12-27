// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import com.przunk.protracktor.data.CatalogueSummary
import com.przunk.protracktor.data.GrantedFolder
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The screen's view of playback.
 *
 * Holds nothing. [PlaybackController] owns the player, because the service needs the same one and a
 * ViewModel does not outlive its screen. This forwards, and starts the service on anything that
 * makes noise so playback is already in the foreground before the app leaves it.
 */
class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val controller = PlaybackController.get(application)

    val state: StateFlow<PlayerUiState> get() = controller.state
    val browse: StateFlow<BrowseState> get() = controller.browse
    val recentSearches: StateFlow<List<String>> get() = controller.recentSearches

    /** One-shot "scroll the playlist here" events. */
    val reveal: SharedFlow<Int> get() = controller.reveal
    val showBrowse: SharedFlow<Unit> get() = controller.showBrowse
    val share: SharedFlow<Intent> get() = controller.share

    fun addFolder(treeUri: Uri) = controller.addFolder(treeUri)
    fun addFiles(uris: List<Uri>) = controller.addFiles(uris)
    fun removeTrack(index: Int) = controller.removeTrack(index)

    fun removeTracks(indices: List<Int>) = controller.removeTracks(indices)
    fun moveTrack(from: Int, to: Int) = controller.moveTrack(from, to)
    fun dismissMessage(messageId: Long) = controller.dismissMessage(messageId)
    fun undoRemoval() = controller.undoRemoval()
    fun savePlaylist() = controller.savePlaylist()
    fun discardChanges() = controller.discardChanges()
    fun seekTo(seconds: Double) = controller.seekTo(seconds)
    fun toggleShuffle() = controller.toggleShuffle()
    fun cycleRepeat() = controller.cycleRepeat()

    fun createPlaylist(name: String) = controller.createPlaylist(name)
    fun renamePlaylist(id: Long, name: String) = controller.renamePlaylist(id, name)
    fun deletePlaylist(id: Long) = controller.deletePlaylist(id)
    fun switchToPlaylist(id: Long) = controller.switchToPlaylist(id)

    fun refreshFolders() = controller.refreshFolders()
    fun rememberFolder(treeUri: Uri) = controller.rememberFolder(treeUri)
    fun forgetFolder(uri: String) = controller.forgetFolder(uri)
    fun openFolder(folder: GrantedFolder) = controller.openFolder(folder)
    fun openSubfolder(path: String) = controller.openSubfolder(path)
    fun closeFolder() = controller.closeFolder()
    fun openDomain(domain: BrowseDomain) = controller.openDomain(domain)
    val savedPlacesState get() = controller.savedPlacesState
    fun saveCurrentPlace() = controller.saveCurrentPlace()
    fun removeSavedPlace(key: SavedPlaceKey) = controller.removeSavedPlace(key)
    fun openSavedPlace(key: SavedPlaceKey) = controller.openSavedPlace(key)
    fun refreshSavedPlaces() = controller.refreshSavedPlaces()
    fun browseBack(): Boolean = controller.browseBack()
    fun indexCatalogue(id: String) = controller.indexCatalogue(id)


    /** The catalogues, the song lengths and the metadata, in one press (`docs/BACKLOG.md` A46). */
    fun downloadEverything() = controller.downloadEverything()

    /** Only the boxes that were ticked. `DownloadPlan` decides what each one comes to. */
    fun downloadSelected(ids: Set<String>) = controller.downloadSelected(ids)

    /** Stops a run. What already landed stays. */
    fun cancelDownloads() = controller.cancelDownloads()
    fun sendQueueToBrowser() = controller.sendQueueToBrowser()
    fun pairWith(endpoint: String) = controller.pairWith(endpoint)
    fun forgetPairing() = controller.forgetPairing()
    fun sendQueueAsLink() = controller.sendQueueAsLink()
    fun rescan() = controller.rescan()
    val scan get() = controller.scan

    /**
     * A Protracktor link. Starts the service first, as every entry that can make sound does: this
     * can arrive on a cold start, with nothing playing (RV-B005).
     */
    fun openLink(url: String) {
        ensureServiceRunning()
        controller.openLink(url)
    }

    fun confirmLink() {
        ensureServiceRunning()
        controller.confirmLink()
    }

    fun cancelLink() = controller.cancelLink()

    fun playExternal(uri: android.net.Uri, name: String? = null) {
        ensureServiceRunning()
        controller.playExternal(uri, name)
    }

    // Giving disk back, one copy at a time (`docs/ARCHITECTURE.md` §19).
    fun clearFetchedCache() = controller.clearFetchedCache()
    fun downloadSongMetadata() = controller.downloadSongMetadata()
    fun downloadFavourites() = controller.downloadFavourites()
    fun deleteSongMetadata() = controller.deleteSongMetadata()
    fun downloadReplayRoutines() = controller.downloadReplayRoutines()
    fun deleteReplayRoutines() = controller.deleteReplayRoutines()
    fun deleteCatalogueIndex(catalogueId: String) = controller.deleteCatalogueIndex(catalogueId)

    // The sc68 replay routines the app does not ship (`docs/LICENSES.md`).
    /** Re-reads what is stored. Settings shows those numbers and can be opened without Browse. */
    fun refreshCatalogues() = controller.refreshCatalogues()

    internal suspend fun randomFilterAvailability() = controller.randomFilterAvailability()


    /** Can start the sound of a paused tune (RV-B002), so it starts the service first (RV-B005). */
    fun selectSubsong(index: Int) {
        ensureServiceRunning()
        controller.selectSubsong(index)
    }

    fun toggleAllSubsongs() = controller.toggleAllSubsongs()
    fun setFallbackLength(seconds: Int) = controller.setFallbackLength(seconds)
    fun setCacheAhead(mode: CacheAhead) = controller.setCacheAhead(mode)
    fun setStereoMix(mode: StereoMix) = controller.setStereoMix(mode)
    fun setBalance(value: Int) = controller.setBalance(value)
    fun setTrackVolume(volume: TrackVolume) = controller.setTrackVolume(volume)
    fun setFloatingControlsEnabled(enabled: Boolean) = controller.setFloatingControlsEnabled(enabled)
    fun setShareAudioMinutes(minutes: Int) = controller.setShareAudioMinutes(minutes)
    fun setWebPlayer(base: String) = controller.setWebPlayer(base)

    fun exportPlaylist(id: Long) = controller.exportPlaylist(id)

    fun importPlaylist(uri: Uri) = controller.importPlaylist(uri)

    fun clearHistory() = controller.clearHistory()
    fun showHistoryPage(page: Int) = controller.showHistoryPage(page)
    fun setHistoryQuery(query: String) = controller.setHistoryQuery(query)

    fun scanFolder(folder: GrantedFolder) = controller.scanFolder(folder)
    fun stopScan() = controller.stopScan()

    fun showNeighboursOf(track: TrackRef) = controller.showNeighboursOf(track)
    /** From a list in Browse, whose Back comes back to that list (`BrowseNavigation.searchToReturnTo`). */
    fun showNeighboursFromBrowse(track: TrackRef) = controller.showNeighboursOf(track, fromBrowse = true)

    fun shareFile(track: TrackRef) = controller.shareFile(track)
    fun useForAlarms(track: TrackRef) = controller.useForAlarms(track)
    fun shareAsAudio(track: TrackRef) = controller.shareAsAudio(track)

    fun shareLink(track: TrackRef) = controller.shareLink(track)
    fun shareFiles(tracks: List<TrackRef>) = controller.shareFiles(tracks)
    fun shareLinks(tracks: List<TrackRef>) = controller.shareLinks(tracks)
    fun sendToWeb(tracks: List<TrackRef>) = controller.sendToWeb(tracks)
    fun resumeSearch() {
        // The same reason: a results tune left waiting paused is still what the notification plays.
        ensureServiceRunning()
        controller.resumeSearch()
    }
    fun openCatalogue(summary: CatalogueSummary) = controller.openCatalogue(summary)
    suspend fun searchBelow(level: String, query: String) = controller.searchBelow(level, query)
    fun playFound(found: List<TrackRef>, index: Int, query: String) {
        ensureServiceRunning()
        controller.playFound(found, index, query)
    }
    fun openGroup(name: String) {
        // One handler for both levels: the format list and the author list look identical and the
        // state already knows which one is showing.
        if (controller.browse.value.openFormat == null) controller.openFormat(name)
        else controller.openAuthor(name)
    }
    // **Every door into playback opens the service first** (`docs/STATUS.md` C43). Music started
    // from Random or from a Browse list otherwise runs with no foreground service and therefore no
    // notification, and the system takes the process as soon as the app is left.
    fun playRandom() {
        ensureServiceRunning()
        controller.playRandom()
    }

    fun openRandom() {
        ensureServiceRunning()
        controller.openRandom()
    }

    fun playRandomAt(index: Int) {
        ensureServiceRunning()
        controller.playRandomAt(index)
    }
    fun removeRandomAt(index: Int) = controller.removeRandomAt(index)

    fun enqueueTrack(track: TrackRef, fromHistory: Boolean = false, list: QueueSource? = null) =
        controller.enqueueTrack(track, fromHistory, list)
    fun clearQueue() = controller.clearQueue()
    fun removePendingRequest(id: Long) = controller.removePendingRequest(id)
    fun movePendingRequest(id: Long, targetId: Long) = controller.movePendingRequest(id, targetId)
    fun removeContextEntry(id: Long, generation: Long) = controller.removeContextEntry(id, generation)
    fun playPendingRequest(id: Long) {
        ensureServiceRunning()
        controller.playPendingRequest(id)
    }
    fun keepTransient() = controller.keepTransient()
    fun returnToPlaylist() = controller.returnToPlaylist()
    fun returnToSession(): Boolean = controller.returnToSession()
    fun openQueueSource(source: QueueSource, edits: SourcePlaylistEdits = SourcePlaylistEdits.KEEP,
        onOpened: (QueueSourceView) -> Unit) = controller.openQueueSource(source, edits, onOpened)
    fun playFromResults(results: List<TrackRef>, index: Int) {
        ensureServiceRunning()
        controller.playFromResults(results, index)
    }
    fun setQuery(query: String) = controller.setQuery(query)
    fun setSearchScope(scope: SearchScope) = controller.setSearchScope(scope)
    fun searchCatalogue(id: String) = controller.searchCatalogue(id)
    fun setRandomScope(scope: RandomScope) = controller.setRandomScope(scope)

    fun setRandomUnheard(on: Boolean) = controller.setRandomUnheard(on)
    fun toggleSearchPlatform(id: String) = controller.toggleSearchPlatform(id)
    fun toggleSearchCatalogue(id: String) = controller.toggleSearchCatalogue(id)
    fun runSearch() = controller.runSearch()
    fun searchFor(query: String) = controller.searchFor(query)
    fun addToPlaylist(tracks: List<TrackRef>) = controller.addToPlaylist(tracks)
    fun addToPlaylist(targetPlaylistId: Long, tracks: List<TrackRef>) =
        controller.addToPlaylist(targetPlaylistId, tracks)
    fun createPlaylistAndAdd(name: String, tracks: List<TrackRef>) =
        controller.createPlaylistAndAdd(name, tracks)

    fun playContextEntry(id: Long, generation: Long) {
        ensureServiceRunning()
        controller.playContextEntry(id, generation)
    }

    fun playAt(index: Int) {
        ensureServiceRunning()
        controller.playAt(index)
    }

    fun togglePlayPause() {
        ensureServiceRunning()
        controller.togglePlayPause()
    }

    fun nextFile() {
        ensureServiceRunning()
        controller.nextFile()
    }

    fun previousFile() {
        ensureServiceRunning()
        controller.previousFile()
    }

    fun next() {
        ensureServiceRunning()
        controller.next()
    }

    fun previous() {
        ensureServiceRunning()
        controller.previous()
    }

    /**
     * Starts the service before playback rather than after.
     *
     * **Called by every entry point that can make a sound.** A tune playing without it has no
     * notification, no transport on the lock screen, and nothing telling the system this process is
     * doing something — so the process goes when the app leaves the screen (`docs/STATUS.md` C43).
     *
     * Android only allows a foreground service to be started while the app is itself in the
     * foreground. Waiting until the user leaves would be waiting until it is no longer permitted.
     */
    private fun ensureServiceRunning() {
        val application = getApplication<Application>()
        application.startService(Intent(application, PlaybackService::class.java))
    }
}
