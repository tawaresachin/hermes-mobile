package com.hermes.mobile.notifications

/**
 * Pure helpers for the notification direct-reply payload. Kept free of
 * Android classes so the validation rules are JVM-testable.
 */
object NotificationReply {
    const val KEY = "reply_text"
    const val MAX_CHARS = 8000

    /** Trimmed reply text, or null when blank or longer than [MAX_CHARS]. */
    fun clean(raw: CharSequence?): String? {
        val text = raw?.toString()?.trim().orEmpty()
        if (text.isEmpty() || text.length > MAX_CHARS) return null
        return text
    }

    fun normalizeBaseUrl(url: String): String {
        val trimmed = url.trim().trimEnd('/')
        return try {
            val uri = java.net.URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return trimmed
            val host = uri.host?.lowercase() ?: return trimmed
            val port = when {
                uri.port == -1 -> ""
                scheme == "http" && uri.port == 80 -> ""
                scheme == "https" && uri.port == 443 -> ""
                else -> ":${uri.port}"
            }
            val user = uri.rawUserInfo?.let { "$it@" }.orEmpty()
            val path = uri.rawPath.orEmpty().trimEnd('/')
            val query = uri.rawQuery?.let { "?$it" }.orEmpty()
            "$scheme://$user$host$port$path$query"
        } catch (_: Exception) {
            trimmed
        }
    }

    /** The reply may only go to the exact server that posted the notification. */
    fun serverMatches(captured: String, current: String): Boolean =
        captured.isNotBlank() && normalizeBaseUrl(captured) == normalizeBaseUrl(current)
}
