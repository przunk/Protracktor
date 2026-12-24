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
 * whatever it is given, says of it only its length and what a test had it say, and plays until told that
 * it has ended.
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

        /** The titles files hold, by name. One not here holds none. */
        val titles = ConcurrentHashMap<String, String>()

        /** Files of several tunes, by name: how many, and the one it starts at, counted from zero. */
        val songs = ConcurrentHashMap<String, Pair<Int, Int>>()

        /** Names of the files asked to open at their first tune, wherever they start (C157). */
        val fromFirst: MutableSet<String> = ConcurrentHashMap.newKeySet()

        /** Told the name of each file as it is opened, on the thread that opens it. */
        @Volatile var opening: (String) -> Unit = {}

        /** Names of the files that have been started, in order: opened to be heard, not only to be asked. */
        val started = CopyOnWriteArrayList<String>()

        /** The tunes moved to inside files, in order. */
        val selected = CopyOnWriteArrayList<Int>()

        fun reset() { listOf(opened, started, ended, fromFirst, selected).forEach { it.clear() }; titles.clear(); songs.clear(); opening = {} }

        private fun name(handle: Long) = opened[handle.toInt() - 1]

        /** The real one loads the library. The object itself is still wanted. */
        @JvmStatic @Implementation
        fun __staticInitializer__() = ReflectionHelpers.setStaticField(NativeEngine::class.java, "INSTANCE",
            ReflectionHelpers.callConstructor(NativeEngine::class.java))

        @JvmStatic @Implementation
        fun nativeOpen(data: ByteArray, fileName: String, companionNames: Array<String>, companionData: Array<ByteArray>,
            vblank: Boolean, fromFirst: Boolean, errorOut: Array<String?>): Long {
            opening(fileName)
            if (fromFirst) this.fromFirst += fileName
            synchronized(opened) { opened += fileName; return opened.size.toLong() }
        }

        @JvmStatic @Implementation fun nativeStart(handle: Long): Boolean { started += name(handle); return true }
        @JvmStatic @Implementation fun nativeDescribe(handle: Long): String {
            val start = songs[name(handle)]?.second ?: 0
            return listOfNotNull(titles[name(handle)]?.let { "title\t$it" }, "subsong\t${if (name(handle) in fromFirst) 0 else start}",
                "start_subsong\t$start").joinToString("\n")
        }
        /** A file of several tunes does not know how long they are, as a SID does not. */
        @JvmStatic @Implementation fun nativeDurationSeconds(handle: Long): Double = if (songs.containsKey(name(handle))) 0.0 else 100.0
        @JvmStatic @Implementation fun nativeSubsongCount(handle: Long): Int = songs[name(handle)]?.first ?: 1
        @JvmStatic @Implementation fun nativeSelectSubsong(handle: Long, index: Int) { selected += index }
        @JvmStatic @Implementation fun nativeIsFinished(handle: Long): Boolean = name(handle) in ended
        @JvmStatic @Implementation fun nativeClose(handle: Long) = Unit
        @JvmStatic @Implementation fun nativeSampleRateNote(handle: Long): String = ""
        @JvmStatic @Implementation fun nativeBackendsFingerprint(): String = "host"
    }
}
