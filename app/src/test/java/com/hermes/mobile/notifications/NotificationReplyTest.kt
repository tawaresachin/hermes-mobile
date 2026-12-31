package com.hermes.mobile.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationReplyTest {
    @Test fun `reply is trimmed`() {
        assertEquals("follow up", NotificationReply.clean("  follow up\n"))
    }

    @Test fun `blank reply is ignored`() {
        assertNull(NotificationReply.clean("   "))
        assertNull(NotificationReply.clean(null))
    }

    @Test fun `oversized reply is rejected`() {
        assertNull(NotificationReply.clean("x".repeat(NotificationReply.MAX_CHARS + 1)))
    }

    @Test fun `server match normalizes trailing slash and rejects blank`() {
        assertTrue(NotificationReply.serverMatches("https://a.example/", "https://a.example"))
        assertFalse(NotificationReply.serverMatches("", "https://a.example"))
        assertFalse(NotificationReply.serverMatches("https://a.example", "https://b.example"))
    }

    @Test fun `server match ignores scheme and host case and default port`() {
        assertTrue(NotificationReply.serverMatches("HTTPS://A.Example:443/", "https://a.example"))
        assertTrue(NotificationReply.serverMatches("HTTP://A.example:80/api/", "http://a.example/api"))
        assertFalse(NotificationReply.serverMatches("https://a.example:8443", "https://a.example"))
    }
}
