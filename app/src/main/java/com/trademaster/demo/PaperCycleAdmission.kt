package com.trademaster.demo

/**
 * Single-process admission gate for scheduled and manual paper scan cycles.
 * Emergency stop remains latched until an explicit, successful re-arm.
 */
internal class PaperCycleAdmission {
    private var running = false
    private var stopRequested = false

    @Synchronized
    fun tryStart(): Boolean {
        if (running || stopRequested) return false
        running = true
        return true
    }

    @Synchronized
    fun requestStop() {
        stopRequested = true
    }

    @Synchronized
    fun isStopRequested(): Boolean = stopRequested

    /** Clear the stop latch only during an explicit enable operation. */
    @Synchronized
    fun resume(): Boolean {
        if (running) return false
        stopRequested = false
        return true
    }

    @Synchronized
    fun finish() {
        running = false
    }
}
