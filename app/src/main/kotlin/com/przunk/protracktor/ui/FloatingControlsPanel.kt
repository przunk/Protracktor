// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import android.content.Context
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.przunk.protracktor.R
import com.przunk.protracktor.player.FloatingControlsState
import com.przunk.protracktor.player.KeepArm
import com.przunk.protracktor.player.KeepConfirm
import com.przunk.protracktor.player.PlaylistHeart
import kotlinx.coroutines.delay

@Composable
internal fun FloatingControlsPanel(
    state: FloatingControlsState,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    /** The second parameter hears whether the playlist was written. */
    onHeart: (PlaylistHeart.Change, (Boolean) -> Unit) -> Unit,
    onHide: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onMoveEnd: () -> Unit,
    onPreviousFile: () -> Unit,
    onNextFile: () -> Unit,
    modifier: Modifier = Modifier,
    keep: KeepArm = remember { KeepArm() },
    colours: FloatingPanelColours = FloatingPanelColours.of(MaterialTheme.colorScheme),
    clock: () -> Long = SystemClock::elapsedRealtime,
) {
    val context = LocalContext.current
    val armed = keep.armed?.takeIf { it.holds(state.heart, clock()) }
    // Forgotten, not just hidden: the same tune coming back must not find itself still armed.
    LaunchedEffect(state.heart?.request, state.heart?.member, state.heart?.saving, state.loading) { keep.disarm() }
    LaunchedEffect(keep.armed) {
        if (keep.armed != null) { delay(keepWindow(context)); keep.disarm() }
    }
    val done = keep.done
    LaunchedEffect(done) {
        if (done != null) { delay((done.until - clock()).coerceAtLeast(0)); keep.settle() }
    }
    val enlarged = LocalDensity.current.fontScale > 1.25f
    val saving = state.heart?.saving == true
    // While the pause after a tap lasts, the button speaks of what was done, not of the tune now (B78).
    val heart = done?.heart ?: state.heart
    val removes = heart?.member == true
    fun either(remove: Int, add: Int) = if (removes) remove else add
    val heartDescription = if (heart == null) stringResource(R.string.floating_keep_unavailable) else stringResource(when {
        saving -> R.string.notification_playlist_saving
        done != null -> either(R.string.floating_removed_from, R.string.floating_added_to)
        armed != null -> either(R.string.floating_remove_confirm, R.string.floating_add_confirm)
        else -> either(R.string.floating_remove_hint, R.string.floating_add_hint)
    }, heart.playlistName)
    /** Another button is another intention: Keep is no longer the next tap's business. */
    fun disarming(action: () -> Unit): () -> Unit = { keep.disarm(); action() }
    val actions = listOf(
        FloatingAction(PlayerIcons.SkipPrevious, stringResource(R.string.floating_previous), state.previous,
            "floating-previous", disarming(onPrevious), onLongClick = disarming { if (state.previousFile) onPreviousFile() },
            longLabel = stringResource(R.string.a11y_previous_file)),
        FloatingAction(
            when { state.loading -> PlayerIcons.Stop; state.playing -> PlayerIcons.Pause; else -> PlayerIcons.Play },
            stringResource(when { state.loading -> R.string.floating_stop; state.playing -> R.string.a11y_pause; else -> R.string.a11y_play }),
            state.hasTrack || state.loading, "floating-play", disarming(onPlayPause)),
        FloatingAction(PlayerIcons.SkipNext, stringResource(R.string.floating_next), state.next,
            "floating-next", disarming(onNext), onLongClick = disarming { if (state.nextFile) onNextFile() },
            longLabel = stringResource(R.string.a11y_next_file)),
        FloatingAction(
            if (done != null && !saving) PlayerIcons.Check
            else ImageVector.vectorResource(either(R.drawable.ic_playlist_heart_minus, R.drawable.ic_playlist_heart_plus)),
            stringResource(when {
                saving -> R.string.floating_saving
                done != null -> either(R.string.floating_removed, R.string.floating_added)
                armed != null -> either(R.string.floating_remove_again, R.string.floating_add_again)
                state.loading -> R.string.floating_loading
                heart == null -> R.string.floating_no_playlist
                else -> either(R.string.floating_remove, R.string.floating_add)
            }),
            // Taps still count while the pause lasts: each one makes it longer.
            done != null || heart != null && !saving, "floating-heart",
            {
                keep.tap(state.heart, clock(), keepWindow(context))?.let { change ->
                    onHeart(change) { written -> if (!written) keep.settle() }
                }
            },
            heartDescription, armed = armed != null, announced = armed != null || done != null,
            tapsLeft = when { heart == null || saving || done != null -> null; armed != null -> 1; else -> 2 }),
    )
    val captionHeight = with(LocalDensity.current) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
    val gridHeight = maxOf(76.dp, captionHeight + 38.dp)
    val step = with(LocalDensity.current) { 32.dp.roundToPx() }
    val directions = listOf(
        Triple(stringResource(R.string.floating_move_left), -step, 0),
        Triple(stringResource(R.string.floating_move_right), step, 0),
        Triple(stringResource(R.string.floating_move_up), 0, -step),
        Triple(stringResource(R.string.floating_move_down), 0, step),
    )
    val hideLabel = stringResource(R.string.floating_hide)
    val dragHint = stringResource(R.string.floating_drag_hint)
    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(
        secondaryContainer = colours.button,
        onSecondaryContainer = colours.onButton,
    )) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colours.panel,
            contentColor = colours.onPanel,
            shadowElevation = 4.dp,
            modifier = modifier.testTag("floating-panel").semantics {
                contentDescription = dragHint
                customActions = directions.map { (label, dx, dy) ->
                    CustomAccessibilityAction(label) { keep.disarm(); onMove(dx, dy); onMoveEnd(); true }
                } + CustomAccessibilityAction(hideLabel) { onHide(); true }
            },
        ) {
            Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // Nothing to press: a finger here drags the panel, as anywhere on its background.
                if (state.tune.isNotBlank()) Text(
                    state.tune,
                    style = MaterialTheme.typography.labelSmall,
                    color = colours.tune,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).testTag("floating-tune"),
                )
                if (enlarged) {
                    actions.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth()) {
                            pair.forEach { FloatingActionButton(it, Modifier.weight(1f).height(gridHeight)) }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth()) {
                        actions.forEach { FloatingActionButton(it, Modifier.weight(1f).heightIn(min = 64.dp)) }
                    }
                }
                state.progress?.let { FloatingProgressLine(it, colours) }
            }
        }
    }
}

