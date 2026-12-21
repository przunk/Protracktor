// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor

import android.content.Context
import android.os.Build

/** Light, dark, or whatever the phone is doing. */
enum class AppTheme(val stored: String?) {
    SYSTEM(null),
    LIGHT("light"),
    DARK("dark");

    /** One effective mode for Compose colours and system-bar icon contrast. */
    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun fromStored(value: String?): AppTheme = entries.firstOrNull { it.stored == value } ?: SYSTEM
    }
}

/**
 * How the app looks, kept beside how it speaks.
 *
 * The same preferences file as [AppLocale] and read the same way, because these are two answers to
 * one question — what this person wants the app to be — and splitting them across two stores would
 * be filing by implementation rather than by meaning.
 *
 * **Both are read before the first frame.** A theme applied after Compose has drawn is a flash of
 * the wrong colours, which is the visual equivalent of the half-translated screen `AppLocale`
 * exists to prevent.
 */
object Appearance {
    private const val PREFERENCES = "protracktor_preferences"
    private const val THEME = "app_theme"
    private const val DYNAMIC = "dynamic_colour"
    private const val WEB_PLAYER = "web_player_base"
    private const val PAIRED = "paired_endpoint"
    private const val CACHE_AHEAD = "cache_ahead"
    private const val SHARE_AUDIO_MINUTES = "share_audio_minutes"
    private const val STEREO_MIX = "stereo_mix"
    private const val BALANCE = "balance"
    private const val VOLUME_NORMALIZATION = "volume_normalization"
    private const val TRACK_VOLUME = "track_volume"
    private const val FLOATING_CONTROLS = "floating_controls_enabled"
    private const val DOCK_COLLAPSED = "dock_collapsed"
    private const val RANDOM_UNHEARD = "random_unheard"
    private const val HINTS_SEEN = "hints_seen"
    private const val WELCOME_SEEN = "welcome_seen"
    private const val NAV_SLOT_FIRST = "nav_slot_first"
    private const val NAV_SLOT_SECOND = "nav_slot_second"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    /** Whether a change of the preference [key] changes the app's colours. */
    fun decidesLook(key: String?): Boolean = key == THEME || key == DYNAMIC

    fun theme(context: Context): AppTheme = AppTheme.fromStored(prefs(context).getString(THEME, null))

    /**
     * Where the web player is served from, for "send this queue to the browser".
     *
     * Kept here with the other answers to "what does this person want the app to be", and stored
     * rather than hard-coded because the address is the one part of the handoff that moves: today it
     * is a local server, later a tunnel, eventually a host. The default is `localhost`, which reads
     * as wrong from a phone and is exactly right — **the link is opened on the machine running the
     * browser**, and that machine is where the page is served.
     */
    fun webPlayer(context: Context): String =
        prefs(context).getString(WEB_PLAYER, null)?.takeIf { it.isNotBlank() }
            ?: pairedEndpoint(context)?.let(::pageBesidePairing)
            ?: com.przunk.protracktor.player.QueueLink.DEFAULT_BASE

    /**
     * The page that goes with a pairing address.
     *
     * **Because they are always the same machine.** A pairing address is
     * `<origin>/pair/<32 hex>`, and the page it belongs to is `<origin>/src` — the QR came off that
     * page. So once a browser has been paired, the link on a long press points at it too, with
     * nothing typed. That matters most where typing is worst: a tunnel's address is forty random
     * characters and changes when the tunnel restarts.
     *
     * An address entered by hand still wins, because somebody who typed one meant it.
     */
    fun pageBesidePairing(endpoint: String): String? {
        val origin = endpoint.substringBefore("/pair/")
        return if (origin == endpoint) null else "$origin/src"
    }

    /**
     * The browser this phone is paired with, or null.
     *
     * Remembered so scanning happens once rather than once per playlist. It goes stale when the page
     * is served somewhere else; the page keeps its room across reloads, so an ordinary refresh does
     * not break it (`docs/PLAN_HANDOFF.md` §3 H2).
     */
    fun pairedEndpoint(context: Context): String? =
        prefs(context).getString(PAIRED, null)?.takeIf { it.isNotBlank() }

