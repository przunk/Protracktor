// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.player

import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import java.util.function.BooleanSupplier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.coroutineContext

/** Keep an opened decoder caller-private until its cancellable preparation can be adopted. */
internal suspend fun <T> AutoCloseable.prepareOrClose(prepare: suspend () -> T): T = try {
    prepare().also { coroutineContext.ensureActive() }
} catch (failure: Throwable) {
    close()
    throw failure
}

/** Serialise each kind of measurement separately so playback never waits for a full scan. */
internal class LoudnessPreparation(
    private val cache: LoudnessProfiles,
    private val revision: () -> String,
    private val measure: (ByteArray, String, List<Pair<String, ByteArray>>, Int, Int, Boolean, BooleanSupplier?) -> DoubleArray?,
) {
    private val mutex=Mutex()
    // Its own lock: a whole song takes seconds, and the next tune's twenty-second preparation must not
    // wait behind it.
    private val wholeMutex=Mutex()

    /**
     * **The whole song's profile** for [subsong] (an actual index), cached like a prefix's; a stored one
     * that already covers the whole song is used as it is. Null when it cannot be measured.
     */
    suspend fun whole(bytes: ByteArray, name: String, companions: List<Pair<String,ByteArray>>,
        subsong: Int, width: Int, vblank: Boolean = false): LoudnessProfile? {
        if (subsong<0) return null
        val base=LoudnessProfiles.contentKey(bytes,name,companions,revision(),vblank)
        val key=LoudnessProfiles.key(base,subsong,width)
        return wholeMutex.withLock {
            coroutineContext.ensureActive()
            cache.read(key)?.takeIf { it.complete }?.let { return@withLock it }
            val work=coroutineContext
            val values=try { measure(bytes,name,companions,subsong,width,vblank,BooleanSupplier { !work.isActive }) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { null }
            coroutineContext.ensureActive()
            if (values?.getOrNull(4) != subsong.toDouble()) return@withLock null
            LoudnessProfile.fromNative(values)?.let { cache.write(key,it) }
        }
    }
    data class Prepared(val base: String, val profile: LoudnessProfile?)
    /** Worker thread only. A negative subsong means the decoder's actual initial audible tune. */
    suspend fun prepare(bytes: ByteArray, name: String, companions: List<Pair<String,ByteArray>>,
        subsong: Int, width: Int, vblank: Boolean = false): Prepared {
        val base=LoudnessProfiles.contentKey(bytes,name,companions,revision(),vblank)
        // The -1 alias only skips repeated warming. Audible playback always asks its actual index.
        val key=LoudnessProfiles.key(base,subsong,width)
        // **A known profile waits for nobody**: the lock is for measuring. Next onto a tune measured ahead
        // stood behind the measuring of the ones after it (C155).
        cache.read(key)?.let { return Prepared(base,it) }
        return mutex.withLock {
            coroutineContext.ensureActive()
            // Asked again: it may have been measured while this waited.
            cache.read(key)?.let { return@withLock Prepared(base,it) }
            val values=try { measure(bytes,name,companions,subsong,width,vblank,null) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { null }
            coroutineContext.ensureActive()
            val profile=LoudnessProfile.fromNative(values)
            val actual=values?.getOrNull(4)?.takeIf { it.isFinite() && it >= 0 && it <= 65535 && it % 1.0 == 0.0 }?.toInt()
            if (profile != null && actual != null) {
                cache.write(LoudnessProfiles.key(base,actual,width),profile)
                if (subsong<0) cache.write(LoudnessProfiles.key(base,-1,width),profile)
            }
            Prepared(base,profile.takeIf { subsong<0 || actual==subsong })
        }
    }
}
