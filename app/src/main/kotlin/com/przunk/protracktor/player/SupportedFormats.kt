// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

/**
 * Which files a folder scan picks up.
 *
 * **Provisional, and by extension only.** The right answer is to probe the content, the way ZXTune
 * does, because extensions in this world are unreliable, absent, or shared between unrelated
 * formats — `docs/ARCHITECTURE.md` §5 says so. Probing means reading every candidate during a scan,
 * which is a cost that belongs with the persistent index (R9), not with a scan that currently
 * happens in the foreground. Until then this list keeps a scan from filling the playlist with
 * photographs.
 *
 * Prefixed names matter too: ProTracker files are conventionally `mod.title`, not `title.mod`.
 */
object SupportedFormats {
    /**
     * The names only UADE plays, kept apart so a refusal can tell "this file is broken" from "the
     * Amiga replay routines have not been downloaded yet" (`OpenFailure`). Part of [extensions]
     * like every other name; this only remembers which ones they were.
     */
    val uadeExtensions: Set<String> = setOf(
        // The Amiga custom formats, through UADE (`docs/BACKLOG.md` A44). Each name here is one
        // Modland directory in which 10 or more of 12 sampled files rendered a full first buffer
        // with sound -- `./scripts/probe-uade.py --formats 60 --play 12`, 2026-09-21, 413 of 720
        // overall. A name is left out when its files are split between a directory that played and
        // one that did not: `.dss` is Digital Sound Studio (12/12) and DreamStation (0/12) in
        // nearly equal parts, `.mon` carries Monotone beside Maniacs Of Noise. So are the two that
        // mostly failed -- YMST 7/12, Jesper Olsen 2/12 -- because an index full of rows that do
        // not open is the thing `gym` and `snd` were taken out for.
        //
        // **They play only once the replay routines are downloaded** (`docs/LICENSES.md`), like
        // `.sc68`. Until then the rows are there and the refusal says what is missing.
        "ml", "cus", "sa", "bp", "bp3", "aon", "dw", "sid2", "dm2", "hipc", "dmu", "prt", "hip",
        "fred", "mm8", "mm4", "jam", "dl", "dln", "bd", "syn", "mk2", "tw", "bss", "jd", "aps",
        "avp", "wb", "sm3",
        // Atari ST, and UADE again: these three directories hold ST replays that run on the
        // emulated Amiga just as well.
        "soc", "sog", "hst", "doda",
    )

    /**
     * TFMX is `mdat.name` beside `smpl.name`, and only the first is a tune; Modland's Delitracker
     * Custom uses `cust.` 63 times beside `.cus` 413. Both measured with the rest.
     */
    val uadePrefixes: Set<String> = setOf("mdat", "cust")

    /** Whether [fileName] is a name nothing but UADE plays. */
    fun needsUade(fileName: String): Boolean {
        val name = fileName.substringAfterLast('/').lowercase()
        return extensionOf(name) in uadeExtensions || prefixOf(name) in uadePrefixes ||
            prefixOf(name) in uadeCataloguePrefixes
    }


    /**
     * Names a folder scan may open several at a time (`docs/BACKLOG.md` A67): those only decoders
     * that keep everything in their own instance ever claim -- libopenmpt, ASAP, game-music-emu,
     * libsidplayfp and sc68, whose 3.0 was measured safe across four threads. UADE runs a second
     * process, and HivelyTracker and ZXTune keep state of their own; their names are opened one at a
     * time, as is every name not listed, since content decides who claims it. Derived from
     * `web/src/formats.tsv`, which `SupportedFormatsFileTest` holds this to.
     */
    val scanInParallel: Set<String> = setOf(
        "669", "amf", "ams", "ay", "c67", "cba", "cm3", "cmc", "cmr", "cms", "dbm", "digi", "dlt",
        "dmc", "dmf", "dsm", "dsym", "dtm", "etx", "far", "fc", "fc13", "fc14", "ftm", "gbs",
        "gdm", "gmc", "gt2", "gtk", "hes", "ice", "imf", "it", "j2b", "kris", "kss", "mdl", "med",
        "mmcmp", "mmd0", "mmd1", "mmd2", "mmd3", "mms", "mo3", "mod", "mpd", "mpt", "mptm", "mt2",
        "mtm", "nsf", "nsfe", "okt", "okta", "plm", "pp20", "psid", "ptm", "puma", "rmt", "rsid",
        "rtm", "s3m", "sap", "sc68", "sfx", "sid", "smod", "sndh", "spc", "stk", "stm", "symmod",
        "tcb", "tm2", "tm8", "tmc", "ult", "umx", "unic", "vgm", "vgz", "xm", "xmf", "xpk",
    )

    /** Whether [fileName] may be opened beside others during a scan. */
    fun scansInParallel(fileName: String): Boolean = extensionOf(fileName.lowercase()) in scanInParallel

