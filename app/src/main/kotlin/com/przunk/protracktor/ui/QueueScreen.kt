// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.przunk.protracktor.R
import com.przunk.protracktor.player.LearnedTitles
import com.przunk.protracktor.player.PlaybackRow
import com.przunk.protracktor.player.PlayerUiState
import com.przunk.protracktor.player.TrackRowText
import com.przunk.protracktor.player.asList
import com.przunk.protracktor.player.QueueSource
import com.przunk.protracktor.player.QueueSourceNavigation
import com.przunk.protracktor.player.RepeatMode
import com.przunk.protracktor.player.SessionSource
import com.przunk.protracktor.player.TrackRef

/** A projection of source continuation and one-shot inserts, not the saved playlist's editor. */
@Composable
@OptIn(ExperimentalFoundationApi::class)
fun QueueScreen(
    state: PlayerUiState,
    onPlay: (Long) -> Unit,
    onEnqueue: (TrackRef, Boolean, QueueSource?) -> Unit,
    onPlayPending: (Long) -> Unit,
    onRemovePending: (Long) -> Unit,
    onRemoveContext: (Long) -> Unit,
    onMovePending: (Long, Long) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSource: ((QueueSource) -> Unit)? = null,
) {
    val active = state.activePlayback
    val rows = remember(active, state.schedule) { state.schedule.rows(active) }
    val hasSourceRows = rows.any { it is PlaybackRow.Source }
    val playingIndex = rows.indexOfFirst { it.playing }
    val listState = key(state.schedule.generation) {
        rememberLazyListState(initialFirstVisibleItemIndex = playingIndex.coerceAtLeast(0))
    }
    val pendingIds = remember(state.schedule.pending) { state.schedule.pending.map { it.id } }
    val reorder = rememberManualQueueReorder(listState, pendingIds, state.schedule.generation, onMovePending)
    // Worded as the playlist words them, by the same function (B76).
    val resources = LocalContext.current.resources
    val lines = remember(rows, state.learnedTitles, LocalConfiguration.current) {
        TrackRowText.lines(rows.map { LearnedTitles.display(it.track, state.learnedTitles) }) { n ->
            resources.getQuantityString(R.plurals.subsongs_count, n, n)
        }
    }
    val haptics = rememberHaptics()
    var info by remember { mutableStateOf<TrackRef?>(null) }
    info?.let { TrackInfoDialog(it, { info = null }, it.id in state.listenedIds) }
    Column(modifier.fillMaxSize()) {
        val source = (active.source as? QueueSource.Playlist)?.let { playlist ->
            playlist.copy(name = state.playlists.firstOrNull { it.id == playlist.id }?.name ?: playlist.name)
        } ?: active.source
        val byHand = rows.count { it is PlaybackRow.Manual }
        val total = pluralStringResource(R.plurals.track_count, rows.size, rows.size)
        QueueHeader(queueSourceLabel(source), onClear,
            onSource = onOpenSource?.takeIf { QueueSourceNavigation.hasView(active.source) }
                ?.let { action -> { action(active.source) } },
            count = when {
                rows.isEmpty() -> null
                byHand == 0 -> total
                else -> stringResource(R.string.queue_list_count, total,
                    pluralStringResource(R.plurals.queue_added_by_hand, byHand, byHand))
            })
        if (state.schedule.pending.isNotEmpty() && active.order.repeat == RepeatMode.ONE)
            Text(stringResource(R.string.queue_repeat_one_wait), style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        if (rows.isEmpty()) Text(stringResource(R.string.queue_pending_empty), Modifier.padding(20.dp))
        LazyColumn(state = listState, modifier = Modifier.weight(1f).testTag("playback-list"), contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(rows, key = { _, row -> if (row is PlaybackRow.Source) "${state.schedule.generation}:${row.key}" else row.key }) { index, row ->
                val manual = row as? PlaybackRow.Manual
                val track = LearnedTitles.display(row.track, state.learnedTitles, state.learnedLengths)
                val fromHistory = manual?.request?.fromHistory ?: active.fromHistory
                val pendingIndex = manual?.request?.id?.let(pendingIds::indexOf) ?: -1
                val dragging = manual != null && reorder.draggedId == manual.request.id
                val infoLabel = stringResource(R.string.queue_info_request, track.displayTitle)
                val rowColor = if (row.playing) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                QueueSwipeRow(onAdd = { onEnqueue(track, fromHistory, if (manual != null) manual.request.list else active.source.asList()) },
                    canSwipe = { reorder.draggedId == null },
                    onRemove = { when (row) {
                        is PlaybackRow.Manual -> onRemovePending(row.request.id)
                        is PlaybackRow.Source -> onRemoveContext(row.id)
                    } }, modifier = Modifier.animateItem(
                        // Scroll-to-item resets the animator; appearance fades would blink every visible row.
                        fadeInSpec = null,
                        // The grip already owns placement while a finger is moving the block.
                        placementSpec = if (reorder.draggedId == null) tween(220) else null,
                        fadeOutSpec = tween(160),
                    ).testTag("playback-row-${row.key}").then(
                        if (dragging) Modifier.zIndex(1f).graphicsLayer { translationY = reorder.offset } else Modifier)) {
                    val morph = rememberTitleMorph(track.id, track.displayTitle)
                    val lineChange = rememberLineChange(track.id, lines[index], animates = morph != null)
                    ListItem(
                        headlineContent = { MorphingTitle(track.displayTitle, morph, Modifier.fillMaxWidth(), Modifier.fillMaxWidth(),
                            fontWeight = if (row.playing) FontWeight.Bold else FontWeight.Normal) },
                        supportingContent = lines[index].takeIf { it.isNotBlank() }?.let { { LineUnderTitle(it, lineChange) } },
                        leadingContent = { Column {
                            if (row.playing) Icon(PlayerIcons.Play, stringResource(R.string.a11y_now_playing_row), Modifier.size(24.dp))
                            if (manual != null) Icon(PlayerIcons.QueueAdd, stringResource(R.string.queue_manual_current),
                                Modifier.size(if (row.playing) 16.dp else 24.dp))
                            else if (!row.playing) Icon(PlayerIcons.Playlist, null, Modifier.size(24.dp))
                        } },
                        trailingContent = if (pendingIndex >= 0 && pendingIds.size > 1) ({
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TrackLength(track.lengthMs)
                                ManualQueueGrip(pendingIds[pendingIndex], track.displayTitle, reorder,
                                    onEarlier = pendingIds.getOrNull(pendingIndex - 1)?.let { target ->
                                        { onMovePending(pendingIds[pendingIndex], target) } },
                                    onLater = pendingIds.getOrNull(pendingIndex + 1)?.let { target ->
                                        { onMovePending(pendingIds[pendingIndex], target) } })
                            }
                        }) else if (track.lengthMs > 0) ({ TrackLength(track.lengthMs) }) else null,
                        colors = if (row.playing) playingRowColours() else ListItemDefaults.colors(containerColor = rowColor),
                        modifier = Modifier.background(rowColor).combinedClickable(
                            onLongClick = { haptics.gestureStart(); info = track }, onLongClickLabel = infoLabel, onClick = {
                                when (row) {
                                    is PlaybackRow.Manual -> onPlayPending(row.request.id)
                                    is PlaybackRow.Source -> onPlay(row.id)
                                }
                            }).padding(start = if (manual != null && hasSourceRows) 16.dp else 0.dp),
                    )
                }
            }
        }
    }
    KeepRowInView(listState, playingIndex.takeIf { it >= 0 }, rows.getOrNull(playingIndex)?.key)
}

@Composable
private fun queueSourceLabel(source: QueueSource): String = when (source) {
    QueueSource.None -> stringResource(R.string.queue_no_context)
    is QueueSource.Playlist -> stringResource(R.string.queue_playlist, source.name)
    is QueueSource.Random -> stringResource(R.string.domain_random_title)
    QueueSource.External -> stringResource(R.string.queue_external)
    is QueueSource.Collection -> when (val origin = source.origin) {
        is SessionSource.Search -> stringResource(R.string.queue_search, origin.query)
        is SessionSource.Folder -> origin.path
        is SessionSource.Found -> stringResource(R.string.queue_found, origin.place, origin.query)
        SessionSource.History -> stringResource(R.string.domain_history_title)
    }
}
