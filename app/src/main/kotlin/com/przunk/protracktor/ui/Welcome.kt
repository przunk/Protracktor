// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.dp
import com.przunk.protracktor.R
import com.przunk.protracktor.data.CatalogueSummary
import com.przunk.protracktor.data.GrantedFolder
import com.przunk.protracktor.data.SavedPlaylist

/**
 * **When the welcome screen shows** (B50, decided 2026-11-21: `docs/TUTORIAL_ANALYSIS.md` §7): on a
 * plain first launch of a fresh install, and nowhere else. One rule, kept out of the screen so it can
 * be tested on its own.
 */
internal object WelcomeRule {
    enum class Decision {
        /** Not known yet what this phone holds: decide later. */
        WAIT,
        /** A first launch: show it. */
        SHOW,
        /** Not a first launch -- an update over an install in use: never show it by itself. */
        MARK_SEEN,
        /** Answered already, or this launch opened something from outside: not now. */
        NONE,
    }

    /**
     * An install in use: a playlist with tunes, an indexed catalogue, or a folder added. Such a phone
     * updated to this version has no record of the welcome, and must not be greeted as new.
     */
    fun inUse(playlists: List<SavedPlaylist>, catalogues: List<CatalogueSummary>, folders: List<GrantedFolder>): Boolean =
        playlists.any { it.trackCount > 0 } || catalogues.any { it.trackCount > 0 } || folders.isNotEmpty()

    fun decide(seen: Boolean, known: Boolean, inUse: Boolean, openedFromOutside: Boolean): Decision = when {
        seen -> Decision.NONE
        !known -> Decision.WAIT
        inUse -> Decision.MARK_SEEN
        // Somebody tapped a file or a link: that is what they came for. The welcome waits for the
        // next plain launch, unrecorded.
        openedFromOutside -> Decision.NONE
        else -> Decision.SHOW
    }
}

/** Opens the welcome screen again, for Settings; null outside the shell. */
val LocalWelcome = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * The welcome screen (B50 §4 A): what the app plays, and where to start. It shows no interface to
 * learn, only a choice, so a redesign does not outdate it. Nothing downloads without a press (A46).
 */
@Composable
fun WelcomeScreen(onCatalogues: () -> Unit, onFolder: () -> Unit, onLater: () -> Unit) {
    Surface(Modifier.fillMaxSize().testTag("welcome"), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.welcome_body), style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.welcome_start), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() })
            WelcomeChoice(PlayerIcons.Cloud, stringResource(R.string.welcome_online),
                stringResource(R.string.welcome_online_body), onCatalogues, Modifier.testTag("welcome-online"))
            WelcomeChoice(PlayerIcons.OnPhone, stringResource(R.string.welcome_local),
                stringResource(R.string.welcome_local_body), onFolder, Modifier.testTag("welcome-local"))
            Spacer(Modifier.height(8.dp))
            LabelledAction(PlayerIcons.Close, stringResource(R.string.welcome_later), onLater,
                modifier = Modifier.align(Alignment.End).testTag("welcome-later"))
        }
    }
}

/** One way to start: an icon with its name, and a sentence saying what it does, as one button. */
@Composable
private fun WelcomeChoice(icon: ImageVector, name: String, says: String, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(32.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(says, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Settings' row for the welcome screen (B50): Show again opens it now. */
@Composable
internal fun WelcomeSetting(open: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_welcome)) },
        supportingContent = {
            Text(stringResource(R.string.settings_welcome_detail), style = MaterialTheme.typography.bodySmall)
        },
        leadingContent = { Icon(PlayerIcons.Info, contentDescription = null) },
        trailingContent = {
            LabelledAction(PlayerIcons.Refresh, stringResource(R.string.settings_tips_again), open,
                slim = true, modifier = Modifier.testTag("settings-welcome-again"))
        },
    )
}
