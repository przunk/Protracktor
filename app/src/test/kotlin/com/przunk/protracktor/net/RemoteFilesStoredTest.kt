// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

package com.przunk.protracktor.net

import android.app.Application
import android.content.ContextWrapper
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Whoever must know that a file reached the cache is told, even when the asker stopped waiting. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class RemoteFilesStoredTest {
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var server: HttpServer
    private lateinit var remote: RemoteFiles
    private val release = CountDownLatch(1)
    private val arrived = CountDownLatch(1)
    private val stored = LinkedBlockingQueue<String>()
    private val library = Modland.urlFor("Ultra64 Sound Format/Grant Kirkhope/Banjo Kazooie/bk64.usflib")
    private val body = ByteArray(64) { it.toByte() }

    @Before fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            arrived.countDown()
            release.await(10, TimeUnit.SECONDS)
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.executor = java.util.concurrent.Executors.newCachedThreadPool()
        server.start()
        val cache = temporary.newFolder("cache")
        val files = temporary.newFolder("files")
        val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getCacheDir(): File = cache
            override fun getFilesDir(): File = files
        }
        remote = RemoteFiles(context, connect = { address ->
            URL("http://127.0.0.1:${server.address.port}${URL(address).file}").openConnection() as HttpURLConnection
        }, onStored = { stored.add(it) })
    }

    @After fun stop() { server.stop(0) }

    @Test fun `a download that outlives its asker still reports the stored file`() = runBlocking {
        val asking = async(Dispatchers.IO) { remote.fetchBounded(library, 1024) }
        assertTrue(arrived.await(10, TimeUnit.SECONDS))
        asking.cancel()
        release.countDown()
        assertEquals(library, stored.poll(10, TimeUnit.SECONDS))
        assertTrue(remote.isCached(library))
    }

    @Test fun `a file served from the cache is not reported again`() = runBlocking {
        release.countDown()
        remote.fetch(library)
        assertEquals(library, stored.poll(10, TimeUnit.SECONDS))
        remote.fetch(library)
        assertNull(stored.poll(300, TimeUnit.MILLISECONDS))
    }
}
