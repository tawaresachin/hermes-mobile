package com.hermes.mobile.ui.screens.sessions
import com.hermes.mobile.ui.theme.HermesSpacing

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Error
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.hermes.mobile.data.model.Session
import com.hermes.mobile.data.repository.HermesRepository
import com.hermes.mobile.ui.components.HermesWatermark
import com.hermes.mobile.ui.theme.*
import dagger.hilt.android.lifecycle.HiltViewModel
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject

// ═══════════════════════════════════════════════════════════════
//  SessionsViewModel  —  Hilt-injected, drives the sessions list
//  with real-time search, pull-to-refresh, and swipe-delete+undo.
// ═══════════════════════════════════════════════════════════════

@HiltViewModel
class SessionsViewModel @Inject constructor(
    private val repository: HermesRepository,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context
) : ViewModel() {

    /** Mutable search query — debounced before filtering. */
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    /** Trigger a re-combine of the sessions flow (for pull-to-refresh). */
    private val _refreshTrigger = MutableSharedFlow<Unit>(replay = 0)

    /** One-shot snackbar events for delete + undo. */
    private val _snackbarEvent = MutableSharedFlow<SnackbarMessage>()
    val snackbarEvent: SharedFlow<SnackbarMessage> = _snackbarEvent.asSharedFlow()

    /** Whether a manual refresh is in progress. */
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    // ── Server session status/source badges (Cursor-style inbox) ──
    // The server tracks lifecycle (idle/working/done/error) + source
    // (app/voice/swarm); the local DB has no such fields, so we poll.
    private val _serverStatus =
        MutableStateFlow<Map<String, Pair<String, String>>>(emptyMap())
    val serverStatus: StateFlow<Map<String, Pair<String, String>>> = _serverStatus.asStateFlow()

    /** The most recently deleted session — held for potential undo. */
    private var lastDeletedSession: Session? = null

    /** Its messages — Undo restores the conversation, not just the row. */
    private var lastDeletedMessages: List<com.hermes.mobile.data.model.Message> = emptyList()

    // ── Filtered sessions ────────────────────────────────────────

    // ── Pinned sessions (Telegram-style, persisted in prefs) ──
    private val _pinned = MutableStateFlow(loadPinnedIds())

    // ── Archived view (Telegram-style): the list shows active sessions;
    //    the header's archive icon flips into the archived-only view. ──
    private val _showArchived = MutableStateFlow(false)
    val showArchived: StateFlow<Boolean> = _showArchived.asStateFlow()
    private val _archivedCount = MutableStateFlow(0)
    val archivedCount: StateFlow<Int> = _archivedCount.asStateFlow()

    fun toggleShowArchived() { _showArchived.value = !_showArchived.value }

    /** Archive/unarchive (swipe-right affordance). Snackbar carries Undo.
     * `silent` = undo re-toggle: no toast, nothing to undo again. */
    fun setArchived(session: Session, archived: Boolean, silent: Boolean = false) {
        viewModelScope.launch {
            repository.setSessionArchived(session.id, archived)
            if (silent) return@launch
            _snackbarEvent.emit(
                SnackbarMessage(
                    text = "\"${session.title ?: "Untitled"}\" ${if (archived) "archived" else "unarchived"}",
                    actionLabel = "Undo",
                    undoKind = UndoKind.ARCHIVE,
                    archiveTarget = session,
                    archivedWas = archived,
                )
            )
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val filteredSessions: StateFlow<List<Session>> = combine(
        repository.allSessions,
        _searchQuery.debounce(300),
        _refreshTrigger.onStart { emit(Unit) },
        _pinned,
        _showArchived
    ) { sessions, query, _, pinned, showArchived ->
        _archivedCount.value = sessions.count { it.isActive && it.archived }
        val pool = sessions.filter { it.isActive && it.archived == showArchived }
        val base = if (query.isBlank()) pool
        else pool.filter { it.title?.contains(query, ignoreCase = true) == true || it.id.contains(query, ignoreCase = true) }
        // Telegram-style: pinned sessions float to the top.
        base.sortedByDescending { it.id in pinned }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Full-text content search across session messages. */
    val contentSearchResults: StateFlow<List<Session>> =
        _searchQuery.debounce(300)
            .flatMapLatest { query ->
                if (query.isBlank()) flowOf(emptyList())
                else {
                    val matchIds = repository.searchMessages(query).map { it.sessionId }.toSet()
                    flowOf(repository.allSessions.first().filter { it.id in matchIds })
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ── Pinned sessions (Telegram-style, persisted in prefs) ──
    private fun loadPinnedIds(): Set<String> {
        return try {
            appContext.getSharedPreferences(
                "hermes_sessions", android.content.Context.MODE_PRIVATE
            )?.getStringSet("pinned_sessions", emptySet()) ?: emptySet()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emptySet()
        }
    }

    private fun savePinnedIds(ids: Set<String>) {
        try {
            appContext.getSharedPreferences(
                "hermes_sessions", android.content.Context.MODE_PRIVATE
            )?.edit()?.putStringSet("pinned_sessions", ids)?.apply()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // ignore — pinning is best-effort
        }
    }

    val pinnedSessions: StateFlow<Set<String>> = _pinned.asStateFlow()

    fun togglePin(sessionId: String) {
        val next = _pinned.value.toMutableSet().apply {
            if (!add(sessionId)) remove(sessionId)
        }
        _pinned.value = next
        savePinnedIds(next)
    }

    // ── Actions ──────────────────────────────────────────────────

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    suspend fun loadMessages(sessionId: String): List<com.hermes.mobile.data.model.Message> =
        repository.getMessagesOnce(sessionId)

    fun refresh() {
        viewModelScope.launch {
            _isRefreshing.value = true
            syncFromServer()
            _refreshTrigger.emit(Unit)
            refreshServerStatus()
            // Brief delay so the spinner is always visible even on fast DB reads
            kotlinx.coroutines.delay(300)
            _isRefreshing.value = false
        }
    }

    /** Live durable runs (RunController): instant 'working' + 'needs input'
     * for sessions this device is running — no poll lag, no server round-trip.
     * Complements the server-status map (which also covers other surfaces). */
    val liveTurns: StateFlow<Map<String, com.hermes.mobile.data.runs.RunController.LiveTurn>> =
        repository.runController.turns

    /** Pull the full server session list (Hermes Desktop + Telegram + CLI +
     * other devices) into the local Room DB, then refresh live badges.
     * One paginated GET — runs on open, on every 10s poll, and on pull-to-
     * refresh. Transcripts import lazily when a session is first opened. */
    fun syncFromServer() {
        viewModelScope.launch {
            try {
                repository.syncAllSessionsFromServer()
                markSynced()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { }
        }
    }

    /** Poll the server's session status/source map (used on open + every
     * 10s while the tab is alive — cheap, one small GET). */
    fun refreshServerStatus() {
        viewModelScope.launch {
            try {
                val m = repository.fetchServerSessionStatus()
                if (m.isNotEmpty()) _serverStatus.value = m
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { }
        }
    }

    // ── Sync throttle ──
    // The 10s poll runs in a repeatOnLifecycle(STARTED) loop, so returning
    // to the tab fires another round immediately. Skip the first round if a
    // sync finished within the last 10s — otherwise tab-flicking N times
    // costs N full paginated GETs.
    private var lastSyncInMs: Long = 0L
    private val syncIntervalMs = 10_000L

    /** True if a sync finished less than [syncIntervalMs] ago. */
    fun isSyncDueNow(): Boolean =
        System.currentTimeMillis() - lastSyncInMs >= syncIntervalMs

    /** Record that a sync round just finished. */
    fun markSynced() { lastSyncInMs = System.currentTimeMillis() }

    /**
     * Delete a session and emit a snackbar event with an Undo action.
     * The deleted [Session] is kept in memory so it can be restored.
     */
    private var pendingServerDelete: Job? = null
    private var graceId: String? = null

    /** End a delete-grace window: tombstone clears ONLY if the server
     * confirmed the delete. If it didn't (offline, transient error), the
     * tombstone persists (sync keeps hiding the row) and flushPending-
     * DeleteGrace retries the DELETE on next launch. Clearing on failure
     * was the ghost bug: next 10s poll re-imported the still-live row. */
    private suspend fun flushGrace(sid: String) {
        val ok = try { repository.deleteByServerId(sid) } catch (_: Exception) { false }
        if (ok) repository.clearDeleteGrace(sid)
    }

    fun deleteSession(session: Session) {
        // A second delete replaces the pending one. The user already
        // committed to the first (no Undo), so FLUSH its server delete now
        // instead of cancelling it — cancelling resurrects it on the next
        // sync poll (exactly the "deleted session came back" bug).
        pendingServerDelete?.cancel()
        graceId?.let { gid ->
            viewModelScope.launch {
                flushGrace(gid)
            }
        }
        graceId = null
        viewModelScope.launch {
            // Snapshot BEFORE delete — Undo restores the conversation.
            lastDeletedMessages = repository.getMessagesOnce(session.id)
            // Capture the gateway id BEFORE the local delete — purging the
            // continuity map afterwards would make it unresolvable.
            val sid = repository.serverIdFor(session.id)
            try {
                repository.deleteSessionLocalOnly(session.id)
                // Tombstone so the 10s sync doesn't re-import during the
                // grace window (server still has the row). Keyed by the
                // SERVER id — that's what sync compares against.
                sid?.let { repository.addDeleteGrace(it); graceId = it }
                // Defer the server delete until the Undo window is over.
                // The snackbar is SnackbarDuration.Short (~4s); 6s is safe.
                // A sync poll before this fires cannot re-import the row
                // (deleteSessionOnServer removes the mapping afterwards),
                // and on cancel the next sync simply re-lists a still-live
                // session — data-safe either way.
                pendingServerDelete = viewModelScope.launch {
                    kotlinx.coroutines.delay(6_000)
                    sid?.let { flushGrace(it) }
                    graceId = null
                }
                lastDeletedSession = session
                _snackbarEvent.emit(
                    SnackbarMessage(
                        text = "\"${session.title ?: "Untitled"}\" deleted",
                        actionLabel = "Undo"
                    )
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // If delete fails, try a direct local-only delete
                try {
                    repository.deleteSessionLocalOnly(session.id)
                    sid?.let {
                        repository.addDeleteGrace(it)
                        graceId = it
                        pendingServerDelete = viewModelScope.launch {
                            kotlinx.coroutines.delay(6_000)
                            flushGrace(it)
                            graceId = null
                        }
                    }
                    lastDeletedSession = session
                    _snackbarEvent.emit(
                        SnackbarMessage(
                            text = "\"${session.title ?: "Untitled"}\" deleted",
                            actionLabel = "Undo"
                        )
                    )
                } catch (e2: Exception) {
                    _snackbarEvent.emit(
                        SnackbarMessage(
                            text = "Delete failed: ${e2.message ?: "unknown"}",
                            actionLabel = null
                        )
                    )
                }
            }
        }
    }

    /** Rename a session (local-only metadata change). */
    fun renameSession(sessionId: String, title: String) {
        viewModelScope.launch {
            repository.renameSession(sessionId, title)
        }
    }

    /**
     * Restore the most recently deleted session.
     * Called when the user taps "Undo" on the snackbar.
     */
    fun restoreLastDeleted() {
        val session = lastDeletedSession ?: return
        val messages = lastDeletedMessages
        // Undo pressed inside the grace window — cancel the server delete
        // so the session (and its transcript) stays intact.
        pendingServerDelete?.cancel()
        pendingServerDelete = null
        graceId?.let { repository.clearDeleteGrace(it) }
        graceId = null
        viewModelScope.launch {
            try {
                repository.restoreSession(session, messages)
                lastDeletedSession = null
                lastDeletedMessages = emptyList()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // Never paper over a failed restore with a NEW empty session:
                // the user asked for their conversation back, and a blank row
                // both loses the transcript and looks like success.
                _snackbarEvent.emit(
                    SnackbarMessage(
                        text = "Could not restore the conversation. Try again.",
                        actionLabel = null
                    )
                )
            }
        }
    }
}

// ── Snackbar event data ──────────────────────────────────────────

data class SnackbarMessage(
    val text: String,
    val actionLabel: String? = null,
    /** Which Undo the snackbar belongs to — delete restores the session,
     * archive flips the flag back. */
    val undoKind: UndoKind = UndoKind.DELETE,
    val archiveTarget: Session? = null,
    val archivedWas: Boolean = false,
)

enum class UndoKind { DELETE, ARCHIVE }

// ═══════════════════════════════════════════════════════════════
//  SessionsScreen  composable
// ═══════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionsScreen(
    paddingValues: PaddingValues,
    onSessionSelected: (String) -> Unit,
    onNewChat: () -> Unit,
    viewModel: SessionsViewModel = hiltViewModel()
) {
    val sessions by viewModel.filteredSessions.collectAsState()
    val contentMatches by viewModel.contentSearchResults.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val showArchived by viewModel.showArchived.collectAsState()
    val archivedCount by viewModel.archivedCount.collectAsState()

    val displaySessions = if (contentMatches.isNotEmpty() && searchQuery.isNotBlank()) {
        // Merge content-search matches to the top of the session list
        val matchIds = contentMatches.map { it.id }.toSet()
        sessions.sortedByDescending { it.id in matchIds }
    } else sessions
    val snackbarHostState = remember { SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current

    // Long-press target: action menu (rename / export) then rename dialog
    var actionTarget by remember { mutableStateOf<Session?>(null) }
    var renameTarget by remember { mutableStateOf<Session?>(null) }
    val exportScope = rememberCoroutineScope()

    // ── Snackbar event collector ───────────────────────────────
    LaunchedEffect(Unit) {
        viewModel.snackbarEvent.collect { msg ->
            val result = snackbarHostState.showSnackbar(
                message = msg.text,
                actionLabel = msg.actionLabel,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                when (msg.undoKind) {
                    UndoKind.ARCHIVE -> msg.archiveTarget?.let {
                        viewModel.setArchived(it, !msg.archivedWas, silent = true)
                    }
                    UndoKind.DELETE -> viewModel.restoreLastDeleted()
                }
            }
        }
    }

    // Live badges + session sync, only while this tab is actually started.
    // The loop used to live in the ViewModel's init, so it kept polling from
    // the backstack; STARTED stops it the moment the tab is covered.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                // Skip the first round if a sync finished within the last
                // 10s — returning to the tab must not cost a full paginated
                // GET every time (tab-flicking N times = N GETs otherwise).
                if (!viewModel.isSyncDueNow()) {
                    kotlinx.coroutines.delay(10_000)
                }
                viewModel.syncFromServer()
                viewModel.refreshServerStatus()
                kotlinx.coroutines.delay(10_000)
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        // Outer NavHost already consumed status/navigation insets —
        // re-applying them here doubles the bands (blank gap top/bottom).
        contentWindowInsets = WindowInsets(0.dp),
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    shape = MaterialTheme.shapes.medium
                )
            }
        },
        topBar = {
            SessionsTopBar(
                searchQuery = searchQuery,
                onSearchQueryChanged = viewModel::onSearchQueryChanged,
                showArchived = showArchived,
                archivedCount = archivedCount,
                onToggleArchived = viewModel::toggleShowArchived,
                onNewChat = onNewChat
            )
        }
    ) { innerPadding ->
        HermesWatermark()
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (displaySessions.isEmpty()) {
                SessionsEmptyState(
                    hasSearchFilter = searchQuery.isNotBlank(),
                    onNewChat = onNewChat,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                val pinnedIds by viewModel.pinnedSessions.collectAsState()
                val serverStatus by viewModel.serverStatus.collectAsState()
                val liveTurns by viewModel.liveTurns.collectAsState()
                // Draft map: read once per composition (drafts are tiny).
                val drafts = remember(sessions) {
                    com.hermes.mobile.data.local.DraftStore.init(context)
                    displaySessions.associate { it.id to com.hermes.mobile.data.local.DraftStore.get(it.id) }
                }
                SessionsList(
                    sessions = displaySessions,
                    pinnedIds = pinnedIds,
                    serverStatus = serverStatus,
                    liveTurns = liveTurns,
                    onSessionSelected = onSessionSelected,
                    onDeleteSession = viewModel::deleteSession,
                    onArchiveSession = { s -> viewModel.setArchived(s, !s.archived) },
                    onTogglePin = viewModel::togglePin,
                    onRenameSession = { actionTarget = it },
                    drafts = drafts
                )
            }
        }
    }

    // Long-press action menu
    actionTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text(target.title?.ifBlank { "Untitled" } ?: "Untitled") },
            text = {
                Column {
                    TextButton(onClick = {
                        actionTarget = null
                        renameTarget = target
                    }, modifier = Modifier.fillMaxWidth()) { Text("Rename") }
                    TextButton(onClick = {
                        actionTarget = null
                        exportScope.launch {
                            runCatching {
                                val messages = viewModel.loadMessages(target.id)
                                val md = com.hermes.mobile.data.repository.SessionExport.renderMarkdown(target.title, messages)
                                val file = withContext(Dispatchers.IO) {
                                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                                    val safe = (target.title ?: "conversation")
                                        .replace(Regex("[^A-Za-z0-9._-]+"), "_")
                                        .take(40).ifBlank { "conversation" }
                                    File(dir, "${safe}_${target.id.take(8)}.md")
                                        .also { it.writeText(md) }
                                }
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    file,
                                )
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/markdown"
                                    putExtra(Intent.EXTRA_SUBJECT, target.title ?: "Conversation")
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(send, "Export conversation"))
                            }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Export as Markdown") }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { actionTarget = null }) { Text("Cancel") }
            },
        )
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
}

// ═══════════════════════════════════════════════════════════════
//  Top bar  —  collapses into a SearchBar when the search icon
//  is tapped
// ═══════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionsTopBar(
    searchQuery: String,
    onSearchQueryChanged: (String) -> Unit,
    showArchived: Boolean,
    archivedCount: Int,
    onToggleArchived: () -> Unit,
    onNewChat: () -> Unit,
) {
    var isSearchActive by remember { mutableStateOf(false) }

    if (isSearchActive) {
        // ── Active search bar ──
        SearchBar(
            windowInsets = WindowInsets(0.dp),
            query = searchQuery,
            onQueryChange = onSearchQueryChanged,
            onSearch = { /* results are real-time via StateFlow */ },
            active = true,
            onActiveChange = { active ->
                if (!active) {
                    isSearchActive = false
                    onSearchQueryChanged("")
                }
            },
            placeholder = { Text("Search sessions\u2026") },
            leadingIcon = {
                IconButton(onClick = {
                    if (searchQuery.isNotBlank()) {
                        onSearchQueryChanged("")
                    } else {
                        isSearchActive = false
                    }
                }) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Close search"
                    )
                }
            },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    IconButton(onClick = {
                        isSearchActive = false
                        onSearchQueryChanged("")
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear and close")
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HermesSpacing.xs),
            shape = MaterialTheme.shapes.large,
            colors = SearchBarDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
        ) {
            // Empty — search results are shown in the main sessions list below
        }
    } else {
        // ── Default top app bar — left-aligned like every other screen.
        // No back arrow: Sessions is a bottom tab (the arrow's popBackStack
        // was a no-op when arrived-at via the tab).
        TopAppBar(
            windowInsets = WindowInsets(0.dp),
            title = {
                Text(
                    text = "Sessions",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Medium
                )
            },
            actions = {
                // Archived view toggle (only surfaces when relevant: archived
                // rows exist or the user is inside the archive).
                if (archivedCount > 0 || showArchived) {
                    IconButton(onClick = onToggleArchived) {
                        Icon(
                            imageVector = if (showArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                            contentDescription = if (showArchived) "Unarchive" else "Archive",
                            tint = if (showArchived) HermesPrimary
                                   else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (archivedCount > 0 && !showArchived) {
                            Badge(
                                modifier = Modifier.offset(x = 6.dp, y = (-8).dp),
                                containerColor = HermesPrimary
                            ) { Text("$archivedCount", fontSize = 9.sp) }
                        }
                    }
                }
                IconButton(onClick = { isSearchActive = true }) {
                    Icon(Icons.Outlined.Search, contentDescription = "Search")
                }
                // New chat — was hidden in the empty state only.
                IconButton(onClick = onNewChat) {
                    Icon(Icons.Outlined.Add, contentDescription = "New")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent
            )
        )
    }
}

// ═══════════════════════════════════════════════════════════════
//  Sessions list  —  LazyColumn with swipe-to-delete
// ═══════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionsList(
    sessions: List<Session>,
    pinnedIds: Set<String>,
    serverStatus: Map<String, Pair<String, String>>,
    liveTurns: Map<String, com.hermes.mobile.data.runs.RunController.LiveTurn> = emptyMap(),
    onSessionSelected: (String) -> Unit,
    onDeleteSession: (Session) -> Unit,
    onArchiveSession: (Session) -> Unit,
    onTogglePin: (String) -> Unit,
    onRenameSession: (Session) -> Unit,
    drafts: Map<String, String>
) {
    val listState = rememberLazyListState()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 0.dp, vertical = HermesSpacing.xs),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(
            items = sessions,
            key = { _, it -> it.id }
        ) { index, session ->
            val dismissState = rememberSwipeToDismissBoxState(
                // Material3 defaults to committing at 55% of row width —
                // more than half the screen, so ordinary swipes snapped back
                // and the gesture read as "dead". 35% is the medium feel:
                // a deliberate swipe commits, an accidental brush does not.
                positionalThreshold = { totalDistance -> totalDistance * 0.35f },
                confirmValueChange = { value ->
                        // Allow every transition — returning false for Settled
                        // leaves the row stuck half-swiped (delete icon covering
                        // the trailing timestamp).
                        when (value) {
                            SwipeToDismissBoxValue.EndToStart -> {
                                com.hermes.mobile.ui.haptics.Haptics.press(haptics)
                                onDeleteSession(session)
                            }
                            SwipeToDismissBoxValue.StartToEnd -> {
                                com.hermes.mobile.ui.haptics.Haptics.tick(haptics)
                                onArchiveSession(session)
                            }
                            else -> { }
                        }
                        true
                    }
            )
            SwipeToDismissBox(
                state = dismissState,
                backgroundContent = { SwipeRowBackground(dismissState, session.archived) },
                // Right-swipe flips the archive flag both ways: archive from
                // the active view, unarchive from the archived view.
                enableDismissFromStartToEnd = true,
                enableDismissFromEndToStart = true
            ) {
                Column {
                    SessionCard(
                        session = session,
                        onClick = { onSessionSelected(session.id) },
                        onLongClick = { onRenameSession(session) },
                        isPinned = session.id in pinnedIds,
                        onTogglePin = { onTogglePin(session.id) },
                        draftText = drafts[session.id] ?: "",
                        status = if (liveTurns.containsKey(session.id)) "working"
                                 else serverStatus[session.id]?.first,
                        source = serverStatus[session.id]?.second,
                        needsInput = liveTurns[session.id]?.pendingApproval != null
                    )
                    // Telegram-style thin divider between rows
                    if (index < sessions.lastIndex) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            modifier = Modifier.padding(start = 72.dp)
                        )
                    }
                }
            }
        }

        // Bottom spacer so the last card isn't flush with the nav bar
        item {
            Spacer(modifier = Modifier.height(HermesSpacing.xxl))
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Swipe-delete background  —  revealed when the user swipes
//  a session card to the left
// ═══════════════════════════════════════════════════════════════

@Composable
private fun SwipeRowBackground(state: SwipeToDismissBoxState, isArchived: Boolean) {
    val toDelete = state.targetValue == SwipeToDismissBoxValue.EndToStart
    val tint = if (toDelete) ErrorRed.copy(alpha = 0.7f)
               else HermesPrimary.copy(alpha = 0.7f)
    val archiveLabel = if (isArchived) "Unarchive" else "Archive"
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(MaterialTheme.shapes.large)
            .background(
                brush = Brush.horizontalGradient(
                    colors = if (toDelete) listOf(Color.Transparent, tint)
                             else listOf(tint, Color.Transparent)
                )
            ),
        contentAlignment = if (toDelete) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.padding(horizontal = HermesSpacing.xl),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HermesSpacing.xs)
        ) {
            Icon(
                imageVector = if (toDelete) Icons.Default.Delete else Icons.Default.AllInbox,
                contentDescription = null,
                tint = Color.White
            )
            Text(
                text = if (toDelete) "Delete" else archiveLabel,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Session card  —  glassmorphism design with gradient overlay,
//  session icon, title, date, and message count
// ═══════════════════════════════════════════════════════════════

/** Tiny live-status badge on a session row (Cursor-style inbox): a colored
 * dot/icon for working/done/error + a mini-chip for the source. */
@Composable
private fun StatusBadge(status: String?, source: String?, needsInput: Boolean = false) {
    if (status.isNullOrBlank() && source.isNullOrBlank() && !needsInput) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 6.dp)
    ) {
        when (status) {
            "working" -> Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(StatusWorking)
            )
            "done" -> Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = "done",
                tint = StatusDone,
                modifier = Modifier.size(14.dp)
            )
            "error" -> Icon(
                imageVector = Icons.Outlined.Error,
                contentDescription = "error",
                tint = StatusError,
                modifier = Modifier.size(14.dp)
            )
            else -> {}
        }
        if (needsInput) {
            Spacer(modifier = Modifier.width(HermesSpacing.xs))
            Box(
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .background(WarningAmber.copy(alpha = 0.15f))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "needs input",
                    style = MaterialTheme.typography.labelSmall,
                    color = WarningAmber
                )
            }
        }
        // Provenance chip: where the session actually runs from. app is
        // omitted (it's the default); voice/swarm are this app's modes;
        // api_server/telegram/cli/desktop come from the server sync.
        val chip = when (source) {
            "voice", "swarm" -> source
            "api_server" -> "app"
            "telegram" -> "telegram"
            "cli" -> "cli"
            "desktop" -> "desktop"
            "cron" -> "cron"
            else -> null
        }
        if (chip != null && chip != "app") {
            Spacer(modifier = Modifier.width(HermesSpacing.xs))
            Box(
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = chip,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SessionCard(
    session: Session,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    isPinned: Boolean = false,
    onTogglePin: (() -> Unit)? = null,
    draftText: String = "",
    status: String? = null,
    source: String? = null,
    needsInput: Boolean = false
) {
    // No remember() here: keyed only by updatedAt, the label stayed frozen at
    // whatever "now/5m/2h" it computed first. This recomputes on the 10 s
    // list emission and on every other recomposition.
    val dateText = formatTimestamp(session.updatedAt)

    val titleText = remember(session.title) {
        if (session.title.isNullOrBlank()) "Untitled Session" else session.title!!
    }

    val messagePreview = remember(session.messageCount) {
        when {
            session.messageCount <= 0 -> "No messages"
            session.messageCount == 1 -> "1 message"
            else -> "${session.messageCount} messages"
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(0.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HermesSpacing.lg, vertical = 10.dp)
        ) {
            // ── Telegram-style circular avatar (colored bg + initial) ──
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

                // ── Title + metadata ──
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        // ── Live status badge (server truth) ──
                        StatusBadge(status = status, source = source, needsInput = needsInput)
                    }

                    Spacer(modifier = Modifier.height(HermesSpacing.xs))

                    // Telegram-style draft indicator: red italic "Draft: …"
                    // shown instead of the message preview when a draft exists.
                    if (draftText.isNotBlank()) {
                        Text(
                            text = "Draft: $draftText",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ErrorRed,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(HermesSpacing.xs))
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(HermesSpacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Date
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(HermesSpacing.xs)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                            Text(
                                text = dateText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }

                        // Message count
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(HermesSpacing.xs)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.History,
                                contentDescription = "Past conversations",
                                modifier = Modifier.size(13.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                            Text(
                                text = messagePreview,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                    }
                }

                // Telegram-style pin toggle (filled = pinned, floats to top)
                if (onTogglePin != null) {
                    // Telegram-style pin toggle. Was 18dp @ 60% alpha —
                    // rendered but read as an unrecognisable smudge; a control
                    // you can't identify is a control that doesn't exist.
                    IconButton(
                        onClick = onTogglePin,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = if (isPinned) Icons.Filled.PushPin
                            else Icons.Outlined.PushPin,
                            contentDescription = if (isPinned) "Unpin" else "Pin",
                            tint = if (isPinned) WarningAmber
                                   else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Telegram rows have no chevron — tap the whole row
            }
        }
    }

// ═══════════════════════════════════════════════════════════════
//  Empty state  —  shown when there are no sessions or no search
//  results
// ═══════════════════════════════════════════════════════════════

@Composable
private fun SessionsEmptyState(
    hasSearchFilter: Boolean,
    onNewChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (hasSearchFilter) {
            // ── No results for current search ──
            Icon(
                imageVector = Icons.Outlined.SearchOff,
                contentDescription = null,
                modifier = Modifier.size(80.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )

            Spacer(modifier = Modifier.height(HermesSpacing.lg))

            Text(
                text = "No matching sessions",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Try a different search term",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                textAlign = TextAlign.Center
            )
        } else {
            // ── No sessions at all ──
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "No sessions yet",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Start a conversation to see your\nsession history here",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(HermesSpacing.xl))

            FilledTonalButton(
                onClick = onNewChat,
                shape = MaterialTheme.shapes.medium,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = HermesPrimary.copy(alpha = 0.15f),
                    contentColor = HermesPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "New Chat",
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
//  Formatting utilities
// ═══════════════════════════════════════════════════════════════

/**
 * Formats a Unix-millis timestamp to a human-readable label.
 *
 * - **Today**        → "3:45 PM"
 * - **This week**    → "Mon 3:45 PM"
 * - **Older**        → "Jan 5, 2025"
 */
// Cached formatters — immutable DateTimeFormatter: thread-safe (shared
// SimpleDateFormat is not) and cheap to construct per call anyway.
private val tsWeekdayFmt = java.time.format.DateTimeFormatter.ofPattern("EEEE")
private val tsDateFmt = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy")

private fun formatTimestamp(millis: Long): String {
    if (millis <= 0L) return "Unknown"

    // Telegram-style relative time: now / 5m / 3h / Yesterday / weekday / date
    val now = System.currentTimeMillis()
    val diff = now - millis
    val zdt = java.time.Instant.ofEpochMilli(millis)
        .atZone(java.time.ZoneId.systemDefault())
    return when {
        diff < 60_000L -> "now"
        diff < 3_600_000L -> "${diff / 60_000L}m"
        diff < 86_400_000L -> "${diff / 3_600_000L}h"
        diff < 172_800_000L -> "Yesterday"
        diff < 7L * 86_400_000L -> tsWeekdayFmt.format(zdt)
        else -> tsDateFmt.format(zdt)
    }
}
