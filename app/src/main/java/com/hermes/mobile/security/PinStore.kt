package com.hermes.mobile.security

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.Base64

/** Pure SPKI pin helpers so the trust-on-first-use rules are JVM-testable. */
object PinPolicy {
    private const val PREFIX = "sha256/"

    fun spkiHash(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.publicKey.encoded)
        return Base64.getEncoder().encodeToString(digest)
    }

    /** Pin the issuer/intermediate SPKI (stable across leaf rotation); fall
     * back to the leaf for a self-signed/leaf-only chain. */
    fun pinForChain(certificates: List<X509Certificate>): String? {
        if (certificates.isEmpty()) return null
        val chosen = if (certificates.size >= 2) certificates[1] else certificates[0]
        return PREFIX + spkiHash(chosen)
    }

    fun chainHashes(certificates: List<X509Certificate>): Set<String> =
        certificates.map { PREFIX + spkiHash(it) }.toSet()

    fun matches(certificates: List<X509Certificate>, storedPin: String): Boolean =
        chainHashes(certificates).contains(storedPin)
}

/**
 * Per-host TOFU pins stored in a private prefs file (pins are integrity
 * metadata, not secrets). Empty pin = pinning not active for that host.
 */
object PinStore {
    private const val PREFS = "gateway_pins"
    private const val KEY_PREFIX = "pin:"

    private val _mismatch = MutableStateFlow<String?>(null)
    val mismatch: StateFlow<String?> = _mismatch.asStateFlow()

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun pinFor(context: Context, host: String): String? =
        prefs(context).getString(KEY_PREFIX + host.lowercase(), null)?.takeIf { it.isNotBlank() }

    fun savePin(context: Context, host: String, pin: String) {
        prefs(context).edit().putString(KEY_PREFIX + host.lowercase(), pin).apply()
        if (_mismatch.value == host.lowercase()) _mismatch.value = null
    }

    fun clearPin(context: Context, host: String) {
        prefs(context).edit().remove(KEY_PREFIX + host.lowercase()).apply()
        if (_mismatch.value == host.lowercase()) _mismatch.value = null
    }

    fun reportMismatch(host: String) {
        _mismatch.value = host.lowercase()
    }

    fun clearMismatch() {
        _mismatch.value = null
    }
}
