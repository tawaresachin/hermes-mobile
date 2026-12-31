package com.hermes.mobile.security

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager

/**
 * Opt-in app lock preference and authenticator availability. The lock is off
 * by default, so updating the app never changes existing behavior.
 */
object AppLock {
    private const val PREFS = "app_lock"
    private const val KEY_ENABLED = "enabled"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    /** Biometric or device credential auth is usable on this device. */
    fun canAuthenticate(context: Context): Boolean {
        val manager = BiometricManager.from(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            ) == BiometricManager.BIOMETRIC_SUCCESS
        }
        val biometric = manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        ) == BiometricManager.BIOMETRIC_SUCCESS
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return biometric || keyguard?.isDeviceSecure == true
    }
}

/** Pure lock policy shared by notification paths and JVM tests. */
object LockPolicy {
    const val VISIBILITY_PRIVATE = 0
    const val VISIBILITY_SECRET = -1

    fun visibilityFor(lockEnabled: Boolean): Int =
        if (lockEnabled) VISIBILITY_SECRET else VISIBILITY_PRIVATE

    fun allowReplyAction(lockEnabled: Boolean, hasTarget: Boolean): Boolean =
        !lockEnabled && hasTarget

    fun allowNotificationActions(lockEnabled: Boolean): Boolean = !lockEnabled

    fun ignoreReplyReceiver(lockEnabled: Boolean): Boolean = lockEnabled
}
