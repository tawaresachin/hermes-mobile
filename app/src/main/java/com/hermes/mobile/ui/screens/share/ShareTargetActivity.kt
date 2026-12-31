package com.hermes.mobile.ui.screens.share

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.hermes.mobile.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

object SharedAttachmentStore {
    private const val DIR = "shared_attachments"
    private const val MAX_AGE_MS = 24L * 60 * 60 * 1000

    fun dir(context: Context): File = File(context.cacheDir, DIR).apply { mkdirs() }

    fun cleanupExpired(context: Context) {
        val cutoff = System.currentTimeMillis() - MAX_AGE_MS
        dir(context).listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) file.delete()
        }
    }
}

/** Invisible target for ACTION_SEND / ACTION_SEND_MULTIPLE from other apps. */
class ShareTargetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            finish()
            return
        }
        val intent = intent
        val action = intent?.action
        val uris = extractStreamUris(intent)
        val resolver = contentResolver
        val files = uris.map { uri ->
            val resolved = resolver.getType(uri) ?: intent?.type
            ShareIntentFile(uri.toString(), resolved)
        }
        val text = intent?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        when (val parsed = ShareIntentParser.parse(action, intent?.type, text, files)) {
            ShareParseResult.Empty -> {
                toast("Nothing to share")
                finish()
                return
            }
            is ShareParseResult.Invalid -> {
                toast(parsed.reason)
                finish()
                return
            }
            is ShareParseResult.Valid -> lifecycleScope.launch {
                val attachments = withContext(Dispatchers.IO) {
                    copySharedFiles(this@ShareTargetActivity, parsed.files)
                }
                if (attachments == null) {
                    toast("Could not read shared file")
                    finish()
                    return@launch
                }
                ShareNav.publish(SharedDraft(parsed.text, attachments))
                startActivity(
                    Intent(this@ShareTargetActivity, MainActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP
                        )
                    }
                )
                finish()
            }
        }
    }

    private fun extractStreamUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        val raw = when (intent.action) {
            ShareIntentParser.ACTION_SEND ->
                @Suppress("DEPRECATION")
                (intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { listOf(it) }
                    ?: intent.clipData?.let { clip ->
                        (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
                    } ?: emptyList())
            ShareIntentParser.ACTION_SEND_MULTIPLE ->
                @Suppress("DEPRECATION")
                (intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM) ?: emptyList()) +
                    (intent.clipData?.let { clip ->
                        (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
                    } ?: emptyList())
            else -> emptyList()
        }
        return raw.distinct()
    }

    private fun copySharedFiles(
        context: Context,
        files: List<ShareIntentFile>,
    ): List<SharedAttachment>? {
        SharedAttachmentStore.cleanupExpired(context)
        val copied = mutableListOf<SharedAttachment>()
        var totalCopied = 0L
        for (file in files) {
            val uri = Uri.parse(file.uri)
            val mime = file.mimeType ?: return null
            val name = displayName(context, uri)
            val dir = SharedAttachmentStore.dir(context)
            val outFile = File(dir, "shared_${java.util.UUID.randomUUID()}.tmp")
            try {
                val ok = context.contentResolver.openInputStream(uri)?.use { input ->
                    outFile.outputStream().use { output ->
                        val buf = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > ShareIntentParser.MAX_FILE_BYTES ||
                                totalCopied + total > ShareIntentParser.MAX_TOTAL_BYTES) return@use false
                            output.write(buf, 0, n)
                        }
                        true
                    }
                } ?: false
                if (!ok) {
                    outFile.delete()
                    copied.forEach { File(it.localPath).delete() }
                    return null
                }
                totalCopied += outFile.length()
                val providerUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outFile,
                )
                copied.add(
                    SharedAttachment(
                        uri = providerUri,
                        fileName = name,
                        mimeType = mime,
                        attachType = ShareIntentParser.attachTypeFor(mime),
                        localPath = outFile.absolutePath,
                    )
                )
            } catch (e: Exception) {
                outFile.delete()
                copied.forEach { File(it.localPath).delete() }
                return null
            }
        }
        return copied
    }

    private fun displayName(context: Context, uri: Uri): String {
        val fallback = "shared_${System.currentTimeMillis()}"
        val queried = context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: fallback
        // Display name is metadata only (the cache path is a UUID); strip
        // control characters so a hostile provider cannot break the UI.
        return queried.filterNot { it.isISOControl() }.take(200).ifBlank { fallback }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
