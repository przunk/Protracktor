// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.ui.platform.testTag

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import com.przunk.protracktor.player.Platforms
import com.przunk.protracktor.player.RandomScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.przunk.protracktor.R
import com.przunk.protracktor.player.BrowseFilter
import com.przunk.protracktor.data.CatalogueGroup
import com.przunk.protracktor.data.CatalogueSummary
import com.przunk.protracktor.net.Catalogue
import com.przunk.protracktor.player.BrowseDomain
import com.przunk.protracktor.player.DownloadKeys
import com.przunk.protracktor.player.DownloadSizes
import com.przunk.protracktor.player.BrowseState
import com.przunk.protracktor.player.HistoryPages
import com.przunk.protracktor.player.LearnedTitles
import com.przunk.protracktor.player.QueueLink
import com.przunk.protracktor.player.SearchScope
import com.przunk.protracktor.player.TrackRef
import com.przunk.protracktor.player.TrackRowText
import com.przunk.protracktor.player.SavedPlacesState
import com.przunk.protracktor.player.SavedPlaceKey
import com.przunk.protracktor.player.saveablePlace

/**
 * Browse: a full screen, one component, four domains.
 *
 * The choice of *where to look* comes first — local disk, the online archives, a random pick, or
 * a search — rather than "add a folder" being the only thing on offer. Everything below that is
 * the same list-and-tick machinery whatever the source, which is why one component covers all
 * four.
 */
