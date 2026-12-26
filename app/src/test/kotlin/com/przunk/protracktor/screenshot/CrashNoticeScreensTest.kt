// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.screenshot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.przunk.protracktor.AppTheme
import com.przunk.protracktor.crash.CrashReport
import com.przunk.protracktor.ui.CrashDialog
import com.przunk.protracktor.ui.FeedbackRow
import com.przunk.protracktor.ui.LastCrashRow
import com.przunk.protracktor.ui.theme.ProtracktorTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** The last crash in Settings (C159), under the row it follows. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "pl-w360dp-h800dp-xhdpi")
class CrashNoticeScreensTest {
    private fun picture(name: String, theme: AppTheme): Unit = render(720, 460) {
        ProtracktorTheme(theme, dynamicColour = false) {
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                FeedbackRow("1.16.1 (1830)")
                LastCrashRow(CrashReport(1_798_250_567_000L, "")) {}
            }
        }
    }.saveAs("last-crash-$name").let {}

    /** The notice itself: a dialog has a window of its own, so that one is drawn. */
    private fun notice(name: String, theme: AppTheme) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            ProtracktorTheme(theme, dynamicColour = false) { CrashDialog(CrashReport(1_798_250_567_000L, ""), {}, {}) }
        }
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
        val view = ShadowDialog.getLatestDialog().window!!.decorView
        view.measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(760, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 720, 760)
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
        Bitmap.createBitmap(720, 760, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }.saveAs("crash-notice-$name")
    }

    @Test fun noticeDark() = notice("pl-dark", AppTheme.DARK)
    @Config(qualifiers = "en-w360dp-h800dp-xhdpi") @Test fun noticeEnglish() = notice("en-light", AppTheme.LIGHT)

    @Test fun dark() = picture("pl-dark", AppTheme.DARK)
    @Test fun light() = picture("pl-light", AppTheme.LIGHT)
    @Config(qualifiers = "en-w360dp-h800dp-xhdpi") @Test fun english() = picture("en-light", AppTheme.LIGHT)
}
