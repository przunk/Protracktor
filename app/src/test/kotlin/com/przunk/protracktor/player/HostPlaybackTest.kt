// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.player

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.przunk.protracktor.Appearance
import com.przunk.protracktor.data.ProtracktorDatabase
import com.przunk.protracktor.engine.ShadowNativeEngine
import com.przunk.protracktor.net.RemoteFiles
import java.io.File
import java.time.Duration
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers

/** Leaves [bytes] in the app's cache, as a download of [url] does. */
internal fun PlaybackController.keepDownload(url: String, bytes: ByteArray) =
    ReflectionHelpers.callInstanceMethod<File>(ReflectionHelpers.getField<RemoteFiles>(this, "remoteFiles"), "fileFor",
        ReflectionHelpers.ClassParameter.from(String::class.java, url)).writeBytes(bytes)

/**
 * The real controller playing on a computer, down to the native calls: [ShadowNativeEngine] answers for the
 * engine, and [files] for the network and the phone's documents.
 */
@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [29], application = Application::class, qualifiers = "en", shadows = [ShadowNativeEngine::class])
abstract class HostPlaybackTest {
    protected val app get() = ApplicationProvider.getApplicationContext<Application>()
    protected lateinit var controller: PlaybackController
    protected val now get() = controller.state.value

    /** Names of the files asked of the network, in order, whether ahead or for playing. */
    protected val reads: MutableList<String> = Collections.synchronizedList(mutableListOf<String>())
    /** A file that waits here is on its way for as long as the test says. */
    protected val gates = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    protected val missing: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** What a download of [url] is called in a test. */
    protected open fun nameOf(url: String): String = url.substringAfterLast('/')

    /** The app's own way to files, with the network answered by [contents]. */
    internal open inner class Files(private val real: TrackFiles.Access) : TrackFiles.Access by real {
        override suspend fun fetch(url: String): ByteArray? {
            val name = nameOf(url)
            reads += name
            gates[name]?.await()
            return if (name in missing) null else contents(name)
        }
        override suspend fun fetchBounded(url: String, maxBytes: Int) = fetch(url)
        override fun usfLibraryNames(bytes: ByteArray) =
            if (bytes.contentEquals(contents("logo.miniusf"))) listOf("game.usflib") else emptyList()
    }
    internal open fun files(real: TrackFiles.Access): TrackFiles.Access = Files(real)

    @Before fun start() {
        // The app's own, given at installation; without it nothing here may listen for unplugged headphones.
        shadowOf(app).grantPermissions("${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        Appearance.selectCacheAhead(app, CacheAhead.OFF)
        forget()
        launch()
    }

    @After fun stop() {
        close()
        forget()
        ProtracktorDatabase.of(app).close()
    }

    /** The app as it starts, with nothing opened yet. */
    protected fun launch() {
        ShadowNativeEngine.reset()
        reads.clear()
        controller = PlaybackController.get(app)
        await { now.restored && controller.browse.value.knowsWhatIsHeld }
        val real = ReflectionHelpers.getField<TrackFiles.Access>(controller, "trackFileAccess")
        // The read-ahead asks the field each time, so it goes through these too.
        ReflectionHelpers.setField(controller, "trackFiles", TrackFiles(files(real), Dispatchers.IO) {})
    }

    /** The app as it ends; what it wrote stays. */
    protected fun close() {
        val scope = ReflectionHelpers.getField<CoroutineScope>(controller, "scope")
        scope.cancel()
        await { scope.coroutineContext[Job]!!.isCompleted }
        controller.release()
        ReflectionHelpers.getField<ExecutorCoroutineDispatcher>(controller, "backgroundWork").close()
        ReflectionHelpers.getField<ExecutorCoroutineDispatcher>(controller, "scanWork").close()
        ReflectionHelpers.setStaticField(PlaybackController::class.java, "instance", null)
    }

    /** The database is one for the whole run, and what is played or listed here is no other test's business. */
    private fun forget() = ProtracktorDatabase.of(app).writableDatabase.run {
        for (table in listOf("play_history", "file_titles", "learned_lengths")) delete(table, null, null)
    }

    protected fun contents(name: String): ByteArray =
        (if (name.endsWith("usf") || name.endsWith("usflib")) "PSF!" else "tune").encodeToByteArray() + name.encodeToByteArray()

    protected fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000L
        while (System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(2)
        }
        throw IllegalStateException("not reached: ${now.current?.title} playing=${now.playing} loading=${now.loadingTrack} said=${now.message?.text} " +
            "titles=${now.learnedTitles} reads=$reads held=${held()} opened=${ShadowNativeEngine.opened}", failure())
    }

    /** Lets [ms] pass on the main thread's clock, which otherwise stands still. */
    protected fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** Lets everything that wants to happen by itself happen, for a test that says nothing did. */
    protected fun settle() = repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(2) }

    /** What the player's own work ran into. It is caught and logged, so a test has to look there. */
    private fun failure(): Throwable? = ShadowLog.getLogsForTag("Protracktor").mapNotNull { it.throwable }.lastOrNull()

    protected fun track(name: String) = TrackRef("https://files.test/$name", name, fileName = name, author = "Someone")

    /** Names of the files read ahead and waiting. */
    protected fun held(): Set<String> = ReflectionHelpers.getField<Map<String, ByteArray>>(
        ReflectionHelpers.getField<PlaybackReadAhead>(controller, "readAhead"), "prefetched").keys.map { it.substringAfterLast('/') }.toSet()
    protected fun playing(name: String) = now.playing && now.current?.fileNameOrTitle == name
}
