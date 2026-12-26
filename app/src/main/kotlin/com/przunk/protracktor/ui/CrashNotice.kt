// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.przunk.protracktor.R
import com.przunk.protracktor.crash.CrashReport
import com.przunk.protracktor.crash.CrashReports
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** After a crash, at the next start: when it was, and its report to copy (C159). Asked once per crash. */
@Composable
internal fun CrashNotice() {
    val context = LocalContext.current
    var report by remember { mutableStateOf<CrashReport?>(null) }
    LaunchedEffect(Unit) { read({ CrashReports.unseen(context) }) { report = it } }
    report?.let {
        CrashDialog(it,
            onCopy = { CrashReports.markSeen(context, it); context.copyReport(it); report = null },
            onClose = { CrashReports.markSeen(context, it); report = null })
    }
}

@Composable
internal fun CrashDialog(report: CrashReport, onCopy: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        icon = { Icon(PlayerIcons.Warning, contentDescription = null) },
        title = { Text(stringResource(R.string.crash_title)) },
        text = { Text(stringResource(R.string.crash_body, report.moment())) },
        confirmButton = {
            TextButton(onClick = onCopy, modifier = Modifier.testTag("crash-copy")) { Text(stringResource(R.string.action_copy_report)) }
        },
        dismissButton = {
            TextButton(onClick = onClose, modifier = Modifier.testTag("crash-close")) { Text(stringResource(R.string.action_close)) }
        },
    )
}

/** The last crash there is a record of, once it has been read. */
@Composable
internal fun rememberLastCrash(): CrashReport? {
    val context = LocalContext.current
    return produceState<CrashReport?>(null) { read({ CrashReports.last(context) }) { value = it } }.value
}

/** Reads off the main thread and hands over on it: what is handed over opens a window. */
private suspend fun read(from: () -> CrashReport?, to: (CrashReport?) -> Unit) {
    val report = withContext(Dispatchers.IO) { from() }
    withContext(Dispatchers.Main) { to(report) }
}

/** Settings → About; no row where there was no crash. */
@Composable
internal fun LastCrashRow(report: CrashReport, onCopy: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_last_crash)) },
        supportingContent = { Text(report.moment(), style = MaterialTheme.typography.bodySmall) },
        leadingContent = { Icon(PlayerIcons.Warning, contentDescription = null) },
        trailingContent = {
            LabelledAction(icon = PlayerIcons.Copy, label = stringResource(R.string.action_copy_report), slim = true, onClick = onCopy)
        },
    )
}

private fun CrashReport.moment(): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))

internal fun Context.copyReport(report: CrashReport) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Protracktor", report.text))
    // From Android 13 the system shows what was copied by itself.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(this, R.string.notice_report_copied, Toast.LENGTH_SHORT).show()
}