    /**
     * Whether a second decoder may open [fileName] while another plays (B74): the names only
     * instance-safe decoders claim, by extension or by AMP's and the Amiga's format-first name.
     */
    fun safeBesidePlayback(fileName: String): Boolean =
        scansInParallel(fileName) || prefixOf(fileName.substringAfterLast('/')) in scanInParallel

    /** What the backends handle today. Grows as more are added. */
    val extensions: Set<String> = setOf(
        // The mainstream trackers
        "mod", "xm", "s3m", "it", "mptm",
        // Amiga and Atari lineage
        // libopenmpt has no AHX loader, so these two play only because HivelyTracker's replayer
        // is a backend: 80 of 80 loaded from a buffer, audible, and reaching a song end
        // (`docs/PLAN_FORMATS.md` §6). Identified by content -- "THX" and "HVL"
        // at offset zero -- so these two only decide what a folder scan picks up.
        "ahx", "hvl",
        "med", "okt", "dbm", "digi", "stk", "sfx", "ice", "gmc", "unic", "kris",
        "puma", "tcb", "fc", "fc13", "fc14", "smod", "dsym", "symmod", "ftm", "etx",
        // The same two formats under the names their archives actually use. libopenmpt identifies
        // OctaMED by an "MMD" magic and Oktalyzer by its own, and never looks at the filename --
        // so these played all along and were never offered. Measured 2026-09-04: 5,558 files in
        // Modland alone, 6 of 6 sampled from each playing (`docs/PLAN_FORMATS.md` §4).
        "mmd0", "mmd1", "mmd2", "mmd3", "okta",
        // Two more of the same kind, found by widening the sweep from 60 formats to 150. Small --
        // 95 files between them in Modland -- and free, which is the whole argument. Both play 3
        // of 3 sampled.
        "gtk", "mms",
        // PC and console lineage
        "far", "gdm", "imf", "mdl", "mtm", "ptm", "stm", "ult", "669", "amf", "ams", "dmf",
        "dsm", "dtm", "j2b", "mt2", "psm", "plm", "rtm", "c67", "cba", "gt2", "mo3", "xmf",
        // Atari ST, through sc68. SNDH is 68000 machine code rather than note data, which is why it
        // needs an emulator and why nothing else in this list resembles it.
        // "snd" is deliberately absent: in Modland it means Westwood SND, a DOS format nothing here
        // plays, and listing it only indexes files that cannot open.
        "sndh", "sc68",
        // Atari 8-bit, through ASAP. "fc" is already above and means the Amiga Future Composer to
        // libopenmpt and the Atari one to ASAP -- whichever loads it wins, which is the only way to
        // settle that without probing content.
        "sap", "cmc", "cm3", "cmr", "cms", "dmc", "dlt", "mpt", "mpd", "rmt", "tmc", "tm2", "tm8",
        // Consoles, through game-music-emu. It identifies by content, so these extensions only
        // decide what a folder scan picks up -- not what plays.
        // "gym" is deliberately absent. Measured 2026-09-04: all 40 sampled Modland GYM files are
        // packed, and game-music-emu refuses packed GYM unconditionally -- "Packed GYM file not
        // supported" is in its source with no build option behind it. Listing the extension only
        // indexed 265 files that cannot open.
        "nsf", "nsfe", "spc", "gbs", "vgm", "vgz", "hes", "ay", "kss",
        // Nintendo 64, through LazyUSF2. A .usflib is a companion, so it has no playlist row.
        "usf", "miniusf",
        // ZX Spectrum, through ZXTune. AY-3-8912 trackers: 23,891 Modland files, of which this app
        // played 58 before -- and those 58 only because `.ay` is a name game-music-emu also uses.
        // Measured 2026-09-07: 72 of 72 sampled files played (`docs/PLAN_FORMATS.md` §7).
        // "ay" is deliberately absent from this group: it stays with game-music-emu, whose AY
        // support is the ZX Spectrum *snapshot* format rather than a tracker, and ZXTune's own
        // reader for it is the one plugin whose licence we cannot take.
        "pt3", "pt2", "pt1", "stc", "st1", "st3", "asc", "as0", "sqt", "stp", "psm", "ftc", "gtr",
        // Register dumps rather than trackers, and the same AY chip plays them back. "ym" was
        // listed with the Atari ST group from the start on the assumption that sc68 handled it; it
        // never did, and 4,961 Modland files sat in every index unopenable (`docs/STATUS.md` C20).
        // Vendoring lhasa made ZXTune's `ym_vtx` decoder buildable -- Modland's YM files are
        // LHA-packed -- and the measurement is 20 of 20 and 20 of 20 (`docs/PLAN_FORMATS.md` §8).
        //
        // Adding a name changes `fingerprint` and costs every stored index a re-download. "vtx"
        // buys 879 files that play, which is the side of that bargain worth taking; C20 argued
        // against paying the same price to *remove* rows.
        "ym", "vtx",
        // Commodore 64, through libsidplayfp. Identified by a four-byte magic, so these extensions
        // only decide what a folder scan picks up.
        "sid", "psid", "rsid",
        // Containers libopenmpt unpacks itself
        "mmcmp", "pp20", "xpk", "umx",
    ) + uadeExtensions

