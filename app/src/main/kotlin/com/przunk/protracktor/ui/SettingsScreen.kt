// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.ui

import androidx.activity.compose.BackHandler
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.przunk.protracktor.AppLanguage
import com.przunk.protracktor.AppTheme
import com.przunk.protracktor.Appearance
import com.przunk.protracktor.R
import com.przunk.protracktor.player.AudioExport
import com.przunk.protracktor.player.CacheAhead
import com.przunk.protracktor.data.CatalogueSummary
import com.przunk.protracktor.engine.NativeEngine
import com.przunk.protracktor.player.FallbackLength
import com.przunk.protracktor.player.StereoMix

/**
 * The things you set once and stop thinking about.
 *
 * **A full-screen modal, exactly like Browse** (`docs/OPEN_QUESTIONS.md` Q1). Same shape, same way
 * out, same rule for Back — so it adds a screen without adding a navigation concept. It is reached
 * by a gear in the top bar rather than from an overflow menu, because a menu holding one item is
 * worse than the button it hides.
 *
 * **One scrolling screen with sections, not a tree.** With this little in it a tree would be
 * ceremony, and every extra tap is a tap between somebody and the thing they came to change.
 *
 * Playback choices are global; the storage section retains Browse's existing operations.
 */
@Composable
fun SettingsScreen(
    playAllSubsongs: Boolean,
    stereoMix: StereoMix,
    onStereoMixSelected: (StereoMix) -> Unit,
    balance: Int = com.przunk.protracktor.player.Balance.CENTRE,
    onBalanceChanged: (Int) -> Unit = {},
    selectedLanguage: AppLanguage,
    cacheBytes: Long,
    archiveBytes: Map<String, Long>,
    databaseBytes: Long,
    replayCount: Int,
    playerCount: Int,
    replayBytes: Long,
    catalogues: List<CatalogueSummary>,
    webPlayer: String,
    onWebPlayerChanged: (String) -> Unit,
    songLengthCount: Int,
    trackMetadataCount: Int,
    songDbLengthCount: Int,
    contentPadding: PaddingValues,
    selectedTheme: AppTheme,
    dynamicColour: Boolean,
    onThemeSelected: (AppTheme) -> Unit,
    onDynamicColourChanged: (Boolean) -> Unit,
    onToggleAllSubsongs: () -> Unit,
    fallbackLengthSeconds: Int,
    onFallbackLengthChanged: (Int) -> Unit,
    cacheAhead: CacheAhead,
    onCacheAheadSelected: (CacheAhead) -> Unit,
    shareAudioMinutes: Int,
    onShareAudioMinutesSelected: (Int) -> Unit,
    onLanguageSelected: (AppLanguage) -> Unit,
    onClearCache: () -> Unit,
    onDeleteIndex: (String) -> Unit,
    onDeleteSongMetadata: () -> Unit,
    onDeleteReplayRoutines: () -> Unit,
    trackVolume: com.przunk.protracktor.player.TrackVolume,
    onTrackVolumeSelected: (com.przunk.protracktor.player.TrackVolume) -> Unit,
    floatingControlsEnabled: Boolean,
    onFloatingControlsEnabledChanged: (Boolean) -> Unit,
    navSlots: NavSlots,
    alarmsAvailable: Boolean,
    onNavSlotsChanged: (NavSlots) -> Unit,
) {
    val haptics = rememberHaptics()
    val context = LocalContext.current
    // Asked of the package manager rather than of `BuildConfig`, which this build does not
    // generate — and which would report what was compiled rather than what is installed.
    val version = remember(context) {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION") info.versionCode.toLong()
            }
            "${info.versionName} ($code)"
        }.getOrDefault("unknown")
    }

    // Read when the screen opens, so the row is there before the list is scrolled to it.
    val lastCrash = rememberLastCrash()

    // Which legal page is showing in place of the list, if any. Saved, so a rotation keeps it.
    var legal by rememberSaveable { mutableStateOf<Legal?>(null) }

    // **In place of the list, not in a window of its own** (`docs/STATUS.md` C78). A full-screen
    // dialog received no system-bar insets on the phone, so its last lines lay under the navigation
    // bar twice over -- once as first built, and again after the insets were handed to its
    // Scaffold. This screen's own padding already clears the bars and the dock, because the app's
    // Scaffold computes it; the legal pages take the same padding and cannot get it wrong.
    when (legal) {
        Legal.NOTICES -> {
            BackHandler { legal = null }
            LicencesScreen(contentPadding = contentPadding, onClose = { legal = null })
            return
        }
        Legal.SOURCES -> {
            BackHandler { legal = null }
            MusicSourcesScreen(contentPadding = contentPadding, onClose = { legal = null })
            return
        }
        Legal.PRIVACY -> {
            BackHandler { legal = null }
            PrivacyPolicyScreen(contentPadding = contentPadding, onClose = { legal = null })
            return
        }
        null -> Unit
    }

    val hintsForTips = LocalHints.current
    val openWelcome = LocalWelcome.current
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item { Section(R.string.settings_playback) }

        item { StereoMixSetting(selected = stereoMix, onSelect = onStereoMixSelected) }
        item { BalanceSetting(balance = balance, onChange = onBalanceChanged) }

        item {
            SettingChoice(
                label = stringResource(R.string.settings_track_volume),
                options = com.przunk.protracktor.player.TrackVolume.entries,
                selected = trackVolume,
                labelOf = { volume -> stringResource(when (volume) {
                    com.przunk.protracktor.player.TrackVolume.AS_DECODED -> R.string.settings_track_volume_as_decoded
                    com.przunk.protracktor.player.TrackVolume.MAXIMISED -> R.string.settings_track_volume_maximised
                    com.przunk.protracktor.player.TrackVolume.EVEN -> R.string.settings_track_volume_even
                }) },
                onSelect = onTrackVolumeSelected,
                supporting = stringResource(R.string.settings_track_volume_detail),
                iconOf = { volume -> when (volume) {
                    com.przunk.protracktor.player.TrackVolume.AS_DECODED -> PlayerIcons.VolumeAsDecoded
                    com.przunk.protracktor.player.TrackVolume.MAXIMISED -> PlayerIcons.VolumeMaximised
                    com.przunk.protracktor.player.TrackVolume.EVEN -> PlayerIcons.VolumeEven
                } },
                modifier = Modifier.testTag("track-volume"),
            )
        }

        // Global already, and until now reachable only from inside Now Playing on a file that
        // happens to have more than one tune -- so a setting that governs every file could only be
        // found through one of them.
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_play_all_subsongs)) },
                supportingContent = {
                    Text(
                        stringResource(R.string.settings_play_all_subsongs_detail),
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                trailingContent = {
                    Switch(
                        checked = playAllSubsongs,
                        onCheckedChange = { on -> haptics.toggle(on); onToggleAllSubsongs() },
                    )
                },
            )
        }

        // **The setting that stops a tune nobody can measure** (`docs/STATUS.md` C56). It sits
        // directly under the subsong switch because both answer "what happens next", and a person
        // who has just met a SID that would not end looks in Playback first.
        item {
            // Dragged locally and committed when the finger lifts. Writing on every step would put
            // eight rows through the database for one gesture, and the label has to follow the
            // thumb rather than the stored value or the slider reads as laggy.
            var dragging by remember(fallbackLengthSeconds) { mutableStateOf(fallbackLengthSeconds) }
            val minutes = dragging / FallbackLength.STEP_SECONDS
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_fallback_length)) },
                supportingContent = {
                    Column {
                        Text(
                            stringResource(R.string.settings_fallback_length_detail),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            pluralStringResource(R.plurals.minutes, minutes, minutes),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        Slider(
                            value = dragging.toFloat(),
                            // **Snapped to whole minutes, not truncated.** A stepped Slider hands
                            // back a float that is only nearly its notch -- 239.99997 for four
                            // minutes -- and `toInt()` on that stores 239 seconds while the label,
                            // which divides by 60, still reads "3 minutes". Rounding to the step
                            // makes the number stored the number shown.
                            onValueChange = {
                                dragging = Math.round(it / FallbackLength.STEP_SECONDS) *
                                    FallbackLength.STEP_SECONDS
                            },
                            onValueChangeFinished = {
                                haptics.toggle(true)
                                onFallbackLengthChanged(dragging)
                            },
                            valueRange = FallbackLength.RANGE_SECONDS.first.toFloat()..
                                FallbackLength.RANGE_SECONDS.last.toFloat(),
                            // One notch per minute. `steps` counts the ones *between* the ends,
                            // which is the off-by-one every Slider in every codebase gets wrong.
                            steps = FallbackLength.STEPS - 2,
                        )
                    }
                },
            )
        }

        // **How the player is reached** (2026-11-12): the bar's places and the controls over other
        // apps. Both were filed elsewhere -- the floating controls among sound settings.
        item { HorizontalDivider(); Section(R.string.settings_controls) }

        // **The bar's two chosen places** (redesign round 2): the bar as it will look, then the choice.
        item { NavSlotsSetting(navSlots, alarmsAvailable, onNavSlotsChanged) }


        item {
            ListItem(
                leadingContent = { Icon(PlayerIcons.FloatingControls, contentDescription = null) },
                headlineContent = { Text(stringResource(R.string.floating_show)) },
                supportingContent = { Text(stringResource(R.string.settings_floating_controls_detail),
                    style = MaterialTheme.typography.bodySmall) },
                trailingContent = {
                    Switch(
                        checked = floatingControlsEnabled,
                        onCheckedChange = { enabled ->
                            haptics.toggle(enabled)
                            onFloatingControlsEnabledChanged(enabled)
                        },
                        modifier = Modifier.semantics { contentDescription = context.getString(R.string.floating_show) },
                    )
                },
            )
        }

        item { HorizontalDivider(); Section(R.string.settings_sharing) }

        // **The longest a tune shared as audio runs** (`docs/BACKLOG.md` A62). Beside the
        // fallback length because it answers the same question for a different listener: the
        // one at the other end of a chat, who gets a file rather than a player.
        // **A slider, like the length when nothing knows it** (2026-11-12): two lengths, one control.
        // Its stops are the same four lengths it always offered, so nothing stored changes.
        item {
            var dragging by remember(shareAudioMinutes) {
                mutableStateOf(AudioExport.LIMIT_MINUTES.indexOf(shareAudioMinutes).coerceAtLeast(0))
            }
            val minutes = AudioExport.LIMIT_MINUTES[dragging]
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_share_audio_length)) },
                supportingContent = {
                    Column {
                        Text(
                            stringResource(R.string.settings_share_audio_length_detail),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            pluralStringResource(R.plurals.minutes, minutes, minutes),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        Slider(
                            value = dragging.toFloat(),
                            onValueChange = { dragging = Math.round(it).coerceIn(0, AudioExport.LIMIT_MINUTES.lastIndex) },
                            onValueChangeFinished = {
                                haptics.toggle(true)
                                onShareAudioMinutesSelected(AudioExport.LIMIT_MINUTES[dragging])
                            },
                            valueRange = 0f..AudioExport.LIMIT_MINUTES.lastIndex.toFloat(),
                            // A notch per length; `steps` counts the ones between the ends.
                            steps = AudioExport.LIMIT_MINUTES.size - 2,
                            modifier = Modifier.testTag("share-length-slider"),
                        )
                    }
                },
            )
        }

        // **Looks and words together** (2026-11-12): the language was the last row of Playback, where
        // nobody looks for it.
        item { HorizontalDivider(); Section(R.string.settings_appearance_language) }

        item {
            SettingChoice(
                label = stringResource(R.string.settings_theme),
                options = AppTheme.entries,
                selected = selectedTheme,
                labelOf = { it.label() },
                onSelect = onThemeSelected,
            )
        }

        // Absent below Android 12 rather than present and dead: there is no wallpaper palette to
        // take, so a switch would be a promise the platform cannot keep.
        if (Appearance.supportsDynamicColour) {
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_dynamic_colour)) },
                    supportingContent = {
                        Text(
                            stringResource(R.string.settings_dynamic_colour_detail),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    trailingContent = {
                        Switch(
                            checked = dynamicColour,
                            onCheckedChange = { on -> haptics.toggle(on); onDynamicColourChanged(on) },
                        )
                    },
                )
            }
        }

        // A pick of a handful, shown whole rather than behind a dialog, which would cost a tap to
        // find out what the options are and then hide the answer again behind a summary line.
        item {
            SettingChoice(
                label = stringResource(R.string.settings_language),
                options = AppLanguage.entries,
                selected = selectedLanguage,
                labelOf = { it.label() },
                onSelect = onLanguageSelected,
            )
        }

        // **Fetching a folder ahead** (`docs/BACKLOG.md` A55). Its own group because it spends the
        // user's data, and that is a question about the network, not about sound or looks.
        item { HorizontalDivider(); Section(R.string.settings_online_section) }

        item {
            SettingChoice(
                label = stringResource(R.string.settings_cache_ahead),
                options = CacheAhead.entries,
                selected = cacheAhead,
                labelOf = { it.label() },
                onSelect = onCacheAheadSelected,
                supporting = stringResource(R.string.settings_cache_ahead_detail),
            )
        }

        // **Its own group.** Not a preference about how music sounds or looks: it is the address of
        // a second copy of the app.
        item { HorizontalDivider(); Section(R.string.settings_web_player_section) }

        // Text rather than a choice, because the answer is an address and there is no list of them.
        // It changes as the page moves -- a local server today, a tunnel next, a host eventually --
        // which is exactly why it is stored rather than compiled in (`docs/PLAN_HANDOFF.md` §3).
        item {
            // An address that arrives from a pairing shows up here instead of the field sitting on
            // a stale copy -- but what was just typed is not replaced (RV-B040): see WebPlayerField.
            var editing by remember { mutableStateOf(webPlayer) }
            LaunchedEffect(webPlayer) { editing = WebPlayerField.shown(editing, webPlayer) }
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_web_player)) },
                supportingContent = {
                    Column {
                        Text(
                            stringResource(R.string.settings_web_player_body),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedTextField(
                            value = editing,
                            // **Committed on every keystroke.** Saving only on the keyboard's
                            // Done loses an address silently when it is typed and tapped away
                            // from. A half-typed address costs nothing, because it is read when
                            // something is sent and not before.
                            onValueChange = { editing = it; onWebPlayerChanged(it) },
                            // Emptied, the field says which address is used instead.
                            placeholder = { Text(webPlayer) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        )
                    }
                },
            )
        }

        item {
            StorageSection(
                cacheBytes = cacheBytes,
                archiveBytes = archiveBytes,
                databaseBytes = databaseBytes,
                replayCount = replayCount,
                playerCount = playerCount,
                replayBytes = replayBytes,
                catalogues = catalogues,
                songLengthCount = songLengthCount,
                trackMetadataCount = trackMetadataCount,
                songDbLengthCount = songDbLengthCount,
                onClearCache = onClearCache,
                onDeleteIndex = onDeleteIndex,
                onDeleteSongMetadata = onDeleteSongMetadata,
                onDeleteReplayRoutines = onDeleteReplayRoutines,
            )
        }

        item { HorizontalDivider(); Section(R.string.settings_about) }

        // Testers' reports first in About: they are what the closed test is for.
        item { FeedbackRow(version) }
        lastCrash?.let { crash -> item { LastCrashRow(crash) { context.copyReport(crash) } } }

        // What is actually inside this build, said by the build rather than by a person. The
        // version name and the commit count come from Gradle; the decoder list comes from the
        // engine's own fingerprint, which is the same string an index records to know it is stale.
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_version)) },
                supportingContent = {
                    Text(
                        version,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_decoders)) },
                supportingContent = {
                    Text(
                        NativeEngine.backendsFingerprint().substringBefore(";names:")
                            .replace(";", "\n"),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_licence)) },
                supportingContent = {
                    Text(
                        stringResource(R.string.settings_licence_detail),
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                leadingContent = { Icon(PlayerIcons.Info, contentDescription = null) },
            )
        }
        // What the app carries of other people's work, and what it sends where. Both open a full
        // screen over this one, and both show files the build copies in from where they are kept --
        // the licences from the code that brought them, the policy from the page that is published.
        // Who the music comes from, above what the code is made of (`docs/WISHLIST.md` B41).
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_sources)) },
                supportingContent = {
                    Text(stringResource(R.string.settings_sources_detail), style = MaterialTheme.typography.bodySmall)
                },
                leadingContent = { Icon(PlayerIcons.Cloud, contentDescription = null) },
                modifier = Modifier.clickable { legal = Legal.SOURCES },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_notices)) },
                supportingContent = {
                    Text(stringResource(R.string.settings_notices_detail), style = MaterialTheme.typography.bodySmall)
                },
                leadingContent = { Icon(PlayerIcons.Document, contentDescription = null) },
                modifier = Modifier.clickable { legal = Legal.NOTICES },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_privacy)) },
                supportingContent = {
                    Text(stringResource(R.string.settings_privacy_detail), style = MaterialTheme.typography.bodySmall)
                },
                leadingContent = { Icon(PlayerIcons.Shield, contentDescription = null) },
                modifier = Modifier.clickable { legal = Legal.PRIVACY },
            )
        }
        // One-time hints (B50): shown again where they apply. Says when there is nothing to undo, so
        // the press is never silent.
        openWelcome?.let { open -> item { WelcomeSetting(open) } }
        hintsForTips?.let { hints -> item { TipsSetting(hints) } }
    }

}