    fun rememberPairing(context: Context, endpoint: String?) {
        prefs(context).edit().apply {
            if (endpoint.isNullOrBlank()) remove(PAIRED) else putString(PAIRED, endpoint)
        }.apply()

        // **A scan that worked overwrites the typed address** (owner, 2026-09-16). It used to be a
        // fallback only -- `webPlayer` consulted the pairing when nothing had been typed, and an
        // address entered by hand won for ever after, on the reasoning that somebody who typed one
        // meant it. True the day they typed it, and the reason this is wrong: the address it points
        // at is a Cloudflare quick tunnel, which comes up somewhere new every run
        // (`docs/WEB_SERVER.md`). So a typed address is a claim about where the page *was*, and a
        // successful pairing is evidence about where it *is*. Fresher evidence wins.
        //
        // Only where the pairing actually reached a browser -- this function is called nowhere else
        // -- so a bad scan cannot overwrite a good address. Forgetting a pairing deliberately leaves
        // the address alone: it is still the last place the page is known to have been, and wiping
        // it would take a hand-typed one with it.
        if (!endpoint.isNullOrBlank()) {
            pageBesidePairing(endpoint)?.let { selectWebPlayer(context, it) }
        }
    }

    fun selectWebPlayer(context: Context, base: String): Boolean {
        if (webPlayer(context) == base) return false
        prefs(context).edit().apply {
            if (base.isBlank()) remove(WEB_PLAYER) else putString(WEB_PLAYER, base.trim())
        }.apply()
        return true
    }

    /** @return whether anything changed, so the caller knows whether to redraw. */
    fun selectTheme(context: Context, theme: AppTheme): Boolean {
        if (theme(context) == theme) return false
        prefs(context).edit().apply {
            if (theme.stored == null) remove(THEME) else putString(THEME, theme.stored)
        }.apply()
        return true
    }

    /**
     * Whether to take colours from the wallpaper.
     *
     * **Only Android 12 knows how**, so below that this is always false however it was stored —
     * a setting that is on and does nothing is worse than one that is not offered.
     *
     * On by default where it exists: it is what a Material app is expected to do, and somebody who
     * dislikes it turns it off once.
     */
    fun dynamicColour(context: Context): Boolean =
        supportsDynamicColour && prefs(context).getBoolean(DYNAMIC, true)

    fun selectDynamicColour(context: Context, enabled: Boolean): Boolean {
        if (!supportsDynamicColour || dynamicColour(context) == enabled) return false
        prefs(context).edit().putBoolean(DYNAMIC, enabled).apply()
        return true
    }

    val supportsDynamicColour: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /**
     * When an opened folder's tracks are fetched ahead (`docs/BACKLOG.md` A55). Kept here with the
     * other answers to "what does this person want the app to do", in the same file.
     */
    fun cacheAhead(context: Context): com.przunk.protracktor.player.CacheAhead =
        com.przunk.protracktor.player.CacheAhead.fromStored(prefs(context).getString(CACHE_AHEAD, null))

    fun selectCacheAhead(context: Context, mode: com.przunk.protracktor.player.CacheAhead): Boolean {
        if (cacheAhead(context) == mode) return false
        prefs(context).edit().putString(CACHE_AHEAD, mode.stored).apply()
        return true
    }

    /** The longest a tune shared as audio runs, in minutes (A62). */
    fun shareAudioMinutes(context: Context): Int =
        com.przunk.protracktor.player.AudioExport.limitFromStored(prefs(context).getInt(SHARE_AUDIO_MINUTES, 0))

    fun selectShareAudioMinutes(context: Context, minutes: Int): Boolean {
        if (shareAudioMinutes(context) == minutes) return false
        prefs(context).edit().putInt(SHARE_AUDIO_MINUTES, minutes).apply()
        return true
    }

    fun stereoMix(context: Context): com.przunk.protracktor.player.StereoMix =
        com.przunk.protracktor.player.StereoMix.fromStored(prefs(context).getString(STEREO_MIX, null))

