package com.hermes.mobile.data.repository

import com.hermes.mobile.data.model.Message
import com.hermes.mobile.data.model.MessageRole
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionExportTest {
    @Test
    fun rendersRolesAttachmentsAndTitle() {
        val out = SessionExport.renderMarkdown(
            "Trip plan",
            listOf(
                Message(id = 1, sessionId = "s", role = MessageRole.USER, content = "Hello"),
                Message(id = 2, sessionId = "s", role = MessageRole.ASSISTANT, content = "Hi there"),
                Message(
                    id = 3, sessionId = "s", role = MessageRole.USER, content = "",
                    attachmentName = "map.png", timestamp = 0,
                ),
            ),
        )
        assertTrue(out.startsWith("# Trip plan\n\n"))
        assertTrue(out.contains("**You**"))
        assertTrue(out.contains("**Hermes**"))
        assertTrue(out.contains("Hello"))
        assertTrue(out.contains("Hi there"))
        assertTrue(out.contains("[Attachment: map.png]"))
    }

    @Test
    fun blankTitleFallsBack() {
        val out = SessionExport.renderMarkdown("  ", emptyList())
        assertTrue(out.startsWith("# Conversation"))
    }
}
