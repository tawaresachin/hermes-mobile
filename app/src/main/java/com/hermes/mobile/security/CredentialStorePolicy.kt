package com.hermes.mobile.security

/** Where a stored credential should be read from. */
enum class CredentialStoreDecision {
    READ_ENCRYPTED,
    READ_LEGACY_READ_ONLY,
    SESSION_ONLY,
    MIGRATE_TO_ENCRYPTED,
}

/** Where a new credential may be written; plain prefs is never a destination. */
enum class CredentialWriteDestination { ENCRYPTED, SESSION_MEMORY }

/**
 * Pure credential-store decision helper shared by AuthInterceptor and
 * HermesApiService so their migration behavior cannot diverge.
 */
object CredentialStorePolicy {
    fun decide(
        encryptedAvailable: Boolean,
        legacyPlainPresent: Boolean,
        hasLegacyCredential: Boolean,
    ): CredentialStoreDecision = when {
        encryptedAvailable && legacyPlainPresent && hasLegacyCredential ->
            CredentialStoreDecision.MIGRATE_TO_ENCRYPTED
        encryptedAvailable -> CredentialStoreDecision.READ_ENCRYPTED
        legacyPlainPresent && hasLegacyCredential -> CredentialStoreDecision.READ_LEGACY_READ_ONLY
        else -> CredentialStoreDecision.SESSION_ONLY
    }

    fun writeDestination(encryptedAvailable: Boolean): CredentialWriteDestination =
        if (encryptedAvailable) CredentialWriteDestination.ENCRYPTED
        else CredentialWriteDestination.SESSION_MEMORY
}

/** Process-local credentials used only when encrypted storage is unavailable. */
object SessionCredentials {
    @Volatile var apiKey: String = ""
    @Volatile var deviceToken: String = ""
    @Volatile var setupToken: String = ""

    fun update(apiKey: String, deviceToken: String, setupToken: String) {
        this.apiKey = apiKey
        this.deviceToken = deviceToken
        this.setupToken = setupToken
    }

    fun clear() {
        apiKey = ""
        deviceToken = ""
        setupToken = ""
    }
}
