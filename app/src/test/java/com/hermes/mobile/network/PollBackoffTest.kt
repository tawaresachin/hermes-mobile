package com.hermes.mobile.network

import org.junit.Assert.assertEquals
import org.junit.Test

class PollBackoffTest {
    @Test
    fun `delays double and cap`() {
        val base = 3_000L
        val cap = 30_000L
        assertEquals(3_000L, PollBackoff.nextDelay(1, base, cap))
        assertEquals(6_000L, PollBackoff.nextDelay(2, base, cap))
        assertEquals(12_000L, PollBackoff.nextDelay(3, base, cap))
        assertEquals(24_000L, PollBackoff.nextDelay(4, base, cap))
        assertEquals(30_000L, PollBackoff.nextDelay(5, base, cap))
        assertEquals(30_000L, PollBackoff.nextDelay(9, base, cap))
    }

    @Test
    fun `success resets failure count`() {
        assertEquals(1, PollBackoff.nextFailureCount(0))
        assertEquals(4, PollBackoff.nextFailureCount(3))
        assertEquals(0, PollBackoff.nextFailureCount(3, succeeded = true))
    }

    @Test
    fun `first failure uses base delay`() {
        assertEquals(3_000L, PollBackoff.nextDelay(1, 3_000L, 30_000L))
    }

    @Test
    fun `zero failures uses base delay`() {
        assertEquals(3_000L, PollBackoff.nextDelay(0, 3_000L, 30_000L))
    }

    @Test
    fun `healthy SSE uses slow interval, lost SSE uses base interval`() {
        assertEquals(
            10_000L,
            PollBackoff.pollingDelay(
                healthySse = true,
                failures = 0,
                baseMs = 3_000L,
                slowMs = 10_000L,
                capMs = 30_000L,
            ),
        )
        assertEquals(
            3_000L,
            PollBackoff.pollingDelay(
                healthySse = false,
                failures = 0,
                baseMs = 3_000L,
                slowMs = 10_000L,
                capMs = 30_000L,
            ),
        )
    }
}
