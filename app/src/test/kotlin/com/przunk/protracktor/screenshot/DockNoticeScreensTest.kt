// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.AppTheme
import com.przunk.protracktor.R
import com.przunk.protracktor.player.*
import com.przunk.protracktor.ui.DockNotice
import com.przunk.protracktor.ui.PlayerDock
import com.przunk.protracktor.ui.theme.ProtracktorTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** B79: both docks with a tune, a short notice, Undo, a long failure, and Random's own button. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "pl-w360dp-h800dp-xhdpi")
class DockNoticeScreensTest {
    private val tune = TrackRef("song", "Space Debris", fileName = "space.mod", author = "Captain")
    private val state = PlayerUiState(queue = PlayQueue(listOf(tune, tune.copy(id = "two"))).startAt(0), playing = true,
        durationSeconds = 200.0, positionSeconds = 20.0, metadata = mapOf("title" to "Space Debris"))

    private fun picture(name: String, theme: AppTheme, small: Boolean, scale: Float = 1f, last: Boolean = false) {
        val said = RuntimeEnvironment.getApplication()
        val notices = listOf(null,
            Message(said.getString(R.string.notice_queued_track, "Elysium")),
            Message(said.getString(R.string.notice_removed_one, "Beyond the Horizon (Extended Remix)"), PlaybackController.UNDO),
            Message(said.getString(R.string.notice_track_unreadable, "Night Train"), failure = true),
            Message(said.getString(R.string.notice_amp_unavailable), failure = true),
            Message(said.getString(R.string.notice_random_all_heard), said.getString(R.string.random_play_heard_anyway)))
            .let { if (last) it.takeLast(3) else it }
        render(720, if (small) 1100 else 1600, atMillis = 400) {
            ProtracktorTheme(theme, dynamicColour = false) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), Arrangement.spacedBy(12.dp)) {
                        notices.forEach { message ->
                            PlayerDock(state, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, insetBottom = false,
                                collapsed = small, notice = message?.let { DockNotice(it, onAct = {}) })
                        }
                    }
                }
            }
        }.saveAs("dock-notice-$name")
    }

    @Test fun docks() {
        picture("full-dark", AppTheme.DARK, small = false)
        picture("full-light", AppTheme.LIGHT, small = false)
        picture("full-dark-rest", AppTheme.DARK, small = false, last = true)
        picture("small-dark", AppTheme.DARK, small = true)
        picture("small-light", AppTheme.LIGHT, small = true)
        picture("full-dark-large", AppTheme.DARK, small = false, scale = 1.3f)
        picture("small-dark-large", AppTheme.DARK, small = true, scale = 1.3f)
    }
}
