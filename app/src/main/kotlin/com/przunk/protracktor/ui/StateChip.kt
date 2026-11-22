// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/**
 * A filter chip whose choice is **not told by its fill alone** (RV-B037, chosen 2026-11-22 from the
 * mock-ups in `dist/evidence/rv-b037-mockups/`): a chosen chip carries the accent outline, 2 dp
 * against the thin grey one of a chip not chosen -- a difference of shape, not only of colour -- as
 * the search scope tiles do. **No check** (decided 2026-11-23 on the phone): appearing, it widened
 * the chip and pushed its neighbours along. One chip for every list of choices -- search's
 * catalogues and platforms, Random's scope -- so they read alike; TalkBack hears "selected".
 */
@Composable
internal fun StateChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    enabled: Boolean = true,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        enabled = enabled,
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            selectedBorderColor = MaterialTheme.colorScheme.primary,
            selectedBorderWidth = 2.dp,
        ),
    )
}
