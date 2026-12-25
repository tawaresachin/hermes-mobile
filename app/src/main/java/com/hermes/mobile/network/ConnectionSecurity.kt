package com.hermes.mobile.network

/** Pure cleartext-HTTP detection and warning copy for the Settings screen. */
object ConnectionSecurity {
    fun isCleartext(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        return trimmed.startsWith("http://", ignoreCase = true)
    }

    fun warningFor(url: String): String? {
        if (!isCleartext(url)) return null
        return "This connection uses http://, so your API key and chat content are not encrypted. " +
            "Use an HTTPS tunnel (for example Tailscale Serve), or keep plain http:// to a trusted --lan network."
    }
}
