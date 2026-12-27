// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.przunk.protracktor.AppLanguage
import com.przunk.protracktor.AppTheme
import com.przunk.protracktor.R
import com.przunk.protracktor.net.Catalogue
import com.przunk.protracktor.player.BrowseDomain
import com.przunk.protracktor.player.PlaybackController
import com.przunk.protracktor.player.PlayerUiState
import com.przunk.protracktor.player.PlayerViewModel
import com.przunk.protracktor.player.QueueLink
import com.przunk.protracktor.player.QueueSource
import com.przunk.protracktor.player.QueueSourceView
import com.przunk.protracktor.player.SessionSource
import com.przunk.protracktor.player.SourcePlaylistEdits
import kotlinx.coroutines.launch

/**
 * The three-layer shell decided in `docs/OPEN_QUESTIONS.md` Q1.
 *
 * The playlist is the only destination. Now Playing expands upward from the dock over it, Browse
 * opens as a modal from the top bar, and back always descends one layer -- the only rule the user
 * has to learn. No side-swiping between pages (R7), and the dock never leaves (R3).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtracktorApp(
    viewModel: PlayerViewModel = viewModel(),
    selectedLanguage: AppLanguage = AppLanguage.SYSTEM,
    onLanguageSelected: (AppLanguage) -> Unit = {},
    selectedTheme: AppTheme = AppTheme.SYSTEM,
    onThemeSelected: (AppTheme) -> Unit = {},
    dynamicColour: Boolean = true,
    onDynamicColourChanged: (Boolean) -> Unit = {},
    /**
     * A file another app asked us to open, or null.
     *
     * Passed in rather than read here, because the intent belongs to the activity and arrives twice
     * over: once in `onCreate` and again in `onNewIntent` when the app is already running.
     * [onExternalOpened] is what stops the same tune restarting on every recomposition.
     */
    externalOpen: android.net.Uri? = null,
    onExternalOpened: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Keep the permission receiver registered across dock and Settings availability changes.
    val floatingControls = rememberFloatingControlsAction(state.restored && state.current != null,
        state.floatingControlsEnabled)
    val savedPlaces by viewModel.savedPlacesState.collectAsStateWithLifecycle()
    val storedBrowse by viewModel.browse.collectAsStateWithLifecycle()
    val recentQueries by viewModel.recentSearches.collectAsStateWithLifecycle()
    val browse = remember(storedBrowse, state.listenedIds, state.learnedTitles, state.learnedLengths) {
        storedBrowse.copy(listenedHere = state.listenedIds, learnedTitles = state.learnedTitles,
            learnedLengths = state.learnedLengths)
    }
    // **One state for where the shell is** (redesign E0): which places are open, and the queue and
    // Now Playing over them. The `show…` names below are views of it, so each call site reads as
    // it did; the precedence and Back's order are `ShellState`'s, tested on the JVM.
    val shell = rememberSaveable(stateSaver = ShellState.Saver) { mutableStateOf(ShellState()) }
    var showNowPlaying by shell.layer({ it.nowPlaying }) { copy(nowPlaying = it) }
    var showQueue by shell.layer({ it.queue }) { copy(queue = it) }
    var playlistSearchOpen by rememberSaveable(state.activePlaylistId) { mutableStateOf(false) }
    var playlistQuery by rememberSaveable(state.activePlaylistId) { mutableStateOf("") }
    var playlistSearchFocused by remember { mutableStateOf(false) }
    var playlistSearchBounds by remember { mutableStateOf<Rect?>(null) }
    var playlistResultsBounds by remember { mutableStateOf<Rect?>(null) }
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val finishPlaylistEditing = {
        if (playlistSearchFocused) {
            focusManager.clearFocus()
            keyboard?.hide()
            playlistSearchFocused = false
        }
    }
    val closePlaylistSearch = {
        finishPlaylistEditing()
        playlistSearchOpen = false
        playlistQuery = ""
    }


    // Keyed on the URI so the same file opened twice in a row still plays, and a recomposition
    // caused by anything else does not restart it.
    LaunchedEffect(externalOpen) {
        val uri = externalOpen ?: return@LaunchedEffect
        // A link to the page at its permanent address is a queue or a tune to hear, not a file (A40).
        if (com.przunk.protracktor.player.QueueLink.isPageLink(uri.toString())) viewModel.openLink(uri.toString())
        else viewModel.playExternal(uri)
        onExternalOpened()
    }

    // **Saved, not merely remembered.** Which full-screen destination is open is navigation state,
    // and it has to survive the activity being rebuilt. Changing the language or the theme calls
    // `recreate()` -- deliberately, so the window is built with the new one -- and with a plain
    // `remember` that dropped the user back on the playlist from inside Settings, which is where
    // they had just been changing the setting. Rotation lost the same thing, silently, and had
    // done all along.
    var showBrowse by shell.screen(ShellScreen.BROWSE)
    // Not saveable: a sheet asking a question should not survive a rotation as an unanswered one.
    var choosingRandomScope by remember { mutableStateOf(false) }
    // Opened from Browse and drawn here, so a run of downloads survives Browse closing under it.
    var choosingDownloads by remember { mutableStateOf(false) }
    var showSettings by shell.screen(ShellScreen.SETTINGS)
    /** Remembered Random destination; opening it does not replace an existing active source. */
    var showRandom by shell.screen(ShellScreen.RANDOM)
    val randomFilters = rememberRandomFilterState(
        active = shell.value.shown == ShellScreen.RANDOM || choosingRandomScope,
        browse = browse,
        preparingDatabase = state.preparingDatabase,
        loadAvailability = viewModel::randomFilterAvailability,
    )
    var showPlaylists by remember { mutableStateOf(false) }

    // **The welcome screen** (B50): decided once what this phone holds is known -- shown on a plain
    // first launch of a fresh install, recorded as seen on an install in use, waiting when the launch
    // opened something from outside (`WelcomeRule`). Saved across recreation, so turning the phone
    // does not answer it.
    val welcomeContext = androidx.compose.ui.platform.LocalContext.current
    var welcomeOpen by rememberSaveable { mutableStateOf(false) }
    var welcomeSettled by rememberSaveable { mutableStateOf(com.przunk.protracktor.Appearance.welcomeSeen(welcomeContext)) }
    val openedFromOutside = remember { externalOpen != null }
    LaunchedEffect(state.restored, browse.knowsWhatIsHeld) {
        if (welcomeSettled) return@LaunchedEffect
        val decision = WelcomeRule.decide(
            seen = com.przunk.protracktor.Appearance.welcomeSeen(welcomeContext),
            known = state.restored && browse.knowsWhatIsHeld,
            inUse = WelcomeRule.inUse(state.playlists, browse.catalogues, browse.folders),
            openedFromOutside = openedFromOutside,
        )
        when (decision) {
            WelcomeRule.Decision.WAIT -> Unit
            WelcomeRule.Decision.SHOW -> { welcomeOpen = true; welcomeSettled = true }
            WelcomeRule.Decision.MARK_SEEN -> {
                com.przunk.protracktor.Appearance.selectWelcomeSeen(welcomeContext, true)
                welcomeSettled = true
            }
            WelcomeRule.Decision.NONE -> welcomeSettled = true
        }
    }
    val closeWelcome = {
        com.przunk.protracktor.Appearance.selectWelcomeSeen(welcomeContext, true)
        welcomeOpen = false
    }

    // The foreground service runs with or without this; only its notification is suppressed. Asked
    // once in the app's life, at the top, rather than in the middle of the user pressing play. An
    // answer of no is respected: nothing asks again or opens settings unprompted. **After the
    // welcome** (B50): not over it, and not before it is known whether there is one.
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU && welcomeSettled && !welcomeOpen) {
        com.przunk.protracktor.permissions.AskOnceUnprompted(com.przunk.protracktor.permissions.AppAccess.NOTIFICATIONS)
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) viewModel.rememberFolder(uri) }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> if (uris.isNotEmpty()) { viewModel.addFiles(uris); showBrowse = false } }

    // A playlist file, not music. Any type: providers disagree about what an .m3u8 is, and a filter
    // that greys out the file the user is pointing at is worse than no filter.
    val playlistPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::importPlaylist) }

    // Generic Browse starts at root, independently of playback. Explicit jumps already have a
    // destination and open through showBrowse instead, without this reset.
    val openBrowse = {
        showQueue = false
        viewModel.openDomain(BrowseDomain.ROOT)
        showBrowse = true
    }
    // Back restores navigation only; the active queue is independent.
    val leaveBrowse = {
        if (!viewModel.browseBack()) showBrowse = false
    }
    // Back from Random: the place before it -- Browse when it was opened from there, the
    // playlist when from the navigation bar (redesign E1).
    val leaveRandom = {
        showRandom = false
    }
    LaunchedEffect(Unit) { viewModel.showBrowse.collect { showQueue = false; showBrowse = true } }
    // Back in Browse: the top of a place opened from the bar is that tab's top, so Back leaves it
    // there instead of walking to Browse's start; deeper, it steps up first (redesign E1, round 2).
    val browseUp = {
        if (BrowseEntry.atTop(shell.value.browseEntry, storedBrowse)) showBrowse = false else leaveBrowse()
    }
    // The bar's two chosen places (round 2), remembered across launches.
    val tabContext = LocalContext.current
    val alarmsAvailable = com.przunk.protracktor.alarms.api.MusicAlarms.enabled
    var navSlots by remember { mutableStateOf(com.przunk.protracktor.Appearance.navSlots(tabContext, alarmsAvailable)) }
    // The navigation bar's tabs, each replacing the stack with its own place.
    val openTab: (ShellTab) -> Unit = { tab ->
        when (tab) {
            ShellTab.PLAYLIST -> { viewModel.returnToPlaylist(); shell.value = shell.value.tab(null) }
            ShellTab.BROWSE -> { viewModel.openDomain(BrowseDomain.ROOT); shell.value = shell.value.tab(ShellScreen.BROWSE) }
            ShellTab.SEARCH -> {
                viewModel.openDomain(BrowseDomain.SEARCH)
                shell.value = shell.value.tab(ShellScreen.BROWSE, BrowseDomain.SEARCH)
            }
            ShellTab.RANDOM -> { viewModel.openRandom(); shell.value = shell.value.tab(ShellScreen.RANDOM) }
            ShellTab.LOCAL, ShellTab.SAVED, ShellTab.ONLINE, ShellTab.HISTORY -> {
                val domain = tab.domain()!!
                viewModel.openDomain(domain)
                shell.value = shell.value.tab(ShellScreen.BROWSE, domain)
            }
            // Its own screen, over whatever is open; Back there returns here. Not a marked tab.
            ShellTab.ALARMS -> com.przunk.protracktor.alarms.api.MusicAlarms.openManager(tabContext)
            ShellTab.MORE -> Unit
        }
    }
    var showMore by remember { mutableStateOf(false) }
    val selectionPresence = remember { SelectionPresence() }

    // The chooser needs an activity; preparing what is shared needed a fetch. The controller does
    // the second and hands the first over here.
    // LocalContext inside an activity's content is that activity, so the chooser starts as a
    // normal child. `LocalActivity` would say this more plainly and arrived in activity-compose
    // 1.10; this project is on 1.9.3.
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.share_chooser)
    // The dock's form, remembered across launches; expanded until chosen otherwise (redesign E2).
    var dockCollapsed by remember { mutableStateOf(com.przunk.protracktor.Appearance.dockCollapsed(context)) }
    // **On a short screen the dock starts collapsed** (C144). A phone on its side is about 360 to 410
    // dp tall, and the full dock with the navigation bar took 250 of them: the list was left behind
    // the seek bar and the playing card. There it can still be expanded, for this time only; the
    // form chosen for the upright phone is not overwritten by what suits it on its side.
    val shortScreen = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < ShortScreen.HEIGHT_DP
    var shortScreenExpanded by remember(shortScreen) { mutableStateOf(false) }
    val hints = remember { Hints.of(context) }
    var hintBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    LaunchedEffect(Unit) {
        viewModel.share.collect { intent ->
            context.startActivity(Intent.createChooser(intent, shareTitle))
        }
    }

    // The scanner is a full-screen destination like Browse and Settings, and back leaves it -- the
    // one rule this shell has (`docs/OPEN_QUESTIONS.md` Q1).
    var scanning by shell.screen(ShellScreen.SCANNER)
    // What shows: the top of the stack. The `show…` views above say whether a place is open at
    // all, which is not the same once places stack (Browse under Random under an author).
    val shown = shell.value.shown
    val atScanner = shown == ShellScreen.SCANNER
    val atSettings = shown == ShellScreen.SETTINGS
    // **One hint at a time, where its control is what one looks at** (B50): none over Settings,
    // the scanner, Now Playing or the welcome. Settings' Show again brought the dock's hint back
    // while Settings was open, where it dimmed Settings and took the next press.
    val activeHint = hints.current(blocked = atSettings || atScanner || showNowPlaying || welcomeOpen)
    val atBrowse = shown == ShellScreen.BROWSE
    val atRandom = shown == ShellScreen.RANDOM
    LaunchedEffect(Unit) { viewModel.scan.collect { scanning = true } }

    // **Where you are, felt when it becomes somewhere else.**
    //
    // Keyed on the destination rather than called from the buttons, because there are a dozen ways
    // to change it — three buttons, two Back handlers, a link arriving, a scan finishing, a random
    // tune starting — and a call at each is a list that goes one short the moment somebody adds a
    // route. The destination is the fact; the taps are only ways of reaching it.
    //
    // The scanner gets the firmer `press()`: opening a camera takes a visible moment to warm up,
    // and it is the one destination that asks for a permission, so an answer to the tap is worth
    // more there than anywhere else. Everything else gets the lightest effect there is.
    HapticOnChange(shell.value.shown?.name ?: "player") { if (scanning) press() else transition() }

    val choosePlaylistLabel = stringResource(R.string.a11y_choose_playlist)
    var pendingSwitch by remember { mutableStateOf<Long?>(null) }
    var pendingQueueSource by remember { mutableStateOf<QueueSource.Playlist?>(null) }
    val revealQueueSource: (QueueSourceView) -> Unit = { destination ->
        if (showQueue) {
            shell.value = shell.value.tab(when (destination) {
                QueueSourceView.BROWSE -> ShellScreen.BROWSE
                QueueSourceView.RANDOM -> ShellScreen.RANDOM
                else -> null
            }).copy(nowPlaying = false)
        }
    }
    var pendingAddToPlaylist by remember { mutableStateOf<List<com.przunk.protracktor.player.TrackRef>?>(null) }
    // Hoisted so Now Playing can send the list to the playing track without owning the list.
    val playlistState = rememberLazyListState()
    // Its own scroll position. Sharing the playlist's would put the Random view wherever the
    // playlist was left, in a list of a different length.
    val randomState = rememberLazyListState()
    val playlistSearchState = rememberLazyListState()
    // Browse's Search, per level, for one visit to Browse: leaving it starts the next visit clean,
    // as its scroll positions do.
    val browseFilters = remember { BrowseFilters() }
    // A Browse list whose selection is said on this bar (History) puts it here while selecting.
    val topSelectionHost = remember { TopSelectionHost() }
    // **History's search, on the top bar** as every Browse level's is (2026-11-12). It asks the
    // database rather than narrowing a list on screen, so it is its own field state; closing it, or
    // leaving History, clears its words, so History is never narrowed by a field nobody can see.
    var historySearching by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(showBrowse) { if (!showBrowse) browseFilters.clear() }
    val browseLevel = browse.levelKey()
    val browseQuery = browseFilters.queryAt(browseLevel)
    val inHistory = atBrowse && !showQueue && storedBrowse.domain == BrowseDomain.HISTORY
    val closeHistorySearch = {
        historySearching = false
        // Always, not only when the words look non-empty: the state read here can lag the field.
        viewModel.setHistoryQuery("")
    }
    LaunchedEffect(inHistory) {
        if (inHistory) { if (storedBrowse.historyQuery.isNotEmpty()) historySearching = true }
        else if (historySearching || storedBrowse.historyQuery.isNotEmpty()) closeHistorySearch()
    }
    LaunchedEffect(showQueue, showSettings, showBrowse, showRandom, scanning, showNowPlaying) {
        if (showQueue || showSettings || showBrowse || showRandom || scanning || showNowPlaying) closePlaylistSearch()
    }
    LaunchedEffect(playlistQuery) {
        if (playlistSearchOpen) playlistSearchState.scrollToItem(0)
    }


    // Newly added tracks land at the end of the list, out of sight. Going to them is half the
    // confirmation that anything happened; the notice is the other half.
    LaunchedEffect(Unit) {
        viewModel.reveal.collect { index -> playlistState.animateScrollToItem(index) }
    }
    val scope = rememberCoroutineScope()
    // Said in the dock, in the tune's place, and gone with the tab it was said on (B79).
    val dockNotice = rememberDockNotice(state.message, viewModel::undoRemoval, viewModel::dismissMessage)
    NoticeTimer(state.message, shell.value.shown to shell.value.tabOf(storedBrowse.domain, navSlots), viewModel::dismissMessage)

    // Over everything, so a row's menu dims all but its row (the owner, 2026-09-26).
    BackHandler(enabled = playlistSearchOpen) {
        if (playlistSearchFocused) finishPlaylistEditing() else closePlaylistSearch()
    }

    val menuFocus = remember { MenuFocus() }
    CompositionLocalProvider(LocalMenuFocus provides menuFocus, LocalSelectionPresence provides selectionPresence,
        LocalHints provides hints, LocalWelcome provides { welcomeOpen = true },
        LocalShellView provides androidx.compose.ui.platform.LocalView.current,
        LocalTopSelection provides topSelectionHost, LocalJustLearned provides state.justLearned) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                topBar = {
                    Column {
                        // The playlist screen's own header, because it is the one that can hold more than fits:
                        // the chip and five actions come to more than a phone is wide once Save and Discard
                        // appear, and a top bar cannot wrap (`docs/STATUS.md` C48).
                        if (!showQueue && shown == null) {
                            PlaylistTopBar(
                                state = state,
                                paired = browse.pairedBrowser,
                                onChoosePlaylist = { showPlaylists = true },
                                onBrowse = openBrowse,
                                onDiscard = viewModel::discardChanges,
                                onSave = viewModel::savePlaylist,
                                onSendToBrowser = viewModel::sendQueueToBrowser,
                                onRescan = viewModel::rescan,
                                onSettings = { showSettings = true },
                                searchOpen = playlistSearchOpen,
                                searchFocused = playlistSearchFocused,
                                query = playlistQuery,
                                onSearch = {
                                    playlistSearchState.requestScrollToItem(playlistState.firstVisibleItemIndex,
                                        playlistState.firstVisibleItemScrollOffset)
                                    playlistSearchOpen = true
                                },
                                onQueryChange = { playlistQuery = it },
                                onCloseSearch = closePlaylistSearch,
                                onFinishEditing = finishPlaylistEditing,
                                onSearchFocus = { playlistSearchFocused = it },
                                onSearchBounds = { playlistSearchBounds = it },
                            )
                        } else TopAppBar(
                            navigationIcon = {
                                val topSelection = topSelectionHost.current.takeIf { atBrowse && !showQueue }
                                if (topSelection != null) {
                                    IconButton(onClick = topSelection.exit, modifier = Modifier.testTag("top-selection-exit")) {
                                        Icon(PlayerIcons.Close, stringResource(R.string.browse_selection_end))
                                    }
                                } else if (showQueue) {
                                    IconButton(onClick = { showQueue = false }) {
                                        Icon(PlayerIcons.Back, stringResource(R.string.action_back))
                                    }
                                } else if (atSettings) {
                                    IconButton(onClick = { showSettings = false }) {
                                        Icon(PlayerIcons.Back, stringResource(R.string.action_back))
                                    }
                                } else if (atBrowse) {
                                    // The same step Back takes: Search first, then the level.
                                    IconButton(onClick = {
                                        if (inHistory && historySearching) closeHistorySearch()
                                        else if (browseQuery != null) browseFilters.close(browseLevel) else browseUp()
                                    }) {
                                        Icon(PlayerIcons.Back, stringResource(R.string.action_back))
                                    }
                                } else if (atRandom) {
                                    // Return to the Browse entry point without changing playback.
                                    IconButton(onClick = leaveRandom) {
                                        Icon(PlayerIcons.Back, stringResource(R.string.action_back))
                                    }
                                }
                            },
                            title = {
                                val topSelection = topSelectionHost.current.takeIf { atBrowse && !showQueue }
                                if (topSelection != null) {
                                    Text(pluralStringResource(R.plurals.browse_selected, topSelection.count, topSelection.count),
                                        modifier = Modifier.testTag("top-selection-count"))
                                } else
                                if (showQueue) Text(stringResource(R.string.queue_title))
                                else if (atSettings) {
                                    Text(stringResource(R.string.settings_title))
                                } else if (inHistory && historySearching) {
                                    BrowseFilterField(
                                        query = storedBrowse.historyQuery,
                                        onQueryChange = viewModel::setHistoryQuery,
                                        onFocus = {},
                                        hint = R.string.history_search_label,
                                    )
                                } else if (atBrowse && browseQuery != null) {
                                    BrowseFilterField(
                                        query = browseQuery,
                                        onQueryChange = { browseFilters.change(browseLevel, it) },
                                        onFocus = { browseFilters.focused = it },
                                    )
                                } else if (atBrowse) {
                                    // The screen names itself; whose folder a digression is in is said by the
                                    // header under the bar, in the shape the dice's own heading has.
                                    // Named by where it is, now that Search, History and Saved places are
                                    // reached from the bar and More rather than from Browse (redesign E4).
                                    Text(stringResource(when (storedBrowse.domain) {
                                        BrowseDomain.SEARCH -> R.string.nav_search
                                        BrowseDomain.HISTORY -> R.string.domain_history_title
                                        BrowseDomain.SAVED -> R.string.saved_places_title
                                        else -> R.string.browse_title
                                    }))
                                } else if (atRandom) {
                                    // The screen says "Playing at random" over its own list, so the bar stays
                                    // out of its way. The playlist chip in particular would be offering to
                                    // switch a playlist that nothing is playing from.
                                    Text(stringResource(R.string.domain_random_title))
                                }
                            },
                            actions = {
                                val topSelection = topSelectionHost.current.takeIf { atBrowse && !showQueue }
                                if (topSelection != null) {
                                    val label = stringResource(if (topSelection.all) R.string.browse_select_none else R.string.browse_select_all)
                                    LabelledAction(PlayerIcons.SelectAll, label, topSelection.toggleAll, slim = true,
                                        modifier = Modifier.width(slimActionWidth(stringResource(R.string.browse_select_all),
                                            stringResource(R.string.browse_select_none))).testTag("top-select-all"))
                                    Spacer(Modifier.width(TOP_BAR_ACTION_EDGE))
                                    return@TopAppBar
                                }
                                // The way out, as opposed to the way back. Back is a stack -- leave the
                                // selection, then up a level, then out -- and from four levels deep that is
                                // four presses even when it is behaving correctly. This is one, from anywhere.
                                // Labelled as well as drawn, because an icon alone does not say where it goes.
                                // Search this level (2026-11-09), as the playlist searches itself. Only
                                // where there is a list to narrow, and gone while its field is open.
                                if (atBrowse && !showQueue && browseQuery == null &&
                                    com.przunk.protracktor.player.BrowseFilter.filterable(browse)) {
                                    val label = stringResource(R.string.playlist_search_action)
                                    LabelledAction(PlayerIcons.Search, label, { browseFilters.open(browseLevel) },
                                        slim = true, modifier = Modifier.width(slimActionWidth(label)).testTag("browse-search-action"))
                                }
                                if (inHistory && !historySearching) {
                                    val label = stringResource(R.string.playlist_search_action)
                                    LabelledAction(PlayerIcons.Search, label, { historySearching = true },
                                        slim = true, modifier = Modifier.width(slimActionWidth(label)).testTag("history-search-action"))
                                }
                                // No way out to the playlist here any more: the navigation bar's
                                // Playlist is that, from every place (redesign E1).
                                if (atBrowse || atRandom) Spacer(Modifier.width(TOP_BAR_ACTION_EDGE))
                            },
                        )
                        // Under whichever bar is showing: the lists wait on the database on every screen (A60).
                        if (state.preparingDatabase) PreparingDatabase()
                    }
                },
                bottomBar = {
                    PlaylistSearchShield(playlistSearchFocused, finishPlaylistEditing) {
                    Column {
                    // The hint shown now, whichever it is, in one place above the dock (B50); what it is
                    // about stays bright in the dimming wherever it is on screen.
                    activeHint?.let { hint ->
                        HintCard(stringResource(hint.text), onDismiss = { hints.markSeen(hint) },
                            modifier = Modifier.testTag("hint-${hint.key}").onGloballyPositioned { hintBounds = it.boundsInRoot() })
                    }
                    // The dock's gestures, once, the first time it has a tune.
                    Box(Modifier.hintAnchor(Hint.DOCK, applies = state.current != null)) {
                    PlayerDock(
                        // The navigation bar is the bottom now and keeps clear of the system bar;
                        // under the scanner, which has no bar, the dock does as it did.
                        insetBottom = selectionPresence.count > 0,
                        collapsed = if (shortScreen) !shortScreenExpanded else dockCollapsed,
                        onCollapsedChange = {
                            hints.markSeen(Hint.DOCK) // done what it describes
                            if (shortScreen) {
                                shortScreenExpanded = !it
                            } else {
                                dockCollapsed = it
                                com.przunk.protracktor.Appearance.selectDockCollapsed(context, it)
                            }
                        },
                        state = state,
                        notice = dockNotice,
                        onSeek = viewModel::seekTo,
                        onKeep = viewModel::keepTransient,
                        onExpand = { hints.markSeen(Hint.DOCK); showQueue = false; showNowPlaying = true },
                        onQueue = { showQueue = !showQueue },
                        onBrowse = openBrowse,
                        onPlayPause = viewModel::togglePlayPause,
                        onLongPlayPause = floatingControls?.onToggle,
                        longPlayPauseLabel = floatingControls?.label,
                        onPrevious = viewModel::previous,
                    onPreviousFile = viewModel::previousFile,
                        onNext = viewModel::next,
                    onNextFile = viewModel::nextFile,
                        onShuffle = viewModel::toggleShuffle,
                        onRepeat = viewModel::cycleRepeat,
                    )
                    }
                    // Selecting rows: the bar steps aside for the selection's own bar (redesign E3).
                    // **WEB keeps the bar too** (2026-11-12): hiding only the bar left the dock and
                    // took away the way out every other place has; the scanner fits above both.
                    if (selectionPresence.count == 0) ShellNavigationBar(
                        selected = if (showMore) ShellTab.MORE else shell.value.tabOf(storedBrowse.domain, navSlots),
                        onSelect = { tab -> if (tab == ShellTab.MORE) showMore = true else openTab(tab) },
                        slots = navSlots,
                    )
                    }
                    }
                },
            ) { insets ->
                Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().then(if (showQueue) Modifier.clearAndSetSemantics { } else Modifier)) {
                if (atScanner) {
                    ScannerScreen(
                        contentPadding = insets,
                        onScanned = { endpoint ->
                            scanning = false
                            viewModel.pairWith(endpoint)
                        },
                        // The link keeps a home, and this is the right one: somebody who cannot scan is
                        // looking at the scanner (`docs/PLAN_HANDOFF.md` §3).
                        onSendLink = {
                            scanning = false
                            viewModel.sendQueueAsLink()
                        },
                        onCancel = { scanning = false },
                    )
                } else if (atSettings) {
                    // The storage figures are read by `refreshCatalogues`, which until now only ran when
                    // somebody opened the online catalogues. Settings can be reached without ever going
                    // near Browse, and a storage section reporting zero because nobody asked would be
                    // worse than one that is missing.
                    LaunchedEffect(Unit) { viewModel.refreshCatalogues() }
                    SettingsScreen(
                        playAllSubsongs = state.playAllSubsongs,
                        stereoMix = state.stereoMix,
                        onStereoMixSelected = viewModel::setStereoMix,
                        balance = state.balance,
                        onBalanceChanged = viewModel::setBalance,
                        trackVolume = state.trackVolume,
                        onTrackVolumeSelected = viewModel::setTrackVolume,
                        floatingControlsEnabled = state.floatingControlsEnabled,
                        onFloatingControlsEnabledChanged = viewModel::setFloatingControlsEnabled,
                        navSlots = navSlots,
                        alarmsAvailable = alarmsAvailable,
                        onNavSlotsChanged = { chosen ->
                            navSlots = chosen
                            com.przunk.protracktor.Appearance.selectNavSlots(tabContext, chosen)
                        },
                        selectedLanguage = selectedLanguage,
                        cacheBytes = browse.storageBytes.first,
                        archiveBytes = browse.archiveBytes,
                        databaseBytes = browse.databaseBytes,
                        replayCount = browse.replayCount,
                        playerCount = browse.playerCount,
                        replayBytes = browse.replayBytes,
                        catalogues = browse.catalogues,
                        // From the collected state, not from the parameter: a successful pairing
                        // rewrites this address, and a value captured where the screen is built would
                        // show the one from before the scan.
                        webPlayer = browse.webPlayer,
                        onWebPlayerChanged = viewModel::setWebPlayer,
                        songLengthCount = browse.songLengthCount,
                        trackMetadataCount = browse.trackMetadataCount,
                        songDbLengthCount = browse.songDbLengthCount,
                        contentPadding = insets,
                        selectedTheme = selectedTheme,
                        dynamicColour = dynamicColour,
                        onThemeSelected = onThemeSelected,
                        onDynamicColourChanged = onDynamicColourChanged,
                        onToggleAllSubsongs = viewModel::toggleAllSubsongs,
                        fallbackLengthSeconds = state.fallbackLengthSeconds,
                        onFallbackLengthChanged = viewModel::setFallbackLength,
                        cacheAhead = state.cacheAhead,
                        onCacheAheadSelected = viewModel::setCacheAhead,
                        shareAudioMinutes = state.shareAudioMinutes,
                        onShareAudioMinutesSelected = viewModel::setShareAudioMinutes,
                        onLanguageSelected = onLanguageSelected,
                        onClearCache = viewModel::clearFetchedCache,
                        onDeleteIndex = viewModel::deleteCatalogueIndex,
                        onDeleteSongMetadata = viewModel::deleteSongMetadata,
                        onDeleteReplayRoutines = viewModel::deleteReplayRoutines,
                    )
                } else if (atBrowse) {
                    BrowseScreen(
                        browse = browse,
                        filters = browseFilters,
                        onSearchBelow = viewModel::searchBelow,
                        onPlayFound = viewModel::playFound,
                        inFront = !showQueue && !showNowPlaying,
                        onUseForAlarms = (viewModel::useForAlarms).takeIf { com.przunk.protracktor.alarms.api.MusicAlarms.enabled },
                        savedPlaces = savedPlaces,
                        onSavePlace = viewModel::saveCurrentPlace,
                        onRemovePlace = viewModel::removeSavedPlace,
                        onOpenPlace = viewModel::openSavedPlace,
                        onRefreshPlaces = viewModel::refreshSavedPlaces,
                        playlistName = state.activePlaylistName,
                        contentPadding = insets,
                        onOpenDomain = viewModel::openDomain,
                        onPickFolder = { folderPicker.launch(null) },
                        onPickFiles = { filePicker.launch(arrayOf("*/*")) },
                        onOpenFolder = viewModel::openFolder,
                        onOpenSubfolder = viewModel::openSubfolder,
                        onStopScan = viewModel::stopScan,
                        onForgetFolder = viewModel::forgetFolder,
                        onScanFolder = viewModel::scanFolder,
                        onIndexCatalogue = viewModel::indexCatalogue,
                        onDownloadSongMetadata = viewModel::downloadSongMetadata,
                        onDownloadReplayRoutines = viewModel::downloadReplayRoutines,
                        onOpenCatalogue = viewModel::openCatalogue,
                        onSearchCatalogue = viewModel::searchCatalogue,
                        onOpenGroup = viewModel::openGroup,
                        // **Open, not just play.** Starting a tune and dropping back onto a playlist
                        // behind glass says nothing about what the dice did; this opens the record it is
                        // about to fill, and rolls once so there is no second press between here and
                        // music.
                        // Random opens over Browse, so Back from it returns here (redesign E1).
                        onRandom = {
                            viewModel.openRandom()
                            showRandom = true
                        },
                        onChooseRandomScope = { choosingRandomScope = true },
                        onQueryChange = viewModel::setQuery,
                        onScope = viewModel::setSearchScope,
                        onTogglePlatform = viewModel::toggleSearchPlatform,
                        onToggleCatalogue = viewModel::toggleSearchCatalogue,
                        onSearch = viewModel::runSearch,
                        recentQueries = recentQueries,
                        onSearchSuggestion = viewModel::searchFor,
                        // Playing from Browse never adds anything and never touches the playlist: whatever
                        // is on screen becomes the queue for as long as you are looking at it.
                        onClearHistory = viewModel::clearHistory,
                        onHistoryPage = viewModel::showHistoryPage,
                        onHistoryQueryChange = viewModel::setHistoryQuery,
                        // Marks the row you are hearing. Browse plays through the results queue, so the
                        // current track is the queue's, not the playlist's.
                        playingId = if (state.manualCurrent) state.schedule.queuedFrom(SessionSource.listOn(browse)) else state.current?.id,
                        playingFromQueue = state.manualCurrent,
                        // What is being fetched, so its row says so by breathing (`docs/WISHLIST.md` B32).
                        loadingId = (if (state.manualCurrent) state.schedule.queuedFrom(SessionSource.listOn(browse)) else state.current?.id)
                            ?.takeIf { state.loadingShown },
                        onEnqueue = { track -> viewModel.enqueueTrack(track, browse.domain == BrowseDomain.HISTORY, SessionSource.listOn(browse)) },
                        // Whose folder, while the dice waits under it — from the moment the jump lands,
                        // not only once something here is playing.
                        digressionAuthor = browse.openAuthor
                            ?.takeIf { browse.arrivedByJump },
                        onShowNeighbours = viewModel::showNeighboursFromBrowse,
                        onShareFile = viewModel::shareFiles,
                        onShareAudio = viewModel::shareAsAudio,
                        onShareLink = viewModel::shareLinks,
                        onSendToWeb = viewModel::sendToWeb,
                        onPlay = { index -> viewModel.playFromResults(browse.tracks, index) },
                        // Stays in Browse (`docs/STATUS.md` C46). Closing it on an add would take away
                        // the list the tracks were picked from and leave the playlist behind the scrim,
                        // since a search result is what is playing. The notice says what was added.
                        onAdd = { tracks -> viewModel.addToPlaylist(tracks) },
                        onAddToOtherPlaylist = { tracks ->
                            pendingAddToPlaylist = tracks
                        },
                    )
                } else if (atRandom) {
                    RandomScreen(
                        state = state,
                        browse = browse,
                        listState = randomState,
                        onPlayAt = viewModel::playRandomAt,
                        onReroll = viewModel::playRandom,
                        onIncludeHeard = { viewModel.setRandomUnheard(false); viewModel.playRandom() },
                        onPickDownloads = { choosingDownloads = true },
                        onEnqueue = { viewModel.enqueueTrack(it, list = QueueSource.RANDOM_LIST) },
                        onUseForAlarms = (viewModel::useForAlarms).takeIf { com.przunk.protracktor.alarms.api.MusicAlarms.enabled },
                        onRemoveAt = viewModel::removeRandomAt,
                        onFilter = { choosingRandomScope = true },
                        onShowNeighbours = viewModel::showNeighboursOf,
                        onShareFile = viewModel::shareFiles,
                        onShareAudio = viewModel::shareAsAudio,
                        onShareLink = viewModel::shareLinks,
                        onSendToWeb = viewModel::sendToWeb,
                        onAddToOtherPlaylist = { track -> pendingAddToPlaylist = listOf(track) },
                        onAddSelectedToPlaylist = { tracks -> pendingAddToPlaylist = tracks },
                        contentPadding = insets,
                    )
                } else {
                    PlaylistScreen(
                        state = state,
                        listState = if (playlistSearchOpen) playlistSearchState else playlistState,
                        searchQuery = playlistQuery,
                        onPlayAt = { index -> finishPlaylistEditing(); viewModel.playAt(index) },
                        onRemoveAt = viewModel::removeTrack,
                        onMove = viewModel::moveTrack,
                        onEnqueue = { viewModel.enqueueTrack(it, list = QueueSource.Playlist(state.activePlaylistId)) },
                        onUseForAlarms = (viewModel::useForAlarms).takeIf { com.przunk.protracktor.alarms.api.MusicAlarms.enabled },
                        onShowNeighbours = viewModel::showNeighboursOf,
                        onShareFile = viewModel::shareFiles,
                        onShareAudio = viewModel::shareAsAudio,
                        onShareLink = viewModel::shareLinks,
                        onSendToWeb = viewModel::sendToWeb,
                        onAddToOtherPlaylist = { track -> pendingAddToPlaylist = listOf(track) },
                        onAddSelectedToPlaylist = { tracks -> pendingAddToPlaylist = tracks },
                        onRemoveMany = viewModel::removeTracks,
                        onBrowse = openBrowse,
                        onPickDownloads = { choosingDownloads = true },
                        // Nothing indexed and no folder granted means Browse opens on a list of
                        // archives that all say "no index" -- a way in that leads nowhere.
                        canBrowse = browse.hasSomethingToBrowse,
                        hasCatalogue = browse.hasCatalogueMusic,
                        onRandom = { openTab(ShellTab.RANDOM) },
                        // Both halves: the playlist comes from one read and what is held from
                        // another, and the empty screen must not speak before either has landed.
                        stateKnown = state.restored && browse.knowsWhatIsHeld,
                        contentPadding = insets,
                        modifier = Modifier.onGloballyPositioned { coordinates ->
                            // The list retains content padding and its viewport; only the scrim's cutout changes.
                            val bounds = coordinates.boundsInRoot()
                            val top = (bounds.top + with(density) { insets.calculateTopPadding().toPx() })
                                .coerceAtMost(bounds.bottom)
                            val bottom = (bounds.bottom - with(density) { insets.calculateBottomPadding().toPx() })
                                .coerceAtLeast(top)
                            playlistResultsBounds = Rect(bounds.left, top, bounds.right, bottom)
                        },
                    )
                }
                }
                AnimatedVisibility(visible = showQueue,
                    enter = slideInVertically(tween(220)) { it }, exit = slideOutVertically(tween(220)) { it },
                    modifier = Modifier.fillMaxSize().padding(insets)) {
                    Surface(Modifier.fillMaxSize().testTag("playback-panel"), color = MaterialTheme.colorScheme.surface) {
                        QueueScreen(state = state,
                            onPlay = { viewModel.playContextEntry(it, state.schedule.generation) },
                            onEnqueue = viewModel::enqueueTrack,
                            onPlayPending = viewModel::playPendingRequest,
                            onRemovePending = viewModel::removePendingRequest,
                            onMovePending = viewModel::movePendingRequest,
                            onClear = viewModel::clearQueue,
                            onOpenSource = { source ->
                                if (source is QueueSource.Playlist && source.id != state.activePlaylistId && state.dirty) {
                                    pendingQueueSource = source
                                    pendingSwitch = source.id
                                } else viewModel.openQueueSource(source, onOpened = { destination ->
                                    revealQueueSource(destination)
                                    // Tunes found below a place come back with the words that found
                                    // them, in that level's Search (B61).
                                    val found = (source as? QueueSource.Collection)?.origin as? SessionSource.Found
                                    if (found != null && destination == QueueSourceView.BROWSE)
                                        browseFilters.change(viewModel.browse.value.levelKey(), found.query)
                                })
                            },
                            onRemoveContext = { viewModel.removeContextEntry(it, state.schedule.generation) })
                    }
                }
                }
            }
            PlaylistSearchDimming(playlistSearchFocused, playlistSearchBounds, playlistResultsBounds)
            MenuFocusDimming(menuFocus)
            HintSpotlight(activeHint != null,
                activeHint?.let { listOfNotNull(hintBounds, hints.anchorOf(it)) }.orEmpty(),
                onDismiss = { activeHint?.let(hints::markSeen) })
            if (welcomeOpen) {
                // Back is Later: the welcome is skippable, and Back must not leave the app from it.
                androidx.activity.compose.BackHandler { closeWelcome() }
                WelcomeScreen(
                    onCatalogues = { closeWelcome(); choosingDownloads = true },
                    onFolder = { closeWelcome(); folderPicker.launch(null) },
                    onLater = closeWelcome,
                )
            }
        }
    }

    // The shown place's Back, from `ShellState.back`; the queue's and Now Playing's come first.
    val back = shell.value.back()
    BackHandler(enabled = back != ShellBack.Nothing) {
        when (back) {
            is ShellBack.Close -> shell.value = shell.value.with(back.screen, false)
            // History's open search closes first, as the bar's arrow does; a handler of its own
            // lost to this one, which then left History with the words still set.
            ShellBack.BrowseUp -> if (inHistory && historySearching) closeHistorySearch() else browseUp()
            ShellBack.Nothing -> Unit
        }
    }

    // **Here rather than inside Browse.** The Random view's Filter button opens the same sheet,
    // and a sheet that exists only under one destination cannot be reached from another
    // (`docs/PLAN_RANDOM.md`).
    if (choosingDownloads) {
        DownloadPicker(
            browse = browse,
            onDownload = viewModel::downloadSelected,
            onStop = viewModel::cancelDownloads,
            onDismiss = { choosingDownloads = false },
        )
    }

    if (choosingRandomScope) {
        RandomScopeSheet(
            browse = browse,
            filters = randomFilters,
            onDownloadFavourites = viewModel::downloadFavourites,
            onUnheard = {
                viewModel.setRandomUnheard(it)
                if (atRandom) viewModel.openRandom()
            },
            onPick = {
                viewModel.setRandomScope(it)
                // Chosen over a Random that found nothing: the new filter is the way on from there.
                if (atRandom) viewModel.openRandom()
                choosingRandomScope = false
            },
            onDismiss = { choosingRandomScope = false },
        )
    }

    BackHandler(enabled = showQueue) { showQueue = false }

    if (showMore) MoreSheet(
        MoreActions(
            onAlarms = { com.przunk.protracktor.alarms.api.MusicAlarms.openManager(context) }
                .takeIf { com.przunk.protracktor.alarms.api.MusicAlarms.enabled },
            webIcon = if (browse.pairedBrowser) PlayerIcons.Link else PlayerIcons.QrCode,
            onWeb = viewModel::sendQueueToBrowser,
            onWebHold = viewModel::rescan,
            onSettings = { shell.value = shell.value.tab(ShellScreen.SETTINGS) },
        ),
        onDismiss = { showMore = false },
    )

    if (showNowPlaying) {
        // Back closes the overlay before it closes the app. Without this the user's escape from a
        // full-screen sheet is to hunt for a drag handle.
        BackHandler { showNowPlaying = false }
        ModalBottomSheet(
            onDismissRequest = { showNowPlaying = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            NowPlaying(
                state = state,
                onSeek = viewModel::seekTo,
                // Only when what is playing is actually in the list. During Random or a search there
                // is nothing to show, and a button that lands nowhere is worse than no button.
                onShowInPlaylist = state.queue.currentIndex
                    ?.takeIf { !state.awayFromPlaylist }
                    ?.let { index ->
                        {
                            showNowPlaying = false
                            closePlaylistSearch()
                            scope.launch { playlistState.animateScrollToItem(index) }
                        }
                    },
                // The Random case is why this is here rather than only in the row menu: during
                // Random the playlist is behind glass and the row menu cannot be reached at all,
                // and a tune played at random is exactly the one you want to ask this about.
                onShowNeighbours = state.current
                    ?.takeIf { Catalogue.owning(it.id)?.isOnlineOnly == false }
                    ?.let { track ->
                        {
                            showNowPlaying = false
                            viewModel.showNeighboursOf(track)
                        }
                    },
                onSelectSubsong = viewModel::selectSubsong,
                onToggleAllSubsongs = viewModel::toggleAllSubsongs,
                onShareFile = state.current?.let { track -> { viewModel.shareFile(track) } },
                onShareAudio = state.current?.let { track -> { viewModel.shareAsAudio(track) } },
                onUseForAlarms = state.current?.takeIf { com.przunk.protracktor.alarms.api.MusicAlarms.enabled }?.let { track -> { viewModel.useForAlarms(track) } },
                onShareLink = state.current
                    ?.takeIf { Catalogue.owning(it.id) != null }
                    ?.let { track -> { viewModel.shareLink(track) } },
                onSendToWeb = state.current
                    ?.takeIf { QueueLink.canSend(it) }
                    ?.let { track -> { viewModel.sendToWeb(listOf(track)) } },
                onAddToOtherPlaylist = state.current?.let { track ->
                    {
                        showNowPlaying = false
                        pendingAddToPlaylist = listOf(track)
                    }
                },
            )
        }
    }

    if (showPlaylists) {
        BackHandler { showPlaylists = false }
        PlaylistSheet(
            state = state,
            viewModel = viewModel,
            // Switching abandons unsaved edits, so ask before losing them rather than after.
            onSelect = { id ->
                pendingQueueSource = null
                if (state.dirty) pendingSwitch = id else viewModel.switchToPlaylist(id)
            },
            onImport = { playlistPicker.launch(arrayOf("*/*")) },
            onDismiss = { showPlaylists = false },
        )
    }

    state.pendingLink?.let { link ->
        ForeignLinkDialog(link.foreign, onPlay = viewModel::confirmLink, onCancel = viewModel::cancelLink)
    }

    pendingSwitch?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingSwitch = null; pendingQueueSource = null },
            title = { Text(stringResource(R.string.playlist_unsaved_title)) },
            text = { Text(stringResource(R.string.playlist_unsaved_body)) },
            confirmButton = {
                TextButton(onClick = {
                    val source = pendingQueueSource
                    if (source != null) viewModel.openQueueSource(source, SourcePlaylistEdits.SAVE, revealQueueSource)
                    else { viewModel.savePlaylist(); viewModel.switchToPlaylist(target) }
                    pendingSwitch = null
                    pendingQueueSource = null
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    val source = pendingQueueSource
                    if (source != null) viewModel.openQueueSource(source, SourcePlaylistEdits.DISCARD, revealQueueSource)
                    else viewModel.switchToPlaylist(target)
                    pendingSwitch = null
                    pendingQueueSource = null
                }) { Text(stringResource(R.string.action_discard)) }
            },
        )
    }

    pendingAddToPlaylist?.let { tracks ->
        AddToPlaylistDialog(
            tracks = tracks,
            playlists = state.playlists,
            activePlaylistId = state.activePlaylistId,
            onSelectPlaylist = { playlist ->
                viewModel.addToPlaylist(playlist.id, tracks)
                pendingAddToPlaylist = null
            },
            onCreatePlaylist = { name ->
                viewModel.createPlaylistAndAdd(name, tracks)
                pendingAddToPlaylist = null
            },
            onDismiss = { pendingAddToPlaylist = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistSheet(
    state: com.przunk.protracktor.player.PlayerUiState,
    viewModel: PlayerViewModel,
    onSelect: (Long) -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        PlaylistSwitcher(
            playlists = state.playlists,
            activeId = state.activePlaylistId,
            onSelect = { id ->
                onSelect(id)
                onDismiss()
            },
            onCreate = viewModel::createPlaylist,
            onRename = viewModel::renamePlaylist,
            onDelete = viewModel::deletePlaylist,
            onImport = { onImport(); onDismiss() },
            onExport = { id -> viewModel.exportPlaylist(id); onDismiss() },
        )
    }
}

/** Playlist name above equal-width actions; their width adapts to labels and available space. */
@Composable
internal fun PlaylistTopBar(
    state: PlayerUiState,
    paired: Boolean,
    onChoosePlaylist: () -> Unit,
    onBrowse: () -> Unit,
    onDiscard: () -> Unit,
    onSave: () -> Unit,
    onSendToBrowser: () -> Unit,
    onRescan: () -> Unit,
    onSettings: () -> Unit,
    searchOpen: Boolean = false,
    searchFocused: Boolean = false,
    query: String = "",
    onSearch: () -> Unit = {},
    onQueryChange: (String) -> Unit = {},
    onCloseSearch: () -> Unit = {},
    onFinishEditing: () -> Unit = {},
    onSearchFocus: (Boolean) -> Unit = {},
    onSearchBounds: (Rect) -> Unit = {},
) {
    val preferredActionWidth = slimActionWidth(
        stringResource(R.string.action_browse), stringResource(R.string.action_discard),
        stringResource(R.string.action_save), stringResource(R.string.action_send_to_browser),
        stringResource(R.string.settings_title),
    )
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(
            verticalArrangement = Arrangement.spacedBy(TOP_BAR_SEAM),
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = TOP_BAR_EDGE, vertical = TOP_BAR_SEAM),
        ) {
            // Shared out evenly when the row cannot give every action its preferred width, keeping
            // room for the playlist's name rather than squeezing the last button (C48's rule).
            BoxWithConstraints(Modifier.fillMaxWidth()) {
            val actionCount = if (state.dirty) 3 else 1
            val actionWidth = minOf(maxOf(preferredActionWidth, slimActionWidth(stringResource(R.string.playlist_search_action))),
                (maxWidth - PLAYLIST_NAME_MIN_WIDTH) / actionCount)
            PlaylistSearchHeader(
                actionWidth = actionWidth,
                name = state.activePlaylistName ?: stringResource(R.string.playlist_default_name),
                count = state.queue.tracks.size,
                total = remember(state.queue.tracks) { com.przunk.protracktor.player.PlaylistTotal.of(state.queue.tracks) },
                searchOpen = searchOpen,
                query = query,
                onChoosePlaylist = onChoosePlaylist,
                onSearch = onSearch,
                onQueryChange = onQueryChange,
                onClose = onCloseSearch,
                onDone = onFinishEditing,
                onFocus = onSearchFocus,
                onBounds = onSearchBounds,
                // **In the same row, not a row of their own** (redesign E1): Browse, WEB and
                // Settings went to the navigation bar and More, and a row appearing only while
                // editing pushed the whole list down under a finger dragging a row. A permanently
                // lit Save teaches nothing about whether the list on screen is the list on disk.
                trailing = {
                    if (state.dirty) {
                        LabelledAction(
                            icon = PlayerIcons.Discard,
                            label = stringResource(R.string.action_discard),
                            onClick = onDiscard,
                            slim = true,
                            modifier = Modifier.width(actionWidth),
                        )
                        LabelledAction(
                            icon = PlayerIcons.Save,
                            label = stringResource(R.string.action_save),
                            onClick = onSave,
                            slim = true,
                            modifier = Modifier.width(actionWidth),
                        )
                    }
                },
            )
            }
        }
    }
}

