// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.crash

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/** A crash of the app: when, and the report as it is copied. */
internal data class CrashReport(val time: Long, val text: String)

/**
 * **Why the app went down last time** (`docs/STATUS.md` C159).
 *
 * An app installed from a file has no crash reports in Play Console, and a crash that cannot be
 * repeated left nothing behind. Android keeps its own record of how each process ended (from Android
 * 11; what a native crash was doing, from 12), and hands it to the app that crashed. An exception of
 * ours has no trace in that record, so its own is written down as it happens.
 *
 * Nothing is sent anywhere: the report is shown to be copied.
 */
internal object CrashReports {
    private const val PREFERENCES = "protracktor_crashes"
    private const val SEEN = "seen"
    private const val EXCEPTION = "last-exception.txt"
    /** An older one is not news, and is still in Settings. */
    private const val NEWS_MILLIS = 7L * 24 * 60 * 60 * 1000
    /** How far apart Android's time of a crash and ours may be. */
    private const val SAME_CRASH_MILLIS = 30_000L
    private const val LARGEST_RECORD = 16 * 1024 * 1024
    private const val LONGEST_EXCEPTION = 16_000
    private val installed = AtomicBoolean()

    /** Once per process, before anything can go wrong in it. */
    fun install(context: Context) {
        if (installed.compareAndSet(false, true)) reinstall(context)
    }

    /** [install] without its once, for the test of it. */
    internal fun reinstall(context: Context) {
        val app = context.applicationContext
        val build = build(app)
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, failure ->
            runCatching { write(app, build, thread.name, failure, System.currentTimeMillis()) }
            // Android's own handler ends the app as it always did.
            before?.uncaughtException(thread, failure)
        }
        // Android does not say which version crashed; this comes back with its record.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) runCatching {
            app.getSystemService(ActivityManager::class.java).setProcessStateSummary(build.toByteArray())
        }
    }

    /** The last crash there is a record of. Reads files: not on the main thread. */
    fun last(context: Context): CrashReport? = runCatching {
        val written = File(context.filesDir, EXCEPTION).takeIf { it.isFile }?.readText()?.let(::parse)
        val recorded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) recorded(context, written) else null
        listOfNotNull(recorded, written?.let { report(it.time, it.build, "exception", it.lines) }).maxByOrNull { it.time }
    }.getOrNull()

    /** The last crash, when it is recent and nobody has answered it yet. */
    fun unseen(context: Context, now: Long = System.currentTimeMillis()): CrashReport? = last(context)?.takeIf {
        now - it.time < NEWS_MILLIS && it.time > preferences(context).getLong(SEEN, 0)
    }

    fun markSeen(context: Context, report: CrashReport) = preferences(context).edit { putLong(SEEN, report.time) }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun recorded(context: Context, written: Written?): CrashReport? {
        val exit = context.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(context.packageName, 0, 0)
            .filter { it.reason == ApplicationExitInfo.REASON_CRASH || it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE }
            .maxByOrNull { it.timestamp } ?: return null
        val build = exit.processStateSummary?.toString(Charsets.UTF_8)
        if (exit.reason == ApplicationExitInfo.REASON_CRASH) {
            val ours = written?.takeIf { kotlin.math.abs(it.time - exit.timestamp) < SAME_CRASH_MILLIS }
            // The one written down says more, and is the same crash.
            if (ours != null) return null
            return report(exit.timestamp, build, "exception", listOfNotNull(exit.description))
        }
        val lines = exit.traceInputStream?.use { it.readNBytesCompat(LARGEST_RECORD) }?.let(Tombstone::lines)
            ?: listOfNotNull(exit.description)
        return report(exit.timestamp, build, "native", lines)
    }

    /** In English whatever the app speaks: it is read by whoever looks for the cause. */
    private fun report(time: Long, build: String?, kind: String, lines: List<String>) = CrashReport(time, buildString {
        appendLine("Protracktor ${build ?: "(version not recorded)"}, crash ($kind)")
        appendLine(SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(Date(time)))
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
        lines.ifEmpty { listOf("Android kept no details.") }.forEach { appendLine(it) }
    }.trimEnd())

    private class Written(val time: Long, val build: String, val lines: List<String>)

    internal fun write(context: Context, build: String, thread: String, failure: Throwable, now: Long) {
        File(context.filesDir, EXCEPTION).writeText(
            "$now\n$build\nThread: $thread\n" + failure.stackTraceToString().take(LONGEST_EXCEPTION))
    }

    private fun parse(text: String): Written? {
        val lines = text.lines()
        val time = lines.firstOrNull()?.toLongOrNull() ?: return null
        return Written(time, lines.getOrElse(1) { "" }, lines.drop(2).dropLastWhile { it.isBlank() })
    }

    private fun build(context: Context): String = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        "${info.versionName} (${info.longVersionCode})"
    }.getOrDefault("unknown")

    private fun preferences(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    /** At most [most] bytes; a record longer than that is cut, and then not read. */
    private fun java.io.InputStream.readNBytesCompat(most: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (out.size() < most) {
            val got = read(buffer, 0, minOf(buffer.size, most - out.size()))
            if (got < 0) break
            out.write(buffer, 0, got)
        }
        return out.toByteArray()
    }
}
