// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.przunk.protracktor.R

/**
 * The colours of the row that plays, in every list (B76): its background **and** what is written on it.
 *
 * Only the background used to change. The description kept the colour meant for an ordinary row, which
 * with my phone's wallpaper colours gave 4.13:1, under the 4.5:1 small text needs. `onSecondaryContainer`
 * is the colour each palette makes for this background.
 */
@Composable
internal fun playingRowColours(): ListItemColors {
    val scheme = MaterialTheme.colorScheme
    return ListItemDefaults.colors(
        containerColor = scheme.secondaryContainer,
        headlineColor = scheme.onSecondaryContainer,
        supportingColor = scheme.onSecondaryContainer,
        leadingIconColor = scheme.onSecondaryContainer,
        trailingIconColor = scheme.onSecondaryContainer,
    )
}

/** On the row a tune from the queue was put there from (B82): it plays, and the list does not go on from it. */
@Composable
internal fun PlayingFromQueueIcon() = Icon(PlayerIcons.QueueAdd, stringResource(R.string.a11y_playing_from_queue),
    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
