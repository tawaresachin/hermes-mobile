package com.hermes.mobile.ui.screens.share

/** Pure share-intent validation; no Android framework types so it is JVM-testable. */
data class ShareIntentFile(
    val uri: String,
    val mimeType: String?,
)

sealed interface ShareParseResult {
    data class Valid(
        val text: String,
        val files: List<ShareIntentFile>,
    ) : ShareParseResult

    data class Invalid(val reason: String) : ShareParseResult
    data object Empty : ShareParseResult
}

object ShareIntentParser {
    const val ACTION_SEND = "android.intent.action.SEND"
    const val ACTION_SEND_MULTIPLE = "android.intent.action.SEND_MULTIPLE"
    const val MAX_FILES = 5
    const val MAX_FILE_BYTES = 25L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 50L * 1024 * 1024

    private val DOCUMENT_MIMES = setOf(
        "application/pdf",
        "application/msword",
        "application/vnd.ms-excel",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    )

    private val BARE_URL = Regex("^https?://\\S+$")

    fun isAllowedMime(raw: String?): Boolean {
        val mime = raw?.substringBefore(';')?.trim()?.lowercase() ?: return false
        return mime == "text/plain" || mime.startsWith("image/") ||
            mime.startsWith("video/") || mime in DOCUMENT_MIMES
    }

    /** A bare URL share becomes a markdown link so shared browser links read
     * as a labelled link in chat. */
    fun normalizeText(text: String): String {
        val clean = text.trim()
        if (clean.isEmpty()) return ""
        return if (BARE_URL.matches(clean) && !clean.contains("](")) "[$clean]($clean)" else clean
    }

    fun attachTypeFor(mime: String): String = when {
        mime.startsWith("image/") -> "image"
        mime.startsWith("video/") -> "video"
        mime.startsWith("audio/") -> "audio"
        else -> "file"
    }

    fun parse(
        action: String?,
        mimeType: String?,
        text: String?,
        files: List<ShareIntentFile>,
    ): ShareParseResult {
        if (action != ACTION_SEND && action != ACTION_SEND_MULTIPLE) return ShareParseResult.Empty
        if (files.size > MAX_FILES) {
            return ShareParseResult.Invalid("Up to $MAX_FILES files at once")
        }
        if (files.size > 1 && action == ACTION_SEND) {
            return ShareParseResult.Invalid("Only one file can be sent at a time")
        }
        if (files.any { !it.uri.startsWith("content://") }) {
            return ShareParseResult.Invalid("Only shared files are supported")
        }
        val intentMime = mimeType?.takeIf { it.isNotBlank() && it != "*/*" }
        val resolved = files.map { file ->
            val raw = file.mimeType?.takeIf { it.isNotBlank() && it != "*/*" } ?: intentMime
            raw?.substringBefore(';')?.trim()?.lowercase()
        }
        if (resolved.any { !isAllowedMime(it) }) {
            return ShareParseResult.Invalid("Unsupported file type")
        }
        val cleanText = normalizeText(text.orEmpty())
        if (cleanText.isBlank() && files.isEmpty()) return ShareParseResult.Empty
        return ShareParseResult.Valid(
            text = cleanText,
            files = files.mapIndexed { index, file -> file.copy(mimeType = resolved[index]) },
        )
    }
}
