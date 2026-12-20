// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.net

/** One entry of an online catalogue's index, before it reaches the database. */
data class CatalogueEntry(
    val path: String,
    val format: String,
    val author: String,
    val title: String,
    val size: Long,
    /** The archive's own number for the file, where downloads need one (AMP's `/module/<id>`); not stored as identity. */
    val remoteId: Long? = null,
    /** A ProTracker module the archive says was written for VBlank timing (AMP, B70); CIA otherwise. */
    val vblank: Boolean = false,
)

/**
 * Where an archive keeps its credit for one tune, which is what decides the author the app names
 * (`player/Credits.kt`, B76).
 */
sealed interface ArchiveCredit {
    /**
     * In its folders: the author, and a co-author where it files one, as written there. Empty, or
     * names that mean nobody (`_unknown`), where the folders credit nobody.
     */
    data class Filed(val names: List<String>) : ArchiveCredit

    /**
     * In each file's own header, which the collection itself keeps (HVSC, SNDH, ASMA). [folder] is the
     * author's folder, all there is to show until the file is opened -- or null where the collection
     * files by something else, a letter or a game, which is no author.
     */
    data class InFile(val folder: String?) : ArchiveCredit

    /** In the row its index gave the tune: AMP's composers, UnExoticA's game and composer. */
    data object InRow : ArchiveCredit
}

/**
 * An online archive of retro music.
 *
 * Each of these publishes its contents differently, which is why parsing is part of the definition
 * rather than something shared. What they have in common is the shape the app needs: a downloadable
 * index, and a rule for turning an entry's path into a URL.
 */
