package com.hermes.mobile.network

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AuthEventsTest {
    @Test
    fun reportAndClearAreIdempotent() {
        AuthEvents.clear()
        assertNull(AuthEvents.failure.value)
        AuthEvents.report401()
        assertNotNull(AuthEvents.failure.value)
        AuthEvents.clear()
        assertNull(AuthEvents.failure.value)
    }
}
