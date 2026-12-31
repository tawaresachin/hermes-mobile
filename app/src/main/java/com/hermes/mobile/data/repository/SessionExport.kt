package com.hermes.mobile.data.repository

import com.hermes.mobile.data.model.Message
import com.hermes.mobile.data.model.MessageRole
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pure Markdown transcript renderer (JVM-testable). */
object SessionExport {
    fun renderMarkdown(title: String?, messages: List<Message>): String {
        val heading = title?.trim()?.takeIf { it.isNotBlank() } ?: "Conversation"
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val out = StringBuilder()
        out.append("# ").append(heading).append("\n\n")
        for (m in messages) {
            val author = if (m.role == MessageRole.USER) "You" else "Hermes"
            out.append("**").append(author).append("**")
            if (m.timestamp > 0) out.append(" · ").append(fmt.format(Date(m.timestamp)))
            out.append("\n\n")
            val body = m.content.ifBlank {
                m.attachmentName?.let { "[Attachment: $it]" } ?: ""
            }
            if (body.isNotBlank()) out.append(body.trim()).append("\n\n")
        }
        return out.toString()
    }
}
