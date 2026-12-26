// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.crash

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class CrashReportsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val now = 1_798_250_567_000L

    @Before fun clean() { File(context.filesDir, "last-exception.txt").delete() }

    private fun exit(reason: Int, time: Long, trace: ByteArray? = null, summary: String? = null, description: String? = null) {
        val info = ApplicationExitInfoBuilder.newBuilder().setProcessName(context.packageName)
            .setReason(reason).setTimestamp(time).setDescription(description).setProcessStateSummary(summary?.toByteArray())
        trace?.let { info.setTraceInputStream(it.inputStream()) }
        shadowOf(context.getSystemService(ActivityManager::class.java)).addApplicationExitInfo(info.build())
    }

    @Test fun `a native crash is reported with its cause and version`() {
        exit(ApplicationExitInfo.REASON_CRASH_NATIVE, now, TombstoneTest.record(), "1.16.0 (1827)", "crash")
        exit(ApplicationExitInfo.REASON_USER_REQUESTED, now + 5_000)
        val report = CrashReports.last(context)!!
        assertEquals(now, report.time)
        assertTrue(report.text, report.text.startsWith("Protracktor 1.16.0 (1827), crash (native)\n"))
        assertTrue(report.text, "fdsan: double-close of file descriptor 126 detected" in report.text)
    }

    @Test fun `an ordinary end is no crash`() {
        exit(ApplicationExitInfo.REASON_USER_REQUESTED, now)
        exit(ApplicationExitInfo.REASON_LOW_MEMORY, now)
        assertNull(CrashReports.last(context))
    }

    @Test fun `an exception is reported once, with its own trace`() {
        CrashReports.write(context, "1.16.1 (1830)", "main", IllegalStateException("broken"), now - 400)
        exit(ApplicationExitInfo.REASON_CRASH, now, description = "crash")
        val report = CrashReports.last(context)!!
        assertEquals(now - 400, report.time)
        assertTrue(report.text, report.text.startsWith("Protracktor 1.16.1 (1830), crash (exception)\n"))
        assertTrue(report.text, "java.lang.IllegalStateException: broken" in report.text)
        assertTrue(report.text, "CrashReportsTest" in report.text)
    }

    @Test fun `a later crash is not hidden by an older exception`() {
        CrashReports.write(context, "1.16.1 (1830)", "main", IllegalStateException("broken"), now - 100_000)
        exit(ApplicationExitInfo.REASON_CRASH_NATIVE, now, TombstoneTest.record())
        assertEquals(now, CrashReports.last(context)!!.time)
    }

    @Test fun `it is news once, and only while it is recent`() {
        exit(ApplicationExitInfo.REASON_CRASH_NATIVE, now, TombstoneTest.record())
        val day = 24L * 60 * 60 * 1000
        assertNull(CrashReports.unseen(context, now + 8 * day))
        val report = CrashReports.unseen(context, now + day)
        assertNotNull(report)
        CrashReports.markSeen(context, report!!)
        assertNull(CrashReports.unseen(context, now + day))
        assertNotNull("Settings still have it", CrashReports.last(context))
    }

    @Test fun `an uncaught exception is written down and still ends the app`() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        var passedOn = false
        try {
            Thread.setDefaultUncaughtExceptionHandler { _, _ -> passedOn = true }
            CrashReports.reinstall(context)
            Thread { throw IllegalStateException("from a thread") }.apply { name = "worker"; start(); join() }
        } finally { Thread.setDefaultUncaughtExceptionHandler(before) }
        assertTrue(passedOn)
        val text = CrashReports.last(context)!!.text
        assertTrue(text, "Thread: worker" in text && "from a thread" in text)
        assertFalse(text, "version not recorded" in text)
    }

    /** Android 10 keeps no record; ours is all there is. */
    @Config(sdk = [29])
    @Test fun `on Android 10 an exception is still reported`() {
        assertNull(CrashReports.last(context))
        CrashReports.write(context, "1.16.1 (1830)", "main", IllegalStateException("broken"), now)
        assertEquals(now, CrashReports.last(context)!!.time)
    }
}
