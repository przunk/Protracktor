// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.przunk.protracktor.R

/**
 * A hint shown once, beside the control it is about (B50, decided 2026-11-21: `docs/TUTORIAL_ANALYSIS.md`
 * §4). Gestures are what nothing on screen shows, and a hint at the moment they apply teaches them
 * where a tour read once on the first day does not. Adding one is an entry here and a string.
 */
enum class Hint(val key: String) {
    /** The dock's swipes and its tap. */
    DOCK("dock"),
}

/**
 * **The one record of which hints were seen**, so every hint is shown, dismissed and shown again the
 * same way. Kept in preferences, not in the music database; held as state so a dismissal redraws.
 */
class Hints internal constructor(
    private val read: () -> Set<String>,
    private val write: (Set<String>) -> Unit,
) {
    private val seen = mutableStateOf(read())

    fun unseen(hint: Hint): Boolean = hint.key !in seen.value

    /** Dismissed, by its own button or by doing what it describes; never shown again. */
    fun markSeen(hint: Hint) {
        if (!unseen(hint)) return
        seen.value = seen.value + hint.key
        write(seen.value)
    }

    /** Settings' Show tips again. */
    fun showAgain() {
        seen.value = emptySet()
        write(emptySet())
    }

    companion object {
        fun of(context: Context): Hints = Hints(
            read = { com.przunk.protracktor.Appearance.hintsSeen(context) },
            write = { com.przunk.protracktor.Appearance.selectHintsSeen(context, it) },
        )
    }
}

/**
 * How a hint looks: its text and a way to put it away, an icon with its name like every action.
 * Announced politely when it appears, so TalkBack users meet it as sighted users do.
 */
@Composable
fun HintCard(text: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Icon(PlayerIcons.Info, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            LabelledAction(PlayerIcons.Check, stringResource(R.string.hint_got_it), onDismiss, slim = true)
        }
    }
}
