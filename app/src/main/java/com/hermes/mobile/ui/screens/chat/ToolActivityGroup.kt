package com.hermes.mobile.ui.screens.chat
import com.hermes.mobile.ui.theme.HermesSpacing

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hermes.mobile.data.model.*
import com.hermes.mobile.ui.theme.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

private data class ToolLine(val head: String, val label: String, val status: String, val duration: String)

@Composable
fun ToolActivityGroup(jsonLines: String) {
    var expanded by remember(jsonLines) { mutableStateOf(false) }
    val lines = remember(jsonLines) {
        try {
            val arr = org.json.JSONArray(jsonLines)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ToolLine(
                    o.optString("e", "⚙️") + " " + o.optString("n", "tool"),
                    o.optString("l", ""),
                    o.optString("s", "completed"),
                    o.optString("u", "")
                )
            }
        } catch (_: Exception) { emptyList() }
    }
    if (lines.isEmpty()) return
    // Bluish, collapsed to the first two calls + "N more" — tap to expand.
    // Tints the whole agent-work trail (tools/MCP/skills) distinctly from
    // the prose answer, like IDE fold regions.
    val shown = if (expanded) lines else lines.take(2)
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.07f),
        border = androidx.compose.foundation.BorderStroke(
            1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = HermesSpacing.xxs)
            .clip(MaterialTheme.shapes.small)
            .clickable { expanded = !expanded }
    ) {
        Column(modifier = Modifier.padding(start = 10.dp, end = 26.dp, top = HermesSpacing.xs, bottom = HermesSpacing.xs)) {
            if (!expanded && lines.size > 2) {
                Text(
                    text = "Agent work · ${lines.size} steps",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = HermesSpacing.xxs)
                )
            }
            shown.forEach { line ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 0.5.dp)
                ) {
                    Text(
                        text = if (line.status == "failed") "✕" else if (line.status == "running") "◌" else "✓",
                        style = MaterialTheme.typography.labelSmall,
                        color = when (line.status) {
                            "failed" -> MaterialTheme.colorScheme.error
                            "running" -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.secondary
                        }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = line.head,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.95f),
                        maxLines = 1
                    )
                    if (line.label.isNotBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = line.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    if (line.duration.isNotBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(line.duration, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), maxLines = 1)
                    }
                }
            }
            if (lines.size > 2) {
                Text(
                    text = if (!expanded) "show all ${lines.size} steps" else "collapse",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                    modifier = Modifier.padding(top = HermesSpacing.xxs)
                )
            }
        }
    }
}
