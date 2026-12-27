// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import android.provider.OpenableColumns
import android.text.format.DateUtils
import com.przunk.protracktor.Appearance
import android.net.ConnectivityManager
import com.przunk.protracktor.R
import com.przunk.protracktor.data.CatalogueStore
import com.przunk.protracktor.data.CatalogueSummary
import com.przunk.protracktor.data.FavouriteStore
import com.przunk.protracktor.data.GrantedFolder
import com.przunk.protracktor.data.HistoryStore
import com.przunk.protracktor.data.IndexedFile
import com.przunk.protracktor.data.LibraryIndexStore
import com.przunk.protracktor.data.LibraryStore
import com.przunk.protracktor.data.SavedPlayerState
import com.przunk.protracktor.data.SongLengthStore
import com.przunk.protracktor.data.DatabasePreparation
import com.przunk.protracktor.data.Md5
import com.przunk.protracktor.data.SongDbMetadata
import com.przunk.protracktor.data.TrackMetadataStore
import com.przunk.protracktor.engine.NativeData
import com.przunk.protracktor.engine.NativeEngine
import com.przunk.protracktor.engine.OutputRecovery
import com.przunk.protracktor.net.Catalogue
import com.przunk.protracktor.net.CatalogueRetention
import com.przunk.protracktor.net.Amp
import com.przunk.protracktor.net.ModArchive
import com.przunk.protracktor.net.Modland
import com.przunk.protracktor.net.RemoteFiles
import com.przunk.protracktor.net.WebRemote
import com.przunk.protracktor.net.Sc68Replays
import com.przunk.protracktor.net.UadePlayers
import com.przunk.protracktor.net.UnExoticA
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlaybackController private constructor(private val context: Context) {

    private val nativeReady = kotlinx.coroutines.CompletableDeferred<Unit>()

    companion object {
        @Volatile private var instance: PlaybackController? = null

        /** Alarm delivery must not initialize the ordinary player or its database. */
        internal fun pauseExistingForAlarm() { instance?.interruptForAlarm() }

        /** A stale scan notification must not start playback or open a database. */
        internal fun stopExistingScan() { instance?.stopScan() }

        fun get(context: Context): PlaybackController =
            instance ?: synchronized(this) {
                com.przunk.protracktor.crash.CrashReports.install(context)
                instance ?: PlaybackController(context.applicationContext).also { instance = it }
            }

        // Fast enough that a progress bar does not visibly step, slow enough to be free.
        private const val POLL_INTERVAL_MS = 200L

        /** How often the background metadata pass looks to see whether the user has stopped. */
        private const val IDLE_CHECK_MS = 500L

        /** Between files, so resolving hundreds does not saturate a network share. */
        private const val RESOLVE_GAP_MS = 120L

        /** Recognised by the UI, which turns it into the localised label on the snackbar action. */
        const val UNDO = "undo"

        /**
         * Which archive catalogue a reference belongs to, if any.
         *
         * Asked of the catalogue list rather than matched against one name: every archive catalogue
         * uses its own id as the scheme, so a hard-coded prefix here would need editing for each new
         * one -- and the one after that would be added without anybody noticing this line existed.
         */

        /**
         * How far ahead Random decides and fetches.
         *
         * Three rather than "a few": each one is a file fetched for a tune that may never be
         * played, and on a metered connection that is the cost of the feature. Three covers the
         * gap between tracks at the speeds measured (`docs/ARCHITECTURE.md` §8) without turning one
         * listen into a handful of downloads.
         */
        private const val READ_AHEAD = 3

        /**
         * How many times over to draw, so repeats can be dropped and enough still remain.
         *
         * Four is not measured, and does not need to be: the cost is a `LIMIT 12` where a `LIMIT 3`
         * would do, against a query that already sorts the whole scope by a generated key
         * (`docs/review-round-8.md` R7). If the pool is wide enough for repeats to be rare the
         * extra rows are thrown away, and if it is narrow enough for them to be common this is what
         * stops the dice looping over the same handful.
         */
        private const val OVERDRAW = 4
    }

    // Main.immediate so a press and the state change it causes land in the same frame; the work
    // itself moves to IO where it belongs.
    /** Text the player makes is in the app's language, not the phone's (RV-B004). */
    private val localized: Context get() = com.przunk.protracktor.AppLocale.localized(context)

    // One failure path for everything launched here (RV-B014): reported, not fatal.
    private val scope = ControllerFailures.scope(::reportFailure)

    private fun reportFailure(failure: Exception) {
        android.util.Log.e("Protracktor", "Unhandled failure in the player's work", failure)
        val said = localized.getString(
            if (ControllerFailures.isStorage(failure)) R.string.notice_failed_storage else R.string.notice_failed,
            failure.javaClass.simpleName,
        )
        // The UI state is written on the main thread only; the failure may come from any.
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            _state.update { it.copy(message = Message(said, failure = true)) }
        }
    }

    /**
     * For work nobody asked for: identifying tracks in the background, and scanning a library.
     *
     * **`Dispatchers.IO` is the wrong tool for this.** Its threads run at default priority, so
     * opening a decoder — which is real CPU work, and for sc68 means building a 68000 emulator —
     * competes with the UI thread on equal terms. On a phone that is a list which stutters for as
     * long as the work runs — the first twenty seconds after launch, when a library is scanned.
     *
     * A single thread at `THREAD_PRIORITY_BACKGROUND` puts this in Android's background cgroup,
     * where it gets a small share of the processor and *cannot* starve drawing however long it
     * takes. One thread rather than a pool, because these tasks are sequential by nature and two of
     * them would only contend with each other.
     */
    /** A folder scan's side-by-side opens (A67), at the background priority the single lane has. */
    private val scanWork = Executors.newFixedThreadPool(IncrementalScan.PARALLEL) { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, "protracktor-scan")
    }.asCoroutineDispatcher()

    private val backgroundWork = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, "protracktor-background")
    }.asCoroutineDispatcher()

    private val _state = MutableStateFlow(PlayerUiState(
        stereoMix = Appearance.stereoMix(context),
        balance = Appearance.balance(context),
        trackVolume = Appearance.trackVolume(context),
        floatingControlsEnabled = Appearance.floatingControlsEnabled(context),
        cacheAhead = Appearance.cacheAhead(context),
        shareAudioMinutes = Appearance.shareAudioMinutes(context),
    ))
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    /**
     * "Look here" — a row index the playlist should scroll to.
     *
     * An event rather than state: scrolling somewhere is something that happens once, and a value
     * left sitting in state would scroll again on every recomposition that touched it. Extra buffer
     * capacity with DROP_OLDEST so an emit never suspends and never queues a stale destination.
     */
    private val _reveal = MutableSharedFlow<Int>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val reveal: SharedFlow<Int> = _reveal.asSharedFlow()

    /**
     * Asks the UI to show Browse at whatever [BrowseState] now says.
     *
     * An event rather than a flag, because "show it" happens once. The browse sheet normally resets
     * to the top when it opens; this exists so a jump can put it somewhere first.
     */
    private val _showBrowse = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val showBrowse: SharedFlow<Unit> = _showBrowse.asSharedFlow()

    /**
     * A share the UI should put in front of the user.
     *
     * Emitted rather than started here: choosing an app is an activity, and this class holds the
     * application context. Preparing what is shared is work with a network fetch in it, and belongs
     * on this side; showing the chooser does not.
     */
    private val _share = MutableSharedFlow<Intent>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val share: SharedFlow<Intent> = _share.asSharedFlow()

    /** Asks the UI for a pairing code. Emitted when "to browser" is pressed and none is stored. */
    private val _scan = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val scan: SharedFlow<Unit> = _scan.asSharedFlow()

    /**
     * Whether a browser is paired, read once at start-up.
     *
     * It decides an icon, which has to be right from the first frame. An in-memory flag set only
     * once something has been sent would leave a *paired* app showing a QR code until the first
     * press. Reading the stored pairing here costs one preference lookup at construction.
     */
    private val pairedAtStart = Appearance.pairedEndpoint(context) != null

    private val _browse = MutableStateFlow(
        BrowseState(pairedBrowser = pairedAtStart, webPlayer = Appearance.webPlayer(context),
            randomUnheard = Appearance.randomUnheard(context)),
    )
    val browse: StateFlow<BrowseState> = _browse.asStateFlow()

    /** The open module. Owned here because native memory is invisible to the garbage collector. */
    private var track: NativeEngine.Track? = null

    /**
     * HVSC's lengths for the open file, one per tune, or empty when it did not supply any.
     *
     * Kept because the backend cannot be asked twice. libsidplayfp reports no length at all — the
     * database is the only source — so a subsong switch must not clear the duration and wait for a
     * backend that will never answer: tune two onwards would show no length and play for ever.
     */
    private var openSongLengths: List<Double> = emptyList()

    /** The open file's MD5, for recording a length learnt while it plays (A50). */
    private var openMd5: String = ""
    /** The subsong the open file started at: its length is the one a list row shows (B77). */
    private var openStartSubsong: Int = 0

    /**
     * What the metadata database said about the open **file**, kept for a subsong switch.
     *
     * Its fields are keyed on the file's hash, so they go on applying when the tune inside changes;
     * the tune's own description is re-read and wins wherever it has something to say.
     */
    private var openMetadata: com.przunk.protracktor.data.SongDbMetadata.Entry? = null

    /**
     * Whether the audio path has already been complained about this session.
     *
     * Once is a diagnosis; once per track is a nuisance, and the answer cannot change while the app
     * runs — it is a property of the device's audio stack, not of the tune.
     */
    private var reportedSampleRate = false

    /** Set by a subsong switch, cleared by the poll that re-reads the new tune's description. */
    private var describeAgain = false

    /**
     * The in-flight open. Cancelled before a new one starts, because two quick presses of next
     * would otherwise run two opens, and the second would overwrite `track` without closing the
     * first — leaving a stream playing with nobody holding it.
     */
    private var openJob: Job? = null

    private var scanJob: Job? = null

    /** The background metadata pass. Cancelled and restarted whenever the track list changes. */
    private var resolveJob: Job? = null
    private var lengthJob: Job? = null
    /** Rows the length pass has read this session and found nothing for: not read again at every change. */
    private val lengthLookedUp = HashSet<String>()

    /**
     * What the first playlist is called, and what an unnamed one falls back to.
     *
     * Read from resources rather than held as a constant, because it is the first word a new
     * install shows and it was English on a Polish phone. Only ever used when a name is *created*:
     * the name is then the user's data, and switching the app's language does not rename what
     * somebody may have renamed themselves.
     */
    private val defaultPlaylistName: String get() = localized.getString(R.string.playlist_default_name)

    private val store = LibraryStore(context)
    private val catalogues = CatalogueStore(context)
    // **A library that arrives late still marks its tunes** (on the phone): the download outlives a
    // tap that moved on, and without this the marks stayed off until the list was next reloaded.
    private val remoteFiles = RemoteFiles(context, onStored = { url ->
        if (Companions.isUsfLibraryName(url)) refreshOnPhone()
    })
    private val trackFileAccess = AndroidTrackFileAccess(context.contentResolver, remoteFiles)
    private val trackFiles = TrackFiles(trackFileAccess, backgroundWork, ::refreshOnPhone)
    private val loudnessProfiles = LoudnessProfiles(java.io.File(context.cacheDir,"loudness-v2"))
    private val loudnessPreparation = LoudnessPreparation(loudnessProfiles,
        { NativeEngine.backendsFingerprint() }) { bytes, name, companions, subsong, width, vblank, cancelled ->
        NativeEngine.measureLoudness(bytes, name, companions, subsong, width, vblank, cancelled)
    }
    private var loudnessBase: String? = null
    /** The open file's bytes, kept so another of its tunes can be measured before it plays. */
    private data class LoudnessSource(val bytes: ByteArray, val name: String,
        val companions: List<Pair<String, ByteArray>>, val vblank: Boolean)
    private var loudnessSource: LoudnessSource? = null
    private var loudnessSubsong = 0
    private var loudnessWidth = 100
    private var loudnessJob: Job? = null
    private val readAhead = PlaybackReadAhead(scope) { ref ->
        val bytes=trackFiles.read(ref)
        if (bytes != null && (_state.value.trackVolume.adjusts || Companions.isUsf(bytes))) {
            val companions = try { trackFiles.companions(ref, bytes) }
            catch (_: TrackFiles.UsfLibraryTooLarge) { return@PlaybackReadAhead null }
            if (_state.value.trackVolume.adjusts) {
                val width = _state.value.stereoMix.widthPercent
                withContext(Dispatchers.IO) { loudnessPreparation.prepare(bytes, ref.fileNameOrTitle, companions, -1, width, trackFiles.vblank(ref)) }
            }
            if (Companions.isUsf(bytes)) refreshOnPhone()
        }
        bytes
    }

    private fun rememberLoudness() {
        val base=loudnessBase ?: return
        val profile=track?.loudnessProfile() ?: return
        val key=LoudnessProfiles.key(base,loudnessSubsong,loudnessWidth)
        scope.launch(Dispatchers.IO) { loudnessProfiles.write(key,profile) }
    }

    private fun closeCurrentTrack() {
        loudnessJob?.cancel(); loudnessJob=null
        wholeSongJob?.cancel(); wholeSongJob=null
        subsongNormalization.cancel()
        rememberLoudness()
        track?.close(); track=null; loudnessBase=null; loudnessSource=null
    }

    private val subsongNormalization = SubsongNormalization(
        scope = scope,
        worker = Dispatchers.IO,
        silence = { track?.stop() },
        prepare = { index, width ->
            val (bytes, name, companions, vblank) = loudnessSource ?: return@SubsongNormalization null
            try { loudnessPreparation.prepare(bytes, name, companions, index, width, vblank).profile }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
        },
        width = { loudnessWidth },
        switch = { index, profile ->
            track?.let { open ->
                // Configured while the stream is stopped, so the first callback of the new tune
                // applies it from its first sample instead of ramping up from the fallback.
                open.setNormalization(_state.value.trackVolume, profile)
                open.selectSubsong(index)
                loudnessSubsong = index
                measureWholeSong()
            }
        },
    )

    private fun refreshNormalization() {
        loudnessJob?.cancel()
        wholeSongJob?.cancel()
        val open=track ?: return
        val volume=_state.value.trackVolume
        val enabled=volume.adjusts
        open.setNormalization(volume)
        val base=loudnessBase ?: return
        val subsong=loudnessSubsong
        val width=loudnessWidth
        if (!enabled) return
        loudnessJob=scope.launch {
            val profile=withContext(Dispatchers.IO) { loudnessProfiles.read(LoudnessProfiles.key(base,subsong,width)) }
            if (track === open && loudnessBase==base && loudnessSubsong==subsong && loudnessWidth==width &&
                _state.value.trackVolume==volume) {
                open.setNormalization(volume,profile)
                measureWholeSong()
            }
        }
    }

    private var wholeSongJob: Job? = null

    /** A quiet intro can hide both the typical level and the highest peaks. */
    private fun measureWholeSong() {
        wholeSongJob?.cancel()
        val volume = _state.value.trackVolume
        if (!volume.adjusts) return
        val open=track ?: return
        val (bytes,name,companions,vblank)=loudnessSource ?: return
        if (!SupportedFormats.safeBesidePlayback(name)) return
        val base=loudnessBase ?: return
        val subsong=loudnessSubsong
        val width=loudnessWidth
        wholeSongJob=scope.launch {
            val profile=withContext(Dispatchers.IO) { loudnessPreparation.whole(bytes,name,companions,subsong,width,vblank) }
                ?: return@launch
            if (track === open && loudnessBase==base && loudnessSubsong==subsong && loudnessWidth==width &&
                _state.value.trackVolume==volume) open.setNormalization(volume,profile)
        }
    }
    private val browseCache = BrowseCache(
        files = object : BrowseCache.Files {
            override fun isCached(url: String) = remoteFiles.isCached(url)
            override suspend fun isTrackCached(url: String, usf: TrackFiles.UsfCacheCheck): Boolean {
                if (!isCached(url)) return false
                if (!Companions.isUsfName(Uri.decode(url.substringBefore('?').substringBefore('#')))) return true
                nativeReady.await()
                return trackFiles.completeUsfCache(url, usf)
            }
            override fun hasArchive(catalogueId: String) =
                remoteFiles.archiveFile(catalogueId).let { it.exists() && it.length() > 0 }
            override suspend fun fetch(url: String) = remoteFiles.fetch(url) != null
            override suspend fun readLibrary(url: String, maxBytes: Int, cacheOnly: Boolean): ByteArray? =
                if (cacheOnly) remoteFiles.cachedBytes(url, maxBytes) else remoteFiles.fetchBounded(url, maxBytes)

            override suspend fun fetch(url: String, libraries: suspend (String, Int) -> ByteArray?): Boolean {
                val bytes = remoteFiles.fetch(url) ?: return false
                if (!Companions.isUsf(bytes)) return true
                nativeReady.await()
                return try {
                    trackFiles.usfCompanions(url, bytes, readRemote = libraries).complete && trackFiles.completeUsfCache(url)
                } catch (_: TrackFiles.UsfLibraryTooLarge) {
                    false
                }
            }
            override fun ampModuleId(path: String) = remoteFiles.ampModuleIds.idFor(path)
        },
        networkIsMetered = ::networkIsMetered,
        progress = object : BrowseCache.Progress {
            override fun clear() {
                _browse.update { it.copy(aheadFetching = emptySet()) }
            }
            override fun started(url: String) {
                _browse.update { it.copy(aheadFetching = it.aheadFetching + url) }
            }
            override fun finished(url: String, cached: Boolean) {
                _browse.update {
                    it.copy(
                        aheadFetching = it.aheadFetching - url,
                        cachedHere = if (cached) it.cachedHere + url else it.cachedHere,
                    )
                }
            }
        },
    )
    private val songLengths = SongLengthStore(context)
    private val songDbLengths = com.przunk.protracktor.data.SongDbLengthStore(context)
    private val learnedLengths = com.przunk.protracktor.data.LearnedLengthStore(context)
    private val trackMetadata = TrackMetadataStore(context)
    private val favourites = FavouriteStore(context)

    private val history = HistoryStore(context)
    private val fileTitleStore = com.przunk.protracktor.data.FileTitleStore(context)
    /** Which set of decoders answers for a file, once the engine is there to say (B85). */
    private val decoders = kotlinx.coroutines.CompletableDeferred<Int>()
    private val openForTitle = OpenForTitle(java.io.File(context.noBackupFilesDir, "open-for-title"))
    private val fileTitles = FileTitles(
        known = { ids ->
            history.presentationAmong(ids.toSet()).filterValues { it.title.isNotBlank() }.keys +
                fileTitleStore.readAmong(ids, decoders.await())
        },
        read = ::readFileTitle,
        keep = { found -> fileTitleStore.keep(found, decoders.await()) },
        learned = { ids -> _state.update { it.copy(justLearned = JustLearned.adding(it.justLearned, ids)) } },
        opening = _state.map { it.loadingTrack }.stateIn(scope, SharingStarted.Eagerly, false),
        elapsedRealtime = SystemClock::elapsedRealtime,
        failed = { android.util.Log.w("Protracktor", "Reading titles from files failed", it) },
    )
    private val listening = ListeningSession(SystemClock::elapsedRealtime)
    private var listeningTrack: TrackRef? = null
    private val historyWrites = HistoryWrites(
        scope = scope,
        record = { ref ->
            history.record(ref.id, ref.title, ref.subtitle, ref.fileNameOrTitle, ref.author, ref.sizeBytes,
                ref.lengthMs, ref.subsongs)
        },
        qualify = history::qualify,
        erase = history::clear,
        failed = { android.util.Log.w("Protracktor", "History write failed", it) },
    )
    private val libraryIndex = LibraryIndexStore(context)
    private val localFolders = LocalFolderBrowser(
        scope = scope,
        store = object : LocalFolderBrowser.Store {
            override suspend fun grantedFolders() = store.grantedFolders()
            override suspend fun rememberFolder(folder: GrantedFolder) { store.rememberFolder(folder) }
            override suspend fun forgetFolder(uri: String) { store.forgetFolder(uri) }
            override suspend fun forgetIndex(uri: String) { libraryIndex.forgetFolder(uri) }
            override suspend fun tracksIn(uri: String) = libraryIndex.tracksIn(uri)
            override suspend fun isStale(uri: String, fingerprint: String) = libraryIndex.isStale(uri, fingerprint)
        },
        access = AndroidFolderAccess(context),
        browse = _browse,
        backendFingerprint = { NativeEngine.backendsFingerprint() },
        startScan = ::scanFolder,
    )

    private val catalogueBrowser = CatalogueBrowser(
        scope = scope,
        indexes = object : CatalogueBrowser.Indexes {
            override suspend fun hasSongLengths() = songLengths.any()
            override suspend fun hasTrackMetadata() = trackMetadata.any()
            override suspend fun hasSongDbLengths() = songDbLengths.any()
            override suspend fun summaries() = catalogues.summaries()
            override suspend fun songLengthCount() = songLengths.count()
            override suspend fun trackMetadataCount() = trackMetadata.count()
            override suspend fun songDbLengthCount() = songDbLengths.count()
            override suspend fun playableFavourites() = favourites.playableCount()
            override suspend fun listedFavourites() = favourites.count()
            override suspend fun platformCounts() = catalogues.platformCounts()
            override suspend fun formats(catalogueId: String) = catalogues.formats(catalogueId)
            override suspend fun authors(catalogueId: String, format: String) =
                catalogues.authors(catalogueId, format)
            override suspend fun tracks(catalogueId: String, format: String, author: String) =
                catalogues.tracks(catalogueId, format, author)
            override suspend fun hasGroup(catalogueId: String, format: String, author: String) =
                catalogues.hasGroup(catalogueId, format, author)
            override suspend fun authorsOfAmpFolders(format: String, folders: Set<String>) =
                catalogues.authorsOfAmpFolders(format, folders)
        },
        files = AndroidCatalogueStorage(context, remoteFiles),
        state = CatalogueBrowseState(_browse),
        backends = { NativeEngine.backendsFingerprint() },
    )

    private val savedPlaces = SavedPlaces(
        scope = scope,
        store = com.przunk.protracktor.data.SavedPlacesStore(context),
        availability = catalogueBrowser::savedPlaceRows,
        resolve = catalogueBrowser::resolveSavedPlace,
        show = catalogueBrowser::showSavedPlace,
        isShowingList = { _browse.value.domain == BrowseDomain.SAVED },
        notice = { notice -> say(Message(localized.getString(when (notice) {
            SavedPlaces.Notice.SAVED -> R.string.saved_place_added
            SavedPlaces.Notice.ALREADY_SAVED -> R.string.saved_place_exists
            SavedPlaces.Notice.REMOVED -> R.string.saved_place_removed
            SavedPlaces.Notice.FAILED -> R.string.saved_place_failed
            SavedPlaces.Notice.UNAVAILABLE -> R.string.saved_place_unavailable
        }))) },
        removed = { undo -> say(Message(
            localized.getString(R.string.saved_place_removed),
            actionLabel = if (undo != null) UNDO else null,
            action = undo,
        )) },
    )
    val savedPlacesState get() = savedPlaces.state

    fun saveCurrentPlace() {
        val current = _browse.value
        val key = current.saveablePlace() ?: return
        savedPlaces.save(SavedPlace(key, requireNotNull(current.openCatalogue).displayName, System.currentTimeMillis()))
    }
    fun removeSavedPlace(key: SavedPlaceKey) = savedPlaces.remove(key)
    fun openSavedPlace(key: SavedPlaceKey) = savedPlaces.open(key)
    fun refreshSavedPlaces() = savedPlaces.refresh()

    private val playlistText = AndroidPlaylistText(context)
    private val playlistSession = PlaylistSession(
        scope = scope,
        store = object : PlaylistSession.Store {
            override suspend fun loadPlayerState() = store.loadPlayerState()
            override suspend fun savePlayerState(saved: SavedPlayerState) = store.savePlayerState(saved)
            override suspend fun playlists() = store.playlists()
            override suspend fun defaultPlaylistId(name: String) = store.defaultPlaylistId(name)
            override suspend fun tracksIn(id: Long) = store.tracksIn(id)
            override suspend fun replaceTracks(id: Long, tracks: List<TrackRef>) = store.replaceTracks(id, tracks)
            override suspend fun createPlaylist(name: String) = store.createPlaylist(name)
            override suspend fun renamePlaylist(id: Long, name: String) = store.renamePlaylist(id, name)
            override suspend fun deletePlaylist(id: Long) = store.deletePlaylist(id)
        },
        state = PlaylistSessionState(_state, _browse, playlistText::message),
        defaultPlaylistName = { defaultPlaylistName },
        stopPlayback = ::stopPlayback,
        resolveMetadataInBackground = ::resolveMetadataInBackground,
    )
    private val playlistTransfer = PlaylistTransfer(
        scope = scope,
        store = object : PlaylistTransfer.Store {
            override suspend fun tracksIn(id: Long) = store.tracksIn(id)
            override suspend fun allTracks() = store.allTracks()
            override suspend fun findByFile(name: String, size: Long) = libraryIndex.findByFile(name, size)
            override suspend fun createPlaylist(name: String) = store.createPlaylist(name)
            override suspend fun replaceTracks(id: Long, tracks: List<TrackRef>) = store.replaceTracks(id, tracks)
        },
        files = AndroidPlaylistFiles(trackFileAccess, remoteFiles),
        ui = object : PlaylistTransfer.Ui {
            override fun exportSelection(): PlaylistTransfer.ExportSelection {
                val current = _state.value
                return PlaylistTransfer.ExportSelection(current.activePlaylistId, current.queue.tracks, current.playlists)
            }
            override suspend fun refreshPlaylists() {
                _state.update { it.copy(playlists = store.playlists()) }
            }
            override fun say(notice: PlaylistTransfer.Notice) {
                this@PlaybackController.say(playlistText.message(notice))
            }
            override fun share(uri: String, subject: String) {
                _share.tryEmit(AndroidPlaylistFiles.shareIntent(uri, subject))
            }
        },
        names = {
            PlaylistTransfer.Names(localized.getString(R.string.playlist_default_export_name),
                localized.getString(R.string.playlist_default_import_name))
        },
    )

    private val librarySearch = LibrarySearch(object : LibrarySearch.Sources {
        override suspend fun searchLocal(query: String, limit: Int, platforms: Set<String>) =
            libraryIndex.search(query, limit, platforms)

        override suspend fun playlistTracks() = store.tracksInPlaylists().filter {
            Amp.access.enabled || !it.id.startsWith("amp://")
        }

        override suspend fun searchCatalogues(query: String, ids: Set<String>, limit: Int, platforms: Set<String>) =
            catalogues.search(query, ids, limit, platforms).map(CatalogueTracks::referenceOf)

        override suspend fun searchLive(query: String) = ModArchive.search(query)

        override suspend fun countLocal(query: String, platforms: Set<String>) = libraryIndex.countMatches(query, platforms)

        override suspend fun countCatalogues(query: String, ids: Set<String>, platforms: Set<String>) =
            catalogues.countMatches(query, ids, platforms)
    })

    private val recentSearchHistory = RecentSearchHistory(com.przunk.protracktor.data.RecentSearchPreferences(context))
    val recentSearches get() = recentSearchHistory.queries

    private val browseWorkflow = BrowseWorkflow(
        scope = scope,
        browse = _browse,
        search = librarySearch,
        onSubmitted = recentSearchHistory::record,
        onSearchFailed = { failure ->
            android.util.Log.w("Protracktor", "Search failed", failure)
            val text = localized.getString(R.string.notice_search_failed)
            _state.update { it.copy(message = Message(text, failure = true)) }
        },
        actions = object : BrowseWorkflow.Actions {
            override fun refreshFolders() = localFolders.refreshFolders()
            override fun refreshCatalogues() = catalogueBrowser.refreshCatalogues()
            override fun refreshPlatformCounts() = catalogueBrowser.refreshPlatformCounts()
            override fun refreshFavouriteCount() = catalogueBrowser.refreshFavouriteCount()
            override fun openHistory() = this@PlaybackController.openHistory()
            override fun openSavedPlaces() = savedPlaces.refresh()
            override fun openFormat(format: String) = catalogueBrowser.openFormat(format)
            override fun openCatalogue(summary: CatalogueSummary) = catalogueBrowser.openCatalogue(summary)
            override fun localLevel(state: BrowseState, at: String) = localFolders.levelOf(state, at)
        },
        onLiveResult = { live ->
            when (live) {
                is ModArchive.Outcome.NotReached ->
                    _state.update { it.copy(message = Message(localized.getString(R.string.notice_modarchive_unreachable), failure = true)) }
                is ModArchive.Outcome.Unreadable ->
                    _state.update { it.copy(message = Message(localized.getString(R.string.notice_modarchive_unreadable), failure = true)) }
                is ModArchive.Outcome.Found -> Unit
            }
        },
    )

    private val downloadText = AndroidDownloadText(context)

    private val libraryDownloads = LibraryDownloads(
        scope = scope,
        sources = StoreDownloadSources(remoteFiles, catalogues, songLengths, trackMetadata, songDbLengths, favourites),
        ui = object : LibraryDownloads.Ui {
            override fun begin(key: String, label: String) = beginDownload(key, label)
            override fun end(key: String) = endDownload(key)
            override suspend fun catalogueStored() {
                _browse.update { it.copy(catalogues = catalogues.summaries()) }
            }
            override fun songLengthsStored(count: Int) {
                _browse.update { it.copy(songLengthCount = count) }
            }
            override fun trackMetadataStored(metadataCount: Int, lengthCount: Int) {
                _browse.update { it.copy(trackMetadataCount = metadataCount, songDbLengthCount = lengthCount) }
            }
            override fun favouritesStored(playable: Int, listed: Int) {
                _browse.update { it.copy(favouriteCount = playable, favouritesListed = listed) }
            }
            override fun say(message: Message) = this@PlaybackController.say(message)
            override fun refreshCatalogues() = this@PlaybackController.refreshCatalogues()
            override fun refreshPlatformCounts() = this@PlaybackController.refreshPlatformCounts()
        },
        text = downloadText,
    )

    private val replayDownloads = ReplayDownloads(
        scope = scope,
        backgroundWork = backgroundWork,
        native = object : ReplayDownloads.Native {
            override suspend fun downloadSc68(onProgress: (Int, Int) -> Unit) =
                Sc68Replays.download(context, onProgress)
            override suspend fun downloadUade(onProgress: (Int, Int) -> Unit) =
                UadePlayers.download(context, onProgress)
            override fun adoptSc68() { NativeData.adoptDownloadedReplays(context) }
            override fun configureUade() {
                val version = context.packageManager
                    .getPackageInfo(context.packageName, 0).longVersionCode.toString()
                this@PlaybackController.configureUade(version)
            }
        },
        ui = object : ReplayDownloads.Ui {
            override fun begin(key: String, label: String) = beginDownload(key, label)
            override fun end(key: String) = endDownload(key)
            override fun progress(key: String, label: String) {
                _browse.update { it.copy(indexing = it.indexing + (key to label)) }
            }
            override fun say(message: Message) = this@PlaybackController.say(message)
            override fun refreshCatalogues() = this@PlaybackController.refreshCatalogues()
        },
        text = downloadText,
    )

    private val maintenanceText = AndroidMaintenanceText(context)
    private val libraryMaintenance = LibraryMaintenance(
        scope = scope,
        backgroundWork = backgroundWork,
        store = object : LibraryMaintenance.Store {
            override suspend fun clearIndex(catalogueId: String) { catalogues.clearIndex(catalogueId) }
            override suspend fun clearFavourites() { favourites.clear() }
            override suspend fun clearSongLengths() { songLengths.clear() }
            override suspend fun clearTrackMetadata() { trackMetadata.clear() }
            override suspend fun clearSongDbLengths() { songDbLengths.clear() }
            override suspend fun clearFileTitles() { fileTitleStore.clear(); fileTitles.forget() }
        },
        files = AndroidMaintenanceFiles(context, remoteFiles),
        state = LibraryMaintenanceState(_state, _browse, maintenanceText::message),
        native = object : LibraryMaintenance.Native {
            override fun installedVersion() = context.packageManager
                .getPackageInfo(context.packageName, 0).longVersionCode.toString()
            override fun configureUade(version: String) = this@PlaybackController.configureUade(version)
        },
        ui = object : LibraryMaintenance.Ui {
            override fun beginDownload(key: String, label: String) = this@PlaybackController.beginDownload(key, label)
            override fun endDownload(key: String) = this@PlaybackController.endDownload(key)
            override fun refreshOnPhone() = this@PlaybackController.refreshOnPhone()
            override fun refreshCatalogues() = this@PlaybackController.refreshCatalogues()
            override fun leaveFavourites() = setRandomScope(RandomScope.Everything)
        },
        text = maintenanceText,
    )

    private val audioFocus = AudioFocus(
        context = context,
        onPause = { pause() },
        onDuck = { gain -> track?.setGain(gain) },
    )

    /**
     * What Random has played, and where in it we are.
     *
     * Random needs its own history: "previous" during Random has to mean the previous random pick,
     * not the previous row of a playlist the user is not listening to.
     */
    private val randomHistory = RandomHistory()
    private var randomSession = 0L
    /**
     * Which playback is current: every start, stop and change of what plays moves it on.
     *
     * **Moving it on calls off a draw under way** (B76). The draw already dropped its result when this
     * moved, but its flag stayed up -- and with it a changed filter's "draw again", which then put a
     * new Random list in place of the music chosen meanwhile, and a tune's end waited for nothing.
     */
    private var playbackEpoch = 0L
        set(value) {
            field = value
            cancelRoll()
        }

    /** Read-ahead remains invisible; only the played record and its cursor reach the view. */
    private fun publishRandomPicks() {
        _state.update { it.copy(randomPicks = randomHistory.playedPicks, randomIndex = randomHistory.cursor) }
    }

    init {
        com.przunk.protracktor.alarms.api.MusicAlarms.warmUp(context)
        savedPlaces.refresh()
        scope.launch {
            _browse.map { it.catalogues }.distinctUntilChanged().collect {
                if (savedPlaces.state.value.rows.isNotEmpty()) savedPlaces.refresh()
            }
        }
        // Before anything can be opened: sc68 reads its replay binaries from a path, and an asset
        // inside an APK does not have one.
        // Once at start-up, so an installation that grew past the ceiling before the limit existed
        // converges on it instead of staying over forever. Nothing is in use yet, which is exactly
        // why this is the cheapest moment to do it.
        scope.launch(Dispatchers.IO) { runCatching { remoteFiles.enforceBudget() } }

        HistoryPresentationReads(
            scope = scope,
            ids = combine(
                // The tunes found below a level are rows on screen like the level's own (B61).
                _browse.map { it.tracks + it.below?.tracks.orEmpty() }.distinctUntilChanged()
                    .map { it.mapTo(mutableSetOf()) { row -> row.id } },
                _state.map { it.randomPicks }.distinctUntilChanged().map { it.mapTo(mutableSetOf()) { row -> row.id } },
            ) { browseIds, randomIds -> browseIds + randomIds },
            revision = historyWrites.revision,
            titles = fileTitles.revision,
            query = { ids -> HistoryPresentation.merge(history.presentationAmong(ids), fileTitleStore.among(ids)) },
            show = { rows ->
                _state.update { it.copy(
                    listenedIds = rows.filterValues { row -> row.listened }.keys,
                    learnedTitles = rows.mapValues { row -> row.value.title }.filterValues { title -> title.isNotBlank() },
                    learnedLengths = rows.mapValues { row -> row.value.lengthMs }.filterValues { length -> length > 0 },
                ) }
            },
            failed = { android.util.Log.w("Protracktor", "History presentation read failed", it) },
        )

        // **An opened Modland folder fetches its tracks ahead** (A55). One place decides, from the
        // folder on screen and the setting: a new folder, a left one, or a changed setting cancels
        // the last run and starts the next, which is what makes "leaving stops the rest" true.
        // **What is on the phone, in whatever Browse lists** (the owner, 2026-09-24): a folder of any
        // catalogue, search results, History. Asked again whenever the rows change; a download that
        // lands asks it again too (`refreshOnPhone`). The tunes Browse's Search found below a level
        // are rows like the level's own (B61): asked about with them, or this set, which it
        // replaces, would drop their marks the moment the level's rows changed.
        scope.launch {
            _browse.map { browse -> browse.onScreenIds() }
                .distinctUntilChanged()
                .collectLatest { ids -> val here = browseCache.onPhoneOf(ids); _browse.update { it.copy(cachedHere = here) } }
        }
        // The titles of those that are, out of their files (B85).
        scope.launch {
            fileTitles.follow(
                _browse.map { Triple(it.tracks, it.below?.tracks, it.cachedHere) to it }
                    .distinctUntilChanged { before, now -> before.first == now.first }
                    .map { (_, browse) -> browse.untitledOnPhone() }.flowOn(Dispatchers.Default),
            )
        }
        scope.launch {
            combine(_browse.map { BrowseCache.folderOf(it) }, _state.map { it.cacheAhead }) { key, mode -> key to mode }
                .distinctUntilChanged()
                .collectLatest { (key, mode) -> browseCache.fetchFolderAhead(key, mode) }
        }

        // **What is on this phone, before anybody opens Browse.** The empty playlist has to
        // choose between offering Browse and offering the download sheet, and it cannot ask a
        // screen that has never been opened. Two small reads -- the `catalogues` table is one row
        // per catalogue and `granted_folders` is a handful -- rather than `refreshCatalogues()`,
        // which also counts platforms across half a million rows and has no business running at
        // start-up.
        scope.launch {
            val summaries = catalogues.summaries()
            val granted = store.grantedFolders()
            _browse.update {
                it.copy(catalogues = summaries, folders = granted, knowsWhatIsHeld = true)
            }
        }

        // A catalogue that is no longer offered leaves its rows behind, and rows
        // nothing lists are rows in every global search. Once at start-up, next to the cache sweep
        // and for the same reason.
        scope.launch(Dispatchers.IO) { runCatching { catalogues.pruneUnknownCatalogues() } }

        // **What a format added since the last run costs: one statement, and no network**
        // (`docs/ROADMAP_FORMATS.md` step 0). An index holds every row the archive lists, so a
        // change to `SupportedFormats` is a question the stored rows can already answer —
        // 228ms over 516,107 of them, measured — where it used to mean re-downloading Modland's
        // 40 MB on every device.
        //
        // Run only when the stamp actually moved. Recomputing on every start would be 228ms of
        // nothing, every time, for a list that changes with a release.
        // Collected first, so a migration the next lines set off is on screen while it runs.
        scope.launch {
            DatabasePreparation.active.collect { running -> _state.update { it.copy(preparingDatabase = running > 0) } }
        }

        scope.launch(Dispatchers.IO) {
            runCatching {
                val current = NativeEngine.backendsFingerprint()
                if (catalogues.summaries().any { it.indexedAt != null && it.backends != current }) {
                    // Said on screen while it runs (A60): half a million rows re-decided is the
                    // other moment, beside a migration, that the lists wait for after an update.
                    DatabasePreparation.during {
                        catalogues.refreshPlayable()
                        // Re-stamped only where the index is whole. A partial one -- written before
                        // the index stopped being a function of the format list -- is missing rows
                        // no recompute can conjure, and has to go on saying it needs fetching again.
                        catalogues.restampComplete(current)
                    }
                    _browse.update { it.copy(catalogues = catalogues.summaries()) }
                }
            }
        }

        scope.launch(Dispatchers.IO) {
            runCatching {
                val version = context.packageManager
                    .getPackageInfo(context.packageName, 0).longVersionCode.toString()
                NativeEngine.setDataPath(
                    com.przunk.protracktor.engine.NativeData.ensureUnpacked(context, version).absolutePath
                )
                configureUade(version)
            }.also { nativeReady.complete(Unit) }
            // After the paths, because this is what lets files be opened for their titles. A computer has no
            // engine, and there nothing is read.
            runCatching { NativeEngine.backendsFingerprint().hashCode() }.onSuccess { set ->
                openForTitle.leftBehind()?.let { file -> runCatching { fileTitleStore.keep(mapOf(file to FileTitle("")), set) } }
                decoders.complete(set)
            }
        }

        // **A scan's notification left behind by a process that died** (the owner, 2026-09-29: the
        // app crashed mid-scan and the bar stayed in the shade). No scan runs at start, so any bar
        // there is a stale one.
        ScanNotification.clear(context)

        scope.launch { LoadingMark.follow(_state) }
        playlistSession.restore()
        // One loop drives both the progress bar and end-of-track handling. The native side flags
        // completion rather than calling back, so something has to look; since the progress bar
        // needs a tick anyway, this is that tick.
        scope.launch {
            while (true) {
                delay(POLL_INTERVAL_MS)
                val open = track ?: continue
                if (!_state.value.playing) continue

                // Nothing is decided about a track that is being replaced. Every skip sets
                // `playing = false` before the load starts, so the check above already covers this
                // -- **this line was added on a wrong diagnosis of C17 and kept as belt and
                // braces**, not because it fixed anything. The real cause was in the gesture, not
                // in the player: see `PlayerDock.TransportButton`.
                if (openJob?.isActive == true) continue
                // The decoder still holds the previous tune while the next one is measured: its
                // position and its end belong to a tune that is no longer playing.
                if (subsongNormalization.pending) continue

                when (open.recoverOutput()) {
                    OutputRecovery.UNCHANGED -> Unit
                    OutputRecovery.RECOVERED -> {
                        android.util.Log.i("Protracktor", "Recovered audio output without replacing the track")
                        val note = open.sampleRateNote()
                        if (note.isNotEmpty()) say(Message(note))
                    }
                    OutputRecovery.FAILED -> {
                        pause()
                        say(Message(localized.getString(R.string.notice_audio_device_failed), failure = true))
                        continue
                    }
                }

                sampleListening()

                if (open.isFinished()) {
                    if (open.renderFailed()) {
                        pause()
                        say(Message(localized.getString(R.string.notice_decoder_stopped), failure = true))
                        if (_state.value.randomMode && !_state.value.manualCurrent) skipFailedRandomPick()
                    } else handleTrackEnded()
                    continue
                }

                // A subsong switch is applied on the audio thread, so the new tune's name -- like
                // its length -- does not exist until it has been. One re-read, on the first tick
                // after the switch, and never in the steady state.
                if (describeAgain) {
                    describeAgain = false
                    // The database's fields are keyed on the *file*, not the tune, so they still
                    // apply -- and the file's own new fields win over them, which `merged` already
                    // arranges by filling only what the description left blank.
                    _state.update { it.copy(metadata = merged(open.describe(), openMetadata)) }
                }

                val position = open.positionSeconds()
                val before = _state.value
                _state.update {
                    it.copy(
                        // Not while a seek is under way: the engine publishes the new place only
                        // when it is there, and until then this would pull the bar back (Q11).
                        positionSeconds = SeekProgress.shownPosition(position, it.seekingTo),
                        // Picked up here because a subsong switch is applied on the audio
                        // thread: the new tune's length does not exist until it has been.
                        durationSeconds = if (it.durationSeconds <= 0.0) {
                            open.durationSeconds()
                        } else {
                            it.durationSeconds
                        },
                    )
                }
                rememberLearntLength(before, _state.value)

                // **A tune that never ends still ends when we know how long it is.**
                //
                // `isFinished` is set by the engine when a backend renders a short buffer, and some
                // never do: libsidplayfp is running a 6502 in a loop and has no idea the music is
                // over, so without this a SID plays until the user presses something. Where HVSC
                // supplies a length the app knows the answer, and this acts on it — for every
                // format, not just SID.
                //
                // Whatever supplied the duration is trusted to be right: HVSC for SID, sc68's
                // database for SNDH, the file itself elsewhere. A wrong entry cuts a tune short,
                // which is the same trade every player using these databases makes, and the
                // alternative is the one being fixed — playing for ever.
                //
                // `handleTrackEnded` and not something of its own, so repeat, shuffle, subsongs and
                // Random all behave exactly as they do at a real end of tune.
                // **A length nothing knows still ends** (`docs/BACKLOG.md` C56). A tune with no
                // duration at all -- a SID with no HVSC entry, a `.sndh` sc68's database has never
                // heard of -- would otherwise play until somebody noticed. The fallback comes from
                // Settings, and is applied here rather than to `durationSeconds` so that what the
                // screen reports stays what the app actually knows.
                val snapshot = _state.value
                val known = snapshot.durationSeconds.takeIf { it > 0.0 }
                    ?: snapshot.fallbackLengthSeconds.toDouble()
                if (known > 0.0 && position >= known) {
                    handleTrackEnded(confirmedEnd = snapshot.durationSeconds > 0.0)
                }
            }
        }
    }

    /**
     * Keeps a length UADE worked out while the tune played, if no database had it (A50).
     *
     * Only UADE's: every other backend states its length when it opens, or after a subsong switch
     * from the file itself, and storing that would be writing down what the file says anyway. And
     * only a length that *arrived* -- zero a tick ago, a figure now -- for a subsong nothing knew.
     *
     * **The list row takes any backend's** (B77): an NSF or an AY that GME or ASAP found the end of
     * while it played has a length from then on, though nothing stores it under its hash.
     */
    private fun rememberLearntLength(before: PlayerUiState, after: PlayerUiState) {
        if (before.durationSeconds > 0.0 || after.durationSeconds <= 0.0) return
        if (before.subsong != after.subsong || before.current?.id != after.current?.id) return
        val subsong = after.subsong
        val seconds = after.durationSeconds
        // The tune the file starts at is the one its list row times.
        if (subsong == openStartSubsong) after.current?.let { learnStartLength(it, (seconds * 1000).toLong()) }
        if (after.metadata["format"]?.endsWith("(UADE)") != true) return
        if ((openSongLengths.getOrNull(subsong) ?: 0.0) > 0.0 || openMd5.isEmpty()) return
        val md5 = openMd5
        openSongLengths = LengthSource.learn(openSongLengths, subsong, seconds) ?: openSongLengths
        scope.launch { learnedLengths.remember(md5, subsong, seconds) }
    }

    /** [ref]'s length, learnt after it opened: shown in every list from now on and kept (B77). */
    private fun learnStartLength(ref: TrackRef, lengthMs: Long) {
        if (lengthMs <= 0 || ref.lengthMs == lengthMs) return
        _state.update { it.withLearnedTrack(ref.copy(lengthMs = lengthMs)) }
        if (_state.value.queue.tracks.any { it.id == ref.id }) playlistSession.scheduleTrackWrite()
        scope.launch {
            store.learn(ref.id, null, null, lengthMs)
            history.learnLength(ref.id, lengthMs)
        }
    }

    /**
     * Every subsong's length the databases and this phone know for the file hashed [md5]: HVSC's for a
     * SID, songdb's for the rest, and the gaps from what this phone measured by playing, last -- a
     * database's figure is a considered one, ours is a run to the end (A50, A52).
     */
    private suspend fun knownLengths(md5: String): List<Double> {
        val hvsc = songLengths.forMd5(md5).orEmpty()
        val songdb = if (hvsc.any { it > 0.0 }) emptyList() else songDbLengths.forMd5(md5)
        return LengthSource.fill(LengthSource.known(hvsc, songdb), learnedLengths.forMd5(md5))
    }

    // --- playlist session ---------------------------------------------------------------------

    fun savePlaylist() = playlistSession.savePlaylist()

    private val notificationPlaylistSave = PlaylistHeartSave(
        player = _state,
        save = { done -> playlistSession.savePlaylist { written ->
            done(written)
            if (written) scope.launch {
                try { playlistSession.refreshPlaylists() }
                catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (failure: Exception) {
                    android.util.Log.w("Protracktor", "Saved notification playlist; count refresh failed", failure)
                }
            }
        } },
        resolveMetadata = ::resolveMetadataInBackground,
        notice = { outcome, heart ->
            val text = PlaylistHeartActions.feedback(localized, outcome, heart)
            // Toast supplies background feedback; the notice remains available when returning.
            say(Message(text, failure = outcome == PlaylistHeartSave.Outcome.FAILED || outcome == PlaylistHeartSave.Outcome.STALE))
            android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
        },
    )

    internal fun savePlayingToPlaylist(request: PlaylistHeart.Request?) = notificationPlaylistSave.add(request)

    internal fun changePlayingOnPlaylist(change: PlaylistHeart.Change, done: (Boolean) -> Unit) =
        notificationPlaylistSave.change(change, done)

    fun discardChanges() = playlistSession.discardChanges()

    fun createPlaylist(name: String) = playlistSession.createPlaylist(name)

    fun renamePlaylist(id: Long, name: String) = playlistSession.renamePlaylist(id, name)

    fun deletePlaylist(id: Long) = playlistSession.deletePlaylist(id)

    fun switchToPlaylist(id: Long) = playlistSession.switchToPlaylist(id)

    // --- browsing -----------------------------------------------------------------------------

    fun openDomain(domain: BrowseDomain) {
        savedPlaces.cancelOpening()
        waitingBrowse = null
        jumpLeftBehind = null
        browseWorkflow.openDomain(domain)
    }

    fun browseBack(): Boolean {
        savedPlaces.cancelOpening()
        if (browseWorkflow.browseBack()) return true
        if (waitingBrowse != null) { resumeSearch(); return true }
        // **Leaving an author reached by a jump from outside Browse** -- Random, the playlist, Now
        // Playing -- leaves Browse, and puts it back where it was before the jump (C138). Without
        // this Browse kept the author's folder, so Random's Back opened Browse on the author, and
        // Back from there walked up the archive instead of leaving.
        jumpLeftBehind?.let { left ->
            jumpLeftBehind = null
            _browse.update { QueueSourceNavigation.restore(left, it) }
        }
        return false
    }

    fun refreshFolders() = localFolders.refreshFolders()

    fun rememberFolder(treeUri: Uri) = localFolders.rememberFolder(treeUri.toString())

    fun forgetFolder(uri: String) = localFolders.forgetFolder(uri)

    fun openFolder(folder: GrantedFolder) = localFolders.openFolder(folder)

    fun openSubfolder(path: String) = localFolders.openSubfolder(path)

    /**
     * Finds the tunes below the level on screen that match Browse's Search (`BrowseFilter.below`)
     * and puts them in [BrowseState.below] under [level], the screen's name for it. Asked of the
     * level as it is now, and kept only if Browse is still there when the answer comes.
     */
    suspend fun searchBelow(level: String, query: String) {
        val state = _browse.value
        val place = BrowseFilter.below(state) ?: return
        val tracks = when (place) {
            is BrowseFilter.Below.InCatalogue -> catalogues
                .searchWithin(place.catalogueId, place.format, query, BrowseFilter.BELOW_LIMIT)
                .map(CatalogueTracks::referenceOf)
            is BrowseFilter.Below.InFolder -> withContext(Dispatchers.Default) {
                BrowseFilter.inFoldersBelow(state.folderAll, place.at, query, BrowseFilter.BELOW_LIMIT) {
                    LearnedTitles.display(it, state.learnedTitles)
                }
            }
        }
        val found = TunesFound(level, query, tracks)
        // Marked as on the phone by the flow that marks every row on screen (`onScreenIds`).
        _browse.update { if (BrowseFilter.below(it) == place) it.copy(below = found) else it }
    }

    /**
     * Plays tunes Browse's Search found below a place, from [index]: a list of its own, named by the
     * place and the words, so the way back reopens both (B61).
     */
    fun playFound(found: List<TrackRef>, index: Int, query: String) {
        if (index !in found.indices) return
        val browse = _browse.value
        val origin = SessionSource.placeOf(browse)?.let { SessionSource.Found(it, query.trim()) }
            ?: SessionSource.Search(query.trim())
        playCapturedSelection(ActiveQueue(QueueSource.Collection(origin),
            PlayQueue.results(found.toList(), index, _state.value.transportQueue)), browse)
    }

    /**
     * Scans a folder by opening every file in it.
     *
     * **Always an explicit action.** Nothing calls this on launch, on returning to the app, or on
     * opening a folder: it reads every file in the tree, which on a network share is minutes, and
     * doing that because somebody switched back to the app would be indefensible.
     *
     * **It decides by content, not by name** (`docs/BACKLOG.md` A6, `docs/STATUS.md` C4). Each file
     * is handed to the same `NativeEngine.open` that playback uses, and what comes back -- the
     * backend that claimed it, the tune's own title and author, its length and subsong count -- is
     * what gets stored. A file called `.txt` that is really a module is indexed; a file called
     * `.mod` that is really a photograph is not.
     *
     * Playing is not interrupted, which depends on the backends being re-entrant: sc68 2.2.1 kept
     * its emulator in global state, so opening a second instance while one played clobbered it.
     * 3.0.0b is instance-based and was measured safe across four concurrent threads
     * (`native/probe/sc68/probe_concurrency.c`), which is what makes this a background job rather
     * than something the user has to stop the music for.
     */
    /** Stops a scan; what it found so far is kept, and the next scan goes on from there. */
    fun stopScan() {
        scanJob?.cancel()
        // Stopped while still listing the folder, before there is anything to keep, the bar goes too.
        _browse.update { it.copy(scanProgress = null) }
        ScanNotification.clear(context)
    }

    fun scanFolder(folder: GrantedFolder) {
        scanJob?.cancel()
        scanJob = scope.launch {
            _browse.update { it.copy(scanProgress = 0 to 0, folderUnscanned = false, folderStale = false) }
            val candidates = withContext(Dispatchers.IO) {
                MediaScanner.listFiles(context, Uri.parse(folder.uri))
            }
            if (candidates == null) {
                _browse.update { it.copy(scanProgress = null) }
                _state.update {
                    it.copy(message = Message(localized.getString(R.string.notice_scan_unreadable, folder.displayName), failure = true))
                }
                return@launch
            }
            _browse.update { it.copy(scanProgress = 0 to candidates.size) }

            val fingerprint = NativeEngine.backendsFingerprint()
            // **Only what is new or changed is opened** (the owner, 2026-09-29: folders scan very
            // slowly). A file the last scan indexed, at the same address and size, is kept as it was.
            val startedAt = SystemClock.elapsedRealtime()
            val plan = IncrementalScan.plan(
                candidates,
                libraryIndex.indexedIn(folder.uri),
                stale = libraryIndex.isStale(folder.uri, fingerprint),
            )
            val indexed = ScanBatch(scanWork, backgroundWork, SystemClock::elapsedRealtime).run(
                plan = plan,
                total = candidates.size,
                probe = { candidate -> probe(candidate, folder.uri) },
                saveProgress = { fresh -> libraryIndex.addToFolder(fresh, fingerprint) },
                saveCompleted = { snapshot -> libraryIndex.replaceFolder(folder.uri, snapshot, fingerprint) },
                onProgress = { done -> _browse.update { it.copy(scanProgress = done to candidates.size) } },
                onSnapshot = { done, sofar ->
                    ScanNotification.show(context, folder.displayName, done, candidates.size)
                    // **The list fills in as the scan goes** (the owner, 2026-09-29: it said "nothing
                    // playable" until the scan ended and the folder was opened again).
                    _browse.update { current ->
                        if (current.openFolder?.uri != folder.uri) current
                        else localFolders.treeOf(current, folder, sofar.map(::toTrackRef), keepLevel = true).copy(loading = false, folderUnscanned = false)
                    }
                },
                onStopped = { done ->
                    ScanNotification.clear(context)
                    _browse.update { it.copy(scanProgress = null) }
                    _state.update {
                        it.copy(message = Message(localized.getString(R.string.notice_scan_stopped, done, candidates.size)))
                    }
                },
            )
            ScanNotification.clear(context)
            _browse.update { current ->
                // The level on screen stays, if it is still there: the list filled in under it.
                (if (current.openFolder?.uri == folder.uri) localFolders.treeOf(current, folder, indexed.toList().map(::toTrackRef), keepLevel = true) else current).copy(
                    scanProgress = null,
                    folderUnscanned = false,
                    folderStale = false,
                )
            }
            _state.update {
                it.copy(
                    message = Message(
                        // With the time it took and how much was kept, so "slow" has a number.
                        localized.getString(
                            R.string.notice_scanned_timed,
                            folder.displayName, indexed.size, candidates.size,
                            DateUtils.formatElapsedTime((SystemClock.elapsedRealtime() - startedAt) / 1000),
                            plan.kept.size,
                        )
                    )
                )
            }
        }
    }

    /**
     * Asks the decoders what one file is. Null when none of them claims it.
     *
     * The bytes are read in full because that is what opening a module means -- these formats are
     * not streamed and a header is not enough to know a backend will accept the rest.
     */
    private suspend fun probe(candidate: MediaScanner.Candidate, folderUri: String): IndexedFile? {
        val bytes = trackFileAccess.readDocument(candidate.uri) ?: return null
        val companions = if (Companions.isUsf(bytes)) {
            try { trackFiles.companions(TrackRef(candidate.uri, candidate.fileName), bytes) }
            catch (_: TrackFiles.UsfLibraryTooLarge) { return null }
        } else {
            trackFileAccess.readDocumentCompanions(candidate.uri)
        }
        val md5 = Md5.of(bytes)
        val lengths = knownLengths(md5)
        val opened = NativeEngine.open(bytes, candidate.fileName, companions).track ?: return null
        return try {
            val described = opened.describe()
            IndexedFile(
                uri = candidate.uri,
                folderUri = folderUri,
                path = candidate.path,
                fileName = candidate.fileName,
                sizeBytes = if (candidate.sizeBytes > 0) candidate.sizeBytes else bytes.size.toLong(),
                backend = described["format"].orEmpty(),
                format = described["format"].orEmpty(),
                title = described["title"]?.trim().orEmpty(),
                // As playing it would name it, songdb's credit first (B76).
                author = Credits.learned(null, described, trackMetadata.forMd5(md5)).orEmpty(),
                // The tune it starts at, as playing would time it: the databases too, not the decoder
                // alone, which knows no SID's or Amiga tune's length (B77).
                durationMs = (LengthSource.forSubsong(opened.durationSeconds(), lengths,
                    described["subsong"]?.toIntOrNull() ?: 0) * 1000).toLong(),
                subsongs = described["subsongs"]?.toIntOrNull() ?: 1,
            )
        } finally {
            opened.close()
        }
    }

    private fun toTrackRef(entry: IndexedFile): TrackRef = TrackRef(
        id = entry.uri,
        title = entry.title.ifBlank { entry.fileName },
        subtitle = entry.path,
        sizeBytes = entry.sizeBytes,
        fileName = entry.fileName,
        author = entry.author,
        subsongs = entry.subsongs,
        lengthMs = entry.durationMs,
    )

    fun closeFolder() = localFolders.closeFolder()

    /**
     * The format an online catalogue files a track under, if it came from one.
     *
     * Read from the index rather than guessed from the filename — the filename is what made this
     * confusing in the first place.
     */
    private suspend fun catalogueFormatOf(ref: TrackRef): String? {
        val catalogue = Catalogue.owning(ref.id) ?: return null
        val path = catalogue.pathFrom(ref.id) ?: return null
        return catalogues.locate(catalogue.id, path)?.format?.takeIf { it.isNotBlank() }
    }

    // --- playlists as files -----------------------------------------------------------------

    fun exportPlaylist(id: Long) = playlistTransfer.exportPlaylist(id)

    fun importPlaylist(uri: Uri) = playlistTransfer.importPlaylist(uri.toString())

    // --- sharing ------------------------------------------------------------------------------

    /**
     * Sends the file itself.
     *
     * Works for anything playable, local or downloaded, because it fetches the bytes the same way
     * playing does — a track from a catalogue is fetched now if it is not already cached. These
     * formats are kilobytes, which is what makes sending one a reasonable thing to do at all.
     */
    fun shareFile(ref: TrackRef) {
        scope.launch {
            val bytes = trackFiles.read(ref)
            if (bytes == null) {
                _state.update { it.copy(message = Message(localized.getString(R.string.notice_track_unreadable, ref.title), failure = true)) }
                return@launch
            }
            val uri = remoteFiles.shareableCopy(ref.fileNameOrTitle, bytes)
            if (uri == null) {
                _state.update { it.copy(message = Message(localized.getString(R.string.notice_share_failed, ref.title), failure = true)) }
                return@launch
            }
            _share.tryEmit(
                Intent(Intent.ACTION_SEND).apply {
                    // Not audio/*: no chat app can play a .mod, and claiming an audio type invites
                    // the receiving end to try and fail. These are files, and octet-stream is what
                    // a file with no registered type is.
                    type = "application/octet-stream"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, ref.displayTitle)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            )
        }
    }


    /**
     * Several tunes' files in one share (B59). Each is read the way playing reads it -- a catalogue
     * file not yet cached is fetched now -- and copied under a name unique within this share. Files
     * that cannot be read are counted and said, not dropped silently.
     */
    fun shareFiles(tracks: List<TrackRef>) {
        tracks.singleOrNull()?.let { shareFile(it); return }
        if (tracks.isEmpty()) return
        scope.launch {
            val names = SelectionShare.uniqueNames(tracks.map { it.fileNameOrTitle })
            val uris = ArrayList<Uri>()
            var unreadable = 0
            tracks.zip(names).forEach { (ref, name) ->
                val bytes = trackFiles.read(ref)
                val uri = bytes?.let { remoteFiles.shareableCopy(name, it) }
                if (uri == null) unreadable++ else uris += uri
            }
            if (uris.isEmpty()) {
                say(Message(localized.getString(R.string.notice_share_none_readable), failure = true))
                return@launch
            }
            _share.tryEmit(
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "application/octet-stream"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                    putExtra(Intent.EXTRA_SUBJECT, localized.resources.getQuantityString(R.plurals.share_subject_tunes, uris.size, uris.size))
                    // The read grant travels with ClipData for a multiple send; the flag alone covers one.
                    clipData = android.content.ClipData.newRawUri(null, uris.first()).also { clip ->
                        uris.drop(1).forEach { clip.addItem(android.content.ClipData.Item(it)) }
                    }
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            )
            if (unreadable > 0) say(Message(localized.resources.getQuantityString(
                R.plurals.notice_share_some_unreadable, unreadable, unreadable)))
        }
    }

    /** Several tunes' links, one per line (B59); files on the phone have none and are counted. */
    fun shareLinks(tracks: List<TrackRef>) {
        tracks.singleOrNull()?.let { shareLink(it); return }
        if (tracks.isEmpty()) return
        val links = SelectionShare.links(tracks)
        if (links.shared == 0) {
            say(Message(localized.getString(R.string.notice_link_online_only)))
            return
        }
        _share.tryEmit(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, links.text)
                putExtra(Intent.EXTRA_SUBJECT, localized.resources.getQuantityString(R.plurals.share_subject_tunes, links.shared, links.shared))
            }
        )
        if (links.without > 0) say(Message(localized.resources.getQuantityString(
            R.plurals.notice_share_links_without, links.without, links.without)))
    }

    /** Capture the selected tune before asynchronous source reads. */
    fun useForAlarms(ref: TrackRef) {
        if (!com.przunk.protracktor.alarms.api.MusicAlarms.enabled) {
            say(Message(localized.getString(R.string.alarm_feature_unavailable))); return
        }
        val selected = alarmSelection(ref)
        scope.launch {
            say(Message(localized.getString(R.string.alarm_preparing, ref.displayTitle)))
            try {
                com.przunk.protracktor.alarms.api.MusicAlarms.prepare(context, selected) { alarmMusicInput(ref) }
                say(Message(localized.getString(R.string.alarm_music_ready)))
            } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
                say(Message(localized.getString(R.string.alarm_prepare_failed), failure = true))
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) {
                android.util.Log.w("Protracktor", "Alarm preparation failed", failure)
                say(Message(localized.getString(R.string.alarm_prepare_failed), failure = true))
            }
        }
    }

    /** What [ref] is to an alarm: the subsong playing, when it is the tune on now. */
    internal fun alarmSelection(ref: TrackRef) =
        com.przunk.protracktor.alarms.api.AlarmMusicSelection.capture(ref, _state.value)

    /**
     * What an alarm needs to prepare [ref] -- its bytes, companions, format and facts -- which only
     * the player can read. One loader for *Use for alarms* and the alarm editor's *Add music* (B62).
     */
    internal suspend fun alarmMusicInput(ref: TrackRef): com.przunk.protracktor.alarms.api.AlarmMusicInput {
        nativeReady.await()
        val bytes = trackFiles.read(ref) ?: error("Track cannot be read")
        return com.przunk.protracktor.alarms.api.AlarmMusicInput(bytes, trackFiles.companions(ref, bytes), catalogueFormatOf(ref).orEmpty(),
            trackMetadata.forMd5(Md5.of(bytes)), trackMetadata.sampleCredits(), vblank = trackFiles.vblank(ref))
    }

    /** The one tune being turned into audio; a second press while it runs says so instead. */
    private var sharingAudio: Job? = null

    /**
     * Sends the tune as sound -- an `.m4a` a chat app plays -- rather than as the file only this
     * kind of player can (`docs/BACKLOG.md` A62).
     *
     * **One subsong**: the one playing when [ref] is the current tune, else the one the file opens
     * at. **As long as the tune says** -- from the decoder or the length databases the player asks
     * -- when that is within the owner's setting; a longer tune, or one that states nothing, such
     * as a looping SID, is cut at the setting and fades (`AudioExport.plan`). Rendered by a decoder
     * of its own, beside whatever is playing, which goes on playing.
     */
    fun shareAsAudio(ref: TrackRef) {
        if (sharingAudio?.isActive == true) {
            say(Message(localized.getString(R.string.notice_share_audio_busy)))
            return
        }
        sharingAudio = scope.launch {
            say(Message(localized.getString(R.string.notice_share_audio_preparing, ref.displayTitle)))
            val bytes = trackFiles.read(ref)
            if (bytes == null) {
                say(Message(localized.getString(R.string.notice_track_unreadable, ref.title), failure = true))
                return@launch
            }
            val companions = try { trackFiles.companions(ref, bytes) }
            catch (limit: TrackFiles.UsfLibraryTooLarge) {
                say(Message(localized.getString(R.string.notice_usf_library_too_large, limit.fileName), failure = true))
                return@launch
            }
            val snapshot = _state.value
            val playingSubsong = snapshot.subsong.takeIf { snapshot.current?.sameFileAs(ref) == true }
            val minutes = snapshot.shareAudioMinutes
            val uri = withContext(Dispatchers.Default) {
                runCatching { renderToM4a(ref, bytes, companions, playingSubsong, minutes) }
                    .onFailure { android.util.Log.w("Protracktor", "share as audio failed for ${ref.id}", it) }
                    .getOrNull()
            }
            if (uri == null) {
                say(Message(localized.getString(R.string.notice_share_audio_failed, ref.title), failure = true))
                return@launch
            }
            say(Message(localized.getString(R.string.notice_share_audio_ready, ref.displayTitle)))
            _share.tryEmit(
                Intent(Intent.ACTION_SEND).apply {
                    type = "audio/mp4"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, ref.displayTitle)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            )
        }
    }

    /** The rendering itself, off the main thread. Null when no decoder took the file. */
    private suspend fun renderToM4a(
        ref: TrackRef,
        bytes: ByteArray,
        companions: List<Pair<String, ByteArray>>,
        playingSubsong: Int?,
        limitMinutes: Int,
    ): Uri? {
        val (rendering, reason) = NativeEngine.openRendering(bytes, ref.fileNameOrTitle, companions, trackFiles.vblank(ref))
        if (rendering == null) {
            android.util.Log.w("Protracktor", "share as audio: no decoder for ${ref.id}: $reason")
            return null
        }
        rendering.use { r ->
            if (playingSubsong != null && playingSubsong != r.currentSubsong()) r.selectSubsong(playingSubsong)
            val subsong = r.currentSubsong()

            // The same lengths, in the same order, the player asks when it opens a tune.
            val md5 = Md5.of(bytes)
            val hvsc = songLengths.forMd5(md5).orEmpty()
            val songdb = if (hvsc.any { it > 0.0 }) emptyList() else songDbLengths.forMd5(md5)
            val known = LengthSource.fill(LengthSource.known(hvsc, songdb), learnedLengths.forMd5(md5))
            val plan = AudioExport.plan(LengthSource.forSubsong(r.durationSeconds(), known, subsong), limitMinutes)

            val rate = r.preferredSampleRate().takeIf { it in 8_000..96_000 } ?: AudioExport.SAMPLE_RATE
            val total = (plan.seconds * rate).toLong()
            val fadeFrames = if (plan.fade) (AudioExport.FADE_SECONDS * rate).toLong() else 0L
            val file = remoteFiles.shareFile(AudioExport.fileName(ref.displayTitle, ref.displayAuthor))
            PcmExport.write(file, rate, total, fadeFrames) { r.render(rate, it) }
            return remoteFiles.shareUri(file)
        }
    }

    /**
     * Sends a link instead of a file, so the other person fetches it themselves.
     *
     * **Catalogue tracks only**, and what is sent depends on what the catalogue publishes. Modland
     * serves every file over HTTP, so the link is the file. ASMA publishes one archive and no
     * per-file address at all, so the link is the collection and the path inside it — which is a
     * real thing to act on, and better than an `asma://` reference that means nothing off this
     * device. Deciding that was the point: the alternative was an action that looked like it
     * worked.
     */
    fun shareLink(ref: TrackRef) {
        val text = SelectionShare.linkFor(ref)
        if (text == null) {
            _state.update {
                it.copy(message = Message(localized.getString(R.string.notice_link_online_only)))
            }
            return
        }
        _share.tryEmit(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                putExtra(Intent.EXTRA_SUBJECT, ref.displayTitle)
            }
        )
    }

    /**
     * Hands the whole queue to a browser, as a link.
     *
     * **No server is involved in this at all**, which is the point of it (`docs/PLAN_HANDOFF.md` §3
     * H1). The queue becomes a few hundred characters in a URL fragment, sent by whatever channel
     * the user already has, and the page at the other end fetches the music from Modland directly.
     * A fragment never reaches a server, so even the page's own host does not learn what is on the
     * list.
     *
     * **It says what it could not send.** A local file's identity is a grant to one app on one
     * phone and means nothing in a browser, so those rows cannot travel — and a handoff that
     * silently shortens a playlist is the failure mode `docs/PLAN_WEB.md` §8 calls worse than
     * refusing outright.
     */
    /**
     * Sends the queue to a paired browser, or asks for a code if there is not one yet.
     *
     * **Scanning happens once**, not once per playlist: the address is remembered, and the page
     * keeps its room across reloads so an ordinary refresh does not break the pairing. When the
     * address stops answering — a different machine, a server that was stopped — this falls back to
     * the link, which needs nothing and always works (`docs/PLAN_HANDOFF.md` §3).
     */
    fun sendQueueToBrowser() {
        val tracks = _state.value.queue.tracks
        if (tracks.isEmpty()) {
            _state.update { it.copy(message = Message(localized.getString(R.string.notice_nothing_to_send))) }
            return
        }
        val paired = Appearance.pairedEndpoint(context)
        if (paired == null) {
            _scan.tryEmit(Unit)
            return
        }
        postQueue(paired, tracks, remember = false)
    }

    /**
     * Uses a scanned code, and remembers it **only if it worked**.
     *
     * Storing it before trying keeps an address that may never have worked — a firewall still
     * closed, say — and every later press then uses a pairing that has never once succeeded, falls
     * back to the link, and leaves no way back to the scanner. A remembered pairing is a claim that
     * a browser is reachable, and the only evidence for it is having reached one.
     */
    fun pairWith(endpoint: String) {
        val tracks = _state.value.queue.tracks
        if (tracks.isEmpty()) {
            Appearance.rememberPairing(context, endpoint)
            _browse.update { it.copy(pairedBrowser = true, webPlayer = Appearance.webPlayer(context)) }
            _state.update { it.copy(message = Message(localized.getString(R.string.notice_paired_empty))) }
            return
        }
        postQueue(endpoint, tracks, remember = true)
    }

    /** Stores an address typed in Settings, and publishes it so the field shows what was stored. */
    fun setWebPlayer(base: String) {
        Appearance.selectWebPlayer(context, base)
        _browse.update { it.copy(webPlayer = Appearance.webPlayer(context)) }
    }

    fun forgetPairing() {
        Appearance.rememberPairing(context, null)
        _browse.update { it.copy(pairedBrowser = false) }
        _state.update { it.copy(message = Message(localized.getString(R.string.notice_pairing_forgotten))) }
    }

    /**
     * The bytes of the tracks a browser cannot fetch for itself.
     *
     * **This is the half `docs/PLAN_WEB.md` §8 said could not travel, travelling.** A local file's
     * identity is a grant to one app on one phone, so no URL can carry it — but the phone is
     * *present* at the moment of transfer and can simply hand over the file. That is the difference
     * between a live pairing and an account sync, and why the accountless design is the more
     * capable one.
     *
     * Budgeted, and what does not fit is reported rather than dropped.
     */
    private suspend fun localBytesFor(tracks: List<TrackRef>): Pair<Map<String, WebRemote.LocalFile>, Int> {
        val packed = mutableMapOf<String, WebRemote.LocalFile>()
        var left = 0
        var used = 0
        for (copies in tracks.groupBy { it.id }.values) {
            val track = copies.first()
            val count = copies.size
            // AMP playback is Android-only; do not turn phone pairing into a bulk archive transfer.
            if (track.id.startsWith("amp://")) { left += count; continue }
            // **An MP3 never travels**, by arithmetic: the budget for a whole queue is eight
            // megabytes and one four-minute recording is more than that. It is
            // marked instead, and arrives as a greyed row naming the file (`docs/BACKLOG.md` A29).
            if (QueueLink.isMp3(track)) continue
            // **Skipped only when the browser can fetch it for itself.** Modland and ASMA serve
            // every file over HTTP, so their rows travel as a URL and cost nothing here.
            // UnExoticA's `unexotica://`
            // means something on this phone and nothing anywhere else, so it travels as bytes or
            // arrives dead.
            val catalogue = Catalogue.owning(track.id)
            if (catalogue?.pathFrom(track.id)?.let(catalogue::fileUrlFor) != null) continue
            if (track.id.startsWith("https://") || track.id.startsWith("http://")) continue
            val remaining = (WebRemote.LOCAL_BYTES_BUDGET - used) / count
            if (remaining == 0) { left += count; continue }
            val bytes = try {
                if (track.id.startsWith("content:")) withContext(Dispatchers.IO) {
                    trackFileAccess.readLocalWithin(track.id, remaining)
                } else trackFiles.read(track)
            } catch (_: com.przunk.protracktor.net.ReadLimitExceeded) {
                null
            }
            if (bytes == null || bytes.size > remaining) { left += count; continue }
            val companions = if (Companions.isUsf(bytes)) {
                nativeReady.await()
                val result = try {
                    trackFiles.usfCompanions(track.id, bytes, maxBytes = remaining - bytes.size)
                } catch (_: TrackFiles.UsfLibraryTooLarge) {
                    left += count
                    continue
                }
                if (!result.complete) { left += count; continue }
                result.files
            } else emptyList()
            packed[track.id] = WebRemote.LocalFile(bytes, companions)
            used += count * (bytes.size + companions.sumOf { it.second.size })
        }
        return packed to left
    }

    /**
     * Sends a queue to an address, and reports what happened.
     *
     * @param remember whether a success should store this address. A scan asks for that; a send to
     * an address already stored does not need to re-store it.
     */
    private fun postQueue(endpoint: String, tracks: List<TrackRef>, remember: Boolean) {
        scope.launch {
            val index = _state.value.queue.currentIndex ?: 0
            val (localFiles, leftBehind) = localBytesFor(tracks)
            when (val outcome = WebRemote.send(endpoint, tracks, index,
                localFiles.mapValues { it.value.bytes }, localFiles.mapValues { it.value.companions })) {
                is WebRemote.Outcome.Delivered -> {
                    if (remember) Appearance.rememberPairing(context, endpoint)
                    _browse.update {
                        it.copy(pairedBrowser = true, webPlayer = Appearance.webPlayer(context))
                    }
                    _state.update {
                        it.copy(
                            message = Message(
                                if (leftBehind == 0) {
                                    localized.resources.getQuantityString(
                                        R.plurals.notice_sent_to_browser, tracks.size, tracks.size,
                                    )
                                } else {
                                    localized.getString(
                                        R.string.notice_sent_some_too_big,
                                        tracks.size - leftBehind, leftBehind,
                                    )
                                }
                            )
                        )
                    }
                }
                // The address answered, so the pairing is sound and the page is simply closed. Kept
                // for the same reason: "open the page" and "scan again" are different instructions,
                // and forgetting here would send somebody back to the camera for nothing.
                is WebRemote.Outcome.NoOneListening -> {
                    if (remember) Appearance.rememberPairing(context, endpoint)
                    _browse.update {
                        it.copy(pairedBrowser = true, webPlayer = Appearance.webPlayer(context))
                    }
                    _state.update {
                        it.copy(message = Message(localized.getString(R.string.notice_page_not_open), failure = true))
                    }
                }
                is WebRemote.Outcome.Unreachable -> {
                    // **Forgotten, so the next press opens the camera instead of failing again.**
                    // An address that cannot be reached is not a pairing, and a stored one with no
                    // way back to the scanner is a dead end.
                    Appearance.rememberPairing(context, null)
                    _browse.update { it.copy(pairedBrowser = false) }
                    _state.update {
                        it.copy(
                            message = Message(
                                localized.getString(R.string.notice_browser_unreachable, outcome.reason),
                                failure = true,
                            )
                        )
                    }
                }
            }
        }
    }

    /**
     * Opens the camera whatever is paired already.
     *
     * A hold is for "not the usual thing", and the usual thing here is sending to the browser
     * already known. What is not usual is **a different browser** — a tunnel that restarted under a
     * new name, a second machine, a page reopened somewhere else. Without this, re-pairing would
     * mean making a send fail first.
     */
    fun rescan() = _scan.tryEmit(Unit)

    /** The link, for when there is no camera or no reaching the browser. Offered by the scanner. */
    fun sendQueueAsLink() {
        val tracks = _state.value.queue.tracks
        if (tracks.isEmpty()) {
            _state.update { it.copy(message = Message(localized.getString(R.string.notice_nothing_to_send))) }
            return
        }
        shareQueueAsLink(tracks)
    }

    private fun shareQueueAsLink(tracks: List<TrackRef>) {
        val packed = QueueLink.pack(tracks)
        if (packed.sent == 0) {
            _state.update {
                it.copy(
                    message = Message(localized.getString(R.string.notice_link_none_sendable))
                )
            }
            return
        }
        val link = QueueLink.linkTo(Appearance.webPlayer(context), packed.fragment)
        // **Said only when a name was dropped too.** Since A28 the files on this phone travel as
        // greyed rows in their own places, so the list at the other end matches this one and there
        // is nothing to warn about; `left` now means the link was long enough that even their names
        // had to go, and then the numbering really does differ.
        if (packed.left > 0) {
            _state.update {
                it.copy(
                    message = Message(
                        localized.getString(R.string.notice_link_truncated, packed.sent, packed.left)
                    )
                )
            }
        }
        _share.tryEmit(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, link)
                putExtra(Intent.EXTRA_SUBJECT, localized.getString(R.string.share_subject_queue))
            }
        )
    }

    /**
     * Share with Protracktor: one tune as a link that opens the web player playing it.
     *
     * Through the share sheet, like the queue's link, because where it goes is the person's choice.
     * **It points at the public page** ([QueueLink.PUBLIC_BASE]), not at the one this phone is
     * paired with (the owner, 2026-09-25): shared with somebody else, a link to this person's own
     * computer opened nowhere. Sending the queue to one's own browser still goes to the paired page.
     */
    fun sendToWeb(tracks: List<TrackRef>) {
        if (tracks.isEmpty()) return
        val sendable = tracks.filter(QueueLink::canSend)
        val link = QueueLink.shareWithProtracktor(tracks)
        if (link == null) {
            val one = tracks.singleOrNull()
            _state.update {
                it.copy(
                    message = Message(
                        when {
                            one != null && QueueLink.isMp3(one) ->
                                localized.getString(R.string.notice_send_mp3)
                            one != null ->
                                localized.getString(R.string.notice_send_one_local)
                            else ->
                                localized.getString(R.string.notice_send_none)
                        }
                    )
                )
            }
            return
        }
        val subject = sendable.singleOrNull()?.let { "${it.title} — Protracktor web" }
            ?: "${sendable.size} tunes — Protracktor web"
        _share.tryEmit(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, link)
                putExtra(Intent.EXTRA_SUBJECT, subject)
            }
        )
        // Said only when some were left behind, and then it says how many: a link that quietly
        // carries four of six tunes is the failure `docs/PLAN_WEB.md` §8 calls worse than refusing.
        if (sendable.size < tracks.size) {
            _state.update {
                it.copy(
                    message = Message(
                        localized.getString(
                            R.string.notice_send_partial,
                            sendable.size, tracks.size - sendable.size,
                        )
                    )
                )
            }
        }
    }

    /** Distinguishes author intents without retiring the current Browse read before resolution. */
    private var neighboursRequest = 0L

    /** Opens a catalogue author's folder only while the originating intent and visit are current. */
    fun showNeighboursOf(ref: TrackRef, fromBrowse: Boolean = false) {
        val request = ++neighboursRequest
        val current = _browse.value
        val origin = BrowseReadOwner.capture(current)
        val fromSearch = current.domain == BrowseDomain.SEARCH
        val searchRevision = browseWorkflow.searchRevision
        fun isCurrent(): Boolean {
            val shown = _browse.value
            return request == neighboursRequest && origin.matches(shown) &&
                (!fromSearch ||
                    searchRevision == browseWorkflow.searchRevision)
        }
        scope.launch {
            if (!isCurrent()) return@launch
            // Which catalogue it is from is asked of the catalogues, each of which recognises its
            // own references and no others.
            val from = Catalogue.owning(ref.id)
            if (from == null) {
                _state.update {
                    it.copy(message = Message(localized.getString(R.string.notice_online_only_action)))
                }
                return@launch
            }

            // **A live-search catalogue has no author to go to.** The Mod Archive publishes no
            // index -- searching it is a request to their site, and the result rows carry a title,
            // a format and a module id and no artist at all. So there is nothing to look up and
            // nothing to search by. The action is hidden for these, and this is the backstop.
            if (from.isOnlineOnly) {
                _state.update {
                    it.copy(
                        message = Message(
                            localized.getString(R.string.notice_no_author_live, from.displayName)
                        )
                    )
                }
                return@launch
            }

            // **Two failures, and they must not share a sentence.** A track that came from a
            // catalogue but is not in the index today -- deleted to save room, or added to a
            // playlist before an index was rebuilt -- is not the same as a track from no catalogue
            // at all: the fix here is to index, and the message has to say so. Where the jump goes
            // is read from the index, so there is nothing to do without one.
            val located = from.pathFrom(ref.id)?.let { path -> catalogues.locate(from.id, path) }
            if (!isCurrent()) return@launch
            if (located == null) {
                _state.update {
                    it.copy(
                        message = Message(
                            localized.getString(R.string.notice_not_in_index, from.displayName)
                        )
                    )
                }
                return@launch
            }

            val summary = catalogues.summaries().firstOrNull { it.id == from.id } ?: return@launch
            if (!isCurrent()) return@launch
            // Read before Browse moves: the search this jump leaves, if it leaves one, and in
            // any case where Browse was, which leaving the author puts back (C138).
            browseWorkflow.cancelSearch()
            val before = _browse.value
            val search = BrowseNavigation.searchToReturnTo(before, fromBrowse)
            val owner = BrowseReadOwner.begin(_browse) {
                BrowseNavigation.jumpingTo(it, summary, located.format, located.author)
            }
            _showBrowse.tryEmit(Unit)

            val found = catalogues.tracks(located.catalogueId, located.format, located.author)
                .map(CatalogueTracks::referenceOf)
            if (!owner.matches(_browse.value)) return@launch
            owner.publish(_browse) { it.copy(tracks = found, loading = false) }
            if (!owner.matches(_browse.value)) return@launch

            // Returning to the search changes navigation, never playback ownership.
            if (search != null) waitingBrowse = search
            else jumpLeftBehind = before
        }
    }

    // --- what has been played ------------------------------------------------------------------

    /**
     * Notes that a tune was played.
     *
     * Every play, wherever it came from -- the playlist, Random, a search result -- **except one
     * History itself started** (A56). Random is the reason this matters most — it is the only place that plays music nobody chose, and "what was
     * that" is a question you can only ask afterwards.
     */
    private fun recordPlayed(ref: TrackRef, generation: Long) {
        // A play History started leaves History as it is: no new time, no new place, no count
        // (A56, `HistoryRecording`).
        val now = _state.value
        if (!HistoryRecording.records(now.resultsFromHistory)) return
        historyWrites.record(ref, generation)
    }

    fun openHistory() {
        browseWorkflow.cancelSearch()
        historyBrowser.open()
    }

    /**
     * History's reads, of which only the newest reaches the screen: a page on its way when *Clear
     * history* is pressed must not put the cleared tunes back (`docs/review-2026-09-28.md` F1).
     * **A page, not all of it** (the owner, 2026-09-26): a hundred rows and a count, however long
     * History has grown.
     *
     * Also the `tracks` list, because that is what the add-to-playlist machinery reads and there is
     * no reason history should be the one list you cannot add from -- the page on screen, since
     * that is the list the rows, a tap and next and previous are about.
     */
    private val historyBrowser = HistoryBrowser(
        scope = scope,
        browse = _browse,
        revision = historyWrites.revision,
        read = ::historyRows,
        clear = { history.clear() },
        onFailure = {
            android.util.Log.w("Protracktor", "History read failed", it)
            val text = localized.getString(R.string.notice_history_read_failed)
            _state.update { state -> state.copy(message = Message(text, failure = true)) }
        },
    )

    private suspend fun historyRows(query: String, page: Int): HistoryPage<TrackRef> {
        // New filters must not read old rows while the ordered writer is still clearing them.
        historyWrites.revision.first { !it.clearing }
        val found = history.read(query, page)
        return HistoryPage(found.total, found.page, found.rows.map { entry ->
            TrackRef(
                id = entry.trackId,
                title = entry.title,
                subtitle = entry.subtitle,
                sizeBytes = entry.sizeBytes,
                fileName = entry.fileName,
                author = entry.author,
                lengthMs = entry.lengthMs,
                subsongs = entry.subsongs.coerceAtLeast(1),
            ).canonical()
        }, found.rows.associate { it.trackId to it.playedAt })
    }

    /** Shows page [page] of History, a hundred tunes, the newest first (the owner, 2026-09-26). */
    fun showHistoryPage(page: Int) = historyBrowser.showPage(page)

    fun setHistoryQuery(query: String) = historyBrowser.setQuery(query)

    fun clearHistory() {
        listening.forget()
        listeningTrack = null
        _state.update { it.copy(listenedIds = emptySet()) }
        // Queue Clear synchronously, before another play can enqueue its new History row.
        val cleared = historyWrites.clear()
        historyBrowser.clearAll(
            clearAction = {
                cleared.await()
                // A title only History knew may be in a file that is still here (B85).
                fileTitles.forget()
                _state.update { it.copy(message = Message(localized.getString(R.string.notice_history_cleared))) }
            },
            onFailure = {
                _state.update { it.copy(message = Message(localized.getString(R.string.notice_history_clear_failed), failure = true)) }
            },
        )
    }

    // --- online catalogues --------------------------------------------------------------------

    fun refreshCatalogues() = catalogueBrowser.refreshCatalogues()

    internal suspend fun randomFilterAvailability() = catalogueBrowser.randomFilterAvailability()

    // --- giving the disk back -----------------------------------------------------------------

    fun clearFetchedCache() = libraryMaintenance.clearFetchedCache()

    fun deleteCatalogueIndex(catalogueId: String) = libraryMaintenance.deleteCatalogueIndex(catalogueId)

    /**
     * Marks [key] as downloading, or answers false if it already was.
     *
     * **The guard is the point.** Every download here is an independent coroutine, so without it
     * a second tap on the same row starts a second identical download, and a tap on a *different*
     * row blanks the first one's label. Neither cancels anything, though from outside both look
     * like cancellation. One map, one entry per download, and a row that can ask about itself.
     */
    /** Puts a notice in front of the user. The single-item downloads all end this way. */
    private fun say(message: Message) {
        _state.update { it.copy(message = message) }
    }

    private fun beginDownload(key: String, label: String): Boolean {
        if (_browse.value.indexing.containsKey(key)) return false
        _browse.update { it.copy(indexing = it.indexing + (key to label)) }
        return true
    }

    private fun endDownload(key: String) {
        _browse.update { it.copy(indexing = it.indexing - key) }
    }

    fun indexCatalogue(id: String) = libraryDownloads.indexCatalogue(id)

    fun downloadSongMetadata() = libraryDownloads.downloadSongMetadata()

    fun deleteSongMetadata() = libraryMaintenance.deleteSongMetadata()

    /**
     * Plays a file another app handed us — a tap in a file manager, a share, a link.
     *
     * **The playing half was already here**: `trackFiles.read` reads a `content://` through the resolver
     * and an `http(s)` through the network, and `playTransient` plays something that is in no
     * playlist. All this adds is a name and a flag (`docs/WISHLIST.md` B24).
     *
     * The name matters more than it looks. Every backend that identifies a file by extension is
     * handed [TrackRef.fileNameOrTitle], and a `content://` URI usually has no extension anywhere
     * in it — so without asking the provider for `DISPLAY_NAME` a perfectly good `.sndh` arrives as
     * a nameless blob and the four backends that need the name to choose a loader all decline it.
     *
     * **The read grant lives as long as this intent.** The bytes are read immediately, which is
     * fine, but "try again" on a failure later may find the grant gone -- one of the few places in
     * this app where retrying is genuinely not the same operation.
     */
    fun playExternal(uri: Uri, suppliedName: String? = null) {
        if (alarmBlocksPlayback { playExternal(uri, suppliedName) }) return
        val epoch = playbackEpoch
        scope.launch {
            val name = suppliedName?.takeIf { it.isNotBlank() }
                ?: withContext(Dispatchers.IO) { displayNameOf(uri) }
            if (epoch != playbackEpoch) return@launch
            playTransient(
                TrackRef(
                    id = uri.toString(),
                    title = name,
                    subtitle = "",
                    fileName = name,
                ),
                external = true,
            )
        }
    }

    /**
     * A link to the page at its permanent address, opened here instead (`docs/BACKLOG.md` A40).
     *
     * **Played, not filed**, the way the page plays a tune sent to it: the tunes become what next and
     * previous walk, as a search's results do, and no playlist is written. A queue link is treated
     * the same way -- on the page it replaces "From the phone", which the app has no counterpart of,
     * and a list somebody sent is still something to hear before deciding to keep.
     *
     * **Never silent**: a link that cannot be read, or that holds nothing playable, says so.
     */
    fun openLink(url: String) {
        val opened = QueueLink.open(url)
        if (opened == null || opened.tracks.isEmpty()) {
            _state.update {
                it.copy(message = Message(localized.getString(
                    if (opened == null) R.string.notice_link_unreadable else R.string.notice_link_nothing_playable,
                )))
            }
            return
        }
        // **Asked first when it names a server no catalogue is** (RV-B001): one tap on a link
        // would otherwise download whatever it names and hand it to every decoder.
        if (opened.foreign.isNotEmpty()) {
            _state.update { it.copy(pendingLink = opened) }
            return
        }
        playLink(opened)
    }

    /** The link [openLink] asked about, played after all. */
    fun confirmLink() {
        val opened = _state.value.pendingLink ?: return
        _state.update { it.copy(pendingLink = null) }
        playLink(opened)
    }

    /** The link [openLink] asked about, left: nothing is fetched. */
    fun cancelLink() {
        _state.update { it.copy(pendingLink = null) }
    }

    private fun playLink(opened: QueueLink.Opened) {
        playFromResults(opened.tracks, 0)
        val count = opened.tracks.size
        val said = localized.resources.getQuantityString(R.plurals.notice_link_opened, count, count) +
            if (opened.stayed > 0) " " + localized.resources.getQuantityString(R.plurals.notice_link_stayed, opened.stayed, opened.stayed) else ""
        _state.update { it.copy(message = Message(said)) }
    }

    /**
     * What to call a file somebody handed us.
     *
     * `OpenableColumns.DISPLAY_NAME` first, because a document provider knows the real name and the
     * URI often does not carry it. Falling back to the last path segment covers `file://` and every
     * `http(s)` link.
     */
    private fun displayNameOf(uri: Uri): String {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { row ->
                    val column = row.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (column >= 0 && row.moveToFirst()) return row.getString(column).orEmpty()
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/').orEmpty()
    }

    fun downloadFavourites() = libraryDownloads.downloadFavourites()

    fun downloadSelected(ids: Set<String>) = libraryDownloads.downloadSelected(ids)

    fun downloadEverything() = libraryDownloads.downloadEverything()

    fun cancelDownloads() = libraryDownloads.cancelDownloads()

    /**
     * Tells the engine where UADE's three paths are.
     *
     * Called at start-up and again after a download, because until the replay routines are there
     * the backend answers "not set up" and the Amiga formats are simply absent — asked afresh on
     * every open, so this is enough and no restart is needed.
     */
    private fun configureUade(version: String) {
        runCatching {
            val base = NativeData.ensureUadeUnpacked(context, version)
            NativeEngine.setUadePaths(
                NativeData.uadeCore(context).absolutePath,
                base.absolutePath,
                NativeData.uadeScratch(context).absolutePath,
            )
        }
    }

    fun downloadReplayRoutines() = replayDownloads.download()

    fun deleteReplayRoutines() = libraryMaintenance.deleteReplayRoutines()

    fun openCatalogue(summary: CatalogueSummary) = catalogueBrowser.openCatalogue(summary)

    fun openFormat(format: String) = catalogueBrowser.openFormat(format)

    fun openAuthor(author: String) = catalogueBrowser.openAuthor(author)

    /** Reopening Random is navigation; only its first entry starts a session. */
    fun openRandom() {
        if (randomSession == 0L && !_state.value.rolling) playRandom()
    }

    /**
     * Plays one of the picks already made, chosen by hand from the list.
     *
     * Only backwards into the record — the played boundary is the edge of what has been heard, and the
     * picks past it are speculation nobody has been shown.
     */
    fun playRandomAt(index: Int) {
        if (alarmBlocksPlayback { playRandomAt(index) }) return
        val pick = randomHistory.select(index) ?: return
        playTransient(pick)
        publishRandomPicks()
        prepareRandomQueue()
    }

    /**
     * Drops a pick from the record.
     *
     * Not a queue edit — the order is the dice's and there is nothing past the cursor to disturb.
     * It is pruning what you are looking at before keeping the rest. Removing the one playing is
     * allowed and leaves it playing: stopping the music because a row was tidied away would be a
     * surprise, and the dock still says what it is.
     */
    fun removeRandomAt(index: Int) {
        if (index !in randomHistory.playedPicks.indices) return
        val active = _state.value.activePlayback
        randomHistory.remove(index)
        if (active.source == QueueSource.Random(randomSession)) {
            val tracks = randomHistory.playedPicks
            val order = PlayQueue(tracks, shuffle = active.order.shuffle, repeat = active.order.repeat)
                .let { if (randomHistory.cursor >= 0) it.startAt(randomHistory.cursor) else it }
            // A positional deletion must not rematch equal files to the wrong occurrence ID.
            val removed = active.entryIds[index]
            _state.update { it.withPlayback(active.copy(order = order,
                entryIds = active.entryIds.filterIndexed { at, _ -> at != index }, omitted = active.omitted - removed)) }
        }
        publishRandomPicks()
        prepareRandomQueue()
    }

    private var rollJob: Job? = null
    /** What the draw under way is for, so that a filter changed meanwhile asks for the same again. */
    private var rollAgain: () -> Unit = {}

    /**
     * Explicit double-tap reset: new Random record, same filter, global History untouched.
     *
     * **It looks before it stops anything** (B76). Stopping first left silence and a message when
     * nothing was indexed; now the current tune goes on until there is a pick, and stays if there
     * is none. Starting something else meanwhile, or pausing, calls the draw off.
     */
    fun playRandom() {
        if (alarmBlocksPlayback { playRandom() }) return
        roll(again = ::playRandom) { epoch ->
            val picks = sampleRandom(READ_AHEAD)
            when {
                epoch != playbackEpoch -> Unit
                picks.isEmpty() -> sayNothingToPick(::playRandom)
                else -> startRandomSession(picks)
            }
        }
    }

    /**
     * Next under "Not heard yet" looks first too: the unheard tunes can run out, and the one playing
     * must not stop for nothing (B76). A tune that has ended has nothing to keep, and goes straight on.
     */
    private fun lookThenNext(placement: SchedulePlacement, autoPlay: Boolean) {
        roll(again = { lookThenNext(placement, autoPlay) }) { epoch ->
            prepareNextPick()
            when {
                epoch != playbackEpoch -> Unit
                randomHistory.hasNext -> randomNext(placement, autoPlay)
                else -> sayNothingToPick(::nextFile)
            }
        }
    }

    /** Runs [draw] while whatever plays goes on. Only the latest one counts, and it can be called off. */
    private fun roll(again: () -> Unit, draw: suspend (epoch: Long) -> Unit) {
        cancelRoll()
        rollAgain = again
        val epoch = playbackEpoch
        _state.update { it.copy(rolling = true, randomExhausted = false) }
        val roll = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                draw(epoch)
            } finally {
                // A newer draw owns the flag once it has replaced this one.
                if (rollJob === coroutineContext[Job]) cancelRoll()
            }
        }
        rollJob = roll
        roll.start()
    }

    private fun cancelRoll() {
        val roll = rollJob ?: return
        rollJob = null
        roll.cancel()
        _state.update { it.copy(rolling = false) }
    }

    private fun startRandomSession(picks: List<TrackRef>) {
        val epoch = ++playbackEpoch
        stopPlayback()
        randomHistory.clear()
        randomSession++
        failedRandomPicks = 0
        _state.update { it.preparingRandom(randomSession) }
        launchRandomAdvance(epoch, drawn = picks)
    }

    private fun randomNext(placement: SchedulePlacement = SchedulePlacement.APPEND, autoPlay: Boolean = true) {
        val epoch = ++playbackEpoch
        // One update, and before anything else. The end-of-track poll reads `playing` (C35), and whoever
        // follows the state must not see a tune that neither plays nor is on its way (C155).
        _state.update { it.copy(playing = false, loadingTrack = true, schedule = it.schedule.finishCurrent()) }
        // The next picks were read ahead for exactly this step.
        stopPlayback(keepReadAhead = true)
        launchRandomAdvance(epoch, placement, autoPlay)
    }

    private fun launchRandomAdvance(epoch: Long, placement: SchedulePlacement = SchedulePlacement.REPLACE,
        autoPlay: Boolean = true, drawn: List<TrackRef> = emptyList()) {
        scope.launch {
            try {
                if (drawn.isNotEmpty()) randomHistory.fill(drawn.size, overdraw = 1) { drawn }
                advanceRandom(epoch, placement, autoPlay)
            }
            finally {
                if (epoch == playbackEpoch) _state.update { it.copy(loadingTrack = false) }
            }
        }
    }

    /** How many picks in a row have refused to open. Reset by the first that plays. */
    private var failedRandomPicks = 0

    /** How many the dice may walk past before it gives up and says why. */
    private val maxFailedRandomPicks = 8

    /**
     * Moves the dice past a pick that would not open.
     *
     * Only in Random, and only for a *pick* — a track the listener chose stops where it is, because
     * being told which file is broken is the useful answer there.
     */
    private fun skipFailedRandomPick() {
        failedRandomPicks += 1
        if (failedRandomPicks > maxFailedRandomPicks) {
            failedRandomPicks = 0
            _state.update {
                it.copy(message = Message(localized.getString(R.string.notice_random_gave_up), failure = true))
            }
            return
        }
        nextFile()
    }

    private fun randomPrevious(placement: SchedulePlacement, autoPlay: Boolean = true) {
        var pick = randomHistory.previous() ?: return
        val active = _state.value.activePlayback
        while (active.entryIds.getOrNull(randomHistory.cursor) in active.omitted) {
            pick = randomHistory.previous() ?: return
        }
        playTransient(pick, placement = placement, autoPlay = autoPlay)
        publishRandomPicks()
        prepareRandomQueue()
    }

    /** Next walks heard history before consuming a new, previously invisible pick. */
    private suspend fun advanceRandom(epoch: Long, placement: SchedulePlacement, autoPlay: Boolean) {
        if (epoch != playbackEpoch) return
        val generation = randomHistory.generation
        // Replaying history or a prepared pick must not wait for another draw.
        prepareNextPick()
        if (generation != randomHistory.generation || epoch != playbackEpoch) return
        var pick = randomHistory.advance()
        val active = _state.value.activePlayback
        while (pick != null && active.entryIds.getOrNull(randomHistory.cursor) in active.omitted) {
            val beforeFill = randomHistory.generation
            prepareNextPick()
            if (beforeFill != randomHistory.generation || epoch != playbackEpoch) return
            pick = randomHistory.advance()
        }
        if (pick == null) {
            sayNothingToPick(::nextFile)
            return
        }

        _state.update { it.copy(randomExhausted = false) }
        publishRandomPicks()
        // No suspension between cursor publication and handing that same pick to playback.
        playTransient(pick, placement = placement, autoPlay = autoPlay)
        prepareRandomQueue()
    }

    /** A pick ready for Next. Under "Not heard yet" one read ahead may have been heard since. */
    private suspend fun prepareNextPick() {
        if (_browse.value.randomUnheard && !randomHistory.nextIsRecorded) randomHistory.dropHeardAhead(::heardAmong)
        if (!randomHistory.hasNext) fillRandomQueue(1)
    }

    /** [again] is what was asked for: "Include heard tunes" in the notice does it without the switch. */
    private fun sayNothingToPick(again: () -> Unit) {
        val allHeard = _browse.value.randomUnheard && scopeHasTunes
        if (allHeard) {
            val epoch = playbackEpoch
            _state.update { it.copy(randomExhausted = true, randomAllHeard = true,
                message = Message(localized.getString(R.string.notice_random_all_heard),
                    actionLabel = localized.getString(R.string.random_play_heard_anyway)) {
                    setRandomUnheard(false)
                    // Something else started since the notice keeps playing.
                    if (epoch == playbackEpoch) again()
                }) }
            return
        }
        // Which sentence depends on the scope, because "nothing is indexed" is only true of
        // the unnarrowed dice. The chips are disabled when they would draw nothing, so a
        // narrowed dice that comes back empty means the index went away underneath it -- and
        // being told to index a catalogue, having just indexed one, teaches nothing.
        val empty = when (_browse.value.randomScope) {
            is RandomScope.Everything -> localized.getString(R.string.notice_random_nothing_indexed)
            is RandomScope.OnPlatform -> localized.getString(R.string.notice_random_nothing_for_platform)
            is RandomScope.Favourites -> localized.getString(R.string.notice_random_no_favourites)
        }
        _state.update { it.copy(message = Message(empty), randomExhausted = true, randomAllHeard = false) }
    }

    /** Replenish speculation at the end of the heard record, even when replaying its middle. */
    private fun prepareRandomQueue() {
        scope.launch {
            val generation = randomHistory.generation
            fillRandomQueue(READ_AHEAD)
            if (generation == randomHistory.generation && _state.value.randomMode) prefetchUpcoming()
        }
    }

    private suspend fun fillRandomQueue(ahead: Int) = randomHistory.fill(ahead, OVERDRAW, ::sampleRandom)

    /** Whether the last "Not heard yet" draw found any music in the filter, heard or not. */
    private var scopeHasTunes = false

    private suspend fun sampleRandom(count: Int): List<TrackRef> {
        if (!_browse.value.randomUnheard) return sampleScope(count)
        return UnheardDraw.draw(count, ::sampleScope, ::heardAmong, history::listenedCount)
            .also { scopeHasTunes = it.scopeHasTunes }.picks
    }

    /** After the writes under way: a short tune counts as heard at its end, just when this is asked. */
    private suspend fun heardAmong(ids: Set<String>): Set<String> {
        historyWrites.written()
        return history.listenedAmong(ids)
    }

    private suspend fun sampleScope(count: Int): List<TrackRef> {
        val scope = _browse.value.randomScope
        val platforms = when (scope) {
            is RandomScope.Everything, is RandomScope.Favourites -> emptySet()
            is RandomScope.OnPlatform -> setOf(scope.platformId)
        }
        return catalogues.randomSample(
            count,
            platforms = platforms,
            favouritesOnly = scope is RandomScope.Favourites,
        ).map(CatalogueTracks::referenceOf)
    }

    /**
     * Narrows what the dice picks from, and throws away the picks read ahead under the old scope.
     *
     * Heard history still plays in order. Only new picks use the new scope, prepared in the
     * background without changing the current tune or exposing the speculative tail.
     */
    fun setRandomScope(scope: RandomScope) {
        if (_browse.value.randomScope == scope) return
        _browse.update { it.copy(randomScope = scope) }
        // A setting, so it is written like one.
        playlistSession.scheduleSave()
        randomFilterChanged()
    }

    /** "Not heard yet" (B76): beside the scope, kept until switched off. As [setRandomScope] for the picks. */
    fun setRandomUnheard(on: Boolean) {
        if (_browse.value.randomUnheard == on) return
        Appearance.selectRandomUnheard(context, on)
        _browse.update { it.copy(randomUnheard = on) }
        randomFilterChanged()
    }

    private fun randomFilterChanged() {
        randomHistory.changeScope()
        publishRandomPicks()
        if (_state.value.rolling) rollAgain()
        else if (_state.value.randomMode) {
            if (_state.value.loadingTrack && openJob == null && alarmBootstrap == null) randomNext()
            else prepareRandomQueue()
        }
    }

    /**
     * Plays a search result, without adding it to anything.
     *
     * The point of a search is finding out what something is, which must not require adding it to
     * the playlist first. The results become the queue while you are in them, so next and previous
     * walk what you found and the playlist is untouched.
     */
    fun playFromResults(results: List<TrackRef>, index: Int) {
        if (index !in results.indices) return
        val browse = _browse.value
        val origin = SessionSource.of(browse) ?: SessionSource.Search(browse.query)
        playCapturedSelection(ActiveQueue(QueueSource.Collection(origin),
            PlayQueue.results(results.toList(), index, _state.value.transportQueue)), browse)
    }

    /** Restore the active collection's navigation snapshot without changing transport. */
    fun returnToSession(): Boolean {
        val playingFrom = sessionBrowse ?: return false
        if (!_state.value.searchMode) return false
        browseWorkflow.cancelSearch()
        _browse.update { BrowseNavigation.returningTo(playingFrom, it) }
        return true
    }

    /** Reveal a source without selecting a track, rebuilding its context or starting the service. */
    fun openQueueSource(expected: QueueSource, edits: SourcePlaylistEdits = SourcePlaylistEdits.KEEP,
        onOpened: (QueueSourceView) -> Unit) {
        val state = _state.value
        fun unavailable() { _state.update { it.copy(message = Message(localized.getString(R.string.queue_source_unavailable), failure = true)) } }
        if (state.activePlayback.source != expected) { unavailable(); return }
        val destination = QueueSourceNavigation.destination(expected, state.playlists.map { it.id }.toSet(),
            randomSession, sessionBrowse) ?: run { unavailable(); return }
        when (destination) {
            QueueSourceView.PLAYLIST -> {
                val id = (expected as QueueSource.Playlist).id
                if (id == state.activePlaylistId) { onOpened(destination); return }
                if (state.dirty && edits == SourcePlaylistEdits.KEEP) {
                    _state.update { it.copy(message = Message(localized.getString(R.string.queue_source_unsaved))) }
                    return
                }
                if (state.dirty && edits == SourcePlaylistEdits.SAVE) {
                    val selectedId = state.activePlaylistId
                    playlistSession.savePlaylist { saved ->
                        val current = _state.value
                        if (current.activePlaylistId != selectedId) return@savePlaylist
                        if (!saved) {
                            _state.update { it.copy(message = Message(localized.getString(R.string.queue_source_save_failed), failure = true)) }
                        } else if (current.activePlayback.source != expected) {
                            // Saving succeeded, but a new context superseded the navigation request.
                            return@savePlaylist
                        } else if (current.dirty) {
                            _state.update { it.copy(message = Message(localized.getString(R.string.queue_source_unsaved))) }
                        } else openQueueSource(expected, SourcePlaylistEdits.KEEP, onOpened)
                    }
                    return
                }
                playlistSession.switchToPlaylist(id, preservePlayback = true,
                    canActivate = { _state.value.activePlayback.source == expected }) { opened ->
                    if (opened && _state.value.activePlayback.source == expected) onOpened(destination)
                    else unavailable()
                }
            }
            QueueSourceView.RANDOM -> {
                // Random's Back must lead to Browse root, never the route visited underneath Queue.
                openDomain(BrowseDomain.ROOT)
                onOpened(destination)
            }
            QueueSourceView.BROWSE -> {
                savedPlaces.cancelOpening()
                browseWorkflow.cancelSearch()
                waitingBrowse = null
                jumpLeftBehind = null
                val snapshot = sessionBrowse ?: run { unavailable(); return }
                _browse.update { QueueSourceNavigation.restore(snapshot, it) }
                refreshOnPhone()
                onOpened(destination)
            }
        }
    }

    fun resumeSearch() {
        val waiting = waitingBrowse ?: return
        waitingBrowse = null
        browseWorkflow.cancelSearch()
        _browse.update { BrowseNavigation.returningTo(waiting, it) }
    }

    /**
     * Keeps what is playing, without leaving Random.
     *
     * Deliberately separate from leaving Random: adding a track you like should not end the
     * sequence you are listening through.
     */
    fun keepTransient() {
        // Anything playing that is not the playlist: a Random pick, a search result, a track tapped
        // while browsing. All three are "I am hearing something I did not choose to keep", and the
        // moment just after hearing it is when a person decides — so this is not Random's alone,
        // even though that is where the idea came from.
        val now = _state.value
        val ref = now.current?.takeIf { now.awayFromPlaylist } ?: return
        // Its own wording, because this one knows the track's name and the general notice does not.
        //
        // Not `addToPlaylist` with the message overwritten afterwards: that would depend on
        // `appendTracks` happening to be synchronous, and would put a second notice into the flow
        // on the way. Saying it once is both simpler and true regardless of ordering.
        appendTracks(listOf(ref)) { added, _ ->
            // The heart that was pressed says so itself (B79).
            if (added > 0) {
                null
            } else {
                Message(localized.getString(R.string.notice_track_already_here, ref.displayTitle))
            }
        }
    }

    /** Leave Browse navigation, not playback. */
    fun returnToPlaylist() {
        browseWorkflow.cancelSearch()
        BrowseReadOwner.begin(_browse) { it.copy(loading = false) }
    }

    // --- search -------------------------------------------------------------------------------

    fun setQuery(query: String) = browseWorkflow.setQuery(query)

    fun toggleSearchCatalogue(id: String) = browseWorkflow.toggleSearchCatalogue(id)

    fun toggleSearchPlatform(id: String) = browseWorkflow.toggleSearchPlatform(id)

    fun runSearch() = browseWorkflow.runSearch()
    fun searchFor(query: String) = browseWorkflow.searchFor(query)

    fun setSearchScope(scope: SearchScope) = browseWorkflow.setSearchScope(scope)

    /** Search within one archive, from its row in the list of catalogues (B76). */
    fun searchCatalogue(id: String) {
        openDomain(BrowseDomain.SEARCH)
        browseWorkflow.narrowSearchTo(id)
    }

    private fun refreshPlatformCounts() = catalogueBrowser.refreshPlatformCounts()

    /**
     * What to tell the user when a track will not open.
     *
     * **The four cases are genuinely different**, and one message for all of them misleads: a
     * file that failed to *download* reads as a format we cannot play, and one `.stc` among 3,639
     * reads as "Spectrum is a format Protracktor cannot play yet" — a whole platform, of which
     * this build plays 95%.
     *
     * The choice is made by [OpenFailure], where it can be tested; this supplies what only the
     * controller knows. The decoder's own reason is kept where there is one — it is true, and
     * occasionally it is the only thing that says *which* backend gave up — but it is now attached
     * to the file rather than offered as a verdict on the format.
     */
    private suspend fun describeFailure(
        ref: TrackRef,
        fetched: Boolean,
        reason: String = "",
        missingCompanions: List<String> = emptyList(),
    ): String {
        // AMP moved to numbered downloads (C134). A file without a number in the current map is
        // either from an index downloaded before the change or no longer listed by AMP; the remedy
        // for both is the same, so the message says it rather than "could not be downloaded".
        if (!fetched) Amp.pathFrom(ref.id)?.let { path ->
            if (withContext(Dispatchers.IO) { remoteFiles.ampModuleIds.idFor(path) } == null)
                return localized.getString(R.string.open_failed_amp_unmapped, ref.title)
        }
        val name = ref.fileNameOrTitle
        val claimed = SupportedFormats.looksPlayable(name)
        val needsPlayers = SupportedFormats.needsUade(name) &&
            withContext(Dispatchers.IO) { !UadePlayers.present(context) }
        return when (OpenFailure.kindOf(fetched, claimed, reason, needsPlayers, missingCompanions.isNotEmpty())) {
            OpenFailure.Kind.COMPANION_MISSING ->
                localized.getString(R.string.open_failed_companion, ref.title, missingCompanions.joinToString())
            OpenFailure.Kind.NOT_FETCHED ->
                localized.getString(R.string.open_failed_not_fetched, ref.title)
            OpenFailure.Kind.NEEDS_AMIGA_PLAYERS ->
                localized.getString(R.string.open_failed_needs_players, ref.title)
            OpenFailure.Kind.FORMAT_UNSUPPORTED ->
                localized.getString(
                    R.string.open_failed_format,
                    OpenFailure.formatName(catalogueFormatOf(ref), name),
                )
            OpenFailure.Kind.FILE_REFUSED_WITH_REASON -> {
                val refused = localized.getString(R.string.open_failed_file_because, ref.title, reason)
                OpenFailure.modlandFormatOf(ref.id)
                    ?.let { localized.getString(R.string.open_failed_modland_lists, OpenFailure.sentence(refused), it) } ?: refused
            }
            OpenFailure.Kind.FILE_REFUSED -> {
                val refused = localized.getString(R.string.open_failed_file, ref.title)
                OpenFailure.modlandFormatOf(ref.id)
                    ?.let { localized.getString(R.string.open_failed_modland_lists, OpenFailure.sentence(refused), it) } ?: refused
            }
        }
    }

    /** Adds a chosen set to the active playlist. Duplicates are ignored rather than doubled. */
    fun addToPlaylist(tracks: List<TrackRef>) {
        if (tracks.isEmpty()) return
        appendTracks(tracks, ::describeAdded)
    }

    // `addToPlaylistAndSay` lived here: it added to the current playlist and announced it, for the
    // row menu that stayed in Browse (C7). That menu item is gone -- one "Add to playlist..." opens
    // the picker instead (`docs/BACKLOG.md` A17) -- and the picker's own path already reports back
    // and names the target, which is strictly better. Removed rather than kept for a caller that no
    // longer exists.

    fun addToPlaylist(targetPlaylistId: Long, tracks: List<TrackRef>) {
        if (tracks.isEmpty()) return
        if (targetPlaylistId == playlistSession.playlistId) {
            addToPlaylist(tracks)
            return
        }
        scope.launch {
            val targetName = store.playlists().firstOrNull { it.id == targetPlaylistId }?.name
                ?: return@launch
            val existing = store.tracksIn(targetPlaylistId).toMutableList()
            var added = 0
            tracks.forEach { candidate ->
                if (existing.none { it.sameFileAs(candidate) }) {
                    existing.add(candidate)
                    added++
                }
            }
            if (added > 0) {
                store.replaceTracks(targetPlaylistId, existing)
                playlistSession.refreshPlaylists()
            }
            val message = when {
                tracks.size == 1 && added == 1 ->
                    Message(localized.getString(R.string.notice_added_to_named_playlist, tracks.first().displayTitle, targetName))
                tracks.size == 1 && added == 0 ->
                    Message(localized.getString(R.string.notice_already_in_playlist, tracks.first().displayTitle, targetName))
                added > 0 ->
                    Message(localized.resources.getQuantityString(R.plurals.notice_added_count_to_playlist, added, added, targetName))
                else ->
                    Message(localized.getString(R.string.notice_all_already_in_playlist, targetName))
            }
            _state.update { it.copy(message = message) }
        }
    }

    /**
     * The added rows as fully as earlier openings know them (C154). The write already keeps what was
     * learned; this shows it at once, instead of after the next start.
     */
    private fun showKnown(ids: List<String>) {
        scope.launch {
            val known = store.known(ids)
            if (known.isEmpty()) return@launch
            _state.update { state ->
                state.queue.tracks.filter { it.id in known }.fold(state) { updated, row ->
                    val merged = KnownTracks.merge(row, known.getValue(row.id))
                    if (merged === row) updated else updated.withLearnedTrack(merged)
                }
            }
        }
    }

    /**
     * Creates a new playlist and immediately adds [tracks] to it (B18).
     */
    fun createPlaylistAndAdd(name: String, tracks: List<TrackRef>) {
        if (tracks.isEmpty()) return
        scope.launch {
            val finalName = name.ifBlank { defaultPlaylistName }
            val newId = store.createPlaylist(finalName)
            store.replaceTracks(newId, tracks)
            val updated = store.playlists()
            _state.update { it.copy(playlists = updated) }
            val message = if (tracks.size == 1) {
                Message(localized.getString(R.string.notice_added_to_named_playlist, tracks.first().displayTitle, finalName))
            } else {
                Message(localized.resources.getQuantityString(R.plurals.notice_added_count_to_playlist, tracks.size, tracks.size, finalName))
            }
            _state.update { it.copy(message = message) }
        }
    }

    // --- library ------------------------------------------------------------------------------

    /**
     * Grants a folder and adds everything playable in it to the playlist.
     *
     * It scans first and adds what the scan found, rather than adding every file whose name looked
     * promising. That is the difference A6 is about: the list you get is what the decoders accepted,
     * so nothing in it refuses when you press play.
     */
    fun addFolder(treeUri: Uri) {
        scope.launch {
            _state.update { it.copy(scanning = true) }
            MediaScanner.persistPermission(context, treeUri, isTree = true)
            val folder = GrantedFolder(
                uri = treeUri.toString(),
                displayName = MediaScanner.labelOf(treeUri),
            )
            store.rememberFolder(folder)
            _browse.update { it.copy(folders = store.grantedFolders()) }

            scanFolder(folder)
            scanJob?.join()

            _state.update { it.copy(scanning = false) }
            appendTracks(libraryIndex.tracksIn(folder.uri), ::describeAdded)
        }
    }

    fun addFiles(uris: List<Uri>) {
        scope.launch {
            val found = withContext(Dispatchers.IO) { MediaScanner.fromDocuments(context, uris) }
            // Only what can be played (C135); the rest is named rather than added or dropped silently.
            val (accepted, rejected) = PickedFiles.split(found)
            val hasUsfTrack = accepted.any { SupportedFormats.extensionOf(it.fileNameOrTitle) in setOf("usf", "miniusf") }
            val refused = if (hasUsfTrack) {
                rejected.filterNot { SupportedFormats.extensionOf(it.fileNameOrTitle) == "usflib" }
            } else rejected
            if (refused.isEmpty()) {
                appendTracks(accepted, ::describeAdded)
                return@launch
            }
            val refusal = localized.resources.getQuantityString(
                R.plurals.notice_picked_unplayable, refused.size, refused.size, PickedFiles.named(refused),
            )
            if (accepted.isEmpty()) say(Message(refusal))
            else appendTracks(accepted) { added, skipped ->
                Message(listOfNotNull(describeAdded(added, skipped)?.text, refusal).joinToString(" "))
            }
        }
    }

    /**
     * Adds tracks to the playlist being edited, and commits them unless an edit is already pending.
     *
     * **Adding does not need saving** (`docs/OPEN_QUESTIONS.md` Q8). It arrives from somewhere else
     * -- a search result, a folder, another playlist -- and nothing about it is provisional: you
     * asked for a tune to be in the list and it is. Save belongs to the edits you make *inside* the
     * list, where a wrong drag or a mistaken removal is a real risk and undoing it matters.
     *
     * **Unless something is already unsaved.** Writing the list to disk writes all of it, so an
     * auto-saved add made while a removal is pending would quietly commit the removal too --
     * turning a convenience into a way of losing tracks without pressing anything. When an edit is
     * in progress the add joins it, and one Save covers both. That is the one case where this rule
     * bends, and it bends towards the user keeping what they have.
     */
    private fun appendTracks(found: List<TrackRef>, describe: (added: Int, skipped: Int) -> Message?) {
        var added = 0
        var skipped = 0
        var firstAdded = 0
        val hadPendingEdit = _state.value.dirty
        _state.update { current ->
            // Rebuilding the queue rather than mutating it keeps the play history meaningful: the
            // indices it holds must keep pointing at the same tracks.
            added = 0
            skipped = 0
            // A tune a heart took off while it plays goes back to its place (B78).
            val back = found.singleOrNull()?.let { RemovedPlace.giveBack(current, it) }
            if (back != null) { added = 1; firstAdded = back.second }
            val merged = current.queue.tracks.toMutableList()
            if (back == null) found.forEach { candidate ->
                if (merged.any { it.sameFileAs(candidate) }) {
                    skipped++
                } else {
                    if (added == 0) firstAdded = merged.size
                    merged += candidate
                    added++
                }
            }
            (back?.first ?: current.withEditorQueue(current.queue.withTracks(merged))).copy(
                scanning = false,
                // Left alone when the add is about to be written; raised only when it is joining
                // an edit that was already unsaved.
                dirty = current.dirty || (added > 0 && hadPendingEdit),
                // Only replaces the current message when there is something to say; a null must
                // not silently clear a message the user has not read.
                message = describe(added, skipped) ?: current.message,
            )
        }
        resolveMetadataInBackground()

        if (added > 0 && !hadPendingEdit) {
            // Bind the accepted additions to this playlist before another activation can begin.
            playlistSession.writeTracks()
        }
        if (added > 0) showKnown(found.map { it.id })

        // Adding appends to the end, so without this nothing visibly happens -- which matters more
        // now that the confirming message was deliberately removed.
        if (added > 0) _reveal.tryEmit(firstAdded)
    }

    /**
     * What to say after adding — now always something.
     *
     * **Silence on success is not enough.** The argument for it — the rows appearing *is* the
     * confirmation, and a notice repeating the screen is noise — holds only when the rows are
     * visible. Adding from a local folder closes Browse and lands on a playlist that may not
     * visibly change at all: the new rows are at the end, and scrolling to them is not something a
     * person registers as an answer.
     *
     * It covers no rows: the dock says it in the tune's place (B79).
     */
    private fun describeAdded(added: Int, skipped: Int): Message? {
        // Named where there is a name to use, and a separate sentence rather than a suffix glued
        // on: " to X" reads as English word order and would have to be re-glued for every other
        // language.
        val where = _state.value.activePlaylistName
        return when {
            added == 0 && skipped == 0 -> Message(localized.getString(R.string.notice_nothing_playable))
            added == 0 -> Message(localized.getString(R.string.notice_all_already_here))
            skipped == 0 && where != null -> Message(
                localized.resources.getQuantityString(
                    R.plurals.notice_added_count_to_playlist, added, added, where,
                )
            )
            skipped == 0 -> Message(
                localized.resources.getQuantityString(R.plurals.notice_added_count, added, added)
            )
            where != null -> Message(
                localized.getString(R.string.notice_added_some_already_named, added, where, skipped)
            )
            else -> Message(localized.getString(R.string.notice_added_some_already, added, skipped))
        }
    }

    /**
     * What [undoRemoval] would put back, as (position, track) pairs. Cleared once its notice is gone.
     *
     * A list rather than one pair, because a bulk delete is **one edit, not twenty**
     * (`docs/BACKLOG.md` A4). Undoing it has to restore the whole selection: putting back one row of
     * twenty is not an undo, it is a second surprise.
     */
    private var lastRemoval: List<TrackEditing.Removed> = emptyList()

    /**
     * Drops one track.
     *
     * Removing what is playing stops playback rather than jumping somewhere: silently starting a
     * different track because the user deleted this one is a surprise, and there is no reading of
     * "remove" that asks for it.
     *
     * No confirmation. Undo is the better answer for one row -- it costs nothing when the user meant
     * it, and a dialog on every delete is a toll paid by the people who did.
     */
    fun removeTrack(index: Int) = removeTracks(listOf(index))

    /**
     * Drops any number of tracks as one edit.
     *
     * Removing what is playing stops playback rather than jumping somewhere: silently starting a
     * different track because the user deleted this one is a surprise, and there is no reading of
     * "remove" that asks for it.
     *
     * No confirmation, for the same reason as before: undo costs nothing when the user meant it,
     * and a dialog on every delete is a toll paid by the people who did. What changed for a group
     * is that undo has to bring **all** of it back.
     */
    fun removeTracks(indices: List<Int>) {
        val currentState = _state.value
        val (kept, removed) = TrackEditing.remove(currentState.queue.tracks, indices)
        if (removed.isEmpty()) return
        val wasPlaying = !currentState.manualCurrent &&
            currentState.activePlayback.belongsTo(currentState.activePlaylistId) &&
            removed.any { it.track.id == currentState.current?.id }

        if (wasPlaying) stopPlayback()
        lastRemoval = removed

        _state.update {
            it.withEditorQueue(it.queue.withTracks(kept)).copy(
                schedule = if (wasPlaying) it.schedule.resetTraversal() else it.schedule,
                playing = if (wasPlaying) false else it.playing,
                metadata = if (wasPlaying) emptyMap() else it.metadata,
                positionSeconds = if (wasPlaying) 0.0 else it.positionSeconds,
                durationSeconds = if (wasPlaying) 0.0 else it.durationSeconds,
                dirty = true,
                message = Message(
                    text = if (removed.size == 1) {
                        localized.getString(R.string.notice_removed_one, removed.first().track.displayTitle)
                    } else {
                        localized.resources.getQuantityString(
                            R.plurals.notice_removed_count, removed.size, removed.size,
                        )
                    },
                    actionLabel = UNDO,
                ),
            )
        }
    }

    /**
     * Moves a track to another position.
     *
     * An edit like any other, so it waits for Save. History survives because [PlayQueue.withTracks]
     * remaps by track identity rather than by index — written for removal, and it covers this for
     * free.
     */
    fun moveTrack(from: Int, to: Int) {
        if (from == to) return
        _state.update { current ->
            val tracks = current.queue.tracks
            if (from !in tracks.indices || to !in tracks.indices) return@update current
            val reordered = tracks.toMutableList().apply { add(to, removeAt(from)) }
            current.withEditorQueue(current.queue.withTracks(reordered)).copy(dirty = true)
        }
    }

    /** Puts everything the last removal took back where it was. */
    fun undoRemoval() {
        val removed = lastRemoval
        if (removed.isEmpty()) return
        lastRemoval = emptyList()
        _state.update {
            it.withEditorQueue(it.queue.withTracks(TrackEditing.restore(it.queue.tracks, removed))).copy(
                dirty = true,
                message = null,
            )
        }
    }

    fun dismissMessage(messageId: Long) {
        if (_state.value.message?.id != messageId) return
        lastRemoval = emptyList()
        _state.update { it.copy(message = null) }
    }

    // --- transport ----------------------------------------------------------------------------

    private var alarmBootstrap: Job? = null
    private var alarmIntent = 0L

    private fun retireAlarmIntent() {
        ++alarmIntent
        alarmBootstrap?.cancel()
        alarmBootstrap = null
    }

    private fun alarmBlocksPlayback(retry: () -> Unit): Boolean {
        when (com.przunk.protracktor.alarms.api.MusicAlarms.playbackGate(context)) {
            com.przunk.protracktor.alarms.api.AlarmPlaybackGate.Clear -> return false
            is com.przunk.protracktor.alarms.api.AlarmPlaybackGate.Ringing ->
                say(Message(localized.getString(R.string.alarm_finish_first)))
            com.przunk.protracktor.alarms.api.AlarmPlaybackGate.Loading -> {
                retireAlarmIntent()
                val intent = alarmIntent
                _state.update { it.copy(loadingTrack = true) }
                val waiting = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                    try {
                        com.przunk.protracktor.alarms.api.MusicAlarms.awaitPlaybackGate(context)
                        if (intent != alarmIntent) return@launch
                        // Clear ownership before replay: opening a track can retire old work.
                        alarmBootstrap = null
                        ++alarmIntent
                        _state.update { it.copy(loadingTrack = false) }
                        retry()
                    } finally {
                        if (intent == alarmIntent) {
                            alarmBootstrap = null
                            _state.update { it.copy(loadingTrack = false) }
                        }
                    }
                }
                alarmBootstrap = waiting
                waiting.start()
            }
        }
        return true
    }

    private fun interruptForAlarm() {
        ++playbackEpoch
        retireAlarmIntent()
        pendingRetry = null
        resolveJob?.cancel(); resolveJob = null
        if (openJob?.isActive == true || _state.value.loadingTrack) cancelPendingPlayback()
        else pause()
    }

    fun playAt(index: Int) {
        val state = _state.value
        if (index !in state.queue.tracks.indices) return
        playCapturedSelection(ActiveQueue(QueueSource.Playlist(state.activePlaylistId, state.activePlaylistName.orEmpty()),
            state.queue.withRepeat(state.transportQueue.repeat).withShuffle(state.transportQueue.shuffle).startAt(index)))
    }

    /** Navigation during IO bootstrap cannot reinterpret a tap against a different collection. */
    private fun playCapturedSelection(selection: ActiveQueue, origin: BrowseState? = null, deferred: Boolean = false) {
        if (alarmBlocksPlayback { playCapturedSelection(selection, origin, deferred = true) }) return
        val now = _state.value
        if (deferred && selection.source is QueueSource.Playlist && selection.belongsTo(now.activePlaylistId) &&
            selection.order.tracks != now.queue.tracks) {
            // Keep the edit's Undo action while explaining why its old playback request was retired.
            if (now.message?.actionLabel != null) android.widget.Toast.makeText(context,
                R.string.notice_pending_playlist_changed, android.widget.Toast.LENGTH_LONG).show()
            else say(Message(localized.getString(R.string.notice_pending_playlist_changed)))
            return
        }
        if (origin != null) sessionBrowse = origin
        val ready = if (deferred) selection.withOrder(selection.order.withRepeat(now.transportQueue.repeat)
            .withShuffle(now.transportQueue.shuffle)) else selection
        activateQueue(ready)
    }

    fun next() {
        if (alarmBlocksPlayback { next() }) return
        val now = _state.value
        // A tune inside the file first, but **only in "play all"**. Making next mean something
        // different depending on the *file* would be the transport behaving differently for
        // reasons the user did not choose. Tied to a mode they set, it is predictable.
        if (now.playAllSubsongs && now.subsong + 1 < now.subsongCount) {
            selectSubsong(now.subsong + 1)
            return
        }
        nextFile()
    }

    /**
     * Straight to the next file, past whatever is left inside this one.
     *
     * A long press on the transport. `aleste 2.kss` holds 256 tunes, so leaving it with the
     * ordinary next would mean 256 presses. Pressing is for the tune you are on; holding is for
     * the file.
     *
     * Deliberately **not** on the notification or a headset button. Those have no long press, and
     * inventing a double-tap for them would be a second vocabulary for one idea.
     */
    fun nextFile() { if (!alarmBlocksPlayback { nextFile() }) applyScheduledStep(_state.value.schedule.next(_state.value.activePlayback)) }

    fun previous() {
        if (alarmBlocksPlayback { previous() }) return
        val now = _state.value
        if (now.playAllSubsongs && now.subsong > 0) {
            selectSubsong(now.subsong - 1)
            return
        }
        previousFile()
    }

    /** Straight to the previous file, past whatever is left inside this one. See [nextFile]. */
    fun previousFile() { if (!alarmBlocksPlayback { previousFile() }) applyScheduledStep(_state.value.schedule.previous(_state.value.activePlayback)) }

    /**
     * Moves the playing position.
     *
     * **Off the main thread, because a seek is not quick.** Every emulator here reaches a position
     * by running forward to it, so asking for the end of a five-minute SID is minutes of emulated
     * 6502. Run inside the audio callback that work wedges the app, so it happens on the caller's
     * thread instead — which must therefore never be the thread drawing the screen
     * (`docs/ARCHITECTURE.md` §5).
     *
     * The slider is moved first and does not wait for the decoder to agree. A slider that springs
     * back to where it was until the seek lands reads as a control that did not work — and it now
     * has whole seconds in which to read that way.
     */
    fun seekTo(seconds: Double) {
        val open = track ?: return
        // The tune being measured has not started; it starts at its beginning.
        if (subsongNormalization.pending) return
        sampleListening()
        listening.seeking(open.positionSeconds())
        val generation = ++seekGeneration
        _state.update { it.copy(positionSeconds = seconds, seekingTo = seconds, seekSlow = false) }
        scope.launch {
            // The spinner only for a seek that takes long enough to be seen waiting (`SeekProgress`).
            val slow = launch {
                delay(SeekProgress.SPINNER_AFTER_MS)
                if (generation == seekGeneration) _state.update { it.copy(seekSlow = true) }
            }
            withContext(Dispatchers.IO) { runCatching { open.seekTo(seconds) } }
            slow.cancel()
            // Only the latest seek, on the tune it was made on, may say it has finished: a second
            // drag, or another tune, has already taken the bar over.
            if (generation == seekGeneration && track === open) {
                _state.update { it.copy(seekingTo = null, seekSlow = false, positionSeconds = open.positionSeconds()) }
                listening.baseline(open.positionSeconds(), _state.value.playing)
            }
        }
    }

    /** Which seek is the latest; an earlier one finishing must not end a later one's spinner. */
    private var seekGeneration = 0

    /**
     * Plays a tune inside the current file.
     *
     * Always available, whatever the mode: the mode governs what *next* does and whether one tune
     * runs into the next, not whether the user may choose one by hand.
     */
    fun selectSubsong(index: Int) {
        if (alarmBlocksPlayback { selectSubsong(index) }) return
        val open = track ?: return
        val now = _state.value
        if (index < 0 || index >= now.subsongCount || index == now.subsong) return
        // **A tune chosen while paused is played** (RV-B002; the review's question 1, answered in
        // my absence on its recommendation). The engine starts a stopped stream for a switch
        // anyway, so the choice was never "stay paused": it was sound with the app showing pause,
        // the poll idle, the end never handled and no audio focus. Asked first, as play is: a
        // refusal leaves everything as it was.
        val wasPaused = !now.playing
        if (wasPaused && !audioFocus.acquire()) {
            _state.update { it.copy(message = Message(localized.getString(R.string.notice_audio_busy), failure = true)) }
            return
        }
        rememberLoudness()
        sampleListening()
        listening.baseline(0.0, playing = false)
        if (_state.value.trackVolume.adjusts && loudnessSource != null) {
            // Measured first, then switched: no quiet start rising after three seconds.
            subsongNormalization.request(index)
        } else {
            subsongNormalization.cancel()
            open.selectSubsong(index)
            loudnessSubsong=index
            refreshNormalization()
        }
        // **Re-read once the switch has landed**, which is the audio thread's business and takes a
        // buffer. A GBS names each of its tunes and a SNDH often does; the phone went on showing the
        // first one's name whatever was playing (`docs/review-round-8.md` R4). The web player was
        // forced to get this right by having to answer a message; nothing forced it here.
        describeAgain = true
        _state.update {
            it.copy(
                subsong = index,
                playing = true,
                schedule = if (wasPaused) it.schedule.resumeCurrent() else it.schedule,
                positionSeconds = 0.0,
                // The length is per tune. Backends that know their own only know it after the
                // switch has been applied on the audio thread, so this is cleared rather than left
                // showing the previous tune's and the position poll puts the real one back --
                // except where the backend never knows, and then HVSC's list for this file does.
                durationSeconds = openSongLengths.getOrNull(index) ?: 0.0,
            )
        }
    }

    /**
     * Turns "play every tune in the file" on or off.
     *
     * Global and remembered, like shuffle and repeat, because it is about what plays next rather
     * than about one row.
     */
    fun toggleAllSubsongs() {
        _state.update { it.copy(playAllSubsongs = !it.playAllSubsongs) }
        playlistSession.scheduleSave()
    }

    /**
     * How long to play a tune whose length nothing knows (`docs/STATUS.md` C56).
     *
     * Clamped rather than validated: the slider cannot produce anything outside the range, so a
     * value that is outside it came from a stored setting or a newer build, and refusing it would
     * leave the app with no answer at all. Remembered like the toggle above, for the same reason —
     * it is about what happens next rather than about one row.
     *
     * **It applies from the next poll**, including to whatever is playing now. A tune already past
     * the new limit ends within the second, which is the behaviour somebody dragging the slider
     * down is asking for.
     */
    fun setCacheAhead(mode: CacheAhead) {
        if (!Appearance.selectCacheAhead(context, mode)) return
        _state.update { it.copy(cacheAhead = mode) }
    }

    fun setStereoMix(mode: StereoMix) {
        if (_state.value.stereoMix == mode) return
        rememberLoudness()
        Appearance.selectStereoMix(context, mode)
        _state.update { it.copy(stereoMix = mode) }
        track?.setStereoMix(mode)
        loudnessWidth=mode.widthPercent
        refreshNormalization()
    }

    /** Live while the slider moves: the tune playing takes it at once, and every tune opened after. */
    fun setBalance(value: Int) {
        val balance = Balance.of(value)
        if (_state.value.balance == balance) return
        Appearance.selectBalance(context, balance)
        _state.update { it.copy(balance = balance) }
        track?.setBalance(balance)
    }

    fun setTrackVolume(volume: TrackVolume) {
        if (_state.value.trackVolume==volume) return
        rememberLoudness()
        Appearance.selectTrackVolume(context,volume)
        _state.update { it.copy(trackVolume=volume) }
        refreshNormalization()
    }

    fun setFloatingControlsEnabled(enabled: Boolean) {
        Appearance.selectFloatingControlsEnabled(context, enabled)
        _state.update { it.copy(floatingControlsEnabled = enabled) }
        if (!enabled) FloatingControls.request(context, show = false)
    }

    fun setShareAudioMinutes(minutes: Int) {
        val wanted = AudioExport.limitFromStored(minutes)
        if (!Appearance.selectShareAudioMinutes(context, wanted)) return
        _state.update { it.copy(shareAudioMinutes = wanted) }
    }

    fun setFallbackLength(seconds: Int) {
        val wanted = FallbackLength.snap(seconds)
        if (wanted == _state.value.fallbackLengthSeconds) return
        _state.update { it.copy(fallbackLengthSeconds = wanted) }
        playlistSession.scheduleSave()
    }

    /** Navigation snapshots never own playback. */
    private var sessionBrowse: BrowseState? = null
    private var waitingBrowse: BrowseState? = null
    /** Where Browse was before a jump from outside it, put back when the jump is left (C138). */
    private var jumpLeftBehind: BrowseState? = null

    /** Retry the actual occurrence only while its playback intent remains current. */
    private var pendingRetry: (() -> Unit)? = null

    fun togglePlayPause() {
        if (alarmBootstrap != null) { cancelPendingPlayback(); return }
        if (!_state.value.playing && alarmBlocksPlayback { togglePlayPause() }) return
        val current = _state.value.current
        if (current?.id?.startsWith("amp://") == true && !Amp.access.enabled) {
            say(Message(localized.getString(R.string.notice_amp_disabled), failure = true))
            return
        }
        // **A track being fetched can be called off.** Pressing play on something not cached
        // starts a download that can take ten seconds, and the button shows "play" throughout, so
        // without this the second press falls into the branch below and starts the *same* track
        // over with no way out but waiting. Cancelling the open job is the honest answer: the
        // second press is the one that means "not now".
        if (_state.value.loadingTrack) {
            cancelPendingPlayback()
            return
        }
        // A subsong being measured: the press decides what happens when it is ready.
        if (subsongNormalization.pending) {
            val play = !_state.value.playing
            if (play && !audioFocus.acquire()) {
                _state.update { it.copy(message = Message(localized.getString(R.string.notice_audio_busy), failure = true)) }
                return
            }
            if (!play) audioFocus.release()
            subsongNormalization.intend(play)
            _state.update { it.copy(playing = play) }
            return
        }
        val scheduled = _state.value
        if (scheduled.activePlayback.source == QueueSource.None && scheduled.schedule.consumed &&
            scheduled.schedule.pending.isNotEmpty()) {
            nextFile()
            return
        }
        val open = track
        if (open == null) {
            pendingRetry?.let { retry ->
                retry()
                return
            }
            val now = _state.value
            if (now.schedule.current != null) {
                now.current?.let(::startActualPlayback)
                return
            }
            if (now.activePlayback.currentAvailable) {
                activateQueue(now.activePlayback, SchedulePlacement.APPEND)
                return
            }
            if (now.schedule.pending.isNotEmpty()) {
                nextFile()
                return
            }
            // Undo can restore Random before its first pick. There is no file to resume yet.
            if (now.randomMode) {
                nextFile()
                return
            }
            // Nothing loaded -- which is the normal state after a restart, where the queue already
            // knows which track it was on. Resume that one, not the top of the list.
            val queue = _state.value.activePlayback
            queue.visibleIndices.firstOrNull()?.let { activateQueue(queue.jump(it), SchedulePlacement.APPEND) }
            return
        }
        if (_state.value.playing) {
            cancelRoll() // as in pause()
            sampleListening()
            listening.baseline(open.positionSeconds(), playing = false)
            open.stop()
            audioFocus.release()
            _state.update { it.copy(playing = false) }
        } else {
            // Asking first, and not starting if refused: a player that talks over a phone call is
            // worse than one that does nothing.
            if (!audioFocus.acquire()) {
                _state.update { it.copy(message = Message(localized.getString(R.string.notice_audio_busy), failure = true)) }
                return
            }
            // **Asked of both meanings of "finished".** The engine knows when a backend stopped
            // producing audio; it does not know when the app stopped a tune at the length HVSC
            // supplied, which is how most SIDs end. `PlayFromEnd` has the case that was missed.
            val atEnd = PlayFromEnd.shouldRestart(
                engineSaysFinished = open.isFinished(),
                positionSeconds = _state.value.positionSeconds,
                durationSeconds = _state.value.durationSeconds,
            )
            val restarted = if (atEnd) open.restart() else open.start()
            if (atEnd) beginListeningAgain(restarted)
            else listening.baseline(open.positionSeconds(), restarted && _state.value.seekingTo == null)
            _state.update {
                it.copy(playing = restarted, positionSeconds = if (atEnd) 0.0 else it.positionSeconds,
                    schedule = if (restarted) it.schedule.resumeCurrent() else it.schedule)
            }
        }
    }

    /**
     * Play or pause explicitly, rather than toggling.
     *
     * A media button says which it wants; toggling on a stale idea of the state is how a headphone
     * press ends up pausing something that was already paused.
     */
    fun togglePlayPauseTo(play: Boolean) {
        if (!play && alarmBootstrap != null) { cancelPendingPlayback(); return }
        if (play == _state.value.playing) return
        // Already on its way: a toggle would call it off, and this is no request to stop.
        if (play && _state.value.loadingTrack) return
        togglePlayPause()
    }

    /** Stops playing without forgetting what was loaded. Used by the notification's stop action. */
    private fun cancelPendingPlayback() {
        cancelRoll()
        retireAlarmIntent()
        ++playbackEpoch
        stopPlayback()
        _state.update { it.copy(loadingTrack = false, playing = false) }
    }

    fun pause() {
        // Pausing while the dice looks means "no music", not "not this tune".
        cancelRoll()
        if (alarmBootstrap != null || _state.value.loadingTrack) {
            cancelPendingPlayback()
            return
        }
        val open = track ?: return
        if (subsongNormalization.pending) {
            subsongNormalization.intend(false)
            audioFocus.release()
            _state.update { it.copy(playing = false) }
            return
        }
        sampleListening()
        listening.baseline(open.positionSeconds(), playing = false)
        open.stop()
        audioFocus.release()
        _state.update { it.copy(playing = false) }
    }

    fun toggleShuffle() {
        if (_state.value.randomMode) return
        _state.update {
            val active = it.activePlayback
            it.withPlayback(active.copy(order = active.order.withShuffle(!active.order.shuffle)))
        }
        playlistSession.scheduleSave()
        prefetchUpcoming()
    }

    fun cycleRepeat() {
        _state.update {
            val active = it.activePlayback
            it.withPlayback(active.copy(order = active.order.withRepeat(active.order.repeat.next())))
        }
        playlistSession.scheduleSave()
        prefetchUpcoming()
    }

    // --- internals ----------------------------------------------------------------------------

    private fun handleTrackEnded(confirmedEnd: Boolean = true) {
        // The unknown-length timeout is not evidence that a short tune was heard through. Asked before
        // anything waits: a tune that ended while the dice looked has been heard all the same.
        sampleListening(completed = confirmedEnd)
        // The dice are looking for what comes next. If they find nothing, the next tick asks again.
        if (_state.value.rolling) return
        // A file with more tunes in it runs on into the next one, but only in "play all". Off, a
        // 256-subsong file behaves like any other track and the playlist keeps moving, which is
        // why off is the default. The rule itself, including what repeat-one means here, is in
        // `SubsongAdvance` where it can be tested.
        val now = _state.value
        when (
            val next = SubsongAdvance.after(
                playAll = now.playAllSubsongs,
                subsong = now.subsong,
                subsongCount = now.subsongCount,
                repeatOne = now.transportQueue.repeat == RepeatMode.ONE,
            )
        ) {
            is SubsongAdvance.Next.Subsong -> {
                selectSubsong(next.index)
                return
            }
            SubsongAdvance.Next.FileFinished -> Unit
        }

        applyScheduledStep(_state.value.schedule.next(_state.value.activePlayback, completed = true), ended = true)
    }

    private fun applyScheduledStep(step: ScheduledStep, autoPlay: Boolean = true, ended: Boolean = false) {
        when (step) {
            is ScheduledStep.Context -> applyQueueStep(step.step, step.placement, autoPlay, ended)
            is ScheduledStep.Select -> {
                sampleListening()
                val anchor = step.schedule.contextForSelection(step.occurrence, _state.value.activePlayback)
                if (anchor.source is QueueSource.Random && anchor.source.session == randomSession) {
                    anchor.order.currentIndex?.takeIf { it != randomHistory.cursor }?.let(randomHistory::select)
                    publishRandomPicks()
                }
                _state.update { it.withPlayback(anchor).copy(schedule = step.schedule) }
                playlistSession.scheduleSave()
                selectActualPlayback(step.occurrence.track, autoPlay)
            }
        }
    }

    private fun applyQueueStep(step: QueueStep, placement: SchedulePlacement, autoPlay: Boolean, ended: Boolean) {
        when (step) {
            is QueueStep.Play -> activateQueue(step.queue, placement, autoPlay)
            QueueStep.RandomNext -> if (!ended && _browse.value.randomUnheard && !randomHistory.nextIsRecorded &&
                !_state.value.loadingTrack && (_state.value.playing || track != null)) {
                lookThenNext(placement, autoPlay)
            } else randomNext(placement, autoPlay)
            QueueStep.RandomPrevious -> randomPrevious(placement, autoPlay)
            QueueStep.Replay -> {
                val playing = track?.restart() ?: false
                beginListeningAgain(playing)
                _state.update { it.copy(playing = playing, positionSeconds = 0.0) }
            }
            QueueStep.Stop -> {
                track?.stop()
                audioFocus.release()
                _state.update { it.copy(playing = false, positionSeconds = it.durationSeconds,
                    schedule = it.schedule.finishCurrent()) }
            }
            QueueStep.Unchanged -> Unit
        }
    }

    /** Plays something that is not in the playlist. */
    private fun playTransient(ref: TrackRef, external: Boolean = false,
        placement: SchedulePlacement = SchedulePlacement.REPLACE, autoPlay: Boolean = true) {
        val modes = _state.value.transportQueue
        val order = if (external) PlayQueue(listOf(ref), shuffle = modes.shuffle, repeat = modes.repeat).startAt(0)
            else PlayQueue(randomHistory.playedPicks, shuffle = modes.shuffle, repeat = modes.repeat)
                .startAt(randomHistory.cursor)
        val source = if (external) QueueSource.External else QueueSource.Random(randomSession)
        val active = _state.value.activePlayback
        val next = if (placement != SchedulePlacement.REPLACE && active.source == source) active.withOrder(order)
            else ActiveQueue(source, order)
        activateQueue(next, placement, autoPlay)
    }

    private fun openAndPlay(queue: PlayQueue) = activateQueue(ActiveQueue(
        QueueSource.Playlist(_state.value.activePlaylistId, _state.value.activePlaylistName.orEmpty()), queue,
    ))

    private fun activateQueue(queue: ActiveQueue, placement: SchedulePlacement = SchedulePlacement.REPLACE,
        autoPlay: Boolean = true) {
        val ref = queue.current ?: return
        sampleListening()
        _state.update {
            val schedule = it.schedule.contextSelected(queue, placement)
            it.withPlayback(queue).copy(schedule = schedule)
        }
        playlistSession.scheduleSave()
        selectActualPlayback(ref, autoPlay)
    }

    private fun selectActualPlayback(ref: TrackRef, autoPlay: Boolean) {
        if (autoPlay) startActualPlayback(ref)
        else {
            // Editing a paused list selects its successor, but must not open/record/start audio.
            ++playbackEpoch
            stopPlayback()
            _state.update { it.copy(playing = false, loadingTrack = false, seekingTo = null, seekSlow = false,
                positionSeconds = 0.0, durationSeconds = 0.0, metadata = emptyMap(), subsong = 0, subsongCount = 1) }
        }
    }

    private fun startActualPlayback(ref: TrackRef) {
        if (alarmBlocksPlayback { startActualPlayback(ref) }) return
        ++playbackEpoch
        installPendingRetry(ref)
        // On its way from here to the first sound; [load] takes the mark down.
        _state.update { it.copy(playing = false, loadingTrack = true, positionSeconds = 0.0, durationSeconds = 0.0,
            metadata = emptyMap(), subsong = 0, subsongCount = 1, schedule = it.schedule.resumeCurrent()) }
        load(ref)
    }

    private fun installPendingRetry(ref: TrackRef) {
        val epoch = playbackEpoch
        val occurrence = _state.value.schedule.current?.id
        pendingRetry = {
            if (epoch == playbackEpoch && occurrence == _state.value.schedule.current?.id &&
                ref.id == _state.value.current?.id) startActualPlayback(ref)
        }
    }

    /** Detach continuation without closing the current decoder or restarting its in-flight open. */
    fun clearQueue() {
        val before = _state.value
        val cleared = PlaybackPlan(before.activePlayback, before.schedule).clear()
        if (cleared == null) {
            _state.update { it.copy(message = Message(localized.getString(R.string.notice_queue_already_clear))) }
            return
        }
        invalidateQueueWork()
        val notice = Message(localized.getString(R.string.notice_queue_cleared), actionLabel = UNDO)
        _state.update { it.copy(playback = cleared.after.context, schedule = cleared.after.schedule,
            message = notice.copy(action = { undoQueueClear(cleared, notice.id) })) }
        if (cleared.after.schedule.current == null) {
            stopPlayback()
            _state.update { it.copy(loadingTrack = false, playing = false) }
        } else {
            // Random can be drawing its successor without opening a file. Its cancelled intent
            // has nobody left to clear the spinner; an actual open job must keep running instead.
            if (_state.value.loadingTrack && openJob?.isActive != true)
                _state.update { it.copy(loadingTrack = false) }
            if (pendingRetry != null) _state.value.current?.let(::installPendingRetry)
        }
    }

    private fun undoQueueClear(cleared: QueueClear, messageId: Long) {
        val live = _state.value
        if (live.message?.id != messageId) return
        // A linked editor may have been changed while its source was detached; never roll it back.
        val editorChanged = cleared.before.context.belongsTo(live.activePlaylistId) &&
            live.queue.tracks.map { it.id } != cleared.before.context.order.tracks.map { it.id }
        val restored = if (editorChanged) null else cleared.undo(PlaybackPlan(live.activePlayback, live.schedule))
        if (restored == null) {
            _state.update { it.copy(message = Message(localized.getString(R.string.notice_queue_undo_expired))) }
            return
        }
        invalidateQueueWork()
        _state.update {
            // Relinking reads order from the live editor. Mirror only transport modes there,
            // otherwise that getter silently restores the modes from before Clear as well.
            val editor = if (restored.context.belongsTo(it.activePlaylistId))
                it.queue.withRepeat(restored.context.order.repeat).withShuffle(restored.context.order.shuffle)
            else it.queue
            it.copy(playback = restored.context, queue = editor, schedule = restored.schedule, message = null)
        }
        if (pendingRetry != null) _state.value.current?.let(::installPendingRetry)
        if (_state.value.randomMode) prepareRandomQueue() else prefetchUpcoming()
    }

    private fun invalidateQueueWork() {
        ++playbackEpoch
        randomHistory.changeScope()
        readAhead.clear()
    }

    fun enqueueTrack(ref: TrackRef, fromHistory: Boolean = false, list: QueueSource? = null) {
        if (CatalogueRetention.blocksReference(ref.id)) {
            _state.update { it.copy(message = Message(localized.getString(R.string.notice_amp_disabled), failure = true)) }
            return
        }
        _state.update { it.copy(schedule = it.schedule.enqueue(ref, fromHistory, list),
            message = Message(localized.getString(R.string.notice_queued_track, ref.displayTitle))) }
        prefetchUpcoming()
    }

    fun playPendingRequest(id: Long) {
        if (alarmBlocksPlayback { playPendingRequest(id) }) return
        val now = _state.value
        now.schedule.current?.request?.takeIf { it.id == id && !now.schedule.consumed }?.let {
            startActualPlayback(it.track)
            return
        }
        now.schedule.playRequest(id, now.activePlayback)?.let { applyScheduledStep(it) }
    }

    fun movePendingRequest(id: Long, targetId: Long) {
        val before = _state.value.schedule
        _state.update { it.copy(schedule = it.schedule.moveRequest(id, targetId)) }
        if (_state.value.schedule.pending != before.pending) prefetchUpcoming()
    }

    fun removePendingRequest(id: Long) {
        val current = _state.value.schedule.current?.request?.takeIf { it.id == id && !_state.value.schedule.consumed }
        if (current != null) {
            _state.update { it.copy(schedule = it.schedule.copy(pending = listOf(current) + it.schedule.pending)) }
        }
        if (_state.value.schedule.pending.none { it.id == id }) return
        val next = _state.updateAndGet { it.copy(schedule = it.schedule.remove(id)) }.schedule
        val token = requireNotNull(next.removal)
        if (current != null) advanceAfterRemoval()
        val notice = Message(localized.getString(R.string.notice_removed_one, token.request.track.displayTitle), actionLabel = UNDO)
        _state.update { it.copy(message = notice.copy(action = {
            if (_state.value.message?.id == notice.id) {
                _state.update { state -> state.copy(schedule = state.schedule.undo(token.id), message = null) }
                prefetchUpcoming()
            }
        })) }
        prefetchUpcoming()
    }

    fun playContextEntry(id: Long, generation: Long) {
        if (alarmBlocksPlayback { playContextEntry(id, generation) }) return
        if (_state.value.schedule.generation != generation) return
        val active = _state.value.activePlayback
        val index = active.entryIds.indexOf(id)
        if (index !in active.order.tracks.indices || active.entryIds[index] in active.omitted) return
        if (active.source is QueueSource.Random) {
            randomHistory.select(index) ?: return
            publishRandomPicks()
        }
        activateQueue(active.jump(index), SchedulePlacement.APPEND)
        if (active.source is QueueSource.Random) prepareRandomQueue()
    }

    fun removeContextEntry(id: Long, expectedGeneration: Long? = null) {
        val now = _state.value
        if (expectedGeneration != null && expectedGeneration != now.schedule.generation) return
        val active = now.activePlayback
        val index = active.entryIds.indexOf(id)
        if (index < 0 || id in active.omitted) return
        val generation = now.schedule.generation
        _state.update { it.withPlayback(it.activePlayback.omit(id)) }
        // A tune a heart took off the list plays on beside the cursor's row; that row is not it (B78).
        if (!now.manualCurrent && id == active.currentEntryId && !now.schedule.detachedFrom(active)) advanceAfterRemoval()
        val notice = Message(localized.getString(R.string.notice_removed_one, active.order.tracks[index].displayTitle), actionLabel = UNDO)
        _state.update { it.copy(message = notice.copy(action = {
            _state.update { state ->
                if (state.message?.id == notice.id && state.schedule.generation == generation)
                    state.withPlayback(state.activePlayback.restore(id)).copy(message = null)
                else state
            }
            prefetchUpcoming()
        })) }
        prefetchUpcoming()
    }

    private fun advanceAfterRemoval() {
        val now = _state.value
        if (now.canGoNextFile) applyScheduledStep(now.schedule.next(now.activePlayback),
            autoPlay = now.playing || now.loadingTrack)
        else {
            ++playbackEpoch
            stopPlayback()
            _state.update {
                val active = it.activePlayback
                val parked = if (active.currentAvailable) active else active.withOrder(active.order.withoutPosition())
                it.withPlayback(parked).copy(schedule = it.schedule.copy(current = null, consumed = false),
                    playing = false, loadingTrack = false, metadata = emptyMap(), positionSeconds = 0.0, durationSeconds = 0.0)
            }
        }
    }

    private fun load(ref: TrackRef) {
        if (ref.id.startsWith("amp://") && !Amp.access.enabled) {
            stopPlayback()
            _state.update { it.copy(playing = false, loadingTrack = false,
                message = Message(localized.getString(R.string.notice_amp_disabled), failure = true)) }
            return
        }
        sampleListening()
        listening.forget()
        listeningTrack = null
        val historyGeneration = historyWrites.generation
        cancelOpening()
        // A seek belongs to the tune it was made on; a new tune ends it.
        seekGeneration++
        _state.update { it.copy(seekingTo = null, seekSlow = false) }
        val opening = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            closeCurrentTrack()

            // Already read while the previous track was playing, which is the whole point.
            // Removed rather than left: it is about to be the current track, and holding a second
            // copy of it helps nobody.
            val ready = readAhead.take(ref.id)

            val read = trackFiles.readForOpening(ref, ready)
            ensureActive()

            val (bytes, companions) = when (read) {
                TrackFiles.Opening.Unreadable -> {
                    val failure = if (ref.id.startsWith("amp://")) {
                        localized.getString(if (Amp.access.enabled) R.string.notice_amp_unavailable else R.string.notice_amp_disabled)
                    } else describeFailure(ref, fetched = false)
                    _state.update { it.copy(message = Message(failure, failure = true)) }
                    if (_state.value.randomMode && !_state.value.manualCurrent) skipFailedRandomPick()
                    return@launch
                }
                is TrackFiles.Opening.LibraryTooLarge -> {
                    say(Message(localized.getString(R.string.notice_usf_library_too_large, read.fileName), failure = true))
                    if (_state.value.randomMode && !_state.value.manualCurrent) skipFailedRandomPick()
                    return@launch
                }
                is TrackFiles.Opening.Files -> read.bytes to read.companions
            }
            if (Companions.isUsf(bytes)) refreshOnPhone()
            // A cancelled dispatcher handoff can discard the result after native allocation.
            // Capture inside the worker so cleanup also owns that not-yet-returned handle.
            val vblank = trackFiles.vblank(ref)
            var openingTrack: NativeEngine.Track? = null
            val result = AutoCloseable { openingTrack?.close() }.prepareOrClose {
                withContext(Dispatchers.IO) {
                    // Every tune of the file is wanted: from the first, wherever the file itself starts (C157).
                    NativeEngine.open(bytes, ref.fileNameOrTitle, companions, vblank, fromFirst = _state.value.playAllSubsongs)
                        .also { openingTrack = it.track }
                }
            }
            val opened = result.track
            if (opened == null) {
                val arrived = companions.map { it.first.lowercase() }.toSet()
                val missing = if (result.error.startsWith(Companions.MISSING_USF_LIBRARY)) {
                    listOf(result.error.removePrefix(Companions.MISSING_USF_LIBRARY))
                } else {
                    Companions.namesFor(ref.fileNameOrTitle.substringAfterLast('/'))
                        .filter { it.lowercase() !in arrived }
                }
                _state.update {
                    it.copy(
                        message = Message(
                            describeFailure(ref, fetched = true, reason = result.error, missingCompanions = missing),
                            failure = true,
                        )
                    )
                }
                // **Random walks past a file it cannot open.** A dice roll can land on a `.ym`,
                // which nothing here opens (`docs/STATUS.md` C20), and stopping dead on it turns
                // "surprise me" into "surprise me and then come back to the phone". A playlist
                // stops on purpose, because that file is one the listener chose; a random pick is
                // one nobody chose.
                //
                // Bounded, and the bound is the point: an index full of unplayable rows would
                // otherwise spin through them all. After a few in a row it stops and says so.
                if (_state.value.randomMode && !_state.value.manualCurrent) skipFailedRandomPick()
                return@launch
            }
            // A pick that played resets the run of failures.
            failedRandomPicks = 0
            // Something opened, so there is nothing left to try again.
            pendingRetry = null

            // Cancelled while the file was being read: throw away what was opened instead of
            // starting a stream nobody asked for and nobody will stop.
            if (!isActive) {
                opened.close()
                throw CancellationException()
            }

            // Read after asynchronous opening so a Settings change during loading wins.
            opened.setStereoMix(_state.value.stereoMix)
            opened.setBalance(_state.value.balance)
            // **Described before it starts.** `describe()` reads the decoder's own metadata, and
            // libopenmpt says an object must be touched from one thread at a time -- asking it
            // after the audio callback has begun is the same race the position poll had. Before
            // `start()` there is no other thread to race with.
            val described = opened.describe()
            val measuredWidth=_state.value.stereoMix.widthPercent
            val openedSubsong=described["subsong"]?.toIntOrNull() ?: 0
            // Keep the unopened-for-playback handle private across suspension: subsong controls
            // must not start it before its metadata, lengths and normalization are ready.
            val prepared=opened.prepareOrClose {
                withContext(Dispatchers.IO) {
                    if (_state.value.trackVolume.adjusts)
                        loudnessPreparation.prepare(bytes,ref.fileNameOrTitle,companions,openedSubsong,measuredWidth,vblank)
                    else LoudnessPreparation.Prepared(LoudnessProfiles.contentKey(bytes,ref.fileNameOrTitle,
                        companions,NativeEngine.backendsFingerprint(),vblank),null)
                }
            }
            ensureActive()
            if (!audioFocus.acquire()) {
                opened.close()
                _state.update { it.copy(message = Message(localized.getString(R.string.notice_audio_busy), failure = true)) }
                return@launch
            }
            track = opened
            loudnessBase=prepared.base; loudnessSubsong=openedSubsong
            loudnessSource=LoudnessSource(bytes,ref.fileNameOrTitle,companions,vblank)
            loudnessWidth=_state.value.stereoMix.widthPercent
            opened.setStereoMix(_state.value.stereoMix)
            opened.setBalance(_state.value.balance)
            opened.setNormalization(_state.value.trackVolume,prepared.profile.takeIf { loudnessWidth==measuredWidth })
            measureWholeSong()

            // **The lengths before the start**, now that one of them decides what the start does
            // (A52). Hashed once for both databases -- HVSC keys on all of the MD5, songdb on its
            // first twelve characters -- and asked in the order `LengthSource` gives: HVSC for a
            // SID, songdb for the rest. What they know is handed to the engine, and UADE works out
            // only the subsongs they do not.
            val md5 = Md5.of(bytes)
            openSongLengths = knownLengths(md5)
            openMd5 = md5
            opened.knownLengths(openSongLengths)

            ensureActive()
            if (com.przunk.protracktor.alarms.api.MusicAlarms.isRinging(context)) {
                opened.close(); track = null; audioFocus.release()
                return@launch
            }
            val started = opened.start()
            if (historyGeneration == historyWrites.generation) {
                listeningTrack = ref
                listening.begin(ref.id, historyGeneration, opened.positionSeconds(), started)
            }

            // **Said out loud, once, because a listener cannot read logcat.** Backends that
            // synthesise at a fixed rate ask Oboe for it and Oboe is meant to resample; if it
            // declines, every one of those tunes plays sharp with nothing on screen to say so —
            // which is how "this SPC sounds fast" becomes a fact instead of a suspicion. Empty is
            // the normal answer.
            if (started && !reportedSampleRate) {
                val note = runCatching { opened.sampleRateNote() }.getOrDefault("")
                if (note.isNotEmpty()) {
                    reportedSampleRate = true
                    _state.update { it.copy(message = Message(note)) }
                }
            }

            // What the file cannot say about itself, from the database keyed on its hash. A plain
            // `.mod` has nowhere to record a year and no room for an author beyond the sample names
            // people traditionally abuse for it, so for the largest part of this library the fields
            // the app shows are simply empty (`docs/reference/songdb.md`).
            //
            // **The file wins every field it fills.** A lookup on a hash is a good guess about a
            // tune; what the tune says about itself is not a guess at all. So this fills gaps and
            // never overwrites — which also makes a stale or wrong row harmless rather than
            // authoritative.
            val fromDatabase = trackMetadata.forMd5(md5)
            openMetadata = fromDatabase
            // The file first, then the databases, **for the subsong it opened at** -- not the
            // first: a HES opens at its first track with sound, an Amiga tune past a leading
            // subsong of silence (`LengthSource`).
            val openedAt = described["subsong"]?.toIntOrNull() ?: 0
            val duration = LengthSource.forSubsong(opened.durationSeconds(), openSongLengths, openedAt)
            // The file's own start, whose length its row shows (B77), even when it was opened at its first (C157).
            openStartSubsong = described["start_subsong"]?.toIntOrNull() ?: openedAt
            val startLength = if (openStartSubsong == openedAt) duration
                else LengthSource.forSubsong(0.0, openSongLengths, openStartSubsong)
            _state.update {
                it.copy(
                    playing = started,
                    loadingTrack = false,
                    metadata = merged(described, fromDatabase),
                    // Where the backend actually opened, which is not always the beginning. A HES
                    // or KSS file often has nothing at track 0, so `GmeBackend` starts at the first
                    // track with sound in it and says so here; assuming zero would leave the
                    // subsong strip pointing at silence while music played.
                    subsong = described["subsong"]?.toIntOrNull() ?: 0,
                    subsongCount = opened.subsongCount().coerceAtLeast(1),
                    durationSeconds = duration,
                    positionSeconds = 0.0,
                    message = if (started) it.message else Message(localized.getString(R.string.notice_audio_device_failed), failure = true),
                )
            }
            // Recorded with the name the tune calls itself rather than the filename it arrived
            // under, which is why this waits until after the metadata has been read.
            val describedRef = adoptTitleFrom(described, fromDatabase, ref,
                (startLength * 1000).toLong(), opened.subsongCount().coerceAtLeast(1))
            recordPlayed(describedRef, historyGeneration)
            if (historyGeneration == historyWrites.generation) {
                listeningTrack = describedRef
            }

            prefetchUpcoming()
        }
        openJob = opening
        // However the opening ends, the mark goes with it, unless something newer has taken over.
        opening.invokeOnCompletion { if (openJob === opening) _state.update { it.copy(loadingTrack = false) } }
        opening.start()
    }

    /** Let go of first: the mark now belongs to whatever comes next, and the ending of this one must not take it down. */
    private fun cancelOpening() {
        val opening = openJob
        openJob = null
        opening?.cancel()
    }

    /**
     * The decoder's own metadata, with the database's filling only what it left blank.
     *
     * Kept separate from the read and the write so the rule is one function and one test rather
     * than a condition buried in a state update: **the file wins every field it fills.**
     */
    private fun merged(
        described: Map<String, String>,
        found: com.przunk.protracktor.data.SongDbMetadata.Entry?,
    ): Map<String, String> {
        return PlaybackMetadata.merge(described, found)
    }

    /**
     * Takes the tune's real name and author from its metadata, once we have them.
     *
     * These formats carry a title inside, and it is usually better than the filename -- but there is
     * no way to know it without opening the file, and opening every file during a scan is exactly
     * the wait R9 exists to remove. So names improve as tracks are played, which costs nothing and
     * is the only affordable moment.
     *
     * The filename is kept either way, so identity does not shift under a playlist and the metadata
     * view can still say where a track came from.
     */
    private fun adoptTitleFrom(
        described: Map<String, String>,
        found: com.przunk.protracktor.data.SongDbMetadata.Entry?,
        ref: TrackRef,
        /** The starting tune's length and the file's count of tunes, 0 where the open did not say (B77). */
        lengthMs: Long,
        subsongs: Int,
    ): TrackRef {
        val realTitle = described["title"]?.trim().orEmpty()

        val newTitle = realTitle.ifBlank { ref.title }
        // songdb's credit before the file's own, and neither over an archive's (B76): `Credits`.
        val learnedAuthor = Credits.learned(ref.id, described, found)
        val newAuthor = Credits.kept(ref, learnedAuthor)
        val newLength = lengthMs.takeIf { it > 0 } ?: ref.lengthMs
        val newSubsongs = subsongs.takeIf { it > 0 } ?: ref.subsongs
        val improved = ref.copy(title = newTitle, author = newAuthor, fileName = ref.fileNameOrTitle,
            lengthMs = newLength, subsongs = newSubsongs)
        // Kept with the tune itself, in every playlist that holds it, whichever list it played from:
        // what is learned once is not learned again (C154). Asked even when this row knew it already,
        // because another playlist's copy of the tune may not.
        if (realTitle.isNotBlank() || learnedAuthor != null || lengthMs > 0 || subsongs > 0) {
            scope.launch {
                store.learn(ref.id, realTitle.ifBlank { null }, newAuthor.takeIf { learnedAuthor != null },
                    lengthMs.takeIf { it > 0 }, subsongs.takeIf { it > 0 })
            }
        }
        if (newTitle == ref.title && newAuthor == ref.author && newLength == ref.lengthMs && newSubsongs == ref.subsongs) {
            return improved
        }

        _state.update { state ->
            state.withLearnedTrack(improved).let {
                if (newTitle == ref.title) it else it.copy(justLearned = JustLearned.adding(it.justLearned, listOf(ref.id)))
            }
        }
        // Written straight away rather than waiting for the user to press Save: this is not one of
        // their edits, it is the app learning something, and losing it would mean relearning it on
        // every launch.
        if (_state.value.queue.tracks.any { it.id == ref.id }) playlistSession.scheduleTrackWrite()
        return improved
    }

    /**
     * Times the playlist's rows whose files are on the phone (B77), from the length databases.
     *
     * Nothing is opened -- the file is read and hashed -- so unlike the pass below this needs no
     * decoder, does not wait for silence, and never fetches: a file not on the phone stays untimed
     * until it is played. The formats only a decoder can time (MOD, XM, NSF...) learn it then too.
     */
    private fun resolveLengthsInBackground() {
        lengthJob?.cancel()
        lengthJob = scope.launch {
            val pending = _state.value.queue.tracks.filter { it.lengthMs <= 0 && it.id !in lengthLookedUp }
            if (pending.isEmpty()) return@launch
            val here = browseCache.onPhoneOf(pending.map { it.id })
            for (ref in pending) {
                if (ref.id !in here) continue
                ensureActive()
                // `readHeld`, not `read`: a cached file dropped since the check above is not fetched.
                val bytes = trackFiles.readHeld(ref) ?: continue
                val md5 = withContext(Dispatchers.Default) { Md5.of(bytes) }
                val length = StartLength.of(knownLengths(md5), StartLength.sidStart(bytes))
                if (length <= 0) { lengthLookedUp += ref.id; continue }
                // The row as it is now, which may have learnt more meanwhile.
                val now = _state.value.queue.tracks.firstOrNull { it.id == ref.id } ?: continue
                if (now.lengthMs <= 0) learnStartLength(now, length)
            }
        }
    }

    /**
     * Fills in titles and authors for tracks nobody has played yet.
     *
     * These formats carry their real names inside, and until now a list of three hundred stayed a
     * list of filenames until each had been heard. This opens them in the background instead.
     *
     * **It runs only while nothing is loaded.** Once a requirement: sc68 kept its 68000 emulator in
     * global state until 3.0. Now it is the lowest priority this work should ever have, since it may
     * fetch the files. The consequence — adding a folder mid-playback resolves nothing until you stop —
     * is real and accepted, and smaller since the lists read the titles of files that are already here
     * ([readFileTitle]).
     */
    private fun resolveMetadataInBackground() {
        resolveLengthsInBackground()
        resolveJob?.cancel()
        resolveJob = scope.launch {
            // Only the ones that would learn something. A track whose title already differs from its
            // filename has been resolved before.
            val untitled = _state.value.queue.tracks.filter {
                !it.id.startsWith("amp://") && it.author.isBlank() && it.title == it.fileNameOrTitle
            }
            if (untitled.isEmpty()) return@launch
            // Not a file already read to no title, the one the app did not come back from among them (C160):
            // this runs at every start, so it would end the app at every start. The decoders come first,
            // because that file is written down there before they are given out.
            val read = fileTitleStore.readAmong(untitled.map { it.id }, decoders.await())
            val pending = untitled.filter { it.id !in read }
            if (pending.isEmpty()) return@launch

            for (ref in pending) {
                ensureActive()
                // Anything the user asked for outranks this, indefinitely.
                while (track != null || _state.value.loadingTrack) delay(IDLE_CHECK_MS)
                delay(RESOLVE_GAP_MS)

                // Asked before each, so walking off Wi-Fi stops what has not begun. A row skipped here
                // keeps its file name and is pending again the next time this pass starts.
                if (!BackgroundReads.allowed(ref.id, _state.value.cacheAhead, ::networkIsMetered, browseCache::onPhoneOf)) continue

                val startedAt = SystemClock.elapsedRealtime()
                val bytes = trackFiles.read(ref) ?: continue
                ensureActive()
                if (track != null) continue // something started while the file was being read

                // describe() and close() were on the caller's thread, which is the main one --
                // close() destroys a decoder, and for sc68 that is an emulator being torn down.
                // All of it belongs on the background thread, not just the open.
                val companions = try { trackFiles.companions(ref, bytes) }
                catch (_: TrackFiles.UsfLibraryTooLarge) { continue }
                val md5 = Md5.of(bytes)
                val lengths = knownLengths(md5)
                val (described, length, count) =
                    openForTitle.marking(ref.id) { describeFile(ref, bytes, companions, lengths, backgroundWork) } ?: continue

                // Logged rather than guessed at: when this pass is blamed for stutter, the first
                // explanation offered is rarely the right one, and a number settles it.
                android.util.Log.d(
                    "Protracktor",
                    "resolved ${ref.fileNameOrTitle} in ${SystemClock.elapsedRealtime() - startedAt} ms",
                )
                // The same as playing it teaches, songdb's credit included (B76).
                adoptTitleFrom(described, trackMetadata.forMd5(md5), ref, length, count)
            }
        }
    }

    /**
     * A file opened only to be asked about itself, on [thread]: its description, the length of the tune it
     * starts at in milliseconds (B77), what playing it would show, and how many it holds.
     */
    private suspend fun describeFile(
        ref: TrackRef,
        bytes: ByteArray,
        companions: List<Pair<String, ByteArray>>,
        lengths: List<Double>,
        thread: CoroutineDispatcher,
    ): Triple<Map<String, String>, Long, Int>? = withContext(thread) {
        val opened = NativeEngine.open(bytes, ref.fileNameOrTitle, companions, trackFiles.vblank(ref)).track ?: return@withContext null
        try {
            val text = opened.describe()
            val length = LengthSource.forSubsong(opened.durationSeconds(), lengths, text["subsong"]?.toIntOrNull() ?: 0)
            Triple(text, (length * 1000).toLong(), opened.subsongCount())
        } finally {
            opened.close()
        }
    }

    /**
     * What the file of [ref] says of itself, for a list (B85). **From the phone alone**, the library of a
     * Nintendo 64 tune included: nothing is fetched for a title. Beside whatever plays: every decoder but
     * UADE's was run beside another one under ThreadSanitizer (`scripts/probe-decoders-together.sh`), and
     * the names only UADE plays do not get here ([untitledOnPhone]).
     */
    private suspend fun readFileTitle(ref: TrackRef): FileTitle? {
        val bytes = trackFiles.readHeld(ref) ?: return null
        val companions = if (!Companions.isUsf(bytes)) emptyList() else try {
            trackFiles.usfCompanions(ref.id, bytes, cacheOnly = true).files
        } catch (_: TrackFiles.UsfLibraryTooLarge) {
            return null
        }
        val md5 = withContext(Dispatchers.Default) { Md5.of(bytes) }
        // The names a folder scan opens one at a time (A67) stay one at a time beside it, on the same thread.
        val thread = if (SupportedFormats.safeBesidePlayback(ref.fileNameOrTitle)) scanWork else backgroundWork
        val lengths = knownLengths(md5)
        val (described, length, count) =
            openForTitle.marking(ref.id) { describeFile(ref, bytes, companions, lengths, thread) } ?: return null
        return FileTitle(described["title"]?.trim().orEmpty(),
            Credits.learned(ref.id, described, trackMetadata.forMd5(md5)).orEmpty(), length, count)
    }

    /**
     * The marks of the rows on screen, asked again: after a tune arrives -- an UnExoticA tune brings
     * its whole game with it, so its neighbours change too -- and after a cache or an archive goes.
     */
    private fun refreshOnPhone() {
        scope.launch {
            val ids = _browse.value.onScreenIds()
            val here = browseCache.onPhoneOf(ids)
            _browse.update { if (it.onScreenIds() == ids) it.copy(cachedHere = here) else it }
        }
    }

    /**
     * Whether the network is one the user may pay for by the byte. Asked of the system, which counts
     * a phone's hotspot as metered too -- the right answer for "Wi-Fi only", which means "not on my
     * data".
     */
    private fun networkIsMetered(): Boolean =
        runCatching {
            (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
        }.getOrElse { error ->
            // Taken as metered, which spends nothing -- but **said**, because a swallowed exception here
            // was the whole of the first build's defect: without ACCESS_NETWORK_STATE this threw every
            // time, and "Wi-Fi only" quietly meant "never".
            android.util.Log.w("Protracktor", "cannot tell whether the network is metered", error)
            true
        }

    /**
     * Starts reading whatever comes next.
     *
     * Cancelled and restarted whenever the queue moves, because a read of a track the user has
     * already skipped past is a read competing with the one they are waiting for.
     */
    /**
     * Reads ahead whatever is coming, so pressing next costs nothing.
     *
     * In Random that is several tracks, because Random is where the wait was worst: every tune came
     * off the network and nothing had been decided early enough to fetch it in advance. Deciding
     * early is [fillRandomQueue]'s job; this only fetches what has been decided.
     */
    private fun prefetchUpcoming() {
        val active = _state.value.activePlayback
        val wanted = when (active.source) {
            is QueueSource.Random -> randomHistory.upcoming(READ_AHEAD)
            QueueSource.None, QueueSource.External -> emptyList()
            is QueueSource.Playlist, is QueueSource.Collection -> listOfNotNull((active.next() as? QueueStep.Play)?.queue?.current)
        }
        val schedule = _state.value.schedule
        readAhead.prepare((schedule.pending.map { it.track } + wanted)
            .distinctBy { it.id }.take(READ_AHEAD))
    }

    private fun stopPlayback(keepReadAhead: Boolean = false) {
        sampleListening()
        listening.forget()
        listeningTrack = null
        // Retire the old native/file open whenever an explicit playback command moves on.
        cancelOpening()
        if (!keepReadAhead) readAhead.clear()
        closeCurrentTrack()
        // A retry cannot resurrect the abandoned source.
        pendingRetry = null
        audioFocus.release()
    }

    /** Releases the module. The process is going away; nothing owns native memory after this. */
    fun release() {
        retireAlarmIntent()
        com.przunk.protracktor.alarms.api.MusicAlarms.releasePlayback(context)
        ++playbackEpoch
        resolveJob?.cancel()
        openJob?.cancel()
        stopPlayback()
    }

    private fun sampleListening(completed: Boolean = false) {
        val open = track ?: return
        val now = _state.value
        listening.sample(
            open.positionSeconds(),
            now.playing && now.seekingTo == null && !open.isFinished(),
            completed = completed && now.playing && now.seekingTo == null,
        )
            ?.let(historyWrites::qualify)
    }

    private fun beginListeningAgain(playing: Boolean) {
        // After Clear, only an explicit fresh occurrence may qualify; it also needs a History row.
        val ref = listeningTrack ?: _state.value.current ?: return
        val generation = historyWrites.generation
        if (listeningTrack == null) recordPlayed(ref, generation)
        listeningTrack = ref
        listening.begin(ref.id, generation, 0.0, playing)
    }

}