sealed class Catalogue(
    val id: String,
    val displayName: String,
    val indexUrl: String,
) {
    /** The URL a track is fetched from. */
    abstract fun urlFor(path: String): String

    /** Where this archive credits the tune at [path] (B76). Its index row, unless it says otherwise. */
    open fun creditFor(path: String): ArchiveCredit = ArchiveCredit.InRow

    /**
     * The author column the index gives [path], which is Browse's folder and not always a name:
     * `Pro Tracker 3/Macros`. Null for an archive whose column is not made from the path.
     */
    open fun authorKeyOf(path: String): String? = null

    /**
     * The inverse of [urlFor]: the catalogue path a reference points at, or null if it is not ours.
     *
     * Needed to get from a track back to where it came from -- the author's folder it was found in
     * (`docs/WISHLIST.md` B2). A reference carries the URL and nothing else, so without this the
     * only way back would be guessing from the title.
     *
     * Returning null for a reference belonging to another catalogue is how the caller finds which
     * catalogue a track is from: it asks all of them.
     */
    abstract fun pathFrom(id: String): String?

    /**
     * A link to the collection itself, for when a single file has no address of its own.
     */
    abstract val homeUrl: String

    /**
     * An address for one tune that a person receiving it could actually open, or null if this
     * catalogue publishes none.
     *
     * Modland serves every file over HTTP, so its track URL **is** the shareable link. A catalogue
     * with no per-file address answers null, and the share falls back to naming the collection and
     * the path inside it rather than offering a link that would mean nothing anywhere but here.
     */
    open fun webUrlFor(path: String): String? = urlFor(path)

    /**
     * The address a **browser** can fetch this one file from itself, or null when there is none.
     *
     * What a link to the web player carries, and what spares the paired send from packing bytes.
     * [urlFor] is where *this app* reads a track from, which for an archive catalogue is a path
     * inside a zip on this phone -- so it is the answer only when it is already an address.
     */
    open fun fileUrlFor(path: String): String? =
        urlFor(path).takeIf { it.startsWith("https://") || it.startsWith("http://") }

    /**
     * Whether [address] is one this catalogue serves: one of its ids, or -- for a catalogue whose
     * files also have a web address ([fileUrlFor]) -- that address. What a shared link may name and
     * have played without a question (RV-B001); anything else is asked about first.
     */
    open fun serves(address: String): Boolean = pathFrom(address) != null

    /**
     * Whether the thing at [indexUrl] is the whole archive rather than a list of what is in it.
     *
     * Two shapes exist and they are not variations of one another. Modland publishes an index and
     * serves files individually, so browsing is offline and playing needs the network. ASMA
     * publishes **everything** in one 20 MB zip, so downloading it once makes both offline — at the
     * cost of taking the whole thing whether you want six files or six thousand.
     */
    open val isArchive: Boolean get() = false

    /**
     * Whether this catalogue is an online live search service rather than a local offline database.
     */
    open val isOnlineOnly: Boolean get() = false

    /**
     * Turns the downloaded index into entries. Given the raw bytes; several ship them zipped.
     *
     * **Every row, and it used to be only the playable ones** (`docs/ROADMAP_FORMATS.md` step 0).
     * Filtering here made the index a function of `SupportedFormats`, so adding one format meant
     * every user downloading the whole archive's index again. The verdict is stored beside each row
     * now and re-decided locally, so this parses what the archive says it has and nothing decides
     * anything.
     */
    abstract fun parseIndex(bytes: ByteArray): List<CatalogueEntry>

    /**
     * [parseIndex], handing each row to [sink] as it is read instead of collecting them (RV-B012).
     * A catalogue whose index is large reads it as a stream here; the rest pass their list through.
     */
    open fun parseIndexInto(bytes: ByteArray, sink: (CatalogueEntry) -> Unit) = parseIndex(bytes).forEach(sink)

    /** Whether a download of this index is parsed and stored as a stream ([parseIndexInto]). */
    open val streamsIndex: Boolean get() = false

    companion object {
        /**
         * **`by lazy` is load-bearing, not style.**
         *
         * A companion's properties are static fields of [Catalogue] itself, so initialising this
         * eagerly meant that *touching `Modland` directly* ran `Catalogue`'s static initialiser
         * first -- which built this list while `Modland`'s own initialiser was still running, and
         * so put a **null** in it, permanently, for the life of the process. The crash would then
         * arrive somewhere else entirely, from a list that could not contain a null.
         *
         * Nothing in the app referred to a catalogue object directly, so nothing had hit it; a
         * test for `owning` did, immediately. Deferring to first access is the fix, because by then
         * every object in the list has finished initialising.
         */
        val known: List<Catalogue> by lazy {
            listOf(Modland, Asma, ModArchive) +
                (if (UnExoticA.ENABLED) listOf(UnExoticA) else emptyList()) + Amp
        }

        /** Build-disabled AMP stays known for retention, but is absent from discovery. */
        val all: List<Catalogue> get() = known.filter { it != Amp || Amp.access.enabled }

        fun byId(id: String): Catalogue? = all.firstOrNull { it.id == id }

        /** Which catalogue a track reference belongs to, if any. Each recognises only its own. */
        fun owning(trackId: String): Catalogue? = all.firstOrNull { it.pathFrom(trackId) != null }

        /** The catalogue that serves [address], if any ([serves]). */
        fun serving(address: String): Catalogue? = all.firstOrNull { it.serves(address) }

        /**
         * Where a catalogue tune is filed, the way the app shows it -- "Modland/Protracker/4-Mat",
         * "The Mod Archive" -- worked out from its address alone; null when no catalogue owns it.
         * A link's rows and an imported playlist's rows have nothing else to go on (C143).
         */
        fun sourceOf(trackId: String): String? {
            val catalogue = owning(trackId) ?: return null
            val folder = catalogue.pathFrom(trackId)?.substringBeforeLast('/', "").orEmpty()
            return listOf(catalogue.displayName, folder).filter { it.isNotBlank() }.joinToString("/")
        }

        /**
         * A catalogue tune's file name from its address: the path's last part, decoded, or for The
         * Mod Archive, which names the file only in the fragment (`…moduleid=42#lotus.mod`), what
         * follows the `#`. Null when no catalogue owns the address.
         */
        fun fileOf(trackId: String): String? {
            val last = owning(trackId)?.pathFrom(trackId)?.substringAfterLast('/') ?: return null
            return if ('#' in last) last.substringAfter('#') else last.substringBefore('?')
        }
    }
}

/**
 * Modland — the big one, and the only one wired up so far.
 *
 * Its whole index is a single 5.75 MB zip holding one text file of about half a million lines, each
 * `<size>\t<Format>/<Author>/<title>`. That is why browsing works with no network at all: the index
 * is downloaded once and lives in the database. The network is first needed when a track is played.
 *
 * Measured on 2026-08-31: the file endpoint answers `Range` requests, and one 212 KB fetch took
 * four seconds — slow enough that fetching the next track ahead matters.
 */
