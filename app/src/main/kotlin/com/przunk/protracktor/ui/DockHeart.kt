// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.przunk.protracktor.R
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/**
 * **The dock's heart** (B78), the same on both forms of the dock: it adds the tune playing now, and is
 * there only while that tune is not on the playlist. Pressed, it bursts into a tick and is gone. A tune
 * added any other way takes the heart away without the show, which belongs to the press.
 */
@Composable
internal fun DockHeart(offered: Boolean, tuneId: String?, animatorScale: Float, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    key(tuneId) {
        var pressed by remember { mutableStateOf(false) }
        if (offered) {
            IconButton(onClick = { pressed = true; onAdd() }, modifier = modifier.testTag("dock-keep")) {
                Icon(ImageVector.vectorResource(R.drawable.ic_playlist_heart_plus), stringResource(R.string.a11y_keep_track))
            }
        } else if (pressed) {
            val progress = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                // With the phone's animations off: the tick alone, standing for as long.
                if (animatorScale > 0f) progress.animateTo(1f, tween(HEART_BURST_MILLIS, easing = LinearEasing))
                else delay(HEART_BURST_MILLIS.toLong())
                pressed = false
            }
            HeartBurst({ if (animatorScale > 0f) progress.value else HEART_BURST_TICK }, modifier)
        }
    }
}

internal const val HEART_BURST_MILLIS = 1_500

/** Where in the burst the tick stands complete and alone. */
internal const val HEART_BURST_TICK = .8f

/** One moment of the burst, 0 to 1: the heart draws in, swells and cracks, lines fly out, a tick stays. */
@Composable
internal fun HeartBurst(progress: () -> Float, modifier: Modifier = Modifier) {
    val colour = MaterialTheme.colorScheme.primary
    val said = stringResource(R.string.floating_added)
    Canvas(modifier.testTag("dock-heart-burst").clearAndSetSemantics { contentDescription = said }) {
        val at = progress()
        // Drawn in the icons' own 24 units, around the middle of the button.
        val unit = 1.dp.toPx()
        translate(size.width / 2 - 12 * unit, size.height / 2 - 12 * unit) {
            scale(unit, unit, Offset.Zero) { burst(at, colour) }
        }
    }
}

private fun part(at: Float, from: Float, to: Float) = FastOutSlowInEasing.transform(((at - from) / (to - from)).coerceIn(0f, 1f))

private fun DrawScope.burst(at: Float, colour: Color) {
    val middle = Offset(12f, 12f)
    val open = part(at, .28f, .5f)
    if (open < 1f) {
        val size = 1f - .2f * part(at, 0f, .12f) + .45f * part(at, .12f, .28f)
        scale(size, size, middle) {
            for (side in listOf(-1f, 1f)) translate(side * 6f * open, 3f * open) {
                rotate(side * 24f * open, Offset(12f, 21f)) {
                    // Whole until it cracks: two clipped halves would show a seam between them.
                    if (open == 0f) { if (side > 0) drawPath(HEART, colour) }
                    else clipPath(CRACK, if (side < 0) ClipOp.Intersect else ClipOp.Difference) { drawPath(HEART, colour, 1f - open) }
                }
            }
        }
    }
    val fly = part(at, .26f, .62f)
    if (fly > 0f && fly < 1f) for (line in 0 until 10) {
        val angle = Math.PI * 2 * (line + .5) / 10
        val along = Offset(cos(angle).toFloat(), sin(angle).toFloat())
        // From just outside the heart, whose colour they share.
        val far = 16.5f + 5f * fly
        drawLine(colour, middle + along * (far - 3.5f * (1f - fly)), middle + along * far,
            strokeWidth = 2f * (1f - .5f * fly), cap = StrokeCap.Round, alpha = 1f - fly * fly)
    }
    val tick = part(at, .38f, .6f)
    if (tick > 0f) {
        val drawn = Path()
        PathMeasure().run { setPath(TICK, false); getSegment(0f, length * tick, drawn, true) }
        drawPath(drawn, colour, 1f - part(at, .88f, 1f), Stroke(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** The app's own filled heart, as `ic_playlist_heart_filled` draws it. */
private val HEART: Path by lazy {
    PathParser().parsePathString("M12,21L3.7,12.7C-1.7,7.3 6.7,-1.1 12,5C17.3,-1.1 25.7,7.3 20.3,12.7Z").toPath()
}

/** Everything left of the crack. */
private val CRACK: Path by lazy {
    PathParser().parsePathString("M-12,-12L12,-12L12,5L9.8,8.5L13.8,12L10.4,15.5L12,21L12,36L-12,36Z").toPath()
}

private val TICK: Path by lazy { PathParser().parsePathString("M4.5,12.6L9.7,17.8L19.8,7.2").toPath() }
