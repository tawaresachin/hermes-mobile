package com.hermes.mobile.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionSecurityTest {
    @Test
    fun `http private url warns`() {
        val url = "http://192.168.1.5:8642"
        assertTrue(ConnectionSecurity.isCleartext(url))
        assertNotNull(ConnectionSecurity.warningFor(url))
    }

    @Test
    fun `https url does not warn`() {
        val url = "https://box.ts.net"
        assertFalse(ConnectionSecurity.isCleartext(url))
        assertNull(ConnectionSecurity.warningFor(url))
    }

    @Test
    fun `loopback http still warns`() {
        val url = "http://127.0.0.1:8642"
        assertTrue(ConnectionSecurity.isCleartext(url))
        assertNotNull(ConnectionSecurity.warningFor(url))
    }

    @Test
    fun `blank url has no warning`() {
        assertFalse(ConnectionSecurity.isCleartext(""))
        assertFalse(ConnectionSecurity.isCleartext("   "))
        assertNull(ConnectionSecurity.warningFor(""))
        assertNull(ConnectionSecurity.warningFor("   "))
    }
}
