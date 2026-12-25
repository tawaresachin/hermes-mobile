package com.hermes.mobile.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class CredentialStorePolicyTest {
    @Test
    fun `encrypted store available reads encrypted`() {
        assertEquals(
            CredentialStoreDecision.READ_ENCRYPTED,
            CredentialStorePolicy.decide(
                encryptedAvailable = true,
                legacyPlainPresent = false,
                hasLegacyCredential = false,
            ),
        )
    }

    @Test
    fun `broken encrypted store with legacy key reads legacy read-only`() {
        assertEquals(
            CredentialStoreDecision.READ_LEGACY_READ_ONLY,
            CredentialStorePolicy.decide(
                encryptedAvailable = false,
                legacyPlainPresent = true,
                hasLegacyCredential = true,
            ),
        )
    }

    @Test
    fun `broken encrypted store with no legacy key is session only`() {
        assertEquals(
            CredentialStoreDecision.SESSION_ONLY,
            CredentialStorePolicy.decide(
                encryptedAvailable = false,
                legacyPlainPresent = false,
                hasLegacyCredential = false,
            ),
        )
    }

    @Test
    fun `legacy key is migrated only when encrypted store becomes available`() {
        assertEquals(
            CredentialStoreDecision.READ_LEGACY_READ_ONLY,
            CredentialStorePolicy.decide(
                encryptedAvailable = false,
                legacyPlainPresent = true,
                hasLegacyCredential = true,
            ),
        )
        assertEquals(
            CredentialStoreDecision.MIGRATE_TO_ENCRYPTED,
            CredentialStorePolicy.decide(
                encryptedAvailable = true,
                legacyPlainPresent = true,
                hasLegacyCredential = true,
            ),
        )
    }

    @Test
    fun `writes are never classified as plaintext destination`() {
        assertEquals(
            CredentialWriteDestination.ENCRYPTED,
            CredentialStorePolicy.writeDestination(encryptedAvailable = true),
        )
        assertEquals(
            CredentialWriteDestination.SESSION_MEMORY,
            CredentialStorePolicy.writeDestination(encryptedAvailable = false),
        )
        assertNotEquals(
            CredentialWriteDestination.ENCRYPTED,
            CredentialStorePolicy.writeDestination(encryptedAvailable = false),
        )
    }
}
