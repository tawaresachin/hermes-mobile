package com.hermes.mobile.security

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.hermes.mobile.DiagLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Encrypted SharedPreferences for SECRETS ONLY (auth tokens, device
 * credentials). Values are AES256-GCM encrypted at rest.
 *
 * MIUI/Xiaomi safety: EncryptedSharedPreferences can throw during startup
 * on some ROMs (key store failures). We catch Throwable and fall back to
 * plain MODE_PRIVATE so the app NEVER crashes — a degraded-but-working
 * store beats a crash. New installs get full encryption; devices where
 * encryption is unavailable get the plain fallback.
 *
 * When encryption is NOT available, the caller should be notified so it can
 * warn the user about insecure storage.
 */
object SecurePrefs {

    /** Prefs name used for the auto-paired device account credentials. */
    const val DEVICE_PREFS = "hermes_device"

    /** Global warning callback for plaintext fallback (set by AuthInterceptor). */
    private var plaintextWarningCallback: ((String) -> Unit)? = null

    /**
     * Set the callback that will be invoked when plaintext fallback is used.
     * This should be called once at app startup from the Application class.
     */
    fun setPlaintextWarningCallback(callback: (String) -> Unit) {
        plaintextWarningCallback = callback
    }

    /**
     * Result wrapper that indicates whether encryption succeeded.
     */
    data class Result(
        val prefs: SharedPreferences,
        val isEncrypted: Boolean,
        val failureReason: String? = null
    )

    /** Mutable state for encryption availability (observed by Settings). */
    private val _encryptionStatus = MutableStateFlow<EncryptionStatus>(EncryptionStatus.Available)

    /** Public state flow that Settings can observe for encryption status. */
    val encryptionStatus: StateFlow<EncryptionStatus> = _encryptionStatus.asStateFlow()

    /** Encrypted storage status. */
    sealed class EncryptionStatus {
        object Available : EncryptionStatus() {
            override fun toString() = "Available"
        }
        data class Unavailable(val reason: String) : EncryptionStatus() {
            override fun toString() = "Unavailable: $reason"
        }
    }

    /**
     * Get secure preferences, noting whether they are encrypted.
     *
     * @param context Application context
     * @param name Preferences file name
     * @return Result containing the SharedPreferences and encryption status
     */
    fun get(context: Context, name: String): Result {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            val prefs = EncryptedSharedPreferences.create(
                context,
                name,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            // Update state flow to indicate encryption is available
            _encryptionStatus.value = EncryptionStatus.Available
            Result(prefs, isEncrypted = true)
        } catch (t: Exception) {
            // MIUI/Xiaomi key-store failure or a pre-existing plain file —
            // never let crypto break the app. Return the reason so callers can
            // warn users about insecure plaintext storage.
            val reason = "${t.javaClass.simpleName}: ${t.message}"
            val plainPrefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            // Notify via callback so UI can show warning to user
            plaintextWarningCallback?.invoke("Secure storage failed: $reason. Using plaintext.")
            // Update state flow to indicate encryption is unavailable
            _encryptionStatus.value = EncryptionStatus.Unavailable(reason)
            Result(
                prefs = plainPrefs,
                isEncrypted = false,
                failureReason = reason
            )
        }
    }

    /**
     * Encrypted-only accessor: returns null when the keystore or crypto
     * fails instead of silently handing back plain MODE_PRIVATE prefs.
     * Callers keep the credential in memory for this session and warn the
     * user; nothing new is ever written to plaintext storage.
     */
    fun getEncryptedOrNull(context: Context, name: String): SharedPreferences? {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            val prefs = EncryptedSharedPreferences.create(
                context,
                name,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            _encryptionStatus.value = EncryptionStatus.Available
            prefs
        } catch (t: Exception) {
            val reason = "${t.javaClass.simpleName}: ${t.message}"
            try {
                DiagLog.w(
                    "SEC",
                    "EncryptedSharedPreferences unavailable for '$name' — refusing plaintext fallback: $reason"
                )
            } catch (_: Exception) {}
            _encryptionStatus.value = EncryptionStatus.Unavailable(reason)
            null
        }
    }

    /** Legacy plain store used only to read old pairings for migration. */
    fun legacyPlain(context: Context, name: String): SharedPreferences =
        context.getSharedPreferences(name, Context.MODE_PRIVATE)

    /**
     * Legacy method for backward compatibility. Use [getEncryptedOrNull]
     * (or [get] if a plaintext fallback is explicitly acceptable).
     */
    fun getLegacy(context: Context, name: String): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                name,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (t: Throwable) {
            // MIUI/Xiaomi key-store failure or a pre-existing plain file —
            // never let crypto break the app. Flag the downgrade so a
            // maintainer sees it in the diag log instead of it being silent.
            try {
                DiagLog.w(
                    "SEC",
                    "EncryptedSharedPreferences unavailable for '$name' — plain fallback: ${t.javaClass.simpleName}: ${t.message}"
                )
            } catch (_: Exception) {}
            context.getSharedPreferences(name, Context.MODE_PRIVATE)
        }
    }
}
