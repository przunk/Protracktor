// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.ui.platform.testTag

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Composable
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.przunk.protracktor.R
import com.przunk.protracktor.net.Catalogue
import com.przunk.protracktor.player.PlayerUiState
import com.przunk.protracktor.player.QueueLink
import com.przunk.protracktor.player.TrackRowText
import com.przunk.protracktor.player.PlaylistSearch
import com.przunk.protracktor.player.QueueSource
import com.przunk.protracktor.player.TrackRef

/** The selected playlist editor; its draft is independent of the active playback source. */
@Composable
fun PlaylistScreen(
    state: PlayerUiState,
    listState: LazyListState,
    onPlayAt: (Int) -> Unit,
    onRemoveAt: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onShowNeighbours: (TrackRef) -> Unit,
    onShareFile: (List<TrackRef>) -> Unit,
    onShareAudio: (TrackRef) -> Unit,
    onShareLink: (List<TrackRef>) -> Unit,
    onSendToWeb: (List<TrackRef>) -> Unit,
    onAddToOtherPlaylist: (TrackRef) -> Unit = {},
    onAddSelectedToPlaylist: (List<TrackRef>) -> Unit = {},
    onRemoveMany: (List<Int>) -> Unit = {},
    onBrowse: () -> Unit,
    /** Opens the download sheet. What the empty screen offers when there is nothing to browse. */
    onPickDownloads: () -> Unit,
    /** False on a phone that holds no index and no granted folder: Browse would lead nowhere. */
    canBrowse: Boolean,
    /**
     * False until the playlist and what this phone holds have both been read.
     *
     * The empty screen makes a claim either way -- "nothing here" or "nothing to browse" -- and
     * both are wrong while the answer is still being read off the disk.
     */
    stateKnown: Boolean,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onEnqueue: ((TrackRef) -> Unit)? = null,
    onUseForAlarms: ((TrackRef) -> Unit)? = null,
    searchQuery: String = "",
    onRandom: () -> Unit = {},
    /** A catalogue's index is here, so the empty screen offers its music, not its download (B76). */
    hasCatalogue: Boolean = false,
) {
    if (state.queue.tracks.isEmpty()) {
        if (stateKnown) {
            EmptyPlaylist(
                onBrowse = onBrowse,
                onPickDownloads = onPickDownloads,
                canBrowse = canBrowse,
                onRandom = onRandom,
                hasCatalogue = hasCatalogue,
                contentPadding = contentPadding,
                modifier = modifier,
            )
        } else {
            // **Say nothing rather than the wrong thing.** Until the playlist has been restored
            // and the catalogue summaries have been read, "nothing here yet" and "nothing to
            // browse" are both guesses, and the second one offers a 49 MB download to somebody who
            // already has the lot.
            Box(
                modifier = modifier.fillMaxSize().padding(contentPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
        return
    }

    val sourceIndices = remember(state.queue.tracks, searchQuery) {
        PlaylistSearch.indices(state.queue.tracks, searchQuery)
    }
    if (sourceIndices.isEmpty() && state.queue.tracks.isNotEmpty()) {
        Box(modifier.fillMaxSize().padding(contentPadding).padding(24.dp), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.playlist_search_no_matches), style = MaterialTheme.typography.bodyLarge)
        }
        return
    }
    val visibleTracks = remember(state.queue.tracks, sourceIndices) {
        if (sourceIndices.size == state.queue.tracks.size) state.queue.tracks else sourceIndices.map(state.queue.tracks::get)
    }
    key(listState) {
        PlaylistBody(
            tracks = visibleTracks,
            sourceIndices = sourceIndices,
            reorderable = searchQuery.isBlank(),
            listState = listState,
            currentIndex = state.sourcePlaybackIndex.takeIf { !state.awayFromPlaylist }?.let { sourceIndices.indexOf(it).takeIf { i -> i >= 0 } },
            contextIndex = state.queue.currentIndex.takeIf { state.manualCurrent && state.activePlayback.belongsTo(state.activePlaylistId) }?.let { sourceIndices.indexOf(it).takeIf { i -> i >= 0 } },
            queuedIndex = state.schedule.queuedFrom(QueueSource.Playlist(state.activePlaylistId))
                ?.let { id -> visibleTracks.indexOfFirst { it.id == id }.takeIf { i -> i >= 0 } },
            onEnqueue = onEnqueue,
            onUseForAlarms = onUseForAlarms,
            onPlayAt = { onPlayAt(sourceIndices[it]) },
            onRemoveAt = { onRemoveAt(sourceIndices[it]) },
            onMove = onMove,
            onShowNeighbours = onShowNeighbours,
            onShareFile = onShareFile,
            onShareAudio = onShareAudio,
            onShareLink = onShareLink,
            onSendToWeb = onSendToWeb,
            onAddToOtherPlaylist = onAddToOtherPlaylist,
            onAddSelectedToPlaylist = onAddSelectedToPlaylist,
            onRemoveMany = { indices -> onRemoveMany(indices.map(sourceIndices::get)) },
            contentPadding = contentPadding,
            enabled = true,
            modifier = modifier,
            loadingCurrent = state.loadingShown,
        )
    }
}

@Composable
internal fun PlaylistBody(
    // **The track list, not the whole player state.** `positionSeconds` ticks every 200 ms while
    // anything plays, so taking `PlayerUiState` here recomposed every row five times a second --
    // which is what "as if the FPS were low" was. Browse takes `BrowseState`, which does not tick,
    // and stayed smooth at three hundred rows while this stuttered at twenty-two. That comparison
    // is what found it.
    tracks: List<TrackRef>,
    listState: LazyListState,
    currentIndex: Int?,
    onPlayAt: (Int) -> Unit,
    onRemoveAt: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onShowNeighbours: (TrackRef) -> Unit,
    onShareFile: (List<TrackRef>) -> Unit,
    onShareAudio: (TrackRef) -> Unit,
    onShareLink: (List<TrackRef>) -> Unit,
    onSendToWeb: (List<TrackRef>) -> Unit,
    onAddToOtherPlaylist: (TrackRef) -> Unit,
    onAddSelectedToPlaylist: (List<TrackRef>) -> Unit,
    onRemoveMany: (List<Int>) -> Unit,
    /** Whether the row the queue points at is being fetched, so it can say so by breathing. */
    loadingCurrent: Boolean = false,
    /** Null opts out of the status column; Random passes a set even when no tracks qualify. */
    listenedIds: Set<String>? = null,
    contentPadding: PaddingValues,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    /**
     * Whether rows may be dragged into another order.
     *
     * False for the Random view, which shows a record rather than an arrangement. Shared with the
     * playlist rather than copied for it: two lists of tracks that drift apart in what a row offers
     * is exactly the defect `docs/STATUS.md` C23, C30 and C31 each were.
     */
    reorderable: Boolean = true,
    readOnly: Boolean = false,
    /**
     * What identifies a row to the list.
     *
     * **The track id everywhere but Random.** A playlist cannot hold the same file twice —
     * `appendTracks` drops a candidate that `sameFileAs` anything already there — so the id is
     * unique and reordering keeps a row's identity while it moves.
     *
     * The Random record has no such rule. The dice draws from a pool that may be small: forty
     * favourites cannot fill an evening without repeating, and the read-ahead falls back to
     * allowing one rather than stopping dead. Two rows with one key is not a cosmetic problem —
     * `LazyColumn` throws on it — so that view keys by position, which it can afford, having
     * nothing to reorder.
     */
    keyOf: (Int, TrackRef) -> Any = { _, track -> track.id },
    /**
     * What counts as the playing row *changing*, for [KeepRowInView]. The track's id by default,
     * so reordering or removing rows around it does not move the list; the Random view passes its
     * cursor, because its record can hold the same tune twice.
     */
    /** The row that plays from the queue and was put there from this list (B82). */
    queuedIndex: Int? = null,
    followKey: Any? = (currentIndex ?: queuedIndex)?.let { tracks.getOrNull(it)?.id },
    onEnqueue: ((TrackRef) -> Unit)? = null,
    onUseForAlarms: ((TrackRef) -> Unit)? = null,
    contextIndex: Int? = null,
    sourceIndices: List<Int>? = null,
) {
    // Identified by track id, not by index. The index of the row being dragged changes the moment it
    // moves, which restarted the gesture and dropped the drag after every single step -- and left
    // the offset applied to whichever row had inherited that index, which is what made rows overlap.
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var dragViewport by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var showingInfo by remember { mutableStateOf<TrackRef?>(null) }

    // Stable pointer handlers read current membership, not a captured playlist snapshot.
    val liveIds by rememberUpdatedState(remember(tracks) { tracks.map { it.id } })
    val move by rememberUpdatedState(onMove)
    val trackIds = remember { { liveIds } }
    val moveTrack = remember { { from: Int, to: Int -> move(from, to) } }

    // Selection lives here and dies with the screen, the same as in Browse: a tick that survives a
    // reload would act on a row the user never saw (`docs/ARCHITECTURE.md` §17).
    var selected by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(tracks) {
        selected = selected.intersect(tracks.mapTo(mutableSetOf()) { it.id })
    }
    val selecting = selected.isNotEmpty()
    ReportSelecting(selecting)
    // Takes back before the screen's own handler: leave the selection first, ticking nothing.
    BackHandler(enabled = selecting) { selected = emptySet() }
    val haptics = rememberHaptics()
    LaunchedEffect(draggingId, listState) {
        if (draggingId != null) listState.stopScroll()
    }
    SideEffect {
        // Before recomposition a synchronous request can remeasure the old data and lose its pin.
        // Apply the viewport after the new item provider exists, not inside the move callback.
        dragViewport?.let { (index, offset) -> listState.requestScrollToItem(index, offset) }
    }

    // The queue's words for each row, from the one function that writes them (B76).
    val resources = LocalContext.current.resources
    val lines = remember(tracks, LocalConfiguration.current) {
        TrackRowText.lines(tracks) { n -> resources.getQuantityString(R.plurals.subsongs_count, n, n) }
    }

    Box(modifier = modifier.fillMaxSize()) {
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
        itemsIndexed(tracks, key = keyOf) { index, track ->
            val sourceIndex = sourceIndices?.get(index) ?: index
            QueueSwipeRow(onAdd = onEnqueue?.let { enqueue -> { enqueue(track) } },
                enabled = enabled && !selecting, canSwipe = { draggingId == null }, swipeHint = index == 0,
                // Raise and move the swipe clip itself, not a child underneath neighbouring rows.
                modifier = Modifier.testTag("enqueue-row-$sourceIndex").then(if (track.id == draggingId)
                    Modifier.zIndex(1f).graphicsLayer { translationY = dragOffset } else Modifier)) {
            TrackRow(
                index = sourceIndex,
                track = track,
                line = lines.getOrElse(index) { "" },
                playedBefore = listenedIds?.contains(track.id),
                playing = index == currentIndex || index == queuedIndex,
                fromQueue = index == queuedIndex,
                contextPosition = index == contextIndex,
                loading = loadingCurrent && (index == currentIndex || index == queuedIndex),
                enabled = enabled,
                selecting = selecting,
                ticked = track.id in selected,
                onToggle = {
                    selected = if (track.id in selected) selected - track.id else selected + track.id
                },
                onStartSelecting = { if (!readOnly) selected = selected + track.id },
                readOnly = readOnly,
                onPlay = { onPlayAt(index) },
                onRemove = { onRemoveAt(index) },
                onInfo = { showingInfo = track },
                onAddToOtherPlaylist = { onAddToOtherPlaylist(track) },
                onEnqueue = onEnqueue?.let { enqueue -> { enqueue(track) } },
                onUseForAlarms = onUseForAlarms?.let { add -> { add(track) } },
                // Absent for a local file, which has no catalogue folder to open, and for a
                // live-search catalogue, which publishes no index and no author to open one by.
                onShowNeighbours = track.takeIf { Catalogue.owning(it.id)?.isOnlineOnly == false }
                    ?.let { { onShowNeighbours(it) } },
                onShareFile = { onShareFile(listOf(track)) },
                onShareAudio = { onShareAudio(track) },
                // Absent for a local file, which has no address anyone else could open.
                onShareLink = track.takeIf { Catalogue.owning(it.id) != null }
                    ?.let { { onShareLink(listOf(it)) } },
                // Absent where [QueueLink.pack] would refuse it: a local file, an MP3.
                onSendToWeb = track.takeIf { QueueLink.canSend(it) }?.let { { onSendToWeb(listOf(it)) } },
                dragHandleModifier = if (!reorderable) null else Modifier.dragToReorder(
                    trackId = track.id,
                    listState = listState,
                    trackIds = trackIds,
                    setDragging = { id ->
                        draggingId = id
                        dragViewport = if (id == null) null else
                            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                    },
                    offset = { dragOffset },
                    setOffset = { dragOffset = it },
                    onMove = moveTrack,
                    haptics = haptics,
                ),
            )
            }
        }
    }

        // What you can do with what you ticked. Two buttons for three actions: the
        // picker behind "Add to playlist..." offers an existing playlist *or* a new one, so
        // "make a new playlist from these" is in there rather than missing (`docs/BACKLOG.md` A4).
        if (selecting) {
            Surface(
                tonalElevation = 3.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    // The dock's height goes *outside* the bar, not inside it. Putting the whole
                    // content padding within made the bar three rows tall and reaching a third of
                    // the way up the screen -- it was clearing the dock by growing rather than by
                    // sitting above it.
                    .padding(bottom = contentPadding.calculateBottomPadding()),
            ) {
                // The count on a line of its own above four equal columns (B59): with Select all
                // and Share added, a count squeezed beside them broke into one letter per line in
                // Polish, and the last action was clipped.
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.browse_selected, selected.size, selected.size
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        // Icon with its name underneath, like every other action in the app.
                        LabelledAction(
                            icon = PlayerIcons.PlaylistAdd,
                            label = stringResource(R.string.action_add_to_playlist),
                            onClick = {
                                onAddSelectedToPlaylist(tracks.filter { it.id in selected })
                                selected = emptySet()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        // Select all, or none once all are ticked (B59): the playlist bar had no way to it.
                        val allSelected = selected.size == tracks.size
                        LabelledAction(
                            icon = PlayerIcons.SelectAll,
                            label = stringResource(if (allSelected) R.string.browse_select_none else R.string.browse_select_all),
                            onClick = { selected = if (allSelected) emptySet() else tracks.map { it.id }.toSet() },
                            modifier = Modifier.weight(1f),
                        )
                        // Share for the whole selection: files, links, or a Share with Protracktor list.
                        SelectionShareAction(
                            tracks = tracks.filter { it.id in selected },
                            onShareFiles = onShareFile,
                            onShareAudio = onShareAudio,
                            onShareLinks = onShareLink,
                            onSendToWeb = onSendToWeb,
                            onShared = { selected = emptySet() },
                            modifier = Modifier.weight(1f),
                        )
                        LabelledAction(
                            icon = PlayerIcons.Remove,
                            label = stringResource(R.string.action_delete),
                            onClick = {
                                onRemoveMany(
                                    tracks.indices.filter { tracks[it].id in selected }
                                )
                                selected = emptySet()
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // At the very edge, so the row's own drag handle and this one cannot be confused
        // (`docs/BACKLOG.md` A3). Absent while the list is behind glass: dragging a scrollbar for a
        // list you cannot touch would be a control that lies.
        if (enabled) {
            val context = androidx.compose.ui.platform.LocalContext.current
            DraggableScrollbar(
                listState = listState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(contentPadding),
                bubble = remember(context) { positionBubble(context) },
            )
        }
    }

    // **No follow-track button**: a small FAB you switch on is switched off again by the first
    // drag. The list simply keeps the playing row on screen, one row at a time and only when it
    // would leave -- but not while ticking rows or dragging one, because a list that moves under a
    // working finger fights it.
    KeepRowInView(
        listState = listState,
        index = currentIndex ?: queuedIndex,
        key = followKey,
        active = enabled && !selecting && draggingId == null,
    )

    showingInfo?.let { track ->
        TrackInfoDialog(track = track, onDismiss = { showingInfo = null }, playedBefore = listenedIds?.contains(track.id) == true)
    }
}

/**
 * Drag to reorder, from the handle only.
 *
 * On the handle rather than the whole row, and without a long press: a dedicated grip is what says
 * "this moves", and gesturing on the row itself would fight the list's own scrolling. The row moves
 * as you drag rather than at the end, so the list you are looking at is the list you will get.
 *
 * Track identity keeps the pointer handler alive. Gesture-local order bridges move events arriving
 * before Flow recomposition; live membership changes cancel it. Pin the numeric viewport because
 * LazyColumn otherwise follows the first visible item's key when that item itself is reordered.
 */
private fun Modifier.dragToReorder(
    trackId: String,
    listState: LazyListState,
    trackIds: () -> List<String>,
    setDragging: (String?) -> Unit,
    offset: () -> Float,
    setOffset: (Float) -> Unit,
    onMove: (Int, Int) -> Unit,
    haptics: Haptics,
): Modifier = pointerInput(trackId) {
    var order = emptyList<String>()
    var observedIds = emptyList<String>()
    var members = emptySet<String>()
    var index = -1
    var height = 0f
    fun finish() {
        if (index < 0) return
        index = -1
        order = emptyList()
        observedIds = emptyList()
        members = emptySet()
        setDragging(null)
        setOffset(0f)
        haptics.gestureEnd()
    }
    detectDragGestures(
        onDragStart = {
            order = trackIds()
            observedIds = order
            members = order.toSet()
            index = order.indexOf(trackId)
            height = 0f
            if (index >= 0) { setDragging(trackId); setOffset(0f); haptics.gestureStart() }
        },
        onDragEnd = ::finish,
        onDragCancel = ::finish,
        onDrag = { change, delta ->
            if (index < 0) return@detectDragGestures
            change.consume()
            val currentIds = trackIds()
            if (currentIds !== observedIds) {
                if (currentIds.size != members.size || currentIds.any { it !in members }) {
                    finish()
                    return@detectDragGestures
                }
                observedIds = currentIds
            }
            setOffset(offset() + delta.y)
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == trackId }
                ?.size?.takeIf { it > 0 }?.let { height = it.toFloat() }
            if (height <= 0f) return@detectDragGestures
            val from = index
            val steps = (offset() / height).toInt()
            if (steps == 0) return@detectDragGestures
            val target = (from + steps).coerceIn(order.indices)
            if (target != from) {
                order = order.toMutableList().apply { add(target, removeAt(from)) }
                index = target
                onMove(from, target)
                haptics.tick()
                setOffset(offset() - (target - from) * height)
            }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRow(
    index: Int,
    track: TrackRef,
    playedBefore: Boolean?,
    playing: Boolean,
    fromQueue: Boolean,
    contextPosition: Boolean,
    loading: Boolean,
    enabled: Boolean,
    selecting: Boolean,
    ticked: Boolean,
    onToggle: () -> Unit,
    onStartSelecting: () -> Unit,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    onInfo: () -> Unit,
    onAddToOtherPlaylist: () -> Unit,
    onEnqueue: (() -> Unit)?,
    onUseForAlarms: (() -> Unit)? = null,
    onShowNeighbours: (() -> Unit)?,
    onShareFile: () -> Unit,
    onShareAudio: () -> Unit,
    onShareLink: (() -> Unit)?,
    onSendToWeb: (() -> Unit)?,
    /**
     * How the handle takes a drag, or **null where there is nothing to reorder**.
     *
     * The Random view is a record of what the dice gave, in the order it gave it. There is no
     * arrangement to express, so the handle is not drawn rather than drawn dead — a control that
     * answers nothing is worse than one that is not there (`docs/PLAN_RANDOM.md`).
     */
    dragHandleModifier: Modifier?,
    /** Author, format and place, worded by `TrackRowText` for the whole list at once. */
    line: String,
    readOnly: Boolean,
) {
    val haptics = rememberHaptics()
    var menuOpen by remember { mutableStateOf(false) }
    // The menu shows its Share entry's four ways instead of itself while this is set.
    var sharing by remember { mutableStateOf(false) }
    val shares = ShareActions(file = onShareFile, audio = onShareAudio, link = onShareLink, protracktor = onSendToWeb)

    // First, or the row's narrow second line cuts it off (B82).
    val subtitle = listOf(if (contextPosition) stringResource(R.string.queue_context_position) else "", line)
        .filter { it.isNotBlank() }
        .joinToString(" · ")

    val morph = rememberTitleMorph(track.id, track.displayTitle)
    val lineChange = rememberLineChange(track.id, subtitle, animates = morph != null)
    ListItem(
        headlineContent = { MorphingTitle(track.displayTitle, morph, Modifier.fillMaxWidth(), Modifier.fillMaxWidth()) },
        supportingContent = subtitle.takeIf { it.isNotBlank() }?.let { { LineUnderTitle(it, lineChange) } },
        leadingContent = {
            // The checkbox takes the ordinal's slot, which is already reserved and already this
            // size -- so entering selection moves nothing (`docs/ARCHITECTURE.md` §17). The
            // ordinal earns its place by saying where you are in three hundred rows; while
            // selecting, what matters is which rows are ticked.
            Box(modifier = Modifier.size(28.dp, if (playedBefore == null) 28.dp else 40.dp), contentAlignment = Alignment.Center) {
                if (selecting) {
                    Checkbox(
                        checked = ticked,
                        onCheckedChange = { on -> haptics.toggle(on); onToggle() },
                    )
                } else TrackLeadingStatus(playedBefore) {
                    if (fromQueue) {
                        PlayingFromQueueIcon()
                    } else if (contextPosition) {
                        Icon(PlayerIcons.Playlist, stringResource(R.string.queue_context_position),
                            modifier = Modifier.size(20.dp))
                    } else if (playing) {
                        Icon(
                            imageVector = PlayerIcons.Play,
                            contentDescription = stringResource(R.string.a11y_now_playing_row),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        },
        // The length stays while ticking rows; the menu and the handle do not (B77).
        trailingContent = if (!enabled || selecting) {
            if (track.lengthMs > 0) ({ TrackLength(track.lengthMs) }) else null
        } else {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TrackLength(track.lengthMs)
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(PlayerIcons.More, stringResource(R.string.a11y_track_actions, track.displayTitle))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false; sharing = false }) {
                            if (sharing) {
                                ShareMenuItems(shares, onBack = { sharing = false }, onDone = { menuOpen = false; sharing = false })
                                return@DropdownMenu
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_info)) },
                                leadingIcon = { Icon(PlayerIcons.Info, contentDescription = null) },
                                onClick = { menuOpen = false; onInfo() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_add_to_playlist)) },
                                leadingIcon = { Icon(PlayerIcons.PlaylistAdd, contentDescription = null) },
                                onClick = { menuOpen = false; onAddToOtherPlaylist() },
                            )
                            EnqueueMenuItem(onEnqueue) { menuOpen = false }
                            AlarmMenuItem(onUseForAlarms) { menuOpen = false }
                            onShowNeighbours?.let { show ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_show_neighbours)) },
                                    leadingIcon = { Icon(PlayerIcons.Folder, contentDescription = null) },
                                    onClick = { menuOpen = false; show() },
                                )
                            }
                            ShareMenuEntry(shares) { sharing = true }
                            if (!readOnly) DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_delete)) },
                                leadingIcon = { Icon(PlayerIcons.Remove, contentDescription = null) },
                                onClick = { menuOpen = false; onRemove() },
                            )
                        }
                    }
                    // Delete is not out here, one thumb-width from the row you tap to play.
                    // Behind the menu it needs a deliberate second press.
                    dragHandleModifier?.let { handle ->
                        Icon(
                            imageVector = PlayerIcons.DragHandle,
                            contentDescription = stringResource(R.string.a11y_reorder, track.displayTitle),
                            modifier = handle.padding(horizontal = 8.dp),
                        )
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
            // Only the fetching row breathes; normal rows must not allocate layers during a fling.
            .then(
                if (!loading) {
                    Modifier
                } else {
                    val breath = rememberInfiniteTransition(label = "fetching").animateFloat(
                        initialValue = 1f,
                        targetValue = 0.45f,
                        animationSpec = infiniteRepeatable(
                            // Half a cycle each way, so a breath is about a second: slow enough to
                            // read as working rather than as a blinking fault.
                            animation = tween(durationMillis = 550, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                        label = "breath",
                    )
                    Modifier.graphicsLayer { alpha = breath.value }
                }
            )
            .menuFocus(menuOpen)
            .combinedClickable(
                enabled = enabled,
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
                onLongClick = if (readOnly) null else ({
                    if (!selecting) {
                        haptics.gestureEnd()
                        onStartSelecting()
                    }
                }),
            ),
    )
}

/**
 * What we know about a track without opening it.
 *
 * Deliberately not the full metadata: that means reading the file, and it is a wishlist item of its
 * own. This says where the track came from and what it is, which is what "which one is this" needs.
 */

/**
 * The first screen of a fresh install, and the last one anybody should be stuck on.
 *
 * **What it offers depends on whether there is anything to browse.** With an index or a granted
 * folder, Browse is the way on. With neither, Browse leads to a list of archives that all say "no
 * index" — which is precisely what the first testers met, and why nobody found the music
 * (`docs/BACKLOG.md` A46). So on an empty phone the offer is the download sheet itself.
 */
@Composable
private fun EmptyPlaylist(
    onBrowse: () -> Unit,
    onPickDownloads: () -> Unit,
    onRandom: () -> Unit,
    canBrowse: Boolean,
    hasCatalogue: Boolean,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize().padding(contentPadding).padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.playlist_empty_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(
                    when {
                        hasCatalogue -> R.string.playlist_empty_body_catalogue
                        canBrowse -> R.string.playlist_empty_body
                        else -> R.string.playlist_empty_body_nothing_held
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (hasCatalogue) {
                OfferButton(PlayerIcons.Cloud, stringResource(R.string.action_browse), onBrowse)
                OfferButton(PlayerIcons.Dice, stringResource(R.string.nav_random), onRandom)
            } else if (canBrowse) {
                OfferButton(PlayerIcons.Cloud, stringResource(R.string.action_browse), onBrowse)
            } else {
                OfferButton(PlayerIcons.Download, stringResource(R.string.download_pick_open), onPickDownloads)
            }
        }
    }
}

/**
 * The way on from an empty screen: an icon and a label, centred in the space.
 *
 * The same pair the top bar's actions and the follow-track button use, rather than the primary
 * colour a bare `Button` defaults to. This is the same *offer* as Browse up there, and two controls
 * that do the same thing should not be told apart by their colour.
 */
@Composable
internal fun OfferButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
        Text(label)
    }
}