/**
 * The panel's colours: the app's own (B71), as chosen in its settings. Only the panel behind the
 * buttons lets anything through, and little: what it covers may be black or white, and the tune's
 * line has to read over both (`FloatingPanelColoursTest` measures it).
 */
internal data class FloatingPanelColours(
    val panel: Color,
    val onPanel: Color,
    val tune: Color,
    val button: Color,
    val onButton: Color,
    /** The progress line (B75): what has played, and the faint rest of the tune. */
    val played: Color,
    val unplayed: Color,
) {
    companion object {
        fun of(scheme: ColorScheme) = FloatingPanelColours(
            panel = scheme.surfaceContainerHigh.copy(alpha = .94f),
            onPanel = scheme.onSurface,
            tune = scheme.onSurfaceVariant,
            button = scheme.secondaryContainer,
            onButton = scheme.onSecondaryContainer,
            played = scheme.primary,
            unplayed = scheme.onSurfaceVariant.copy(alpha = .2f),
        )
    }
}

/**
 * **How far the tune has played** (B75, raised 2026-12-06): a thin line under the buttons, in the
 * collapsed dock's colours. Only to look at: too thin to aim a finger at, and a finger on the panel
 * drags it -- seeking stays in the app. Left out of TalkBack, which would otherwise stop on it between
 * the buttons and the panel's actions; the app's own bar says where the tune is.
 */
@Composable
private fun FloatingProgressLine(progress: Float, colours: FloatingPanelColours) {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(FLOATING_PROGRESS_LINE)
            .testTag("floating-progress").clearAndSetSemantics {}
            .drawBehind {
                val corner = CornerRadius(size.height / 2f)
                drawRoundRect(colours.unplayed, cornerRadius = corner)
                val played = progress.coerceIn(0f, 1f) * size.width
                if (played > 0f) drawRoundRect(colours.played, size = Size(played, size.height), cornerRadius = corner)
            },
    )
}

/** 2 dp, not the 1 px first thought of: a physical pixel on a phone is thinner than a hair. */
internal val FLOATING_PROGRESS_LINE = 2.dp

private data class FloatingAction(
    val icon: ImageVector,
    val label: String,
    val enabled: Boolean,
    val tag: String,
    val onClick: () -> Unit,
    val description: String? = null,
    val onLongClick: (() -> Unit)? = null,
    val longLabel: String? = null,
    /** Waiting for the tap that confirms: outlined and said at once, not told by colour alone. */
    val armed: Boolean = false,
    /** A change a screen reader says without being asked. */
    val announced: Boolean = false,
    val tapsLeft: Int? = null,
)

private fun keepWindow(context: Context): Long {
    val accessibility = context.getSystemService(AccessibilityManager::class.java)
    val window = if (accessibility.isTouchExplorationEnabled) KeepConfirm.TOUCH_EXPLORATION_WINDOW_MILLIS
        else KeepConfirm.WINDOW_MILLIS
    // The phone's own "time to take action" setting can ask for longer.
    return accessibility.getRecommendedTimeoutMillis(window.toInt(),
        AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS).toLong()
}

/**
 * How many taps the heart still needs, at its corner (B78). On trial: how this looks is all here, and
 * TalkBack hears it from the button's own words instead.
 */
@Composable
private fun TapsLeft(count: Int) {
    // The space beside the icon does not grow with the text size.
    val size = with(LocalDensity.current) { 10.dp.toSp() }
    Text("$count×", fontSize = size, lineHeight = size, fontWeight = FontWeight.Bold, softWrap = false,
        modifier = Modifier.offset(x = 23.dp, y = (-1).dp).testTag("floating-heart-taps").clearAndSetSemantics {})
}

@Composable
private fun FloatingActionButton(action: FloatingAction, modifier: Modifier) {
    val outline = if (action.armed) Modifier.border(2.dp, MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.shapes.medium) else Modifier
    LabelledAction(action.icon, action.label, action.onClick,
        modifier.then(outline).testTag(action.tag).semantics {
            action.description?.let { stateDescription = it }
            if (action.announced) liveRegion = LiveRegionMode.Polite
        },
        enabled = action.enabled, fillLabelWidth = true,
        onLongClick = action.onLongClick, longClickLabel = action.longLabel,
        iconMark = action.tapsLeft?.let { left -> { TapsLeft(left) } })
}
