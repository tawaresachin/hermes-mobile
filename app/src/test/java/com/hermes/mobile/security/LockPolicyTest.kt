package com.hermes.mobile.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockPolicyTest {
    @Test
    fun lockOffKeepsExistingNotificationBehavior() {
        assertEquals(LockPolicy.VISIBILITY_PRIVATE, LockPolicy.visibilityFor(false))
        assertTrue(LockPolicy.allowReplyAction(false, true))
        assertTrue(LockPolicy.allowNotificationActions(false))
        assertFalse(LockPolicy.ignoreReplyReceiver(false))
    }

    @Test
    fun lockOnHidesContentAndBlocksNotificationActions() {
        assertEquals(LockPolicy.VISIBILITY_SECRET, LockPolicy.visibilityFor(true))
        assertFalse(LockPolicy.allowReplyAction(true, true))
        assertFalse(LockPolicy.allowNotificationActions(true))
        assertTrue(LockPolicy.ignoreReplyReceiver(true))
    }
}
