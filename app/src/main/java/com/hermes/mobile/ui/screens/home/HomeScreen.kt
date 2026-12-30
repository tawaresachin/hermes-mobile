package com.hermes.mobile.ui.screens.home
import com.hermes.mobile.ui.theme.HermesSpacing
import com.hermes.mobile.ui.theme.HermesMotion

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.VectorConverter
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.ViewKanban
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hermes.mobile.data.model.ConnectionStatus
import com.hermes.mobile.data.model.Session
import com.hermes.mobile.data.local.HomeUiStore
import com.hermes.mobile.data.repository.HermesRepository
import com.hermes.mobile.ui.components.HermesWatermark
import com.hermes.mobile.ui.theme.AccentContainerLight
import com.hermes.mobile.ui.theme.ErrorRed
import com.hermes.mobile.ui.theme.HermesAccent
import com.hermes.mobile.ui.theme.HermesPrimary
import com.hermes.mobile.ui.theme.HermesPrimaryDark
import com.hermes.mobile.ui.theme.HermesSecondary
import com.hermes.mobile.ui.theme.HermesSecondaryDark
import com.hermes.mobile.ui.theme.SuccessGreen
import com.hermes.mobile.ui.theme.WarningAmber
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription

// ─── UI State ───

data class HomeUiState(
    val greeting: String = "Good Morning",
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val connectionLatency: Long = 0L,
    val serverBaseUrl: String = "",
    val isLoading: Boolean = false,
    val error: String? = null,
    val sessions: List<Session> = emptyList(),
    /** Full server-synced count; [sessions] is capped to the recent 10. */
    val sessionTotal: Int = 0,
)

// ─── ViewModel ───

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: HermesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    // Rolling latency history — a single RTT over Tailscale jitters wildly
    // (14ms vs 167ms); the DISPLAYED value is the median of the last 5
    // samples so tapping 'Connected' shows a stable number.
    private val latencyHistory = ArrayDeque<Long>()
    // Home is the first screen after pairing; without this, "Recent sessions"
    // stayed empty until the user opened Sessions (the only sync trigger).
    private var sessionSyncInFlight = false

    private fun medianOf(values: List<Long>): Long {
        if (values.isEmpty()) return 0L
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid]
        else (sorted[mid - 1] + sorted[mid]) / 2
    }

    init {
        observeSessions()
        updateGreeting()
        checkConnection()
        // Poll connection every 5s when not connected
        viewModelScope.launch {
            while (isActive) {
                delay(5000)
                val current = _uiState.value.connectionStatus
                if (current != ConnectionStatus.CONNECTED) {
                    checkConnection()
                }
            }
        }
    }

    private fun observeSessions() {
        viewModelScope.launch {
            repository.allSessions.collect { sessions ->
                _uiState.update { state ->
                    state.copy(sessions = sessions.take(10), sessionTotal = sessions.size)
                }
            }
        }
    }

    private fun updateGreeting() {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greeting = when (hour) {
            in 0..4 -> "Late Night"
            in 5..11 -> "Good Morning"
            in 12..16 -> "Good Afternoon"
            in 17..20 -> "Good Evening"
            else -> "Good Night"
        }
        _uiState.update { state -> state.copy(greeting = greeting) }
    }

    fun checkConnection() {
        viewModelScope.launch {
            _uiState.update { state -> state.copy(connectionStatus = ConnectionStatus.CONNECTING) }
            // Use saved config (from Settings) instead of blank defaults
            val savedConfig = repository.getSavedConfig()
            if (savedConfig != null) {
                // Check connection with saved config (won't overwrite with empty values).
                // ONE call — RTT measured on the same request (was: two calls).
                val start = System.currentTimeMillis()
                val status = repository.checkConnection(savedConfig)
                val latency = if (status == ConnectionStatus.CONNECTED) {
                    val measured = System.currentTimeMillis() - start
                    latencyHistory.addLast(measured)
                    while (latencyHistory.size > 5) latencyHistory.removeFirst()
                    medianOf(latencyHistory.toList())
                } else 0L
                _uiState.update { state ->
                    state.copy(
                        connectionStatus = status,
                        serverBaseUrl = savedConfig.baseUrl,
                        connectionLatency = latency
                    )
                }
                if (status == ConnectionStatus.CONNECTED && !sessionSyncInFlight) {
                    sessionSyncInFlight = true
                    viewModelScope.launch {
                        try {
                            repository.syncAllSessionsFromServer()
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            // Offline/transient: the next resume retries.
                        } finally {
                            sessionSyncInFlight = false
                        }
                    }
                }
            } else {
                // No config saved yet — show disconnected state
                _uiState.update { state ->
                    state.copy(
                        connectionStatus = ConnectionStatus.DISCONNECTED,
                        serverBaseUrl = "http://localhost:8642"
                    )
                }
            }
        }
    }

    fun createNewSession(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.update { state -> state.copy(isLoading = true) }
            try {
                val session = repository.createSession()
                onCreated(session.id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // Surface the failure instead of leaving the button
                // disabled forever on a DB error.
                _uiState.update { state -> state.copy(isLoading = false, error = "Could not create session") }
            } finally {
                _uiState.update { state -> state.copy(isLoading = false) }
            }
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            repository.deleteSession(sessionId)
        }
    }

    /** Dismiss the transient error banner (creation failures used to stick
     * until the ViewModel died). */
    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    fun renameSession(sessionId: String, title: String) {
        viewModelScope.launch {
            repository.renameSession(sessionId, title)
        }
    }

    fun refreshConnection() {
        checkConnection()
    }
}

