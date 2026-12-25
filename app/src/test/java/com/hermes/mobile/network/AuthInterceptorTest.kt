package com.hermes.mobile.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthInterceptorTest {
    @Test
    fun deviceTokenIsSentWhenPresent() {
        assertEquals("device-token-1", AuthInterceptor.bearerFor("device-token-1", "static-key"))
    }

    @Test
    fun staticKeyIsUsedWhenDeviceTokenIsEmpty() {
        assertEquals("static-key", AuthInterceptor.bearerFor("", "static-key"))
        assertEquals("static-key", AuthInterceptor.bearerFor(null, "static-key"))
    }

    @Test
    fun logoutClearedCredentialSendsNoHeader() {
        assertNull(AuthInterceptor.bearerFor("", ""))
        assertNull(AuthInterceptor.bearerFor(null, null))
        assertNull(AuthInterceptor.bearerFor("   ", "   "))
    }
}
