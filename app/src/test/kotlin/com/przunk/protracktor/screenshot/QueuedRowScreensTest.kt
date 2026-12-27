// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.screenshot

import android.app.Application
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Surface
import com.przunk.protracktor.player.*
import com.przunk.protracktor.AppTheme
import com.przunk.protracktor.ui.PlaylistScreen
import com.przunk.protracktor.ui.theme.ProtracktorTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** B82 to look at: a playlist while a tune queued from it plays. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], application = Application::class, qualifiers = "pl-w360dp-h800dp-xhdpi")
class QueuedRowScreensTest {
    private val rows = listOf("Elysium" to "Jester", "Stardust Memories" to "Jester", "Klisje paa klisje" to "Walkman", "Space Debris" to "Captain", "Enigma" to "Phenomena")
        .mapIndexed { i, (title, author) -> TrackRef("https://files.test/$i.mod", title, fileName = "$i.mod", author = author, lengthMs = 154_000L + i * 21_000) }

    private fun picture(dark: Boolean) {
        val queue = PlayQueue(rows).startAt(1)
        val context = ActiveQueue(QueueSource.Playlist(1), queue)
        val waiting = PlaybackSchedule().enqueue(rows[3], list = QueueSource.Playlist(1))
        val state = PlayerUiState(queue = queue, playback = context, activePlaylistId = 1, restored = true,
            schedule = waiting.playRequest(waiting.pending.single().id, context)!!.schedule)
        render(720, 1000, atMillis = 500) {
            ProtracktorTheme(if (dark) AppTheme.DARK else AppTheme.LIGHT, false) {
                Surface {
                    PlaylistScreen(state = state, listState = rememberLazyListState(), onPlayAt = {}, onRemoveAt = {},
                        onMove = { _, _ -> }, onShowNeighbours = {}, onShareFile = {}, onShareAudio = {}, onShareLink = {},
                        onSendToWeb = {}, onBrowse = {}, onPickDownloads = {}, canBrowse = true, stateKnown = true,
                        contentPadding = PaddingValues())
                }
            }
        }.saveAs("queued-row-pl-${if (dark) "dark" else "light"}")
    }

    @Test fun dark() = picture(true)
    @Test fun light() = picture(false)
}