// ─── HomeScreen Composable ───

@Composable
fun HomeScreen(
    onNavigateToChat: (String) -> Unit,
    onNavigateToSessions: () -> Unit,
    onNavigateToVoice: () -> Unit,
    onNavigateToTerminal: () -> Unit,
    onNavigateToKanban: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()

    // Long-press target for the rename dialog
    var renameTarget by remember { mutableStateOf<Session?>(null) }
    // Menu delete asks first; the swipe gesture is deliberate enough already.
    var deleteTarget by remember { mutableStateOf<Session?>(null) }

    // Re-check connection when returning from Settings
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshConnection()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
        HermesWatermark()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = HermesSpacing.lg)
        ) {
            HomeHeader(
                greeting = uiState.greeting,
                status = uiState.connectionStatus,
                serverUrl = uiState.serverBaseUrl,
                onRefresh = { viewModel.refreshConnection() }
            )

            uiState.error?.let { err ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = HermesSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = HermesSpacing.xs)
                    )
                    IconButton(
                        onClick = { viewModel.clearError() },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Dismiss error",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    top = HermesSpacing.md,
                    bottom = HermesSpacing.xl
                )
            ) {
                item(key = "feature_pills") {
                    HomeFeaturePills(
                        onNavigateToVoice = onNavigateToVoice,
                        onNavigateToSessions = onNavigateToSessions,
                        onNavigateToTerminal = onNavigateToTerminal,
                        onNavigateToKanban = onNavigateToKanban
                    )
                }

                item(key = "recent_header") {
                    RecentSessionsHeader(
                        sessionCount = uiState.sessionTotal,
                        onSeeAll = onNavigateToSessions
                    )
                }

            if (uiState.sessions.isEmpty()) {
                item(key = "empty_sessions") {
                    EmptySessionsPlaceholder()
                }
            } else {
                itemsIndexed(
                    items = uiState.sessions,
                    key = { _, it -> it.id }
                ) { index, session ->
                    Column {
                        SwipeableSessionItem(
                            session = session,
                            onClick = { onNavigateToChat(session.id) },
                            onDelete = { deleteTarget = session },
                            onRename = { renameTarget = session },
                            onMenuDelete = { deleteTarget = session }
                        )
                        if (index < uiState.sessions.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                modifier = Modifier.padding(start = 64.dp)
                            )
                        }
                    }
                }
            }
        }
        }
        }

        // Rename dialog (long-press a session row)
        renameTarget?.let { target ->
            com.hermes.mobile.ui.components.RenameSessionDialog(
                currentTitle = target.title ?: "",
                onDismiss = { renameTarget = null },
                onRename = { name ->
                    viewModel.renameSession(target.id, name)
                    renameTarget = null
                }
            )
        }

        // Delete confirmation (row overflow menu)
        deleteTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { deleteTarget = null },
                title = { Text("Delete chat?") },
                text = {
                    Text("\"${target.title?.takeIf { it.isNotBlank() } ?: "Untitled Session"}\" and its messages will be removed — locally and on the server.")
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.deleteSession(target.id)
                        deleteTarget = null
                    }) { Text("Delete") }
                },
                dismissButton = {
                    TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
                }
            )
        }
    }
}

