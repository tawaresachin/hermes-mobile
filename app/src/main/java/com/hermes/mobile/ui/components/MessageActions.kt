package com.hermes.mobile.ui.components
import com.hermes.mobile.ui.theme.HermesSpacing

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hermes.mobile.data.model.Message
import com.hermes.mobile.data.model.MessageRole

/**
 * Telegram-style per-message action sheet (long-press menu).
 * Copy / Reply / Delete always; Regenerate for assistant replies.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun MessageActionSheet(
    message: Message,
    onCopy: () -> Unit,
    onReply: () -> Unit,
    onDelete: () -> Unit,
    onForward: (() -> Unit)? = null,
    onFork: (() -> Unit)? = null,
    onRegenerate: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onSelect: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val isUser = message.role == MessageRole.USER
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(bottom = HermesSpacing.xl)) {
            // Header: who sent it + timestamp
            Text(
                text = if (isUser) "Your message" else "Hermes",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = HermesSpacing.xs)
            )
            Text(
                text = message.content.ifBlank { "(attachment)" }.take(120),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(modifier = Modifier.height(HermesSpacing.md))

            if (onSelect != null) {
                SheetActionRow(Icons.Filled.CheckCircleOutline, "Select") { onSelect() }
                HorizontalDivider(modifier = Modifier.padding(horizontal = HermesSpacing.md))
            }
            SheetActionRow(Icons.Filled.ContentCopy, "Copy") { onCopy() }
            SheetActionRow(Icons.AutoMirrored.Filled.Reply, "Reply") { onReply() }
            if (isUser && onEdit != null) {
                SheetActionRow(Icons.Filled.Edit, "Edit") { onEdit() }
            }
            if (onForward != null) {
                SheetActionRow(Icons.AutoMirrored.Filled.Forward, "Forward") { onForward() }
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = HermesSpacing.md))
            if (!isUser && onRegenerate != null) {
                SheetActionRow(Icons.Filled.Refresh, "Regenerate") { onRegenerate() }
            }
            if (onFork != null) {
                SheetActionRow(Icons.AutoMirrored.Filled.CallSplit, "Fork chat from here") { onFork() }
            }
            SheetActionRow(Icons.Filled.Delete, "Delete", tint = MaterialTheme.colorScheme.error) { onDelete() }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.width(HermesSpacing.xl))
        Spacer(modifier = Modifier.width(HermesSpacing.lg))
        Text(text = label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}

/**
 * Telegram-style attach sheet: Gallery (photo picker) or File (document).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AttachSheet(
    onGallery: () -> Unit,
    onFile: () -> Unit,
    onCamera: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(bottom = HermesSpacing.xl)) {
            Text(
                text = "Attach",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = HermesSpacing.sm)
            )
            SheetActionRow(Icons.Filled.PhotoCamera, "Camera") { onCamera() }
            SheetActionRow(Icons.Filled.PhotoLibrary, "Gallery") { onGallery() }
            SheetActionRow(Icons.Filled.AttachFile, "File") { onFile() }
        }
    }
}

/**
 * Telegram-style reply bar: shows the quoted message above the input
 * with a ✕ to cancel. The quote preview uses the arrow-back glyph.
 */
@Composable
fun ReplyBar(
    message: Message,
    onCancel: () -> Unit,
) {
    val isUser = message.role == MessageRole.USER
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HermesSpacing.md, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = HermesSpacing.md, vertical = HermesSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.width(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isUser) "Replying to you" else "Replying to Hermes",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = message.content.ifBlank { "(attachment)" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(HermesSpacing.sm))
            // 20dp was a thin strip in the reply bar; IconButton keeps the
            // platform's 48dp minimum target.
            IconButton(onClick = onCancel, modifier = Modifier.size(36.dp)) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Cancel reply",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
