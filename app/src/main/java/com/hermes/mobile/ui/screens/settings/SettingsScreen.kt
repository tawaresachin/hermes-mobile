package com.hermes.mobile.ui.screens.settings
import com.hermes.mobile.ui.theme.HermesSpacing

import android.Manifest
import android.content.Intent
import java.io.File
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.hermes.mobile.security.SecurePrefs.EncryptionStatus
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import com.hermes.mobile.DiagLog
import com.hermes.mobile.data.model.ConnectionStatus
import com.hermes.mobile.wake.WakeDiagnostics
import com.hermes.mobile.wake.WakeWordBus
import com.hermes.mobile.wake.WakeWordPrefs
import com.hermes.mobile.wake.WakeWordService
import com.hermes.mobile.notifications.KanbanWatcherService
import com.hermes.mobile.AppNav
import com.hermes.mobile.network.AuthEvents
import com.hermes.mobile.security.AppLock
import com.hermes.mobile.security.PinStore
import com.hermes.mobile.ui.components.HermesWatermark
import com.hermes.mobile.ui.theme.*
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    paddingValues: PaddingValues,
    onNavigateToKanban: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val chatFontSp by viewModel.chatFontSp.collectAsState()
    val chatFontManual by viewModel.chatFontManual.collectAsState()
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    val authFailure by AuthEvents.failure.collectAsState()
    var appLockEnabled by remember { mutableStateOf(AppLock.isEnabled(context)) }
    val canAuthenticate = remember { AppLock.canAuthenticate(context) }
    val pinHost = remember(uiState.baseUrl) {
        runCatching { java.net.URI(uiState.baseUrl).host }.getOrNull()?.lowercase()
    }
    val pinMismatch by PinStore.mismatch.collectAsState()
    var storedPin by remember { mutableStateOf(pinHost?.let { PinStore.pinFor(context, it) }) }
    LaunchedEffect(uiState.connectionStatus, uiState.baseUrl) {
        storedPin = pinHost?.let { PinStore.pinFor(context, it) }
    }
    var revokeTarget by remember { mutableStateOf<PairedDevice?>(null) }

    val wakeChange by WakeWordBus.enabled.collectAsState()
    var wakeEnabled by remember { mutableStateOf(WakeWordPrefs.isEnabled(context)) }
    LaunchedEffect(wakeChange) { wakeEnabled = WakeWordPrefs.isEnabled(context) }
    val wakeDiagnostics by WakeWordBus.diagnostics.collectAsState()
    var wakeSensitivity by remember { mutableStateOf(WakeWordPrefs.sensitivity(context)) }
    var wakeDiagnosticsExpanded by remember { mutableStateOf(false) }
    val notificationsDenied = Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) != PackageManager.PERMISSION_GRANTED

    val wakeMicLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        // A denial never turns the switch off: the service keeps retrying and
        // its notification names the missing permission.
        if (!granted) DiagLog.e("WAKE", "RECORD_AUDIO denied; wake stays enabled")
    }

    fun enableWake() {
        WakeWordService.start(context)
        val mic = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!mic) wakeMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun disableWake() {
        WakeWordService.stop(context)
    }

    // Load the host computer's keep-awake state on screen open (idempotent,
    // silent when not connected yet).
    LaunchedEffect(Unit) {
        viewModel.loadSystemStatus()
        viewModel.checkSavedConnection()
        viewModel.loadKanbanMode()
    }
    LaunchedEffect(uiState.isLoggedIn) {
        if (uiState.isLoggedIn) viewModel.loadDevices()
    }
    // Kanban mode is agent state: poll so a change made on the desktop flips
    // this switch automatically instead of showing a stale toggle.
    LaunchedEffect(Unit) {
        while (true) {
            delay(10_000)
            viewModel.loadKanbanMode(silent = true)
        }
    }
    LaunchedEffect(uiState.kanban.available, uiState.kanban.enabled) {
        KanbanWatcherService.sync(context, uiState.kanban.available && uiState.kanban.enabled)
    }

    /** Private/Tailscale/LAN-only guard for QR-derived server URLs. */
    fun isTrustedBridgeHost(rawUrl: String): Boolean = isTrustedServerHost(rawUrl)

    // QR result handler
    fun handleQrResult(scanned: String, vm: SettingsViewModel) {
        val parsed = QrPairing.parse(scanned)
        if (parsed == null) {
            vm.setError("Not a valid Hermes pairing QR code")
            return
        }
        val url = parsed.url
        // SECURITY: only accept private/tailnet hosts from a QR — a phishing
        // QR (or a re-scanned screenshot) must not redirect credentials
        // (apiKey/claim/setup tokens) to an attacker's server.
        if (!isTrustedBridgeHost(url)) {
            vm.setError("Blocked host: only private/Tailscale/LAN addresses are accepted")
            return
        }
        if (!parsed.pairCode.isNullOrBlank()) {
            vm.setApiKey(parsed.apiKey.orEmpty())
            vm.updateBaseUrl(url)
            vm.claimPairing(url, parsed.pairCode, parsed.apiKey.orEmpty())
        } else {
            // Legacy key-only QR / bare URL: unchanged static-key flow.
            if (!parsed.apiKey.isNullOrBlank()) {
                vm.setApiKey(parsed.apiKey)
                vm.setDeviceToken("")
            }
            vm.updateBaseUrl(url)
            vm.testConnection()
        }
    }

    // QR scanner launcher (camera)
    val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        if (result.contents != null) {
            handleQrResult(result.contents, viewModel)
        }
    }
    // QR image picker (gallery upload)
    val qrImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.viewModelScope.launch(Dispatchers.Default) {
                try {
                    // Decode OFF main thread and DOWNSAMPLED — a 12-48MP photo
                    // decoded at full size + IntArray(w*h) is 48-190MB and OOMs.
                    val bounds = android.graphics.BitmapFactory.Options().apply {
                        inJustDecodeBounds = true
                    }
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        android.graphics.BitmapFactory.decodeStream(input, null, bounds)
                    }
                    var sample = 1
                    while (bounds.outWidth / sample > 1200 || bounds.outHeight / sample > 1200) {
                        sample *= 2
                    }
                    val opts = android.graphics.BitmapFactory.Options().apply {
                        inSampleSize = sample
                    }
                    val bitmap = context.contentResolver.openInputStream(uri)?.use { input ->
                        android.graphics.BitmapFactory.decodeStream(input, null, opts)
                    }
                    if (bitmap != null) {
                        val w = bitmap.width
                        val h = bitmap.height
                        val pixels = IntArray(w * h)
                        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                        val source = com.google.zxing.RGBLuminanceSource(w, h, pixels)
                        val binaryBitmap = com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(source))
                        val result = com.google.zxing.MultiFormatReader().decode(binaryBitmap)
                        if (result?.text != null) {
                            withContext(Dispatchers.Main) {
                                handleQrResult(result.text, viewModel)
                            }
                        }
                    }
                } catch (e: Exception) {
                    viewModel.setError("Failed to decode QR: ${e.message}")
                }
            }
        }
    }
    // QR mode selector dialog
    var showQrDialog by remember { mutableStateOf(false) }
    var lastQrRequest by remember { mutableIntStateOf(0) }
    LaunchedEffect(AppNav.openQrVersion) {
        if (AppNav.openQrVersion != lastQrRequest) {
            lastQrRequest = AppNav.openQrVersion
            showQrDialog = true
        }
    }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    // E2E setup help dialog
    var showSetupHelp by remember { mutableStateOf(false) }

    CompositionLocalProvider(LocalDarkTheme provides uiState.isDarkTheme) {
        Box(modifier = Modifier.fillMaxSize()) {
        HermesWatermark()
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // ── Fixed header ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = HermesSpacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
                // E2E setup help — click to see the full pairing guide
                IconButton(onClick = { showSetupHelp = true }, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                        contentDescription = "Setup help",
                        tint = HermesPrimary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            // ── Scrollable content ──
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(start = 20.dp, end = 20.dp, top = HermesSpacing.sm)
            ) {

            // ─── 0. SECURITY WARNING (M6) ───
            // Show when encrypted storage is unavailable (keystore failure, etc.)
            if (uiState.encryptionStatus is EncryptionStatus.Unavailable) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = HermesSpacing.md),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(HermesSpacing.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Warning, null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Secure storage unavailable",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                "Secure storage unavailable. This device's pairing is kept only until the app closes; re-pair after fixing device storage.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            // ─── 1. CONNECTION (merged — URL + QR + Test + Refresh) ───
            SettingsSection("Connection") {
                if (uiState.pluginNeedsUpdate) {
                    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(bottom = HermesSpacing.md),
                        colors = androidx.compose.material3.CardDefaults.cardColors(
                            containerColor = androidx.compose.material3.MaterialTheme.colorScheme.errorContainer
                        ),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(HermesSpacing.md),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Warning, null,
                                tint = androidx.compose.material3.MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Server plugin needs an update",
                                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                                )
                                Text(
                                    "This app requires a newer API protocol than the server's plugin (v${uiState.pluginVersion.ifBlank { "?" }}). Update the plugin, then restart the gateway.",
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                                )
                            }
                            TextButton(onClick = { uriHandler.openUri(com.hermes.mobile.network.HermesApiService.PLUGIN_RELEASES_URL) }) {
                                Text("Update")
                            }
                        }
                    }
                }
                ConnectionStatusHeader(
                    status = uiState.connectionStatus,
                    baseUrl = uiState.baseUrl,
                    errorDetail = uiState.errorDetail,
                    onRefresh = { viewModel.refreshFromBridge() }
                )
                if (uiState.connectionStatus == ConnectionStatus.ERROR) {
                    uiState.errorDetail?.let { detail ->
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(top = HermesSpacing.sm),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.testConnection() }) { Text("Retry") }
                            }
                        }
                    }
                }
                authFailure?.let {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(top = HermesSpacing.sm),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Server rejected the API key — re-pair.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                AuthEvents.clear()
                                showQrDialog = true
                            }) { Text("Re-pair") }
                        }
                    }
                }

                // Server URL field (no refresh icon here)
                OutlinedTextField(
                    value = uiState.baseUrl,
                    onValueChange = { viewModel.updateBaseUrl(it) },
                    label = { Text("Server URL") },
                    placeholder = { Text("http://100.89.25.56:8642") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
 modifier = Modifier.fillMaxWidth(),
 shape = MaterialTheme.shapes.medium
 )
                uiState.connectionWarning?.let { warning ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(top = HermesSpacing.sm),
                        colors = CardDefaults.cardColors(containerColor = WarningAmber.copy(alpha = 0.15f)),
                        shape = MaterialTheme.shapes.small
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Warning, null,
                                tint = WarningAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(HermesSpacing.sm))
                            Text(
                                warning,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
 Spacer(modifier = Modifier.height(HermesSpacing.sm))

                // Action buttons: QR + Test side by side
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(HermesSpacing.sm)
                ) {
                    // QR Code button
                    Button(
                        onClick = { showQrDialog = true },
                        enabled = uiState.connectionStatus != ConnectionStatus.CONNECTING,
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(containerColor = HermesPrimary)
                    ) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("QR Code")
                    }

                    // Test Connection button
                    OutlinedButton(
                        onClick = { viewModel.testConnection() },
                        enabled = uiState.connectionStatus != ConnectionStatus.CONNECTING,
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.small
                    ) {
                        if (uiState.connectionStatus == ConnectionStatus.CONNECTING) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("Test")
                        }
                    }
                }
                uiState.authError?.let { err ->
                    Text(
                        text = err,
                        color = ErrorRed.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = HermesSpacing.sm)
                    )
                }
            }

            Spacer(modifier = Modifier.height(HermesSpacing.md))

            // ─── 3. ACCOUNT ───
            SettingsSection("Account") {
                if (uiState.isLoggedIn) {
                    // Paired ≠ reachable: keep this card in step with the
                    // live header instead of claiming a connection (ME-1).
                    val (accountColor, accountText) = when (uiState.connectionStatus) {
                        ConnectionStatus.CONNECTED -> SuccessGreen to "Connected via API Key"
                        ConnectionStatus.CONNECTING -> WarningAmber to "Checking server…"
                        ConnectionStatus.ERROR -> ErrorRed to "Paired — connection failed"
                        ConnectionStatus.DISCONNECTED ->
                            MaterialTheme.colorScheme.onSurfaceVariant to "Paired — not connected"
                    }
                    // Paired state — show masked API key
                    var isApiKeyVisible by remember { mutableStateOf(false) }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = accountColor, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(accountText, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(
                                    if (isApiKeyVisible) uiState.apiKey
                                    else uiState.apiKey.takeIf { it.startsWith("hermes-") }
                                        ?.let { "hermes-" + "•".repeat(8) }
                                        ?: "•".repeat(8),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                            TextButton(onClick = { isApiKeyVisible = !isApiKeyVisible }) {
                                Icon(
                                    imageVector = if (isApiKeyVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                    contentDescription = if (isApiKeyVisible) "Hide" else "Show",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(HermesSpacing.sm))
                        TextButton(onClick = { showLogoutConfirm = true }) {
                            Icon(Icons.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(HermesSpacing.xs))
                            Text("Log Out")
                        }
                        if (showLogoutConfirm) {
                            AlertDialog(
                                onDismissRequest = { showLogoutConfirm = false },
                                title = { Text("Log out?") },
                                text = {
                                    Text(
                                        "This forgets the server address and API key. " +
                                            "Wake word stops and chat history stays on this device."
                                    )
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        showLogoutConfirm = false
                                        WakeWordService.stop(context)
                                        viewModel.logout()
                                    }) { Text("Log out") }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showLogoutConfirm = false }) {
                                        Text("Cancel")
                                    }
                                }
                            )
                        }
                    }
                } else {
                    // Not logged in — show API key input
                    Text(
                        "Enter your API key to connect",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    var showApiKey by remember { mutableStateOf(false) }
                    OutlinedTextField(
                        value = uiState.apiKey,
                        onValueChange = { viewModel.setApiKey(it) },
                        label = { Text("API Key") },
                        placeholder = { Text("hermes-xxxx...") },
                        leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                        trailingIcon = {
                            TextButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                    contentDescription = if (showApiKey) "Hide" else "Show",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small
                    )
                    Spacer(modifier = Modifier.height(HermesSpacing.sm))
                    Button(
                        onClick = { viewModel.testConnection() },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small,
                        colors = ButtonDefaults.buttonColors(containerColor = HermesPrimary)
                    ) {
                        Text("Connect")
                    }
                }
            }

            Spacer(modifier = Modifier.height(HermesSpacing.md))

            // ─── 3b. SECURITY ───
            SettingsSection("Security") {
                SettingsToggle(
                    icon = Icons.Filled.Lock,
                    title = "App Lock",
                    subtitle = when {
                        !canAuthenticate -> "Set a screen lock or biometrics first"
                        appLockEnabled -> "Biometric / PIN required when opening"
                        else -> "Off — app opens directly"
                    },
                    checked = appLockEnabled,
                    enabled = canAuthenticate || appLockEnabled,
                    onCheckedChange = { on ->
                        if (on && !canAuthenticate) return@SettingsToggle
                        AppLock.setEnabled(context, on)
                        appLockEnabled = on
                    },
                )
                if (appLockEnabled) {
                    Text(
                        "When locked, notification content is hidden and notification reply/approval buttons are disabled.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = HermesSpacing.xs)
                    )
                }
                Spacer(modifier = Modifier.height(HermesSpacing.sm))
                val isHttps = uiState.baseUrl.startsWith("https://", ignoreCase = true)
                Text(
                    "Certificate pin",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    when {
                        !isHttps -> "Applies to HTTPS connections; this gateway uses private http://."
                        pinHost == null -> "Enter the gateway URL to check pinning."
                        storedPin != null -> "Pinned for $pinHost (issuer certificate)."
                        else -> "Not pinned yet — pins on the next successful connection."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isHttps && pinHost != null) {
                    if (storedPin != null) {
                        TextButton(onClick = {
                            PinStore.clearPin(context, pinHost)
                            PinStore.clearMismatch()
                            storedPin = null
                        }) { Text("Un-pin") }
                    }
                    if (pinMismatch == pinHost) {
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(top = HermesSpacing.xs),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text(
                                    "Server certificate changed for $pinHost.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Row {
                                    TextButton(onClick = {
                                        PinStore.clearPin(context, pinHost)
                                        PinStore.clearMismatch()
                                        storedPin = null
                                        viewModel.testConnection()
                                    }) { Text("Renew pin") }
                                    TextButton(onClick = {
                                        PinStore.clearPin(context, pinHost)
                                        PinStore.clearMismatch()
                                        storedPin = null
                                    }) { Text("Un-pin") }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(HermesSpacing.md))

            // ─── 3c. DEVICES ───
            SettingsSection("Devices") {
                if (!uiState.isLoggedIn) {
                    Text(
                        "Connect to your gateway to manage paired devices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Paired devices",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.loadDevices() }) { Text("Refresh") }
                    }
                    uiState.devicesError?.let { err ->
                        Text(
                            err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(vertical = HermesSpacing.xs)
                        )
                    }
                    if (uiState.devicesLoading && uiState.devices.isEmpty()) {
                        Text(
                            "Loading devices…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    uiState.devices.forEach { device ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    device.name + if (device.isCurrent) " (this device)" else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val sub = listOf(device.lastSeen, device.createdAt)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    Text(
                                        sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            TextButton(onClick = { revokeTarget = device }) { Text("Revoke") }
                        }
                    }
                    if (uiState.devicesLoaded && !uiState.devicesLoading &&
                        uiState.devices.isEmpty() && uiState.devicesError == null) {
                        Text(
                            "No paired devices returned.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(HermesSpacing.md))

            // ─── 6. PREFERENCES ───
            SettingsSection("Preferences") {
                // Chat text size: same key ChatViewModel reads live via prefs.
                val shown = if (chatFontSp * 2 % 2f < 0.01f ||
                                 chatFontSp * 2 % 2f > 1.99f)
                    "${chatFontSp.toInt()}" else "%.1f".format(chatFontSp)
                SettingsSlider(
                    icon = Icons.Filled.TextFormat,
                    label = "Chat Text Size",
                    valueText = "$shown sp",
                    value = chatFontSp,
                    valueRange = 12f..20f,
                    steps = 15,
                    onValueChange = { viewModel.setChatFont(
                        kotlin.math.round(it * 2f) / 2f) },
                    trailing = if (chatFontManual) {
                        {
                            Text("Auto (device)",
                                style = MaterialTheme.typography.labelMedium,
                                color = HermesPrimary,
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable { viewModel.resetChatFont() }
                                    .padding(horizontal = HermesSpacing.sm, vertical = HermesSpacing.xs))
                        }
                    } else null,
                )
                SettingsToggle(
                    icon = Icons.Filled.Compress,
                    title = "Token Optimizer",
                    subtitle = if (uiState.caveman)
                        "Shorter, denser replies"
                    else "Normal reply length",
                    checked = uiState.caveman,
                    onCheckedChange = { viewModel.toggleCaveman(it) }
                )
                SettingsToggle(
                    icon = Icons.Filled.FactCheck,
                    title = "Auto-approve tools",
                    subtitle = if (uiState.autoApprove)
                        "Dangerous commands run unasked"
                    else "Ask before dangerous commands",
                    checked = uiState.autoApprove,
                    onCheckedChange = { viewModel.toggleAutoApprove(it) }
                )
                SettingsToggle(
                    icon = Icons.Filled.Bolt,
                    title = "Keep Computer Awake",
                    subtitle = if (uiState.keepAwake) {
                        "Host stays awake" +
                            (uiState.awakeMechanism?.let { " ($it)" } ?: "")
                    } else {
                        "Prevents sleep while Hermes works"
                    },
                    checked = uiState.keepAwake,
                    onCheckedChange = { viewModel.toggleKeepAwake() }
                )
                SettingsToggle(
                    icon = Icons.Filled.DarkMode,
                    title = "Dark Theme",
                    subtitle = if (uiState.isDarkTheme) "Dark mode active" else "Light mode active",
                    checked = uiState.isDarkTheme,
                    onCheckedChange = { viewModel.toggleTheme() }
                )
            }

            Spacer(modifier = Modifier.height(HermesSpacing.md))

            Spacer(modifier = Modifier.height(HermesSpacing.md))

            // ─── 6b. KANBAN MODE (agent-side board + dispatcher) ───
            SettingsSection("Kanban") {
                SettingsToggle(
                    icon = Icons.Filled.ViewKanban,
                    title = "Kanban Mode",
                    subtitle = when {
                        uiState.kanbanLoading && uiState.kanban.boards.isEmpty() -> "Checking agent…"
                        !uiState.kanban.available -> "Not supported by this Hermes Agent"
                        uiState.kanbanUpdating -> "Applying…"
                        uiState.kanban.enabled ->
                            "Board enabled · dispatcher " +
                                if (uiState.kanban.dispatchInGateway) "running" else "off"
                        else -> "Off — the agent can't run board tasks"
                    },
                    checked = uiState.kanban.enabled,
                    onCheckedChange = { viewModel.setKanbanMode(it) },
                    enabled = uiState.kanban.available && !uiState.kanbanUpdating,
                )
                if (uiState.kanban.enabled) {
                    TextButton(onClick = onNavigateToKanban) {
                        Icon(Icons.Filled.ViewKanban, contentDescription = null,
                            modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(HermesSpacing.sm))
                        Text("Open Kanban board")
                    }
                }
                if (uiState.kanban.restartRequired) {
                    Text(
                        "Restart the Hermes gateway to apply the dispatcher change.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                uiState.kanbanError?.let { err ->
                    Text(
                        err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Spacer(modifier = Modifier.height(HermesSpacing.md))

            // ─── 6c. WAKE WORD (on-device, no audio leaves the phone) ───
            SettingsSection("Wake word") {
                SettingsToggle(
                    icon = Icons.Filled.Mic,
                    title = "Hey Hermes",
                    subtitle = if (wakeEnabled) "On" else "Off",
                    checked = wakeEnabled,
                    onCheckedChange = { on -> if (on) enableWake() else disableWake() }
                )
                if (wakeEnabled) {
                    SettingsSlider(
                        icon = Icons.Filled.AutoAwesome,
                        label = "Wake sensitivity",
                        valueText = "%.2f".format(wakeSensitivity),
                        value = wakeSensitivity,
                        valueRange = WakeWordPrefs.MIN_SENSITIVITY..WakeWordPrefs.MAX_SENSITIVITY,
                        steps = 11,
                        onValueChange = {
                            wakeSensitivity = it
                            WakeWordPrefs.setSensitivity(context, it)
                            WakeWordService.updateSensitivity(context)
                        },
                    )
                }
                Text(
                    text = if (notificationsDenied)
                        "Mic notification may be hidden; \"Hey Hermes\" still listens."
                    else "Android shows a mic notification while \"Hey Hermes\" listens.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = HermesSpacing.sm)
                )
                if (com.hermes.mobile.BuildConfig.DEBUG) {
                    WakeDiagnosticsPanel(
                        expanded = wakeDiagnosticsExpanded,
                        onExpandedChange = { wakeDiagnosticsExpanded = it },
                        diagnostics = wakeDiagnostics,
                        onTestMic = { WakeWordService.testMic(context) },
                        onSimulateWake = { WakeWordService.simulateWake(context) },
                    )
                    WakeWordSelfTestRow()
                }
            }

            Spacer(modifier = Modifier.height(HermesSpacing.md))

            // ─── 7. SERVER (update + cron jobs + skills, live from gateway) ───
            SettingsSection("Server") {
                ServerListsPanel(viewModel = viewModel, uiState = uiState)
            }

            // ─── 7b. CAPABILITIES (server-side plugins, MCP servers, projects, skills) ───
            SettingsSection("Capabilities") {
                CapabilitiesCard(viewModel = viewModel, uiState = uiState)
            }

            // ─── 7b-2. LEARNING GRAPH (host-owned, read-only) ───
            SettingsSection("Learning Graph") {
                LearningGraphCard(viewModel = viewModel, uiState = uiState)
            }

            // ─── 7c. PROVIDERS (server-side model provider CRUD) ───
            SettingsSection("Providers") {
                ProvidersCard(viewModel = viewModel, uiState = uiState)
            }

            Spacer(modifier = Modifier.height(HermesSpacing.md))

            // ─── 7d. AGENT PROFILES (server-side bot profiles with SOUL.md) ───
            SettingsSection("Agent Profiles") {
                ProfilesCard(viewModel = viewModel, uiState = uiState)
            }

            Spacer(modifier = Modifier.height(HermesSpacing.md))

            // ─── 8. USAGE ───
            SettingsSection("Usage") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            uiState.sessionsCount.toString(),
                            style = MaterialTheme.typography.headlineSmall,
                            color = HermesPrimary
                        )
                        Text("Sessions", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            uiState.messagesCount.toString(),
                            style = MaterialTheme.typography.headlineSmall,
                            color = HermesPrimary
                        )
                        Text("Messages", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            formatTokens(uiState.tokensUsed),
                            style = MaterialTheme.typography.headlineSmall,
                            color = HermesPrimary
                        )
                        Text("Tokens", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    // Manual refresh + honest source note.
                    IconButton(
                        onClick = { viewModel.loadUsageStats() },
                        modifier = Modifier.size(32.dp).minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            Icons.Filled.RestartAlt,
                            contentDescription = "Retry/refresh",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(HermesSpacing.xxs))
                Text(
                    text = if (uiState.usageIsServer)
                        "From the Hermes server token ledger"
                    else
                        "Local counts — server not reachable",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = HermesSpacing.xxs)
                )
            }

            Spacer(modifier = Modifier.height(HermesSpacing.md))

            // ─── 8. ABOUT ───
            SettingsSection("About") {
                // Version row — GitHub-releases self-update check (12h
                // throttle). Shows vCurrent; when behind, the refresh
                // arrow becomes an Update button (same language as the
                // Agent Version row below).
                HermesAppVersionRow(viewModel = viewModel)
                Spacer(modifier = Modifier.height(HermesSpacing.sm))
                // Device row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Device",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(HermesSpacing.lg))
                    Text(
                        text = "${Build.MANUFACTURER} ${Build.MODEL}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(HermesSpacing.sm))
                // OS row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Android",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(HermesSpacing.lg))
                    Text(
                        text = Build.VERSION.RELEASE,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(HermesSpacing.sm))
                HermesAgentAboutRow(viewModel = viewModel)
                Spacer(modifier = Modifier.height(HermesSpacing.lg))

                // Plain text buttons (no box)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(HermesSpacing.sm)
                ) {
                    val diagUploadResult by viewModel.diagUploadResult.collectAsState()
                    val scope = rememberCoroutineScope()
                    TextButton(
                        onClick = {
                            val diagFile = File(context.filesDir, "diag.log")
                            val logText = if (diagFile.exists()) diagFile.readText() else "(no diag.log)"
                            val device = "${Build.MANUFACTURER} ${Build.MODEL}"
                            val version = try {
                                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
                            } catch (_: Exception) { "?" }
                            val crashText = File(context.filesDir, "crashes").listFiles()
                                ?.filter { it.name.startsWith("crash_") }
                                ?.maxByOrNull { it.lastModified() }
                                ?.readText() ?: "(no crash dumps)"
                            val combined = buildString {
                                appendLine("=== DIAG LOG (last 24h) ===")
                                appendLine(logText)
                                appendLine()
                                appendLine("=== CRASH DUMP (newest) ===")
                                appendLine(crashText)
                            }
                            scope.launch {
                                viewModel.uploadDiagLogNow(device, version, logText)
                                try {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "Hermes log $version")
                                        putExtra(Intent.EXTRA_TEXT, combined)
                                    }
                                    context.startActivity(Intent.createChooser(send, "Share logs"))
                                } catch (_: Exception) {}
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp), tint = HermesPrimary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(diagUploadResult ?: "Share Logs", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = HermesPrimary)
                        }
                    }
                    TextButton(
                        onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://hermes-agent.nousresearch.com")))
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp), tint = HermesPrimary)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Website", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = HermesPrimary)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(HermesSpacing.xl))
        }
    }

    // ── E2E setup help dialog (server prerequisites + app steps) ──
    if (showSetupHelp) {
        AlertDialog(
            onDismissRequest = { showSetupHelp = false },
            confirmButton = {
                Button(onClick = { showSetupHelp = false }) { Text("Got it") }
            },
            title = { Text("How to connect") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    // Current direct-API flow (v0.0.1+): plugin QR -> 8642.
                    SetupHelpSection(
                        title = "1. On your computer",
                        steps = listOf(
                            "Needs Python 3.10 or newer — check with:  python3 --version",
                            "Install the plugin:  python3 -m pip install \"git+https://github.com/tawaresachin/hermes-mobile-plugin\"",
                            "Then run:  hermes-mobile-plugin install",
                            "It sets up the key, phone access and opens the QR page in your browser",
                            "QR file:  ~/.hermes/plugins/hermes-mobile-plugin/qr_code.html",
                            "Show or regenerate it later:  hermes-mobile-plugin qr",
                            "Check it says 'enabled':  hermes plugins list"
                        )
                    )
                    Spacer(modifier = Modifier.height(HermesSpacing.lg))
                    SetupHelpSection(
                        title = "2. On this phone",
                        steps = listOf(
                            "Settings → tap 'QR Code' → scan the code on your computer",
                            "You can also pick a QR screenshot from the gallery",
                            "URL and key fill in by themselves",
                            "Tap 'Test' — green means you are connected"
                        )
                    )
                    Spacer(modifier = Modifier.height(HermesSpacing.lg))
                    SetupHelpSection(
                        title = "3. If the phone can't connect",
                        steps = listOf(
                            "Allow phone access if you turned it off:  hermes config set platforms.api_server.extra.host 0.0.0.0",
                            "Apply it:  hermes gateway restart",
                            "Different networks: install free Tailscale on BOTH devices",
                            "Sign in to the same Tailscale account, turn the VPN on",
                            "Scan the QR again — it will carry the new address"
                        )
                    )
                    Spacer(modifier = Modifier.height(HermesSpacing.lg))
                    SetupHelpSection(
                        title = "Good to know",
                        steps = listOf(
                            "The QR contains your key — do not share it",
                            "Prefer HTTPS: use Tailscale Serve in front of the gateway; plain http:// on --lan is only safe on a trusted network",
                            "Connection lost? On the computer run:  hermes-mobile-plugin qr",
                            "Log out clears the pairing; scan again to reconnect"
                        )
                    )
                }
            },
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    revokeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { revokeTarget = null },
            title = { Text("Revoke device?") },
            text = {
                Text(
                    if (target.isCurrent)
                        "This revokes this device. You will be signed out and need to pair again."
                    else "This device will lose access to your gateway."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val wasCurrent = target.isCurrent
                    revokeTarget = null
                    viewModel.revokeDevice(target.id)
                    if (wasCurrent) showQrDialog = true
                }) { Text("Revoke") }
            },
            dismissButton = {
                TextButton(onClick = { revokeTarget = null }) { Text("Cancel") }
            }
        )
    }

    // QR mode picker bottom sheet (Camera / Gallery)
    if (showQrDialog) {
        ModalBottomSheet(
            onDismissRequest = { showQrDialog = false },
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = HermesSpacing.xxl)
            ) {
                Text(
                    text = "Connect with QR",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = HermesSpacing.xl, vertical = HermesSpacing.lg)
                )
                HorizontalDivider()

                // Scan with camera
                Surface(
                    onClick = {
                        showQrDialog = false
                        val options = ScanOptions().apply {
                            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            setPrompt("Scan the Hermes QR code")
                            setBeepEnabled(false)
                            setOrientationLocked(false)
                            addExtra("SCAN_ORIENTATION", "portrait")
                        }
                        qrLauncher.launch(options)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color.Transparent
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HermesSpacing.xl, vertical = HermesSpacing.lg),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null, tint = HermesPrimary)
                        Spacer(Modifier.width(HermesSpacing.lg))
                        Column {
                            Text("Scan with Camera", style = MaterialTheme.typography.bodyLarge)
                            Text("Point camera at the QR code", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                HorizontalDivider()

                // Choose from gallery
                Surface(
                    onClick = {
                        showQrDialog = false
                        qrImagePicker.launch("image/*")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color.Transparent
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HermesSpacing.xl, vertical = HermesSpacing.lg),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Upload, contentDescription = null, tint = HermesPrimary)
                        Spacer(Modifier.width(HermesSpacing.lg))
                        Column {
                            Text("Choose from Gallery", style = MaterialTheme.typography.bodyLarge)
                            Text("Pick a screenshot of the QR code", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                HorizontalDivider()

                // Cancel
                Surface(
                    onClick = { showQrDialog = false },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color.Transparent
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HermesSpacing.xl, vertical = HermesSpacing.lg),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        }
        }
    }
}

// ─── Reusable Components ───

/** Prominent status header for the Connection section. */
@Composable
private fun ConnectionStatusHeader(
    status: ConnectionStatus,
    baseUrl: String,
    errorDetail: String?,
    onRefresh: () -> Unit
) {
    val (statusColor, statusText) = when (status) {
        ConnectionStatus.CONNECTED -> SuccessGreen to "Connected"
        ConnectionStatus.CONNECTING -> WarningAmber to "Testing..."
        ConnectionStatus.ERROR -> ErrorRed to "Connection Failed"
        ConnectionStatus.DISCONNECTED -> MaterialTheme.colorScheme.onSurfaceVariant to "Not Connected"
    }

    // Human-readable route label (Tailscale / Tunnel / LAN)
    val routeLabel = remember(baseUrl) {
        when {
            baseUrl.startsWith("http://100.") -> "via Tailscale"
            baseUrl.contains("trycloudflare.com") -> "via Cloudflare Tunnel"
            baseUrl.startsWith("http://192.168.") || baseUrl.startsWith("http://10.") ||
                baseUrl.startsWith("http://172.16.") || baseUrl.startsWith("http://172.17.") ||
                baseUrl.startsWith("http://172.18.") || baseUrl.startsWith("http://172.19.") ||
                baseUrl.startsWith("http://172.2") -> "via Local Network"
            baseUrl.contains("localhost") || baseUrl.contains("127.0.0.1") -> "on this device"
            else -> ""
        }
    }

    Column(modifier = Modifier.padding(bottom = HermesSpacing.sm)) {
        // Text + refresh left-aligned with a small gap — no SpaceBetween
        // stretch (it parked a dead hole mid-card).
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(statusColor)
            )
            Spacer(modifier = Modifier.width(HermesSpacing.sm))
            Text(
                text = if (status == ConnectionStatus.CONNECTED && routeLabel.isNotBlank()) {
                    "$statusText $routeLabel"
                } else statusText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = statusColor
            )
            // Refresh icon immediately after the status text
            if (status != ConnectionStatus.CONNECTING) {
                IconButton(
                                    onClick = onRefresh,
                                    modifier = Modifier.size(32.dp).minimumInteractiveComponentSize()
                                ) {
                    Icon(
                        Icons.Filled.RestartAlt,
                        // This re-reads bridge status; the "Test" button below
                        // performs the auth/key test. Same label for both was
                        // ambiguous to TalkBack and to sighted users.
                        contentDescription = "Retry/refresh",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (errorDetail != null && status == ConnectionStatus.ERROR) {
            Spacer(modifier = Modifier.height(HermesSpacing.xs))
            Text(
                errorDetail,
                style = MaterialTheme.typography.bodySmall,
                color = ErrorRed.copy(alpha = 0.8f)
            )
        }
    }
}

@Composable
private fun WakeDiagnosticsPanel(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    diagnostics: WakeDiagnostics,
    onTestMic: () -> Unit,
    onSimulateWake: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .clickable { onExpandedChange(!expanded) }
                .semantics { contentDescription = "Wake diagnostics" }
                .padding(vertical = HermesSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Wake diagnostics",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Spacer(modifier = Modifier.width(HermesSpacing.sm))
            Text(
                text = "${diagnostics.state} · RMS ${diagnostics.rms}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Collapse wake diagnostics" else "Expand wake diagnostics",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        if (expanded) {
            WakeDiagnosticLine("Source", diagnostics.source)
            WakeDiagnosticLine("Max score", "%.4f".format(diagnostics.maxScore))
            WakeDiagnosticLine("Fires", diagnostics.fires.toString())
            WakeDiagnosticLine("Last result / error", diagnostics.lastError)
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = HermesSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(HermesSpacing.lg),
            ) {
                Text(
                    text = "Test mic",
                    style = MaterialTheme.typography.bodyMedium,
                    color = HermesPrimary,
                    modifier = Modifier.clickable(onClick = onTestMic)
                        .semantics { contentDescription = "Test wake microphone" },
                )
                Text(
                    text = "Simulate wake",
                    style = MaterialTheme.typography.bodyMedium,
                    color = HermesPrimary,
                    modifier = Modifier.clickable(onClick = onSimulateWake)
                        .semantics { contentDescription = "Simulate Hey Hermes wake" },
                )
            }
        }
    }
}

@Composable
private fun WakeDiagnosticLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = HermesSpacing.xxs),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = HermesSpacing.md),
        )
    }
}
