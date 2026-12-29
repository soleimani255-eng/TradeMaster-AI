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


/**
 * Serializes paper-trading lifecycle transitions. A stop that begins after an
 * enable transition must run last and leave the persisted state stopped.
 */
internal class PaperControlCoordinator {
    private val lock = Any()

    fun <T> enable(block: () -> T): T = synchronized(lock) { block() }

    fun <T> stop(block: () -> T): T = synchronized(lock) { block() }
}
