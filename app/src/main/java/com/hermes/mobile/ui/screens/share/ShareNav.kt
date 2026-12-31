package com.hermes.mobile.ui.screens.share

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class SharedAttachment(
    val uri: Uri,
    val fileName: String,
    val mimeType: String,
    val attachType: String,
    val localPath: String,
)

data class SharedDraft(
    val text: String,
    val attachments: List<SharedAttachment>,
)

/** One-shot shared content handed from ShareTargetActivity to MainActivity. */
object ShareNav {
    var pending: SharedDraft? by mutableStateOf(null)
    var version by mutableIntStateOf(0)

    fun publish(draft: SharedDraft) {
        discard(pending)
        pending = draft
        version++
    }

    fun consume(): SharedDraft? {
        val draft = pending
        pending = null
        return draft
    }

    fun discard(draft: SharedDraft?) {
        draft?.attachments?.forEach {
            runCatching { java.io.File(it.localPath).delete() }
        }
    }
}
