// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The record of the crash C159 was found from, in the shape Android hands it to the app. */
class TombstoneTest {
    @Test fun `the crash and the engine's other threads are named`() {
        assertEquals(listOf(
            "Signal: SIGABRT, SI_QUEUE",
            "Abort message: fdsan: double-close of file descriptor 126 detected",
            "Crashed thread: binder:20410_5",
            "  #00 7bcac libc.so (fdsan_error+572)",
            "  #01 4ee28 libbinder.so",
            "Also in the engine: DefaultDispatch",
            "  #00 de384 libc.so (read+4)",
            "  #01 404634 libprotracktor_engine.so (uade_atomic_read+104)",
        ), Tombstone.lines(record()))
    }

    @Test fun `what is not such a record is not read`() {
        assertNull(Tombstone.lines("native crash".toByteArray()))
        assertNull(Tombstone.lines(ByteArray(0)))
        val whole = record()
        assertNull(Tombstone.lines(whole.copyOf(whole.size - 5)))
    }

    companion object {
        fun record(): ByteArray = number(5, 20410) + number(6, 20569) +
            text(2, "google/panther") + fixed64(99) +
            message(10, number(1, 6), text(2, "SIGABRT"), text(4, "SI_QUEUE")) +
            text(14, "fdsan: double-close of file descriptor 126 detected") +
            message(16, number(1, 20410), message(2, number(1, 20410), text(2, "unk.protracktor"), frame(1, "/lib/libc.so", "epoll", 8))) +
            message(16, number(1, 20485), message(2, number(1, 20485), text(2, "DefaultDispatch"),
                frame(0xde384, "/lib/libc.so", "read", 4), frame(0x404634, "/app/lib/libprotracktor_engine.so", "uade_atomic_read", 104))) +
            message(16, number(1, 20569), message(2, number(1, 20569), text(2, "binder:20410_5"),
                frame(0x7bcac, "/lib/libc.so", "fdsan_error", 572), frame(0x4ee28, "/lib/libbinder.so", "", 0)))

        private fun frame(pc: Long, file: String, function: String, offset: Long) =
            message(4, number(1, pc), text(4, function), number(5, offset), text(6, file))

        private fun varint(value: Long): ByteArray {
            var left = value
            val out = mutableListOf<Byte>()
            while (left > 127) { out += ((left and 127) or 128).toByte(); left = left ushr 7 }
            return (out + left.toByte()).toByteArray()
        }
        private fun number(field: Int, value: Long) = varint(field * 8L) + varint(value)
        private fun fixed64(field: Int) = varint(field * 8L + 1) + ByteArray(8)
        private fun bytes(field: Int, body: ByteArray) = varint(field * 8L + 2) + varint(body.size.toLong()) + body
        private fun text(field: Int, value: String) = bytes(field, value.toByteArray())
        private fun message(field: Int, vararg parts: ByteArray) = bytes(field, parts.fold(ByteArray(0)) { all, part -> all + part })
    }
}
