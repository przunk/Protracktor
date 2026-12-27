// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.przunk.protracktor.R
import com.przunk.protracktor.player.BrowseState
import com.przunk.protracktor.player.LearnedTitles
import com.przunk.protracktor.player.PlayerUiState
import com.przunk.protracktor.player.Platforms
import com.przunk.protracktor.player.RandomScope
import com.przunk.protracktor.player.QueueSource
import com.przunk.protracktor.player.TrackRef

/**
 * What the dice has given this session.
 *
 * **A screen rather than a scrim** (`docs/PLAN_RANDOM.md`). A sheet of glass over the playlist
 * saying "Playing at random" is a defence, not a design: the playlist is hidden because it would
 * lie about what is playing, and nothing stands in its place. A mode you can enter but cannot
 * obviously leave is a trap.
 *
 * The same words stand over the record instead of over nothing, and the three things a scrim
 * cannot offer are here: what has played, a way back to any of it, and the scope as a control
 * rather than as a long press nothing advertises.
 *
 * **A record, not a queue.** `READ_AHEAD` picks stand past the cursor at all times so a tune can be
 * fetched before it is wanted; they are not shown, because showing them would turn this into a
 * schedule — and one the dice may discard the moment the scope changes.
 */
@Composable
fun RandomScreen(
    state: PlayerUiState,
    browse: BrowseState,
    listState: LazyListState,
    onPlayAt: (Int) -> Unit,
    onRemoveAt: (Int) -> Unit,
    onFilter: () -> Unit,
    onShowNeighbours: (TrackRef) -> Unit,
    onShareFile: (List<TrackRef>) -> Unit,
    onShareAudio: (TrackRef) -> Unit,
    onShareLink: (List<TrackRef>) -> Unit,
    onSendToWeb: (List<TrackRef>) -> Unit,
    onAddToOtherPlaylist: (TrackRef) -> Unit,
    onAddSelectedToPlaylist: (List<TrackRef>) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onReroll: () -> Unit = {},
    onIncludeHeard: () -> Unit = {},
    onPickDownloads: () -> Unit = {},
    onEnqueue: ((TrackRef) -> Unit)? = null,
    onUseForAlarms: ((TrackRef) -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxSize()) {
        RandomHeader(browse = browse, onFilter = onFilter, contentPadding = contentPadding, onReroll = onReroll,
            active = state.randomMode && !state.manualCurrent)
        // The dice's double tap was a line of text here, always; now a hint, once (B50).

        if (state.randomPicks.isEmpty()) {
            // Two different empties, and telling them apart is the whole of this branch. "Rolling"
            // is momentary -- entering rolls at once, so it is what a slow first fetch looks like
            // rather than a state anybody sits in. "Nothing to pick from" is a dead end, and a
            // screen that says "Rolling…" for ever while nothing arrives is a screen telling lies.
            val rolling = state.rolling || state.randomMode && state.loadingTrack && !state.manualCurrent
            val nothing = state.randomExhausted && !rolling
            val allHeard = nothing && browse.randomUnheard && state.randomAllHeard
            Text(
                text = stringResource(
                    when {
                        rolling -> R.string.random_rolling
                        allHeard -> R.string.random_all_heard
                        nothing && !browse.hasCatalogueMusic -> R.string.random_nothing_held
                        nothing && browse.randomScope != RandomScope.Everything -> R.string.random_nothing_to_pick
                        // Everything, with an index here: it arrived after the dice looked.
                        else -> R.string.random_list_empty
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(24.dp),
            )
            // The way on (B76). The filter is the button in the heading above.
            if (nothing) {
                if (allHeard) {
                    OfferButton(PlayerIcons.History, stringResource(R.string.random_include_heard), onIncludeHeard,
                        Modifier.padding(horizontal = 24.dp))
                } else if (browse.hasCatalogueMusic) {
                    OfferButton(PlayerIcons.Dice, stringResource(R.string.nav_random), onReroll,
                        Modifier.padding(horizontal = 24.dp))
                } else {
                    OfferButton(PlayerIcons.Download, stringResource(R.string.download_pick_open), onPickDownloads,
                        Modifier.padding(horizontal = 24.dp))
                }
            }
            return@Column
        }

        val shownPicks = remember(state.randomPicks, state.learnedTitles, state.learnedLengths) {
            state.randomPicks.map { LearnedTitles.display(it, state.learnedTitles, state.learnedLengths) }
        }
        val queuedIndex = state.schedule.queuedFrom(QueueSource.RANDOM_LIST)
            ?.let { id -> shownPicks.indexOfFirst { it.id == id }.takeIf { i -> i >= 0 } }
        PlaylistBody(
            tracks = shownPicks,
            listenedIds = state.listenedIds,
            listState = listState,
            currentIndex = state.sourcePlaybackIndex.takeIf { state.randomMode },
            contextIndex = state.randomIndex.takeIf { it >= 0 && state.randomMode && state.manualCurrent },
            queuedIndex = queuedIndex,
            onEnqueue = onEnqueue,
            onUseForAlarms = onUseForAlarms,
            onPlayAt = onPlayAt,
            onRemoveAt = onRemoveAt,
            // Nothing to reorder: the order is the dice's, and a handle that answers nothing is
            // worse than no handle.
            onMove = { _, _ -> },
            onShowNeighbours = onShowNeighbours,
            onShareFile = onShareFile,
            onShareAudio = onShareAudio,
            onShareLink = onShareLink,
            onSendToWeb = onSendToWeb,
            onAddToOtherPlaylist = onAddToOtherPlaylist,
            onAddSelectedToPlaylist = onAddSelectedToPlaylist,
            // Removing many at once is the playlist's; here the whole list goes when you leave.
            onRemoveMany = {},
            // The top padding belongs to the header, which has already spent it.
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding()),
            enabled = true,
            reorderable = false,
            // By position, because the dice may legitimately give the same tune twice out of a
            // small pool and two rows with one key is a crash, not a blemish.
            keyOf = { index, track -> "$index:${track.id}" },
            // A pick is fetched before it is heard, and the row says so by breathing.
            loadingCurrent = state.loadingShown,
            // The cursor, not the track: the record can hold one tune twice, and moving between
            // the two copies must still count as moving. Keeping the row on screen lives in
            // `PlaylistBody` now, shared with every other list (`KeepRowInView`).
            followKey = state.randomIndex to queuedIndex,
        )
    }
}

/**
 * The heading, and the scope as something you can see and press.
 *
 * **The scope is a button, not a long press on the Random row in Browse.** Nothing on screen
 * announces a long press; `a11y_choose_random_scope` exists, so a screen reader would say it and
 * an eye would not.
 */
@Composable
private fun RandomHeader(
    browse: BrowseState,
    onFilter: () -> Unit,
    contentPadding: PaddingValues,
    onReroll: () -> Unit,
    active: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = contentPadding.calculateTopPadding())
            .height(SESSION_HEADER_HEIGHT)
            .padding(horizontal = SESSION_HEADER_EDGE),
    ) {
        RandomDice(onReroll = onReroll, modifier = Modifier.testTag("random-dice"))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(if (active) R.string.random_playing_title else R.string.domain_random_title),
                style = MaterialTheme.typography.titleMedium,
            )
            // What is set, not what is playing. A pick read ahead under the old scope keeps that
            // scope, so a line reading "playing: Amiga" could be wrong for up to three tunes.
            Text(
                text = randomFilterLabel(browse),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        LabelledAction(
            icon = PlayerIcons.Filter,
            label = stringResource(R.string.random_filter),
            onClick = onFilter,
            // The header's own size, not the full pill: a 72dp button makes this row half again
            // as tall as the digression's, and the two sit one tap apart.
            slim = true,
            modifier = Modifier.width(sessionActionWidth()),
        )
    }
}

