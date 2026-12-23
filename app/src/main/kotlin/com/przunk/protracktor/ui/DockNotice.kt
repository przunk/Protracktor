// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.przunk.protracktor.R
import com.przunk.protracktor.player.Message
import com.przunk.protracktor.player.NoticeTime
import com.przunk.protracktor.player.PlaybackController
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * A notice as the dock says it (B79): in the tune's own place, so it covers nothing one is using.
 * [onAct] belongs to this notice, not to whichever removal happened most recently.
 */
class DockNotice(val message: Message, val onAct: () -> Unit, val onDismiss: () -> Unit = {})

/** Pairs the current notice with what its button does; pressing it ends the notice. */
@Composable
internal fun rememberDockNotice(message: Message?, onUndoTrackRemoval: () -> Unit, onEnd: (Long) -> Unit): DockNotice? {
    val undo by rememberUpdatedState(onUndoTrackRemoval)
    val end by rememberUpdatedState(onEnd)
    return remember(message?.id) {
        message?.let { DockNotice(it, onAct = { it.action?.invoke() ?: undo(); end(it.id) }, onDismiss = { end(it.id) }) }
    }
}

/**
 * Ends a notice: after its time, on leaving [place], and on leaving the app.
 *
 * It is not drawn by anything that comes and goes with a screen, and the time does not start again on
 * coming back, so a notice cannot wait for somebody's return. One that arrives while the app is in the
 * background is first composed on return, and has its whole time then.
 */
@Composable
internal fun NoticeTimer(message: Message?, place: Any?, onEnd: (Long) -> Unit) {
    if (message == null) return
    val end by rememberUpdatedState(onEnd)
    val accessibility = LocalAccessibilityManager.current
    key(message.id) {
        var home by remember { mutableStateOf(place) }
        var settled by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val settling = remember { mutableStateOf<Job?>(null) }
        LaunchedEffect(Unit) {
            settling.value = scope.launch { delay(NoticeTime.SETTLE_MILLIS); settled = true }
            val millis = NoticeTime.millis(message)
            // Somebody who asked the phone for more time to read or to press gets it here too.
            delay(accessibility?.calculateRecommendedTimeoutMillis(millis, containsIcons = true, containsText = true,
                containsControls = message.actionLabel != null) ?: millis)
            end(message.id)
        }
        LaunchedEffect(place) {
            if (place != home) { if (settled) end(message.id) else home = place }
        }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { end(message.id) }
    }
}

/**
 * [content], or a notice in exactly its place. The tune stays laid out under the notice, so the dock is
 * as tall with one as without and nothing on screen moves.
 *
 * [onPress] is what a press there does anyway; a text cut short opens whole instead.
 */
@Composable
internal fun NoticeOver(
    notice: DockNotice?,
    pressLabel: String,
    onPress: () -> Unit,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    /** Kept clear beside the notice, where a transport button stands next to its button. */
    endGap: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    // Kept while it fades, when there is no notice any more.
    var last by remember { mutableStateOf(notice) }
    if (notice != null && last !== notice) last = notice
    var whole by remember { mutableStateOf<String?>(null) }
    val shown = animateFloatAsState(if (notice != null) 1f else 0f, tween(180), label = "dock notice")
    val visible by remember(notice) { derivedStateOf { notice != null || shown.value > 0f } }
    Box(modifier) {
        Box(if (notice == null) Modifier else Modifier.alpha(0f).clearAndSetSemantics { }) { content() }
        if (visible) (notice ?: last)?.let {
            NoticeCard(it, live = notice != null, pressLabel, onPress, textStyle, Modifier.matchParentSize().padding(end = endGap)
                .graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * size.height / 3 }
                .swipeAway(it.message.id, enabled = notice != null, it.onDismiss)) { whole = it.message.text }
        }
    }
    whole?.let { text ->
        AlertDialog(
            onDismissRequest = { whole = null },
            text = { Text(text, Modifier.testTag("dock-notice-whole")) },
            confirmButton = {
                TextButton(onClick = { whole = null }) { IconLabel(PlayerIcons.Close, stringResource(R.string.action_close)) }
            },
        )
    }
}

