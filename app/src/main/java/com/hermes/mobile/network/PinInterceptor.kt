package com.hermes.mobile.network

import android.content.Context
import com.hermes.mobile.DiagLog
import com.hermes.mobile.security.PinPolicy
import com.hermes.mobile.security.PinStore
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.security.cert.X509Certificate

/**
 * Trust-on-first-use certificate pinning for gateway HTTPS traffic.
 * Captures the issuer SPKI on the first successful authenticated TLS
 * response for a host, then fails closed if that pin later disappears or
 * changes. Plain HTTP connections are untouched (no TLS to pin).
 */
class PinInterceptor(private val context: Context) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (!request.url.isHttps) return response
        val host = request.url.host.lowercase()
        val certs = response.handshake?.peerCertificates
            ?.mapNotNull { it as? X509Certificate }
            ?: emptyList()
        if (certs.isEmpty()) return response
        val stored = PinStore.pinFor(context, host)
        if (stored == null) {
            if (response.isSuccessful && request.header("Authorization") != null) {
                PinPolicy.pinForChain(certs)?.let { pin ->
                    PinStore.savePin(context, host, pin)
                    DiagLog.i("SEC", "Pinned gateway certificate chain for $host")
                }
            }
            return response
        }
        if (!PinPolicy.matches(certs, stored)) {
            response.close()
            PinStore.reportMismatch(host)
            DiagLog.w("SEC", "Gateway certificate pin mismatch for $host")
            throw IOException("Server certificate changed for $host")
        }
        return response
    }
}