object Modland : Catalogue(
    id = "modland",
    displayName = "Modland",
    indexUrl = "https://modland.com/allmods.zip",
) {
    private const val FILE_BASE = "https://modland.com/pub/modules/"

    override val homeUrl: String = "https://modland.com/"

    override fun urlFor(path: String): String = FILE_BASE + encodePath(path)

    /** A request-only recovery for paths retained in older indexes and saved lists. */
    internal fun legacyUnknownAuthorUrl(url: String): String? {
        if ('?' in url || '#' in url) return null
        val parts = runCatching { pathSegments(url) }.getOrNull() ?: return null
        // An encoded slash must not turn part of a filename into a directory to rewrite.
        if (parts.any { '/' in it }) return null
        // Format families can span directories. Exclude the root and filename, and decline
        // ambiguous paths rather than guessing which of multiple unknown directories moved.
        val authorIndex = (1 until parts.lastIndex).singleOrNull { parts[it] == "- unknown" } ?: return null
        return urlFor(parts.mapIndexed { index, part -> if (index == authorIndex) "_unknown" else part }.joinToString("/"))
    }

    override fun pathFrom(id: String): String? = pathSegments(id)?.joinToString("/")

    /**
     * "Format/Author/title" is the convention, but co-authors, games and unknown authors give deeper
     * and shallower paths. Taking the first segment as the format and everything between as the
     * author keeps them all browsable instead of dropping them -- which is why this is a folder to
     * browse and not a name to show ([creditFor] is that).
     */
    override fun authorKeyOf(path: String): String {
        val parts = path.split('/')
        return if (parts.size >= 3) parts.subList(1, parts.size - 1).joinToString("/") else ""
    }

    /**
     * The author Modland files [path] under, read the way its folders run (B76):
     * `Format/Author/title`, with a co-author's `coop-Name` or a game's folder between the author and
     * the file. Measured over the whole index on 2026-12-20 (517,920 paths, `allmods.zip` of that day):
     *
     * - three roots put one more level first ([ONE_LEVEL_FIRST]), and their second segment is never an
     *   author: the tracker in `Spectrum` (22,684 of its 22,689 files lie below one), the format in
     *   `Ad Lib` (all 3,769) and the machine in `Video Game Music` (all 14,203);
     * - a co-author is a folder named `coop-…` (6,608 files under 75 roots) or `coop …` (49) below
     *   the author;
     * - every other folder below the author is a game or a group's release, not a person
     *   (`Nintendo SPC/4-Mat/Micro Machines/…`), and is left out;
     * - `HVSC` and `SNDH`: HVSC files by category and letter (`HVSC/MUSICIANS/H/Hubbard_Rob`) and SNDH by
     *   `Surname_Firstname` (57% of its 614 author folders). Both mirror collections that keep each
     *   tune's credit in its header, so the header is the archive's credit there. Until a file is
     *   opened its folder is shown, and only an author's: HVSC's `DEMOS` (3,058) and `GAMES` (1,531)
     *   file by letter (`HVSC/GAMES/0-9/007_Car_Chase.sid`), so they show nobody; below a musician's
     *   folder is a group's member or a set of tunes, so the musician's own folder, the fourth
     *   segment, is named; SNDH's author is always the second segment, with 1,001 of its 5,484 files
     *   in folders below it (`SNDH/505/DMA/Again.sndh`).
     *
     * The names are returned as written, `_unknown` included: whether one means nobody is
     * `Credits.known`'s rule, not a second copy of it here.
     */
    override fun creditFor(path: String): ArchiveCredit {
        val parts = path.split('/')
        when (parts.first()) {
            "HVSC" -> return ArchiveCredit.InFile(parts.getOrNull(3)?.takeIf { parts[1] == "MUSICIANS" && parts.size >= 5 })
            "SNDH" -> return ArchiveCredit.InFile(parts[1].takeIf { parts.size >= 3 })
        }
        val at = if (parts.first() in ONE_LEVEL_FIRST) 2 else 1
        // An author's folder has the file, at least, below it.
        if (parts.size < at + 2) return ArchiveCredit.Filed(emptyList())
        val partner = parts[at + 1].takeIf { parts.size >= at + 3 }
            ?.takeIf { it.startsWith("coop-", ignoreCase = true) || it.startsWith("coop ", ignoreCase = true) }
            ?.drop(5)?.trim()
        return ArchiveCredit.Filed(listOfNotNull(parts[at], partner))
    }

    /** Roots whose second segment is a tracker, a format or a machine, and the author comes third. */
    private val ONE_LEVEL_FIRST = setOf("Spectrum", "Ad Lib", "Video Game Music")


    private fun pathSegments(id: String): List<String>? {
        if (!id.startsWith(FILE_BASE)) return null
        // Decoded segment by segment rather than whole, so a literal "+" in a filename survives:
        // URLDecoder turns "+" into a space, and urlFor deliberately encoded spaces as %20.
        return id.removePrefix(FILE_BASE).split('/').map { segment -> decodeSegment(segment) ?: return null }
    }

    /**
     * One segment of a Modland address, decoded; null when it cannot be (RV-B006). A `%` not
     * followed by two hex digits makes `URLDecoder` throw, and the address arrives from links,
     * imported lists and tapped URLs: such an address is simply not one of Modland's.
     */
    internal fun decodeSegment(segment: String): String? =
        try {
            java.net.URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8")
        } catch (_: IllegalArgumentException) {
            null
        }

    override fun parseIndex(bytes: ByteArray): List<CatalogueEntry> =
        buildList { parseIndexInto(bytes) { add(it) } }

    override val streamsIndex: Boolean get() = true

    /**
     * **Line by line from the zip** (RV-B012). The 40 MB list used to be unzipped into one string --
     * two bytes a character -- and then into half a million entries, all alive at once: about
     * 200 MB of heap at the peak by the review's arithmetic, an out-of-memory crash on a phone whose
     * limit is lower. Read as a stream and handed on row by row, nothing but the current line is held.
     */
    override fun parseIndexInto(bytes: ByteArray, sink: (CatalogueEntry) -> Unit) {
        java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
            zip.nextEntry ?: return
            zip.bufferedReader(Charsets.UTF_8).lineSequence().forEach { line -> modlandRow(line)?.let(sink) }
        }
    }

    private fun modlandRow(line: String): CatalogueEntry? {
        run {
            val tab = line.indexOf('\t')
            if (tab <= 0) return null
            val size = line.substring(0, tab).toLongOrNull() ?: return null
            val path = line.substring(tab + 1)

            val title = path.substringAfterLast('/')

            return CatalogueEntry(path, path.substringBefore('/'), authorKeyOf(path), title, size)
        }
    }
}