// ─── Home header (word-only greeting + status line) ───

@Composable
internal fun HomeHeader(
    greeting: String,
    status: ConnectionStatus,
    serverUrl: String,
    onRefresh: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = greeting,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = HermesSpacing.lg)
        )
        Spacer(modifier = Modifier.height(HermesSpacing.xs))

        val (icon, tint, statusText) = when (status) {
            ConnectionStatus.CONNECTED -> Triple(
                Icons.Outlined.CheckCircle, SuccessGreen,
                "Connected · ${serverHost(serverUrl)}"
            )
            ConnectionStatus.CONNECTING -> Triple(
                Icons.Outlined.Sync, MaterialTheme.colorScheme.onSurfaceVariant,
                "Connecting…"
            )
            ConnectionStatus.DISCONNECTED -> Triple(
                Icons.Outlined.ErrorOutline, MaterialTheme.colorScheme.onSurfaceVariant,
                "Disconnected"
            )
            ConnectionStatus.ERROR -> Triple(
                Icons.Outlined.ErrorOutline, ErrorRed,
                if (serverUrl.isBlank()) "Connection Error" else "Can't reach ${serverHost(serverUrl)}"
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .clickable(onClick = onRefresh)
                .padding(horizontal = HermesSpacing.xs, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun serverHost(url: String): String =
    url.removePrefix("https://").removePrefix("http://").trimEnd('/')

/** The four Home entries (not tabs), folded into one expandable card. */
@Composable
internal fun HomeFeaturePills(
    onNavigateToVoice: () -> Unit,
    onNavigateToSessions: () -> Unit,
    onNavigateToTerminal: () -> Unit,
    onNavigateToKanban: () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth().padding(top = HermesSpacing.md)) {
        // Header with expand/collapse toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .padding(vertical = HermesSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Features",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.weight(1f))
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 2x2 grid of feature cards, revealed on expand.
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(top = HermesSpacing.xs, bottom = HermesSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(HermesSpacing.sm)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(HermesSpacing.sm)) {
                    HomeFeatureCard(Icons.Outlined.Mic, "Voice", onNavigateToVoice, Modifier.weight(1f))
                    HomeFeatureCard(Icons.Outlined.History, "Sessions", onNavigateToSessions, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(HermesSpacing.sm)) {
                    HomeFeatureCard(Icons.Outlined.Terminal, "Terminal", onNavigateToTerminal, Modifier.weight(1f))
                    HomeFeatureCard(Icons.Outlined.ViewKanban, "Kanban", onNavigateToKanban, Modifier.weight(1f))
                }
            }
        }
    }
}

/** One tile in the Features grid: accent icon chip over the label, outlined card. */
@Composable
private fun HomeFeatureCard(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HermesSpacing.sm, vertical = HermesSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(HermesPrimary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = HermesPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

// ─── Recent Sessions Header ───

@Composable
private fun RecentSessionsHeader(
    sessionCount: Int,
    onSeeAll: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Recent sessions",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = HermesSpacing.md)
        )

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = "$sessionCount total",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = HermesSpacing.xxs)
        )

        // Clickable "See all" instead of IconButton to avoid min-size clipping
        Row(
            modifier = Modifier
                .clickable(onClick = onSeeAll)
                .padding(horizontal = HermesSpacing.xs, vertical = HermesSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "See all",
                style = MaterialTheme.typography.labelMedium,
                color = HermesPrimary,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.width(HermesSpacing.xxs))
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "See all",
                tint = HermesPrimary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

// ─── Empty Sessions Placeholder ───

@Composable
private fun EmptySessionsPlaceholder() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(HermesSpacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(HermesSpacing.lg))
            Text(
                text = "No recent sessions",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(HermesSpacing.xs))
            Text(
                text = "Start a new chat or resume a previous one",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                textAlign = TextAlign.Center
            )
        }
    }
}

