// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.przunk.protracktor.data.CatalogueStore
import com.przunk.protracktor.data.FavouriteStore
import com.przunk.protracktor.data.SongDbLengthStore
import com.przunk.protracktor.data.SongLengthStore
import com.przunk.protracktor.data.SongLengths
import com.przunk.protracktor.data.TrackMetadataStore
import com.przunk.protracktor.engine.NativeEngine
import com.przunk.protracktor.net.AtomicFileWrite
import com.przunk.protracktor.net.Catalogue
import com.przunk.protracktor.net.CatalogueEntry
import com.przunk.protracktor.net.RemoteFiles

/** Uses the controller's existing cache/stores; construction performs no reads or native calls. */
internal class StoreDownloadSources(
    private val remoteFiles: RemoteFiles,
    private val catalogues: CatalogueStore,
    private val songLengths: SongLengthStore,
    private val trackMetadata: TrackMetadataStore,
    private val songDbLengths: SongDbLengthStore,
    private val favourites: FavouriteStore,
) : LibraryDownloads.Sources {
    override suspend fun fetchIndex(url: String) = remoteFiles.fetchIndex(url)
    override suspend fun storeArchive(id: String, bytes: ByteArray) = remoteFiles.storeArchive(id, bytes)
    override suspend fun replaceIndex(catalogue: Catalogue, entries: List<CatalogueEntry>): Int {
        // AMP's numbers first: an index whose files cannot be reached would only list failures.
        if (catalogue == com.przunk.protracktor.net.Amp && (
            !remoteFiles.ampModuleIds.write(entries.mapNotNull { e -> e.remoteId?.let { e.path to it } }) ||
                !remoteFiles.ampVblank.write(entries.filter { it.vblank }.map { it.path }))) return 0
        return catalogues.replaceIndex(catalogue, entries, NativeEngine.backendsFingerprint())
    }

    override suspend fun replaceIndexFrom(catalogue: Catalogue, bytes: ByteArray) =
        try {
            catalogues.replaceIndexFrom(catalogue, NativeEngine.backendsFingerprint()) { sink ->
                if (catalogue != com.przunk.protracktor.net.Amp) {
                    catalogue.parseIndexInto(bytes, sink)
                } else {
                    // AMP's numbers ride along: a path and a number per module, far less than the
                    // entries, written once every row is in -- inside the same transaction, so a
                    // table that cannot be written leaves the old index (an index whose files
                    // cannot be reached would only list failures).
                    val ids = ArrayList<Pair<String, Long>>()
                    val vblank = ArrayList<String>()
                    catalogue.parseIndexInto(bytes) { entry ->
                        entry.remoteId?.let { ids += entry.path to it }
                        if (entry.vblank) vblank += entry.path
                        sink(entry)
                    }
                    if (ids.isNotEmpty() && !remoteFiles.ampModuleIds.write(ids)) error("AMP's module numbers could not be written")
                    // Its timings with it (B70): an empty list is written too, so a module AMP
                    // stops marking is played with CIA again.
                    if (ids.isNotEmpty() && !remoteFiles.ampVblank.write(vblank)) error("AMP's replay timings could not be written")
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null // a body that does not parse: rolled back, nothing replaced
        }

    override suspend fun replaceSongLengths(entries: List<SongLengths.Entry>) {
        songLengths.replaceAll(entries)
    }
    override suspend fun replaceTrackMetadata(bytes: ByteArray) = trackMetadata.replaceAllFrom(bytes)
    override suspend fun replaceSongDbLengths(bytes: ByteArray) = songDbLengths.replaceAllFrom(bytes)
    override suspend fun replaceFavourites(bytes: ByteArray) = favourites.replaceAllFrom(bytes)
    override suspend fun playableFavourites() = favourites.playableCount()
    override suspend fun storedIndexSum(id: String): String? = withContext(Dispatchers.IO) {
        remoteFiles.indexSumFile(id).takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
    }
    override suspend fun rememberIndexSum(id: String, sum: String) {
        withContext(Dispatchers.IO) { AtomicFileWrite.write(remoteFiles.indexSumFile(id), sum.toByteArray()) }
    }
    override suspend fun indexCurrent(id: String): Boolean =
        catalogues.summaries().firstOrNull { it.id == id }
            ?.let { it.indexed && !it.isStale(NativeEngine.backendsFingerprint()) } ?: false
}
