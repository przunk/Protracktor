// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

/** The scope an archive's row opened Search with, and the one chosen before it, to go back to. */
data class SearchFromCatalogue(val opened: SearchScope, val before: SearchScope)

/**
 * What a search covers, as one value.
 *
 * Three independent switches — local, online, and a set of catalogues — leave **the scope
 * nowhere**: you work it out by reading five chips, and "online and by platform at once" has no
 * defined meaning, because nothing has to state it.
 *
 * One value, shown in the search field's own label. That is what makes the rest simple: there is no
 * conjunction to resolve, an empty selection can safely mean "all of these" because the label says
 * so out loud, and back has something singular to undo (`docs/WISHLIST.md` B23).
 */
sealed interface SearchScope {

    /** Everything: the scanned library and every indexed catalogue, whatever platform. */
    data object Everywhere : SearchScope

    /** Only folders the user granted. */
    data object Local : SearchScope

    /** Online only. An empty set means every indexed catalogue, which is what tapping the tile does. */
    data class Online(val catalogueIds: Set<String> = emptySet()) : SearchScope

    /**
     * The online catalogues, narrowed to machines. An empty set means every platform.
     *
     * **Online only, since 2026-11-07.** It used to reach local folders and playlists too, on the
     * argument that "Amiga music" is a statement about the music. In use it read as a second
     * Everywhere beside a row of three sources: "przunk" found 7 tunes under Online and 27 under By
     * platform, the 20 more being the user's own files. Searching one's own music by platform is
     * the cost of this; Local has no platform filter.
     */
    data class ByPlatform(val platformIds: Set<String> = emptySet()) : SearchScope

    val searchesLocal: Boolean
        get() = this is Everywhere || this is Local

    val searchesOnline: Boolean
        get() = this is Everywhere || this is Online || this is ByPlatform

    companion object {
        /**
         * How many names the label spells out before it starts counting.
         *
         * Two. "Online: Modland, Aminet, ASMA, The Mod Archive" does not fit a field label on a
         * phone, and a label that truncates mid-word says less than one that says `+2`.
         */
        const val MAX_NAMES = 2

        /** The names a label shows, and how many it had to leave out. */
        data class Parts(val shown: List<String>, val hidden: Int)

        fun parts(names: List<String>): Parts =
            Parts(names.take(MAX_NAMES), (names.size - MAX_NAMES).coerceAtLeast(0))
    }
}
