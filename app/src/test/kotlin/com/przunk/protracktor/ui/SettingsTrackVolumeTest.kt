// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.Appearance
import com.przunk.protracktor.R
import com.przunk.protracktor.player.CatalogueBrowser
import com.przunk.protracktor.player.TrackVolume
import org.robolectric.util.ReflectionHelpers
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import java.util.Locale

/** B74: Track volume -- As decoded, Maximised (the default) and Even -- in place of the normalisation switch. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk=[29],application=Application::class,qualifiers="en-w360dp-h800dp-xhdpi")
class SettingsTrackVolumeTest: PlaybackShellTest() {
    private val prefs get() = application.getSharedPreferences("protracktor_preferences",Context.MODE_PRIVATE)

    @Before fun clean() { prefs.edit().remove("track_volume").remove("volume_normalization").commit() }

    @Test fun `the Settings choice reaches the controller and is kept, without starting playback`() {
        // This host has no Android decoder library. Only the unrelated storage-overview stamp is fake;
        // the choice still goes through the real app, view model, controller and preference writer.
        val catalogues=ReflectionHelpers.getField<CatalogueBrowser>(controller,"catalogueBrowser")
        ReflectionHelpers.setField(catalogues,"backends",{ "host-fixture" })
        val before=player.value
        openSettings()
        scrollSettingsTo(hasTestTag("track-volume")); frame(600)
        compose.onNodeWithText("Track volume").assertIsDisplayed()
        compose.onNodeWithText("Maximised").assertIsSelected()
        compose.onNodeWithText("Even").performClick(); frame()
        assertEquals(TrackVolume.EVEN,player.value.trackVolume)
        assertEquals(TrackVolume.EVEN,Appearance.trackVolume(application))
        compose.onNodeWithText("As decoded").performClick(); frame()
        assertEquals(TrackVolume.AS_DECODED,Appearance.trackVolume(android.content.ContextWrapper(application)))
        assertEquals(before.activePlayback,player.value.activePlayback)
        assertEquals(before.playing,player.value.playing)
    }

    @Test fun `the earlier switch is carried over, On stays Even, Off or never set becomes Maximised`() {
        assertEquals(TrackVolume.MAXIMISED,Appearance.trackVolume(application))
        assertFalse("reading writes nothing",prefs.contains("track_volume"))
        prefs.edit().putBoolean("volume_normalization",false).commit()
        assertEquals(TrackVolume.MAXIMISED,Appearance.trackVolume(application))
        prefs.edit().putBoolean("volume_normalization",true).commit()
        assertEquals(TrackVolume.EVEN,Appearance.trackVolume(application))
        // A choice made since wins over the old switch, and the same choice again is no change.
        assertTrue(Appearance.selectTrackVolume(application,TrackVolume.MAXIMISED))
        assertEquals(TrackVolume.MAXIMISED,Appearance.trackVolume(application))
        assertFalse(Appearance.selectTrackVolume(application,TrackVolume.MAXIMISED))
        prefs.edit().putString("track_volume","louder-than-loud").commit()
        assertEquals(TrackVolume.EVEN,Appearance.trackVolume(application))
    }

    @Test fun `the choice reads the same in both app languages`() {
        for ((language,labels) in mapOf("en" to listOf("Track volume","As decoded","Maximised","Even"),
            "pl" to listOf("Głośność utworów","Bez zmian","Maksymalna","Wyrównana"))) {
            val localized=application.createConfigurationContext(Configuration(application.resources.configuration)
                .apply { setLocale(Locale.forLanguageTag(language)) })
            assertEquals(labels,listOf(R.string.settings_track_volume,R.string.settings_track_volume_as_decoded,
                R.string.settings_track_volume_maximised,R.string.settings_track_volume_even).map(localized::getString))
        }
    }
}