/**
 * Pushed sideways, either way, [onAway] is called: past a quarter of its width, or with a flick. Short of
 * that it comes back. It takes the drag for itself, or on the collapsed dock the same swipe would also
 * change the tune; a drag up or down is still the dock's.
 */
@Composable
private fun Modifier.swipeAway(key: Any, enabled: Boolean, onAway: () -> Unit): Modifier {
    val offset = remember(key) { Animatable(0f) }
    var width by remember { mutableStateOf(1f) }
    // So the tick is felt once on crossing, not on every pixel past the line.
    var past by remember(key) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val flick = with(LocalDensity.current) { FLICK_VELOCITY.toPx() }
    val dismissLabel = stringResource(R.string.a11y_dismiss_notice)
    return this
        .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
        .graphicsLayer { translationX = offset.value; alpha = (1f - abs(offset.value) / width).coerceIn(0f, 1f) }
        .draggable(
            state = rememberDraggableState { delta ->
                scope.launch { offset.snapTo(offset.value + delta) }
                val nowPast = abs(offset.value + delta) > width / 4
                if (nowPast != past) { past = nowPast; if (nowPast) haptics.tick() }
            },
            orientation = Orientation.Horizontal,
            enabled = enabled,
            onDragStopped = { velocity ->
                val flicked = abs(velocity) > flick && velocity * offset.value > 0f
                if (flicked || abs(offset.value) > width / 4) {
                    offset.animateTo(if (offset.value > 0) width else -width, tween(150))
                    // Left where it is: back at zero it would flash for the frame before it is gone.
                    onAway()
                } else offset.animateTo(0f)
            },
        )
        .semantics { if (enabled) dismiss(dismissLabel) { onAway(); true } }
}

/** A quick push is enough, however short. */
private val FLICK_VELOCITY = 500.dp

@Composable
private fun NoticeCard(
    notice: DockNotice, live: Boolean, pressLabel: String, onPress: () -> Unit, textStyle: TextStyle,
    modifier: Modifier, onWhole: () -> Unit,
) {
    val message = notice.message
    val scheme = MaterialTheme.colorScheme
    var cut by remember(message.id) { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.medium,
        // Another colour than the tune's, and an icon, so that no notice reads as a title.
        color = if (message.failure) scheme.errorContainer else scheme.secondaryContainer,
        contentColor = if (message.failure) scheme.onErrorContainer else scheme.onSecondaryContainer,
        modifier = modifier.testTag("dock-notice"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).fillMaxHeight()
                    .clickable(enabled = live, role = Role.Button,
                        onClickLabel = if (cut) stringResource(R.string.a11y_whole_notice) else pressLabel,
                        onClick = if (cut) onWhole else onPress)
                    .padding(start = 12.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Where there is a button, its own icon says what this is about, and the text needs the room.
                if (message.actionLabel == null) {
                    Icon(if (message.failure) PlayerIcons.Warning else PlayerIcons.Info, null, Modifier.size(20.dp))
                }
                Text(
                    message.text, style = textStyle, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    onTextLayout = { cut = it.hasVisualOverflow },
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            message.actionLabel?.let { label ->
                val undo = label == PlaybackController.UNDO
                NoticeAction(if (undo) PlayerIcons.Undo else PlayerIcons.Check,
                    if (undo) stringResource(R.string.action_undo) else label, live, notice.onAct)
            }
        }
    }
}

/** The notice's button, as tall as the card and in Play's colour: it is there for seconds only. */
@Composable
private fun NoticeAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier.fillMaxHeight(),
        enabled = enabled,
        onClick = { haptics.press(); onClick() },
    ) {
        Column(
            Modifier.widthIn(min = 64.dp, max = 120.dp).padding(horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, null, Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
