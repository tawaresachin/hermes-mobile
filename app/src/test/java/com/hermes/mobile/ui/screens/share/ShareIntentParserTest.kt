package com.hermes.mobile.ui.screens.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareIntentParserTest {
    @Test
    fun textOnlyShareParses() {
        val result = ShareIntentParser.parse(
            action = ShareIntentParser.ACTION_SEND,
            mimeType = "text/plain",
            text = "  hello  ",
            files = emptyList(),
        )
        assertEquals(ShareParseResult.Valid("hello", emptyList()), result)
    }

    @Test
    fun multipleImagesParse() {
        val files = listOf(
            ShareIntentFile("content://share/1", "image/jpeg"),
            ShareIntentFile("content://share/2", "image/png"),
        )
        val result = ShareIntentParser.parse(
            action = ShareIntentParser.ACTION_SEND_MULTIPLE,
            mimeType = "image/*",
            text = null,
            files = files,
        )
        assertTrue(result is ShareParseResult.Valid)
        val valid = result as ShareParseResult.Valid
        assertEquals(listOf("image/jpeg", "image/png"), valid.files.map { it.mimeType })
    }

    @Test
    fun unsupportedMimeTypeIsRejected() {
        val result = ShareIntentParser.parse(
            action = ShareIntentParser.ACTION_SEND,
            mimeType = "application/x-msdownload",
            text = null,
            files = listOf(ShareIntentFile("content://share/1", "application/x-msdownload")),
        )
        assertEquals(ShareParseResult.Invalid("Unsupported file type"), result)
    }

    @Test
    fun overLimitFileCountIsRejected() {
        val files = (1..6).map { ShareIntentFile("content://share/$it", "image/jpeg") }
        val result = ShareIntentParser.parse(
            action = ShareIntentParser.ACTION_SEND_MULTIPLE,
            mimeType = "image/*",
            text = null,
            files = files,
        )
        assertEquals(ShareParseResult.Invalid("Up to 5 files at once"), result)
    }

    @Test
    fun emptyIntentReturnsEmpty() {
        assertEquals(
            ShareParseResult.Empty,
            ShareIntentParser.parse("android.intent.action.VIEW", null, null, emptyList()),
        )
        assertEquals(
            ShareParseResult.Empty,
            ShareIntentParser.parse(ShareIntentParser.ACTION_SEND, "text/plain", "   ", emptyList()),
        )
    }

    @Test
    fun nonContentUriIsRejected() {
        val result = ShareIntentParser.parse(
            action = ShareIntentParser.ACTION_SEND,
            mimeType = "image/jpeg",
            text = null,
            files = listOf(ShareIntentFile("file:///etc/passwd", "image/jpeg")),
        )
        assertEquals(ShareParseResult.Invalid("Only shared files are supported"), result)
    }
}