/** What the playlist's name keeps of the header row when actions share the rest. */
private val PLAYLIST_NAME_MIN_WIDTH = 112.dp

/** The gap between any two controls on the top bar. */
private val TOP_BAR_SEAM = 6.dp

/** The inset between the last control and the edge of the screen. Not a seam; a margin. */
private val TOP_BAR_EDGE = 8.dp

/** The top app bar adds 4dp beyond the action's seam; cancel it to match the session header. */
private val TOP_APP_BAR_ACTION_PADDING = 4.dp
private val TOP_BAR_ACTION_EDGE = SESSION_HEADER_EDGE - TOP_APP_BAR_ACTION_PADDING

/**
 * What the title/actions boundary swallows, added back.
 *
 * **Measured on a device, not computed.** Every other gap on this bar is arithmetic — two known
 * paddings either side of a known spacer — but this one crosses between two slots the top bar lays
 * out itself, and how much they leave between them is not ours to know. A pixel short is visible
 * on a screen and in no formula here, which is the only instrument there is for this.
 */
private val TOP_BAR_SLOT_SEAM = 1.dp

/**
 * What `LabelledAction` already puts on each of its own sides.
 *
 * Subtracted wherever a seam is built by hand, so the bar's gaps are equal whether the two things
 * either side are both buttons, or a button and the playlist chip. Getting this wrong is what made
 * the space around Browse look unlike the space between Discard, Save and Settings.
 */
private val LABELLED_ACTION_INSET = 3.dp


/** Where a screen counts as short (C144): below this height the full dock leaves the list too little. */
internal object ShortScreen {
    const val HEIGHT_DP = 480
}
