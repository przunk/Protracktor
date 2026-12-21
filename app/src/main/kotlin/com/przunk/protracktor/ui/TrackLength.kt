// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.przunk.protracktor.R

/**
 * A tune's length at the right of its row (B77): how long the tune the file starts at lasts.
 *
 * **Nothing where nothing knows it.** Not dashes, which would mark most of a catalogue as broken, and
 * not the length Settings stops an endless tune at, which is a rule of the player, not a fact about
 * the tune. Figures of one width, so a column of lengths lines up. In the colour the row gives its
 * trailing content, so the playing row's own pair holds here too (B76).
 */
@Composable
internal fun TrackLength(lengthMs: Long, modifier: Modifier = Modifier) {
    if (lengthMs <= 0) return
    val text = formatTime(lengthMs / 1000.0)
    val spoken = stringResource(R.string.a11y_track_length, text)
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        maxLines = 1,
        modifier = modifier.testTag("track-length").semantics { contentDescription = spoken },
    )
}
