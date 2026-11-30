// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.net

import java.util.Locale
import java.util.zip.GZIPInputStream

/**
 * Android catalogue backed by AMP's own daily module map; see docs/PLAN_AMP.md and C134.
 *
 * **Since 2026-11-09** the index is `amp_modules.json`, which AMP regenerates every day at 14:00 UTC,
 * and a file is downloaded as `/module/<id>`. AMP's new site (2026-11-03) retired the `/modules/<path>`
 * addresses the earlier songdb index led to. A tune's identity stays its path (`amp://<path>`), so
 * what users saved before still plays; the number is looked up from [AmpModuleIds] when it downloads.
 */
object Amp : Catalogue(
    id = "amp",
    displayName = "AMP (Amiga Music Preservation)",
    indexUrl = "https://amp.dascene.net/download/amp_modules.json",
) {
    // Withdrawal requires a new build; existing installations keep their compiled availability.
    // Off from 2026-11-08 to 2026-11-09 (C134) while AMP's new site had no way to a module number.
    const val ENABLED: Boolean = true
    internal val access = AmpAccess()
    override val homeUrl = "https://amp.dascene.net/"
    private const val MODULE_BASE = "https://amp.dascene.net/module/"
    // Above the largest module (55,414,299 bytes) and the 45 MB map, still bounded for malformed responses.
    private const val MAX_MODULE_BYTES = 64 * 1024 * 1024

    override fun urlFor(path: String): String = "amp://$path"
    override fun pathFrom(id: String): String? =
        id.removePrefix("amp://").takeIf { it != id && validPath(it) }

    override fun webUrlFor(path: String): String = homeUrl
    // Keep external sharing on the archive homepage; raw module transfer is Android-only.
    override fun fileUrlFor(path: String): String? = null

    /** Where one module downloads from: its number, as AMP's new site serves it. */
    fun downloadUrl(moduleId: Long): String? = moduleId.takeIf { it > 0 }?.let { MODULE_BASE + it }

    internal fun controls(url: String): Boolean = url == indexUrl || runCatching {
        val uri = java.net.URI(url)
        uri.host.equals("amp.dascene.net", ignoreCase = true)
    }.getOrDefault(false)

    internal fun validPath(path: String): Boolean =
        path.split('/').let { parts ->
            parts.size == 3 && parts.all { it.isNotBlank() && it != "." && it != ".." } &&
                path.none { it == '\\' || it.isISOControl() }
        }

    /**
     * The daily map, read as a stream: 45 MB of JSON is parsed field by field rather than built into
     * objects. Browsing keeps the shape the old index had -- the stored file name without `.gz` as
     * title, so the format prefix still decides the decoder -- and a path seen twice (AMP lists 112
     * files under two numbers) keeps its first number. The author is AMP's own composers since B70
     * ([AmpComposers]); the folder only for a map that names none.
     */
    override fun parseIndex(bytes: ByteArray): List<CatalogueEntry> =
        runCatching { buildList { parseIndexInto(bytes) { add(it) } } }.getOrDefault(emptyList())

    override val streamsIndex: Boolean get() = true

    /**
     * Each module handed on as it is read (RV-B012): it was read as a stream and then collected
     * into one list of 177,000 entries, handed on whole. Throws on a map it cannot read; the
     * caller's transaction then replaces nothing.
     */
    override fun parseIndexInto(bytes: ByteArray, sink: (CatalogueEntry) -> Unit) {
        // **Two passes** (B70): who is who needs every module first -- a name shared by two people
        // is told apart by the folders each one's modules sit in -- and holding 177,000 entries until
        // then is what RV-B012 removed. The first pass keeps only names and folder counts.
        val composers = AmpComposers.Builder()
        eachModule(bytes) { reader -> composersOf(reader, composers) }
        val labels = composers.build()
        val seen = HashSet<String>()
        eachModule(bytes) { reader -> moduleEntry(reader, labels)?.takeIf { seen.add(it.path) }?.let(sink) }
    }

    private fun eachModule(bytes: ByteArray, read: (android.util.JsonReader) -> Unit) {
        android.util.JsonReader(java.io.InputStreamReader(bytes.inputStream(), Charsets.UTF_8)).use { reader ->
            reader.beginObject()
            while (reader.hasNext()) {
                if (reader.nextName() != "modules") { reader.skipValue(); continue }
                reader.beginArray()
                while (reader.hasNext()) read(reader)
                reader.endArray()
            }
            reader.endObject()
        }
    }

    private fun composersOf(reader: android.util.JsonReader, into: AmpComposers.Builder) {
        var path = ""; var composers: List<Pair<Long, String>> = emptyList()
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "path" -> path = reader.nextString()
                "authors" -> composers = authors(reader)
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        if (composers.isNotEmpty() && validPath(path)) into.add(composers, folderOf(path))
    }

    /** `[{"id": 5886, "name": "Powerslave"}, ...]`; null or anything without an id gives nothing. */
    private fun authors(reader: android.util.JsonReader): List<Pair<Long, String>> {
        if (reader.peek() != android.util.JsonToken.BEGIN_ARRAY) { reader.skipValue(); return emptyList() }
        val out = ArrayList<Pair<Long, String>>(1)
        reader.beginArray()
        while (reader.hasNext()) {
            if (reader.peek() != android.util.JsonToken.BEGIN_OBJECT) { reader.skipValue(); continue }
            var id = 0L; var name = ""
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "id" -> if (reader.peek() == android.util.JsonToken.NUMBER) id = reader.nextLong() else reader.skipValue()
                    "name" -> if (reader.peek() == android.util.JsonToken.STRING) name = reader.nextString().trim() else reader.skipValue()
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            if (id > 0 && name.isNotEmpty()) out += id to name
        }
        reader.endArray()
        return out
    }

    /** The folder of a valid path: where AMP files a module, and the author Browse showed before B70. */
    internal fun folderOf(path: String) = path.substringAfter('/').substringBefore('/')

    private fun moduleEntry(reader: android.util.JsonReader, composers: AmpComposers): CatalogueEntry? {
        var id = 0L; var path = ""; var fileName = ""; var size = -1L
        var authorIds: List<Long> = emptyList(); var vblank = false
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "module_id" -> id = reader.nextLong()
                "path" -> path = reader.nextString()
                "file_name" -> fileName = reader.nextString()
                "file_size" -> size = reader.nextLong()
                "authors" -> authorIds = authors(reader).map { it.first }
                // AMP's replay (B70): "CIA" or "VBL" on MOD, STK and FST, null on other formats.
                // Only "VBL" asks for anything; the rest is left to the decoder.
                "replay_timing" ->
                    if (reader.peek() == android.util.JsonToken.STRING) vblank = reader.nextString().equals("VBL", ignoreCase = true)
                    else reader.skipValue()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        if (id <= 0 || size < 0 || !validPath(path)) return null
        val title = (fileName.ifBlank { path.substringAfterLast('/') }).removeSuffix(".gz")
        if (title.isBlank()) return null
        val prefix = title.substringBefore('.').trim().uppercase(Locale.ROOT)
        return CatalogueEntry(
            path = path,
            // FTM also means FamiTracker; on AMP, an Amiga archive, it is always Face The Music.
            format = if (prefix == "FTM") "Face The Music" else prefix,
            // AMP's own composers (B70); the folder only for a map without them.
            author = composers.labelOf(authorIds) ?: folderOf(path),
            title = title,
            size = size,
            remoteId = id,
            vblank = vblank,
        )
    }

    /** Two indexed files are uncompressed; reject HTML and cap expanded gzip data. */
    internal fun moduleBytes(bytes: ByteArray): ByteArray? = runCatching {
        val gzip = bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()
        val result = if (gzip) GZIPInputStream(bytes.inputStream()).use(::readBounded) else bytes
        result.takeIf {
            val text = it.take(256).toByteArray().toString(Charsets.UTF_8).trimStart().lowercase(Locale.ROOT)
            it.isNotEmpty() && it.size <= MAX_MODULE_BYTES &&
                listOf("<!doctype html", "<html", "<head", "<body").none(text::startsWith)
        }
    }.getOrNull()

    /** Applies to both the pinned index and module bodies, before a response can exhaust memory. */
    internal fun readBounded(input: java.io.InputStream): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() + count <= MAX_MODULE_BYTES)
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }
}

