package com.hermes.mobile
import com.hermes.mobile.ui.theme.HermesSpacing

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.ViewKanban
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.platform.LocalHapticFeedback
import com.hermes.mobile.ui.screens.chat.ChatScreen
import com.hermes.mobile.ui.screens.home.HomeScreen
import com.hermes.mobile.ui.screens.kanban.KanbanScreen
import com.hermes.mobile.ui.screens.sessions.SessionsScreen
import com.hermes.mobile.ui.screens.settings.SettingsScreen
import com.hermes.mobile.ui.screens.terminal.TerminalScreen
import com.hermes.mobile.ui.screens.voice.VoiceScreen
import com.hermes.mobile.ui.theme.HermesPrimary
import com.hermes.mobile.ui.theme.HermesMotion
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import com.hermes.mobile.ui.screens.share.ShareNav
import com.hermes.mobile.notifications.AppForeground
import com.hermes.mobile.wake.WakeCoordinator
import com.hermes.mobile.wake.WakeDisposition
import com.hermes.mobile.wake.WakeSurface
import com.hermes.mobile.wake.WakeWordBus
import com.hermes.mobile.wake.WakeWordPrefs
import com.hermes.mobile.wake.WakeWordService

// ═══════════════════════════════════════════════════════════
// Screen routes — PLAIN routes (no query args). Query-arg patterns
// ("chat?sessionId={sessionId}") look identical but break saved-backstack
// restore: an entry saved with route "chat" by an older version no longer
// matches the new pattern → IllegalArgumentException at launch.
// ═══════════════════════════════════════════════════════════

// One-shot session delivery (kept instead of nav args): the pending id is
// CONSUMED by ChatScreen once; the sign-out gate CLEARS it, so a stale id
// can never leak into another account's session (the original bug).
object ChatNav {
    var pendingSessionId: String? by androidx.compose.runtime.mutableStateOf(null)
    var pendingShare: com.hermes.mobile.ui.screens.share.SharedDraft? by androidx.compose.runtime.mutableStateOf(null)
    var shareVersion: Int by androidx.compose.runtime.mutableIntStateOf(0)
    var pendingNewChat: Boolean by androidx.compose.runtime.mutableStateOf(false)

    fun deliverShare(draft: com.hermes.mobile.ui.screens.share.SharedDraft) {
        ShareNav.discard(pendingShare)
        pendingShare = draft
        shareVersion++
    }
}

object VoiceNav {
    var pendingNewSession: Boolean by androidx.compose.runtime.mutableStateOf(false)
}

/** One-shot app-level navigation requests (shortcuts, 401 banner). */
object AppNav {
    var pendingRoute: String? by androidx.compose.runtime.mutableStateOf(null)
    var openQrVersion: Int by androidx.compose.runtime.mutableIntStateOf(0)
}

/** One-shot task delivery from a Kanban notification. */
object KanbanNav {
    var pendingTaskId: String? by androidx.compose.runtime.mutableStateOf(null)
}

