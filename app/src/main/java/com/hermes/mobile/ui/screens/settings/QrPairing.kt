package com.hermes.mobile.ui.screens.settings

import java.net.URI
import java.net.URLDecoder

/**
 * Parsed `hermes://connect` QR or bare HTTP(S) URL.
 *
 * [pairCode] is a one-time pairing code minted by the plugin's loopback
 * `/pair` page. When present the app claims it for a per-device token and
 * keeps [apiKey] (if also present) as fallback for older plugins.
 */
data class QrPairing(
    val url: String,
    val apiKey: String?,
    val pairCode: String?,
    val version: String?,
) {
    companion object {
        fun parse(raw: String): QrPairing? = QrPairingParser.parse(raw)
    }
}

/** Pure parser for pairing QR payloads. Host trust is enforced by the caller. */
object QrPairingParser {
    fun parse(raw: String): QrPairing? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val uri = try {
            URI(text)
        } catch (_: Exception) {
            return null
        }
        val scheme = uri.scheme?.lowercase()
        if (text.startsWith("hermes://connect", ignoreCase = true)) {
            val params = parseQuery(uri.rawQuery)
            val url = params["url"]?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return null
            return QrPairing(
                url = url,
                apiKey = params["key"]?.takeIf { it.isNotBlank() },
                pairCode = params["pair"]?.takeIf { it.isNotBlank() },
                version = params["version"]?.takeIf { it.isNotBlank() },
            )
        }
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrBlank()) return null
        return QrPairing(
            url = text.trimEnd('/'),
            apiKey = null,
            pairCode = null,
            version = null,
        )
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (part in rawQuery.split('&')) {
            if (part.isEmpty()) continue
            val idx = part.indexOf('=')
            val rawKey = if (idx >= 0) part.substring(0, idx) else part
            val rawValue = if (idx >= 0) part.substring(idx + 1) else ""
            val key = decode(rawKey)
            val value = decode(rawValue)
            if (key.isNotEmpty() && key !in result) result[key] = value
        }
        return result
    }

    private fun decode(value: String): String =
        try {
            URLDecoder.decode(value, "UTF-8")
        } catch (_: IllegalArgumentException) {
            value
        }
}