    /** The switch before B74, read only to carry its choice over. */
    private fun volumeNormalization(context: Context): Boolean = prefs(context).getBoolean(VOLUME_NORMALIZATION,false)

    fun trackVolume(context: Context): com.przunk.protracktor.player.TrackVolume =
        com.przunk.protracktor.player.TrackVolume.fromStored(prefs(context).getString(TRACK_VOLUME, null))
            ?: com.przunk.protracktor.player.TrackVolume.fromOldSwitch(volumeNormalization(context))

    fun selectTrackVolume(context: Context, volume: com.przunk.protracktor.player.TrackVolume): Boolean {
        if (trackVolume(context) == volume) return false
        prefs(context).edit().putString(TRACK_VOLUME, volume.stored).apply()
        return true
    }

    /** Whether the dock is in its smaller form (redesign E2). Expanded until chosen otherwise. */
    fun dockCollapsed(context: Context): Boolean = prefs(context).getBoolean(DOCK_COLLAPSED, false)

    fun selectDockCollapsed(context: Context, collapsed: Boolean) {
        prefs(context).edit().putBoolean(DOCK_COLLAPSED, collapsed).apply()
    }

    /** Random leaves out what has been heard (B76). Off until switched on, and then on until switched off. */
    fun randomUnheard(context: Context): Boolean = prefs(context).getBoolean(RANDOM_UNHEARD, false)

    fun selectRandomUnheard(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(RANDOM_UNHEARD, on).apply()
    }

    /** The one-time hints already shown and dismissed (B50), by key. Read through `ui.Hints`. */
    fun hintsSeen(context: Context): Set<String> = prefs(context).getStringSet(HINTS_SEEN, null)?.toSet().orEmpty()

    /** Whether the welcome screen (B50) was answered, or skipped as not this install's first launch. */
    fun welcomeSeen(context: Context): Boolean = prefs(context).getBoolean(WELCOME_SEEN, false)

    fun selectWelcomeSeen(context: Context, seen: Boolean) {
        prefs(context).edit().putBoolean(WELCOME_SEEN, seen).apply()
    }

    fun selectHintsSeen(context: Context, seen: Set<String>) {
        prefs(context).edit().putStringSet(HINTS_SEEN, seen.toSet()).apply()
    }

    /** The navigation bar's two chosen places (redesign round 2); Search and Random until chosen. */
    internal fun navSlots(context: Context, alarms: Boolean): com.przunk.protracktor.ui.NavSlots =
        com.przunk.protracktor.ui.NavSlots.restore(prefs(context).getString(NAV_SLOT_FIRST, null),
            prefs(context).getString(NAV_SLOT_SECOND, null), com.przunk.protracktor.ui.NavSlots.available(alarms))

    internal fun selectNavSlots(context: Context, slots: com.przunk.protracktor.ui.NavSlots) {
        prefs(context).edit().putString(NAV_SLOT_FIRST, slots.first.name).putString(NAV_SLOT_SECOND, slots.second.name).apply()
    }

    fun floatingControlsEnabled(context: Context): Boolean = prefs(context).getBoolean(FLOATING_CONTROLS, false)

    fun selectFloatingControlsEnabled(context: Context, enabled: Boolean): Boolean {
        if (floatingControlsEnabled(context) == enabled) return false
        prefs(context).edit().putBoolean(FLOATING_CONTROLS, enabled).apply()
        return true
    }


    /** Left and right volume (B72); the centre when never set. */
    fun balance(context: Context): Int =
        com.przunk.protracktor.player.Balance.of(prefs(context).getInt(BALANCE, com.przunk.protracktor.player.Balance.CENTRE))

    fun selectBalance(context: Context, value: Int): Boolean {
        val balance = com.przunk.protracktor.player.Balance.of(value)
        if (balance(context) == balance) return false
        prefs(context).edit().putInt(BALANCE, balance).apply()
        return true
    }

    fun selectStereoMix(context: Context, mode: com.przunk.protracktor.player.StereoMix): Boolean {
        if (stereoMix(context) == mode) return false
        prefs(context).edit().putString(STEREO_MIX, mode.stored).apply()
        return true
    }
}