/**
 * AMP's map is fetched only when it has changed (B67, 2026-11-13). AMP publishes the map's MD5 sum
 * beside it (since 2026-11-12), a few dozen bytes against about 10 MB over the wire and 45 MB
 * unpacked; the sum of the map last stored is kept, and an index refresh whose sum matches it, with
 * the index still on the phone and current, downloads nothing.
 */
internal object AmpMapSum {
    const val URL = "https://amp.dascene.net/download/amp_modules.md5"
    private val HEX = Regex("[0-9a-f]{32}")

    /** The sum in AMP's file, `<md5>  amp_modules.json`; null for anything that is not one. */
    fun parse(bytes: ByteArray): String? =
        String(bytes, Charsets.US_ASCII).trim().split(Regex("\\s+")).firstOrNull()
            ?.lowercase(Locale.ROOT)?.takeIf { HEX.matches(it) }

    /** The sum of the map as downloaded, in the same form. */
    fun of(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * **How the stored index read the map**, kept with its sum. An unchanged map is not read again,
     * so a build that reads more of it -- the composers and timings of B70 -- would show the old
     * reading until AMP next changed the map. A sum kept by an older reading no longer matches, and
     * the map is read once more.
     */
    private const val READING = "composers-by-id-2"

    /** The form a sum is kept in, and compared in: [sum] with the reading that stored it. */
    fun kept(sum: String): String = "$sum $READING"
}
