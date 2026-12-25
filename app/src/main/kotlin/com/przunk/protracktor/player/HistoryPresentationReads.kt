// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Reads only shown IDs; stale reads cannot restore cleared marks or learned titles. */
internal class HistoryPresentationReads(
    scope: CoroutineScope,
    ids: Flow<Set<String>>,
    revision: StateFlow<HistoryWrites.Revision>,
    /** Moves on when titles have been read out of files (B85), and what is shown is asked again. */
    titles: Flow<Int> = flowOf(0),
    query: suspend (Set<String>) -> Map<String, HistoryPresentation>,
    show: (Map<String, HistoryPresentation>) -> Unit,
    failed: (Throwable) -> Unit,
) {
    init {
        scope.launch {
            var shown = emptyMap<String, HistoryPresentation>()
            combine(ids.distinctUntilChanged(), revision, titles) { wanted, version, _ -> wanted to version }
                .collectLatest { (wanted, version) ->
                    shown = if (version.clearing) emptyMap() else shown.filterKeys { it in wanted }
                    show(shown)
                    if (version.clearing || wanted.isEmpty()) return@collectLatest
                    try {
                        val found = query(wanted)
                        currentCoroutineContext().ensureActive()
                        if (version == revision.value) {
                            shown = found
                            show(shown)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        failed(error)
                    }
                }
        }
    }
}
