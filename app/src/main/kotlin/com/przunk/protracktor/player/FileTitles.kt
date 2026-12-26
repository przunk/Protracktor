// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What a file says of itself: blank and 0 where it says nothing. */
data class FileTitle(val title: String, val author: String = "", val lengthMs: Long = 0, val subsongs: Int = 0)

/**
 * Browse's rows whose file is on the phone and whose title is still the file's name, in the order they
 * stand in (B85). Not the names only UADE plays: it starts a program for each file, some 160 ms, and most
 * of those files hold no title.
 */
internal fun BrowseState.untitledOnPhone(): List<TrackRef> =
    if (cachedHere.isEmpty()) emptyList()
    else (tracks + below?.tracks.orEmpty()).filter {
        it.id in cachedHere && it.title == it.fileNameOrTitle && !SupportedFormats.needsUade(it.fileNameOrTitle)
    }

/**
 * Which file is open for its title, written down where the end of the app does not reach it (B85).
 *
 * A damaged file can take its decoder down, and the app with it. Played, it does that once, to somebody
 * who pressed it. A list would do it each time its folder is opened, and the open playlist at every start
 * of the app (C160), with nothing to say which file it is. So a name still in [file] at the next start is a
 * file not to be opened for a list again.
 *
 * **One at a time**, whoever asks: there is one name to write, and two files open at once could leave the
 * wrong one behind.
 */
internal class OpenForTitle(private val file: File) {
    private val one = Mutex()

    suspend fun <T> marking(id: String, open: suspend () -> T): T = one.withLock {
        withContext(Dispatchers.IO) { runCatching { file.writeText(id) } }
        try {
            open()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { file.delete() }
        }
    }

    /** The file the app did not come back from, told once. */
    suspend fun leftBehind(): String? = withContext(Dispatchers.IO) {
        runCatching { file.readText().ifBlank { null } }.getOrNull().also { file.delete() }
    }
}

/**
 * Reads the titles of listed tunes whose files are on the phone, without playing them (B85).
 *
 * One file at a time and in the order of the list. **It follows the list instead of starting over with
 * it**: each file is picked from what is on the screen by then, so a folder left behind is dropped, and in
 * a folder being fetched, where files land one after another, none calls off the reading of the last.
 *
 * It gives way to a tune being opened, which somebody is waiting for.
 *
 * No Android and no decoder here, so the order, the stopping and the remembering are JVM tests.
 * Main-thread API, like everything that holds the lists.
 */
internal class FileTitles(
    /** Which of these tunes need no reading: a title is known, or that their file has none. */
    private val known: suspend (List<String>) -> Set<String>,
    /** Opens one file; null when it cannot be read or nothing plays it. */
    private val read: suspend (TrackRef) -> FileTitle?,
    private val keep: suspend (Map<String, FileTitle>) -> Unit,
    /** Told which tunes have a title now, before the lists hear of it through [revision]. */
    private val learned: (Set<String>) -> Unit,
    /** Whether a tune is being opened to be played. */
    private val opening: StateFlow<Boolean>,
    private val elapsedRealtime: () -> Long,
    private val failed: (Throwable) -> Unit,
) {
    private data class Wanted(val rows: List<TrackRef> = emptyList(), val forgotten: Int = 0)
    private val wanted = MutableStateFlow(Wanted())

    private val changes = MutableStateFlow(0)
    /** Moves on when more is known than before, or less. */
    val revision: StateFlow<Int> = changes.asStateFlow()

    /** Tunes [known] has answered for in this session, and those there is nothing more to ask about. */
    private val asked = HashSet<String>()
    private val settled = HashSet<String>()
    /** Files that would not be read, left alone while they stay listed. One that goes and comes back is tried again. */
    private val unreadable = HashSet<String>()

    /** Reads what [rows] still lack, for as long as the caller lives. */
    suspend fun follow(rows: Flow<List<TrackRef>>): Unit = coroutineScope {
        launch { rows.collect { listed -> wanted.update { it.copy(rows = listed) } } }
        // A state flow tells a busy reader only of the newest list, and what it holds by now is read below.
        wanted.collect {
            while (true) {
                val listed = wanted.value.rows
                if (unreadable.isNotEmpty()) unreadable.retainAll(listed.mapTo(HashSet()) { it.id })
                val unread = listed.filter(::waits)
                if (unread.isEmpty()) break
                val unasked = unread.map { it.id }.filterNot(asked::contains)
                if (unasked.isEmpty()) gather()
                else {
                    val before = wanted.value.forgotten
                    val answer = trying(emptySet()) { known(unasked) }
                    // An answer from before [forget] speaks of what is gone, so it is asked for again.
                    if (wanted.value.forgotten == before) {
                        settled += answer
                        asked += unasked
                    }
                }
            }
        }
    }

    private fun waits(track: TrackRef) = track.id !in settled && track.id !in unreadable

    /** Reads for [GATHER_MILLIS], then says what it found, all at once. */
    private suspend fun gather() {
        opening.first { !it }
        val found = LinkedHashMap<String, FileTitle>()
        val from = elapsedRealtime()
        do {
            val next = wanted.value.rows.firstOrNull { waits(it) && it.id in asked } ?: break
            when (val file = trying(null) { read(next) }) {
                null -> unreadable += next.id
                else -> { settled += next.id; found[next.id] = file }
            }
        } while (!opening.value && elapsedRealtime() - from < GATHER_MILLIS)
        if (found.isEmpty() || !trying(false) { keep(found); true }) return
        learned(found.filterValues { it.title.isNotBlank() }.keys)
        changes.value++
    }

    /** What was read is gone, so it is read again wherever its file is still there. */
    fun forget() {
        asked.clear()
        settled.clear()
        unreadable.clear()
        wanted.update { it.copy(forgotten = it.forgotten + 1) }
        changes.value++
    }

    private suspend fun <T> trying(otherwise: T, work: suspend () -> T): T = try {
        work()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        failed(error)
        otherwise
    }

    companion object {
        /**
         * How long titles are gathered before the lists show them. A file takes a few milliseconds, so a
         * screenful comes at once, and one that takes long keeps the others waiting no longer than this.
         */
        const val GATHER_MILLIS = 250L
    }
}