sealed class Screen(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val iconOutlined: ImageVector = icon
) {
    data object Home : Screen("home", "Home", Icons.Filled.Home, Icons.Outlined.Home)
    data object Chat : Screen("chat", "Chat", Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline)
    data object Kanban : Screen("kanban", "Kanban", Icons.Filled.ViewKanban, Icons.Outlined.ViewKanban)
    data object Voice : Screen("voice", "Voice", Icons.Filled.Mic, Icons.Outlined.Mic)
    data object Sessions : Screen("sessions", "Sessions", Icons.Filled.History, Icons.Outlined.History)
    data object Settings : Screen("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
    data object Terminal : Screen("terminal", "Terminal", Icons.Filled.Terminal, Icons.Outlined.Terminal)
}

val bottomNavScreens = listOf(Screen.Home, Screen.Chat, Screen.Settings)

// ═══════════════════════════════════════════════════════════
// Main Navigation — NavHost + bottom bar
// ═══════════════════════════════════════════════════════════

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainNavigation(
    isLoggedIn: Boolean,
    initialSessionId: String? = null,
    initialKanbanTask: String? = null,
    navController: NavHostController = rememberNavController()
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    // Haptic feedback for tab switches
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val wakeCoordinator = remember { WakeCoordinator() }

    // Report which surface can consume a wake right now. Chat and Voice
    // consume it in place; every other screen hands it to the coordinator.
    LaunchedEffect(currentDestination?.route) {
        wakeCoordinator.onSurfaceChanged(
            when (currentDestination?.route) {
                Screen.Chat.route -> WakeSurface.Chat
                Screen.Voice.route -> WakeSurface.Voice
                else -> WakeSurface.Elsewhere
            }
        )
    }

    // Single global consumer: every wake is routed exactly once.
    val wakeSequence by WakeWordBus.wakes.collectAsState()
    LaunchedEffect(wakeSequence) {
        if (wakeSequence <= 0L) return@LaunchedEffect
        WakeWordBus.consumeWake()
        when (wakeCoordinator.decide(WakeWordPrefs.isEnabled(context), AppForeground.isForeground)) {
            WakeDisposition.Ignore -> Unit
            WakeDisposition.HandleInChat -> WakeWordBus.emitChatWake()
            WakeDisposition.HandleInVoice -> WakeWordBus.emitVoiceWake()
            WakeDisposition.OpenChat -> {
                WakeWordBus.emitChatWake()
                openChat(navController, null)
            }
            WakeDisposition.ShowAlert -> WakeWordService.postWakeAlert(context)
        }
    }

    // A wake-alert tap (or cold start from that tap) opens Chat and dictates.
    val wakeIntentCount by WakeWordBus.wakeIntents.collectAsState()
    LaunchedEffect(wakeIntentCount) {
        if (wakeIntentCount <= 0L || !isLoggedIn) return@LaunchedEffect
        openChat(navController, null)
        WakeWordBus.emitChatWake()
    }

    // Deep link from the "response ready" notification: open the session.
    LaunchedEffect(initialSessionId, isLoggedIn) {
        if (initialSessionId != null && isLoggedIn) {
            openChat(navController, initialSessionId)
        }
    }

    // Android share sheet: deliver the pending share to Chat, or first ask
    // the user to pair when there is no server yet. The draft stays queued
    // in ShareNav until pairing flips isLoggedIn.
    val shareVersion = ShareNav.version
    LaunchedEffect(shareVersion, isLoggedIn) {
        val draft = ShareNav.consume() ?: return@LaunchedEffect
        if (!isLoggedIn) {
            ShareNav.pending = draft
            navController.navigate(Screen.Settings.route) { launchSingleTop = true }
            return@LaunchedEffect
        }
        ChatNav.deliverShare(draft)
        openChat(navController, null)
    }

    // App shortcuts / 401 banner: one-shot routes from MainActivity.
    LaunchedEffect(AppNav.pendingRoute, isLoggedIn) {
        val route = AppNav.pendingRoute ?: return@LaunchedEffect
        AppNav.pendingRoute = null
        when (route) {
            "chat_new" -> {
                if (!isLoggedIn) {
                    navController.navigate(Screen.Settings.route) { launchSingleTop = true }
                } else {
                    ChatNav.pendingSessionId = null
                    ChatNav.pendingNewChat = true
                    navController.navigate(Screen.Chat.route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
            "voice" -> navController.navigate(Screen.Voice.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            "terminal" -> navController.navigate(Screen.Terminal.route) {
                launchSingleTop = true
            }
            "settings" -> navController.navigate(Screen.Settings.route) {
                launchSingleTop = true
            }
        }
    }

    // Deep link from a Kanban notification: open the dedicated board + task.
    LaunchedEffect(initialKanbanTask, isLoggedIn) {
        if (initialKanbanTask != null && isLoggedIn) {
            KanbanNav.pendingTaskId = initialKanbanTask
            navController.navigate(Screen.Kanban.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    // Security: leave gated screens (Chat/Voice/Sessions) IMMEDIATELY when
    // the user signs out — an already-open screen must not stay usable.
    LaunchedEffect(isLoggedIn, currentDestination) {
        if (!isLoggedIn) {
            ShareNav.discard(ChatNav.pendingShare)
            ChatNav.pendingShare = null
            val route = currentDestination?.route
            if (route == Screen.Chat.route || route == Screen.Voice.route ||
                route == Screen.Sessions.route || route == Screen.Kanban.route ||
                route == Screen.Terminal.route) {
                navController.navigate(Screen.Home.route) {
                    popUpTo(navController.graph.findStartDestination().id)
                    launchSingleTop = true
                }
            }
        }
    }

    // Hide the bottom bar while the keyboard is open (Telegram behavior) —
    // otherwise it leaves a dead white band between the input bar and the IME.
    val isImeVisible = WindowInsets.isImeVisible

    Scaffold(
        bottomBar = {
            // Terminal owns the whole screen (its own find/copy toolbar
            // sits at the bottom); the app's bottom nav would only steal
            // vertical space and overlap the WebView.
            // Unpaired users get the FirstTimeLoginGate, not tabs: the bar
            // only appears once an account is connected.
            if (isLoggedIn && !isImeVisible && currentDestination?.route != Screen.Terminal.route) {
                HermesBottomNavigationBar(
                    screens = bottomNavScreens,
                    currentDestination = currentDestination,
                    onNavigate = { screen ->
                        // Telegram-style light tick on tab switch
                        haptic.performHapticFeedback(
                            androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove
                        )
                        // Tab taps use the plain route (resume state);
                        // explicit session/new flags come from Home/Sessions.
                        navController.navigate(screen.route) {
                            // saveState/restoreState: each tab's backstack
                            // entry (and its ViewModels) SURVIVE tab
                            // switches — an ongoing chat stream keeps
                            // running while the user visits other tabs.
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
        }
    ) { scaffoldPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Home.route,
            modifier = Modifier.padding(scaffoldPadding),
            enterTransition = { fadeIn(tween(HermesMotion.durMedium, easing = HermesMotion.emphasized)) },
            exitTransition = { fadeOut(tween(HermesMotion.durShort)) },
            popEnterTransition = { fadeIn(tween(HermesMotion.durShort)) },
            popExitTransition = { fadeOut(tween(HermesMotion.durShort)) }
        ) {
            composable(Screen.Home.route) {
                if (isLoggedIn) {
                    HomeScreen(
                        onNavigateToChat = { sessionId -> openChat(navController, sessionId) },
                        onNavigateToSessions = {
                            navController.navigate(Screen.Sessions.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onNavigateToVoice = {
                            // Home voice card = NEW voice session (the Voice TAB
                            // itself resumes the latest session).
                            VoiceNav.pendingNewSession = true
                            navController.navigate(Screen.Voice.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onNavigateToKanban = {
                            navController.navigate(Screen.Kanban.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onNavigateToTerminal = {
                            // Terminal entry moved off the bottom bar into Home's
                            // feature panel; the SSH session holder is
                            // process-level, so saveState/restoreState keep the
                            // live connection across panel/nav round-trips.
                            navController.navigate(Screen.Terminal.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                } else {
                    FirstTimeLoginGate(
                        onGoToSettings = {
                            navController.navigate(Screen.Settings.route) { launchSingleTop = true }
                        }
                    )
                }
            }
            composable(Screen.Chat.route) {
                if (isLoggedIn) {
                    ChatScreen(
                        paddingValues = scaffoldPadding,
                        onOpenSessions = {
                            navController.navigate(Screen.Sessions.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                } else {
                    // Gate shown — the pending session id must NOT survive
                    // for the next account/session (stale-session bug).
                    ChatNav.pendingSessionId = null
                    ShareNav.discard(ChatNav.pendingShare)
                    ChatNav.pendingShare = null
                    SignInRequired(
                        feature = "Chat",
                        onGoToSettings = {
                            navController.navigate(Screen.Settings.route) { launchSingleTop = true }
                        }
                    )
                }
            }
            composable(Screen.Voice.route) {
                if (isLoggedIn) {
                    VoiceScreen()
                } else {
                    VoiceNav.pendingNewSession = false
                    SignInRequired(
                        feature = "Voice",
                        onGoToSettings = {
                            navController.navigate(Screen.Settings.route) { launchSingleTop = true }
                        }
                    )
                }
            }
            composable(Screen.Sessions.route) {
                if (isLoggedIn) {
                    SessionsScreen(
                        paddingValues = scaffoldPadding,
                        onSessionSelected = { sessionId -> openChat(navController, sessionId) },
                        onNewChat = {
                            openChat(navController, null)
                        }
                    )
                } else {
                    SignInRequired(
                        feature = "Sessions",
                        onGoToSettings = {
                            navController.navigate(Screen.Settings.route) { launchSingleTop = true }
                        }
                    )
                }
            }
            composable(Screen.Kanban.route) {
                if (isLoggedIn) {
                    KanbanScreen(paddingValues = scaffoldPadding)
                } else {
                    KanbanNav.pendingTaskId = null
                    SignInRequired(
                        feature = "Kanban",
                        onGoToSettings = {
                            navController.navigate(Screen.Settings.route) { launchSingleTop = true }
                        }
                    )
                }
            }
            composable(Screen.Settings.route) {
                SettingsScreen(
                    paddingValues = scaffoldPadding,
                    onNavigateToKanban = {
                        navController.navigate(Screen.Kanban.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
            composable(Screen.Terminal.route) {
                TerminalScreen(paddingValues = scaffoldPadding)
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════
// Bottom navigation bar (Telegram inspired)
// ═══════════════════════════════════════════════════════════

@Composable
fun HermesBottomNavigationBar(
    screens: List<Screen>,
    currentDestination: androidx.navigation.NavDestination?,
    onNavigate: (Screen) -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        screens.forEach { screen ->
            val selected = currentDestination?.hierarchy?.any { it.route == screen.route } == true
            NavigationBarItem(
                selected = selected,
                onClick = { onNavigate(screen) },
                icon = {
                    Icon(
                        imageVector = if (selected) screen.icon else screen.iconOutlined,
                        contentDescription = screen.label,
                        tint = if (selected) HermesPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                },
                label = {
                    Text(
                        text = screen.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) HermesPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = HermesPrimary.copy(alpha = 0.1f)
                )
            )
        }
    }
}

/** Navigate to the chat screen, optionally opening a session (null = new chat). */
private fun openChat(navController: NavHostController, sessionId: String?) {
    // One-shot delivery via ChatNav: consumed by ChatScreen on compose.
    // The sign-out gate clears it, so a stale id can never open the wrong
    // session after switching accounts (the original bug).
    ChatNav.pendingSessionId = sessionId
    navController.navigate(Screen.Chat.route) {
        popUpTo(navController.graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

// ═══════════════════════════════════════════════════════════
// Sign-in gate — Chat / Voice / Sessions require a signed-in account
// ═══════════════════════════════════════════════════════════

@Composable
fun SignInRequired(
    feature: String,
    onGoToSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(HermesSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(HermesSpacing.lg))
        Text(
            text = "Sign in required",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "$feature is locked until you connect your Hermes server (Settings → scan the QR code).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(onClick = onGoToSettings) {
            Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(HermesSpacing.sm))
            Text("Go to Settings")
        }
    }
}

// ═══════════════════════════════════════════════════════════
// First-time login gate — shown when user hasn't signed in yet
// ═══════════════════════════════════════════════════════════

@Composable
fun FirstTimeLoginGate(
    onGoToSettings: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(HermesSpacing.xxl),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(HermesSpacing.xxl),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(R.drawable.hermes_wing),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .aspectRatio(1568f / 633f)
                )
                Spacer(modifier = Modifier.height(HermesSpacing.lg))
                Text(
                    text = "Welcome to Hermes",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(HermesSpacing.sm))
                Text(
                    text = "Connect your Hermes server to get started",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(HermesSpacing.xl))
                Button(
                    onClick = onGoToSettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = null)
                    Spacer(modifier = Modifier.width(HermesSpacing.sm))
                    Text("Connect Server")
                }
            }
        }
    }
}
