package com.hermes.mobile.network

import com.hermes.mobile.security.CredentialStoreDecision
import com.hermes.mobile.security.CredentialStorePolicy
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

    @Test
    fun legacyPlaintextKeyIsReadForSameHostWhileEncryptedStorageIsUnavailable() {
        val decision = CredentialStorePolicy.decide(
            encryptedAvailable = false,
            legacyPlainPresent = true,
            hasLegacyCredential = true,
        )
        assertEquals(CredentialStoreDecision.READ_LEGACY_READ_ONLY, decision)
        assertEquals(
            "legacy-key",
            AuthInterceptor.credentialFor(
                decision = decision,
                encryptedDeviceToken = null,
                encryptedApiKey = null,
                legacyDeviceToken = null,
                legacyApiKey = "legacy-key",
                sessionDeviceToken = null,
                sessionApiKey = null,
            ),
        )
    }

    @Test
    fun sessionOnlyCredentialComesFromProcessMemory() {
        assertEquals(
            "session-key",
            AuthInterceptor.credentialFor(
                decision = CredentialStoreDecision.SESSION_ONLY,
                encryptedDeviceToken = null,
                encryptedApiKey = null,
                legacyDeviceToken = null,
                legacyApiKey = null,
                sessionDeviceToken = null,
                sessionApiKey = "session-key",
            ),
        )
    }
}
