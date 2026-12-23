// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
package com.przunk.protracktor.player

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LoudnessPreparationTest {
    @get:Rule val temporary=TemporaryFolder()
    @Test fun `successful preparation leaves the decoder open for playback adoption`() = runBlocking {
        var closes=0
        val opened=AutoCloseable { closes++ }
        assertEquals("ready",opened.prepareOrClose { "ready" })
        assertEquals(0,closes)
        opened.close()
        assertEquals(1,closes)
    }
    @Test fun `failed preparation closes its private decoder without masking the cause`() = runBlocking {
        var closes=0
        val failure=java.io.IOException("Controlled preparation failure")
        try {
            AutoCloseable { closes++ }.prepareOrClose { throw failure }
            fail("Preparation failure was swallowed")
        } catch (actual: java.io.IOException) {
            assertSame(failure,actual)
        }
        assertEquals(1,closes)
    }
    @Test fun `cancellation at the worker handoff closes the still private decoder once`() = runBlocking {
        var closes=0
        val entered=CountDownLatch(1); val release=CountDownLatch(1)
        val job=async(Dispatchers.Default) {
            AutoCloseable { closes++ }.prepareOrClose {
                withContext(Dispatchers.IO) {
                    entered.countDown(); check(release.await(5,TimeUnit.SECONDS))
                    "ready"
                }
            }
        }
        try { assertTrue(entered.await(5,TimeUnit.SECONDS)); job.cancel() }
        finally { release.countDown(); job.join() }
        assertEquals(1,closes)
    }
    @Test fun `cancellation also closes a native allocation whose worker result was never delivered`() = runBlocking {
        var closes=0
        var opened: AutoCloseable?=null
        val entered=CountDownLatch(1); val release=CountDownLatch(1)
        val job=async(Dispatchers.Default) {
            AutoCloseable { opened?.close() }.prepareOrClose {
                withContext(Dispatchers.IO) {
                    opened=AutoCloseable { closes++ }
                    entered.countDown(); check(release.await(5,TimeUnit.SECONDS))
                    "allocated"
                }
            }
        }
        try { assertTrue(entered.await(5,TimeUnit.SECONDS)); job.cancel() }
        finally { release.countDown(); job.join() }
        assertEquals(1,closes)
    }
    @Test fun `a content matched cache avoids decoding and a different subsong or mix does not`() = runBlocking {
        var calls=0
        val preparation=LoudnessPreparation(LoudnessProfiles(temporary.newFolder()),{"decoder"}) { _,_,_,s,_,_,_ ->
            calls++; doubleArrayOf(20.0,-23.0,.4,0.0,s.toDouble())
        }
        val b=byteArrayOf(1,2,3)
        val first=preparation.prepare(b,"a.mod",emptyList(),0,100)
        assertNotNull(first.profile)
        assertEquals(first,preparation.prepare(b,"a.mod",emptyList(),0,100)); assertEquals(1,calls)
        preparation.prepare(b,"a.mod",emptyList(),1,100)
        preparation.prepare(b,"a.mod",emptyList(),0,0)
        assertEquals(3,calls)
    }
    @Test fun `a tune measured ahead does not wait while the one after it is measured (C155)`() = runBlocking {
        val entered=CountDownLatch(1); val release=CountDownLatch(1)
        val preparation=LoudnessPreparation(LoudnessProfiles(temporary.newFolder()),{"decoder"}) { _,name,_,_,_,_,_ ->
            if (name=="after.sid") { entered.countDown(); check(release.await(5,TimeUnit.SECONDS)) }
            doubleArrayOf(20.0,-23.0,.4,0.0,0.0)
        }
        val ahead=preparation.prepare(byteArrayOf(1),"next.mod",emptyList(),-1,100)
        val measuring=async(Dispatchers.IO) { preparation.prepare(byteArrayOf(2),"after.sid",emptyList(),-1,100) }
        try {
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            val opened=withTimeoutOrNull(1000) { preparation.prepare(byteArrayOf(1),"next.mod",emptyList(),0,100) }
            assertNotNull("waited for another tune's measurement",opened)
            assertEquals(ahead,opened)
        } finally { release.countDown(); measuring.await() }
    }
    @Test fun `a decoder's initial audible subsong warms its actual identity not zero`() = runBlocking {
        val cache=LoudnessProfiles(temporary.newFolder())
        val preparation=LoudnessPreparation(cache,{"decoder"}) { _,_,_,_,_,_,_ -> doubleArrayOf(10.0,-21.0,.3,0.0,7.0) }
        val first=preparation.prepare(byteArrayOf(1),"a.nsf",emptyList(),-1,100)
        assertNull(cache.read(LoudnessProfiles.key(first.base,0,100)))
        assertEquals(first.profile,cache.read(LoudnessProfiles.key(first.base,7,100)))
    }
    @Test fun `optional analysis failure falls back without rejecting the audible track`() = runBlocking {
        val preparation=LoudnessPreparation(LoudnessProfiles(temporary.newFolder()),{"decoder"}) { _,_,_,_,_,_,_ ->
            throw java.io.IOException("Controlled optional analysis failure")
        }
        assertNull(preparation.prepare(byteArrayOf(1),"a.mod",emptyList(),0,100).profile)
    }
    @Test fun `a cancelled native analysis cannot publish its result after a newer command`() = runBlocking {
        val cache=LoudnessProfiles(temporary.newFolder())
        val entered=CountDownLatch(1); val release=CountDownLatch(1)
        val preparation=LoudnessPreparation(cache,{"decoder"}) { _,_,_,_,_,_,_ ->
            entered.countDown(); check(release.await(5,TimeUnit.SECONDS))
            doubleArrayOf(20.0,-23.0,.4,0.0,0.0)
        }
        val bytes=byteArrayOf(1)
        val job=async(Dispatchers.IO) { preparation.prepare(bytes,"a.mod",emptyList(),0,100) }
        try { assertTrue(entered.await(5,TimeUnit.SECONDS)); job.cancel() }
        finally { release.countDown(); job.join() }
        val base=LoudnessProfiles.contentKey(bytes,"a.mod",emptyList(),"decoder")
        assertNull(cache.read(LoudnessProfiles.key(base,0,100)))
    }

    @Test fun `the whole song is measured once, kept, and a whole-song profile in the cache is used as it is (B74)`() = kotlinx.coroutines.runBlocking {
        val cache=LoudnessProfiles(temporary.newFolder()); var wholeRuns=0
        val preparation=LoudnessPreparation(cache,{"decoder"}) { _,_,_,_,_,_,cancelled ->
            checkNotNull(cancelled)
            wholeRuns++
            doubleArrayOf(180.0,-19.0,.6,1.0,2.0)
        }
        val bytes=byteArrayOf(1,2,3)
        val first=preparation.whole(bytes,"tune.mod",emptyList(),2,100)
        assertEquals(.6,first!!.peak,0.0); assertTrue(first.complete)
        assertEquals(.6,preparation.whole(bytes,"tune.mod",emptyList(),2,100)!!.peak,0.0)
        assertEquals("measured once, then read back",1,wholeRuns)
        // A twenty-second profile stored before does not stand in for the whole song.
        val key=LoudnessProfiles.key(LoudnessProfiles.contentKey(bytes,"other.mod",emptyList(),"decoder"),2,100)
        cache.write(key,LoudnessProfile(20.0,-20.0,.3,false))
        assertEquals(.6,preparation.whole(bytes,"other.mod",emptyList(),2,100)!!.peak,0.0)
        assertEquals(2,wholeRuns)
        assertNull("an unresolved subsong is not measured",preparation.whole(bytes,"tune.mod",emptyList(),-1,100))
    }

    @Test fun `timing belongs to both measurement paths and profile identity`() = runBlocking {
        val calls = mutableListOf<Pair<Boolean,Boolean>>()
        val prep = LoudnessPreparation(LoudnessProfiles(temporary.newFolder()),{"decoder"}) { _,_,_,_,_,vblank,stop ->
            calls += vblank to (stop != null)
            doubleArrayOf(20.0,-14.0,.4,0.0,0.0)
        }
        val bytes = byteArrayOf(1)
        val ordinary = prep.prepare(bytes,"song.mod",emptyList(),0,100)
        val overridden = prep.prepare(bytes,"song.mod",emptyList(),0,100,true)
        assertNotEquals(ordinary.base,overridden.base)
        prep.whole(bytes,"song.mod",emptyList(),0,100,true)
        assertEquals(listOf(false to false,true to false,true to true),calls)
    }

    @Test fun `a shorter scan cannot supersede a better partial result`() = runBlocking {
        val prep = LoudnessPreparation(LoudnessProfiles(temporary.newFolder()),{"decoder"}) { _,_,_,_,_,_,stop ->
            if (stop == null) doubleArrayOf(20.0,-14.0,.8,0.0,0.0)
            else doubleArrayOf(5.0,-20.0,.2,0.0,0.0)
        }
        val bytes = byteArrayOf(1)
        val first = prep.prepare(bytes,"a.mod",emptyList(),0,100)
        assertEquals(first.profile,prep.whole(bytes,"a.mod",emptyList(),0,100))
    }

    @Test fun `whole song cancellation reaches the worker and releases the next scan`() = runBlocking {
        val entered = CountDownLatch(1)
        val released = CountDownLatch(1)
        val prep = LoudnessPreparation(LoudnessProfiles(temporary.newFolder()),{"decoder"}) { _,_,_,index,_,_,stop ->
            if (index == 0) {
                entered.countDown()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                while (!checkNotNull(stop).asBoolean && System.nanoTime() < deadline) Thread.sleep(1)
                if (stop?.asBoolean == true) released.countDown()
            }
            doubleArrayOf(60.0,-15.0,.4,1.0,index.toDouble())
        }
        val bytes = byteArrayOf(1)
        val scan = async(Dispatchers.IO) { prep.whole(bytes,"a.mod",emptyList(),0,100) }
        assertTrue(entered.await(5,TimeUnit.SECONDS))
        scan.cancel()
        assertTrue(released.await(2,TimeUnit.SECONDS))
        scan.join()
        assertTrue(prep.whole(bytes,"a.mod",emptyList(),1,100)!!.complete)
    }
}
