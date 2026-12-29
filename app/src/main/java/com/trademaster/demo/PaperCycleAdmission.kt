package com.trademaster.demo

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Single-process admission gate for scheduled and manual paper scan cycles.
 * Stop is cooperative: an active cycle observes it before opening another
 * position, and finish releases admission for a later explicit run.
 */
internal class PaperCycleAdmission {
    private val running = AtomicBoolean(false)
    private val stopRequested = AtomicBoolean(false)

    fun tryStart(): Boolean {
        if (!running.compareAndSet(false, true)) return false
        stopRequested.set(false)
        return true
    }

    fun requestStop() {
        stopRequested.set(true)
    }

    fun isStopRequested(): Boolean = stopRequested.get()

    fun finish() {
        running.set(false)
    }
}
