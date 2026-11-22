// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** How dark what is set aside gets: the playlist search's, and a hint's (B50). */
internal const val DIM_ALPHA = 0.42f

/**
 * Everything dimmed except [keep], in root coordinates -- **drawing only**, never taking a press.
 * One way to set the rest of the screen aside: the playlist search uses it around its field and
 * results, a hint (B50) around itself and the control it is about.
 */
@Composable
internal fun DimmedExcept(alpha: Float, keep: List<Rect>, modifier: Modifier = Modifier) {
    if (alpha <= 0f) return
    Canvas(modifier.fillMaxSize()) {
        withTransform({ keep.forEach { clipRect(it.left, it.top, it.right, it.bottom, ClipOp.Difference) } }) {
            drawRect(Color.Black.copy(alpha = alpha))
        }
    }
}

/**
 * **The first press on what is dimmed does [onPress] and nothing else**, as the playlist search's
 * dimmed chrome does: four bands around [keep] (root coordinates), so what is kept stays live and a
 * press beside it cannot reach a control the person could hardly see.
 */
@Composable
internal fun ShieldOutside(keep: Rect, onPress: () -> Unit, modifier: Modifier = Modifier) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    Box(modifier.fillMaxSize().onSizeChanged { size = it }) {
        if (size == IntSize.Zero) return@Box
        val w = size.width.toFloat(); val h = size.height.toFloat()
        val bands = listOf(
            Rect(0f, 0f, w, keep.top.coerceIn(0f, h)),
            Rect(0f, keep.bottom.coerceIn(0f, h), w, h),
            Rect(0f, keep.top.coerceIn(0f, h), keep.left.coerceIn(0f, w), keep.bottom.coerceIn(0f, h)),
            Rect(keep.right.coerceIn(0f, w), keep.top.coerceIn(0f, h), w, keep.bottom.coerceIn(0f, h)),
        ).filter { it.width > 0f && it.height > 0f }
        bands.forEach { band ->
            Box(
                Modifier
                    .offset { IntOffset(band.left.toInt(), band.top.toInt()) }
                    .size(with(density) { band.width.toDp() }, with(density) { band.height.toDp() })
                    .testTag("dim-shield")
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onPress)
                    .clearAndSetSemantics { },
            )
        }
    }
}
