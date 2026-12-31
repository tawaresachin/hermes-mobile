package com.hermes.mobile

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.hermes.mobile.data.repository.HermesRepository
import com.hermes.mobile.network.AuthEvents
import com.hermes.mobile.security.AppLock
import com.hermes.mobile.ui.theme.HermesMobileTheme
import com.hermes.mobile.ui.theme.LocalDarkTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var repository: HermesRepository

    /** True once the user has authenticated this foreground session. */
    private var unlocked by mutableStateOf(true)
    private var promptInFlight = false
    private var deepLinkSession by mutableStateOf<String?>(null)
    private var deepLinkKanban by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Notification permission (Android 13+) for "response ready" pings.
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 42)
        }
        // Re-arm a previously enabled wake word now that we are foreground.
        com.hermes.mobile.wake.WakeWordService.reconcile(this)
        unlocked = !AppLock.isEnabled(this)
        if (unlocked) routeIntent(intent)
        setContent {
            // Read saved dark theme preference (initial + reactive via listener)
            var isDarkTheme by remember {
                mutableStateOf<Boolean?>(
                    if (repository.hasDarkThemePreference()) repository.isDarkTheme()
                    else null
                )
            }

            // Reactively listen for SharedPreferences changes from Settings
            val prefs = repository.prefs()
            DisposableEffect(prefs) {
                val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
                    if (key == "dark_theme") {
                        isDarkTheme = sp.contains(key).let { if (it) sp.getBoolean(key, false) else null }
                    }
                }
                prefs.registerOnSharedPreferenceChangeListener(listener)
                onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
            }

            val actualDark = isDarkTheme ?: false
            // Direct-API posture: a saved base URL + API key IS the session.
            // Reactive: flips true right after Test saves.
            var apiPaired by remember {
                mutableStateOf(
                    repository.getSavedConfig()?.let {
                        it.baseUrl.isNotBlank() &&
                            (!it.apiKey.isNullOrBlank() || !it.deviceToken.isNullOrBlank())
                    } == true
                )
            }
            DisposableEffect(prefs) {
                val cfgListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == "base_url") {
                        apiPaired = repository.getSavedConfig()?.let {
                            it.baseUrl.isNotBlank() &&
                                (!it.apiKey.isNullOrBlank() || !it.deviceToken.isNullOrBlank())
                        } == true
                    }
                }
                prefs.registerOnSharedPreferenceChangeListener(cfgListener)
                onDispose { prefs.unregisterOnSharedPreferenceChangeListener(cfgListener) }
            }
            val authFailure by AuthEvents.failure.collectAsState()
            CompositionLocalProvider(LocalDarkTheme provides actualDark) {
                HermesMobileTheme(darkTheme = actualDark) {
                    if (AppLock.isEnabled(this) && !unlocked) {
                        AppLockScreen(onUnlock = { promptUnlock() })
                    } else {
                        Box(Modifier.fillMaxSize()) {
                            MainNavigation(
                                isLoggedIn = apiPaired,
                                initialSessionId = deepLinkSession,
                                initialKanbanTask = deepLinkKanban,
                            )
                            authFailure?.let {
                                AuthFailureBanner(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .statusBarsPadding(),
                                    onRepair = {
                                        AuthEvents.clear()
                                        AppNav.pendingRoute = "settings"
                                        AppNav.openQrVersion++
                                    },
                                    onDismiss = { AuthEvents.clear() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (unlocked) routeIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (AppLock.isEnabled(this) && !unlocked && !promptInFlight) {
            promptUnlock()
        }
    }

    override fun onStop() {
        super.onStop()
        if (AppLock.isEnabled(this)) {
            unlocked = false
            promptInFlight = false
        }
    }

    /** Consume one-shot navigation extras only after the lock gate is open. */
    private fun routeIntent(intent: Intent?) {
        if (intent == null) return
        intent.getStringExtra(EXTRA_SESSION_ID)?.takeIf { it.isNotBlank() }?.let {
            deepLinkSession = it
            intent.removeExtra(EXTRA_SESSION_ID)
        }
        intent.getStringExtra(EXTRA_KANBAN_TASK)?.takeIf { it.isNotBlank() }?.let {
            deepLinkKanban = it
            intent.removeExtra(EXTRA_KANBAN_TASK)
        }
        if (intent.getBooleanExtra(EXTRA_WAKE, false)) consumeWakeIntent()
        intent.getStringExtra(EXTRA_ROUTE)?.takeIf { it.isNotBlank() }?.let {
            AppNav.pendingRoute = it
            intent.removeExtra(EXTRA_ROUTE)
        }
    }

    private fun promptUnlock() {
        if (promptInFlight) return
        promptInFlight = true
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                promptInFlight = false
                unlocked = true
                routeIntent(intent)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                promptInFlight = false
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Hermes")
            .setSubtitle("Confirm it's you to open chats, terminal, and controls")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            info.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            @Suppress("DEPRECATION")
            info.setDeviceCredentialAllowed(true)
        }
        prompt.authenticate(info.build())
    }

    /** Clear the transient alert and hand off to the global wake coordinator. */
    private fun consumeWakeIntent() {
        com.hermes.mobile.wake.WakeWordService.cancelWakeAlert(this)
        // One-shot: a rotation must not re-read the extra and dictate twice.
        intent.removeExtra(EXTRA_WAKE)
        com.hermes.mobile.wake.WakeWordBus.publishWakeIntent()
    }

    companion object {
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_WAKE = "wake"
        const val EXTRA_KANBAN_TASK = "kanban_task"
        const val EXTRA_ROUTE = "route"
    }
}

@Composable
private fun AppLockScreen(onUnlock: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.hermes_logo_circle),
                contentDescription = "Hermes",
                modifier = Modifier.size(96.dp),
            )
            Spacer(Modifier.height(20.dp))
            Text("Hermes is locked", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                "Unlock to open chats and controls.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUnlock) { Text("Unlock") }
        }
    }
}

@Composable
private fun AuthFailureBanner(
    modifier: Modifier = Modifier,
    onRepair: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Server rejected the API key — re-pair.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRepair) { Text("Re-pair") }
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}
