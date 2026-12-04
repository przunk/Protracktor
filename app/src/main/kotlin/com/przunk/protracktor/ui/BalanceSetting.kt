// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.przunk.protracktor.R
import com.przunk.protracktor.player.Balance

/**
 * **Left and right volume** under the stereo mix (B72, 2026-12-05). Heard while dragging, because the
 * point is to find the place where both sides sound even from where one sits; stored as it moves.
 * Centre puts it back in one press.
 */
@Composable
internal fun BalanceSetting(balance: Int, onChange: (Int) -> Unit) {
    var dragging by remember(balance) { mutableIntStateOf(balance) }
    val said = balanceText(dragging)
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_balance)) },
        supportingContent = {
            Column {
                Text(stringResource(R.string.settings_balance_detail), style = MaterialTheme.typography.bodySmall)
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(said, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    LabelledAction(PlayerIcons.StereoOriginal, stringResource(R.string.settings_balance_centre),
                        onClick = { dragging = Balance.CENTRE; onChange(Balance.CENTRE) },
                        enabled = dragging != Balance.CENTRE, slim = true,
                        modifier = Modifier.testTag("balance-centre"))
                }
                Slider(
                    value = dragging.toFloat(),
                    onValueChange = {
                        val next = Balance.of(Math.round(it))
                        if (next != dragging) { dragging = next; onChange(next) }
                    },
                    valueRange = Balance.RANGE.first.toFloat()..Balance.RANGE.last.toFloat(),
                    // A notch per step; `steps` counts the ones between the ends.
                    steps = (Balance.RANGE.last - Balance.RANGE.first) / Balance.STEP - 1,
                    modifier = Modifier.testTag("balance-slider").semantics { stateDescription = said },
                )
            }
        },
    )
}

@Composable
private fun balanceText(balance: Int): String = when {
    balance > 0 -> stringResource(R.string.settings_balance_right, balance)
    balance < 0 -> stringResource(R.string.settings_balance_left, -balance)
    else -> stringResource(R.string.settings_balance_centre)
}
