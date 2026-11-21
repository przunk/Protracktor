// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.przunk.protracktor.R

/**
 * A hint shown once, beside the control it is about (B50, decided 2026-11-21: `docs/TUTORIAL_ANALYSIS.md`
 * §4). Gestures are what nothing on screen shows, and a hint at the moment they apply teaches them
 * where a tour read once on the first day does not. Adding one is an entry here and a string.
 */
enum class Hint(val key: String, val text: Int) {
    // **In the order they may show**: one at a time, the earliest that applies first.
    /** The dock's swipes and its tap. */
    DOCK("dock", R.string.hint_dock),
    /** A tune swiped right is queued: on the first row of a list of tunes. */
    SWIPE("swipe", R.string.hint_swipe),
    /** What the Queue is: on its header, the first time it opens. */
    QUEUE("queue", R.string.hint_queue),
    /** Random's dice takes a double tap: once a permanent line, now a hint like the others. */
    DICE("dice", R.string.random_double_tap_hint),
    /** Hold until the bar fills: on the first hold-to-delete control in the main window. */
    HOLD("hold", R.string.hint_hold),
}

/**
 * **The one record of which hints were seen**, so every hint is shown, dismissed and shown again the
 * same way. Kept in preferences, not in the music database; held as state so a dismissal redraws.
 */
class Hints internal constructor(
    private val read: () -> Set<String>,
    private val write: (Set<String>) -> Unit,
) {
    private val seen = mutableStateOf(read())

    /** Where each hint's control is on screen now, in root coordinates; only controls in view. */
    private val anchors = androidx.compose.runtime.mutableStateMapOf<Hint, androidx.compose.ui.geometry.Rect>()

    internal fun place(hint: Hint, bounds: androidx.compose.ui.geometry.Rect) { anchors[hint] = bounds }

    internal fun leave(hint: Hint) { anchors.remove(hint) }

    fun anchorOf(hint: Hint): androidx.compose.ui.geometry.Rect? = anchors[hint]

    /**
     * The hint to show now: the first, in [Hint]'s order, not yet seen and whose control is in view --
     * one at a time, so two never stack. None while [blocked] (a screen over the one the controls
     * are on: Settings, the scanner, Now Playing, the welcome).
     */
    fun current(blocked: Boolean): Hint? =
        if (blocked) null else Hint.entries.firstOrNull { unseen(it) && it in anchors }

    fun unseen(hint: Hint): Boolean = hint.key !in seen.value

    /** Whether any hint was put away -- what Settings' Show tips again has to undo. */
    val anySeen: Boolean get() = seen.value.isNotEmpty()

    /** Dismissed, by its own button or by doing what it describes; never shown again. */
    fun markSeen(hint: Hint) {
        if (!unseen(hint)) return
        seen.value = seen.value + hint.key
        write(seen.value)
    }

    /** Settings' Show tips again. */
    fun showAgain() {
        seen.value = emptySet()
        write(emptySet())
    }

    companion object {
        fun of(context: Context): Hints = Hints(
            read = { com.przunk.protracktor.Appearance.hintsSeen(context) },
            write = { com.przunk.protracktor.Appearance.selectHintsSeen(context, it) },
        )
    }
}

/** The shell's own view, to tell a control in the main window from one in a sheet or dialog. */
val LocalShellView = androidx.compose.runtime.staticCompositionLocalOf<android.view.View?> { null }

/** The app's one [Hints], for Settings' Show tips again; null outside the shell. */
val LocalHints = androidx.compose.runtime.staticCompositionLocalOf<Hints?> { null }

/**
 * How a hint looks: its text and a way to put it away, an icon with its name like every action.
 * Announced politely when it appears, so TalkBack users meet it as sighted users do.
 */
@Composable
fun HintCard(text: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Icon(PlayerIcons.Info, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            LabelledAction(PlayerIcons.Check, stringResource(R.string.hint_got_it), onDismiss, slim = true)
        }
    }
}

/**
 * **What a hint is about stands out** (asked 2026-11-21): while it is shown the rest of the screen
 * is dimmed, as the playlist search dims it, except [keep] -- the hint and its control, in root
 * coordinates -- and the first press on the dimmed part only puts the hint away.
 */
@Composable
internal fun HintSpotlight(shown: Boolean, keep: List<androidx.compose.ui.geometry.Rect>, onDismiss: () -> Unit) {
    val alpha by androidx.compose.animation.core.animateFloatAsState(
        if (shown) DIM_ALPHA else 0f, androidx.compose.animation.core.tween(180), label = "hint-dim")
    if (keep.isEmpty()) return
    DimmedExcept(alpha, keep, Modifier.testTag("hint-dimming"))
    if (shown) {
        val around = androidx.compose.ui.geometry.Rect(keep.minOf { it.left }, keep.minOf { it.top },
            keep.maxOf { it.right }, keep.maxOf { it.bottom })
        ShieldOutside(around, onDismiss)
    }
}

/**
 * Settings' row for the hints (B50): Show again puts every hint back where it applies. Says when
 * there is nothing to show again, and is then not pressable, so the press is never silent.
 */
@Composable
internal fun TipsSetting(hints: Hints) {
    androidx.compose.material3.ListItem(
        headlineContent = { Text(stringResource(R.string.settings_tips)) },
        supportingContent = {
            Text(stringResource(if (hints.anySeen) R.string.settings_tips_detail else R.string.settings_tips_all_shown),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("settings-tips-detail"))
        },
        leadingContent = { Icon(PlayerIcons.Info, contentDescription = null) },
        trailingContent = {
            LabelledAction(PlayerIcons.Refresh, stringResource(R.string.settings_tips_again), hints::showAgain,
                enabled = hints.anySeen, slim = true, modifier = Modifier.testTag("settings-tips-again"))
        },
    )
}

/**
 * Marks this control as what [hint] is about, while it is composed and [applies]. The hint then
 * shows -- when its turn comes -- with this control kept bright in the dimming.
 */
@Composable
internal fun Modifier.hintAnchor(hint: Hint, applies: Boolean = true): Modifier {
    val hints = LocalHints.current ?: return this
    val active = applies && hints.unseen(hint)
    // Left when it stops applying, is seen, or leaves the screen.
    androidx.compose.runtime.DisposableEffect(hints, hint, active) { onDispose { hints.leave(hint) } }
    if (!active) return this
    return this.then(Modifier.onGloballyPositioned { hints.place(hint, it.boundsInRoot()) })
}
