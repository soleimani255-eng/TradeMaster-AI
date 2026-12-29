package com.trademaster.demo

/**
 * Single-process admission gate for scheduled and manual paper scan cycles.
 * Synchronized transitions prevent a stop request racing with cycle startup.
 */
internal class PaperCycleAdmission {
    private var running = false
    private var stopRequested = false

    @Synchronized
    fun tryStart(): Boolean {
        if (running) return false
        running = true
        stopRequested = false
        return true
    }

    @Synchronized
    fun requestStop() {
        stopRequested = true
    }

    @Synchronized
    fun isStopRequested(): Boolean = stopRequested

    @Synchronized
    fun finish() {
        running = false
    }
}
