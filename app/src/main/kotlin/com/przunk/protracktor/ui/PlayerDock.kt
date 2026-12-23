// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.foundation.background
import androidx.compose.ui.platform.testTag

import android.provider.Settings
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.przunk.protracktor.R
import com.przunk.protracktor.player.NowPlayingText
import com.przunk.protracktor.player.PlayerUiState
import com.przunk.protracktor.player.RepeatMode

/**
 * The player bar, docked to the bottom of every screen (R3).
 *
 * With nothing loaded it does not disappear: the transport is visibly disabled and the identity row
 * becomes the button that opens Browse. A strip that is permanently dead and explains nothing
 * teaches the user something untrue (AGENTS.md §7).
 */
/**
 * A dock line that scrolls slowly left when it does not fit (A54), held for [DockMarquee.PAUSE_MS]
 * at the start of every pass. Without [scrolls] it is the plain line, cut with `…` as before.
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.dockLine(scrolls: Boolean): Modifier =
    if (!scrolls) this else basicMarquee(
        iterations = Int.MAX_VALUE,
        initialDelayMillis = DockMarquee.PAUSE_MS,
        repeatDelayMillis = DockMarquee.PAUSE_MS,
        velocity = DockMarquee.VELOCITY_DP.dp,
    )

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerDock(
    state: PlayerUiState,
    onSeek: (Double) -> Unit,
    onKeep: () -> Unit,
    onExpand: () -> Unit,
    onBrowse: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onPreviousFile: () -> Unit,
    onNext: () -> Unit,
    onNextFile: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    modifier: Modifier = Modifier,
    onQueue: () -> Unit = {},
    onLongPlayPause: (() -> Unit)? = null,
    longPlayPauseLabel: String? = null,
    /** Whether the dock is the bottom of the screen and keeps clear of the system bar itself. */
    insetBottom: Boolean = true,
    /** The smaller form (redesign E2): the seek bar on its top edge, the tune, +, Play/Pause, Queue. */
    collapsed: Boolean = false,
    onCollapsedChange: (Boolean) -> Unit = {},
    /** Said in the tune's place for a few seconds (B79). */
    notice: DockNotice? = null,
) {
    val haptics = rememberHaptics()
    val loaded = state.currentShown
    // Read once per composition of the dock rather than watched: the setting changes rarely, and a
    // change reaches the dock the next time it is built -- the activity is recreated for less.
    val context = LocalContext.current
    val animatorScale = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }
    val expandLabel = stringResource(R.string.a11y_expand_player)
    Surface(
        modifier = modifier.fillMaxWidth(),
        tonalElevation = 3.dp,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        // The surface still paints behind the gesture bar -- only the controls move up. Padding the
        // Surface instead would leave a strip of the wrong colour under the dock.
        // **Collapsible** (redesign E2): drag the dock down to make it smaller, up to have it all
        // back -- **with nothing drawn to say so** (2026-11-11): a grip cost a row's worth of room
        // for a gesture that is expected anyway. TalkBack has both as actions on the dock. The
        // change of form animates the dock's height; `AnimatedContent` did it with a cross-fade too,
        // and left the test harness unable to settle in the next test after it.
        val dragThreshold = with(androidx.compose.ui.platform.LocalDensity.current) { DockDrag.THRESHOLD.toPx() }
        val currentlyCollapsed by rememberUpdatedState(collapsed)
        val changeForm by rememberUpdatedState(onCollapsedChange)
        val collapseLabel = stringResource(R.string.dock_collapse)
        val expandFormLabel = stringResource(R.string.dock_expand)
        Column(modifier = (if (insetBottom) Modifier.navigationBarsPadding() else Modifier)
            .testTag("player-dock")
            .dockDrag(dragThreshold) { intent ->
                when (intent) {
                    DockDrag.Intent.COLLAPSE -> if (!currentlyCollapsed) changeForm(true)
                    DockDrag.Intent.EXPAND -> if (currentlyCollapsed) changeForm(false)
                    else -> Unit
                }
            }
            .semantics {
                customActions = listOf(
                    if (collapsed) androidx.compose.ui.semantics.CustomAccessibilityAction(expandFormLabel) { changeForm(false); true }
                    else androidx.compose.ui.semantics.CustomAccessibilityAction(collapseLabel) { changeForm(true); true },
                )
            }
            .animateContentSize(androidx.compose.animation.core.tween(200))) {
            collapsed.let { small ->
            if (small) CollapsedDock(state, onSeek, onKeep, onPlayPause, onPrevious, onNext, onQueue,
                onExpand = { onCollapsedChange(false) }, notice = notice)
            else Column {
            // The same seek control as Now Playing, so a track can be moved through from the main
            // screen without opening anything first.
            //
            // Position on the left, length on the right, with the bar between them: the two
            // numbers then read as where this line starts and where it ends. Written as
            // "0:36 / 2:20" beside the title they are one string to decode, in a row that is
            // already crowded.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            ) {
                ElapsedTime(state)
                SeekBar(
                    positionSeconds = state.positionSeconds,
                    durationSeconds = state.bar.seconds,
                    enabled = state.seekable && loaded != null,
                    onSeek = onSeek,
                    compact = true,
                    label = stringResource(R.string.a11y_seek),
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                BarTotal(state)
            }

            // Dead space between the seek bar and the button under it. The bar now claims a
            // proper 48dp of finger, and this is the margin for error beyond that: a low miss
            // lands on nothing instead of opening Now Playing, which is what it did in the car.
            Spacer(Modifier.height(6.dp))

            // The card opens Now Playing; Queue remains a separate action outside it.
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                NoticeOver(notice, expandLabel, if (loaded != null) onExpand else onBrowse,
                    MaterialTheme.typography.bodyMedium, Modifier.weight(1f)) {
                Surface(
                    onClick = if (loaded != null) onExpand else onBrowse,
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                        .semantics { contentDescription = expandLabel },
                ) {
                    // **+ owns the card's right edge** (C137, 2026-11-11): a column the card's whole
                    // height, the icon in its middle, so a press lands where the icon is drawn. It
                    // was a 32 dp slot above the counter with the icon at its bottom, which took
                    // presses above the icon and lost those just below it to the counter's own press.
                    // The column is kept when the heart is absent, so the title never changes width (C112).
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .heightIn(min = DOCK_CARD_HEIGHT),
                    ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                    ) {
                            val title = loaded?.title ?: stringResource(if (state.rolling || state.loadingTrack && state.randomMode) R.string.random_rolling else R.string.dock_idle_title)
                            val morph = rememberTitleMorph(loaded?.id, title)
                            MorphingTitle(
                                title, morph,
                                modifier = Modifier.fillMaxWidth(),
                                // A title that does not fit scrolls rather than losing its end (A54); one
                                // that fits stands still, which the marquee decides by measuring.
                                textModifier = Modifier.fillMaxWidth()
                                    .dockLine(DockMarquee.scrolls(animatorScale, isStatus = false)),
                                // A size up from titleSmall: this is read at a glance, in a car among
                                // other places, so the dock grows to fit rather than the text being
                                // squeezed to keep the dock's old height.
                                style = MaterialTheme.typography.titleMedium,
                            )
                        FlowRow(
                            // The tune label opens Now Playing, as the card does; + is beside it,
                            // not above it, so the two presses no longer share an edge (C137).
                            modifier = Modifier.fillMaxWidth().clickable(
                                onClickLabel = expandLabel,
                                role = Role.Button,
                                onClick = if (loaded != null) onExpand else onBrowse,
                            ),
                            horizontalArrangement = Arrangement.End,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = NowPlayingText.subtitle(state,
                                    loading = stringResource(R.string.dock_loading),
                                    idle = stringResource(R.string.dock_idle_subtitle)),
                                // At large text sizes the counter may wrap below the metadata,
                                // rather than consuming its entire width.
                                modifier = Modifier.weight(1f).widthIn(min = 64.dp)
                                    .align(Alignment.CenterVertically).comesInWith(morph).dockLine(
                                        DockMarquee.scrolls(animatorScale, isStatus = state.loadingShown)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            // Show the complete label in both subsong modes: otherwise a file's
                            // extra tunes would be undiscoverable until Play all was selected.
                            if (state.subsongCount > 1) {
                                Text(
                                    text = stringResource(
                                        R.string.subsongs_position, state.subsong + 1, state.subsongCount
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.align(Alignment.CenterVertically).padding(start = 8.dp),
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier.width(KEEP_COLUMN_WIDTH).fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        DockHeart(state.canAddPlaying, loaded?.id, animatorScale, onKeep, Modifier.fillMaxSize())
                    }
                    }
                }
                }
                // How many wait in it, on its corner (B66).
                QueueCountBadge(state.schedule.pending.size) { said ->
                    LabelledAction(icon = PlayerIcons.Playlist, label = stringResource(R.string.queue_title),
                        onClick = onQueue, slim = true, modifier = Modifier.testTag("queue-toggle").then(said))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Random supplies its own order; retain the shuffle indicator but disable editing it.
                ToggleControl(
                    icon = PlayerIcons.Shuffle,
                    active = state.transportQueue.shuffle,
                    description = stringResource(
                        if (state.transportQueue.shuffle) R.string.a11y_shuffle_on else R.string.a11y_shuffle_off
                    ),
                    enabled = state.transportQueue.tracks.isNotEmpty() && !state.randomMode,
                    onClick = onShuffle,
                )

                TransportButton(
                    icon = PlayerIcons.SkipPrevious,
                    description = stringResource(R.string.a11y_previous),
                    longDescription = stringResource(R.string.a11y_previous_file),
                    enabled = state.canGoPrevious,
                    onClick = onPrevious,
                    onLongClick = onPreviousFile,
                    longClickEnabled = state.canGoPreviousFile,
                )

                PlayPauseButton(
                    onClick = onPlayPause,
                    onLongClick = onLongPlayPause,
                    longDescription = longPlayPauseLabel,
                    enabled = state.canPlay,
                ) {
                    // Three states, not two. A track being fetched is not "paused", and the button
                    // that would restart the same download is the one press nobody wants twice.
                    Icon(
                        imageVector = when {
                            state.loadingShown -> PlayerIcons.Stop
                            state.playingShown -> PlayerIcons.Pause
                            else -> PlayerIcons.Play
                        },
                        modifier = Modifier.size(34.dp),
                        contentDescription = stringResource(
                            when {
                                state.loadingShown -> R.string.a11y_stop_loading
                                state.playingShown -> R.string.a11y_pause
                                else -> R.string.a11y_play
                            }
                        ),
                    )
                }

                TransportButton(
                    icon = PlayerIcons.SkipNext,
                    description = stringResource(R.string.a11y_next),
                    longDescription = stringResource(R.string.a11y_next_file),
                    enabled = state.canGoNext,
                    onClick = onNext,
                    onLongClick = onNextFile,
                    longClickEnabled = state.canGoNextFile,
                )

                // Shape carries the mode, not just tint: repeat-one is a different glyph from
                // repeat-all, so the state survives being read without colour (AGENTS.md §8).
                ToggleControl(
                    icon = if (state.transportQueue.repeat == RepeatMode.ONE) PlayerIcons.RepeatOne else PlayerIcons.Repeat,
                    active = state.transportQueue.repeat != RepeatMode.OFF,
                    description = stringResource(
                        when (state.transportQueue.repeat) {
                            RepeatMode.OFF -> R.string.a11y_repeat_off
                            RepeatMode.PLAYLIST -> R.string.a11y_repeat_playlist
                            RepeatMode.ONE -> R.string.a11y_repeat_one
                        }
                    ),
                    enabled = state.current != null || state.transportQueue.tracks.isNotEmpty(),
                    onClick = onRepeat,
                    // off → all → one → off: only the last step turns the light out.
                    activeAfter = state.transportQueue.repeat != RepeatMode.ONE,
                )
            }
            }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayPauseButton(
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    longDescription: String?,
    content: @Composable () -> Unit,
) {
    val haptics = rememberHaptics()
    val currentClick by rememberUpdatedState(onClick)
    val currentHold by rememberUpdatedState(onLongClick)
    // A changing playback position must not restart a hold that is already in progress.
    val click = remember { { haptics.press(); currentClick() } }
    val hold = remember { { haptics.gestureEnd(); currentHold?.invoke(); Unit } }
    Surface(
        modifier = Modifier.size(64.dp).clip(CircleShape).combinedClickable(
            enabled = enabled,
            role = Role.Button,
            onClick = click,
            onLongClick = if (onLongClick != null) hold else null,
            onLongClickLabel = longDescription,
        ),
        shape = CircleShape,
        color = if (enabled) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
        contentColor = if (enabled) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun ToggleControl(
    icon: ImageVector,
    active: Boolean,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    /**
     * Whether the control will be lit **after** this press.
     *
     * Not `!active`, because repeat has three states and two of them are lit: off → all → one →
     * off. Guessing the opposite of the current state would tell the finger "you turned it off"
     * halfway through turning it up. The caller knows the cycle; this does not.
     */
    activeAfter: Boolean = !active,
) {
    val haptics = rememberHaptics()
    IconButton(
        onClick = { haptics.toggle(activeAfter); onClick() },
        enabled = enabled,
        modifier = Modifier
            .size(TRANSPORT_TARGET)
            .semantics { contentDescription = description },
    ) {
        // **On is a filled background, not a tint alone** (RV-B037, chosen 2026-11-22): someone who
        // cannot tell the accent from grey still sees which of shuffle and repeat is on.
        val lit = active && enabled
        if (lit) androidx.compose.foundation.layout.Box(Modifier.size(TRANSPORT_TARGET - 4.dp)
            .background(MaterialTheme.colorScheme.secondaryContainer, androidx.compose.foundation.shape.CircleShape)
            .testTag("toggle-lit"))
        Icon(
            imageVector = icon,
            contentDescription = null,
            // **The disabled tint has to be spelled out.** `IconButton` dims a disabled child
            // through `LocalContentColor`, and naming a tint here overrides exactly that -- so
            // without this `enabled = false` does nothing visible, and a dead button looks as alive
            // as the rest of the row.
            tint = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f)
                active -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(TRANSPORT_GLYPH),
        )
    }
}

/**
 * How big a transport control is, and how big its glyph.
 *
 * These are pressed without looking, in a car among other places. Material's 48dp is the minimum
 * that counts as reachable sitting still and looking at it; this is a size up from that, and the
 * glyph grows with the target so the button does not become a large area of nothing around a small
 * mark.
 */
private val TRANSPORT_TARGET = 56.dp
private val TRANSPORT_GLYPH = 30.dp

internal fun formatTime(seconds: Double): String {
    if (seconds.isNaN() || seconds < 0) return "--:--"
    val total = seconds.toInt()
    return "%d:%02d".format(total / 60, total % 60)
}

/**
 * A tune's length, or dashes when nothing knows it.
 *
 * **Zero is not a length**, and "0:00" printed where a total belongs says the tune is over before
 * it starts. Formats with nowhere to record a length are ordinary here -- an NSF, an AY, a SID with
 * no HVSC entry -- so this is the common case rather than the odd one (`docs/STATUS.md` C67, C68).
 *
 * Deliberately not the same as [formatTime]: an *elapsed* zero is a real zero and reads correctly
 * on the left of the bar.
 */
internal fun formatTotal(seconds: Double): String =
    if (seconds > 0.0) formatTime(seconds) else "--:--"

/**
 * The number at the end of the seek bar: the tune's length, or, when nothing knows it, where
 * playback will stop, marked `~` because that is a fact about the player and not about the tune
 * (`BarLength`, the owner's variant (a)).
 */
internal fun formatBarTotal(state: PlayerUiState): String =
    if (state.current == null) formatTotal(0.0) else barTotalText(state.bar.seconds, state.bar.approximate)

/** [formatBarTotal] without the state, so the page's `barTotalText` can be held to the same cases. */
internal fun barTotalText(seconds: Double, approximate: Boolean): String = when {
    seconds <= 0.0 -> formatTotal(0.0)
    approximate -> "~" + formatTime(seconds)
    else -> formatTime(seconds)
}

/**
 * The widest text either side of the seek bar is given room for (`docs/BACKLOG.md` A58).
 *
 * **Both times take this width, always**, so the bar between them is the same length and in the
 * same place for every tune: `~2:38` for one tune and `0:30` for the next used to be two widths,
 * and the bar grew and shrank between them -- and within one tune, when a measured length replaced
 * the approximation. The owner's choice, 2026-09-23: keep room for the `~` and make the two sides
 * equal. Up to 99:59 fits; a longer time still shows whole and widens its side, which a
 * twenty-minute cap on seeking makes a curiosity rather than a case.
 */
internal const val BAR_LABEL_TEMPLATE = "~00:00"

/**
 * Whether [text] fits the room [BAR_LABEL_TEMPLATE] keeps. Digits are drawn tabular and are the
 * widest thing a time holds, so a label fits when it has no more digits than the template and no
 * more characters in all: `100:00` is as long as `~00:00` and still wider, because a `1` takes a
 * digit's width and the `~` does not.
 */
internal fun fitsBarLabel(text: String): Boolean =
    text.count(Char::isDigit) <= BAR_LABEL_TEMPLATE.count(Char::isDigit) &&
        text.length <= BAR_LABEL_TEMPLATE.length

/**
 * Skip forward or back: a press moves by tune, a hold moves by file.
 *
 * **Why a hold and not another button.** `aleste 2.kss` holds 256 tunes, so leaving it with the
 * ordinary next is 256 presses; but a fourth transport control would be on screen always, for a
 * thing wanted rarely, in a row that is pressed without looking. The hold costs nothing when it
 * is not used.
 *
 * `IconButton` has no long press, so this is the same shape built on `combinedClickable`: the
 * material target size, a circular ripple, and the disabled tint M3 uses. `onLongClickLabel` is not
 * decoration — it is what makes the second action reachable by TalkBack, which cannot discover a
 * gesture the screen does not mention.
 *
 * **Haptics on the hold**, because nothing else answers it. A press changes the title; a hold that
 * did nothing visible for a moment would read as a press that missed (`AGENTS.md` §8).
 */
/**
 * Original card height: an 8dp top inset, a 24dp title line, a 20dp metadata line and an 8dp bottom
 * inset. Content may grow for accessibility text sizes, independently of Keep's visibility (C54/C112).
 */
private val DOCK_CARD_HEIGHT = 60.dp

/** The card's right edge, where + lives (C137): Material's minimum width, the card's full height. */
private val KEEP_COLUMN_WIDTH = 48.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TransportButton(
    icon: ImageVector,
    description: String,
    longDescription: String,
    enabled: Boolean,
    longClickEnabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val haptics = rememberHaptics()

    // **The handlers are remembered, and that is the whole of the fix.**
    //
    // `combinedClickable` installs a gesture detector keyed on the lambdas it is given. Hand it a
    // fresh lambda on every recomposition and the detector is torn down and started again -- and a
    // detector that starts while a finger is already down begins timing a *new* long press. Skipping
    // a file recomposes this row, because the title above it changes, so one continuous hold fires
    // once every half second: two files skipped, or four if the hold is a little longer. It looks
    // like a race in the player and is not one.
    //
    // `rememberUpdatedState` keeps the identity fixed while letting the body see the current
    // callbacks.
    val currentClick by rememberUpdatedState(onClick)
    val currentLongClick by rememberUpdatedState(onLongClick)
    val currentLongEnabled by rememberUpdatedState(longClickEnabled)
    // Inside the remembered lambda, not wrapped around it: `combinedClickable` keys its gesture
    // detector on this identity, and the paragraph above is what happens when that identity moves.
    // `haptics` is itself remembered on the View, so this stays one stable lambda.
    val click = remember { { haptics.press(); currentClick() } }
    val longClick = remember {
        {
            if (currentLongEnabled) {
                haptics.gestureEnd()
                currentLongClick()
            }
        }
    }

    Box(
        modifier = Modifier
            .size(TRANSPORT_TARGET)
            .clip(CircleShape)
            .combinedClickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = description,
                onLongClickLabel = longDescription,
                onLongClick = longClick,
                onClick = click,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(TRANSPORT_GLYPH),
            tint = if (enabled) {
                LocalContentColor.current
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
        )
    }
}
