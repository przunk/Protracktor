// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.crash.CrashReports
import com.przunk.protracktor.crash.TombstoneTest
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder

/** C159: the report of a crash can be copied at the next start. From Settings: [SettingsStereoMixTest]. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33], qualifiers = "en")
class CrashNoticeTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun crash() = shadowOf(context.getSystemService(ActivityManager::class.java)).addApplicationExitInfo(
        ApplicationExitInfoBuilder.newBuilder().setProcessName(context.packageName)
            .setReason(ApplicationExitInfo.REASON_CRASH_NATIVE).setTimestamp(System.currentTimeMillis() - 60_000)
            .setTraceInputStream(TombstoneTest.record().inputStream()).build())

    private fun copied() = context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()

    @Test fun `the notice copies the report and does not come back`() {
        Robolectric.buildActivity(ComponentActivity::class.java).setup().get().setContent { MaterialTheme { CrashNotice() } }
        compose.waitUntilAtLeastOneExists(hasTestTag("crash-copy"), 5_000)
        compose.onNodeWithTag("crash-copy").performClick()
        compose.waitUntilDoesNotExist(hasTestTag("crash-copy"), 5_000)
        assertTrue(copied().orEmpty(), "double-close" in copied().orEmpty())
        assertNull(CrashReports.unseen(context))
    }

    @Test fun `closing the notice answers it too`() {
        Robolectric.buildActivity(ComponentActivity::class.java).setup().get().setContent { MaterialTheme { CrashNotice() } }
        compose.waitUntilAtLeastOneExists(hasTestTag("crash-close"), 5_000)
        compose.onNodeWithTag("crash-close").performClick()
        compose.waitUntilDoesNotExist(hasTestTag("crash-close"), 5_000)
        assertNull(CrashReports.unseen(context))
        assertNull(copied())
    }
}
