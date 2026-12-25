package com.hermes.mobile.network

import android.content.Context
import com.hermes.mobile.DiagLog
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OkHttp interceptor that attaches device tokens or API key to every request.
 * M4: Device tokens (per-device auth) take priority over gateway API key.
 * Hermes Agent uses simple Bearer token auth (API_SERVER_KEY or device tokens).
 */
@Singleton
class AuthInterceptor @Inject constructor(
    @ApplicationContext private val context: Context
) : Interceptor {

    companion object {
        private const val PREFS_NAME = "hermes_config"
        private const val SECURE_PREFS_NAME = "hermes_config_secure"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_DEVICE_TOKEN = "device_token"
        private const val DEVICE_TOKENS_NAME = "hermes_device_tokens"

        /** Pick the single credential to send: device token first, static
         * gateway key as fallback. Blank values count as absent. */
        internal fun bearerFor(deviceToken: String?, apiKey: String?): String? = when {
            !deviceToken.isNullOrBlank() -> deviceToken
            !apiKey.isNullOrBlank() -> apiKey
            else -> null
        }
    }

    /** Cached encrypted store. Building EncryptedSharedPreferences means a
     * KeyStore master-key derivation + full prefs-file decrypt EVERY time —
     * this runs on every HTTP request (including every Coil image load).
     * SharedPreferences instances are internally thread-safe and live-view
     * updates, so one cached instance stays correct after pairing/logout.
     * The API key is cached in memory and refreshed on logout/pairing. */
    @Volatile
    private var securePrefsResult: com.hermes.mobile.security.SecurePrefs.Result? = null
    @Volatile
    private var isEncryptionAvailable: Boolean = false
    @Volatile
    private var encryptionFailureReason: String? = null

    init {
        loadSecurePrefs()
    }

    /** Load secure preferences and report encryption status. */
    private fun loadSecurePrefs() {
        try {
            securePrefsResult = com.hermes.mobile.security.SecurePrefs.get(context, SECURE_PREFS_NAME)
            isEncryptionAvailable = securePrefsResult?.isEncrypted ?: false
            encryptionFailureReason = securePrefsResult?.failureReason
            if (!isEncryptionAvailable) {
                // Warn about plaintext storage - the key is sensitive
                DiagLog.w("SEC", "SecurePrefs using plaintext storage: $encryptionFailureReason")
            }
        } catch (e: Exception) {
            isEncryptionAvailable = false
            encryptionFailureReason = "${e.javaClass.simpleName}: ${e.message}"
            DiagLog.e("SEC", "Failed to initialize SecurePrefs: ${e.message}")
        }
    }

    /** Check if encryption is available for secure key storage.
     * Returns true when API key and device tokens are AES256-GCM encrypted.
     * Returns false when using plaintext fallback (MIUI/Xiaomi, legacy install, etc.).
     * The Settings screen should warn the user when this returns false.
     */
    fun isEncryptionAvailable(): Boolean = isEncryptionAvailable

    /** Get the reason why encryption is not available, if applicable.
     * Returns null when encryption is working, or a reason string when using plaintext.
     */
    fun getEncryptionFailureReason(): String? = encryptionFailureReason

    /** In-memory key cache. Refreshed when updateApiKey() is called
     * (pairing/logout), not on every request. Also caches device tokens. */
    @Volatile
    private var cachedApiKey: String? = null
    @Volatile
    private var cachedDeviceToken: String? = null
    @Volatile
    private var loadedDeviceToken: Boolean = false

    /** Force-refresh the in-memory key cache. Called on pairing
     * and logout so the next request uses fresh credentials. */
    fun refreshKeyCache() {
        cachedApiKey = null
        cachedDeviceToken = null
        loadedDeviceToken = false
    }

    /** Read the API key from secure storage. No plaintext fallback -
     * if key is not found in encrypted prefs, it will be blank. */
    private fun readApiKey(): String {
        if (cachedApiKey == null) {
            val apiKey = securePrefsResult?.prefs?.getString(KEY_API_KEY, "") ?: ""
            cachedApiKey = apiKey
        }
        return cachedApiKey ?: ""
    }

    /** Read per-device token from secure storage. Returns null if
     * not paired (M4). */
    private fun readDeviceToken(): String? {
        if (!loadedDeviceToken) {
            cachedDeviceToken = securePrefsResult?.prefs?.getString(KEY_DEVICE_TOKEN, null)
            loadedDeviceToken = true
        }
        return cachedDeviceToken
    }

    /** Host of the configured gateway. The Bearer key is only ever sent
     * there: message content can contain absolute URLs, and an unconditional
     * header would hand the key to whatever host that URL names. */
    private fun configuredHost(): String? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("base_url", "") ?: return null
        if (raw.isBlank()) return null
        return try {
            java.net.URI(raw).host?.lowercase()
        } catch (_: Exception) { null }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        // Pairing validates the host, but a config can reach prefs by other
        // paths. Enforce the same private-host rule at the HTTP choke point so
        // a bearer token or SOUL body never rides cleartext to a public host.
        if (originalRequest.url.scheme.equals("http", ignoreCase = true) &&
            !ServerHostGuard.isTrustedHttpHost(originalRequest.url.host)
        ) {
            throw IOException("Cleartext gateway traffic is limited to private hosts")
        }

        // M4: Try device token first (paired device), fall back to API key (unpaired/gateway key)
        val baseHost = configuredHost()
        val sameServer = baseHost != null &&
            originalRequest.url.host.equals(baseHost, ignoreCase = true)

        // Get the auth token: device token takes priority over API key
        val authToken = bearerFor(readDeviceToken(), readApiKey())

        // Only send auth token when we KNOW the configured host
        return if (authToken != null && sameServer) {
            val authenticatedRequest = originalRequest.newBuilder()
                .header("Authorization", "Bearer $authToken")
                .build()
            chain.proceed(authenticatedRequest)
        } else {
            chain.proceed(originalRequest)
        }
    }
}
