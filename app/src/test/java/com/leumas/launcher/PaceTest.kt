package com.leumas.launcher

import com.leumas.launcher.data.art.Pace
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class PaceTest {
    @Test fun `requests made together are spread out`() = runBlocking {
        val pace = Pace(gapMs = 80)
        val times = ArrayList<Long>()
        val start = System.nanoTime()
        List(4) { launch { pace.await(); times += (System.nanoTime() - start) / 1_000_000 } }.forEach { it.join() }
        assertEquals(4, times.size)
        assertTrue("$times", times.last() >= 220)
    }

    @Test fun `a service that says too many is left alone, then asked again`() = runBlocking {
        var now = 1_000L
        val pace = Pace(gapMs = 0, restMs = 500, clock = { now })
        pace.await()
        pace.tooMany()
        assertThrows(IOException::class.java) { runBlocking { pace.await() } }
        now += 501
        pace.await()
    }
}