/**
 * Java's `URLEncoder`, segment by segment, with its `+` for a space turned into `%20` -- the address
 * rule `docs/rules/queue-cases.tsv` holds both runtimes to, for Modland and for ASMA alike.
 */
private fun encodePath(path: String): String =
    path.split('/').joinToString("/") { segment ->
        java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
    }

/**
 * ASMA — the Atari SAP Music Archive, and the reason ASAP was worth integrating.
 *
 * A different shape from Modland: the whole collection arrives as one zip of about 20 MB holding
 * 6,335 `.sap` files, so there is no index to parse separately — **the archive's own entry list is
 * the index**. Downloading it once makes browsing *and* playing work with no network at all.
 *
 * **And every file has an address of its own as well**, which this code believed it had not.
 * Measured 2026-09-11: `https://asma.atari.org/asma/Composers/Aki/Robots.sap` answers 200 with
 * `Access-Control-Allow-Origin: *`, at the zip entry's own path. The phone keeps reading from the
 * zip, which is what makes it work offline; the address is for everybody else -- a shared link, the
 * web player -- which is [fileUrlFor].
 *
 * `asma/Docs/Asma.txt` looked like it might be a metadata index and is not: it is four lines of
 * version banner. The structure is in the paths, which run
 * `asma/<section>/<author>/<title>.sap`.
 */
object Asma : Catalogue(
    id = "asma",
    displayName = "ASMA (Atari 8-bit)",
    indexUrl = "https://asma.atari.org/asmadb/asma.zip",
) {
    /** Read out of the stored archive rather than fetched. The player understands this scheme. */
    override fun serves(address: String): Boolean = pathFrom(address) != null || address.startsWith(FILE_BASE)

    override fun urlFor(path: String): String = "asma://$path"

    override val homeUrl: String = "https://asma.atari.org/"

    /** The zip entry's path, served as a file of its own (measured 2026-09-11, see above). */
    override fun fileUrlFor(path: String): String = FILE_BASE + encodePath(path)

    override fun webUrlFor(path: String): String = fileUrlFor(path)

    private const val FILE_BASE = "https://asma.atari.org/"

    override fun pathFrom(id: String): String? = id.removePrefix("asma://").takeIf { it != id }

    override fun authorKeyOf(path: String): String {
        val parts = path.split('/')
        return if (parts.size >= 4) parts.subList(2, parts.size - 1).joinToString("/") else ""
    }

    /**
     * The SAP header's `AUTHOR`, which ASMA keeps, is the credit (B76). Until a file is opened, the
     * folder names its author only under `Composers`, whose folders are `Surname_Firstname`; the other
     * sections -- Games, Unknown, Misc, Groups -- file by something that is not known to be a person.
     */
    override fun creditFor(path: String): ArchiveCredit {
        val parts = path.split('/')
        return ArchiveCredit.InFile(parts.getOrNull(2)?.takeIf { parts[1] == "Composers" && parts.size >= 4 })
    }

    override val isArchive: Boolean get() = true

    override fun parseIndex(bytes: ByteArray): List<CatalogueEntry> {
        val entries = ArrayList<CatalogueEntry>(7000)
        java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue

                val path = entry.name
                val title = path.substringAfterLast('/')

                // asma/<section>/<author>/<title>. Anything shallower keeps what it has rather than
                // being dropped: a file filed loosely is still a file.
                val parts = path.split('/')
                entries += CatalogueEntry(
                    path = path,
                    format = parts.getOrElse(1) { "" },
                    author = authorKeyOf(path),
                    title = title,
                    size = entry.size.coerceAtLeast(0),
                )
            }
        }
        return entries
    }
}