    /**
     * Names this build can play that **no catalogue carries**.
     *
     * **A separate set, and the separation is the whole point.** `extensions` is what a catalogue
     * index is judged against *and* what `fingerprint` is computed from, so a name added there
     * marks every stored index stale. Modland, ASMA, The Mod Archive and UnExoticA hold no MP3
     * between them, so `.mp3` in that list would cost a re-index to gain nothing
     * (`docs/BACKLOG.md` A29).
     *
     * A folder scan reads only names on these lists since 2026-09-29 (`MediaScanner.worthReading`,
     * A67) -- which is why an MP3 has to be here to be found in a scanned folder at all. This set is
     * also what decides whether a failure means "this app cannot play this format" or "this file is
     * broken".
     */
    val localOnlyExtensions: Set<String> = setOf("mp3")

    /**
     * Catalogue directories whose files nothing here plays, **whatever their names say**
     * (`docs/STATUS.md` C88). The index decides by name, and these names belong to other formats:
     * Deflemask's `.dmf` is X-Tracker's to libopenmpt, FamiTracker's `.ftm` is Face The Music, Music
     * Editor's old `.med` is not the MMD it expects. 3,718 files, none of which played on the
     * owner's phone or in the page. Their rows stay in the index, unoffered; the page's copy is the
     * `directory` rows of `web/src/formats.tsv`, and `SupportedFormatsFileTest` holds the two to one
     * list. SidMon 1's `.sid` is not here: the phone plays it, through UADE.
     */
    val refusedDirectories: Set<String> = setOf("Deflemask", "FamiTracker", "Music Editor")

    /** Filename prefixes used instead of extensions by several Amiga trackers. */
    val prefixes: Set<String> = setOf(
        // "ahx" and "hvl" are listed for symmetry with the extensions, though Modland files all
        // use the suffix form -- 1,389 and 44, none with a prefix. Costs nothing, and the archives
        // that do use prefixes are not all indexed yet.
        "ahx", "hvl",
        "mod", "med", "okt", "dbm", "digi", "stk", "sfx", "ice", "fc", "smod",
        "sndh",
    ) + uadePrefixes

    /**
     * **Prefixes for catalogue rows only** (`docs/STATUS.md` C148, 2026-12-02): AMP names every module
     * by its format first, `XM.Strap-on`, and these are the ones it uses that the app plays -- each
     * measured on Modland's files of that format renamed the AMP way, through the engine built from
     * this source and UADE (`scripts/probe-amp-prefixes.mjs`, `dist/evidence/c148/`). 54,000 of AMP's
     * modules were never offered for want of them.
     *
     * Not for a local file: there a first word is no evidence, and `it.jpg` or `far.txt` in a folder
     * must not become a tune (C135). FST, OSS, ABK and a few single files stay out: what they are on
     * AMP is not known here, or nothing was there to try.
     */
    val cataloguePrefixes: Set<String> get() = libopenmptCataloguePrefixes + uadeCataloguePrefixes + setOf("thx")

    private val libopenmptCataloguePrefixes = setOf(
        "xm", "it", "s3m", "mtm", "dmf", "669", "ptm", "stm", "ult", "mt2", "mptm", "far", "mdl", "dtm",
        "ams", "dsm", "plm", "amf", "gt2", "oct", "gmc", "st26", "ftm", "tcb", "fc13", "mm8", "sfx2",
    )

    /** Of those, the ones only UADE plays: offered, and playing once the replay routines are downloaded. */
    val uadeCataloguePrefixes: Set<String> = setOf(
        "dss", "bp", "bp3", "aon", "ml", "prt", "emod", "jam", "sa", "dmu", "dmu2", "sid2",
    )

    /**
     * A short label for what a file is, for the playlist row.
     *
     * The extension, upper-cased — `SAP`, `MOD`, `SPC`. Crude, and right nearly always: the backend
     * knows better but only after the file has been opened, and a row has to say something before
     * that. Amiga prefix names (`mod.title`) are handled the same way from the other end.
     */
    fun labelFor(fileName: String): String {
        val name = fileName.lowercase()
        val extension = name.substringAfterLast('.', "")
        if (extension.isNotEmpty() && extension in extensions) return extension.uppercase()
        val prefix = name.substringBefore('.', "")
        if (prefix.isNotEmpty() && name.contains('.') && (prefix in prefixes || prefix in cataloguePrefixes)) {
            return prefix.uppercase()
        }
        return extension.uppercase()
    }

