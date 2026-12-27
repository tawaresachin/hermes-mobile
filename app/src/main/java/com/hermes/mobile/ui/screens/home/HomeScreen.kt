package com.hermes.mobile.ui.screens.home
import com.hermes.mobile.ui.theme.HermesSpacing
import com.hermes.mobile.ui.theme.HermesMotion

import android.os.SystemClock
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
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Delete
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

// ─── Drawer geometry (right-edge feature drawer overlay) ───
private const val DRAWER_WIDTH_DP = 280
private const val MENU_ACTION_GUARD_MS = 250L

/** The tap that opens the drawer must not also fire New chat or a drawer
 *  item: the overlay is composed during that gesture and can be re-hit-
 *  tested for its release. Actions are ignored for one short window after
 *  opening. */
internal class MenuActionGate(
    private val guardMs: Long = MENU_ACTION_GUARD_MS,
    private val clock: () -> Long = { SystemClock.uptimeMillis() }
) {
    private var blockedUntil = 0L

    fun arm() { blockedUntil = clock() + guardMs }
    fun ready(): Boolean = clock() >= blockedUntil
    fun run(action: () -> Unit) { if (ready()) action() }
}

// ─── UI State ───

data class HomeUiState(
    val greeting: String = "Good Morning",
    val greetingEmoji: String = "🌅",
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val connectionLatency: Long = 0L,
    val serverBaseUrl: String = "",
    val isLoading: Boolean = false,
    val error: String? = null,
    val sessions: List<Session> = emptyList(),
    /** Full server-synced count; [sessions] is capped to the recent 10. */
    val sessionTotal: Int = 0,
    /** Agent-side Kanban mode — gates the drawer entry (server truth, polled). */
    val kanbanEnabled: Boolean = false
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
        refreshKanbanMode()
        // Poll connection every 5s when not connected
        viewModelScope.launch {
            while (isActive) {
                delay(5000)
                val current = _uiState.value.connectionStatus
                if (current != ConnectionStatus.CONNECTED) {
                    checkConnection()
                }
                refreshKanbanMode()
            }
        }
    }

    /** Kanban is an agent-side switch; poll it so the Home drawer entry
     * appears/disappears without a Settings round-trip. */
    fun refreshKanbanMode() {
        viewModelScope.launch {
            val res = repository.kanbanMode()
            val enabled = res.body?.optBoolean("ok", false) == true &&
                res.body?.optBoolean("available", true) == true &&
                res.body?.optBoolean("enabled", false) == true
            if (_uiState.value.kanbanEnabled != enabled) {
                _uiState.update { it.copy(kanbanEnabled = enabled) }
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
        val (greeting, emoji) = when (hour) {
            in 0..4 -> "Late Night" to "🌙"
            in 5..11 -> "Good Morning" to "🌅"
            in 12..16 -> "Good Afternoon" to "☀️"
            in 17..20 -> "Good Evening" to "🌆"
            else -> "Good Night" to "🌙"
        }
        _uiState.update { state -> state.copy(greeting = greeting, greetingEmoji = emoji) }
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
        val context = LocalContext.current
        // Feature drawer state: CLOSED by default (HomeUiStore),
        // remembered across restarts; an item tap or scrim tap
        // auto-collapses it.
        var panelOpen by remember { mutableStateOf(HomeUiStore.panelOpen(context)) }
        val menuGate = remember { MenuActionGate() }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = HermesSpacing.lg)
        ) {
            // ── Fixed header (Telegram-style: title + status line) ──
            HomeHeader(
                greeting = uiState.greeting,
                emoji = uiState.greetingEmoji,
                status = uiState.connectionStatus,
                serverUrl = uiState.serverBaseUrl,
                latency = uiState.connectionLatency,
                onRefresh = { viewModel.refreshConnection() },
                panelOpen = panelOpen,
                onTogglePanel = {
                    if (!panelOpen) menuGate.arm()
                    panelOpen = !panelOpen
                    HomeUiStore.setPanelOpen(context, panelOpen)
                },
                onNewChat = { menuGate.run { viewModel.createNewSession(onCreated = onNavigateToChat) } },
                newChatEnabled = !uiState.isLoading
            )

            // (the feature drawer is rendered as an opaque overlay in
            //  the outer BoxScope — see below)

            // ── Error surface (e.g. session creation failure) ──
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

            // ── Scrollable: recent sessions list ──
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    top = HermesSpacing.md,
                    bottom = HermesSpacing.xl
                )
            ) {
                // ── Recent Sessions ──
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
                        // Telegram-style thin divider between rows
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

        // ── Feature drawer overlay: slides in from the right edge,
        // full height (top to bottom), fully OPAQUE — no scrim, no
        // shadow, no alpha. The surroundings keep their normal color;
        // only the panel's own solid surface is added.
        //
        // Composed ONLY while open (or mid close-animation, while the
        // slide hasn't finished). A closed drawer leaves no overlay
        // node behind, so it can never intercept Home taps.
        // (Lives in the outer BoxScope: .align is a BoxScope modifier,
        // and panelOpen/context are declared here.)
        val slideX by animateDpAsState(
            targetValue = if (panelOpen) 0.dp else DRAWER_WIDTH_DP.dp,
            animationSpec = tween(HermesMotion.durShort),
            label = "drawerX"
        )

        if (panelOpen || slideX < DRAWER_WIDTH_DP.dp) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxHeight()
                    .width(DRAWER_WIDTH_DP.dp)
                    .offset(x = slideX)
            ) {
                val closeDrawer = {
                    panelOpen = false
                    HomeUiStore.setPanelOpen(context, false)
                }
                FeatureDrawerCard(
                    onDismiss = { menuGate.run(closeDrawer) },
                    onVoiceInput = { menuGate.run { closeDrawer(); onNavigateToVoice() } },
                    onResumeSession = { menuGate.run { closeDrawer(); onNavigateToSessions() } },
                    onTerminal = { menuGate.run { closeDrawer(); onNavigateToTerminal() } },
                    kanbanEnabled = uiState.kanbanEnabled,
                    onKanban = { menuGate.run { closeDrawer(); onNavigateToKanban() } }
                )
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

// ─── Compact Home Header (greeting + connection line) ───

@Composable
internal fun HomeHeader(
    greeting: String,
    emoji: String,
    status: ConnectionStatus,
    serverUrl: String,
    latency: Long,
    onRefresh: () -> Unit,
    panelOpen: Boolean,
    onTogglePanel: () -> Unit,
    onNewChat: () -> Unit,
    newChatEnabled: Boolean
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // Greeting row with the actions cluster on the trailing edge:
        // [ + new chat ] [ hamburger ] — standard top-right menu mental
        // model; New chat is a distinct plus icon, not a menu item.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$emoji $greeting",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Hermes Mobile",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // M3's IconButton takes no contentDescription; an Icon with a
            // non-null description inside the button merges into the
            // button's accessibility label automatically.
            IconButton(onClick = onNewChat, enabled = newChatEnabled) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "New chat",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
            IconButton(onClick = onTogglePanel) {
                Icon(
                    imageVector = if (panelOpen) Icons.Filled.Close else Icons.Filled.Menu,
                    contentDescription = if (panelOpen) "Close features menu" else "Open features menu",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(HermesSpacing.md))

        // Slim connection line (tap to refresh) — no hero card.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .clickable(onClick = onRefresh)
                .padding(horizontal = HermesSpacing.xs, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val dotColor = when (status) {
                ConnectionStatus.CONNECTED -> SuccessGreen
                ConnectionStatus.CONNECTING -> WarningAmber
                ConnectionStatus.DISCONNECTED -> MaterialTheme.colorScheme.onSurfaceVariant
                ConnectionStatus.ERROR -> ErrorRed
            }
            val statusText = when (status) {
                ConnectionStatus.CONNECTED -> "Connected"
                ConnectionStatus.CONNECTING -> "Connecting…"
                ConnectionStatus.DISCONNECTED -> "Disconnected"
                ConnectionStatus.ERROR -> if (serverUrl.isBlank()) "Connection Error" else "Can't reach $serverUrl"
            }
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(HermesSpacing.sm))
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelLarge,
                color = if (status == ConnectionStatus.CONNECTED) SuccessGreen
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (status == ConnectionStatus.CONNECTED) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "· ${latency}ms",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = serverUrl.ifBlank { "Not configured" },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ─── Feature drawer card: opaque, full-height, right edge.
// One solid surface in the page's own background color — no scrim,
// no dimming, no shadow, no alpha. Slides in horizontally.
// Dismisses via its own top-right close button (with no scrim there
// is no "tap outside", and the panel's top edge covers the header's
// hamburger, so this button is required).
// New features = one more FeaturePill row in this Column.

@Composable
internal fun FeatureDrawerCard(
    onDismiss: () -> Unit,
    onVoiceInput: () -> Unit,
    onResumeSession: () -> Unit,
    onTerminal: () -> Unit,
    kanbanEnabled: Boolean = false,
    onKanban: () -> Unit = {}
) {
    // Opaque and uniform: exactly the page surface color, 100% alpha.
    Surface(
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = HermesSpacing.lg, top = HermesSpacing.lg, end = HermesSpacing.lg, bottom = HermesSpacing.md)
        ) {
            // Close button: top-right of the panel itself.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close menu"
                    )
                }
            }
            Spacer(modifier = Modifier.height(HermesSpacing.sm))
            // Telegram-style glass tints: each row its own accent
            // (translucent over the opaque panel surface).
            FeaturePill(Icons.Filled.Mic, "Voice", onVoiceInput,
                accent = Color(0xFF1A73E8))
            Spacer(modifier = Modifier.height(10.dp))
            FeaturePill(Icons.Filled.History, "Sessions", onResumeSession,
                accent = Color(0xFF0F9D58))
            Spacer(modifier = Modifier.height(10.dp))
            FeaturePill(Icons.Filled.Terminal, "Terminal", onTerminal,
                accent = Color(0xFFE8710A))
            // Kanban is an opt-in agent feature: only show the entry once the
            // Settings toggle has actually enabled it on the server.
            if (kanbanEnabled) {
                Spacer(modifier = Modifier.height(10.dp))
                FeaturePill(Icons.Filled.Dashboard, "Kanban", onKanban,
                    accent = Color(0xFF6366F1))
            }
        }
    }
}

/** Vertical menu item — full width, 44dp touch target, icon + label +
 * chevron. Telegram-style glass: the accent tints the row background
 * (translucent) and the icon, over the opaque panel surface. */
@Composable
private fun FeaturePill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    accent: Color
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        shape = MaterialTheme.shapes.large,
        // Glass: translucent accent over the opaque panel — the
        // panel's solid background is what keeps the result uniform.
        color = accent.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = HermesSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1
            )
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = accent.copy(alpha = 0.6f),
                modifier = Modifier.size(16.dp)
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
        // Telegram-style circular avatar (colored bg + initial)
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(HermesPrimary),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = titleText.take(1).uppercase(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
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
