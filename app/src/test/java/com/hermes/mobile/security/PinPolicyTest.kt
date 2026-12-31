package com.hermes.mobile.security

import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.security.PublicKey
import java.security.cert.X509Certificate
import java.util.Base64

class PinPolicyTest {
    private fun cert(bytes: ByteArray): X509Certificate {
        val key = mockk<PublicKey>()
        every { key.encoded } returns bytes
        val c = mockk<X509Certificate>()
        every { c.publicKey } returns key
        return c
    }

    private fun expected(bytes: ByteArray): String {
        val d = MessageDigest.getInstance("SHA-256").digest(bytes)
        return "sha256/" + Base64.getEncoder().encodeToString(d)
    }

    @Test
    fun pinsIssuerWhenChainPresentOtherwiseLeaf() {
        val leaf = cert(byteArrayOf(1, 2))
        val issuer = cert(byteArrayOf(3, 4))
        assertEquals(expected(byteArrayOf(1, 2)), PinPolicy.pinForChain(listOf(leaf)))
        assertEquals(expected(byteArrayOf(3, 4)), PinPolicy.pinForChain(listOf(leaf, issuer)))
        assertEquals(null, PinPolicy.pinForChain(emptyList()))
    }

    @Test
    fun matchesAnyCertificateInPresentedChain() {
        val leaf = cert(byteArrayOf(1, 2))
        val issuer = cert(byteArrayOf(3, 4))
        val pin = expected(byteArrayOf(3, 4))
        assertTrue(PinPolicy.matches(listOf(leaf, issuer), pin))
        assertFalse(PinPolicy.matches(listOf(leaf), pin))
    }
}
