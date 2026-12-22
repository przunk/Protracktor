// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

/**
 * A tune as fully as anything has said it (C154): the row being written, filled from what opening the
 * file taught before.
 *
 * **Why.** A playlist row is one shared row per tune, and every write of a playlist rewrote it with
 * what that write happened to hold. A tune played, its title and author learned, and then added once
 * more from Search or Random came back with the file name and no author, in every playlist holding
 * it, until it was played again. What was learned now stays: a row's title gives way only to a real
 * title, its author only by [Credits.kept]'s rule.
 */
internal object KnownTracks {

    /**
     * [incoming], with the title, author, length and count of tunes [known] holds -- the earlier records of the same tune, the
     * best first. A title that is only the file name says nothing and gives way; so does an author
     * that names nobody, or is only Browse's folder ([Credits.learnedOf]).
     */
    fun merge(incoming: TrackRef, known: List<TrackRef>): TrackRef {
        if (known.isEmpty()) return incoming
        val file = incoming.fileNameOrTitle
        val title = known.map { it.title.trim() }.firstOrNull { it.isNotEmpty() && it != file } ?: incoming.title
        val author = Credits.kept(incoming, known.firstNotNullOfOrNull { Credits.learnedOf(incoming, it.author) })
        // A length the row brings was learnt this session, so it is the freshest; otherwise the first
        // record that has one (B77). No list ever offers a wrong length, only none.
        val length = incoming.lengthMs.takeIf { it > 0 } ?: known.firstOrNull { it.lengthMs > 0 }?.lengthMs ?: 0
        val subsongs = incoming.subsongs.takeIf { it > 1 } ?: known.firstOrNull { it.subsongs > 1 }?.subsongs ?: incoming.subsongs
        val merged = incoming.copy(title = title, author = author, fileName = file, lengthMs = length, subsongs = subsongs)
        return if (merged.title == incoming.title && merged.author == incoming.author && merged.lengthMs == incoming.lengthMs &&
            merged.subsongs == incoming.subsongs) incoming else merged
    }
}
