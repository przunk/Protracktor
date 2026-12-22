// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.Composable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.przunk.protracktor.R

/**
 * How tall every action pill stands, one word or three, **at the phone's default text size**.
 *
 * Tall enough for the icon, two lines of label and air above and below both, so a name that wraps
 * changes nothing about the row it is in. Read through [pillHeight], never directly: a height in
 * dp and a label in sp part company the moment somebody enlarges text, and what the reader sees
 * then is the bottom of the word cut off.
 *
 * **Add it up rather than choosing it**: 12dp of padding, a 24dp icon, 2dp under it and two lines
 * of `labelSmall` at 16sp each come to 70dp, so this is that plus a little air. The arithmetic is
 * written down because guessing it is how the slim pill below came to be four device-independent
 * pixels too short for its own contents.
 */
internal val ACTION_PILL_HEIGHT = 76.dp

/**
 * The same pill, for the top bar's row of actions.
 *
 * Shorter, and with a smaller icon: five of these stand across a phone with room to spare, which is
 * what the top bar needs and what a pill wide enough for an icon *beside* its label could not do.
 *
 * **46dp was wrong, and wrong at the default text size** — not only at a large one. Its contents
 * are 12dp of padding, a 20dp icon, 2dp under it and one line of `labelSmall`, whose line box is
 * 16sp: **50dp**, four more than the box they were drawn in. What the reader saw was the descender
 * of *Settings* and of *Przeglądaj* cut off, on an ordinary phone with ordinary settings.
 */
internal val ACTION_PILL_HEIGHT_SLIM = 56.dp

/**
 * How tall a slim pill may grow, however large the text is set.
 *
 * `TopAppBar` is 64dp and clips what will not fit, so a pill that grew past this would be cut by
 * the bar instead of by its own box — the same defect one level out.
 *
 * **Nothing is clipped at the cap, because the contents fit under it.** With one line of label and
 * the tightened padding above 1.25x, the tallest a slim pill's contents come to is 6 + 20 + 2 +
 * 32 = 60dp at twice the default text size, which is what the bar can hold.
 */
private val ACTION_PILL_HEIGHT_SLIM_MAX = 64.dp

/**
 * The pill's height at the text size this phone is actually set to.
 *
 * **Not a constant, because the label is not.** A label is sp and grows with the accessibility
 * setting; a height in dp does not. At the sizes testers actually use, a two-line Polish label in a
 * 46dp pill loses its descenders, and "Przeglądaj" reads as "Przegladai".
 *
 * One height for every pill in a row is still the rule (`docs/STATUS.md` C47) — this is the same
 * number for all of them, it simply follows the text.
 */
@Composable
private fun pillHeight(slim: Boolean): Dp {
    val scale = LocalDensity.current.fontScale.coerceIn(1f, 2f)
    return if (slim) {
        minOf(ACTION_PILL_HEIGHT_SLIM * scale, ACTION_PILL_HEIGHT_SLIM_MAX)
    } else {
        ACTION_PILL_HEIGHT * scale
    }
}

/** The icon in a slim pill. Material's default is 24dp, which leaves no room for the word under it. */
private val SLIM_ICON = 20.dp

/** Minimum surface width; groups measure their longest localized label separately. */
private val SLIM_MIN_WIDTH = 56.dp

/** The hold's fill: the error colour, light enough that the label stays readable over it. */
private const val HOLD_FILL_ALPHA = 0.45f
private val ACTION_HORIZONTAL_PADDING = 6.dp

/** Includes the surface's padding and outer seams; the caller constrains the group to its row. */
@Composable
internal fun slimActionWidth(vararg labels: String): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall
    val density = LocalDensity.current
    val textWidth = labels.maxOfOrNull {
        measurer.measure(AnnotatedString(it), style = style, maxLines = 1, softWrap = false).size.width
    } ?: 0
    return with(density) {
        maxOf(SLIM_MIN_WIDTH, textWidth.toDp() + ACTION_HORIZONTAL_PADDING * 2) + ACTION_SEAM * 2
    }
}

