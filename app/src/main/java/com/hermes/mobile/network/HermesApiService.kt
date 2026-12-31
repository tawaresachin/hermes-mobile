package com.hermes.mobile.network

import android.content.Context
import android.content.SharedPreferences
import com.hermes.mobile.data.model.ServerConfig
import com.hermes.mobile.data.model.ModelInfo
import com.hermes.mobile.data.model.ModelListResponse
import com.hermes.mobile.security.CredentialStoreDecision
import com.hermes.mobile.security.CredentialStorePolicy
import com.hermes.mobile.security.CredentialWriteDestination
import com.hermes.mobile.security.SecurePrefs
import com.hermes.mobile.security.SessionCredentials
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A fetch's body plus the HTTP status that produced it (0 = never reached
 * the server), so Settings can say *why* a panel is empty instead of
 * guessing "plugin too old?". */
data class FetchResult<T>(val body: T?, val status: Int)

/** Explicit JSON write verbs; `else -> POST` silently turned typos into writes. */
enum class JsonMethod { POST, PATCH, PUT, DELETE }

/** Result of claiming a one-time pair code for a per-device token. */
data class ClaimedDevice(
    val deviceId: String,
    val deviceToken: String,
    val deviceName: String,
)

/** Claim failed; [status] is the gateway HTTP status (0 = network failure). */
class DeviceClaimException(val status: Int, message: String) : IOException(message)

