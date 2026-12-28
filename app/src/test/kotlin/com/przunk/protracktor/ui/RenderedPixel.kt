// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.view.View
import androidx.compose.ui.geometry.Offset
import org.robolectric.util.ReflectionHelpers

/**
 * Lazy-item layers need a hardware draw; a software Canvas silently omits their RenderNodes.
 *
 * **On a loaded computer that draw sometimes gives an empty picture** (C139): every pixel transparent, which
 * a window with a background never is, and right again when taken once more. So an empty one is taken again
 * rather than read as what the screen showed, and one that stays empty is an error of its own.
 */
internal fun View.renderedPixel(point: Offset): Int {
    repeat(PICTURES) {
        val (corner, pixel) = picture(point)
        if (Color.alpha(corner) != 0) return pixel
    }
    throw AssertionError("The window was drawn empty $PICTURES times: the picture failed, not the screen")
}

private const val PICTURES = 5

/** The window's first pixel, which its background always fills, and the one at [point]. */
private fun View.picture(point: Offset): Pair<Int, Int> {
    val node = RenderNode("row-regression-test")
    node.setPosition(0, 0, width, height)
    draw(node.beginRecording())
    node.endRecording()
    val rendered = ReflectionHelpers.callStaticMethod<Bitmap>(HardwareRenderer::class.java, "createHardwareBitmap",
        ReflectionHelpers.ClassParameter.from(RenderNode::class.java, node),
        ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType!!, width),
        ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType!!, height))
    val bitmap = rendered.copy(Bitmap.Config.ARGB_8888, false)
    rendered.recycle()
    return try {
        bitmap.getPixel(0, 0) to bitmap.getPixel(point.x.toInt(), point.y.toInt())
    } finally { bitmap.recycle(); node.discardDisplayList() }
}