/** The return action and Random's Filter occupy the same column, across separate layouts. */
@Composable
internal fun sessionActionWidth(): Dp = slimActionWidth(
    stringResource(R.string.action_to_playlist), stringResource(R.string.random_filter),
)

@Composable
internal fun PlaylistReturnAction(onClick: () -> Unit, modifier: Modifier = Modifier) {
    LabelledAction(
        icon = PlayerIcons.Playlist,
        label = stringResource(R.string.action_to_playlist),
        onClick = onClick,
        haptic = null,
        slim = true,
        modifier = modifier.width(sessionActionWidth()),
    )
}

/**
 * The gap a pill leaves on each side of itself, inside its own layout bounds.
 *
 * Named because it is invisible and it counts: anything lining a pill up with something in another
 * row has to know that the background starts this far in. It cancels out between the app bar and
 * the session heading, which both add it — see `TOP_BAR_ACTION_EDGE`.
 */
internal val ACTION_SEAM = 3.dp

/**
 * An action drawn as an icon with its name underneath.
 *
 * The shape every action in this app takes (`docs/BACKLOG.md` A16, A17, A23). An icon alone does
 * not say where it goes, and a word alone does not read as a control — the pair does both, and
 * several of them fit in one row where the same actions as full-width text buttons do not.
 *
 * Shared rather than repeated: a second copy inline in one screen's header would drift from this
 * one by the third caller.
 *
 * Width comes from the caller: weighted grids share their row; compact groups use
 * [slimActionWidth] constrained to the available space. A fixed global width would overflow
 * narrow windows when all playlist actions are present.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LabelledAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * The qualified version of the same action, if there is one.
     *
     * The idiom the transport established: **press does the plain thing, hold does the qualified
     * one**. Both handlers are held stable, because a lambda rebuilt on every recomposition
     * restarts the gesture detector and a hold then fires repeatedly (`docs/STATUS.md` C17).
     */
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null,
    /**
     * What the phone does when this is pressed, or nothing.
     *
     * **These are the app's function buttons**, and they answer firmly — Save and Discard among
     * them. So a press is the default and the exceptions declare themselves: the three that change
     * destination pass `null`, because the destination already buzzes on arrival and two buzzes
     * for one press reads as a stutter, not as emphasis.
     */
    haptic: (Haptics.() -> Unit)? = { press() },
    /**
     * Whether it can be pressed.
     *
     * Drawn dead rather than hidden, for the transport's reason (`PlayerDock`): a row that loses a
     * button when the state changes is a row whose other buttons move under the thumb.
     */
    enabled: Boolean = true,
    /** The top bar's row: shorter, with a smaller icon. Elsewhere the full-sized pill. */
    slim: Boolean = false,
    /** Queue's enlarged header can grow to keep full captions alongside its source. */
    wrapLabel: Boolean = false,
    /** Keep centered paragraphs within their measured node in a width-constrained window. */
    fillLabelWidth: Boolean = false,
    /**
     * For [HoldToConfirm] only: how far a hold has filled the pill, 0 to 1, drawn from the left
     * under the icon and label; and the gesture that replaces a plain press.
     */
    holdFill: () -> Float = { 0f },
    holdGesture: Modifier? = null,
    /** Drawn over the icon from its top left corner, taking no room of its own. */
    iconMark: (@Composable () -> Unit)? = null,
) {
    val haptics = rememberHaptics()
    val currentClick by rememberUpdatedState(onClick)
    val currentLongClick by rememberUpdatedState(onLongClick)
    // Held stable like the callbacks around it, and for the same reason (`docs/STATUS.md` C17): a
    // lambda rebuilt each recomposition restarts the gesture detector, and a hold in progress then
    // fires again and again.
    val currentHaptic by rememberUpdatedState(haptic)
    val click = remember { { currentHaptic?.invoke(haptics); currentClick() } }
    val hasLongClick = onLongClick != null
    // A long press with no answer feels like a press that missed — the reason `docs/BACKLOG.md` A8
    // put haptics on long presses in the first place.
    val longClick = remember { { haptics.gestureEnd(); currentLongClick?.invoke(); Unit } }

    // **`combinedClickable` on a plain Surface**, rather than the clickable Surface overload, which
    // takes an `onClick` and nothing else. The shape has to be clipped explicitly then, or the
    // ripple is a rectangle behind a rounded button.
    // True where the text is set large enough that a slim pill has run out of room.
    val tightened = LocalDensity.current.fontScale > 1.25f

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (enabled) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            // Mixed with the surface rather than made translucent, the same way the seek bar dims
            // its knob: a see-through container takes the colour of whatever is behind it.
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.38f)
                .compositeOver(MaterialTheme.colorScheme.surface)
        },
        contentColor = if (enabled) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        },
        modifier = modifier
            // A caller using weight still gets an equal grid, with a visible seam between buttons.
            .padding(horizontal = ACTION_SEAM)
            .defaultMinSize(minWidth = if (slim) SLIM_MIN_WIDTH else 48.dp)
            // **One height for every pill, whatever its name** (`docs/STATUS.md` C47), and it is
            // one number rather than anything that depends on the row around it. Two lines of
            // label forced on every pill push the words against the edges, and filling the row's
            // height turns the Random header into a window-tall banner, because that row is
            // offered the whole screen.
            .then(if (wrapLabel) Modifier.heightIn(min = pillHeight(slim)) else Modifier.height(pillHeight(slim)))
            .clip(MaterialTheme.shapes.medium)
            .then(holdGesture ?: Modifier.combinedClickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = label,
                onLongClickLabel = longClickLabel,
                onLongClick = if (hasLongClick) longClick else null,
                onClick = click,
            )),
    ) {
        val fillColour = MaterialTheme.colorScheme.error.copy(alpha = HOLD_FILL_ALPHA)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (wrapLabel) Arrangement.Top else Arrangement.Center,
            modifier = Modifier
                .drawBehind {
                    val fraction = holdFill()
                    if (fraction > 0f) drawRect(fillColour, size = size.copy(width = size.width * fraction))
                }
                .fillMaxHeight()
                // **The air goes before the word does.** A slim pill cannot grow past the bar it
                // lives in, so at the largest text sizes the choice is between padding and
                // legibility. Three device-independent pixels either side are still a gap; half a
                // letter missing is not a word.
                // The floating panel's four buttons cannot grow either, so their longest words get it too.
                .padding(horizontal = if (wrapLabel) 3.dp else if (fillLabelWidth) 1.dp else ACTION_HORIZONTAL_PADDING,
                    vertical = if (slim && tightened) 3.dp else 6.dp),
        ) {
            // The same quieter pair as the follow-track navigation button. Using the named
            // content colour with its container keeps contrast intact for dynamic colour schemes.
            Box {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = LocalContentColor.current,
                    modifier = if (slim) Modifier.size(SLIM_ICON) else Modifier,
                )
                iconMark?.let { mark ->
                    Box(Modifier.matchParentSize().wrapContentSize(Alignment.TopStart, unbounded = true)) { mark() }
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = LocalContentColor.current,
                textAlign = TextAlign.Center,
                // Fixed-height bars keep slim captions on one line. Queue's intrinsic-height
                // header explicitly opts into wrapping when accessibility text is enlarged.
                maxLines = if (wrapLabel) Int.MAX_VALUE else if (slim) 1 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.then(if (fillLabelWidth) Modifier.fillMaxWidth() else Modifier).padding(top = 2.dp),
            )
        }
    }
}

/**
 * An icon and its name inside a Material button, for the buttons that are not [LabelledAction]s --
 * a row of two choices, a dialog-less call to action (`docs/STATUS.md` C82). The icon is decorative
 * to a screen reader because the name beside it already says it; the sizes are Material's own for a
 * button with an icon.
 */
@Composable
fun RowScope.IconLabel(icon: ImageVector, label: String, iconAfter: Boolean = false) {
    // After the word for a way forward -- "Older >" -- so the arrow points where the press goes.
    if (iconAfter) {
        Text(label)
        Spacer(Modifier.width(8.dp))
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        return
    }
    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(8.dp))
    Text(label)
}
