// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.engine

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers

/**
 * The engine a host test plays with, since the native library is built for the phone only. It opens
 * whatever it is given, says nothing about it but its length, and plays until told that it has ended.
 *
 * It stands in for the native calls alone, so everything above them is the code the app runs: reading,
 * opening, measuring the volume, starting and moving to the next tune. Name it in a test's
 * `@Config(shadows = ...)`, and [reset] it before each test.
 */
@Implements(value = NativeEngine::class, isInAndroidSdk = false)
class ShadowNativeEngine {
    companion object {
        /** Names of the files opened, in order. A handle is a place in this list, counted from one. */
        val opened = CopyOnWriteArrayList<String>()

        /** Names of the tunes that have played to their end. */
        val ended: MutableSet<String> = ConcurrentHashMap.newKeySet()

        fun reset() { opened.clear(); ended.clear() }

        /** The real one loads the library. The object itself is still wanted. */
        @JvmStatic @Implementation
        fun __staticInitializer__() = ReflectionHelpers.setStaticField(NativeEngine::class.java, "INSTANCE",
            ReflectionHelpers.callConstructor(NativeEngine::class.java))

        @JvmStatic @Implementation
        fun nativeOpen(data: ByteArray, fileName: String, companionNames: Array<String>, companionData: Array<ByteArray>,
            vblank: Boolean, fromFirst: Boolean, errorOut: Array<String?>): Long {
            opened += fileName
            return opened.size.toLong()
        }

        @JvmStatic @Implementation fun nativeStart(handle: Long): Boolean = true
        @JvmStatic @Implementation fun nativeDescribe(handle: Long): String = "subsong\t0"
        @JvmStatic @Implementation fun nativeDurationSeconds(handle: Long): Double = 100.0
        @JvmStatic @Implementation fun nativeSubsongCount(handle: Long): Int = 1
        @JvmStatic @Implementation fun nativeIsFinished(handle: Long): Boolean = opened[handle.toInt() - 1] in ended
        @JvmStatic @Implementation fun nativeSampleRateNote(handle: Long): String = ""
        @JvmStatic @Implementation fun nativeBackendsFingerprint(): String = "host"
    }
}
