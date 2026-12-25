// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.przunk.protracktor.engine.DescribeBlock
import com.przunk.protracktor.R
import com.przunk.protracktor.player.NowPlayingText
import com.przunk.protracktor.player.PlayerUiState

/**
 * What the main screen shows: **the file, not a visualiser** (R4).
 *
 * Format, tracker, author, channels, patterns, instruments, samples, subsongs — and the module
 * message, which is where the scene put its greetings and is half the reason anyone keeps these
 * files. A visualiser returns later as something the user switches on (`docs/WISHLIST.md`).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun NowPlaying(
    state: PlayerUiState,
    onSeek: (Double) -> Unit,
    onShowInPlaylist: (() -> Unit)?,
    onShowNeighbours: (() -> Unit)?,
    onShareFile: (() -> Unit)?,
    onShareAudio: (() -> Unit)?,
    onShareLink: (() -> Unit)?,
    onUseForAlarms: (() -> Unit)? = null,
    onSendToWeb: (() -> Unit)? = null,
    onAddToOtherPlaylist: (() -> Unit)? = null,
    onSelectSubsong: (Int) -> Unit = {},
    onToggleAllSubsongs: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val track = state.currentShown
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val title = track?.displayTitle ?: stringResource(R.string.dock_idle_title)
        val morph = rememberTitleMorph(track?.id, title)
        MorphingTitle(title, morph, Modifier.fillMaxWidth(), Modifier.fillMaxWidth(), MaterialTheme.typography.headlineSmall,
            maxLines = Int.MAX_VALUE)
        // Who, on what and when, before anything about the file (B76).
        val about = NowPlayingText.about(state)
        val aboutChange = rememberLineChange(track?.id, about)
        if (about.isNotBlank()) LineUnderTitle(about, aboutChange,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = Int.MAX_VALUE,
            textModifier = Modifier.testTag("now-playing-about"))

        SeekBar(
            positionSeconds = state.positionSeconds,
            durationSeconds = state.bar.seconds,
            enabled = state.seekable && track != null,
            onSeek = onSeek,
            label = stringResource(R.string.a11y_seek),
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            ElapsedTime(state)
            Spacer(modifier = Modifier.weight(1f))
            BarTotal(state)
        }

        // Under the seek bar and above the actions: it is about what is playing, so it belongs
        // with the transport rather than with the things you can do to the file.
        SubsongStrip(
            count = state.subsongCount,
            current = state.subsong,
            playAll = state.playAllSubsongs,
            onSelect = onSelectSubsong,
            onTogglePlayAll = onToggleAllSubsongs,
            // So the strip knows a *different file* is playing rather than inferring it from the
            // count, which two unrelated files can easily share.
            trackKey = track?.id,
        )

        // One row of icons with their names underneath, rather than a stack of full-width text
        // buttons that grew by two in a single day (`docs/BACKLOG.md` A17). Each is absent rather
        // than disabled when it has nowhere to go -- a local file has no catalogue folder and no
        // address anyone else could open.
        // Equal columns sharing the width that is there, rather than a fixed cell size: five fixed
        // cells do not fit a phone, and the ones that wrapped read as missing rather than as a
        // second row. `weight` makes them a grid however many there are -- and the number does
        // vary, deliberately. "Show in playlist" is absent while what plays is not in the playlist,
        // and a local file has neither an author folder nor an address anyone else could open.
        // **One row of small actions, scrolling when they do not fit** (2026-11-14): two rows of
        // full-size buttons took about 156 dp of a sheet that is read for its metadata. Short labels
        // under the icons, their full names said to TalkBack. Each is absent rather than disabled
        // when it has nowhere to go -- a local file has no catalogue folder and no address anyone
        // else could open, and "In playlist" goes while what plays is not in the playlist.
        val shares = ShareActions(file = onShareFile, audio = onShareAudio, link = onShareLink, protracktor = onSendToWeb)
        var shareMenuOpen by rememberSaveable { mutableStateOf(false) }
        fun simple(icon: androidx.compose.ui.graphics.vector.ImageVector, short: String, full: String, action: () -> Unit) =
            RowAction(short, full) { label, said, m ->
                LabelledAction(icon, label, action, m.semantics { contentDescription = said }, slim = true)
            }
        val actions = listOfNotNull(
            onShowInPlaylist?.let { simple(PlayerIcons.Locate, stringResource(R.string.np_short_show_in_playlist),
                stringResource(R.string.action_show_in_playlist), it) },
            onShowNeighbours?.let { simple(PlayerIcons.Folder, stringResource(R.string.np_short_author),
                stringResource(R.string.action_show_neighbours), it) },
            onAddToOtherPlaylist?.let { simple(PlayerIcons.PlaylistAdd, stringResource(R.string.np_short_add),
                stringResource(R.string.action_add_to_playlist), it) },
            onUseForAlarms?.let { simple(PlayerIcons.Alarm, stringResource(R.string.np_short_alarm),
                stringResource(R.string.alarm_use_music), it) },
            // **One Share, with the ways to share behind it** (2026-09-24): the same four ways a
            // row's menu has, drawn by the same `ShareMenuItems`.
            if (!shares.any) null else stringResource(R.string.action_share).let { share ->
                RowAction(share, share) { label, _, m ->
                    Box(m) {
                        LabelledAction(PlayerIcons.Share, label, { shareMenuOpen = true }, Modifier.fillMaxWidth(), slim = true)
                        DropdownMenu(expanded = shareMenuOpen, onDismissRequest = { shareMenuOpen = false }) {
                            ShareMenuItems(shares, onBack = null, onDone = { shareMenuOpen = false })
                        }
                    }
                }
            },
        )
        ScrollingActionRow(actions, Modifier.padding(top = 8.dp))

        val message = state.metadata["message"].orEmpty()
        // The file and where it came from first, which the title no longer shows once a tune's real
        // name has been read out of it. The year and the author are said under the title; the
        // artist is here only when the file names somebody else.
        val rows = listOfNotNull(
            track?.let { R.string.field_file to
                listOf(it.subtitle, it.fileNameOrTitle).filter(String::isNotBlank).joinToString("/") }
        ) + FIELDS.mapNotNull { (key, label) ->
            state.metadata[key]?.takeIf { it.isNotBlank() && it != "0" }
                ?.takeUnless { key == "artist" && it.trim().equals(track?.displayAuthor?.trim(), ignoreCase = true) }
                ?.let { label to it }
        }

        if (rows.isNotEmpty()) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            rows.forEach { (label, value) ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(label),
                        modifier = Modifier.width(120.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(text = value, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (message.isNotBlank()) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text(
                text = stringResource(R.string.field_message),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Monospaced on purpose: these messages were written to a fixed-width tracker display
            // and their alignment is part of what they say.
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            )
        }

        // Where the scene wrote when the format had nowhere else -- a MOD's sample names are its only
        // text (`docs/PLAN_INSTRUMENT_NAMES.md`). Folded, and only where there is something to read;
        // one list where the two say the same.
        val instruments = DescribeBlock.names(state.metadata["instrument_names"])
        val samples = DescribeBlock.names(state.metadata["sample_names"])
        if (instruments.isNotEmpty()) {
            NameList(stringResource(R.string.field_instrument_names), instruments, track?.id)
        }
        if (samples.isNotEmpty() && samples != instruments) {
            NameList(stringResource(R.string.field_sample_names), samples, track?.id)
        }
    }
}

/**
 * One list of names, folded until tapped: numbered as a tracker numbers them, monospaced, never
 * wrapped -- a line too wide scrolls sideways in its own box, so the text an author laid out keeps
 * its shape. Folded again for the next tune, which is what keying it by the track does.
 */
