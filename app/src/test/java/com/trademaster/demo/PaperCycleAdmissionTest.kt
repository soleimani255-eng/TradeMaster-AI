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
    fun emergencyStopRemainsLatchedAfterCycleFinishes() {
        val gate = PaperCycleAdmission()
        assertTrue(gate.tryStart())
        gate.requestStop()
        gate.finish()
        assertTrue(gate.isStopRequested())
        assertFalse(gate.tryStart())
    }

    @Test
    fun onlyExplicitResumeClearsEmergencyStopLatch() {
        val gate = PaperCycleAdmission()
        gate.requestStop()
        assertFalse(gate.tryStart())
        assertTrue(gate.resume())
        assertFalse(gate.isStopRequested())
        assertTrue(gate.tryStart())
        gate.finish()
    }

    @Test
    fun cannotResumeWhileCycleIsStillRunning() {
        val gate = PaperCycleAdmission()
        assertTrue(gate.tryStart())
        gate.requestStop()
        assertFalse(gate.resume())
        assertTrue(gate.isStopRequested())
        gate.finish()
        assertFalse(gate.tryStart())
    }

    @Test
    fun finishedCycleAllowsNextCycleWhenNotStopped() {
        val gate = PaperCycleAdmission()
        assertTrue(gate.tryStart())
        gate.finish()
        assertTrue(gate.tryStart())
        gate.finish()
    }

    @Test
    fun latchedStopRejectsEveryConcurrentAndSubsequentScanAttempt() {
        val gate = PaperCycleAdmission()
        assertTrue(gate.tryStart())
        gate.requestStop()

        val attempts = AtomicInteger(0)
        val admitted = AtomicInteger(0)
        val threads = (0 until 12).map {
            Thread {
                attempts.incrementAndGet()
                if (gate.tryStart()) admitted.incrementAndGet()
            }.apply { start() }
        }
        threads.forEach { it.join() }
        assertEquals(12, attempts.get())
        assertEquals(0, admitted.get())

        gate.finish()
        assertFalse(gate.tryStart())
        assertTrue(gate.isStopRequested())
    }
}
