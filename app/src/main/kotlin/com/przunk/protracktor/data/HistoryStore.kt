// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.data

import android.content.Context
import com.przunk.protracktor.player.HistoryPresentation
import com.przunk.protracktor.player.HistoryFilter
import com.przunk.protracktor.player.HistoryPage
import com.przunk.protracktor.player.HistoryPages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** A tune that was played, and when it last was. */
data class PlayedTrack(
    val trackId: String,
    val title: String,
    val subtitle: String,
    val fileName: String,
    val author: String,
    val sizeBytes: Long,
    val playedAt: Long,
    val playCount: Int,
    /** The starting tune's length and the file's count of tunes, 0 where unknown (B77). */
    val lengthMs: Long = 0,
    val subsongs: Int = 0,
)

/**
 * What has been played.
 *
 * The question it answers is "that tune two days ago, what was it" — not "audit this app". That is
 * what decides that it holds one row per track rather than one per play. **It forgets nothing**
 * (the owner, 2026-09-26): it used to keep the last 500 tunes, and a listener with more than that
 * found the rest gone. A row is a couple of hundred bytes; History shows it a hundred at a time.
 */
class HistoryStore(context: Context) {

    private val helper = ProtracktorDatabase.of(context)

    /**
     * Records a play, or moves an existing one to the top and counts it.
     *
     * The title and author are written every time rather than only on insert, because they improve:
     * a track is filed under its filename until it has been opened, and afterwards under the name
     * the tune calls itself. History should show the better one once it exists.
     */
    suspend fun record(
        trackId: String,
        title: String,
        subtitle: String,
        fileName: String,
        author: String,
        sizeBytes: Long,
        lengthMs: Long = 0,
        subsongs: Int = 0,
    ) = withContext(Dispatchers.IO) {
        val db = helper.writableDatabase
        db.transaction {
            execSQL(
                SchemaSql.PLAY_HISTORY_RECORD,
                arrayOf<Any>(
                    trackId, title, subtitle, fileName, author, sizeBytes,
                    System.currentTimeMillis(), trackId, lengthMs, subsongs,
                ),
            )
        }
    }

    /**
     * A length learnt after the play was recorded: UADE measures a tune nothing knew while it plays
     * (A50), and the list row should say it from then on (B77).
     */
    suspend fun learnLength(trackId: String, lengthMs: Long) = withContext(Dispatchers.IO) {
        if (lengthMs <= 0) return@withContext
        helper.writableDatabase.execSQL("UPDATE play_history SET duration_ms = ? WHERE track_id = ?", arrayOf<Any>(lengthMs, trackId))
    }

    /** [limit] tunes from [offset], most recently played first: one page of History. */
    suspend fun page(offset: Int, limit: Int): List<PlayedTrack> = withContext(Dispatchers.IO) {
        helper.readableDatabase.rawQuery(
            SchemaSql.PLAY_HISTORY_PAGE,
            arrayOf(limit.toString(), offset.toString()),
        ).use { row ->
            buildList {
                while (row.moveToNext()) {
                    add(
                        PlayedTrack(
                            trackId = row.getString(0),
                            title = row.getString(1),
                            subtitle = row.getString(2),
                            fileName = row.getString(3),
                            author = row.getString(4),
                            sizeBytes = row.getLong(5),
                            playedAt = row.getLong(6),
                            playCount = row.getInt(7),
                            lengthMs = row.getLong(8),
                            subsongs = row.getInt(9),
                        )
                    )
                }
            }
        }
    }

    /** How many tunes History holds. */
    suspend fun count(): Int = withContext(Dispatchers.IO) {
        helper.readableDatabase.rawQuery(SchemaSql.PLAY_HISTORY_COUNT, null).use { row ->
            if (row.moveToFirst()) row.getInt(0) else 0
        }
    }

    /** Nonblank phrases scan one cursor snapshot, retaining at most two hundred matched rows. */
    internal suspend fun read(query: String, wanted: Int): HistoryPage<PlayedTrack> = withContext(Dispatchers.IO) {
        val phrase = query.trim()
        if (phrase.isEmpty()) {
            val total = count()
            val shown = HistoryPages.clamp(wanted, total)
            return@withContext HistoryPage(total, shown, page(HistoryPages.offset(shown, total), HistoryPages.SIZE))
        }
        val readContext = currentCoroutineContext()
        helper.readableDatabase.rawQuery(SchemaSql.PLAY_HISTORY_ROWS, null).use { cursor ->
            val matches = sequence {
                while (cursor.moveToNext()) {
                    readContext.ensureActive()
                    val title = cursor.getString(1)
                    val fileName = cursor.getString(3)
                    val author = cursor.getString(4)
                    if (HistoryFilter.matches(phrase, title, author, fileName)) yield(PlayedTrack(
                        trackId = cursor.getString(0), title = title, subtitle = cursor.getString(2),
                        fileName = fileName, author = author, sizeBytes = cursor.getLong(5),
                        playedAt = cursor.getLong(6), playCount = cursor.getInt(7),
                        lengthMs = cursor.getLong(8), subsongs = cursor.getInt(9),
                    ))
                }
            }
            HistoryFilter.page(matches, wanted)
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        helper.writableDatabase.delete("play_history", null, null)
        Unit
    }

    /** Qualification never changes recency or counts, including playback started in History. */
    suspend fun qualify(trackId: String) = withContext(Dispatchers.IO) {
        helper.writableDatabase.execSQL(
            "UPDATE play_history SET listened = 1 WHERE track_id = ? AND listened = 0",
            arrayOf(trackId),
        )
    }

    /** How many tunes have been listened to, in any archive. */
    suspend fun listenedCount(): Int = withContext(Dispatchers.IO) {
        helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM play_history WHERE listened = 1", null).use { row ->
            if (row.moveToFirst()) row.getInt(0) else 0
        }
    }

    suspend fun listenedAmong(ids: Set<String>): Set<String> =
        presentationAmong(ids).filterValues { it.listened }.keys

    suspend fun presentationAmong(ids: Set<String>): Map<String, HistoryPresentation> = withContext(Dispatchers.IO) {
        buildMap {
            // Stay below SQLite's bind limit even for a large Browse folder or Random record.
            for (batch in ids.chunked(500)) {
                val slots = batch.joinToString(",") { "?" }
                helper.readableDatabase.rawQuery(
                    "SELECT track_id, title, file_name, listened, duration_ms FROM play_history WHERE track_id IN ($slots)",
                    batch.toTypedArray(),
                ).use { rows ->
                    while (rows.moveToNext()) {
                        val title = rows.getString(1).trim().takeUnless { it == rows.getString(2) }.orEmpty()
                        put(rows.getString(0), HistoryPresentation(title, rows.getInt(3) != 0, rows.getLong(4)))
                    }
                }
            }
        }
    }
}
