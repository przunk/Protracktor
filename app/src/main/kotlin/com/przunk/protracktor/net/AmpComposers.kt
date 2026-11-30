// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.net

/**
 * **Who wrote an AMP module, as Browse groups it** (B70, 2026-11-24).
 *
 * AMP's folders are only where its download routine finds a file: a composer's modules can sit in
 * someone else's folder, one composer can have several folders, and co-authors were never shown.
 * Since 2026-11-22 AMP's daily map names every module's composers with AMP's own ids, at our request.
 *
 * Ids, not names, decide who is who: 1,180 names belong to more than one person in AMP (two
 * Powerslaves, four Marks). Such a composer is labelled with the folder AMP itself files their
 * modules under when it extends the name -- "Powerslave(UK)", "Mark(NL)". Where no folder tells them
 * apart, the one with more than [MAJORITY] times the modules of the next keeps the bare name, because
 * "Brainiac" with 177 modules should not wear a number for a namesake with four; the others, or all
 * when nobody stands out so, are told apart by AMP's id: "Brainiac (AMP 790)". A name nobody else
 * has stays as it is.
 * A module by several composers goes under all of their labels together, "Monty & Superbee", the way
 * Modland files a coop -- in alphabetical order, because AMP lists a pair in either order from one
 * module to the next, and each order would have been a group of its own.
 */
class AmpComposers private constructor(private val labels: Map<Long, String>) {
    /** The label Browse groups [ids] under; null when there are none (an old map), and the folder decides. */
    fun labelOf(ids: List<Long>): String? =
        ids.mapNotNull { labels[it] }.takeIf { it.isNotEmpty() }?.distinct()
            ?.sortedWith(String.CASE_INSENSITIVE_ORDER.thenBy { it })?.joinToString(" & ")

    /** Fed every module once, in a first pass over the map; then [build]. */
    class Builder {
        private val names = HashMap<Long, String>()
        private val soleFolders = HashMap<Long, HashMap<String, Int>>()
        private val modules = HashMap<Long, Int>()

        fun add(composers: List<Pair<Long, String>>, folder: String) {
            composers.forEach { (id, name) -> names[id] = name; modules.merge(id, 1, Int::plus) }
            if (composers.size == 1) {
                val counts = soleFolders.getOrPut(composers[0].first) { HashMap() }
                counts[folder] = (counts[folder] ?: 0) + 1
            }
        }

        fun build(): AmpComposers {
            val labels = HashMap<Long, String>(names.size)
            names.entries.groupBy({ it.value }, { it.key }).forEach { (name, ids) ->
                if (ids.size == 1) { labels[ids[0]] = name; return@forEach }
                // Shared: AMP's own folder that extends the name, used by one of them only.
                val byFolder = ids.associateWith { id -> folderLabel(id, name) }
                val taken = byFolder.values.filterNotNull().groupingBy { it }.eachCount()
                val unresolved = ids.filter { id -> byFolder[id].let { it == null || taken.getValue(it) > 1 } }
                val bare = keepsBareName(unresolved)
                ids.forEach { id ->
                    labels[id] = when {
                        id !in unresolved -> byFolder.getValue(id)!!
                        id == bare -> name
                        else -> "$name (AMP $id)"
                    }
                }
            }
            // A folder label can be someone else's real name ("Axis(PL)" written as a name): two
            // people under one label is the merge this class exists to stop, so the folder-made one
            // gives way to the id.
            labels.entries.groupBy({ it.value }, { it.key }).values.filter { it.size > 1 }.forEach { clash ->
                clash.filter { labels[it] != names[it] }.forEach { id -> labels[id] = "${names.getValue(id)} (AMP $id)" }
            }
            return AmpComposers(labels)
        }

        /** Who of [namesakes] goes by the name alone: the only one, or one with a clear majority. */
        private fun keepsBareName(namesakes: List<Long>): Long? {
            val most = namesakes.sortedByDescending { modules[it] ?: 0 }
            val first = most.firstOrNull() ?: return null
            val next = most.getOrNull(1) ?: return first
            return first.takeIf { (modules[first] ?: 0) > MAJORITY * (modules[next] ?: 0) }
        }

        private fun folderLabel(id: Long, name: String): String? =
            soleFolders[id]?.entries?.sortedByDescending { it.value }?.map { it.key }
                ?.firstOrNull { it.length > name.length && it.startsWith(name, ignoreCase = true) }
    }

    private companion object {
        const val MAJORITY = 3
    }
}