/**
 * How tall the heading over a session stands — the dice's, and a digression's.
 *
 * **One number for both**, because they are the same thing said about different places and the
 * user switches between them: sized differently, the icon moves down the screen on the way.
 */
internal val SESSION_HEADER_HEIGHT = 72.dp

/**
 * How far a session heading holds off the edge of the screen — and therefore where the action at
 * its right-hand end puts its visible edge.
 *
 * Named because the app bar above has to agree with it: `TOP_BAR_ACTION_EDGE` is derived from this
 * rather than written down beside it, so moving the heading moves the bar's action with it instead
 * of quietly leaving the two a few pixels apart.
 */
internal val SESSION_HEADER_EDGE = 16.dp

/** The scope, and "not heard yet" while that is on: it outlives lists and restarts, so it is always said (B76). */
@Composable
private fun randomFilterLabel(browse: BrowseState): String = listOfNotNull(
    randomScopeLabel(browse),
    stringResource(R.string.random_unheard_short).takeIf { browse.randomUnheard },
).joinToString(" · ")

/** What the dice is set to pick from, in words, for wherever that has to be shown. */
@Composable
internal fun randomScopeLabel(browse: BrowseState): String = when (val scope = browse.randomScope) {
    is RandomScope.Everything -> stringResource(R.string.random_scope_everything)
    is RandomScope.Favourites -> stringResource(R.string.random_scope_favourites)
    // A platform whose name we cannot resolve is a stored id from a build that knew it. Saying
    // "Everything" would be a lie; saying the id would be plumbing.
    is RandomScope.OnPlatform -> Platforms.byId(scope.platformId)?.name
        ?: stringResource(R.string.random_scope_everything)
}
