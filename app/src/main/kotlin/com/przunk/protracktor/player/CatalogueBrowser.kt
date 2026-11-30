// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.data.CatalogueGroup
import com.przunk.protracktor.data.CatalogueSummary
import com.przunk.protracktor.data.CatalogueTrack
import com.przunk.protracktor.net.Catalogue
import com.przunk.protracktor.net.Amp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reads catalogue views in the existing scope; navigation and playback remain caller-owned. */
internal class CatalogueBrowser(
    private val scope: CoroutineScope,
    private val indexes: Indexes,
    private val files: Files,
    private val state: CatalogueBrowseState,
    private val backends: () -> String,
) {
    interface Indexes {
        suspend fun hasSongLengths(): Boolean
        suspend fun hasTrackMetadata(): Boolean
        suspend fun hasSongDbLengths(): Boolean
        suspend fun summaries(): List<CatalogueSummary>
        suspend fun songLengthCount(): Int
        suspend fun trackMetadataCount(): Int
        suspend fun songDbLengthCount(): Int
        suspend fun playableFavourites(): Int
        suspend fun listedFavourites(): Int
        suspend fun platformCounts(): Map<String, Int>
        suspend fun formats(catalogueId: String): List<CatalogueGroup>
        suspend fun authors(catalogueId: String, format: String): List<CatalogueGroup>
        suspend fun tracks(catalogueId: String, format: String, author: String): List<CatalogueTrack>
        suspend fun hasGroup(catalogueId: String, format: String, author: String): Boolean
        suspend fun authorsOfAmpFolders(format: String, folders: Set<String>): Map<String, String>
    }

    interface Files {
        fun replayCount(): Int
        fun replayBytes(): Long
        fun playersPresent(): Boolean
        fun playerCount(): Int
        fun playerBytes(): Long
        fun pairedBrowser(): Boolean
        fun cacheBytes(): Long
        fun permanentBytes(): Long
        fun archiveBytes(catalogueId: String): Long
        fun databaseBytes(): Long
    }

    /**
     * Also drops the platform counts, so the next screen that needs them recounts.
     *
     * Every path that changes what is indexed ends here — indexing a catalogue, deleting one, and
     * the storage screen's clearing. The counts are derived from exactly that, so surviving one of
     * these would leave a chip disabled after the index that would have lit it, for the rest of the
     * session.
     */
    fun refreshCatalogues() {
        scope.launch {
            val epoch = Amp.access.revision
            // **What is here, before how much** (C75). Five yes-or-no questions that stop at the
            // first row or the first file, published at once; the counts below walk hundreds of
            // thousands of rows and queue behind the platform counts, and the ticks waited seconds
            // for them.
            val held = HeldSets(
                songLengths = indexes.hasSongLengths(),
                trackMetadata = indexes.hasTrackMetadata(),
                songDbLengths = indexes.hasSongDbLengths(),
                replays = withContext(Dispatchers.IO) { files.replayCount() > 0 },
                players = withContext(Dispatchers.IO) { files.playersPresent() },
            )
            state.showHeld(held)

            // Recounted rather than kept: this runs whenever what is indexed has changed, and the
            // platform counts are derived from exactly that.
            refreshPlatformCounts()
            val summaries = indexes.summaries()
            val lengths = indexes.songLengthCount()
            val metadataRows = indexes.trackMetadataCount()
            val lengthRows = indexes.songDbLengthCount()
            // Counted here, with the index, and not where it is downloaded: it is a fact about the
            // list *and* the Modland index together, so indexing Modland changes it as surely as
            // downloading the list does.
            val favouriteRows = indexes.playableFavourites()
            val favouriteRowsListed = indexes.listedFavourites()
            val paired = files.pairedBrowser()
            val storage = withContext(Dispatchers.IO) {
                files.cacheBytes() to files.permanentBytes()
            }
            val archives = withContext(Dispatchers.IO) {
                Catalogue.all.associate { it.id to files.archiveBytes(it.id) }
                    .filterValues { it > 0 }
            }
            // Measured as a file, because that is the only honest measurement available. Only an
            // archive catalogue is a file of its own; Modland's index is rows in this database,
            // sharing its pages, its indexes and its free list with the playlists and the history.
            // Splitting that number between catalogues would be a guess presented as a size.
            val database = withContext(Dispatchers.IO) {
                files.databaseBytes()
            }
            val replays = withContext(Dispatchers.IO) {
                files.replayCount() to files.replayBytes()
            }
            val players = withContext(Dispatchers.IO) {
                files.playerCount() to files.playerBytes()
            }
            if (epoch != Amp.access.revision) return@launch
            state.showOverview(
                CatalogueOverview(
                    summaries, lengths, metadataRows, lengthRows, favouriteRows, favouriteRowsListed,
                    paired, storage, archives, database, replays, players,
                ),
                backends,
            )
        }
    }

    /** Query the stores; navigation snapshots must not decide whether filters exist. */
    suspend fun randomFilterAvailability() = RandomFilterAvailability(
        platformCounts = indexes.platformCounts(),
        favouriteCount = indexes.playableFavourites(),
        favouritesListed = indexes.listedFavourites(),
    )

    /** Counts the platform chips from the catalogue index, which is what makes a dead chip honest. */
    fun refreshPlatformCounts() {
        scope.launch {
            val epoch = Amp.access.revision
            // Counted by the column each row carries (C89), so ASMA counts towards Atari 8-bit.
            val byPlatform = indexes.platformCounts()
            if (epoch != Amp.access.revision) return@launch
            state.showPlatforms(byPlatform)
        }
    }

    /** Recounts the favourites. Cheap: two `COUNT`s over about a thousand rows. */
    fun refreshFavouriteCount() {
        scope.launch {
            val playable = indexes.playableFavourites()
            val listed = indexes.listedFavourites()
            state.showFavourites(playable, listed)
        }
    }

    fun openCatalogue(summary: CatalogueSummary) {
        val owner = state.openingCatalogue(summary)
        scope.launch {
            val formats = indexes.formats(summary.id)
            state.showGroups(owner, formats)
        }
    }

    fun openFormat(format: String) {
        val catalogueId = state.catalogueId ?: return
        val owner = state.openingFormat(format)
        scope.launch {
            val authors = indexes.authors(catalogueId, format)
            state.showGroups(owner, authors)
        }
    }

    fun openAuthor(author: String) {
        val (catalogueId, format) = state.authorLocation() ?: return
        val owner = state.openingAuthor(author)
        scope.launch {
            val found = indexes.tracks(catalogueId, format, author).map(CatalogueTracks::referenceOf)
            state.showTracks(owner, found)
        }
    }

    suspend fun savedPlaceRows(places: List<SavedPlace>): List<SavedPlaceRow> {
        val summaries = indexes.summaries().associateBy { it.id }
        val unavailable = places.associate { it.key to unavailableSource(summaries[it.key.catalogueId]) }
        val groups = groupsToday(places.map { it.key }.filter { unavailable.getValue(it) == null })
        return places.map { place ->
            val group = groups[place.key]
            val status = unavailable.getValue(place.key)
                ?: if (group != null) SavedPlaceAvailability.AVAILABLE else SavedPlaceAvailability.GROUP_MISSING
            SavedPlaceRow(place, status, group ?: place.key)
        }
    }

    /**
     * **The group each saved place opens today**; absent when there is none. Its own group while that
     * exists. An AMP place whose group is gone was saved when AMP's folders were the authors (C147):
     * it opens the author most of that folder's modules go under. The one rule for the list's state
     * and for opening, so a row cannot promise what opening then refuses.
     */
    private suspend fun groupsToday(keys: List<SavedPlaceKey>): Map<SavedPlaceKey, SavedPlaceKey> {
        val today = HashMap<SavedPlaceKey, SavedPlaceKey>()
        val gone = keys.filterNot { key ->
            indexes.hasGroup(key.catalogueId, key.format, key.author).also { if (it) today[key] = key }
        }
        gone.filter { it.catalogueId == Amp.id }.groupBy { it.format }.forEach { (format, inFormat) ->
            val authors = indexes.authorsOfAmpFolders(format, inFormat.mapTo(HashSet()) { it.author })
            inFormat.forEach { key -> authors[key.author]?.let { today[key] = key.copy(author = it) } }
        }
        return today
    }

    suspend fun resolveSavedPlace(key: SavedPlaceKey): SavedPlaceDestination {
        val summary = indexes.summaries().firstOrNull { it.id == key.catalogueId }
        unavailableSource(summary)?.let { return SavedPlaceDestination.Unavailable(it) }
        val group = groupsToday(listOf(key))[key]
            ?: return SavedPlaceDestination.Unavailable(SavedPlaceAvailability.GROUP_MISSING)
        val tracks = indexes.tracks(group.catalogueId, group.format, group.author).map(CatalogueTracks::referenceOf)
        return if (tracks.isEmpty()) SavedPlaceDestination.Unavailable(SavedPlaceAvailability.GROUP_MISSING)
        else SavedPlaceDestination.Found(requireNotNull(summary), tracks, group)
    }

    fun showSavedPlace(key: SavedPlaceKey, destination: SavedPlaceDestination.Found) =
        state.showSavedPlace(key, destination)

    private fun unavailableSource(summary: CatalogueSummary?): SavedPlaceAvailability? = when {
        summary == null || summary.isOnlineOnly -> SavedPlaceAvailability.CATALOGUE_UNAVAILABLE
        summary.requiresIndex -> SavedPlaceAvailability.INDEX_MISSING
        else -> null
    }
}
