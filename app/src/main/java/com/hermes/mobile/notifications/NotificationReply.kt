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

    fun normalizeBaseUrl(url: String): String = url.trim().trimEnd('/')

    /** The reply may only go to the exact server that posted the notification. */
    fun serverMatches(captured: String, current: String): Boolean =
        captured.isNotBlank() && normalizeBaseUrl(captured) == normalizeBaseUrl(current)
}
