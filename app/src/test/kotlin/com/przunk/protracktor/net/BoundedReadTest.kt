// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BoundedReadTest {
    @Test
    fun `exact budget succeeds and overflow consumes at most one extra byte`() {
        val source = byteArrayOf(1, 2, 3, 4)
        assertArrayEquals(source, source.inputStream().readWithin(4))
        val input = source.inputStream()
        assertThrows(ReadLimitExceeded::class.java) { input.readWithin(2) }
        assertEquals(1, input.available())
    }
}
