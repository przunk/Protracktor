// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.data.CatalogueSummary
import com.przunk.protracktor.net.Catalogue

/** Exact index keys, not normalised display labels or transient row IDs. */
data class SavedPlaceKey(val catalogueId: String, val format: String, val author: String)

data class SavedPlace(val key: SavedPlaceKey, val catalogueName: String, val savedAt: Long)

enum class SavedPlaceAvailability { AVAILABLE, INDEX_MISSING, GROUP_MISSING, CATALOGUE_UNAVAILABLE }

/**
 * @param opensAs the group the place opens today. The place's own, except an AMP author's saved under
 *   the folder name that B70 replaced with composers (C147); the saved row keeps its own key.
 */
data class SavedPlaceRow(
    val place: SavedPlace,
    val availability: SavedPlaceAvailability,
    val opensAs: SavedPlaceKey = place.key,
) {
    /** Whether this bookmark is the one shown on the page of [key]. */
    fun marks(key: SavedPlaceKey) = place.key == key || opensAs == key
}

data class SavedPlacesState(
    val rows: List<SavedPlaceRow> = emptyList(),
    val loading: Boolean = true,
    val failed: Boolean = false,
    val writing: Boolean = false,
    val opening: SavedPlaceKey? = null,
) {
    fun contains(key: SavedPlaceKey) = rows.any { it.marks(key) }
}

sealed interface SavedPlaceDestination {
    data class Found(
        val summary: CatalogueSummary,
        val tracks: List<TrackRef>,
        /** The group these tunes are in, which Browse opens: see [SavedPlaceRow.opensAs]. */
        val opensAs: SavedPlaceKey,
    ) : SavedPlaceDestination
    data class Unavailable(val reason: SavedPlaceAvailability) : SavedPlaceDestination
}

fun BrowseState.saveablePlace(): SavedPlaceKey? {
    if (domain != BrowseDomain.ONLINE) return null
    val source = openCatalogue ?: return null
    if (Catalogue.byId(source.id)?.isOnlineOnly != false) return null
    return SavedPlaceKey(source.id, openFormat ?: return null, openAuthor ?: return null)
}
