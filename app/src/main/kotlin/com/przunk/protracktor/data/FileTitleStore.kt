// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.data

import android.content.Context
import com.przunk.protracktor.player.FileTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What files on the phone said of themselves when a list asked (B85); [SchemaSql] has the why of each column. */
class FileTitleStore(context: Context) {

    private val helper = ProtracktorDatabase.of(context)

    /** Which of [ids] this set of [decoders] has read already, whether or not it found a title. */
    suspend fun readAmong(ids: Collection<String>, decoders: Int): Set<String> = withContext(Dispatchers.IO) {
        buildSet { rows(ids) { row -> if (row.getInt(5) == decoders) add(row.getString(0)) } }
    }

    /** What is known of [ids]; a file nobody has read is absent. */
    suspend fun among(ids: Collection<String>): Map<String, FileTitle> = withContext(Dispatchers.IO) {
        buildMap {
            rows(ids) { row ->
                put(row.getString(0), FileTitle(row.getString(1), row.getString(2), row.getLong(3), row.getInt(4)))
            }
        }
    }

    suspend fun keep(found: Map<String, FileTitle>, decoders: Int) = withContext(Dispatchers.IO) {
        helper.writableDatabase.transaction {
            for ((id, file) in found) {
                execSQL(
                    "INSERT OR REPLACE INTO file_titles (track_id, title, author, duration_ms, subsongs, decoders) VALUES (?, ?, ?, ?, ?, ?)",
                    arrayOf<Any>(id, file.title, file.author, file.lengthMs, file.subsongs, decoders),
                )
            }
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        helper.writableDatabase.execSQL("DELETE FROM file_titles")
    }

    private fun rows(ids: Collection<String>, each: (android.database.Cursor) -> Unit) {
        // SQLite's limit on bound arguments is 999 on older phones.
        for (chunk in ids.distinct().chunked(500)) {
            helper.readableDatabase.rawQuery(
                "SELECT track_id, title, author, duration_ms, subsongs, decoders FROM file_titles " +
                    "WHERE track_id IN (${chunk.joinToString(",") { "?" }})",
                chunk.toTypedArray(),
            ).use { row -> while (row.moveToNext()) each(row) }
        }
    }
}
