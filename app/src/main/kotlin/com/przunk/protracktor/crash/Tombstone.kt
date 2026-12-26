// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.crash

/**
 * What matters of Android's record of a native crash, as lines to be read.
 *
 * The record is a protocol buffer (`debuggerd/proto/tombstone.proto`), megabytes of it memory and
 * registers. A handful of fields is wanted, so they are picked out here rather than with a library.
 * Unknown fields are passed over, which is how the format is meant to grow.
 */
internal object Tombstone {
    /** The library whose threads are worth naming beside the one that crashed. */
    private const val ENGINE = "libprotracktor_engine.so"
    private const val FRAMES = 16
    private const val OTHERS = 4
    private const val OTHER_FRAMES = 8

    /**
     * The lines of [bytes], or null when it is not such a record.
     *
     * **The other threads that were in the engine too**, because the one that crashes may be the
     * victim: the crash C159 was found from is on a thread of the system's, and what gave the cause
     * away was the tune being measured beside it.
     */
    fun lines(bytes: ByteArray): List<String>? = runCatching {
        var tid = -1L
        var signal: String? = null
        var abort: String? = null
        val causes = mutableListOf<String>()
        val threads = mutableListOf<CrashedThread>()
        Fields(bytes).forEach { number, value, body ->
            when (number) {
                6 -> tid = value
                10 -> body?.let { signal = signal(it) }
                14 -> abort = body?.text()
                15 -> body?.let { cause -> Fields(cause).forEach { n, _, b -> if (n == 1 && b != null) causes += b.text() } }
                16 -> body?.let { entry -> Fields(entry).forEach { n, _, b -> if (n == 2 && b != null) threads += thread(b) } }
            }
        }
        if (threads.isEmpty() && signal == null) return null
        buildList {
            signal?.let { add("Signal: $it") }
            abort?.takeIf { it.isNotBlank() }?.let { add("Abort message: ${it.trim()}") }
            causes.forEach { add("Cause: $it") }
            val crashed = threads.firstOrNull { it.id == tid }
            crashed?.let { addAll(it.lines("Crashed thread", FRAMES)) }
            threads.filter { it !== crashed && it.frames.any { frame -> ENGINE in frame } }.take(OTHERS)
                .forEach { addAll(it.lines("Also in the engine", OTHER_FRAMES)) }
        }
    }.getOrNull()

    private class CrashedThread(val id: Long, val name: String, val frames: List<String>) {
        fun lines(title: String, most: Int) = listOf("$title: $name") + frames.take(most)
    }

    private fun signal(bytes: ByteArray): String {
        var name = ""
        var code = ""
        Fields(bytes).forEach { number, _, body ->
            when (number) { 2 -> name = body?.text().orEmpty(); 4 -> code = body?.text().orEmpty() }
        }
        return listOf(name, code).filter { it.isNotBlank() }.joinToString(", ")
    }

    private fun thread(bytes: ByteArray): CrashedThread {
        var id = 0L
        var name = ""
        val frames = mutableListOf<String>()
        Fields(bytes).forEach { number, value, body ->
            when (number) {
                1 -> id = value
                2 -> name = body?.text().orEmpty()
                4 -> body?.let { frames += frame(frames.size, it) }
            }
        }
        return CrashedThread(id, name, frames)
    }

    private fun frame(index: Int, bytes: ByteArray): String {
        var pc = 0L
        var function = ""
        var offset = 0L
        var file = ""
        Fields(bytes).forEach { number, value, body ->
            when (number) {
                1 -> pc = value
                4 -> function = body?.text().orEmpty()
                5 -> offset = value
                6 -> file = body?.text().orEmpty()
            }
        }
        val where = file.substringAfterLast('/')
        val what = if (function.isEmpty()) "" else " ($function+$offset)"
        return "  #%02d %x %s%s".format(java.util.Locale.ROOT, index, pc, where, what)
    }

    private fun ByteArray.text() = toString(Charsets.UTF_8)

    /** The fields of one message in order: a number's value, or the bytes of anything longer. */
    private class Fields(private val bytes: ByteArray) {
        private var at = 0

        inline fun forEach(field: (number: Int, value: Long, body: ByteArray?) -> Unit) {
            while (at < bytes.size) {
                val tag = varint()
                val number = (tag ushr 3).toInt()
                when ((tag and 7).toInt()) {
                    0 -> field(number, varint(), null)
                    1 -> skip(8)
                    2 -> {
                        val length = varint()
                        require(length in 0..(bytes.size - at).toLong()) { "cut short" }
                        val from = at
                        at += length.toInt()
                        field(number, 0, bytes.copyOfRange(from, at))
                    }
                    5 -> skip(4)
                    else -> error("not a protocol buffer")
                }
            }
        }

        fun skip(count: Int) {
            require(bytes.size - at >= count) { "cut short" }
            at += count
        }

        fun varint(): Long {
            var value = 0L
            var shift = 0
            while (true) {
                val next = bytes[at++].toLong()
                value = value or ((next and 0x7f) shl shift)
                if (next >= 0) return value
                shift += 7
                require(shift < 64) { "not a number" }
            }
        }
    }
}
