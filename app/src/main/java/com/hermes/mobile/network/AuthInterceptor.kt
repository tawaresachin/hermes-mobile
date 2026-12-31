package com.hermes.mobile.network

import android.content.Context
import android.content.SharedPreferences
import com.hermes.mobile.DiagLog
import com.hermes.mobile.security.CredentialStoreDecision
import com.hermes.mobile.security.CredentialStorePolicy
import com.hermes.mobile.security.SessionCredentials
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
        private const val KEY_SETUP_TOKEN = "setup_token"
        private const val KEY_DEVICE_TOKEN = "device_token"
        private const val DEVICE_TOKENS_NAME = "hermes_device_tokens"

        /** Pick the single credential to send: device token first, static
         * gateway key as fallback. Blank values count as absent. */
        internal fun bearerFor(deviceToken: String?, apiKey: String?): String? = when {
            !deviceToken.isNullOrBlank() -> deviceToken
            !apiKey.isNullOrBlank() -> apiKey
            else -> null
        }

        /** Pick the credential for the store decision returned by
         * [CredentialStorePolicy]. Legacy plaintext is only read while the
         * encrypted store is unavailable; session-only uses process memory. */
        internal fun credentialFor(
            decision: CredentialStoreDecision,
            encryptedDeviceToken: String?,
            encryptedApiKey: String?,
            legacyDeviceToken: String?,
            legacyApiKey: String?,
            sessionDeviceToken: String?,
            sessionApiKey: String?,
        ): String? = when (decision) {
            CredentialStoreDecision.READ_ENCRYPTED,
            CredentialStoreDecision.MIGRATE_TO_ENCRYPTED ->
                bearerFor(encryptedDeviceToken, encryptedApiKey)
            CredentialStoreDecision.READ_LEGACY_READ_ONLY ->
                bearerFor(legacyDeviceToken, legacyApiKey)
            CredentialStoreDecision.SESSION_ONLY ->
                bearerFor(sessionDeviceToken, sessionApiKey)
        }
    }

    /** Cached encrypted store. Building EncryptedSharedPreferences means a
     * KeyStore master-key derivation + full prefs-file decrypt EVERY time —
     * this runs on every HTTP request (including every Coil image load).
     * SharedPreferences instances are internally thread-safe and live-view
     * updates, so one cached instance stays correct after pairing/logout.
     * The API key is cached in memory and refreshed on logout/pairing. */
    @Volatile
    private var encryptedPrefs: SharedPreferences? = null
    @Volatile
    private var isEncryptionAvailable: Boolean = false
    @Volatile
    private var encryptionFailureReason: String? = null

    init {
        loadSecurePrefs()
    }

    /** Load encrypted preferences; null means session-only storage. */
    private fun loadSecurePrefs() {
        try {
            encryptedPrefs = com.hermes.mobile.security.SecurePrefs.getEncryptedOrNull(context, SECURE_PREFS_NAME)
            isEncryptionAvailable = encryptedPrefs != null
            if (!isEncryptionAvailable) {
                encryptionFailureReason = com.hermes.mobile.security.SecurePrefs.encryptionStatus.value
                    .let { if (it is com.hermes.mobile.security.SecurePrefs.EncryptionStatus.Unavailable) it.reason else "unavailable" }
                DiagLog.w("SEC", "Secure encryption unavailable, credentials stay in memory: $encryptionFailureReason")
            }
        } catch (e: Exception) {
            encryptedPrefs = null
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

    /** In-memory credential cache. Refreshed when pairing/logout changes the
     * store, not on every request. */
    @Volatile
    private var cachedCredential: String? = null
    @Volatile
    private var credentialLoaded: Boolean = false

    /** Force-refresh the in-memory key cache. Called on pairing
     * and logout so the next request uses fresh credentials. */
    fun refreshKeyCache() {
        cachedCredential = null
        credentialLoaded = false
    }

    /** Read the credential via [CredentialStorePolicy]: encrypted store when
     * available (migrating a legacy plain copy once), read-only legacy
     * plaintext while encryption is unavailable, otherwise process memory. */
    private fun readCredential(): String? {
        if (credentialLoaded) return cachedCredential
        val encrypted = encryptedPrefs
        val legacyPlain = com.hermes.mobile.security.SecurePrefs.legacyPlain(context, PREFS_NAME)
        val legacySecure = if (encrypted == null) {
            com.hermes.mobile.security.SecurePrefs.legacyPlain(context, SECURE_PREFS_NAME)
        } else {
            null
        }
        val legacyKey = (legacySecure?.getString(KEY_API_KEY, null)?.takeIf { it.isNotBlank() }
            ?: legacyPlain.getString(KEY_API_KEY, null)).orEmpty()
        val legacyDeviceToken = legacySecure?.getString(KEY_DEVICE_TOKEN, null)
        val legacyPresent = legacyKey.isNotBlank() ||
            legacyDeviceToken?.isNotBlank() == true ||
            legacyPlain.contains(KEY_API_KEY) || legacyPlain.contains(KEY_SETUP_TOKEN) ||
            legacySecure?.contains(KEY_API_KEY) == true || legacySecure?.contains(KEY_DEVICE_TOKEN) == true
        val decision = CredentialStorePolicy.decide(
            encryptedAvailable = encrypted != null,
            legacyPlainPresent = legacyPresent,
            hasLegacyCredential = legacyKey.isNotBlank() || legacyDeviceToken?.isNotBlank() == true,
        )
        var encryptedKey = encrypted?.getString(KEY_API_KEY, null)
        val encryptedDeviceToken = encrypted?.getString(KEY_DEVICE_TOKEN, null)
        if (decision == CredentialStoreDecision.MIGRATE_TO_ENCRYPTED && encrypted != null) {
            val migrated = migrateLegacyPlain(encrypted, legacyPlain)
            encryptedKey = encrypted.getString(KEY_API_KEY, null)?.takeIf { it.isNotBlank() }
                ?: legacyKey
            if (!migrated && encryptedKey.isNullOrBlank()) encryptedKey = null
        }
        cachedCredential = credentialFor(
            decision = decision,
            encryptedDeviceToken = encryptedDeviceToken,
            encryptedApiKey = encryptedKey,
            legacyDeviceToken = legacyDeviceToken,
            legacyApiKey = legacyKey,
            sessionDeviceToken = SessionCredentials.deviceToken,
            sessionApiKey = SessionCredentials.apiKey,
        )
        credentialLoaded = true
        return cachedCredential
    }

    /** Move the old plaintext api_key/setup_token into encrypted storage, and
     * scrub the plain copy only after the encrypted write succeeds. */
    private fun migrateLegacyPlain(encrypted: SharedPreferences, legacy: SharedPreferences): Boolean {
        val legacyKey = legacy.getString(KEY_API_KEY, "") ?: ""
        val legacySetup = legacy.getString(KEY_SETUP_TOKEN, "") ?: ""
        if (legacyKey.isEmpty() && legacySetup.isEmpty()) return true
        val editor = encrypted.edit()
        if (encrypted.getString(KEY_API_KEY, "").isNullOrEmpty() && legacyKey.isNotEmpty()) {
            editor.putString(KEY_API_KEY, legacyKey)
        }
        if (encrypted.getString(KEY_SETUP_TOKEN, "").isNullOrEmpty() && legacySetup.isNotEmpty()) {
            editor.putString(KEY_SETUP_TOKEN, legacySetup)
        }
        if (!editor.commit()) return false
        legacy.edit().remove(KEY_API_KEY).remove(KEY_SETUP_TOKEN).apply()
        return true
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
        val scheme = originalRequest.url.scheme.lowercase()
        // Pairing validates the host, but a config can reach prefs by other
        // paths. Enforce the same private-host rule at the HTTP choke point so
        // a bearer token or SOUL body never rides cleartext (or ws://) to a
        // public host.
        if ((scheme == "http" || scheme == "ws") &&
            !ServerHostGuard.isTrustedHttpHost(originalRequest.url.host)
        ) {
            throw IOException("Cleartext gateway traffic is limited to private hosts")
        }

        // M4: Try device token first (paired device), fall back to API key (unpaired/gateway key)
        val baseHost = configuredHost()
        val sameServer = baseHost != null &&
            originalRequest.url.host.equals(baseHost, ignoreCase = true)

        // Get the auth token via the shared credential-store policy
        val authToken = readCredential()
        val explicitAuth = originalRequest.header("Authorization")

        val response = if (sameServer && explicitAuth != null) {
            // Caller-supplied gateway-key header (e.g. device management routes
            // that require gateway scope even when a device token is present).
            chain.proceed(originalRequest)
        } else if (authToken != null && sameServer) {
            val authenticatedRequest = originalRequest.newBuilder()
                .header("Authorization", "Bearer $authToken")
                .build()
            chain.proceed(authenticatedRequest)
        } else {
            chain.proceed(originalRequest)
        }
        if (sameServer) {
            if (response.code == 401) AuthEvents.report401()
            else if (response.isSuccessful) AuthEvents.clear()
        }
        return response
    }
}
