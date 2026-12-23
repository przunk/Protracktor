// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.screenshot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import com.przunk.protracktor.AppTheme
import com.przunk.protracktor.player.*
import com.przunk.protracktor.ui.LocalJustLearned
import com.przunk.protracktor.ui.PlayerDock
import com.przunk.protracktor.ui.theme.ProtracktorTheme
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** C156: a dock's title and the line under it, moment by moment after a file is opened; the first is just before. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "pl-w360dp-h800dp-xhdpi")
class LineUnderTitleScreensTest {
    private class Host : ExternalResource() {
        lateinit var controller: ActivityController<ComponentActivity>
        override fun before() { controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible() }
        override fun after() { controller.close() }
    }
    private val host = Host()
    // Its clock says what moment it is. The looper's runs on by itself to an animation's end.
    @get:Rule val compose: ComposeContentTestRule = AndroidComposeTestRule(host) { host.controller.get() }

    private val file = TrackRef("song", "elysium.mod", fileName = "elysium.mod", author = "Jester")
    private fun state(track: TrackRef) = PlayerUiState(queue = PlayQueue(listOf(track)).startAt(0), playing = true, durationSeconds = 200.0)

    private fun frame(ms: Long) {
        shadowOf(Looper.getMainLooper()).idle()
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(ms)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun film(name: String, theme: AppTheme, small: Boolean, before: PlayerUiState) {
        val state = mutableStateOf(before)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ProtracktorTheme(theme, dynamicColour = false) {
                CompositionLocalProvider(LocalJustLearned provides state.value.justLearned) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        PlayerDock(state.value, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, insetBottom = false, collapsed = small)
                    }
                }
            }
        }
        frame(400)
        val text = if (small) Rect(16, 40, 376, 130) else Rect(24, 122, 384, 212)
        val moments = listOf(0, 48, 96, 144, 192, 240, 320, 416, 640, 1_104)
        val film = Bitmap.createBitmap(720, 180 * moments.size, Bitmap.Config.ARGB_8888)
        moments.forEachIndexed { i, at ->
            if (i == 1) state.value = state(file).withLearnedTrack(file.copy(title = "Elysium (remix)"))
                .copy(metadata = mapOf("title" to "Elysium (remix)", "year" to "1992"), justLearned = JustLearned("song"))
            if (i > 0) frame((at - moments[i - 1]).toLong())
            val window = Bitmap.createBitmap(720, 1600, Bitmap.Config.ARGB_8888)
            host.controller.get().window.decorView.draw(Canvas(window))
            Canvas(film).drawBitmap(window, text, Rect(0, i * 180, 720, (i + 1) * 180), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        film.saveAs("line-under-title-$name")
    }

    @Test fun `the full dock`() = film("full-dark", AppTheme.DARK, small = false, before = state(file))
    @Test fun `the small dock`() = film("small-light", AppTheme.LIGHT, small = true, before = state(file))
    @Test fun `an author who was not known`() = film("small-dark-new-author", AppTheme.DARK, small = true, before = state(file.copy(author = "")))
    @Test fun `after a long loading`() = film("small-dark-after-loading", AppTheme.DARK, small = true,
        before = state(file).copy(playing = false, loadingTrack = true, loadingSlow = true))
}