@Singleton
class HermesApiService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authInterceptor: AuthInterceptor
) {
    companion object {
        const val MIN_PLUGIN_PROTOCOL: Int = 1
        const val PLUGIN_RELEASES_URL =
            "https://github.com/tawaresachin/hermes-mobile-plugin/releases/latest"

        /**
         * Batch 4: the gateway PTY bridge reads the connection
         * credentials without a DI instance (the terminal screen is a
         * plain composable). Same layout as [getConfig], straight
         * from the stores — baseUrl plain prefs, apiKey in the
         * SecurePrefs AES store. Returns an OkHttpClient with AuthInterceptor
         * that handles authentication automatically.
         */
        fun staticPtyHttpClient(context: Context): Pair<String, OkHttpClient>? {
            val base = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_BASE_URL, null) ?: return null
            val authInterceptor = AuthInterceptor(context)
            val client = GatewayClients.build(
                context = context,
                auth = authInterceptor,
                connectSeconds = 30,
                readSeconds = 300,
                writeSeconds = 30,
                callSeconds = 360,
            )
            return base to client
        }

        private const val PREFS_NAME = "hermes_config"
        // SECURITY: the secure store MUST use a DIFFERENT file name than
        // the plain store. Sharing "hermes_config" made
        // EncryptedSharedPreferences throw ("pre-existing plain file") and
        // silently fall back to plaintext at rest. A distinct name keeps
        // apiKey/setupToken encrypted on fresh installs.
        private const val SECURE_PREFS_NAME = "hermes_config_secure"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_SETUP_TOKEN = "setup_token"
        private const val KEY_DEVICE_TOKEN = "device_token"

        /** A stream that stays silent this long is dead (hung provider,
         *  silently dropped connection) - kill it instead of waiting out
         *  the 300s OkHttp read timeout. */
        private const val STREAM_IDLE_TIMEOUT_MS = 90_000L
        private const val WATCHDOG_POLL_MS = 2_000L
        /** Gateway attachment cap is 25 MB; downloads refuse anything bigger. */
        const val MAX_ATTACHMENT_DOWNLOAD_BYTES = 30_000_000L
        private const val KEY_DARK_THEME = "dark_theme"
        private const val KEY_DEVICE_ID = "paired_device_id"
    }

    // ── Theme persistence (unchanged) ──
    fun saveDarkTheme(isDark: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_THEME, isDark).apply()
    }

    fun isDarkTheme(): Boolean {
        if (!prefs.contains(KEY_DARK_THEME)) return false
        return prefs.getBoolean(KEY_DARK_THEME, false)
    }

    fun hasDarkThemePreference(): Boolean = prefs.contains(KEY_DARK_THEME)

    fun prefs(): SharedPreferences = prefs

    /** App context for resource-driven defaults (screen-class font size). */
    val contextRes: Context get() = context

    // ── Server session continuity ──
    // The app's local session UUID maps to the server's state.db session id
    // (returned in X-Hermes-Session-Id; rotates when Hermes auto-compresses
    // the transcript). Sending the header makes the server load/append REAL
    // history — same pipeline as Telegram/CLI, including auto context
    // compression — instead of starting a fresh context each message.
    fun serverIdFor(localSessionId: String): String? =
        prefs.getString("srv_session:$localSessionId", null)

    fun saveServerId(localSessionId: String, serverId: String) {
        if (serverId.isBlank() || serverId == serverIdFor(localSessionId)) return
        prefs.edit().putString("srv_session:$localSessionId", serverId).apply()
    }

    /** True for local rows IMPORTED from the server sync (id == server id).
     * Dash heuristics can't tell those apart from app UUIDs — gateway ids
     * like "api-172bef4575627fd2" contain dashes too. Sync marks them; the
     * delete flow relies on the mark to resolve the gateway id. */
    fun isSynced(sessionId: String): Boolean =
        prefs.getBoolean("synced:$sessionId", false)

    fun markSynced(sessionId: String) {
        if (!isSynced(sessionId)) {
            prefs.edit().putBoolean("synced:$sessionId", true).apply()
        }
    }

    /** Reverse lookup: which LOCAL session already owns this SERVER id?
     * The session sync uses it to skip app-created sessions (they already
     * exist locally under a UUID, mapped via srv_session:*). */
    fun localIdForServerId(serverId: String): String? {
        if (serverId.isBlank()) return null
        return prefs.all.keys
            .asSequence()
            .filter { it.startsWith("srv_session:") }
            .map { it.removePrefix("srv_session:") }
            .firstOrNull { serverIdFor(it) == serverId }
    }

    // ── Terse-replies mode (Settings "Terse Replies", pref key kept: caveman_mode) ──
    // ON = terse replies to save output tokens. The gateway extracts a
    // leading system-role message as the turn's ephemeral system prompt,
    // so the flag rides the payload — no server change needed.
    fun isCaveman(): Boolean = prefs.getBoolean("caveman_mode", true)
    fun saveCaveman(on: Boolean) {
        prefs.edit().putBoolean("caveman_mode", on).apply()
    }

    // ── Auto-approve (Settings "Auto-approve tools") ──
    // ON = a pending tool approval is answered 'session' automatically the
    // moment it arrives (the user trusts the agent on this device). OFF =
    // the approval card + push waits for a human decision.
    fun isAutoApprove(): Boolean = prefs.getBoolean("auto_approve", false)
    fun saveAutoApprove(on: Boolean) {
        prefs.edit().putBoolean("auto_approve", on).apply()
    }

    // ── Per-session model selection ──
    // Each chat remembers ITS model: switching sessions must never leak one
    // session's pick into another, and reloads must not reset it.
    fun savedModelForSession(sessionId: String): String? =
        prefs.getString("session_model:$sessionId", null)

    fun savedModelSlugForSession(sessionId: String): String =
        prefs.getString("session_model_slug:$sessionId", "") ?: ""

    fun saveModelForSession(sessionId: String, modelId: String, providerSlug: String) {
        prefs.edit()
            .putString("session_model:$sessionId", modelId)
            .putString("session_model_slug:$sessionId", providerSlug)
            .apply()
    }

    // ── Per-session Swarm mode ──
    // ON = the run carries SWARM_DIRECTIVE: the agent may split substantive
    // work into a real Kanban Swarm graph (official CLI + gateway
    // dispatcher). Sticky per session like the model pick.
    fun isSwarmForSession(sessionId: String): Boolean =
        prefs.getBoolean("session_swarm:$sessionId", false)

    fun saveSwarmForSession(sessionId: String, on: Boolean) {
        prefs.edit().putBoolean("session_swarm:$sessionId", on).apply()
    }

    /** Last known host readiness (null = never probed). The send funnel reads
     * it so a session left ON cannot keep promising a swarm after the host
     * lost its configuration: retry, queue drain and voice all pass here. */
    @Volatile
    private var swarmHostLive: Boolean? = null

    fun setSwarmHostLive(live: Boolean?) {
        swarmHostLive = live
    }

    /** Swarm directive for THIS run: session pref AND host not known-not-live. */
    fun isSwarmUsable(sessionId: String): Boolean =
        com.hermes.mobile.data.swarm.SwarmGate.shouldSendSwarm(
            isSwarmForSession(sessionId), swarmHostLive
        )

    /** Purge every per-session key this class owns. Called on session
     * delete — without it, srv_session:/session_model(:_slug)/session_swarm
     * entries for dead sessions accumulate in prefs forever. */
    fun forgetSessionKeys(sessionId: String) {
        prefs.edit()
            .remove("srv_session:$sessionId")
            .remove("synced:$sessionId")
            .remove("session_model:$sessionId")
            .remove("session_model_slug:$sessionId")
            .remove("session_swarm:$sessionId")
            .apply()
    }

    // ── HTTP Client with AuthInterceptor ──

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    // ── Token Optimizer (smart terse application) ──────────────────────
    // Decision core extracted to TerseOptimizer (pure, JVM-unit-tested in
    // app/src/test). Learn per model from real usage frames — no hardcoded
    // model list: probe turns without the directive decide whether a model
    // is verbose (apply) or already terse (skip forever). Verdict persists
    // per model in prefs; switching sessions/models re-evaluates.
    private val terseOptimizer by lazy {
        TerseOptimizer(TerseOptimizer.PrefsStore(prefs))
    }


    private val client by lazy {
        // Bound the whole call as well: four independent requests without a
        // ceiling could previously spin for ~22 minutes on a hung route.
        GatewayClients.build(context, authInterceptor)
    }

    private val prefs: SharedPreferences
        get() = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Bare client for unauthenticated pairing claims: never attaches the old
     * gateway key, even when the new server happens to share the same host. */
    private val claimClient by lazy {
        GatewayClients.build(
            context = context,
            auth = null,
            connectSeconds = 15,
            readSeconds = 30,
            writeSeconds = 30,
            callSeconds = 60,
        )
    }

    // ── Server URL persistence ──
    // baseUrl stays in plain prefs (non-secret); apiKey + setupToken go to
    // SecurePrefs (AES256-GCM at rest) - same store device creds use.

    // Written on Main (updateConfig) and read from IO threads (healthCheck
    // / streamChat) - publication must be visible across dispatchers.
    @Volatile
    private var config: ServerConfig? = null

    // Ids advertised by GET /v1/models are model_routes ALIASES: the server
    // pins them to a provider and 400s any request that also sends one
    // ("Remove 'provider' or use 'X'"). Cached on every healthCheck.
    @Volatile
    private var aliasIds: Set<String> = emptySet()

    // Built ONCE (lazy): SecurePrefs.getEncryptedOrNull() creates a MasterKey +
    // EncryptedSharedPreferences (KeyStore init + file decrypt) - doing
    // that on EVERY access was blocking the Main thread on each 5s poll.
    // null means the keystore is broken: credentials stay in memory only.
    private val secretPrefs: SharedPreferences? by lazy {
        SecurePrefs.getEncryptedOrNull(context, SECURE_PREFS_NAME)
    }

    /** True when credentials cannot be persisted and live only in memory. */
    val storageDegraded: Boolean
        get() = secretPrefs == null

    fun updateConfig(cfg: ServerConfig) {
        val prev = config
        config = cfg
        if (prev == cfg) {
            return
        }
        // commit(), not apply(): the auth interceptor reads base_url on the
        // very next request. An async write could briefly leave it blank, and
        // a blank base host is treated as "do not send the key" (closing the
        // old leak-to-any-host window, but also requiring the URL to be
        // visible immediately).
        prefs.edit()
            .putString(KEY_BASE_URL, cfg.baseUrl)
            .commit()
        val encrypted = secretPrefs
        when (CredentialStorePolicy.writeDestination(encrypted != null)) {
            CredentialWriteDestination.ENCRYPTED -> {
                encrypted!!.edit()
                    .putString(KEY_API_KEY, cfg.apiKey.orEmpty())
                    .putString(KEY_SETUP_TOKEN, cfg.setupToken.orEmpty())
                    .putString(KEY_DEVICE_TOKEN, cfg.deviceToken.orEmpty())
                    .commit()
                SessionCredentials.clear()
            }
            CredentialWriteDestination.SESSION_MEMORY -> {
                SessionCredentials.update(
                    apiKey = cfg.apiKey.orEmpty(),
                    deviceToken = cfg.deviceToken.orEmpty(),
                    setupToken = cfg.setupToken.orEmpty(),
                )
            }
        }
        // Invalidate the interceptor's in-memory key cache so
        // the next request picks up the fresh key without a
        // SharedPreferences round-trip.
        authInterceptor.refreshKeyCache()
    }

    /** Forget the pairing entirely (logout). */
    fun clearConfig() {
        config = null
        prefs.edit().remove(KEY_BASE_URL).commit()
        val encrypted = secretPrefs
        encrypted?.edit()
            ?.remove(KEY_API_KEY)
            ?.remove(KEY_SETUP_TOKEN)
            ?.remove(KEY_DEVICE_TOKEN)
            ?.commit()
        SessionCredentials.clear()
        // Scrub any legacy plaintext copies too (never during encrypted reads).
        val legacyPlain = SecurePrefs.legacyPlain(context, PREFS_NAME)
        legacyPlain.edit().remove(KEY_API_KEY).remove(KEY_SETUP_TOKEN).apply()
        if (encrypted == null) {
            SecurePrefs.legacyPlain(context, SECURE_PREFS_NAME).edit()
                .remove(KEY_API_KEY).remove(KEY_SETUP_TOKEN).remove(KEY_DEVICE_TOKEN).apply()
        }
        authInterceptor.refreshKeyCache()
    }

    fun getConfig(): ServerConfig? {
        if (config != null) return config
        val url = prefs.getString(KEY_BASE_URL, null) ?: return null
        val encrypted = secretPrefs
        val legacyPlain = SecurePrefs.legacyPlain(context, PREFS_NAME)
        val legacySecure = if (encrypted == null) SecurePrefs.legacyPlain(context, SECURE_PREFS_NAME) else null
        val legacyKey = (legacySecure?.getString(KEY_API_KEY, null)?.takeIf { it.isNotBlank() }
            ?: legacyPlain.getString(KEY_API_KEY, null)).orEmpty()
        val legacyToken = (legacySecure?.getString(KEY_SETUP_TOKEN, null)?.takeIf { it.isNotBlank() }
            ?: legacyPlain.getString(KEY_SETUP_TOKEN, null)).orEmpty()
        val legacyDevice = (legacySecure?.getString(KEY_DEVICE_TOKEN, null)?.takeIf { it.isNotBlank() }
            ?: legacyPlain.getString(KEY_DEVICE_TOKEN, null)).orEmpty()
        val legacyPresent = legacyKey.isNotBlank() || legacyToken.isNotBlank() || legacyDevice.isNotBlank() ||
            legacyPlain.contains(KEY_API_KEY) || legacyPlain.contains(KEY_SETUP_TOKEN) ||
            legacySecure?.contains(KEY_API_KEY) == true || legacySecure?.contains(KEY_DEVICE_TOKEN) == true
        val decision = CredentialStorePolicy.decide(
            encryptedAvailable = encrypted != null,
            legacyPlainPresent = legacyPresent,
            hasLegacyCredential = legacyKey.isNotBlank() || legacyToken.isNotBlank() || legacyDevice.isNotBlank(),
        )
        var apiKey = ""
        var setupToken = ""
        var deviceToken = ""
        when (decision) {
            CredentialStoreDecision.READ_ENCRYPTED -> {
                apiKey = encrypted?.getString(KEY_API_KEY, "") ?: ""
                setupToken = encrypted?.getString(KEY_SETUP_TOKEN, "") ?: ""
                deviceToken = encrypted?.getString(KEY_DEVICE_TOKEN, "") ?: ""
            }
            CredentialStoreDecision.MIGRATE_TO_ENCRYPTED -> {
                apiKey = encrypted?.getString(KEY_API_KEY, "") ?: ""
                setupToken = encrypted?.getString(KEY_SETUP_TOKEN, "") ?: ""
                deviceToken = encrypted?.getString(KEY_DEVICE_TOKEN, "") ?: ""
                if (encrypted != null) {
                    val editor = encrypted.edit()
                    if (apiKey.isEmpty() && legacyKey.isNotEmpty()) {
                        editor.putString(KEY_API_KEY, legacyKey)
                        apiKey = legacyKey
                    }
                    if (setupToken.isEmpty() && legacyToken.isNotEmpty()) {
                        editor.putString(KEY_SETUP_TOKEN, legacyToken)
                        setupToken = legacyToken
                    }
                    if (deviceToken.isEmpty() && legacyDevice.isNotEmpty()) {
                        editor.putString(KEY_DEVICE_TOKEN, legacyDevice)
                        deviceToken = legacyDevice
                    }
                    if (editor.commit()) {
                        legacyPlain.edit().remove(KEY_API_KEY).remove(KEY_SETUP_TOKEN).apply()
                    }
                }
            }
            CredentialStoreDecision.READ_LEGACY_READ_ONLY -> {
                apiKey = legacyKey
                setupToken = legacyToken
                deviceToken = legacyDevice
            }
            CredentialStoreDecision.SESSION_ONLY -> {
                apiKey = SessionCredentials.apiKey
                setupToken = SessionCredentials.setupToken
                deviceToken = SessionCredentials.deviceToken
            }
        }
        val restored = ServerConfig(
            baseUrl = url,
            apiKey = apiKey,
            setupToken = setupToken,
            deviceToken = deviceToken,
        )
        config = restored
        return restored
    }

    fun getBaseUrl(): String = config?.baseUrl ?: "http://localhost:8642"

    /** Create an OkHttpClient with AuthInterceptor for external use (e.g. TerminalScreen).
     *  The client will automatically attach Bearer token to requests. */
    fun createHttpClient(): OkHttpClient = GatewayClients.build(context, authInterceptor)

    /** Claim a one-time pairing code for a per-device token. This call is
     * unauthenticated by design and uses [claimClient], so an old API key is
     * never sent to the (possibly different) server being paired. */
    suspend fun claimDevice(
        baseUrl: String,
        code: String,
        deviceName: String,
    ): ClaimedDevice = withContext(Dispatchers.IO) {
        val base = baseUrl.trimEnd('/')
        val body = JSONObject()
            .put("code", code)
            .put("device_name", deviceName.ifBlank { "Hermes Mobile" })
            .toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url("$base/api/mobile/pair/claim")
            .post(body)
            .build()
        try {
            claimClient.newCall(request).execute().use { resp ->
                val text = resp.body?.string() ?: ""
                val json = try { JSONObject(text) } catch (_: Exception) { JSONObject() }
                if (!resp.isSuccessful || !json.optBoolean("ok", true)) {
                    val msg = json.optString("error").takeIf { it.isNotBlank() }
                        ?: "Pairing failed (HTTP ${resp.code})"
                    throw DeviceClaimException(resp.code, msg)
                }
                val token = json.optString("device_token")
                if (token.isBlank()) {
                    throw DeviceClaimException(resp.code, "Server did not return a device token")
                }
                ClaimedDevice(
                    deviceId = json.optString("device_id"),
                    deviceToken = token,
                    deviceName = json.optString("device_name"),
                )
            }
        } catch (e: DeviceClaimException) {
            throw e
        } catch (e: IOException) {
            throw DeviceClaimException(0, e.message ?: "Could not reach the gateway to pair")
        }
    }

    // ─── Live event socket (plugin >= 0.1.0) ───

    private val wsClient by lazy {
        GatewayClients.build(
            context = context,
            auth = authInterceptor,
            connectSeconds = 15,
            readSeconds = 0,
            writeSeconds = 15,
            callSeconds = 0,
        )
    }

    suspend fun fetchPluginVersion(): String? {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() } ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("$baseUrl/api/audio/health")
                    .get()
                    .build()
                wsClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val body = resp.body?.string() ?: return@withContext null
                    JSONObject(body).optString("plugin_version").takeIf { it.isNotBlank() }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.hermes.mobile.DiagLog.w("EVENTS", "health probe error: ${e.javaClass.simpleName}: ${e.message}")
                null
            }
        }
    }

    fun openEventSocket(listener: okhttp3.WebSocketListener): okhttp3.WebSocket? {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() } ?: return null
        // OkHttp upgrades an http(s) URL to a WebSocket itself; ws:// URLs
        // are not valid HttpUrl values.
        val url = "${baseUrl.trimEnd('/')}/api/mobile/events".toHttpUrlOrNull() ?: return null
        return wsClient.newWebSocket(Request.Builder().url(url).build(), listener)
    }

    // ─── Paired device management (gateway-key scoped routes) ───

    /** Remember the device id returned by pairing so Settings can mark
     * "this device" and clear local state when it is revoked. */
    fun saveDeviceId(deviceId: String) {
        if (deviceId.isBlank()) return
        prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply()
    }

    fun getDeviceId(): String = prefs.getString(KEY_DEVICE_ID, "").orEmpty()

    private fun Request.Builder.withGatewayKey(): Request.Builder {
        val key = config?.apiKey?.takeIf { it.isNotBlank() }
        if (key != null) header("Authorization", "Bearer $key")
        return this
    }

    suspend fun listDevices(): FetchResult<JSONObject> {
        val baseUrl = (config ?: getConfig())?.baseUrl ?: return FetchResult(null, 0)
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("$baseUrl/api/mobile/devices")
                    .get()
                    .withGatewayKey()
                    .build()
                client.newCall(request).execute().use { resp ->
                    val body = resp.body?.string()
                    FetchResult(body?.let { JSONObject(it) }, resp.code)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                FetchResult(null, 0)
            }
        }
    }

    suspend fun revokeDevice(deviceId: String): FetchResult<JSONObject> {
        val baseUrl = (config ?: getConfig())?.baseUrl ?: return FetchResult(null, 0)
        return withContext(Dispatchers.IO) {
            try {
                val url = "$baseUrl/api/mobile/devices".toHttpUrlOrNull()
                    ?.newBuilder()
                    ?.addPathSegment(deviceId)
                    ?.build() ?: return@withContext FetchResult(null, 0)
                val request = Request.Builder()
                    .url(url)
                    .delete()
                    .withGatewayKey()
                    .build()
                client.newCall(request).execute().use { resp ->
                    val body = resp.body?.string()
                    FetchResult(body?.let { JSONObject(it) }, resp.code)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                FetchResult(null, 0)
            }
        }
    }

    // ─── Health Check ───

    /** Plain GET of `path` (no auth). True on any HTTP response — even 401 —
     * because it proves the server is REACHABLE. */
    suspend fun isReachable(cfg: ServerConfig, path: String = "/api/audio/health"): Boolean {
        val base = cfg.baseUrl.trimEnd('/') + path
        return withContext(Dispatchers.IO) {
            try {
                client.newCall(Request.Builder().url(base).get().build())
                    .execute().use { true }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { false }
        }
    }

    suspend fun healthCheck(cfg: ServerConfig? = null): Boolean {
        val baseUrl = cfg?.baseUrl?.takeIf { it.isNotBlank() }
            ?: config?.baseUrl
            ?: return false
        if (cfg?.baseUrl?.isNotBlank() == true && cfg != config) updateConfig(cfg)
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("$baseUrl/v1/models")
                    .get()
                    // AuthInterceptor handles Authorization header from secure prefs.
                    // response.use closes the body - a leaked body pins a socket
                    // (readTimeout 300s) that can't be pooled; the 5s poll loop
                    // would accumulate connections over time.
                client.newCall(request.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use false
                    // Side-capture: refresh the model_routes alias set while
                    // we're here (streamChat omits provider for these).
                    try {
                        val body = resp.body?.string() ?: ""
                        val arr = JSONObject(body).optJSONArray("data")
                        if (arr != null) {
                            aliasIds = (0 until arr.length())
                                .mapNotNull { i -> arr.optJSONObject(i)?.optString("id") }
                                .toSet()
                        }
                    } catch (_: Exception) { }
                    true
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }
    }

    // ─── Streaming Chat via SSE ───


    // ─── Durable runs (POST /v1/runs — survives client disconnect) ───
    //
    // The chat-completions SSE is synchronous: closing the socket makes the
    // gateway INTERRUPT the agent ("SSE client disconnected; interrupted agent
    // task"). /v1/runs is the detached form built for exactly this: the run
    // executes server-side regardless of the transport, its status is
    // pollable, its events are re-subscribable, and stop/steer/approval are
    // explicit routes. All mobile turns go through it (RunController).

    /** Admit a run; returns run_id, or throws IOException with a
     * user-presentable message on rejection (401/429/…). */
    suspend fun startRun(
        serverSessionId: String,
        query: String,
        model: String,
        provider: String?,
        instructions: String?,
    ): String = withContext(Dispatchers.IO) {
        val cfg = config ?: getConfig()
        val baseUrl = cfg?.baseUrl?.takeIf { it.isNotBlank() } ?: "http://localhost:8642"
        val payload = JSONObject().apply {
            put("input", query)
            put("session_id", serverSessionId)
            if (model.isNotBlank()) put("model", model)
            // Provider rides only for NON-alias models (route-pinned aliases
            // reject an explicit provider with 400 — same contract as chat).
            if (!provider.isNullOrBlank() && model !in aliasIds) put("provider", provider)
            if (!instructions.isNullOrBlank()) put("instructions", instructions)
        }
        val request = Request.Builder()
            .url("$baseUrl/v1/runs")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                val msg = try {
                    JSONObject(body).optJSONObject("error")?.optString("message", "")
                        ?.ifBlank { null } ?: body.take(120)
                } catch (_: Exception) { body.take(120) }
                throw IOException("${response.code}: $msg")
            }
            JSONObject(body).optString("run_id", "").also {
                if (it.isBlank()) throw IOException("Server accepted the run but returned no run_id")
            }
        }
    }

    /** Live event stream for one run. Frames carry the event name in the
     * JSON body ("event" key) — decoded via RunEventCodec. onClosed fires on
     * terminal event / transport loss; the caller decides whether to poll. */
    fun subscribeRunEvents(
        runId: String,
        onEvent: (com.hermes.mobile.data.runs.RunEventCodec.RunEvent) -> Unit,
        onTransportLost: () -> Unit,
    ): EventSource? {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() } ?: return null
        val request = Request.Builder()
            .url("$baseUrl/v1/runs/$runId/events")
            .header("Accept", "text/event-stream")
            .build()
        val factory = EventSources.createFactory(client)
        return factory.newEventSource(request, object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                val ev = com.hermes.mobile.data.runs.RunEventCodec.decode(data)
                if (ev != null) onEvent(ev)
            }
            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                onTransportLost()
            }
            override fun onClosed(eventSource: EventSource) {
                onTransportLost()
            }
        })
    }

    /** Resolve the LIVE session tip for a server id: compression rotations
     * end a session and fork a child; /messages resolves through the lineage
     * and echoes the tip in its envelope. The run API never returns a
     * rotated id (unlike chat-completions' X-Hermes-Session-Id header), so
     * the app re-reads it after every settled turn to stay on the tip. */
    suspend fun resolveSessionTip(serverSessionId: String): String? = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext null
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/sessions/$serverSessionId/messages?limit=1").get().build()
            client.newCall(request).execute().use { r ->
                if (!r.isSuccessful) return@use null
                JSONObject(r.body?.string() ?: return@use null).optString("session_id", "").ifBlank { null }
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
    }

    /** Pollable run status (survives transport loss; output on completion). */
    suspend fun fetchRunStatus(runId: String): JSONObject? = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() } ?: return@withContext null
        try {
            val request = Request.Builder().url("$baseUrl/v1/runs/$runId").get().build()
            client.newCall(request).execute().use { r ->
                if (!r.isSuccessful) return@use null
                JSONObject(r.body?.string() ?: return@use null)
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
    }

    private suspend fun runAction(path: String, payload: JSONObject?): Boolean =
        withContext(Dispatchers.IO) {
            val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
                ?: return@withContext false
            try {
                val builder = Request.Builder().url("$baseUrl$path")
                val body = payload?.toString()?.toRequestBody(jsonMediaType)
                    ?: ByteArray(0).toRequestBody(jsonMediaType)
                builder.post(body).build().let { req ->
                    client.newCall(req).execute().use { r -> r.isSuccessful }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { false }
        }

    /** Real stop (replaces the closing-the-socket side effect). */
    suspend fun stopRun(runId: String): Boolean =
        runAction("/v1/runs/$runId/stop", JSONObject())

    /** Inject guidance into a RUNNING run (Telegram mid-run steer parity). */
    suspend fun steerRun(runId: String, text: String): Boolean =
        runAction("/v1/runs/$runId/steer", JSONObject().put("input", text))

    /** Resolve a pending approval: once | session | always | deny. */
    suspend fun resolveApproval(runId: String, choice: String, requestId: String): Boolean {
        val payload = JSONObject().put("choice", choice)
        if (requestId.isNotBlank()) payload.put("request_id", requestId)
        return runAction("/v1/runs/$runId/approval", payload)
    }

    // ── Active-run bookkeeping (prefs; survives process death) ──
    // sessionId → runId for every run the server may still be finishing.
    // On app start RunController re-attaches from this map: poll status,
    // finalize the bubble, notify. This is what makes turns durable even if
    // the whole app was killed.

    fun activeRunId(sessionId: String): String? =
        prefs.getString("active_run:$sessionId", null)?.takeIf { it.isNotBlank() }

    fun saveActiveRun(sessionId: String, runId: String) {
        prefs.edit().putString("active_run:$sessionId", runId).apply()
    }

    fun clearActiveRun(sessionId: String) {
        prefs.edit().remove("active_run:$sessionId").apply()
    }

    fun sessionsWithActiveRuns(): List<String> =
        prefs.all.keys.filter { it.startsWith("active_run:") }
            .map { it.removePrefix("active_run:") }

    /** Last observed SESSION-total usage per session — the per-turn token
     * delta is (new total - last total); runs report session totals, not
     * per-turn usage like the old chat-completions frame. */
    fun lastUsageTotals(sessionId: String): Pair<Long, Long> =
        prefs.getLong("usage_in:$sessionId", 0L) to prefs.getLong("usage_out:$sessionId", 0L)

    fun saveUsageTotals(sessionId: String, inputTotal: Long, outputTotal: Long) {
        prefs.edit()
            .putLong("usage_in:$sessionId", inputTotal)
            .putLong("usage_out:$sessionId", outputTotal)
            .apply()
    }

    /** Token Optimizer surface for the run path (same learner the legacy
     * stream uses — one verdict per model, no second state machine). */
    fun terseDecision(modelId: String): Boolean =
        terseOptimizer.shouldApply(modelId, isCaveman())

    fun terseObserve(modelId: String, completionTokens: Long, directiveApplied: Boolean) =
        terseOptimizer.observe(modelId, completionTokens, directiveApplied)

    // ─── Session fork (branch this chat from here) ───

    /** POST /api/sessions/{serverId}/fork — the server copies the transcript
     * into a NEW session id we choose (client-side UUID keeps the local id
     * scheme intact). Returns the new server id. */
    suspend fun forkSession(serverSessionId: String, newId: String, title: String): String? =
        withContext(Dispatchers.IO) {
            val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
                ?: return@withContext null
            try {
                val payload = JSONObject().put("id", newId).put("title", title)
                val request = Request.Builder()
                    .url("$baseUrl/api/sessions/$serverSessionId/fork")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()
                client.newCall(request).execute().use { r ->
                    if (!r.isSuccessful) return@use null
                    JSONObject(r.body?.string() ?: return@use null)
                        .optJSONObject("session")?.optString("id", "")?.ifBlank { null }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
        }

    // ─── Cron jobs + skills (server truth for the Settings screens) ───

    suspend fun listJobs(): FetchResult<JSONArray> = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext FetchResult(null, 0)
        try {
            val request = Request.Builder().url("$baseUrl/api/jobs?include_disabled=true").get().build()
            client.newCall(request).execute().use { r ->
                val body = if (r.isSuccessful)
                    runCatching { JSONObject(r.body?.string() ?: "") }.getOrNull()
                else null
                FetchResult(body?.optJSONArray("jobs"), r.code)
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { FetchResult(null, 0) }
    }

    suspend fun jobAction(jobId: String, action: String): Boolean =
        runAction("/api/jobs/$jobId/$action", JSONObject())

    /** POST /api/jobs — returns the gateway error text when the server rejects the job. */
    suspend fun createJob(payload: JSONObject): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext Pair(false, "Not connected to a server")
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/jobs")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(request).execute().use { r ->
                if (r.isSuccessful) return@withContext Pair(true, null)
                val body = runCatching { JSONObject(r.body?.string() ?: "") }.getOrNull()
                val detail = body?.optString("detail").orEmpty().ifBlank {
                    body?.optString("error").orEmpty().ifBlank { body?.optString("message").orEmpty() }
                }
                Pair(false, detail.ifBlank { "Server returned HTTP ${r.code}" })
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            Pair(false, "Could not reach the server")
        }
    }

    suspend fun listSkills(): FetchResult<JSONArray> = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext FetchResult(null, 0)
        // Core /v1/skills first; some releases ship a broken one (e.g. 0.22.2
        // 500s — api_server passes include_editorial to a tool that no longer
        // accepts it). The plugin's /api/mobile/skills enumerates the same
        // catalog itself and is the fallback. The parser below accepts both
        // response shapes (skills|data|items). A definitive 200 (even an
        // empty array) stops the search; only failures move to the next.
        val sources = listOf("/v1/skills", "/api/mobile/skills")
        var status = 0
        for (path in sources) {
            try {
                val found = client
                    .newCall(Request.Builder().url("$baseUrl$path").get().build())
                    .execute().use { r ->
                        if (!r.isSuccessful) {
                            // A rejected key is the real cause even when the
                            // fallback route is also missing — report auth.
                            if (r.code in 401..403) return@withContext FetchResult(null, r.code)
                            status = r.code
                            return@use null
                        }
                        val body = r.body?.string() ?: return@use null
                        val o = JSONObject(body)
                        o.optJSONArray("skills") ?: o.optJSONArray("data") ?: o.optJSONArray("items")
                    }
                if (found != null) return@withContext FetchResult(found, 200)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // Unreachable host / transient IO failure — try the next source.
            }
        }
        FetchResult(null, status)
    }

    // ─── Skills toggle (plugin: /api/mobile/skills/toggle) ───────────
    /** Plugin-only route (no core equivalent): flips a skill's enabled
     *  state in the server's config (skills.disabled). Success = 2xx.
     *  The plugin returns 404 for unknown skills, 400 for essential ones. */
    suspend fun toggleSkill(name: String, enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() } ?: return@withContext false
        try {
            val body = JSONObject().put("name", name).put("enabled", enabled)
            val req = Request.Builder().url("$baseUrl/api/mobile/skills/toggle")
                .put(RequestBody.create("application/json".toMediaType(), body.toString())).build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { false }
    }

    // ─── Hermes update (plugin: /api/mobile/update/*) ───────────
    /** GET /api/mobile/update/check — report-only; wraps `hermes update --check`. */
    /** GET /api/mobile/update/version — instant installed version + sha
     * (no fetch, no CLI): seeds the About row before any check runs. */
    suspend fun updateVersion(): JSONObject? = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext null
        try {
            val request = Request.Builder().url("$baseUrl/api/mobile/update/version").get().build()
            client.newCall(request).execute().use { r ->
                if (!r.isSuccessful) return@use null
                JSONObject(r.body?.string() ?: return@use null).takeIf { it.optBoolean("ok", false) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { null }
    }

    suspend fun updateCheck(fresh: Boolean = false): JSONObject? = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext null
        try {
            val url = "$baseUrl/api/mobile/update/check" + if (fresh) "?fresh=1" else ""
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { r ->
                if (!r.isSuccessful) return@use null
                JSONObject(r.body?.string() ?: return@use null)
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
    }

    /** POST /api/mobile/update/apply — detached `hermes update` + gateway
     * restart on the server. Returns accepted, not completion: the caller
     * re-checks health + update/check to confirm the swap. */
    suspend fun updateApply(): JSONObject? = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext null
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/mobile/update/apply").post("{}".toRequestBody(jsonMediaType))
                .build()
            client.newCall(request).execute().use { r ->
                JSONObject(r.body?.string() ?: return@use null)
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
    }

    // ─── Server-driven slash commands (plugin: /api/mobile/commands) ───

    /** The SAME command set Telegram's setMyCommands renders (core registry +
     * plugin + skill commands). Null when the plugin route is absent (older
     * install) — the app then falls back to its hardcoded list. */
    suspend fun fetchServerCommands(): List<ServerCommand>? = withContext(Dispatchers.IO) {
        val obj = getJson("/api/mobile/commands") ?: return@withContext null
        if (!obj.optBoolean("ok", false)) return@withContext null
        val arr = obj.optJSONArray("commands") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val name = c.optString("name", "")
                if (name.isBlank()) continue
                add(ServerCommand(
                    name = name,
                    description = c.optString("description", ""),
                    category = c.optString("category", ""),
                    argsHint = c.optString("args_hint", ""),
                    source = c.optString("source", "core")
                ))
            }
        }
    }

    /** Expand a skill slash command into the invocation message the gateway
     * injects for Telegram. Returns null for core/unknown commands (the app
     * runs those with its local handlers) — the caller then sends the raw
     * text to the agent as before. */
    suspend fun resolveSkillCommand(command: String, args: String): String? =
        withContext(Dispatchers.IO) {
            val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
                ?: return@withContext null
            try {
                val payload = JSONObject().put("command", command).put("args", args)
                val request = Request.Builder()
                    .url("$baseUrl/api/mobile/command/resolve")
                    .post(payload.toString().toRequestBody(jsonMediaType)).build()
                client.newCall(request).execute().use { r ->
                    if (!r.isSuccessful) return@use null
                    val o = JSONObject(r.body?.string() ?: return@use null)
                    if (!o.optBoolean("ok", false)) null
                    else o.optString("expanded", "").takeIf { it.isNotBlank() }
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
        }

    // ─── List Models ───

    suspend fun listModels(sessionId: String = ""): ModelListResponse? {
        val cfg = config ?: getConfig()
        val baseUrl = cfg?.baseUrl?.takeIf { it.isNotBlank() } ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val url = "$baseUrl/v1/models" + if (sessionId.isNotBlank()) "?session_id=$sessionId" else ""
                val request = Request.Builder().url(url).get().build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body?.string() ?: return@use null
                        // One parser for both plugin formats (bare array /
                        // {models:[...], current}); the OpenAI {data:[...]}
                        // shape has different keys and stays separate.
                        fun parseModels(arr: JSONArray) = (0 until arr.length()).map { i ->
                            val m = arr.getJSONObject(i)
                            ModelInfo(
                                id = m.optString("id", ""),
                                name = m.optString("name", ""),
                                isVision = m.optBoolean("isVision", false),
                                isFree = m.optBoolean("isFree", false),
                                provider = m.optString("provider", ""),
                                baseUrl = m.optString("baseUrl", "")
                            )
                        }
                        var models: List<ModelInfo>? = null
                        var currentModel = ""
                        try {
                            models = parseModels(JSONArray(body))
                        } catch (_: Exception) {
                            val json = JSONObject(body)
                            json.optJSONArray("models")?.let { models = parseModels(it) }
                                ?: json.optJSONArray("data")?.let { dataArr ->
                                    // OpenAI format: {"object": "list", "data": [...]}
                                    models = (0 until dataArr.length()).map { i ->
                                        val m = dataArr.getJSONObject(i)
                                        ModelInfo(
                                            id = m.optString("id", ""),
                                            name = m.optString("id", ""), // Use id as name if no name
                                            isVision = m.optBoolean("is_vision", m.optBoolean("vision", false)),
                                            isFree = false,
                                            provider = m.optString("owned_by", ""),
                                            baseUrl = ""
                                        )
                                    }
                                }
                            currentModel = json.optString("current", "")
                        }
                        val parsed = models
                        if (parsed == null || parsed.isEmpty()) return@use null
                        ModelListResponse(
                            models = parsed,
                            current = currentModel,
                            default = "",
                            provider = ""
                        )
                    } else null
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { null }
        }
    }

    // ─── Model Inventory (same source as the Hermes dashboard/TUI picker) ───
    // GET /api/model/options returns providers[] with slug, name, models[].
    // Groups, ids and the default derive 100% from the response - no
    // hardcoded model names anywhere in this file.
    //
    // PERFORMANCE: the gateway probes the live custom provider on every
    // options request, so the endpoint costs 3-23s (measured on-device).
    // The picker must not pay that per open, so results are cached:
    //   * fresh < 5 min           -> serve cache, zero network
    //   * stale, cache present    -> serve cache NOW, revalidate in background
    //   * expired, no usable send -> one network call, deduped via inflight
    // Model switches / global default changes drop the cache explicitly.
    private val modelCacheTtlMs = 5 * 60 * 1000L
    @Volatile private var modelCache: Pair<Long, ModelListResponse>? = null
    @Volatile private var inflight: kotlinx.coroutines.Deferred<ModelListResponse?>? = null
    /** Background scope for cache revalidation (not tied to any screen). */
    private val ioScope = kotlinx.coroutines.CoroutineScope(
        Dispatchers.IO + kotlinx.coroutines.SupervisorJob())

    suspend fun fetchModelOptions(): ModelListResponse? {
        val cfg = config ?: getConfig()
        val base = cfg?.baseUrl?.takeIf { it.isNotBlank() } ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val builder = Request.Builder().url("$base/api/model/options").get()
                // AuthInterceptor handles Authorization header
                client.newCall(builder.build()).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val json = JSONObject(response.body?.string() ?: return@use null)
                    val current = json.optString("model", "")
                    val currentProvider = json.optString("provider", "")
                    val out = mutableListOf<ModelInfo>()
                    val seenPairs = HashSet<String>()
                    val providers = json.optJSONArray("providers") ?: return@use null
                    for (i in 0 until providers.length()) {
                        val p = providers.optJSONObject(i) ?: continue
                        val slug = p.optString("slug", "")
                        val label = p.optString("name", "").ifBlank { slug }
                        if (label.isBlank()) continue
                        val arr = p.optJSONArray("models") ?: continue
                        for (j in 0 until arr.length()) {
                            val raw = arr.optString(j, "").trim()
                            if (raw.isEmpty()) continue
                            // Server-truth lists can repeat an id within one
                            // provider (FreeLLM "auto" x2 crashed the picker's
                            // LazyColumn with a duplicate key). Skip repeats.
                            val pairKey = slug + "|" + raw
                            if (!seenPairs.add(pairKey)) continue
                            // The request sends provider and model SEPARATELY
                            // (server combines them). Prefixing the id with the
                            // slug here made the server double-prefix colon
                            // slugs: "custom:custom:freellm/qwen..." -> 404.
                            // Bare ids stay bare; slash ids keep their slash.
                            val free = raw.contains(":free", ignoreCase = true) ||
                                raw.contains("-free", ignoreCase = true)
                            out.add(ModelInfo(id = raw, name = raw, isFree = free,
                                provider = label, providerSlug = slug))
                        }
                    }
                    if (out.isEmpty()) return@use null
                    val resp = ModelListResponse(models = out, current = current, default = current, provider = currentProvider)
                    modelCache = System.currentTimeMillis() to resp
                    resp
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { null }
        }
    }

    /** Cached-first model list. Serve the cache instantly whenever one
     * exists; refresh in the background when it aged past the TTL. Only
     * a truly cold start (first open after install) waits for the network
     * — and concurrent cold callers share one in-flight request. */
    suspend fun fetchModelOptionsCached(): ModelListResponse? {
        val cached = modelCache
        val age = cached?.let { System.currentTimeMillis() - it.first } ?: Long.MAX_VALUE
        if (cached != null && age < modelCacheTtlMs) return cached.second
        if (cached != null) {
            // Stale but usable: show it now, swap in the refresh when it lands.
            ioScope.launch { fetchModelOptions()?.let { modelCache = System.currentTimeMillis() to it } }
            return cached.second
        }
        inflight?.takeIf { it.isActive }?.let { return it.await() }
        val d = ioScope.async { fetchModelOptions() }
        inflight = d
        return try { d.await() } finally { inflight = null }
    }

    /** Drop the cached inventory (settings changed elsewhere -> re-probe). */
    fun invalidateModelCache() { modelCache = null }

    // Dynamic server default for sends with no model yet. No hardcoded id.
    suspend fun fetchDefaultModelId(): String {
        val opts = try { fetchModelOptionsCached() } catch (_: Exception) { null }
        if (opts != null) {
            if (opts.current.isNotBlank() && opts.models.any { it.id == opts.current }) return opts.current
            opts.models.firstOrNull()?.let { return it.id }
        }
        throw IOException("No model available - check connection")
    }

    // ─── Keep Computer Awake (platform-generic) ───

    // Protocol gate: app ↔ plugin compatibility is a PROTOCOL handshake,
    // never a version-number match. Plugin publishes `plugin_protocol` (int)
    // on /api/system/status; this app requires >= MIN. Both products ship
    // independent 0.x lines forever; a plugin below MIN shows the update card.
    data class PluginCompat(
        val ok: Boolean,
        val pluginVersion: String,
        val pluginProtocol: Int,
        /** true = plugin too old for this app build */
        val needsUpdate: Boolean,
    )

    data class SystemStatus(
        val os: String,
        val platform: String,
        val python: String,
        val awake: Boolean,
        val awakeMechanism: String?,
        // Plugin identity for the protocol gate. plugin_protocol is absent on
        // plugins older than 0.0.7 — 0 means "legacy", NOT "version 0".
        val pluginVersion: String = "",
        val pluginProtocol: Int = 0
    )

    suspend fun getSystemStatus(): SystemStatus? {
        val baseUrl = config?.baseUrl ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder().url("$baseUrl/api/system/status").get().build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val json = JSONObject(response.body?.string() ?: return@use null)
                        SystemStatus(
                            os = json.optString("os", ""),
                            platform = json.optString("platform", ""),
                            python = json.optString("python", ""),
                            awake = json.optBoolean("awake", false),
                            awakeMechanism = json.optString("awake_mechanism", "")
                                .ifBlank { null }
                                .takeUnless { it == "null" },
                            pluginVersion = json.optString("plugin_version", ""),
                            pluginProtocol = json.optInt("plugin_protocol", 0)
                        )
                    } else null
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { null }
        }
    }

    /** One-shot protocol handshake for the plugin behind `config`.
     * plugin_protocol missing (plugin < 0.0.7) reads as protocol 0 — treated
     * as OK because every feature of those builds predates MIN_PLUGIN_PROTOCOL;
     * a plugin answering BELOW min is a genuine "server too old". */
    suspend fun checkPluginCompat(): PluginCompat? {
        val st = getSystemStatus() ?: return null
        return PluginCompat(
            ok = st.pluginProtocol == 0 || st.pluginProtocol >= MIN_PLUGIN_PROTOCOL,
            pluginVersion = st.pluginVersion,
            pluginProtocol = st.pluginProtocol,
            needsUpdate = st.pluginProtocol > 0 && st.pluginProtocol < MIN_PLUGIN_PROTOCOL,
        )
    }

    suspend fun setSystemAwake(awake: Boolean): String? {
        val baseUrl = config?.baseUrl ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val payload = JSONObject().put("awake", awake)
                val request = Request.Builder()
                    .url("$baseUrl/api/system/awake")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val m = JSONObject(response.body?.string() ?: "{}")
                            .optString("mechanism", "")
                        // org.json quirk: JSON null surfaces as the string "null"
                        if (m.isBlank() || m == "null") null else m
                    } else null
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { null }
        }
    }


    // ─── Session status/source badges (server truth) ───

    /** Fetch the server's per-session status (idle/working/done/error) +
     * source (app/voice/swarm) - the local DB has no such fields. */
    suspend fun fetchServerSessionStatus(): Map<String, Pair<String, String>> {
        val baseUrl = config?.baseUrl ?: return emptyMap()
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder().url("$baseUrl/api/sessions").get().build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use emptyMap()
                    val body = response.body?.string() ?: return@use emptyMap()
                    // api_server wraps the list: {object:"list", data:[...]}
                    val arr = if (body.trimStart().startsWith("[")) JSONArray(body)
                        else JSONObject(body).optJSONArray("data") ?: return@use emptyMap()
                    buildMap {
                        for (i in 0 until arr.length()) {
                            val s = arr.getJSONObject(i)
                            val id = s.optString("id", "")
                            if (id.isNotBlank()) {
                                put(
                                    id,
                                    s.optString("status", "idle") to
                                        s.optString("source", "app")
                                )
                            }
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { emptyMap() }
        }
    }

    /** Full server session list (paginated, capped at 5×200). This is the
     * sync source: every Hermes Desktop / Telegram / CLI / other-device
     * session, not just the ones this phone created. */
    data class ServerSession(
        val id: String,
        val title: String,
        val model: String,
        val source: String,
        val messageCount: Int,
        val startedAtSec: Double,
        val lastActiveSec: Double,
        val archived: Boolean,
        val hidden: Boolean,
    )

    private fun JSONObject.stringOrEmpty(key: String): String {
        val v = opt(key) ?: return ""
        return if (v == JSONObject.NULL) "" else v.toString()
    }

    /** Returns (sessions, complete) — complete=false means the list may be
     * truncated (page cap hit or mid-pagination error), so the caller must
     * NOT purge local sessions missing from it. */
    suspend fun fetchServerSessions(): Pair<List<ServerSession>, Boolean> {
        val baseUrl = config?.baseUrl ?: return emptyList<ServerSession>() to false
        return withContext(Dispatchers.IO) {
            val out = ArrayList<ServerSession>()
            var complete = false
            try {
                var offset = 0
                for (page in 0 until 5) {
                    var stop = false
                    var failed = false
                    val request = Request.Builder()
                        .url("$baseUrl/api/sessions?limit=200&offset=$offset").get().build()
                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) { failed = true; return@use }
                        val json = JSONObject(response.body?.string() ?: run { failed = true; return@use })
                        val arr = json.optJSONArray("data") ?: run { failed = true; return@use }
                        for (i in 0 until arr.length()) {
                            val s = arr.optJSONObject(i) ?: continue
                            val id = s.optString("id", "")
                            if (id.isBlank()) continue
                            out.add(
                                ServerSession(
                                    id = id,
                                    // org.json optString() renders JSON null as
                                    // the literal "null"; a CLI session with no
                                    // title used to show a row titled "null".
                                    title = s.stringOrEmpty("title")
                                        .ifBlank { s.stringOrEmpty("preview").take(60) },
                                    model = s.stringOrEmpty("model"),
                                    source = s.stringOrEmpty("source"),
                                    messageCount = s.optInt("message_count", 0),
                                    startedAtSec = s.optDouble("started_at", 0.0),
                                    lastActiveSec = s.optDouble("last_active", 0.0),
                                    archived = s.optBoolean("archived", false),
                                    hidden = s.optBoolean("hidden", false),
                                )
                            )
                        }
                        if (!json.optBoolean("has_more", false) || arr.length() == 0) {
                            complete = true
                            stop = true
                        }
                    }
                    // A failed page must abort the WHOLE walk: continuing at the
                    // next offset would skip a whole page of sessions, and if a
                    // later page says has_more=false the result would be marked
                    // complete — letting the caller purge live local sessions
                    // that merely fell into the hole. Partial data is fine;
                    // incomplete data marked complete is data loss.
                    if (failed) break
                    if (stop) break
                    offset += 200
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { complete = false }
            out to complete
        }
    }

    /** Last server title sync applied to a session id — lets sync tell
     * "desktop renamed it" (title still == what we last synced in) from
     * "user renamed it on this phone" (diverged → keep local title). */
    fun syncTitleFor(serverId: String): String? =
        prefs.getString("sync_title:$serverId", null)

    fun saveSyncTitle(serverId: String, title: String) {
        prefs.edit().putString("sync_title:$serverId", title).apply()
    }

    fun forgetSyncTitles(predicate: (String) -> Boolean) {
        val ed = prefs.edit()
        for (k in prefs.all.keys.filter { it.startsWith("sync_title:") }) {
            if (predicate(k.removePrefix("sync_title:"))) ed.remove(k)
        }
        ed.apply()
    }

    // ─── Server usage truth (Settings → Usage) ───

    /** Sum real per-session token/message counts from GET /api/sessions
     * (paginated, capped at 5 pages so a huge history can't hang settings).
     * Returns Triple(messages, inputTokens, outputTokens) or null offline. */
    data class ServerUsage(
        val sessions: Int,
        val messages: Int,
        val inputTokens: Long,
        val outputTokens: Long
    )

    suspend fun fetchServerUsage(): ServerUsage? {
        val cfg = config ?: getConfig()
        val base = cfg?.baseUrl?.takeIf { it.isNotBlank() } ?: return null
        return withContext(Dispatchers.IO) {
            try {
                var offset = 0
                var sessions = 0
                var messages = 0
                var tin = 0L
                var tout = 0L
                for (page in 0 until 5) {
                    val url = "$base/api/sessions?limit=200&offset=$offset"
                    val builder = Request.Builder().url(url).get()
                    // AuthInterceptor handles Authorization header
                    client.newCall(builder.build()).execute().use { response ->
                        if (!response.isSuccessful) return@use
                        val json = JSONObject(response.body?.string() ?: return@use)
                        val arr = json.optJSONArray("data") ?: return@use
                        for (i in 0 until arr.length()) {
                            val s = arr.optJSONObject(i) ?: continue
                            sessions++
                            messages += s.optInt("message_count", 0)
                            tin += s.optLong("input_tokens", 0L)
                            tout += s.optLong("output_tokens", 0L)
                        }
                        if (!json.optBoolean("has_more", false) || arr.length() == 0) {
                            offset = -1
                            return@use
                        }
                    }
                    if (offset < 0) break
                    offset += 200
                }
                if (sessions == 0) null else ServerUsage(sessions, messages, tin, tout)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { null }
        }
    }

    // ─── Per-session push channel (response_ready) ───


    // ─── Switch Model (via dedicated endpoint) ───

    /** Switch model for a session (local-only).
     * Direct API has no server-side switch endpoint (POST /v1/models/switch
     * is 404). Model travels per chat request, so switch is local-only.
     * Any non-blank server-advertised id is accepted - no hardcoded list.
     * Returns true to keep the UI toggle functional; the actual model
     * takes effect on the next request via saveModelForSession. */
    suspend fun switchModel(sessionId: String, modelName: String, global: Boolean = false): Boolean {
        if (modelName.isBlank()) return false
        saveModelForSession(sessionId, modelName, "")
        return true
    }

    /** Context window for a model via the plugin's resolver (server truth,
     * cached server-side). providerSlug is e.g. "custom:freellm". Returns
     * null when unknown/offline — the UI hides the meter instead of guessing. */
    /** GET $path as JSON (Bearer auth). Null on any failure. Used by slash
     * commands (/skills, /version) that need server truth. */
    suspend fun getJson(path: String): JSONObject? = withContext(Dispatchers.IO) {
        // Config resolution decrypts prefs; keep it off Main with the call.
        val cfg = config ?: getConfig()
        val base = cfg?.baseUrl?.takeIf { it.isNotBlank() } ?: return@withContext null
        try {
            val builder = Request.Builder().url(base.trimEnd('/') + path).get()
            // AuthInterceptor handles Authorization header
            client.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                JSONObject(resp.body?.string() ?: return@use null)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) { null }
    }

    /** GET $path keeping the HTTP status (501/404 distinguish "plugin too old"
     * from "offline"). Used by optional feature probes like Kanban. */
    suspend fun getJsonResult(path: String): FetchResult<JSONObject> = withContext(Dispatchers.IO) {
        val cfg = config ?: getConfig()
        val base = cfg?.baseUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext FetchResult(null, 0)
        try {
            val builder = Request.Builder().url(base.trimEnd('/') + path).get()
            // AuthInterceptor handles Authorization header
            client.newCall(builder.build()).execute().use { resp ->
                val json = resp.body?.string()?.let { runCatching { JSONObject(it) }.getOrNull() }
                FetchResult(json, resp.code)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) { FetchResult(null, 0) }
    }

    // ─── Kanban (plugin /api/mobile/kanban/*) ───
    // The dedicated Kanban screen talks to the agent's kanban kernel through
    // the mobile plugin. A 501 means the connected agent predates the kernel.

    private fun q(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    suspend fun kanbanMode(): FetchResult<JSONObject> =
        getJsonResult("/api/mobile/kanban/mode")

    suspend fun setKanbanMode(enabled: Boolean): FetchResult<JSONObject> =
        postJsonResult("/api/mobile/kanban/mode", JSONObject().put("enabled", enabled), JsonMethod.PUT)

    suspend fun kanbanBoard(board: String? = null): FetchResult<JSONObject> =
        getJsonResult("/api/mobile/kanban/board" + (board?.takeIf { it.isNotBlank() }?.let { "?board=${q(it)}" } ?: ""))

    suspend fun kanbanBoards(): FetchResult<JSONObject> =
        getJsonResult("/api/mobile/kanban/boards")

    suspend fun kanbanAssignees(board: String? = null): FetchResult<JSONObject> =
        getJsonResult("/api/mobile/kanban/assignees" + (board?.takeIf { it.isNotBlank() }?.let { "?board=${q(it)}" } ?: ""))

    suspend fun kanbanCreateTask(body: JSONObject): FetchResult<JSONObject> =
        postJsonResult("/api/mobile/kanban/tasks", body)

    suspend fun kanbanTask(taskId: String, board: String? = null): FetchResult<JSONObject> =
        getJsonResult("/api/mobile/kanban/tasks/${q(taskId)}" +
            (board?.takeIf { it.isNotBlank() }?.let { "?board=${q(it)}" } ?: ""))

    suspend fun kanbanComment(taskId: String, text: String, board: String? = null): FetchResult<JSONObject> =
        postJsonResult("/api/mobile/kanban/tasks/${q(taskId)}/comments" +
            (board?.takeIf { it.isNotBlank() }?.let { "?board=${q(it)}" } ?: ""),
            JSONObject().put("body", text))

    suspend fun kanbanAction(taskId: String, action: String, extra: JSONObject? = null): FetchResult<JSONObject> {
        val body = (extra ?: JSONObject()).put("action", action)
        return postJsonResult("/api/mobile/kanban/tasks/${q(taskId)}/actions", body)
    }

    suspend fun kanbanEvents(since: Long, board: String? = null, limit: Int = 200): FetchResult<JSONObject> =
        getJsonResult("/api/mobile/kanban/events?since=$since&limit=$limit" +
            (board?.takeIf { it.isNotBlank() }?.let { "&board=${q(it)}" } ?: ""))

    // ─── Swarm configuration (plugin /api/mobile/kanban/swarm*) ───
    // Kanban Swarm v1 is native to the agent but needs host-side setup: a
    // worker profile the dispatcher may spawn, the api_server kanban toolset
    // and kanban.dispatch_in_gateway. The plugin installs that on request, so
    // the phone can re-introduce Swarm mode without a laptop.

    suspend fun swarmStatus(): FetchResult<JSONObject> =
        getJsonResult("/api/mobile/kanban/swarm")

    suspend fun installSwarm(): FetchResult<JSONObject> =
        postJsonResult("/api/mobile/kanban/swarm/install", JSONObject())

    /** POST $path with a JSON body (Bearer auth). Null on any failure;
     * HTTP errors surface the parsed body when it is JSON (the plugin's
     * provider routes return {ok:false,error} on 400/404/500). */
    suspend fun postJson(path: String, body: JSONObject? = null, method: JsonMethod = JsonMethod.POST): JSONObject? =
        postJsonResult(path, body, method).body

    /** Like [postJson] but keeps the HTTP status so callers can map 4xx/5xx to
     * an actionable message (gatewayError) instead of "Could not reach server".
     * Config resolution runs inside IO alongside the network call (ME-5). */
    suspend fun postJsonResult(path: String, body: JSONObject? = null, method: JsonMethod = JsonMethod.POST): FetchResult<JSONObject> =
        withContext(Dispatchers.IO) {
            val cfg = config ?: getConfig()
            val base = cfg?.baseUrl?.takeIf { it.isNotBlank() }
                ?: return@withContext FetchResult(null, 0)
            try {
                val rb = Request.Builder().url(base.trimEnd('/') + path)
                    .header("Content-Type", "application/json")
                // AuthInterceptor handles Authorization header
                val reqBody = body?.toString()?.toRequestBody(jsonMediaType)
                when (method) {
                    // DELETE is genuinely body-less; sending `{}` made some
                    // proxies reject the request before it reached the plugin.
                    JsonMethod.DELETE -> if (reqBody == null) rb.delete() else rb.delete(reqBody)
                    JsonMethod.PATCH -> rb.patch(reqBody ?: "{}".toRequestBody(jsonMediaType))
                    JsonMethod.PUT -> rb.put(reqBody ?: "{}".toRequestBody(jsonMediaType))
                    JsonMethod.POST -> rb.post(reqBody ?: "{}".toRequestBody(jsonMediaType))
                }
                client.newCall(rb.build()).execute().use { resp ->
                    // Parse the body even on 4xx/5xx — plugin routes return
                    // {ok:false,error} there and the status explains the rest.
                    val json = resp.body?.string()?.let { runCatching { JSONObject(it) }.getOrNull() }
                    FetchResult(json, resp.code)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { FetchResult(null, 0) }
        }

    // ─── Model providers (plugin /api/mobile/providers/*) ───
    // CRUD for OpenAI-compatible custom endpoints on the SERVER (desktop
    // config). Keys: plaintext rides one way (app->server .env via key_env);
    // the server only ever returns redacted previews.
    suspend fun providersList(): FetchResult<JSONObject> = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext FetchResult(null, 0)
        try {
            // AuthInterceptor handles Authorization header from secure prefs.
            val builder = Request.Builder().url("$baseUrl/api/mobile/providers").get()
            client.newCall(builder.build())
                .execute().use { r ->
                    FetchResult(
                        if (r.isSuccessful) runCatching { JSONObject(r.body?.string() ?: "") }.getOrNull()
                        else null,
                        r.code
                    )
                }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { FetchResult(null, 0) }
    }
    suspend fun providersSave(body: JSONObject): JSONObject? =
        postJson("/api/mobile/providers", body)
    suspend fun providersDelete(id: String): JSONObject? =
        postJson("/api/mobile/providers/" + java.net.URLEncoder.encode(id, "UTF-8")
            .replace("+", "%20"), method = JsonMethod.DELETE)
    suspend fun providersActivate(id: String): JSONObject? =
        postJson("/api/mobile/providers/" + java.net.URLEncoder.encode(id, "UTF-8")
            .replace("+", "%20") + "/activate", JSONObject())
    suspend fun providersValidate(body: JSONObject): JSONObject? =
        postJson("/api/mobile/providers/validate", body)

    // ─── Agent Profiles (plugin /api/mobile/agent-profiles/*) ───
    // CRUD for agent bot profiles with SOUL.md persistence

    /** GET /api/mobile/agent-profiles — List all configured agent profiles. */
    suspend fun listAgentProfiles(): FetchResult<JSONObject> = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext FetchResult(null, 0)
        try {
            // AuthInterceptor handles Authorization header from secure prefs.
            val builder = Request.Builder().url("$baseUrl/api/mobile/agent-profiles").get()
            client.newCall(builder.build())
                .execute().use { r ->
                    FetchResult(
                        if (r.isSuccessful) runCatching { JSONObject(r.body?.string() ?: "") }.getOrNull()
                        else null,
                        r.code
                    )
                }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { FetchResult(null, 0) }
    }

    /** POST /api/mobile/agent-profiles — Create a new agent profile. */
    suspend fun createAgentProfile(body: JSONObject): FetchResult<JSONObject> =
        postJsonResult("/api/mobile/agent-profiles", body)

    /** GET /api/mobile/agent-profiles/{name} — Get a specific profile. */
    suspend fun getAgentProfile(name: String): JSONObject? =
        getJson("/api/mobile/agent-profiles/" + java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20"))

    /** PATCH /api/mobile/agent-profiles/{name} — Update profile metadata. */
    suspend fun updateAgentProfile(name: String, body: JSONObject): FetchResult<JSONObject> =
        postJsonResult("/api/mobile/agent-profiles/" + java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20"), body, method = JsonMethod.PATCH)

    /** DELETE /api/mobile/agent-profiles/{name} — Delete a profile. */
    suspend fun deleteAgentProfile(name: String): FetchResult<JSONObject> =
        postJsonResult("/api/mobile/agent-profiles/" + java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20"), method = JsonMethod.DELETE)

    /** GET /api/mobile/agent-profiles/active — Get the active/current profile. */
    suspend fun getActiveAgentProfile(): JSONObject? =
        getJson("/api/mobile/agent-profiles/active")

    /** POST /api/mobile/agent-profiles/active — Set the active profile. */
    suspend fun setActiveAgentProfile(body: JSONObject): FetchResult<JSONObject> =
        postJsonResult("/api/mobile/agent-profiles/active", body)

    /** GET /api/mobile/agent-profiles/{name}/soul — Read SOUL.md for a profile. */
    suspend fun getAgentProfileSoul(name: String): JSONObject? =
        getJson("/api/mobile/agent-profiles/" + java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20") + "/soul")

    /** PUT /api/mobile/agent-profiles/{name}/soul — Write SOUL.md for a profile. */
    suspend fun putAgentProfileSoul(name: String, body: JSONObject): FetchResult<JSONObject> =
        postJsonResult("/api/mobile/agent-profiles/" + java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20") + "/soul", body, method = JsonMethod.PUT)

    // ─── Capabilities Inspection (plugin /api/mobile/capabilities/*) ───
    // List plugins, MCP servers, projects, skills

    /** Optional active-profile scope (old servers ignore unknown query keys). */
    internal fun profileQuery(profile: String?): String =
        profile?.trim()?.takeIf { it.isNotBlank() }?.let { "?profile=${q(it)}" } ?: ""

    /** GET /api/mobile/capabilities/plugins — List installed plugins. */
    suspend fun listCapabilitiesPlugins(profile: String? = null): FetchResult<JSONObject> = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext FetchResult(null, 0)
        try {
            // AuthInterceptor handles Authorization header from secure prefs.
            val builder = Request.Builder().url("$baseUrl/api/mobile/capabilities/plugins${profileQuery(profile)}").get()
            client.newCall(builder.build())
                .execute().use { r ->
                    FetchResult(
                        if (r.isSuccessful) runCatching { JSONObject(r.body?.string() ?: "") }.getOrNull()
                        else null,
                        r.code
                    )
                }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { FetchResult(null, 0) }
    }

    /** GET /api/mobile/capabilities/mcp-servers — List MCP servers. */
    suspend fun listCapabilitiesMcpServers(profile: String? = null): FetchResult<JSONObject> = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext FetchResult(null, 0)
        try {
            // AuthInterceptor handles Authorization header from secure prefs.
            val builder = Request.Builder().url("$baseUrl/api/mobile/capabilities/mcp-servers${profileQuery(profile)}").get()
            client.newCall(builder.build())
                .execute().use { r ->
                    FetchResult(
                        if (r.isSuccessful) runCatching { JSONObject(r.body?.string() ?: "") }.getOrNull()
                        else null,
                        r.code
                    )
                }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { FetchResult(null, 0) }
    }

    /** GET /api/mobile/capabilities/projects — List projects. */
    suspend fun listCapabilitiesProjects(profile: String? = null): FetchResult<JSONObject> = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext FetchResult(null, 0)
        try {
            // AuthInterceptor handles Authorization header from secure prefs.
            val builder = Request.Builder().url("$baseUrl/api/mobile/capabilities/projects${profileQuery(profile)}").get()
            client.newCall(builder.build())
                .execute().use { r ->
                    FetchResult(
                        if (r.isSuccessful) runCatching { JSONObject(r.body?.string() ?: "") }.getOrNull()
                        else null,
                        r.code
                    )
                }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { FetchResult(null, 0) }
    }

    /** GET /api/mobile/capabilities/skills — List skills with enabled state. */
    suspend fun listCapabilitiesSkills(profile: String? = null): FetchResult<JSONObject> = withContext(Dispatchers.IO) {
        val baseUrl = (config ?: getConfig())?.baseUrl?.takeIf { it.isNotBlank() }
            ?: return@withContext FetchResult(null, 0)
        try {
            // AuthInterceptor handles Authorization header from secure prefs.
            val builder = Request.Builder().url("$baseUrl/api/mobile/capabilities/skills${profileQuery(profile)}").get()
            client.newCall(builder.build())
                .execute().use { r ->
                    FetchResult(
                        if (r.isSuccessful) runCatching { JSONObject(r.body?.string() ?: "") }.getOrNull()
                        else null,
                        r.code
                    )
                }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { FetchResult(null, 0) }
    }

    /** GET /api/mobile/capabilities/all — Get all capabilities in one call. */
    suspend fun getAllCapabilities(profile: String? = null): JSONObject? =
        getJson("/api/mobile/capabilities/all${profileQuery(profile)}")

    /** GET /api/mobile/learning/graph — host-owned learning graph, read-only.
     *  404/503 is reported by the caller as "not supported by this agent". */
    suspend fun getLearningGraph(profile: String? = null): FetchResult<JSONObject> =
        getJsonResult("/api/mobile/learning/graph${profileQuery(profile)}")

    /** Live server-side context fill for a session (active-row token sum;
     * accurate even after a compression rotation while the app was away).
     * Returns 0 when unknown (older gateway without the route). */
    suspend fun fetchContextUsage(localSessionId: String): Long {
        val sid = serverIdFor(localSessionId) ?: localSessionId
        val json = getJson("/api/mobile/context-usage?session_id=" +
            java.net.URLEncoder.encode(sid, "UTF-8"))
        return json?.optLong("last_prompt_tokens", 0L) ?: 0L
    }

    suspend fun fetchContextWindow(modelId: String, providerSlug: String?): Long {
        if (modelId.isBlank()) return 0L
        val base = config?.baseUrl?.takeIf { it.isNotBlank() } ?: return 0L
        return withContext(Dispatchers.IO) {
            try {
                val url = "$base/api/mobile/context-window?model=" +
                    java.net.URLEncoder.encode(modelId, "UTF-8") +
                    "&provider=" + java.net.URLEncoder.encode(providerSlug ?: "", "UTF-8")
                // AuthInterceptor handles Authorization header from secure prefs.
                val builder = Request.Builder().url(url).get()
                client.newCall(builder.build()).execute().use { response ->
                    if (!response.isSuccessful) return@use 0L
                    val json = JSONObject(response.body?.string() ?: return@use 0L)
                    json.optLong("context_length", 0L)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) { 0L }
        }
    }

    // ─── Archive flag (server-side; verified contract: PATCH accepts
    // {"archived":bool}, returns the session, and an archived row drops
    // out of GET /api/sessions) ───

    suspend fun setSessionArchived(serverId: String, archived: Boolean): Boolean {
        val baseUrl = config?.baseUrl ?: return false
        return withContext(Dispatchers.IO) {
            try {
                val body = org.json.JSONObject().put("archived", archived).toString()
                    .toRequestBody("application/json".toMediaType())
                val request = Request.Builder()
                    .url("$baseUrl/api/sessions/$serverId")
                    .patch(body)
                    .build()
                client.newCall(request).execute().use { it.isSuccessful }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }
    }

    // ─── Delete Session (server-side) ───

    suspend fun deleteSession(sessionId: String): Boolean {
        val baseUrl = config?.baseUrl ?: return false
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder()
                    .url("$baseUrl/api/sessions/$sessionId")
                    .delete()
                    .build()
                val response = client.newCall(request).execute()
                // 404 = already gone server-side: same end state, so treat
                // it as success — otherwise the caller keeps a tombstone
                // forever and re-tries on every launch.
                response.use { it.isSuccessful || it.code == 404 }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }
    }

    /**
     * Fetch a session's messages from the server (source of truth).
     * Returns list of {role, content, timestamp} or null on failure.
     * Used to repair a last response lost to an interrupted stream.
     */
    /** GET /api/sessions/{id} — tiny meta row (message_count etc). Cheap
     * change-detector for the catch-up poll: only fetch the full transcript
     * when the server count actually moves. */
    suspend fun fetchSessionMessageCount(sessionId: String): Int? = withContext(Dispatchers.IO) {
        val baseUrl = config?.baseUrl ?: return@withContext null
        try {
            val request = Request.Builder()
                .url("$baseUrl/api/sessions/$sessionId").get().build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                JSONObject(resp.body?.string() ?: return@withContext null)
                    .optJSONObject("session")?.optInt("message_count", -1)
                    ?.takeIf { it >= 0 }
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { null }
    }

    /** One page of a session transcript. [nextCursor] walks older rows;
     * [hasMore] is false when the gateway says the transcript start is reached. */
    data class MessagesPage(
        val messages: List<JSONObject>,
        val nextCursor: String?,
        val hasMore: Boolean,
    )

    suspend fun fetchSessionMessagesPage(
        sessionId: String,
        beforeCursor: String? = null,
        limit: Int = 200,
    ): MessagesPage? {
        val baseUrl = (config ?: getConfig())?.baseUrl ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val url = "$baseUrl/api/sessions/$sessionId/messages".toHttpUrlOrNull()
                    ?.newBuilder()
                    ?.addQueryParameter("order", "latest")
                    ?.addQueryParameter("limit", limit.toString())
                    ?.addQueryParameter("include_compacted", "true")
                    ?.apply {
                        if (!beforeCursor.isNullOrBlank()) {
                            addQueryParameter("before_cursor", beforeCursor)
                        }
                    }
                    ?.build() ?: return@withContext null
                val request = Request.Builder().url(url).get().build()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val body = resp.body?.string() ?: return@withContext null
                    val trimmed = body.trimStart()
                    if (trimmed.startsWith("[")) {
                        // Legacy bare-array servers have no pagination envelope.
                        val arr = JSONArray(body)
                        val rows = buildList {
                            for (i in 0 until arr.length()) {
                                arr.optJSONObject(i)?.let { add(it) }
                            }
                        }
                        return@withContext MessagesPage(rows, null, false)
                    }
                    val json = JSONObject(body)
                    val arr = json.optJSONArray("data") ?: return@withContext null
                    val rows = buildList {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { add(it) }
                        }
                    }
                    val pagination = json.optJSONObject("pagination")
                    val nextCursor = pagination?.let { p ->
                        if (p.has("next_cursor") && !p.isNull("next_cursor")) {
                            p.optString("next_cursor").takeIf { it.isNotBlank() }
                        } else null
                    }
                    val hasMore = pagination?.optBoolean("has_more", false) == true &&
                        nextCursor != null
                    MessagesPage(rows, nextCursor, hasMore)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    /** Latest page only. Kept for callers that just need recent rows. */
    suspend fun fetchSessionMessages(sessionId: String): List<JSONObject>? =
        fetchSessionMessagesPage(sessionId)?.messages

    // ─── Diag log upload (production support) ───
    // Ships the on-device diag.log to the bridge, which stores it under
    // STORE_PATH/logs/ for the user/maintainer to pull for analysis.
    suspend fun uploadDiagLog(device: String, version: String, log: String): Boolean {
        val baseUrl = config?.baseUrl ?: return false
        return withContext(Dispatchers.IO) {
            try {
                val body = JSONObject().apply {
                    put("device", device)
                    put("version", version)
                    put("log", log)
                }.toString()
                val request = Request.Builder()
                    .url("$baseUrl/api/diag/log")
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(request).execute().use { it.isSuccessful }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }
    }

    /** Text-to-Speech (hermes-mobile-plugin plugin route: /api/audio/speak).
     * Default: Indian English female voice (edge-tts). Pass a different
     * voice (e.g. "en-IN-PrabhatNeural" male) for variety.
     * The voice parameter maps to the plugin's `profile` field. */
    suspend fun textToSpeech(text: String, voice: String = "en-IN-NeerjaNeural"): ByteArray? {
        val baseUrl = config?.baseUrl ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val payload = JSONObject().apply {
                    put("text", text)
                    if (voice.isNotBlank()) put("profile", voice)
                }
                val request = Request.Builder()
                    .url("$baseUrl/api/audio/speak")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@use null
                    }
                    val body = resp.body?.string() ?: return@use null
                    val dataUrl = JSONObject(body).optString("data_url", "")
                    if (dataUrl.isBlank()) null
                    else {
                        // data_url is "data:<mime>;base64,<...>"
                        val b64 = dataUrl.substringAfter("base64,")
                        android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    // ─── File Upload ───

    suspend fun uploadFile(file: java.io.File, fileName: String, mimeType: String, sessionId: String = ""): Pair<String, String>? {
        // (relative download URL, absolute server path) — the path rides the
        // media note so the agent can read the file directly (Telegram parity).
        val baseUrl = config?.baseUrl ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val body = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("file", fileName, file.asRequestBody(mimeType.toMediaTypeOrNull()))
                    .build()
                // hermes-mobile-plugin plugin route: /api/audio/upload?session_id=<sid>
                // -> {url:"/api/audio/download/<sid>/<stored>", path:"..."}. The URL is
                // relative; bubbles resolve it against baseUrl on display.
                val urlBuilder = ("$baseUrl/api/audio/upload").toHttpUrlOrNull()?.newBuilder()?.apply {
                    if (sessionId.isNotBlank()) addQueryParameter("session_id", sessionId)
                }
                val request = Request.Builder()
                    .url(urlBuilder?.build() ?: return@withContext null)
                    .post(body)
                    .build()
                // AuthInterceptor handles the Authorization header.
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val json = JSONObject(response.body?.string() ?: "{}")
                        val url = json.optString("url").takeIf { it.isNotEmpty() }
                        val path = json.optString("path")
                        url?.let { it to path }
                    } else {
                        null
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    /** Download a session attachment (e.g. /uploads/...) as raw bytes.
     * Telegram-style: tapping a media/file bubble downloads it - the same
     * AuthInterceptor attaches the Bearer token automatically. Returns null
     * on any failure. */
    suspend fun downloadAttachment(relUrl: String): ByteArray? {
        val baseUrl = config?.baseUrl ?: return null
        val url = if (relUrl.startsWith("http")) {
            // Absolute URLs come from message content (server/peer data).
            // Only fetch same-origin so a crafted bubble can't point the
            // phone at an arbitrary host.
            val target = relUrl.toHttpUrlOrNull()
            val base = baseUrl.toHttpUrlOrNull()
            if (target == null || base == null || target.host != base.host) return null
            relUrl
        } else baseUrl.trimEnd('/') + relUrl
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder().url(url).get().build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    // Never stream an unbounded body into heap: a wrong (or
                    // hostile) content-length beyond the gateway's own 25 MB
                    // cap is a guaranteed OOM. Declared OR streamed, refuse.
                    val declared = response.body?.contentLength() ?: -1L
                    if (declared > MAX_ATTACHMENT_DOWNLOAD_BYTES) return@use null
                    val bytes = response.body?.bytes() ?: return@use null
                    if (bytes.size > MAX_ATTACHMENT_DOWNLOAD_BYTES) null else bytes
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    // ── Audio STT / TTS (hermes-mobile-plugin plugin routes) ──────────────

    suspend fun transcribeAudio(audioB64: String, mimeType: String = "audio/wav", model: String? = null): String {
        val baseUrl = config?.baseUrl ?: throw RuntimeException("Not connected")
        val url = "$baseUrl/api/audio/transcribe"
        val requestJson = JSONObject()
        requestJson.put("audio_b64", audioB64)
        requestJson.put("mime_type", mimeType)
        if (model != null && model.isNotEmpty()) {
            requestJson.put("model", model)
        }
        val payload = requestJson.toString()
        return withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                if (!resp.isSuccessful) {
                    throw RuntimeException("Transcribe HTTP ${resp.code}: $body")
                }
                val responseJson = JSONObject(body)
                if (!responseJson.optBoolean("ok", false)) {
                    throw RuntimeException("Transcribe: ${responseJson.optString("error", "unknown")}")
                }
                responseJson.optString("text", "")
            }
        }
    }

    suspend fun speakText(text: String, model: String? = null): String {
        val baseUrl = config?.baseUrl ?: throw RuntimeException("Not connected")
        val url = "$baseUrl/api/audio/speak"
        val requestJson = JSONObject()
        requestJson.put("text", text)
        // The plugin's /api/audio/speak contract names the TTS voice "profile".
        if (model != null && model.isNotEmpty()) {
            requestJson.put("profile", model)
        }
        val payload = requestJson.toString()
        return withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                if (!resp.isSuccessful) {
                    throw RuntimeException("Speak HTTP ${resp.code}: $body")
                }
                val responseJson = JSONObject(body)
                if (!responseJson.optBoolean("ok", false)) {
                    throw RuntimeException("Speak: ${responseJson.optString("error", "unknown")}")
                }
                val dataUrl = responseJson.optString("data_url", "")
                if (dataUrl.isEmpty()) throw RuntimeException("Speak: no audio returned")
                dataUrl
            }
        }
    }
}

/** A slash command as the gateway reports it: core/plugin/skill tier,
 * the description the Telegram menu shows, and an arg hint so the app
 * can tell "runs now" from "needs <arg>". */
data class ServerCommand(
    val name: String,
    val description: String,
    val category: String,
    val argsHint: String,
    val source: String
)