@Composable
private fun NameList(label: String, names: List<String>, trackKey: String?) {
    var open by rememberSaveable(trackKey, label) { mutableStateOf(false) }
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { open = !open }
            .padding(vertical = 4.dp),
    ) {
        Icon(
            imageVector = PlayerIcons.Expand,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.rotate(if (open) 0f else 180f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "$label (${names.size})",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (open) {
        val digits = names.size.toString().length.coerceAtLeast(2)
        Text(
            text = names.mapIndexed { i, name -> "${(i + 1).toString().padStart(digits, '0')} $name" }
                .joinToString("\n"),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            softWrap = false,
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        )
    }
}

private val FIELDS = listOf(
    "format" to R.string.field_format,
    "tracker" to R.string.field_tracker,
    "artist" to R.string.field_artist,
    // Filled by the songdb lookup where the file itself is silent, which for a plain `.mod` is
    // always: the format has nowhere to record either.
    "album" to R.string.field_album,
    "publisher" to R.string.field_publisher,
    "composer" to R.string.field_composer,
    "hardware" to R.string.field_hardware,
    "channels" to R.string.field_channels,
    "patterns" to R.string.field_patterns,
    "instruments" to R.string.field_instruments,
    "samples" to R.string.field_samples,
    "subsongs" to R.string.field_subsongs,
)
