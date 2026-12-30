// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.net.Catalogue
import com.przunk.protracktor.net.Amp
import com.przunk.protracktor.net.UnExoticA

/**
 * How to tell whether a catalogue tune is on this phone -- the question behind the phone-with-a-tick
 * on a Browse row (asked for by the owner, 2026-09-24, for every tune the phone holds).
 *
 * Each archive keeps its tunes differently, so each is asked its own way: a file fetched on its own
 * is in the cache by its address; ASMA's are all in the archive downloaded whole; UnExoticA's sit in
 * their game's `.lha`, cached by that archive's address once any tune of the game has played.
 *
 * **A file of the phone's own library is marked too** (the owner, 2026-09-25, overruling the first
 * version, which left them out as saying nothing): the mark means "plays without the network", and in
 * a search that mixes the phone's files with the archives' that is exactly what tells them apart. No
 * Android here, so the rule is a JVM test.
 */
object OnPhone {

    sealed interface Check {
        /** On the phone when the fetched-file cache holds [url]. */
        data class Cached(val url: String) : Check
        /** On the phone when the catalogue [catalogueId], downloaded as one archive, is here. */
        data class Archive(val catalogueId: String) : Check
        /** A file of the phone's own library: on the phone by definition. */
        data object Local : Check
        /** Nothing this app fetches or keeps. */
        data object Never : Check
    }

    /** [ampModuleId] gives AMP's current number for a path: its files are cached under `/module/<id>` (C134). */
    fun checkFor(id: String, ampModuleId: (String) -> Long? = { null }): Check {
        if (id.startsWith("amp://")) {
            return Amp.pathFrom(id)?.let(ampModuleId)?.let(Amp::downloadUrl)
                ?.takeIf { Amp.access.enabled }?.let { Check.Cached(it) } ?: Check.Never
        }
        UnExoticA.pathFrom(id)?.let { path ->
            return UnExoticA.archiveUrlFor(path)?.let { Check.Cached(it) } ?: Check.Never
        }
        Catalogue.all.firstOrNull { it.isArchive && id.startsWith("${it.id}://") }?.let { return Check.Archive(it.id) }
        if (id.startsWith("http://") || id.startsWith("https://")) return Check.Cached(id)
        if (id.startsWith("content://") || id.startsWith("file://")) return Check.Local
        return Check.Never
    }
}
