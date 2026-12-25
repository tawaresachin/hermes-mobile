package com.hermes.mobile.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrPairingTest {
    @Test
    fun oldQrUrlKeyVersionParses() {
        val qr = QrPairing.parse(
            "hermes://connect?url=http%3A%2F%2F192.168.1.5%3A8642&key=hermes-abc123&version=0.0.46"
        )!!
        assertEquals("http://192.168.1.5:8642", qr.url)
        assertEquals("hermes-abc123", qr.apiKey)
        assertNull(qr.pairCode)
        assertEquals("0.0.46", qr.version)
    }

    @Test
    fun newQrWithPairAndKeyPrefersPairWhileKeepingKeyFallback() {
        val qr = QrPairing.parse(
            "hermes://connect?url=http%3A%2F%2F192.168.1.5%3A8642&key=hermes-abc123&version=0.0.48&pair=paircode42"
        )!!
        assertEquals("paircode42", qr.pairCode)
        assertEquals("hermes-abc123", qr.apiKey)
        assertEquals("http://192.168.1.5:8642", qr.url)
    }

    @Test
    fun pairOnlyQrParses() {
        val qr = QrPairing.parse(
            "hermes://connect?url=http%3A%2F%2F192.168.1.5%3A8642&pair=paircode42"
        )!!
        assertNull(qr.apiKey)
        assertEquals("paircode42", qr.pairCode)
        assertEquals("http://192.168.1.5:8642", qr.url)
    }

    @Test
    fun bareHttpAndHttpsUrlsParse() {
        val http = QrPairing.parse("http://192.168.1.5:8642/")!!
        assertEquals("http://192.168.1.5:8642", http.url)
        assertNull(http.apiKey)
        assertNull(http.pairCode)

        val https = QrPairing.parse("https://box.ts.net")!!
        assertEquals("https://box.ts.net", https.url)
    }

    @Test
    fun percentEncodedKeyAndPairSurvive() {
        val qr = QrPairing.parse(
            "hermes://connect?url=https%3A%2F%2Fbox.ts.net%2F&key=hermes-a%26b%2Bc%3Dd&pair=pa%2Fir%2Bcode"
        )!!
        assertEquals("https://box.ts.net", qr.url)
        assertEquals("hermes-a&b+c=d", qr.apiKey)
        assertEquals("pa/ir+code", qr.pairCode)
    }

    @Test
    fun garbageInputReturnsNull() {
        listOf(
            "", "   ", "hello", "hermes://connect", "hermes://connect?key=only",
            "ftp://192.168.1.5", "http://", "not a url"
        ).forEach { assertNull(it, QrPairing.parse(it)) }
    }
}