    /**
     * What a tune is called when its file gives no title: the file's name without its format (B86).
     *
     * The format stands at the end, `time.xm`, or in front, `mdat.turrican`. **On AMP it is always in
     * front** ([formatFirst]) and nothing is taken from the end: there `IT.forget.it` ends in a word.
     * Elsewhere the end is asked first, as in [labelFor], and a `mod.` or `med.` left in front goes too:
     * `mod.boss final.mod`, `MED.negative ions.mmd2`. Only those, because in `ice.98k.mod` the ice is the
     * tune's, and the end only once, because in `forget.it.it` so is the first "it".
     */
    fun titleFrom(fileName: String, formatFirst: Boolean = false): String {
        val prefix = prefixOf(fileName)
        val inFront = prefix.isNotEmpty() && (prefix in prefixes || formatFirst && prefix in cataloguePrefixes)
        val extension = extensionOf(fileName)
        val atEnd = extension.isNotEmpty() && (extension in extensions || extension in localOnlyExtensions)
        val title = when {
            formatFirst && inFront -> fileName.substringAfter('.')
            atEnd -> fileName.substringBeforeLast('.').let {
                if (prefixOf(it) in setOf("mod", "med")) it.substringAfter('.').ifBlank { it } else it
            }
            inFront -> fileName.substringAfter('.')
            else -> fileName
        }
        return title.trim().ifEmpty { fileName }
    }

    /**
     * A short, stable digest of this list, for telling a stale index from a current one.
     *
     * An index — of a folder or of an online catalogue — is filtered at build time to names this
     * object accepts, so it is only as good as **this list** and the decoders together. Recording
     * the decoders alone is half the truth: adding five names for formats libopenmpt could already
     * play left every existing index missing 5,558 Modland files while reporting itself current,
     * because no decoder had changed.
     *
     * Order-independent and cheap, so adding a name here is all it takes to invalidate what the
     * name would have changed. It is a fingerprint, not a checksum: it only has to differ when the
     * list differs.
     */
    val fingerprint: String
        get() = fingerprintOf(extensions, prefixes, refusedDirectories, cataloguePrefixes)

    /** [fingerprint] of any lists: what a stored index is compared with (C148 added the last). */
    internal fun fingerprintOf(
        extensions: Collection<String>,
        prefixes: Collection<String>,
        refused: Collection<String>,
        cataloguePrefixes: Collection<String>,
    ): String = "names:%08x".format(
        (extensions.sorted() + "|" + prefixes.sorted() + "|" + refused.sorted() + "|" + cataloguePrefixes.sorted())
            .joinToString(",").hashCode()
    )

    /**
     * Whether a name is one this build claims **anywhere** — a catalogue or a local file.
     *
     * Used where the question is "should this have worked?": an MP3 that fails to open is a broken
     * file, not an unsupported format, and the app should say so.
     */
    fun looksPlayable(fileName: String): Boolean =
        inCatalogueIndex(fileName) ||
            fileName.lowercase().substringAfterLast('.', "") in localOnlyExtensions

    /**
     * Whether a name earns a row in a downloaded catalogue index.
     *
     * **The narrower question, and the one `fingerprint` is about.** Half a million Modland paths
     * are filtered through this; a name that no archive carries only costs disk and a re-index.
     */
    fun inCatalogueIndex(fileName: String): Boolean =
        extensionOf(fileName) in extensions || prefixOf(fileName) in prefixes

    /**
     * Whether a catalogue row is offered: its name is one this build claims, and the directory the
     * archive files it under is not one whose files are known to be something else (C88). What a
     * stored index is written with and re-decided by -- `CatalogueStore` asks this and nothing else.
     */
    fun offeredInCatalogue(format: String, fileName: String): Boolean =
        format !in refusedDirectories && (inCatalogueIndex(fileName) || prefixOf(fileName) in cataloguePrefixes)

    /**
     * The two halves a name is judged by, **kept apart from the judging**.
     *
     * A catalogue index stores these beside every row and decides playability from them at read
     * time (`docs/ROADMAP_FORMATS.md` step 0). That is the whole point: they depend on the
     * *filename* and not on this list, so adding a format re-decides 516,107 stored rows with one
     * `UPDATE` — 228ms, measured — instead of asking every user to download Modland's 40 MB again.
     *
     * Empty when there is none, and empty is in neither set, so an empty answer is simply not a
     * match. `mod.title` has a prefix and no extension worth having; `tune.mod` the reverse; a name
     * with no dot at all has neither.
     */
    fun extensionOf(fileName: String): String =
        fileName.lowercase().substringAfterLast('.', "")

    fun prefixOf(fileName: String): String {
        val name = fileName.lowercase()
        return if (name.contains('.')) name.substringBefore('.', "") else ""
    }
}
