package com.hermes.mobile.network

/** Pure exponential backoff helper for run and Kanban polling. */
object PollBackoff {
    /** Increments on failure; a success resets the streak to zero. */
    fun nextFailureCount(previous: Int, succeeded: Boolean = false): Int =
        if (succeeded) 0 else previous.coerceAtLeast(0) + 1

    /** Base delay on the first (or zero) failure, doubling each failure after that. */
    fun nextDelay(failures: Int, baseMs: Long, capMs: Long): Long {
        var delay = baseMs.coerceAtMost(capMs)
        var remaining = failures.coerceAtLeast(1) - 1
        while (remaining > 0 && delay < capMs) {
            delay = (delay * 2).coerceAtMost(capMs)
            remaining--
        }
        return delay
    }

    /** Healthy SSE keeps the slow watchdog cadence; otherwise poll with backoff. */
    fun pollingDelay(
        healthySse: Boolean,
        failures: Int,
        baseMs: Long,
        slowMs: Long,
        capMs: Long,
    ): Long = if (healthySse) slowMs else nextDelay(failures, baseMs, capMs)
}
