package com.trademaster.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

class PaperCycleAdmissionTest {
    @Test
    fun onlyOneConcurrentScanCanAcquireAdmission() {
        val gate = PaperCycleAdmission()
        val ready = CountDownLatch(8)
        val start = CountDownLatch(1)
        val admitted = AtomicInteger(0)
        val threads = (0 until 8).map {
            Thread {
                ready.countDown()
                start.await()
                if (gate.tryStart()) admitted.incrementAndGet()
            }.apply { start() }
        }
        ready.await()
        start.countDown()
        threads.forEach { it.join() }
        assertEquals(1, admitted.get())
    }

    @Test
    fun activeCycleObservesEmergencyStopRequest() {
        val gate = PaperCycleAdmission()
        assertTrue(gate.tryStart())
        assertFalse(gate.isStopRequested())
        gate.requestStop()
        assertTrue(gate.isStopRequested())
        gate.finish()
    }

    @Test
    fun finishedCycleAllowsNextCycle() {
        val gate = PaperCycleAdmission()
        assertTrue(gate.tryStart())
        gate.finish()
        assertTrue(gate.tryStart())
        gate.finish()
    }
}