@Composable
fun BrowseScreen(
    browse: BrowseState,
    playlistName: String?,
    contentPadding: PaddingValues,
    onOpenDomain: (BrowseDomain) -> Unit,
    onPickFolder: () -> Unit,
    onPickFiles: () -> Unit,
    onOpenFolder: (com.przunk.protracktor.data.GrantedFolder) -> Unit,
    onOpenSubfolder: (String) -> Unit = {},
    onStopScan: () -> Unit = {},
    onForgetFolder: (String) -> Unit,
    onScanFolder: (com.przunk.protracktor.data.GrantedFolder) -> Unit,
    onIndexCatalogue: (String) -> Unit,
    onDownloadSongMetadata: () -> Unit,
    onDownloadReplayRoutines: () -> Unit,
    onOpenCatalogue: (CatalogueSummary) -> Unit,
    onSearchCatalogue: (String) -> Unit = {},
    onOpenGroup: (String) -> Unit,
    onRandom: () -> Unit,
    onChooseRandomScope: () -> Unit,
    onQueryChange: (String) -> Unit,
    onScope: (SearchScope) -> Unit,
    onToggleCatalogue: (String) -> Unit,
    onTogglePlatform: (String) -> Unit,
    onSearch: () -> Unit,
    recentQueries: List<String>,
    onSearchSuggestion: (String) -> Unit,
    onClearHistory: () -> Unit,
    onHistoryPage: (Int) -> Unit = {},
    onHistoryQueryChange: (String) -> Unit,
    playingId: String?,
    /** Whether [playingId] plays from the queue, put there from the list shown (B82). */
    playingFromQueue: Boolean = false,
    loadingId: String?,
    /**
     * Whose folder this is, while a Random session waits under it (`docs/BACKLOG.md` A41), or null.
     *
     * The heading it draws is the dice's own shape — icon, what this is, and under it which one —
     * because a digression is the same kind of state: something plays from somewhere that is not
     * the playlist, and there is a way back.
     */
    digressionAuthor: String? = null,
    onShowNeighbours: (TrackRef) -> Unit,
    onShareFile: (List<TrackRef>) -> Unit,
    onShareAudio: (TrackRef) -> Unit,
    onShareLink: (List<TrackRef>) -> Unit,
    onSendToWeb: (List<TrackRef>) -> Unit,
    onPlay: (Int) -> Unit,
    onAdd: (List<TrackRef>) -> Unit,
    onAddToOtherPlaylist: (List<TrackRef>) -> Unit = {},
    onEnqueue: ((TrackRef) -> Unit)? = null,
    onUseForAlarms: ((TrackRef) -> Unit)? = null,
    savedPlaces: SavedPlacesState = SavedPlacesState(),
    onSavePlace: () -> Unit = {},
    onRemovePlace: (SavedPlaceKey) -> Unit = {},
    onOpenPlace: (SavedPlaceKey) -> Unit = {},
    onRefreshPlaces: () -> Unit = {},
    /** Search on this level (2026-11-09); the bar above owns the field, this screen the list. */
    filters: BrowseFilters = remember { BrowseFilters() },
    /** Finds the tunes below this level that match Search (`BrowseFilter.below`) into the state. */
    onSearchBelow: suspend (level: String, query: String) -> Unit = { _, _ -> },
    /** Plays the tunes found below from the index, under the words that found them. */
    onPlayFound: (List<TrackRef>, Int, String) -> Unit = { _, _, _ -> },
    /**
     * Whether Browse is what Back reaches: false while the queue or Now Playing covers it, when its
     * Search and selection must leave Back to what is in front.
     */
    inFront: Boolean = true,
) {
    val filterLevel = browse.levelKey()
    val filter = filters.queryAt(filterLevel).orEmpty()
    val below = rememberTunesBelow(
        level = filterLevel, query = filter, enabled = BrowseFilter.below(browse) != null,
        contents = listOf(browse.loading, browse.groups.size, browse.folderAll.size),
        found = browse.below, search = onSearchBelow,
    )
    val onPlayBelow: (Int) -> Unit = { index -> onPlayFound(below.tracks, index, filter) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    // Registered before the lists' own selection handler, so Back leaves a selection first, then
    // the keyboard, then Search, and only then the level -- one step each, as the playlist does.
    BackHandler(enabled = inFront && filters.queryAt(filterLevel) != null) {
        if (filters.focused) focusManager.clearFocus() else filters.close(filterLevel)
    }
    // One per Browse session. It dies when Browse closes, which is what makes a fresh entry start
    // at the top (`docs/STATUS.md` C6) while a descent and return does not.
    val scroll = rememberBrowseScroll()

    // **A step through the catalogue, felt.** Keyed on where Browse is rather than on the taps
    // that got it there: descending, Back, "more from this author" and the jump a search result
    // makes all end up changing these five fields, and a call at each of those sites would be a
    // list that goes stale the first time a sixth route is added.
    //
    // `transition()` is the lightest thing in `Haptics`, on purpose — this fires on every level of
    // every descent, which is the most frequent haptic in the app by a wide margin.
    HapticOnChange(
        listOf(
            browse.domain,
            browse.openFolder,
            browse.openCatalogue?.id,
            browse.openFormat,
            browse.openAuthor,
        )
    ) { transition() }

    androidx.compose.runtime.CompositionLocalProvider(LocalBrowseInFront provides inFront) {
    Column(modifier = Modifier.fillMaxSize().padding(contentPadding)) {
        if (digressionAuthor != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                // The dice's own header height, so switching between the two screens does not
                // move the icon.
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SESSION_HEADER_HEIGHT)
                    .padding(horizontal = 16.dp),
            ) {
                Icon(
                    imageVector = PlayerIcons.Detour,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.browsing_author),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = digressionAuthor,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        // **No banner here, deliberately.** One naming the running downloads above the list means
        // starting a download pushes the whole list down and finishing it pulls the list back up,
        // while the row that was tapped is already saying the same thing with its own spinner.
        //
        // Both things such a banner would carry live in the rows instead: `DownloadAction` says
        // "indexing…" under its spinner, and the replay row -- the one download that counts its
        // files -- shows the count in its own supporting line.

        when (browse.domain) {
            BrowseDomain.SAVED -> SavedPlacesScreen(
                state = savedPlaces, onOpen = onOpenPlace, onRemove = onRemovePlace,
                onPrepare = { onOpenDomain(BrowseDomain.ONLINE) }, onRetry = onRefreshPlaces,
            )
            BrowseDomain.ROOT -> DomainChooser(
                browse = browse,
                onOpenDomain = onOpenDomain,
                onRandom = onRandom,
                onChooseRandomScope = onChooseRandomScope,
            )
            BrowseDomain.LOCAL -> LocalDomain(
                browse = browse,
                scroll = scroll,
                playlistName = playlistName,
                playingId = playingId,
                playingFromQueue = playingFromQueue,
                loadingId = loadingId,
                onShowNeighbours = onShowNeighbours,
                onShareFile = onShareFile,
                onShareAudio = onShareAudio,
                onShareLink = onShareLink,
                onSendToWeb = onSendToWeb,
                onPickFolder = onPickFolder,
                onPickFiles = onPickFiles,
                onOpenFolder = onOpenFolder,
                onStopScan = onStopScan,
                onOpenSubfolder = onOpenSubfolder,
                filter = filter,
                below = below,
                onPlayBelow = onPlayBelow,
                onForgetFolder = onForgetFolder,
                onScanFolder = onScanFolder,
                onPlay = onPlay,
                onAdd = onAdd,
                onAddToOtherPlaylist = onAddToOtherPlaylist,
                onEnqueue = onEnqueue,
                onUseForAlarms = onUseForAlarms,
            )
            BrowseDomain.ONLINE -> Column {
                browse.saveablePlace()?.let { key ->
                    SavedPlaceHeader(key, savedPlaces, onSavePlace, { onRemovePlace(key) }, onRefreshPlaces)
                }
                OnlineDomain(
                    browse = browse,
                    scroll = scroll,
                    playlistName = playlistName,
                    playingId = playingId,
                    playingFromQueue = playingFromQueue,
                    loadingId = loadingId,
                    onShowNeighbours = onShowNeighbours,
                    onShareFile = onShareFile,
                    onShareAudio = onShareAudio,
                    onShareLink = onShareLink,
                    onSendToWeb = onSendToWeb,
                    onIndexCatalogue = onIndexCatalogue,
                    onDownloadSongMetadata = onDownloadSongMetadata,
                    onDownloadReplayRoutines = onDownloadReplayRoutines,
                    onOpenCatalogue = onOpenCatalogue,
                    onSearchCatalogue = onSearchCatalogue,
                    onOpenGroup = onOpenGroup,
                    filter = filter,
                    below = below,
                    onPlayBelow = onPlayBelow,
                    onPlay = onPlay,
                    onAdd = onAdd,
                    onAddToOtherPlaylist = onAddToOtherPlaylist,
                    onEnqueue = onEnqueue,
                    onUseForAlarms = onUseForAlarms,
                )
            }
            BrowseDomain.HISTORY -> key(browse.historyVisit) {
                HistoryDomain(
                    browse = browse,
                    playlistName = playlistName,
                    playingId = playingId,
                    playingFromQueue = playingFromQueue,
                    loadingId = loadingId,
                    onShowNeighbours = onShowNeighbours,
                    onShareFile = onShareFile,
                    onShareAudio = onShareAudio,
                    onShareLink = onShareLink,
                    onSendToWeb = onSendToWeb,
                    onClearHistory = onClearHistory,
                    onHistoryPage = onHistoryPage,
                    onHistoryQueryChange = onHistoryQueryChange,
                    onPlay = onPlay,
                    onAdd = onAdd,
                    onAddToOtherPlaylist = onAddToOtherPlaylist,
                    onEnqueue = onEnqueue,
                    onUseForAlarms = onUseForAlarms,
                )
            }
            BrowseDomain.SEARCH -> SearchDomain(
                browse = browse,
                scroll = scroll,
                playlistName = playlistName,
                playingId = playingId,
                playingFromQueue = playingFromQueue,
                loadingId = loadingId,
                onShowNeighbours = onShowNeighbours,
                onShareFile = onShareFile,
                onShareAudio = onShareAudio,
                onShareLink = onShareLink,
                onSendToWeb = onSendToWeb,
                onQueryChange = onQueryChange,
                onScope = onScope,
                onToggleCatalogue = onToggleCatalogue,
                onTogglePlatform = onTogglePlatform,
                onSearch = onSearch,
                recentQueries = recentQueries,
                onSearchSuggestion = onSearchSuggestion,
                onPlay = onPlay,
                onAdd = onAdd,
                onAddToOtherPlaylist = onAddToOtherPlaylist,
                onEnqueue = onEnqueue,
                onUseForAlarms = onUseForAlarms,
            )
        }
    }
    }
}

@Composable
private fun DomainChooser(
    browse: BrowseState,
    onOpenDomain: (BrowseDomain) -> Unit,
    onRandom: () -> Unit,
    onChooseRandomScope: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            DomainRow(
                icon = PlayerIcons.Folder,
                title = stringResource(R.string.domain_local_title),
                subtitle = stringResource(R.string.domain_local_body),
                onClick = { onOpenDomain(BrowseDomain.LOCAL) },
            )
        }
        item {
            DomainRow(
                icon = PlayerIcons.BookmarkFilled,
                title = stringResource(R.string.saved_places_title),
                subtitle = stringResource(R.string.saved_places_body),
                onClick = { onOpenDomain(BrowseDomain.SAVED) },
            )
        }
        item {
            DomainRow(
                icon = PlayerIcons.Cloud,
                title = stringResource(R.string.domain_online_title),
                subtitle = stringResource(R.string.domain_online_body),
                onClick = { onOpenDomain(BrowseDomain.ONLINE) },
            )
        }
        item {
            // The scope lives in the title and the subtitle, the way the search field's label
            // carries what a search covers. A dice that quietly remembered a setting would have
            // stopped being a dice; saying it out loud is what lets it remember one at all.
            val scopeName = when (val scope = browse.randomScope) {
                is RandomScope.Everything -> null
                is RandomScope.Favourites -> stringResource(R.string.random_scope_favourites)
                is RandomScope.OnPlatform -> Platforms.byId(scope.platformId)?.name
            }.let { name ->
                listOfNotNull(name, stringResource(R.string.random_unheard_short).takeIf { browse.randomUnheard })
                    .joinToString(" · ").ifEmpty { null }
            }
            DomainRow(
                icon = PlayerIcons.Dice,
                title = scopeName?.let {
                    stringResource(R.string.domain_random_title_scoped, it)
                } ?: stringResource(R.string.domain_random_title),
                subtitle = stringResource(
                    if (scopeName != null) R.string.domain_random_body_scoped
                    else R.string.domain_random_body
                ),
                onClick = onRandom,
                onLongClick = onChooseRandomScope,
                longClickLabel = stringResource(R.string.a11y_choose_random_scope),
            )
        }
        item {
            DomainRow(
                icon = PlayerIcons.Search,
                title = stringResource(R.string.domain_search_title),
                subtitle = stringResource(R.string.domain_search_body),
                onClick = { onOpenDomain(BrowseDomain.SEARCH) },
            )
        }
        if (com.przunk.protracktor.alarms.api.MusicAlarms.enabled) item {
            DomainRow(PlayerIcons.Alarm, stringResource(R.string.alarm_title),
                stringResource(R.string.alarm_intro), onClick = {
                    com.przunk.protracktor.alarms.api.MusicAlarms.openManager(context)
                })
        }
        item {
            DomainRow(
                icon = PlayerIcons.History,
                title = stringResource(R.string.domain_history_title),
                subtitle = stringResource(R.string.domain_history_body),
                onClick = { onOpenDomain(BrowseDomain.HISTORY) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DomainRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null,
) {
    val haptics = rememberHaptics()
    val currentClick by rememberUpdatedState(onClick)
    val currentLongClick by rememberUpdatedState(onLongClick)
    val rememberedClick = remember { { currentClick() } }
    val rememberedLongClick: () -> Unit = remember {
        {
            haptics.gestureEnd()
            currentLongClick?.invoke()
        }
    }
    // **A row of its own rather than a `ListItem`, because these rows must not change size.** The
    // Random row's words depend on what the dice is set to, and a `ListItem` grows with them: with
    // "everything" the second line wraps, the row gets taller, the icon sits above centre and
    // every row under it moves a few pixels. A fixed height tall enough for two lines makes the
    // list stand still whatever the scope says.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(DOMAIN_ROW_HEIGHT)
            // `combinedClickable` only where a row has a second action -- `clickable` elsewhere, so
            // a row with nothing to hold does not advertise a long press to TalkBack that does
            // nothing.
            .then(
                if (onLongClick == null) {
                    Modifier.clickable(onClick = rememberedClick)
                } else {
                    // Remembered handlers, for the reason `PlayerDock.TransportButton` sets out at
                    // length: a fresh lambda restarts the gesture detector, and a detector
                    // restarted under a finger that is still down starts timing another long press.
                    Modifier.combinedClickable(
                        onClick = rememberedClick,
                        onLongClickLabel = longClickLabel,
                        onLongClick = rememberedLongClick,
                    )
                }
            )
            .padding(horizontal = 16.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(BROWSE_LEADING_ICON_SIZE))
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * How tall the rows at the root of Browse stand, whatever their words.
 *
 * Room for a title and two lines under it: the Random row says what the dice is set to, and that
 * sentence is a line longer for some scopes than for others.
 */
private val DOMAIN_ROW_HEIGHT = 78.dp

// Keep root and online text starts aligned despite their different row implementations (C111).
private val BROWSE_LEADING_ICON_SIZE = 28.dp

/**
 * Where the dice picks from.
 *
 * The **same chips as the search filter**, down to the rule that a platform with nothing indexed is
 * drawn disabled — one vocabulary for "which machine", not two. `Platforms` and the counts were
 * built for the search and are reused whole.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun RandomScopeSheet(
    browse: BrowseState,
    filters: RandomFilterState,
    onPick: (RandomScope) -> Unit,
    onUnheard: (Boolean) -> Unit,
    onDownloadFavourites: () -> Unit,
    onDismiss: () -> Unit,
) {
    val available = filters.availability
    // Open in full: half way up, "Not heard yet" was under the screen's edge, with nothing to say so.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(
                text = stringResource(R.string.random_scope_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StateChip(
                    selected = browse.randomScope is RandomScope.Everything,
                    onClick = { onPick(RandomScope.Everything) },
                    label = { Text(stringResource(R.string.random_scope_everything)) },
                )
                // Beside "Everything" rather than among the platforms, because it is not one: it cuts
                // across every machine in the list. Disabled with a reason the sheet can show, since a
                // chip that is simply dead is the complaint the platform chips already earned.
                StateChip(
                    selected = browse.randomScope is RandomScope.Favourites,
                    enabled = available != null && available.favouriteCount > 0,
                    onClick = { onPick(RandomScope.Favourites) },
                    label = { Text(stringResource(R.string.random_scope_favourites)) },
                )
                Platforms.all.forEach { platform ->
                    val held = available?.platformCounts?.get(platform.id) ?: 0
                    StateChip(
                        selected = (browse.randomScope as? RandomScope.OnPlatform)?.platformId == platform.id,
                        enabled = held > 0,
                        onClick = { onPick(RandomScope.OnPlatform(platform.id)) },
                        label = { Text(platform.name) },
                    )
                }
            }

            if (available == null || filters.loading || filters.failed) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            if (filters.failed) R.string.random_filters_failed else R.string.random_filters_loading
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (filters.failed) {
                        LabelledAction(
                            icon = PlayerIcons.Refresh,
                            label = stringResource(R.string.random_filters_retry),
                            onClick = filters.retry,
                            slim = true,
                        )
                    }
                }
            }

            // Beside the scope rather than one more of them: it combines with every chip above (B76). The
            // sheet stays open, so both can be set in one visit.
            val haptics = rememberHaptics()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = browse.randomUnheard, role = androidx.compose.ui.semantics.Role.Switch) {
                        haptics.toggle(it); onUnheard(it)
                    }
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.random_unheard), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = stringResource(R.string.random_unheard_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                androidx.compose.material3.Switch(checked = browse.randomUnheard, onCheckedChange = null)
            }

            // Only a completed read can distinguish a missing list from an unindexed catalogue.
            if (available != null && available.favouriteCount == 0) {
                val downloading = browse.indexing.containsKey(DownloadKeys.FAVOURITES)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            if (available.favouritesListed > 0) R.string.random_scope_favourites_unindexed
                            else R.string.random_scope_favourites_missing
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (available.favouritesListed == 0) {
                        LabelledAction(
                            icon = PlayerIcons.Download,
                            label = stringResource(
                                if (downloading) R.string.random_scope_favourites_downloading
                                else R.string.random_scope_favourites_download
                            ),
                            onClick = onDownloadFavourites,
                            enabled = !downloading,
                            slim = true,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

// --- local ------------------------------------------------------------------------------------

@Composable
private fun LocalDomain(
    browse: BrowseState,
    scroll: BrowseScroll,
    playlistName: String?,
    playingId: String?,
    playingFromQueue: Boolean,
    loadingId: String?,
    onShowNeighbours: (TrackRef) -> Unit,
    onShareFile: (List<TrackRef>) -> Unit,
    onShareAudio: (TrackRef) -> Unit,
    onShareLink: (List<TrackRef>) -> Unit,
    onSendToWeb: (List<TrackRef>) -> Unit,
    onPickFolder: () -> Unit,
    onPickFiles: () -> Unit,
    onOpenFolder: (com.przunk.protracktor.data.GrantedFolder) -> Unit,
    onForgetFolder: (String) -> Unit,
    onScanFolder: (com.przunk.protracktor.data.GrantedFolder) -> Unit,
    onStopScan: () -> Unit,
    onOpenSubfolder: (String) -> Unit,
    filter: String,
    below: TunesBelow,
    onPlayBelow: (Int) -> Unit,
    onPlay: (Int) -> Unit,
    onAdd: (List<TrackRef>) -> Unit,
    onAddToOtherPlaylist: (List<TrackRef>) -> Unit,
    onEnqueue: ((TrackRef) -> Unit)?,
    onUseForAlarms: ((TrackRef) -> Unit)? = null,
) {
    val folder = browse.openFolder
    if (folder != null) {
        Column(modifier = Modifier.fillMaxSize()) {
            // A scan reads every file in the tree, so it says how far it has got. On a network
            // share this is minutes, and a spinner with no number is indistinguishable from a hang.
            browse.scanProgress?.let { (done, total) -> ScanProgress(done, total, onStopScan) }

            if (browse.scanProgress == null && (browse.folderUnscanned || browse.folderStale)) {
                // Two different sentences, because they are two different situations: never looked,
                // versus looked with decoders this build no longer has.
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text(
                        text = stringResource(
                            if (browse.folderUnscanned) R.string.folder_unscanned
                            else R.string.folder_stale
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // An icon with its name, as every action is (RV-B030).
                    LabelledAction(
                        icon = PlayerIcons.Refresh,
                        label = stringResource(R.string.action_scan_folder),
                        onClick = { onScanFolder(folder) },
                        modifier = Modifier.padding(vertical = 8.dp),
                        slim = true,
                    )
                }
            }

            // Where in the folder's tree this is: the level's own path, since Back walks it up.
            if (browse.folderAt.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(PlayerIcons.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = browse.folderAt.split('/').joinToString(" › "),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }

            Selectable(
                browse = browse,
                scroll = scroll,
                playlistName = playlistName,
                playingId = playingId,
                playingFromQueue = playingFromQueue,
                loadingId = loadingId,
                onPlay = onPlay,
                onAdd = onAdd,
                onAddToOtherPlaylist = onAddToOtherPlaylist,
                onEnqueue = onEnqueue,
                onUseForAlarms = onUseForAlarms,
                onShowNeighbours = onShowNeighbours,
                onShareFile = onShareFile,
                onShareAudio = onShareAudio,
                onShareLink = onShareLink,
                onSendToWeb = onSendToWeb,
                onOpenSubfolder = onOpenSubfolder,
                filter = filter,
                below = below,
                onPlayBelow = onPlayBelow,
            )
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = onPickFolder, modifier = Modifier.weight(1f)) {
                IconLabel(PlayerIcons.Folder, stringResource(R.string.action_add_folder))
            }
            OutlinedButton(onClick = onPickFiles, modifier = Modifier.weight(1f)) {
                IconLabel(PlayerIcons.Document, stringResource(R.string.action_add_files))
            }
        }

        if (browse.folders.isEmpty()) {
            Text(
                text = stringResource(R.string.browse_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(browse.folders, key = { it.uri }) { folder ->
                    ListItem(
                        headlineContent = { Text(folder.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = { Icon(PlayerIcons.Folder, contentDescription = null) },
                        trailingContent = {
                            // Named on screen as well as for TalkBack (RV-B038).
                            val said = stringResource(R.string.a11y_forget_folder, folder.displayName)
                            LabelledAction(
                                icon = PlayerIcons.Remove,
                                label = stringResource(R.string.action_forget),
                                onClick = { onForgetFolder(folder.uri) },
                                modifier = Modifier.semantics { contentDescription = said },
                                slim = true,
                            )
                        },
                        modifier = Modifier.clickable {
                            scroll.descendingFrom(browse.levelKey(), folder.uri)
                            onOpenFolder(folder)
                        },
                    )
                }
            }
        }
    }
}

// --- online -----------------------------------------------------------------------------------

@Composable
private fun OnlineDomain(
    browse: BrowseState,
    scroll: BrowseScroll,
    playlistName: String?,
    playingId: String?,
    playingFromQueue: Boolean,
    loadingId: String?,
    onShowNeighbours: (TrackRef) -> Unit,
    onShareFile: (List<TrackRef>) -> Unit,
    onShareAudio: (TrackRef) -> Unit,
    onShareLink: (List<TrackRef>) -> Unit,
    onSendToWeb: (List<TrackRef>) -> Unit,
    onIndexCatalogue: (String) -> Unit,
    onDownloadSongMetadata: () -> Unit,
    onDownloadReplayRoutines: () -> Unit,
    onOpenCatalogue: (CatalogueSummary) -> Unit,
    onSearchCatalogue: (String) -> Unit,
    onOpenGroup: (String) -> Unit,
    filter: String,
    below: TunesBelow,
    onPlayBelow: (Int) -> Unit,
    onPlay: (Int) -> Unit,
    onAdd: (List<TrackRef>) -> Unit,
    onAddToOtherPlaylist: (List<TrackRef>) -> Unit,
    onEnqueue: ((TrackRef) -> Unit)?,
    onUseForAlarms: ((TrackRef) -> Unit)? = null,
) {
    val haptics = rememberHaptics()
    when {
        browse.openAuthor != null -> Selectable(
            browse = browse,
            scroll = scroll,
            playlistName = playlistName,
            playingId = playingId,
            playingFromQueue = playingFromQueue,
            loadingId = loadingId,
            onPlay = onPlay,
            onAdd = onAdd,
            onAddToOtherPlaylist = onAddToOtherPlaylist,
            onEnqueue = onEnqueue,
            onUseForAlarms = onUseForAlarms,
            onShowNeighbours = onShowNeighbours,
            onShareFile = onShareFile,
            onShareAudio = onShareAudio,
            onShareLink = onShareLink,
            onSendToWeb = onSendToWeb,
            filter = filter,
        )

        browse.openCatalogue != null -> {
            if (browse.loading) {
                Loading()
            } else {
                val key = browse.levelKey()
                val groups = remember(browse.groups, filter) { BrowseFilter.groups(browse.groups, filter) }
                // Narrowed, the list is the folders that match and the tunes below that do, which is
                // the track list's own business -- ticking, Add, Share -- with the folders on top.
                if (filter.isNotBlank()) Selectable(
                    browse = browse,
                    scroll = scroll,
                    playlistName = playlistName,
                    playingId = playingId,
                    playingFromQueue = playingFromQueue,
                    loadingId = loadingId,
                    onPlay = onPlay,
                    onAdd = onAdd,
                    onAddToOtherPlaylist = onAddToOtherPlaylist,
                    onEnqueue = onEnqueue,
                    onUseForAlarms = onUseForAlarms,
                    onShowNeighbours = onShowNeighbours,
                    onShareFile = onShareFile,
                    onShareAudio = onShareAudio,
                    onShareLink = onShareLink,
                    onSendToWeb = onSendToWeb,
                    filter = filter,
                    groups = groups,
                    groupsListed = browse.groups.isNotEmpty(),
                    onOpenGroup = onOpenGroup,
                    below = below,
                    onPlayBelow = onPlayBelow,
                ) else {
                val listState = scroll.stateFor(key)
                RestorePosition(scroll, key, listState, groups.map { it.name }, browse.loading)
                TopOnNewFilter(listState, filter)
                // A catalogue's formats and authors run to thousands (2026-11-12): the scrollbar the
                // tunes have, with the first letter of the row at the top while it is dragged.
                Box(Modifier.fillMaxSize()) {
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().testTag("browse-groups")) {
                        items(groups, key = { it.name }) { group ->
                            GroupItem(group) {
                                scroll.descendingFrom(key, group.name)
                                onOpenGroup(group.name)
                            }
                        }
                    }
                    DraggableScrollbar(
                        listState = listState,
                        modifier = Modifier.align(Alignment.CenterEnd).testTag("browse-groups-scrollbar"),
                        bubble = { index, _ -> groups.getOrNull(index)?.name?.trim()?.firstOrNull()?.uppercase().orEmpty() },
                    )
                }
                }
            }
        }

        else -> {
        val key = browse.levelKey()
        val listState = scroll.stateFor(key)
        RestorePosition(scroll, key, listState, browse.catalogues.map { it.id }, browse.loading)
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            // **No "get some music" offer here** (decided 2026-09-21). It did in one press what the
            // rows below each do, which is worth something on an empty playlist -- where it still
            // is -- and is only a duplicate on a screen whose every row is already a download.
            items(browse.catalogues, key = { it.id }) { catalogue ->
                ListItem(
                    headlineContent = { Text(catalogue.displayName) },
                    supportingContent = {
                        Column {
                            // What it holds, and what that costs. The size belongs where the
                            // decision is made, not only in the storage section and the notice
                            // after deleting it.
                            val archived = browse.archiveBytes[catalogue.id] ?: 0L
                            Text(
                                if (catalogue.isOnlineOnly) {
                                    stringResource(R.string.catalogue_online_search)
                                } else if (catalogue.indexed) {
                                    // **Both numbers when they differ**, since an index keeps
                                    // every row the archive lists and the app offers what it can
                                    // open (`docs/ROADMAP_FORMATS.md` step 0). One of them alone
                                    // is how the owner met a snackbar saying 500,000-odd over a
                                    // row saying 341,842.
                                    val counted = if (catalogue.archiveCount > catalogue.trackCount) {
                                        stringResource(
                                            R.string.catalogue_playable_of,
                                            catalogue.trackCount,
                                            catalogue.archiveCount,
                                        )
                                    } else {
                                        pluralStringResource(
                                            R.plurals.track_count, catalogue.trackCount, catalogue.trackCount
                                        )
                                    }
                                    if (archived > 0L) {
                                        stringResource(
                                            R.string.catalogue_count_and_size,
                                            counted,
                                            archived / (1024 * 1024),
                                        )
                                    } else {
                                        counted
                                    }
                                } else {
                                    stringResource(R.string.catalogue_not_indexed)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                // The sentence already carries the meaning; error colour reinforces
                                // the reduced functionality without making colour the only signal.
                                color = if (catalogue.requiresIndex) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            // An index keeps only the formats a decoder could play when it was
                            // built, so one built by an older set is missing whatever arrived
                            // since -- and looks empty rather than out of date. That can be
                            // 60,572 C64 tunes missing with nothing on screen to say why.
                            if (catalogue.isStale(browse.backends)) {
                                Text(
                                    text = stringResource(R.string.catalogue_stale),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    },
                    // A live catalogue has nothing to hold and is ready from the start: a cloud with
                    // a tick, in the same accent as a downloaded set. The rest say whether their
                    // index is here.
                    leadingContent = {
                        if (catalogue.isOnlineOnly) {
                            Icon(PlayerIcons.CloudDone, contentDescription = null,
                                modifier = Modifier.size(BROWSE_LEADING_ICON_SIZE),
                                tint = MaterialTheme.colorScheme.primary)
                        } else {
                            HeldIcon(held = !catalogue.requiresIndex)
                        }
                    },
                    trailingContent = if (catalogue.isOnlineOnly) {
                        null
                    } else {
                        { DownloadAction(
                            downloading = browse.indexing.containsKey(catalogue.id),
                            deleting = catalogue.id in browse.deleting,
                            held = !catalogue.requiresIndex,
                            description = stringResource(
                                if (catalogue.requiresIndex) R.string.a11y_index_catalogue
                                else R.string.a11y_refresh_catalogue,
                                catalogue.displayName,
                            ),
                            onClick = { onIndexCatalogue(catalogue.id) },
                        ) }
                    },
                    // Only openable once there is an index. Tapping an empty catalogue and landing
                    // on an empty list would teach nothing about why.
                    // A live archive has no list to open, so its row opens Search on it (B76).
                    modifier = when {
                        catalogue.isOnlineOnly -> Modifier.clickable(
                            onClickLabel = stringResource(R.string.domain_search_title),
                        ) { onSearchCatalogue(catalogue.id) }
                        catalogue.indexed -> Modifier.clickable { onOpenCatalogue(catalogue) }
                        else -> Modifier
                    },
                )
            }
            // **Two sections, one button each** (decided 2026-09-21). What a file cannot say about
            // itself -- a SID's length, a MOD's year, an Amiga tune's length -- comes from three
            // databases, and nobody should need to know which says what: one row fetches them all.
            // The replay routines are the same idea for the emulators: sc68's and UADE's, one row.
            //
            // **The detail waits for the counts** (`docs/STATUS.md` C74). They are read when this
            // screen opens and are zero until then -- which is also what "not downloaded" looks
            // like. The replay rows used to appear for those seconds and vanish, C71's flash again
            // one screen down; a row that is always there and says nothing until it knows cannot.
            item(key = "song-metadata") {
                HorizontalDivider()
                GroupRow(
                    title = stringResource(R.string.song_metadata_title),
                    detail = when {
                        browse.held == null -> null
                        !browse.songMetadataComplete -> stringResource(R.string.song_metadata_none)
                        // Here, and the count not read yet: say nothing rather than "0 tunes".
                        !browse.heldCountsKnown -> null
                        else -> {
                            val tunes = browse.songLengthCount + browse.songDbLengthCount
                            pluralStringResource(R.plurals.song_metadata_count, tunes, tunes)
                        }
                    },
                    // Nothing is claimed until the quick look has answered -- `held` is null before
                    // it -- so no tick is shown and withdrawn (C74), and none waits for a count (C75).
                    held = browse.songMetadataComplete,
                    downloading = browse.indexing.containsKey(DownloadKeys.SONG_METADATA),
                    description = stringResource(
                        if (browse.songMetadataComplete) R.string.a11y_refresh_song_metadata
                        else R.string.a11y_download_song_metadata
                    ),
                    onDownload = onDownloadSongMetadata,
                )
            }
            item(key = "replay-routines") {
                HorizontalDivider()
                GroupRow(
                    title = stringResource(R.string.replay_routines_title),
                    detail = when {
                        // While it runs, how many files have arrived: nothing else on the screen can
                        // say how far a hundred and seventy small files have got.
                        browse.indexing.containsKey(DownloadKeys.REPLAY_ROUTINES) ->
                            browse.indexing[DownloadKeys.PLAYERS] ?: browse.indexing[DownloadKeys.REPLAYS]
                        browse.held == null -> null
                        !browse.replayRoutinesComplete -> stringResource(R.string.replay_routines_none)
                        !browse.heldCountsKnown -> null
                        else -> {
                            val files = browse.replayCount + browse.playerCount
                            pluralStringResource(R.plurals.replay_routines_count, files, files)
                        }
                    },
                    held = browse.replayRoutinesComplete,
                    downloading = browse.indexing.containsKey(DownloadKeys.REPLAY_ROUTINES),
                    description = stringResource(
                        if (browse.replayRoutinesComplete) R.string.a11y_refresh_replay_routines
                        else R.string.a11y_download_replay_routines
                    ),
                    onDownload = onDownloadReplayRoutines,
                )
            }

            // No storage section here: it lives in Settings. Browse is for finding music; what
            // the app is keeping on the phone is not that.
            item {
                Text(
                    text = stringResource(R.string.catalogue_more_coming),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
        }
    }
}

// --- search -----------------------------------------------------------------------------------

// FlowRow is still experimental. Taken knowingly: the scope chips have to wrap, and a Row
// that clips them would hide catalogues the user is trying to include.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchDomain(
    browse: BrowseState,
    scroll: BrowseScroll,
    playlistName: String?,
    playingId: String?,
    playingFromQueue: Boolean,
    loadingId: String?,
    onShowNeighbours: (TrackRef) -> Unit,
    onShareFile: (List<TrackRef>) -> Unit,
    onShareAudio: (TrackRef) -> Unit,
    onShareLink: (List<TrackRef>) -> Unit,
    onSendToWeb: (List<TrackRef>) -> Unit,
    onQueryChange: (String) -> Unit,
    onScope: (SearchScope) -> Unit,
    onToggleCatalogue: (String) -> Unit,
    onTogglePlatform: (String) -> Unit,
    onSearch: () -> Unit,
    recentQueries: List<String>,
    onSearchSuggestion: (String) -> Unit,
    onPlay: (Int) -> Unit,
    onAdd: (List<TrackRef>) -> Unit,
    onAddToOtherPlaylist: (List<TrackRef>) -> Unit,
    onEnqueue: ((TrackRef) -> Unit)?,
    onUseForAlarms: ((TrackRef) -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SearchQueryField(
            query = browse.query, scopeLabel = scopeLabel(browse), recentQueries = recentQueries,
            onQueryChanged = onQueryChange, onSearch = onSearch,
            onSuggestionChosen = onSearchSuggestion,
        )

        SearchScopePanel(
            browse = browse,
            onScope = onScope,
            onToggleCatalogue = onToggleCatalogue,
            onTogglePlatform = onTogglePlatform,
        )

        if (browse.loading) {
            Loading()
        } else {
            Selectable(
                browse = browse,
                scroll = scroll,
                playlistName = playlistName,
                playingId = playingId,
                playingFromQueue = playingFromQueue,
                loadingId = loadingId,
                onPlay = onPlay,
                onAdd = onAdd,
                onAddToOtherPlaylist = onAddToOtherPlaylist,
                onEnqueue = onEnqueue,
                onUseForAlarms = onUseForAlarms,
                onShowNeighbours = onShowNeighbours,
                onShareFile = onShareFile,
                onShareAudio = onShareAudio,
                onShareLink = onShareLink,
                onSendToWeb = onSendToWeb,
            )
        }
    }
}

// --- shared -----------------------------------------------------------------------------------

/**
 * Waiting, said near the top rather than in the middle.
 *
 * **The middle of the window is not the middle of what you can see.** The app is edge-to-edge, so
 * the keyboard is drawn *over* the content rather than shrinking it — and a spinner centred in the
 * full height sits underneath it for the whole of a search, which is the one place you most want
 * to know something is happening.
 *
 * `imePadding` alone would have fixed the search case and left the spinner wherever the remaining
 * space happened to centre. Near the top is better for every caller: it is where the results will
 * appear, so the spinner marks the place rather than moving out of it.
 */
@Composable
private fun Loading() {
    Box(
        modifier = Modifier.fillMaxWidth().imePadding().padding(top = 32.dp, bottom = 48.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        CircularProgressIndicator()
    }
}

/**
 * The list-and-tick part, shared by every domain.
 *
 * Selection is this composable's own business and dies with it. Holding it in the controller would
 * mean remembering to clear it, and a stale tick that survives a rescan adds a file nobody chose.
 */
// --- history ----------------------------------------------------------------------------------

/**
 * What has been played.
 *
 * Deliberately the same list component as everywhere else, so a tune found here can be played or
 * ticked into a playlist exactly as it can when found anywhere else. The only thing history adds is
 * the way out of it.
 */
@Composable
private fun HistoryDomain(
    browse: BrowseState,
    playlistName: String?,
    playingId: String?,
    playingFromQueue: Boolean,
    loadingId: String?,
    onShowNeighbours: (TrackRef) -> Unit,
    onShareFile: (List<TrackRef>) -> Unit,
    onShareAudio: (TrackRef) -> Unit,
    onShareLink: (List<TrackRef>) -> Unit,
    onSendToWeb: (List<TrackRef>) -> Unit,
    onClearHistory: () -> Unit,
    onHistoryPage: (Int) -> Unit,
    onHistoryQueryChange: (String) -> Unit,
    onPlay: (Int) -> Unit,
    onAdd: (List<TrackRef>) -> Unit,
    onAddToOtherPlaylist: (List<TrackRef>) -> Unit,
    onEnqueue: ((TrackRef) -> Unit)?,
    onUseForAlarms: ((TrackRef) -> Unit)? = null,
) {
    // **The list first** (2026-11-12): History's search is on the top bar, as every Browse level's
    // is; paging is said in the list's own header row; and Clear all history stands at the foot,
    // always in view, its words saying it is all of it, far from Search.
    Column(modifier = Modifier.fillMaxSize()) {
        // Query changes reset results/follow state without replacing the focused text field.
        key(browse.historyQuery) {
            val scroll = rememberBrowseScroll()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    browse.loading -> Loading()
                    browse.historyReadFailed -> Column(Modifier.padding(24.dp)) {
                        Text(stringResource(R.string.notice_history_read_failed), color = MaterialTheme.colorScheme.error)
                        LabelledAction(PlayerIcons.Refresh, stringResource(R.string.history_retry),
                            { onHistoryQueryChange(browse.historyQuery) }, slim = true)
                    }
                    browse.historyTotal == 0 -> Text(
                        text = stringResource(if (browse.historyQuery.isBlank()) R.string.history_empty else R.string.history_no_matches),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                    else -> Selectable(
                        browse = browse,
                        scroll = scroll,
                        playlistName = playlistName,
                        playingId = playingId,
                        playingFromQueue = playingFromQueue,
                        loadingId = loadingId,
                        onPlay = onPlay,
                        onAdd = onAdd,
                        onAddToOtherPlaylist = onAddToOtherPlaylist,
                        onEnqueue = onEnqueue,
                        onUseForAlarms = onUseForAlarms,
                        onShowNeighbours = onShowNeighbours,
                        onShareFile = onShareFile,
                        onShareAudio = onShareAudio,
                        onShareLink = onShareLink,
                        onSendToWeb = onSendToWeb,
                        selectionOnTopBar = true,
                    )
                }
            }
        }
        // Where it is in its pages, and Clear all held for three seconds, at the foot: nothing stands
        // between the top bar and the first tune (2026-11-12).
        HorizontalDivider()
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp).testTag("history-footer"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HistoryPaging(browse.historyPage, browse.historyTotal, onHistoryPage)
            val clearLabel = stringResource(R.string.action_clear_all_history)
            HoldToConfirm(
                icon = PlayerIcons.Remove,
                label = clearLabel,
                onConfirm = onClearHistory,
                confirmTitle = stringResource(R.string.confirm_clear_history_title),
                confirmText = stringResource(R.string.confirm_clear_history_text),
                enabled = browse.historyTotal > 0 || browse.historyQuery.isNotBlank(),
                slim = true,
                modifier = Modifier.width(slimActionWidth(clearLabel, stringResource(R.string.hold_to_confirm_hint)))
                    .testTag("clear-history"),
            )
        }
    }
}

/**
 * History's place in its pages, at the foot: the range between two arrows, each arrow named for
 * TalkBack (Newer, Older) -- icons alone here, where the foot also holds Clear all and words would
 * not fit beside it. One page says how many entries there are.
 */
@Composable
private fun RowScope.HistoryPaging(page: Int, total: Int, onPage: (Int) -> Unit) {
    val pages = HistoryPages.count(total)
    if (pages <= 1) {
        Text(if (total > 0) pluralStringResource(R.plurals.history_entries, total, total) else "",
            style = MaterialTheme.typography.labelMedium, maxLines = 1,
            modifier = Modifier.weight(1f).padding(start = 12.dp).testTag("history-range"))
        return
    }
    val range = HistoryPages.range(page, total)
    IconButton(onClick = { onPage(page - 1) }, enabled = page > 0, modifier = Modifier.size(40.dp).testTag("history-newer")) {
        Icon(PlayerIcons.ChevronLeft, stringResource(R.string.history_newer))
    }
    Text(
        text = stringResource(R.string.history_page_range, range.first, range.last, total),
        style = MaterialTheme.typography.labelMedium,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).testTag("history-range"),
    )
    IconButton(onClick = { onPage(page + 1) }, enabled = page < pages - 1, modifier = Modifier.size(40.dp).testTag("history-older")) {
        Icon(PlayerIcons.ChevronRight, stringResource(R.string.history_older))
    }
    Spacer(Modifier.width(8.dp))
}

/**
 * Puts the row you came out of back on screen, once the list it lives in has arrived.
 *
 * Identity first, and there is no index fallback on purpose: an index names the same place only
 * while the list is unchanged, and the case this exists for is precisely the one where it did. When
 * the row is gone, the level's own saved offset is already correct enough, and jumping somewhere
 * arbitrary because a number still parses would be worse than leaving it alone.
 */
@Composable
private fun RestorePosition(
    scroll: BrowseScroll,
    key: String,
    listState: LazyListState,
    rowKeys: List<String>,
    loading: Boolean,
) {
    LaunchedEffect(key, rowKeys, loading) {
        when (val what = scroll.restoreFor(key, rowKeys, loading)) {
            is Restore.ScrollTo -> {
                // The least that shows the row: nothing, when it is already where it was left. Put
                // at the top every time, a short list of Search's results came back a row lower
                // than it was left (2026-11-09) -- the folder tapped was its second row.
                listState.revealRow(what.index)
                scroll.returned(key)
            }
            Restore.Forget -> scroll.returned(key)
            Restore.Wait, Restore.Nothing -> Unit
        }
    }
}

/**
 * The track list, shared by every domain.
 *
 * Two modes, and `docs/ARCHITECTURE.md` §17 is why they are these two. **Normally a tap plays**,
 * rather than selecting, which almost nothing else does. **A long press starts selecting**, a
 * checkbox appears where nothing was, and further taps tick rows. Back leaves the selection with
 * nothing ticked.
 *
 * Selection is this composable's own business and dies with it. Holding it in the controller would
 * mean remembering to clear it, and a stale tick that survives a rescan adds a file nobody chose.
 */
@Composable
private fun Selectable(
    browse: BrowseState,
    scroll: BrowseScroll,
    playlistName: String?,
    playingId: String?,
    playingFromQueue: Boolean,
    loadingId: String?,
    onPlay: (Int) -> Unit,
    onAdd: (List<TrackRef>) -> Unit,
    onAddToOtherPlaylist: (List<TrackRef>) -> Unit,
    onEnqueue: ((TrackRef) -> Unit)?,
    onUseForAlarms: ((TrackRef) -> Unit)? = null,
    onShowNeighbours: (TrackRef) -> Unit,
    onShareFile: (List<TrackRef>) -> Unit,
    onShareAudio: (TrackRef) -> Unit,
    onShareLink: (List<TrackRef>) -> Unit,
    onSendToWeb: (List<TrackRef>) -> Unit,
    onOpenSubfolder: (String) -> Unit = {},
    /** Browse's Search on this level; blank shows the whole level. */
    filter: String = "",
    /**
     * What the list's header row says when nothing is being selected, in place of the count:
     * History's paging (2026-11-12). The row keeps its height either way, so starting to select
     * does not move the list under the finger.
     */
    header: (@Composable RowScope.() -> Unit)? = null,
    /**
     * The selection said on the top bar rather than in the list's header row, which is then not
     * drawn at all (History, 2026-11-12). Only where a shell is there to take it ([LocalTopSelection]).
     */
    selectionOnTopBar: Boolean = false,
    /** An archive's formats or a format's authors, already narrowed, listed above any tunes. */
    groups: List<CatalogueGroup> = emptyList(),
    /** Whether the level lists folders at all, so none matching reads as no matches. */
    groupsListed: Boolean = false,
    onOpenGroup: (String) -> Unit = {},
    /** The tunes further down that match [filter], in a section of their own after the level's. */
    below: TunesBelow = TunesBelow.NONE,
    onPlayBelow: (Int) -> Unit = {},
) {
    var selected by remember(browse.openFolder?.uri, browse.folderAt, browse.openAuthor, browse.query) {
        mutableStateOf(emptySet<String>())
    }
    var showingInfo by remember { mutableStateOf<TrackRef?>(null) }
    // Matched as shown: a tune whose real title has been learned is found by that title.
    val shownIndices = remember(browse.tracks, browse.learnedTitles, filter) {
        BrowseFilter.tracks(browse.tracks.map {
            com.przunk.protracktor.player.LearnedTitles.display(it, browse.learnedTitles)
        }, filter)
    }
    val shownTracks = remember(browse.tracks, shownIndices) { shownIndices.map(browse.tracks::get) }
    val shownFolders = remember(browse.subfolders, filter) { BrowseFilter.folders(browse.subfolders, filter) }
    // Every tune on screen, the level's and those below, is what ticking, Add and Share act on.
    val allTracks = remember(shownTracks, below.tracks) { shownTracks + below.tracks }
    // What was typed to get these rows: Browse's Search on this level, Search's phrase, History's.
    val phrase = when (browse.domain) {
        BrowseDomain.SEARCH -> browse.query
        BrowseDomain.HISTORY -> browse.historyQuery
        else -> filter
    }
    val context = LocalContext.current
    val lines = remember(allTracks, browse.learnedTitles, phrase, browse.domain, browse.playedAt, context) {
        val shown = allTracks.map { LearnedTitles.display(it, browse.learnedTitles) }
        if (browse.domain == BrowseDomain.HISTORY) {
            // Tunes from everywhere, like the playlist and Random, and like them it says who, on what and from where.
            shown.map { it.id }.zip(TrackRowText.history(shown, phrase,
                tunes = { n -> context.resources.getQuantityString(R.plurals.subsongs_count, n, n) },
                played = { track -> browse.playedAt[track.id]?.let { PlayedWhen.short(context, it) }.orEmpty() })).toMap()
        } else {
            // The full source rather than just the author: in a search result the question is "which one is
            // this", and two tunes with one name are told apart by where they live.
            val needFileName = TrackRowText.needFileName(shown, phrase)
            shown.associate { it.id to if (it.id in needFileName) LearnedTitles.sourceLine(it) else it.subtitle }
        }
    }
    // A tick hidden by Search is dropped rather than kept out of sight: Add and Share act on what
    // the bar counts, and the bar counts what is on screen.
    LaunchedEffect(allTracks) {
        selected = selected.intersect(allTracks.map { it.id }.toSet())
    }
    val selecting = selected.isNotEmpty()
    ReportSelecting(selecting)
    val topSelection = LocalTopSelection.current.takeIf { selectionOnTopBar }
    if (topSelection != null) {
        val info = if (!selecting) null else TopSelection(
            count = selected.size,
            all = selected.size == allTracks.size,
            toggleAll = { selected = if (selected.size == allTracks.size) emptySet() else allTracks.map { it.id }.toSet() },
            exit = { selected = emptySet() },
        )
        SideEffect { topSelection.current = info }
        DisposableEffect(topSelection) { onDispose { topSelection.current = null } }
    }

    // Takes back before the level-and-exit handler outside, because the innermost enabled handler
    // wins. That is the stack: leave the selection, then go up a level, then out to the playlist --
    // one step each.
    BackHandler(enabled = selecting && LocalBrowseInFront.current) { selected = emptySet() }

    showingInfo?.let { track ->
        TrackInfoDialog(track = track, onDismiss = { showingInfo = null }, playedBefore = track.id in browse.listenedHere,
            playedAt = browse.playedAt[track.id]?.takeIf { browse.domain == BrowseDomain.HISTORY })
    }

    // One row for a tune wherever it is listed, the level's own or one below.
    val TrackItem: @Composable (TrackRef, String, Int, () -> Unit) -> Unit = { source, tag, index, play ->
        val track = com.przunk.protracktor.player.LearnedTitles.display(source, browse.learnedTitles, browse.learnedLengths)
        QueueSwipeRow(onAdd = onEnqueue?.let { enqueue -> { enqueue(track) } }, enabled = !selecting,
            swipeHint = index == 0, modifier = Modifier.testTag(tag)) {
        BrowseTrackRow(
            track = track,
            line = lines[track.id].orEmpty(),
            index = index,
            ticked = track.id in selected,
            selecting = selecting,
            playing = track.id == playingId,
            fromQueue = playingFromQueue && track.id == playingId,
            loading = track.id == loadingId,
            fetchingAhead = track.id in browse.aheadFetching,
            cachedHere = track.id in browse.cachedHere,
            playedBefore = track.id in browse.listenedHere,
            onPlay = play,
            onToggle = {
                selected = if (track.id in selected) selected - track.id
                else selected + track.id
            },
            onStartSelecting = { selected = selected + track.id },
            onAddToOtherPlaylist = { onAddToOtherPlaylist(listOf(track)) },
            onEnqueue = onEnqueue?.let { enqueue -> { enqueue(track) } },
            onUseForAlarms = onUseForAlarms?.let { add -> { add(track) } },
            onInfo = { showingInfo = track },
            // Not for a live-search catalogue: it publishes no index, and its result
            // rows carry no author, so there is nowhere for this to go.
            onShowNeighbours = track.takeIf { Catalogue.owning(it.id)?.isOnlineOnly == false }
                ?.let { { onShowNeighbours(it) } },
            onShareFile = { onShareFile(listOf(track)) },
            onShareAudio = { onShareAudio(track) },
            onShareLink = track.takeIf { Catalogue.owning(it.id) != null }
                ?.let { { onShareLink(listOf(it)) } },
            // Absent where [QueueLink.pack] would refuse it: a local file, an MP3.
            onSendToWeb = track.takeIf { QueueLink.canSend(it) }?.let { { onSendToWeb(listOf(it)) } },
        )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // **Only for the level's own tunes**, which are there when the list is. The tunes below arrive
        // a moment later, and a header appearing for them pushed every row down under the reader
        // (2026-11-09); their count, and while selecting their Select all, are in their own heading.
        if (shownTracks.isNotEmpty() && topSelection == null) {
            // A fixed height, because the select-all button only exists while selecting and a
            // header that grows when it appears shifts the whole list under the finger that just
            // long-pressed. Same reason as the row below.
            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp).testTag("browse-tracks-header"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!selecting && header != null) header() else Text(
                    text = if (selecting) {
                        pluralStringResource(R.plurals.browse_selected, selected.size, selected.size)
                    } else {
                        pluralStringResource(
                            R.plurals.track_count, shownTracks.size, shownTracks.size
                        )
                    },
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                )
                // Only while selecting. Before that there is nothing to select all of, and the
                // button was advertising a mode the user had not entered.
                if (selecting) SelectAllButton(all = selected.size == allTracks.size) {
                    selected = if (selected.size == allTracks.size) emptySet() else allTracks.map { it.id }.toSet()
                }
            }
        }

        when {
            browse.loading -> Loading()
            // An empty list is two different states and only one of them is a disappointment.
            // Nothing searched yet reads as ordinary text; nothing *found* borrows the colour the
            // stale-index warnings use, because it is the same kind of news.
            // A scan under way says so with its bar; "nothing playable" is not true yet.
            browse.tracks.isEmpty() && browse.subfolders.isEmpty() && browse.scanProgress != null -> Unit
            // Nothing on this level matches, and what is below has yet to answer: waiting, not "none".
            allTracks.isEmpty() && shownFolders.isEmpty() && groups.isEmpty() && filter.isNotBlank() &&
                below.pending -> Loading()
            allTracks.isEmpty() && shownFolders.isEmpty() && groups.isEmpty() && filter.isNotBlank() &&
                (browse.tracks.isNotEmpty() || browse.subfolders.isNotEmpty() || groupsListed) -> NoFilterMatches()
            browse.tracks.isEmpty() && browse.subfolders.isEmpty() && !groupsListed -> {
                val searchedAndEmpty = browse.domain != BrowseDomain.SEARCH || browse.searched
                Text(
                    text = stringResource(
                        when {
                            browse.domain != BrowseDomain.SEARCH -> R.string.browse_nothing_found
                            // Said before "nothing found", because it is the reason there is
                            // nothing rather than a result.
                            browse.liveSearchNeededQuery -> R.string.search_live_needs_query
                            browse.searched -> R.string.search_nothing_found
                            else -> R.string.search_not_yet
                        }
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (searchedAndEmpty) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
            else -> {
                // Said above the list rather than at its end, because the end is 2,000 rows away and
                // the point of the line is to stop the scrolling, not to reward it. **Search's line
                // only** (C146): the count stays in the state after a search, and a catalogue folder
                // with fewer rows showed "1 of about 450,000" under its one tune.
                if (browse.domain == BrowseDomain.SEARCH && browse.searchMatches > browse.tracks.size) {
                    Text(
                        text = stringResource(
                            R.string.browse_search_capped,
                            browse.tracks.size,
                            browse.searchMatches,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    )
                }
                val key = browse.levelKey()
                val listState = scroll.stateFor(key)
                // In the order the list draws its rows, so an index into this is an index into it.
                val rowKeys = remember(selecting, shownFolders, groups, shownTracks, below.tracks) {
                    buildList {
                        if (!selecting) {
                            shownFolders.forEach { add("folder:" + it.path) }
                            groups.forEach { add(it.name) }
                        }
                        shownTracks.forEach { add(it.id) }
                        if (below.tracks.isNotEmpty()) {
                            add(BELOW_HEADING_KEY)
                            below.tracks.forEach { add(it.id) }
                        }
                    }
                }
                RestorePosition(scroll, key, listState, rowKeys, browse.loading)
                TopOnNewFilter(listState, filter)
                if (browse.domain == BrowseDomain.HISTORY) KeepHistoryAtTop(listState, rowKeys)
                Box(modifier = Modifier.weight(1f)) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                // **A local folder's own folders first** (the owner, 2026-09-29): the tree is
                // walked, not flattened. Hidden while ticking rows: a folder is not a tune to tick.
                if (!selecting) items(shownFolders, key = { "folder:" + it.path }) { sub ->
                    ListItem(
                        headlineContent = { Text(sub.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(pluralStringResource(R.plurals.track_count, sub.tunes, sub.tunes)) },
                        leadingContent = { Icon(PlayerIcons.Folder, contentDescription = null) },
                        modifier = Modifier.clickable { onOpenSubfolder(sub.path) },
                    )
                }
                if (!selecting) items(groups, key = { "group:" + it.name }) { group ->
                    GroupItem(group) {
                        scroll.descendingFrom(key, group.name)
                        onOpenGroup(group.name)
                    }
                }
                itemsIndexed(shownTracks, key = { _, track -> track.id }) { index, source ->
                    // The whole level plays, from this tune, as a playlist match does.
                    TrackItem(source, "enqueue-row-$index", index) { onPlay(shownIndices[index]) }
                }
                if (below.tracks.isNotEmpty()) {
                    item(key = BELOW_HEADING_KEY) {
                        // With no tunes of the level's own there is no header above, so ticking
                        // starts here: the count becomes the selection and Select all, in place.
                        val selectingHere = selecting && shownTracks.isEmpty()
                        BelowHeading(
                            count = below.tracks.size,
                            selected = if (selectingHere) selected.size else null,
                        ) {
                            SelectAllButton(all = selected.size == allTracks.size) {
                                selected = if (selected.size == allTracks.size) emptySet()
                                else allTracks.map { it.id }.toSet()
                            }
                        }
                    }
                    // What was found plays, from this tune: the folders it came from are many.
                    itemsIndexed(below.tracks, key = { _, track -> "below:" + track.id }) { index, source ->
                        TrackItem(source, "below-row-$index", index) { onPlayBelow(index) }
                    }
                }
            }

                val context = androidx.compose.ui.platform.LocalContext.current
                DraggableScrollbar(
                    listState = listState,
                    modifier = Modifier.align(Alignment.CenterEnd),
                    bubble = remember(context) { positionBubble(context) },
                )

                // The playing row kept on screen as next and previous move it, the same as the
                // playlist and the Random record. These are the lists you scroll a long way down
                // while something plays -- a folder, a search, an author's other tunes.
                //
                // **Arriving from the tune itself.** "More from this author" is
                // a jump made *from* something playing, so the folder opens with that tune on
                // screen rather than at the top of eighty rows. Only on a jump: walking into a
                // folder is not a request to be taken anywhere (`ListScrolling`'s own rule).
                LaunchedEffect(browse.openAuthor, browse.tracks.size) {
                    if (!browse.arrivedByJump) return@LaunchedEffect
                    val at = rowKeys.indexOf(playingId)
                    if (at >= 0) listState.revealRow(at)
                }

                KeepRowInView(
                    listState = listState,
                    index = rowKeys.indexOf(playingId).takeIf { it >= 0 },
                    key = playingId,
                    active = !selecting,
                )
            }
            }
        }

        if (selecting) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Every action here an icon with its name (RV-B030, RV-B038), as Share beside them is.
                LabelledAction(
                    icon = PlayerIcons.Add,
                    label = pluralStringResource(R.plurals.browse_add_selected, selected.size, selected.size) +
                        (playlistName?.let { " \u2192 $it" } ?: ""),
                    onClick = {
                        onAdd(allTracks.filter { it.id in selected })
                        selected = emptySet()
                    },
                    modifier = Modifier.weight(1f),
                    slim = true,
                )
                val addElsewhere = stringResource(R.string.action_add_to_playlist)
                LabelledAction(
                    icon = PlayerIcons.PlaylistAdd,
                    label = stringResource(R.string.np_short_add),
                    onClick = {
                        val toAdd = allTracks.filter { it.id in selected }
                        selected = emptySet()
                        onAddToOtherPlaylist(toAdd)
                    },
                    modifier = Modifier.semantics { contentDescription = addElsewhere },
                    slim = true,
                )
                // Share for the whole selection (B59): files, links, or a Share with Protracktor list,
                // where this bar used to offer only the last.
                SelectionShareAction(
                    tracks = allTracks.filter { it.id in selected },
                    onShareFiles = onShareFile,
                    onShareAudio = onShareAudio,
                    onShareLinks = onShareLink,
                    onSendToWeb = onSendToWeb,
                    onShared = { selected = emptySet() },
                    slim = true,
                )
            }
        }
    }
}

/** Wide enough for a checkbox, and reserved whether or not one is showing. */
private val CHECKBOX_SLOT = 40.dp

/** What every track row is at least, in both modes, so entering selection moves nothing. */
private val ROW_HEIGHT = 72.dp

/**
 * One row of a track list outside the playlist.
 *
 * The same anatomy as a playlist row minus the drag handle, which is the only thing that is
 * genuinely different: a playlist has an order that belongs to the user and these do not.
 *
 * No ordinal. In the playlist the number says where you are in three hundred rows of your own
 * list; here it would only say which row of somebody else's archive this is. The space it would
 * have taken is the checkbox's, so the row does not change width when selection begins.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun BrowseTrackRow(
    track: TrackRef,
    line: String,
    index: Int,
    ticked: Boolean,
    selecting: Boolean,
    playing: Boolean,
    fromQueue: Boolean,
    loading: Boolean,
    fetchingAhead: Boolean,
    cachedHere: Boolean,
    playedBefore: Boolean,
    onPlay: () -> Unit,
    onToggle: () -> Unit,
    onStartSelecting: () -> Unit,
    onAddToOtherPlaylist: () -> Unit,
    onEnqueue: (() -> Unit)?,
    onUseForAlarms: (() -> Unit)? = null,
    onInfo: () -> Unit,
    onShowNeighbours: (() -> Unit)?,
    onShareFile: () -> Unit,
    onShareAudio: () -> Unit,
    onShareLink: (() -> Unit)?,
    onSendToWeb: (() -> Unit)?,
) {
    val haptics = rememberHaptics()
    var menuOpen by remember { mutableStateOf(false) }
    // The menu shows its Share entry's four ways instead of itself while this is set.
    var sharing by remember { mutableStateOf(false) }
    val shares = ShareActions(file = onShareFile, audio = onShareAudio, link = onShareLink, protracktor = onSendToWeb)

    val morph = rememberTitleMorph(track.id, track.displayTitle)
    val lineChange = rememberLineChange(track.id, line, animates = morph != null)
    ListItem(
        headlineContent = { MorphingTitle(track.displayTitle, morph, Modifier.fillMaxWidth(), Modifier.fillMaxWidth()) },
        supportingContent = line.takeIf { it.isNotBlank() }?.let { { LineUnderTitle(it, lineChange) } },
        // The slot is always here, empty or not. Letting it appear along with the checkbox made
        // every row grow the moment selection started, so the list jumped by more than a row --
        // under the very finger that had just long-pressed one.
        leadingContent = {
            Box(modifier = Modifier.size(CHECKBOX_SLOT), contentAlignment = Alignment.Center) {
                // Selection owns the whole slot; otherwise cache and listening status stack.
                if (selecting) {
                    Checkbox(
                        checked = ticked,
                        onCheckedChange = { on -> haptics.toggle(on); onToggle() },
                    )
                } else TrackLeadingStatus(playedBefore) {
                    when {
                        fetchingAhead -> {
                            val caching = stringResource(R.string.a11y_caching_ahead)
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp).semantics { contentDescription = caching },
                            )
                        }
                        fromQueue -> PlayingFromQueueIcon()
                        cachedHere -> Icon(
                            PlayerIcons.OnPhone,
                            contentDescription = stringResource(R.string.a11y_cached_here),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        },
        // No menu while selecting: a menu on a row you are ticking is a second meaning for a press
        // that already has one. The length stays (B77).
        trailingContent = if (selecting) {
            if (track.lengthMs > 0) ({ TrackLength(track.lengthMs) }) else null
        } else {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                TrackLength(track.lengthMs)
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(PlayerIcons.More, stringResource(R.string.a11y_track_menu, track.displayTitle))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false; sharing = false }) {
                        if (sharing) {
                            ShareMenuItems(shares, onBack = { sharing = false }, onDone = { menuOpen = false; sharing = false })
                            return@DropdownMenu
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_add_to_playlist)) },
                            leadingIcon = { Icon(PlayerIcons.PlaylistAdd, contentDescription = null) },
                            onClick = { menuOpen = false; onAddToOtherPlaylist() },
                        )
                        EnqueueMenuItem(onEnqueue) { menuOpen = false }
                        AlarmMenuItem(onUseForAlarms) { menuOpen = false }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_info)) },
                            leadingIcon = { Icon(PlayerIcons.Info, contentDescription = null) },
                            onClick = { menuOpen = false; onInfo() },
                        )
                        onShowNeighbours?.let { show ->
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_show_neighbours)) },
                                leadingIcon = { Icon(PlayerIcons.Folder, contentDescription = null) },
                                onClick = { menuOpen = false; show() },
                            )
                        }
                        ShareMenuEntry(shares) { sharing = true }
                    }
                }
                }
            }
        },
        colors = if (playing) {
            playingRowColours()
        } else {
            ListItemDefaults.colors()
        },
        modifier = Modifier
            .fillMaxWidth()
            // A floor rather than a fixed height: rows with no source line are shorter than rows
            // with one, and a list whose rows change height when a checkbox arrives is the defect
            // this is here to prevent.
            .heightIn(min = ROW_HEIGHT)
            // **Fetching says so by breathing** (`docs/WISHLIST.md` B32), here as in the playlist:
            // these are the lists a tune is most often started from. Allocated only for the row
            // being fetched, so three hundred others still scroll without a layer each.
            .then(
                if (!loading) {
                    Modifier
                } else {
                    val breath = rememberInfiniteTransition(label = "fetching").animateFloat(
                        initialValue = 1f,
                        targetValue = 0.45f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 550, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                        label = "breath",
                    )
                    Modifier.graphicsLayer { alpha = breath.value }
                }
            )
            .menuFocus(menuOpen)
            // `combinedClickable` uses the platform long-press timeout, and a gesture that turns
            // into a scroll is claimed by the list before it ever becomes a long press. Both
            // matter: a long press firing at a twentieth of a second mid-scroll drops the reader
            // into selection, and back then throws them out of the list entirely.
            .combinedClickable(
                // **Choosing a tune is the firm one** — it is the press this whole screen exists
                // for. While selecting, the same tap is a tick in a box, so it
                // feels like the checkbox beside it rather than like starting a tune.
                onClick = {
                    if (selecting) {
                        haptics.toggle(!ticked)
                        onToggle()
                    } else {
                        haptics.press()
                        onPlay()
                    }
                },
                // The loose end `docs/BACKLOG.md` A8 left open: a long press with no answer feels
                // like a press that missed, and this one silently changes what every other tap on
                // the screen will do.
                onLongClick = {
                    if (!selecting) {
                        haptics.gestureEnd()
                        onStartSelecting()
                    }
                },
            ),
    )
}

/**
 * The arrow that starts a download, and the spinner-with-a-word it becomes while one is running.
 *
 * **In the row rather than in a banner.** Several of these run at once, being independent
 * coroutines, and a screen showing only the most recent makes tapping a second arrow look like it
 * cancelled the first. A row that shows its own state cannot lie about it, and the same spinner is
 * what says "this one is already going" when a second tap would otherwise do nothing visible.
 *
 * **A bare spinner is a shape, not a sentence**, so it carries the word under it. Both states sit
 * in a box of one fixed size, centred, which is the whole point: a banner changes the layout when
 * it appears and again when it leaves, and a caption that made the row grow would do the same one
 * level down. The box is as wide as the
 * longest of the two languages needs — Polish "indeksowanie…" is half again the English — and as
 * tall as the icon already was, so the spinner and its word fit inside what the arrow occupied.
 */
@Composable
private fun DownloadAction(
    downloading: Boolean,
    description: String,
    onClick: () -> Unit,
    held: Boolean = false,
    deleting: Boolean = false,
) {
    val haptics = rememberHaptics()
    Box(
        modifier = Modifier.width(84.dp).height(48.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (downloading) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(
                    text = stringResource(if (deleting) R.string.browse_deleting_short else R.string.browse_indexing_short),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        } else {
            // **The one button in this app whose result is a spinner.** Everything it starts is
            // minutes of work over the network, and until the first byte arrives the screen has
            // nothing to show but the spinner it swapped in. The buzz is the receipt.
            // **What the press will do, drawn as what it does.** Here: fetch it again to bring it up
            // to date. Missing: fetch it. The same arrow for both made one button look like two
            // different offers had been merged (decided 2026-09-21).
            // The arrow with its word under it, in the box the spinner and its word use (RV-B038).
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize()
                    .clickable(role = androidx.compose.ui.semantics.Role.Button) { haptics.press(); onClick() }
                    .semantics(mergeDescendants = true) { contentDescription = description },
            ) {
                Icon(if (held) PlayerIcons.Refresh else PlayerIcons.Download, contentDescription = null)
                Text(
                    text = stringResource(if (held) R.string.browse_update_short else R.string.browse_download_short),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/**
 * One of the grouped rows under the catalogues: a title, a short detail, one download.
 *
 * [detail] null means "not known yet", and draws no second line rather than a guess (C74).
 */
@Composable
private fun GroupRow(
    title: String,
    detail: String?,
    held: Boolean,
    downloading: Boolean,
    description: String,
    onDownload: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = detail?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
        leadingContent = { HeldIcon(held) },
        trailingContent = {
            DownloadAction(downloading = downloading, held = held, description = description, onClick = onDownload)
        },
    )
}

/**
 * Whether a downloadable set is on this phone, as the row's leading icon: a tick in the accent
 * colour when it is, a dimmed cloud when it is not. Shape, colour and the words under it all say
 * the same thing, so none of them has to carry it alone.
 */
@Composable
private fun HeldIcon(held: Boolean) {
    if (held) {
        Icon(PlayerIcons.Downloaded, contentDescription = null,
            modifier = Modifier.size(BROWSE_LEADING_ICON_SIZE), tint = MaterialTheme.colorScheme.primary)
    } else {
        Icon(PlayerIcons.Cloud, contentDescription = null,
            modifier = Modifier.size(BROWSE_LEADING_ICON_SIZE), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A scan's progress: how far it has got, the bar, and the way to stop it (A67). Its own composable so
 * a screenshot test can draw it (`docs/WISHLIST.md` B39).
 */
@Composable
internal fun ScanProgress(done: Int, total: Int, onStop: () -> Unit) {
    Row(
        // **The right edge the headers keep** (the owner, 2026-09-30: Stop stood further right than the
        // button above it): the top bar's actions end 16 dp in, plus the pill's own seam, and so does
        // this one now.
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = SESSION_HEADER_EDGE),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (total > 0) {
                    stringResource(R.string.scan_progress, done, total)
                } else {
                    stringResource(R.string.scan_listing)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (total > 0) {
                LinearProgressIndicator(
                    progress = { done.toFloat() / total },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
        // **A scan can be stopped** (the owner, 2026-09-29: a quarter of an hour, and no way out).
        // What it found is kept, and the next scan goes on from there. The app's own button: icon
        // above its name on its tonal square, as the owner asked -- **the slim one**, the top bar's:
        // the full pill stood twice the height of the words and bar beside it (seen in a screenshot,
        // B39, after the owner called it narrow and tall).
        LabelledAction(
            icon = PlayerIcons.Close,
            label = stringResource(R.string.action_stop_scan),
            onClick = onStop,
            slim = true,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/** Search narrowed a level to nothing: said, with the way back, rather than an empty list. */
/** Whether Browse is in front, so its own Back steps (Search, a selection) are Back's to take. */
private val LocalBrowseInFront = androidx.compose.runtime.compositionLocalOf { true }

/** The row that leads into the tunes below; listed under this key wherever rows are keyed. */
private const val BELOW_HEADING_KEY = "below-heading"

/** One of an archive's formats or a format's authors: its name and how many tunes it holds. */
@Composable
private fun GroupItem(group: CatalogueGroup, onOpen: () -> Unit) {
    ListItem(
        headlineContent = {
            Text(
                group.name.ifBlank { stringResource(R.string.browse_unknown) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = { Text("${group.count}", style = MaterialTheme.typography.labelMedium) },
        modifier = Modifier.clickable(onClick = onOpen),
    )
}

@Composable
private fun SelectAllButton(all: Boolean, onClick: () -> Unit) {
    // An icon with its name (RV-B030): the selection bar is the example the project's rule gives.
    LabelledAction(
        icon = if (all) PlayerIcons.Close else PlayerIcons.SelectAll,
        label = stringResource(if (all) R.string.browse_select_none else R.string.browse_select_all),
        onClick = onClick,
        slim = true,
    )
}

/**
 * Where the level's own rows end and the tunes from further down begin, with how many there are.
 * Says when the list is cut at Search's cap, so a long answer is not taken for the whole one. While
 * [selected] is given, the count is the selection's, and [selectAll] sits where it was.
 */
@Composable
private fun BelowHeading(count: Int, selected: Int?, selectAll: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().testTag("browse-filter-below")) {
        HorizontalDivider()
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (count >= BrowseFilter.BELOW_LIMIT) stringResource(R.string.browse_filter_below_capped, count)
                else stringResource(R.string.browse_filter_below),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (selected != null) {
                Text(pluralStringResource(R.plurals.browse_selected, selected, selected),
                    style = MaterialTheme.typography.labelMedium)
                selectAll()
            } else {
                Text(pluralStringResource(R.plurals.track_count, count, count),
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun NoFilterMatches() {
    Text(
        text = stringResource(R.string.browse_filter_no_matches),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(24.dp).testTag("browse-filter-no-matches"),
    )
}
