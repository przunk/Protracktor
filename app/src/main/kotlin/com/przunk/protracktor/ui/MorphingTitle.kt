// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.przunk.protracktor.player.JustLearned
import com.przunk.protracktor.player.LineChange
import com.przunk.protracktor.player.TitleMorph

/** The tune whose title was learned a moment ago, for every place that lists it. */
internal val LocalJustLearned = compositionLocalOf<JustLearned?> { null }

/** One change of a file name into a title. */
@Stable
internal class RunningMorph(val from: String, val to: String, start: Float = 0f) {
    private val time = Animatable(start)
    /** 0 to 1. The phone's own animation setting shortens it, or with none makes it 1 at once. */
    val progress: Float get() = time.value
    suspend fun run() { time.animateTo(1f, tween(TitleMorph.DURATION_MILLIS, easing = LinearEasing)) }
}

private class Remembered(var title: String? = null)

/**
 * The morph of [tune]'s [title], if it has just been learned while on this very spot of the screen;
 * null for a tune that comes with its title, for another tune, and for a list being opened.
 */
@Composable
internal fun rememberTitleMorph(tune: String?, title: String): RunningMorph? {
    val learned = LocalJustLearned.current
    val last = remember(tune) { Remembered() }
    val morph = remember(tune, title) {
        val before = last.title
        last.title = title
        if (before.isNullOrBlank() || before == title || learned?.covers(tune, System.currentTimeMillis()) != true) null
        else RunningMorph(before, title)
    }
    LaunchedEffect(morph) { morph?.run() }
    return morph
}

/**
 * [title], or for a second the signs it comes out of (B80).
 *
 * The real title is laid out from the first moment and is what a screen reader has; the signs are only
 * drawn in its place, so nothing around them moves.
 */
@Composable
internal fun MorphingTitle(
    title: String,
    morph: RunningMorph?,
    modifier: Modifier = Modifier,
    textModifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    maxLines: Int = 1,
) {
    val running = morph != null && morph.progress < 1f
    Box(modifier) {
        Text(title, style = style, fontWeight = fontWeight, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
            modifier = textModifier.drawWithContent { if (!running) drawContent() })
        if (morph != null && running) {
            val signs = MaterialTheme.colorScheme.primary
            val letters = LocalContentColor.current
            val progress = morph.progress
            val frame = TitleMorph.frame(morph.from, morph.to, progress)
            Text(
                buildAnnotatedString {
                    append(frame.text)
                    for (i in frame.settled until frame.text.length) {
                        if (!TitleMorph.unbroken(morph.from, i, progress)) addStyle(SpanStyle(signs), i, i + 1)
                    }
                    // A letter just settled cools from the signs' colour to the title's own.
                    for (i in 0 until frame.settled) {
                        val rest = TitleMorph.rest(morph.to, i, progress)
                        if (rest < 1f) addStyle(SpanStyle(lerp(signs, letters, rest)), i, i + 1)
                    }
                },
                style = style, fontWeight = fontWeight, maxLines = maxLines, overflow = TextOverflow.Clip,
                // The signs may be wider than the title they stand for; wrapped, its last word would vanish.
                softWrap = maxLines > 1,
                modifier = Modifier.matchParentSize().clearAndSetSemantics { testTag = "title-morph" },
            )
        }
    }
}

/** One change of the line under a title. [shown] is how far the old line had come in itself when it had to go. */
@Stable
internal class RunningLine(val from: String, val to: String, private val shown: Float = 1f) {
    private val time = Animatable(0f)
    val stays = LineChange.stays(from, to)
    /** How much of what is new, and of what goes, can be seen, 0 to 1. */
    val coming: Float get() = LineChange.coming(time.value)
    val leaving: Float get() = shown * LineChange.leaving(time.value)
    suspend fun run() { time.animateTo(1f, tween(LineChange.DURATION_MILLIS, easing = LinearEasing)) }
}

private class LastLine(var text: String? = null, var change: RunningLine? = null)

/**
 * The change of the [line] under [tune]'s title, if it has changed on this very spot of the screen; null
 * for another tune and for the first line shown. A list [animates] only the row just learned: opened, it
 * gets all its better lines at once, and would shimmer from top to bottom.
 */
@Composable
internal fun rememberLineChange(tune: String?, line: String, animates: Boolean = true): RunningLine? {
    val last = remember(tune) { LastLine() }
    val change = remember(tune, line) {
        val before = last.text
        val shown = Snapshot.withoutReadObservation { last.change?.coming } ?: 1f
        last.text = line
        (if (before == null || !animates) null else RunningLine(before, line, shown)).also { last.change = it }
    }
    LaunchedEffect(change) { change?.run() }
    return change
}

/**
 * The line under a title: who, on what and when. What was already there stays put, and only what is new
 * comes in (C156).
 *
 * As with the title, the real line is laid out from the first moment and is what a screen reader has;
 * what goes is only drawn over its place.
 */
@Composable
internal fun LineUnderTitle(
    line: String,
    change: RunningLine?,
    modifier: Modifier = Modifier,
    textModifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
) {
    val ink = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }
    fun faded(text: String, from: Int, until: Int, alpha: Float) = buildAnnotatedString {
        append(text)
        if (from < until) addStyle(SpanStyle(ink.copy(alpha = ink.alpha * alpha)), from, until)
    }
    Box(modifier) {
        val running = change?.takeIf { it.coming < 1f }
        Text(if (running == null) AnnotatedString(line) else faded(line, running.stays, line.length, running.coming),
            style = style, color = color, maxLines = maxLines, overflow = overflow, modifier = textModifier)
        if (running != null && running.stays < running.from.length && running.leaving > 0f) {
            // Only what goes is seen of it: the rest of it stands in the line below.
            Box(Modifier.matchParentSize().graphicsLayer { alpha = running.leaving }) {
                Text(faded(running.from, 0, running.stays, 0f), style = style, color = color, maxLines = maxLines, overflow = overflow,
                    modifier = Modifier.clearAndSetSemantics { testTag = "line-leaving" })
            }
        }
    }
}
