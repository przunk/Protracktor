// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import com.przunk.protracktor.net.Catalogue
import com.przunk.protracktor.net.Amp
import com.przunk.protracktor.net.UnExoticA
import com.przunk.protracktor.net.ReadLimitExceeded
import java.net.URI
import java.net.URLEncoder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Routes main and companion reads without owning a cache, a job or a decoder handle. */
internal class TrackFiles(
    private val access: Access,
    private val archiveWork: CoroutineDispatcher,
    private val onFetched: () -> Unit,
) {
    interface Access {
        suspend fun fetch(url: String): ByteArray?
        suspend fun fetchBounded(url: String, maxBytes: Int): ByteArray?
        fun cachedBytes(url: String, maxBytes: Int): ByteArray? = null
        suspend fun readArchive(catalogueId: String, entry: String): ByteArray?
        suspend fun readArchiveBounded(catalogueId: String, entry: String, maxBytes: Int): ByteArray? = null
        fun readDocument(id: String): ByteArray?
        fun readDocumentCompanions(id: String): List<Pair<String, ByteArray>>
        fun readDocumentSibling(id: String, name: String, maxBytes: Int): ByteArray? = null
        fun usfLibraryNames(bytes: ByteArray): List<String>? = emptyList()
        fun decodeFileName(name: String): String
        fun extractLha(archive: ByteArray, member: String): ByteArray?
        fun reportMissingMember(archiveUrl: String, member: String)
        /** AMP's current number for a path, or null when it has none (C134). */
        fun ampModuleId(path: String): Long? = null
        /** Whether AMP says the module at [path] plays with VBlank timing (B70). */
        fun ampVblank(path: String): Boolean = false
    }

    /**
     * **How the decoder should play [ref]**, where its source knows better than the file (B70): an
     * AMP module AMP measured as written for VBlank timing. Asked at every open -- playing,
     * describing, scanning -- so the length and the tempo agree.
     */
    fun vblank(ref: TrackRef): Boolean =
        Amp.pathFrom(ref.id)?.let { access.ampVblank(it) } ?: false

    /**
     * [ref]'s bytes **only if they are already on the phone**, or null: a download's cached copy, an
     * archive catalogue's entry, a local document. Never the network, so a background pass can use it
     * without asking (B77). AMP and UnExoticA come packed and gated, and are left to [read].
     */
    suspend fun readHeld(ref: TrackRef): ByteArray? = when {
        ref.id.startsWith("amp://") || UnExoticA.pathFrom(ref.id) != null -> null
        archiveCatalogueOf(ref.id) != null ->
            access.readArchive(ref.id.substringBefore("://"), ref.id.substringAfter("://"))
        ref.id.startsWith("http") -> withContext(Dispatchers.IO) {
            runCatching { access.cachedBytes(ref.id, MediaScanner.MAX_PROBE_BYTES.toInt()) }.getOrNull()
        }
        else -> withContext(Dispatchers.IO) { access.readDocument(ref.id) }
    }

    /** Reads a track's bytes, from wherever it lives. */
    suspend fun read(ref: TrackRef): ByteArray? =
        if (ref.id.startsWith("amp://")) {
            loadFromAmp(ref.id)?.also { onFetched() }
        } else if (UnExoticA.ENABLED && UnExoticA.pathFrom(ref.id) != null) {
            // The one catalogue whose unit of download is not the tune: every UnExoticA file lives
            // inside its game's `.lha`, so this fetches the archive -- cached like any other
            // download, so the rest of that soundtrack is free -- and unpacks the one member.
            // `docs/PLAN_UNEXOTICA.md` has the shape and the reason it is only three lines here.
            loadFromUnExoticA(UnExoticA.pathFrom(ref.id).orEmpty())?.also { onFetched() }
        } else if (archiveCatalogueOf(ref.id) != null) {
            // "<catalogue>://<entry>" -- read out of the archive that catalogue shipped as, which is
            // already on disk. No network, which is why an archive catalogue is worth its download.
            access.readArchive(ref.id.substringBefore("://"), ref.id.substringAfter("://"))
        } else if (ref.id.startsWith("http")) {
            access.fetch(ref.id)?.also { onFetched() }
        } else {
            withContext(Dispatchers.IO) { access.readDocument(ref.id) }
        }

    private fun archiveCatalogueOf(id: String): Catalogue? =
        Catalogue.all.firstOrNull { it.isArchive && id.startsWith("${it.id}://") }

    /**
     * The other files [ref]'s song needs, read from wherever [ref] itself came from.
     *
     * Empty for every single-file format, which is nearly all of them, and that costs one string
     * comparison. For TFMX it is `smpl.name` beside `mdat.name` (`Companions`), and the source
     * decides how "beside" is reached: the next URL in the same Modland directory, the next member
     * of the same UnExoticA archive, the next document in the same granted folder.
     *
     * **A companion that cannot be found is not an error here.** The song is still opened without
     * it, and UADE says it does not recognise it, which is the truth; failing before the decoder is
     * asked would hide which half was missing.
     */
    suspend fun companions(ref: TrackRef, bytes: ByteArray? = null): List<Pair<String, ByteArray>> {
        if (bytes != null && Companions.isUsf(bytes)) return usfCompanions(ref.id, bytes).files
        if (ref.id.startsWith("amp://")) {
            val ticket = Amp.access.capture() ?: return emptyList()
            val path = Amp.pathFrom(ref.id) ?: return emptyList()
            val name = path.substringAfterLast('/').removeSuffix(".gz")
            // Use only the existing format-specific companion rules, never a directory crawl.
            return Companions.siblingPaths(name).mapNotNull { sibling ->
                val siblingPath = path.substringBeforeLast('/') + "/" + sibling +
                    (if (path.endsWith(".gz")) ".gz" else "")
                loadFromAmp(Amp.urlFor(siblingPath))?.let { sibling to it }
            }.takeIf { Amp.access.allows(ticket) }.orEmpty()
        }
        if (Companions.namesFor(ref.fileNameOrTitle.substringAfterLast('/')).isEmpty() &&
            Companions.siblingPaths(ref.id).isEmpty()
        ) {
            return emptyList()
        }
        val unexotica = if (UnExoticA.ENABLED) UnExoticA.pathFrom(ref.id) else null
        return when {
            unexotica != null -> {
                val archiveUrl = UnExoticA.archiveUrlFor(unexotica) ?: return emptyList()
                val member = UnExoticA.split(unexotica)?.second ?: return emptyList()
                val archive = access.fetch(archiveUrl) ?: return emptyList()
                withContext(archiveWork) {
                    Companions.siblingPaths(member).mapNotNull { sibling ->
                        access.extractLha(archive, sibling)?.let { sibling.substringAfterLast('/') to it }
                    }
                }
            }
            ref.id.startsWith("http") ->
                Companions.siblingPaths(ref.id).mapNotNull { url ->
                    access.fetch(url)?.let { bytes ->
                        access.decodeFileName(url.substringAfterLast('/')) to bytes
                    }
                }
            ref.id.startsWith("content:") -> withContext(Dispatchers.IO) {
                access.readDocumentCompanions(ref.id)
            }
            else -> emptyList()
        }
    }

    /** What opening a track read: its bytes with the files it needs beside them, or why not. */
    internal sealed interface Opening {
        class Files(val bytes: ByteArray, val companions: List<Pair<String, ByteArray>>) : Opening
        data object Unreadable : Opening
        data class LibraryTooLarge(val fileName: String) : Opening
    }

    /**
     * Reads [ref] and its companions for opening, saying through [loading] while either is on its way.
     *
     * **Loading lasts until the libraries are in, not until the track is.** A `.miniusf` is a few
     * hundred bytes and its `.usflib` can be a megabyte from a slow server; with the indicator off
     * after the track, the wait for the library looked like a tap that did nothing, and each further
     * tap started the wait again. [ready] is the read-ahead copy: a single-file format then needs no
     * indicator at all, a USF one shows it while its libraries are read (normally from the cache).
     */
    suspend fun readForOpening(ref: TrackRef, ready: ByteArray?, loading: (Boolean) -> Unit): Opening {
        val bytes = ready ?: run {
            loading(true)
            read(ref)
        }
        if (bytes == null) {
            loading(false)
            return Opening.Unreadable
        }
        if (ready != null && Companions.isUsf(bytes)) loading(true)
        val companions = try {
            companions(ref, bytes)
        } catch (limit: UsfLibraryTooLarge) {
            loading(false)
            return Opening.LibraryTooLarge(limit.fileName)
        }
        loading(false)
        return Opening.Files(bytes, companions)
    }

    internal class UsfLibraryTooLarge(val fileName: String) : IllegalStateException("USF library exceeds byte budget: $fileName")
    internal data class UsfLibraries(val files: List<Pair<String, ByteArray>>, val complete: Boolean)

    /**
     * One pass of on-phone checks: each cached USF library read once and named once, whichever
     * row asks. **Every tune of a game shares its library**, and reading the megabyte again for
     * each of a folder's 229 rows was what kept their marks waiting seconds after the tune played.
     * For one pass only: a library that arrives later starts a pass of its own.
     */
    internal class UsfCacheCheck {
        val libraries = HashMap<String, ByteArray?>()
        val names = java.util.IdentityHashMap<ByteArray, List<String>?>()
    }

    suspend fun completeUsfCache(url: String, check: UsfCacheCheck = UsfCacheCheck()): Boolean = try {
        val bytes = access.cachedBytes(url, MediaScanner.MAX_PROBE_BYTES.toInt())
        bytes != null && Companions.isUsf(bytes) && usfCompanions(url, bytes, cacheOnly = true, check = check).complete
    } catch (_: UsfLibraryTooLarge) {
        false
    } catch (_: ReadLimitExceeded) {
        false
    }

    suspend fun usfCompanions(
        id: String,
        track: ByteArray,
        cacheOnly: Boolean = false,
        maxBytes: Int = MediaScanner.MAX_PROBE_BYTES.toInt(),
        readRemote: suspend (String, Int) -> ByteArray? = access::fetchBounded,
        check: UsfCacheCheck? = null,
    ): UsfLibraries =
        withContext(Dispatchers.IO) {
            val archive = archiveCatalogueOf(id)
            val remote = if (id.startsWith("http")) runCatching { URI(id) }.getOrNull() else null
            val roots = access.usfLibraryNames(track) ?: return@withContext UsfLibraries(emptyList(), false)
            val pending = ArrayDeque(roots)
            val seen = mutableSetOf<String>()
            val companions = mutableListOf<Pair<String, ByteArray>>()
            val references = mutableMapOf<String, List<String>>()
            var remaining = maxBytes
            var complete = true
            while (pending.isNotEmpty()) {
                val name = pending.removeFirst()
                if (!seen.add(name.lowercase())) continue
                if (seen.size > Companions.MAX_USF_LIBRARIES) return@withContext UsfLibraries(companions, false)
                val bytes = try {
                    when {
                        remote != null -> {
                            val encoded = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
                            val url = remote.resolve("./$encoded").toString()
                            when {
                                !cacheOnly -> readRemote(url, remaining)
                                check == null -> access.cachedBytes(url, remaining)
                                else -> {
                                    if (url !in check.libraries) {
                                        check.libraries[url] = access.cachedBytes(url, maxBytes)
                                    }
                                    check.libraries[url]?.also { if (it.size > remaining) throw ReadLimitExceeded() }
                                }
                            }
                        }
                        archive != null -> {
                            val directory = id.substringAfter("://").substringBeforeLast('/', "")
                            val entry = if (directory.isEmpty()) name else "$directory/$name"
                            access.readArchiveBounded(archive.id, entry, remaining)
                        }
                        id.startsWith("content:") -> access.readDocumentSibling(id, name, remaining)
                        else -> null
                    }
                } catch (_: ReadLimitExceeded) {
                    throw UsfLibraryTooLarge(name)
                }
                if (bytes == null || !Companions.isUsf(bytes)) {
                    complete = false
                    continue
                }
                remaining -= bytes.size
                companions += name to bytes
                val nested = if (check == null) access.usfLibraryNames(bytes)
                    else if (bytes in check.names) check.names[bytes]
                    else access.usfLibraryNames(bytes).also { check.names[bytes] = it }
                if (nested == null) complete = false
                else {
                    references[name.lowercase()] = nested
                    pending.addAll(nested)
                }
            }
            val active = mutableSetOf<String>()
            var visited = 0
            fun available(names: List<String>): Boolean = names.all { name ->
                val key = name.lowercase()
                val nested = references[key] ?: return@all false
                if (++visited > Companions.MAX_USF_LIBRARIES || !active.add(key)) return@all false
                available(nested).also { active.remove(key) }
            }
            UsfLibraries(companions, complete && available(roots))
        }

    private suspend fun loadFromAmp(id: String): ByteArray? {
        val ticket = Amp.access.capture() ?: return null
        val path = Amp.pathFrom(id) ?: return null
        val url = access.ampModuleId(path)?.let(Amp::downloadUrl) ?: return null
        val packed = access.fetch(url) ?: return null
        if (!Amp.access.allows(ticket)) return null
        return withContext(archiveWork) { Amp.moduleBytes(packed) }
            .takeIf { Amp.access.allows(ticket) }
    }

    /**
     * A tune out of an UnExoticA game archive.
     *
     * Two steps and both can fail for reasons worth telling apart in a log: the archive did not
     * arrive, or it arrived and does not hold what the index said it holds. The second means the
     * index and the archive have drifted -- songdb's snapshot is not ExoticA's live tree -- and it
     * is the failure worth watching for once real listening starts.
     */
    private suspend fun loadFromUnExoticA(path: String): ByteArray? {
        val archiveUrl = UnExoticA.archiveUrlFor(path) ?: return null
        val member = UnExoticA.split(path)?.second ?: return null
        val archive = access.fetch(archiveUrl) ?: return null
        return withContext(archiveWork) {
            access.extractLha(archive, member) ?: run {
                access.reportMissingMember(archiveUrl, member)
                null
            }
        }
    }
}