private enum class Legal { SOURCES, NOTICES, PRIVACY }

@Composable
private fun CacheAhead.label(): String = stringResource(
    when (this) {
        CacheAhead.WIFI_ONLY -> R.string.settings_cache_ahead_wifi
        CacheAhead.ALWAYS -> R.string.settings_cache_ahead_always
        CacheAhead.OFF -> R.string.settings_cache_ahead_off
    }
)

@Composable
private fun AppTheme.label(): String = stringResource(
    when (this) {
        AppTheme.SYSTEM -> R.string.settings_theme_system
        AppTheme.LIGHT -> R.string.settings_theme_light
        AppTheme.DARK -> R.string.settings_theme_dark
    }
)

@Composable
private fun AppLanguage.label(): String = stringResource(
    when (this) {
        AppLanguage.SYSTEM -> R.string.settings_language_system
        AppLanguage.POLISH -> R.string.settings_language_polish
        AppLanguage.ENGLISH -> R.string.settings_language_english
    }
)

@Composable
private fun Section(label: Int) {
    Text(
        text = stringResource(label),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/**
 * What the web player's address field shows when the stored address changes (RV-B040).
 *
 * The field saves on every keystroke, and an empty value is stored as "no address of my own", which
 * reads back as the paired or default address. Keyed on the stored value, the field was then refilled
 * with that address the moment its last character was deleted, so it could never be emptied. What
 * was typed stays when the stored value is its echo -- the same text, or the fallback for an empty
 * field; anything else came from elsewhere (a pairing) and is shown.
 */
internal object WebPlayerField {
    fun shown(editing: String, stored: String): String =
        if (editing.isBlank() || editing.trim() == stored) editing else stored
}
