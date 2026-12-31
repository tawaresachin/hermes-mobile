package com.hermes.mobile.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AuthFailure(val status: Int = 401, val at: Long = System.currentTimeMillis())

/**
 * Process-wide signal that the gateway rejected the stored credential.
 * Emitted only on HTTP 401 from the configured gateway; cleared when the
 * server accepts a request again or the user dismisses the banner.
 */
object AuthEvents {
    private val _failure = MutableStateFlow<AuthFailure?>(null)
    val failure: StateFlow<AuthFailure?> = _failure.asStateFlow()

    @Synchronized
    fun report401() {
        if (_failure.value == null) _failure.value = AuthFailure()
    }

    @Synchronized
    fun clear() {
        if (_failure.value != null) _failure.value = null
    }
}
