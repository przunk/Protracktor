// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.net

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException

internal class ReadLimitExceeded : IOException("File exceeds the remaining byte budget")

internal inline fun <T> allowReadFailure(read: () -> T): T? = try {
    read()
} catch (limit: ReadLimitExceeded) {
    throw limit
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

internal fun InputStream.readWithin(maxBytes: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val remaining = maxBytes - output.size()
        val count = read(buffer, 0, minOf(buffer.size - 1, remaining) + 1)
        if (count < 0) return output.toByteArray()
        if (count > remaining) throw ReadLimitExceeded()
        output.write(buffer, 0, count)
    }
}
