// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.data.SongDbMetadata
import com.przunk.protracktor.net.ArchiveCredit
import com.przunk.protracktor.net.Catalogue

/**
 * Who a tune is by: **one rule for every place that names an author** (B76) -- the line under the
 * title and the mini player, the queue, the playlist and Random, History, the information sheet,
 * a shared recording's file name, an exported playlist.
 *
 * The first of these that names somebody:
 *
 * 1. **The archive's credit** ([ArchiveCredit]): Modland's author folder, AMP's composers, UnExoticA's
 *    game and composer. HVSC, SNDH and ASMA keep their credit in each file's header, so there the
 *    file's own author is the archive's.
 * 2. **songdb's credit**, looked up by the file's hash once it is opened.
 * 3. **The file's own author field.**
 * 4. For a file of one's own, the **folder** it is in.
 *
 * Why in this order. Before this, the file's field replaced the archive's folder the moment a tune was
 * opened, and a ProTracker 3 module's author field is free text: Modland's `Spectrum/Pro Tracker 3/
 * Macros/exp-2.pt3` then read "I PREFERE TO BE AT SHADOW". The folders and songdb are sorted by people;
 * the field holds whatever the musician typed, a greeting included. The file's text is not lost: the
 * information table shows it as the artist whenever it names somebody else.
 */
internal object Credits {

    /**
     * Whether [name] names somebody. Archives write "nobody" in many ways: Modland's `_unknown` and
     * the older `- unknown`, SNDH's `Unknown_Composer`, a tracker's `-` or `?`.
     */
    fun known(name: String): Boolean = fold(name) !in NOBODY

    /** The author to show for [track], by the rule above, or blank when nothing names one. */
    fun author(track: TrackRef): String {
        val catalogue = Catalogue.owning(track.id)
            ?: return named(track, track.author) ?: track.subtitle.substringAfterLast('/').substringAfterLast(" \u00b7 ")
        val path = catalogue.pathFrom(track.id).orEmpty()
        val learned = learnedOf(track, track.author)
        return when (val credit = catalogue.creditFor(path)) {
            is ArchiveCredit.Filed -> filed(credit).ifEmpty { learned.orEmpty() }
            // Until the file is opened, the folder is all there is.
            is ArchiveCredit.InFile -> learned ?: credit.folder?.let { named(track, it) }.orEmpty()
            ArchiveCredit.InRow -> learned.orEmpty()
        }
    }

    /**
     * What opening a file teaches about who wrote it: songdb's credit, then the file's own -- the
     * file's first where the archive keeps its credit there. Null when neither names anybody.
     * [id] is null for a file being indexed, which belongs to no archive.
     */
    fun learned(id: String?, described: Map<String, String>, found: SongDbMetadata.Entry?): String? {
        // Backends disagree on which key carries it, so both are asked.
        val file = listOfNotNull(described["artist"], described["composer"]).map(String::trim).firstOrNull(::known)
        val songdb = found?.author?.trim()?.takeIf(::known)
        val catalogue = id?.let(Catalogue::owning)
        val inFile = catalogue?.creditFor(catalogue.pathFrom(id).orEmpty()) is ArchiveCredit.InFile
        return if (inFile) file ?: songdb else songdb ?: file
    }

    /**
     * The author a row keeps once its file has been opened. An archive that has credited somebody keeps
     * its credit: nothing learned replaces it. Otherwise what was learned, if anything was.
     */
    fun adopted(ref: TrackRef, described: Map<String, String>, found: SongDbMetadata.Entry?): String =
        kept(ref, learned(ref.id, described, found))

    /**
     * The author [ref] keeps against one [learned] when a file was opened, now or earlier (C154): the
     * archive's credit stays, otherwise what was learned, and with nothing learned the row's own.
     */
    fun kept(ref: TrackRef, learned: String?): String {
        if (learned == null) return ref.author
        val catalogue = Catalogue.owning(ref.id) ?: return learned
        val credited = when (val credit = catalogue.creditFor(catalogue.pathFrom(ref.id).orEmpty())) {
            is ArchiveCredit.InFile -> false
            // Read from the address whatever the row stores, so the row is left as it is.
            is ArchiveCredit.Filed -> filed(credit).isNotEmpty()
            ArchiveCredit.InRow -> named(ref, ref.author) != null
        }
        return if (credited) ref.author else learned
    }

    /**
     * [value], held in [track]'s author field, as something learned about [track] -- by opening its file,
     * or from an imported list -- or null. Not Browse's folder, which a catalogue row carries in the
     * same field until it is opened, and not a name for nobody.
     */
    fun learnedOf(track: TrackRef, value: String): String? {
        val named = named(track, value) ?: return null
        val catalogue = Catalogue.owning(track.id) ?: return named
        return named.takeIf { it != catalogue.authorKeyOf(catalogue.pathFrom(track.id).orEmpty()) }
    }

    private fun filed(credit: ArchiveCredit.Filed) = credit.names.map(String::trim).filter(::known).joinToString(" & ")

    /** [value] as an author of [track], or null. C143: one that is only the format ("MOD") is an old export's mistake. */
    private fun named(track: TrackRef, value: String): String? =
        value.trim().takeIf { known(it) && !it.equals(SupportedFormats.labelFor(track.fileNameOrTitle), ignoreCase = true) }

    private fun fold(name: String): String =
        name.replace('_', ' ').trim(' ', '-', '\t').lowercase().replace(SPACES, " ")

    private val SPACES = Regex("\\s+")

    private val NOBODY = setOf(
        "", "?", "??", "???", "n/a", "unknown", "(unknown)", "<unknown>",
        "unknown author", "unknown artist", "unknown composer",
    )
}