// ─── Swipeable Session Item ───

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableSessionItem(
    session: Session,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit,
    onMenuDelete: () -> Unit
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { dismissValue ->
            // Never destroy a conversation from a gesture alone: a full
            // EndToStart swipe asks the same confirmation dialog as the menu.
            // Returning false springs the row back so the list stays stable
            // while the dialog is open.
            if (dismissValue == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                false
            } else {
                true
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            // Delete background revealed on swipe
            val dismissValue = dismissState.currentValue
            val bgColor by animateColorAsState(
                targetValue = if (dismissValue == SwipeToDismissBoxValue.EndToStart) {
                    ErrorRed.copy(alpha = 0.2f)
                } else {
                    Color.Transparent
                },
                animationSpec = tween(HermesMotion.durMedium),
                label = "dismissBgColor"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(MaterialTheme.shapes.large)
                    .background(bgColor)
                    .padding(end = HermesSpacing.xl),
                contentAlignment = Alignment.CenterEnd
            ) {
                val scale by animateFloatAsState(
                    targetValue = if (dismissValue == SwipeToDismissBoxValue.EndToStart) 1.2f else 1f,
                    animationSpec = tween(HermesMotion.durMedium),
                    label = "deleteIconScale"
                )
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = "Delete session",
                    tint = ErrorRed,
                    modifier = Modifier.scale(scale)
                )
            }
        },
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true
    ) {
        SessionItem(
            session = session,
            onClick = onClick,
            onRename = onRename,
            onMenuDelete = onMenuDelete
        )
    }
}

// ─── Session Item (Telegram-style row) ───

// Cached — SimpleDateFormat is expensive to construct per row per frame.
private val relTimeDateFmt = java.time.format.DateTimeFormatter.ofPattern("d MMM")

private fun formatRelativeTime(timestamp: Long): String {
    val diff = System.currentTimeMillis() - timestamp
    return when {
        diff < 60_000L -> "now"
        diff < 3_600_000L -> "${diff / 60_000L}m"
        diff < 86_400_000L -> "${diff / 3_600_000L}h"
        diff < 7L * 86_400_000L -> "${diff / 86_400_000L}d"
        else -> relTimeDateFmt.format(
            java.time.Instant.ofEpochMilli(timestamp).atZone(java.time.ZoneId.systemDefault()))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SessionItem(
    session: Session,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onMenuDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val titleText = remember(session.title) {
        if (session.title.isNullOrBlank()) "Untitled Session" else session.title!!
    }
    val preview = when {
        session.messageCount <= 0 -> "No messages"
        session.messageCount == 1 -> "1 message"
        else -> "${session.messageCount} messages"
    }
    val timeText = remember(session.updatedAt) { formatRelativeTime(session.updatedAt) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Opaque surface: without this, the red swipe-delete layer +
            // trash icon show through the transparent row and sit on top of
            // the trailing timestamp even at rest.
            .background(MaterialTheme.colorScheme.background)
            .combinedClickable(onClick = onClick, onLongClick = onRename)
            .padding(horizontal = HermesSpacing.sm, vertical = HermesSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Circular avatar with the chat-bubble glyph in accent
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(AccentContainerLight),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.ChatBubbleOutline,
                contentDescription = null,
                tint = HermesPrimary,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        // Title + preview
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = titleText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(HermesSpacing.xxs))
            Text(
                text = preview,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Relative time
        Text(
            text = timeText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )

        Spacer(modifier = Modifier.width(HermesSpacing.xs))

        // Discoverable actions: swipe-to-delete has no affordance of its own.
        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Session options",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Rename") },
                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onRename()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Delete") },
                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onMenuDelete()
                    }
                )
            }
        }
    }
}
