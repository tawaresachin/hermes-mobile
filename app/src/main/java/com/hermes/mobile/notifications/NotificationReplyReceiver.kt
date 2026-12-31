package com.hermes.mobile.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.hermes.mobile.data.local.SessionDao
import com.hermes.mobile.data.runs.RunController
import com.hermes.mobile.network.HermesApiService
import com.hermes.mobile.security.AppLock
import com.hermes.mobile.security.LockPolicy
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles the "Reply" action on a finished-turn notification. The reply goes
 * only to the session and server captured when that notification was posted.
 */
@AndroidEntryPoint
class NotificationReplyReceiver : BroadcastReceiver() {
    @Inject lateinit var runController: RunController
    @Inject lateinit var api: HermesApiService
    @Inject lateinit var sessionDao: SessionDao

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_REPLY) return
        val app = context.applicationContext
        if (LockPolicy.ignoreReplyReceiver(AppLock.isEnabled(app))) return
        val sessionId = intent.getStringExtra(ResponseWatcherService.EXTRA_SESSION_ID).orEmpty()
        val capturedBaseUrl = intent.getStringExtra(ResponseWatcherService.EXTRA_BASE_URL).orEmpty()
        if (sessionId.isBlank()) return
        val raw = RemoteInput.getResultsFromIntent(intent)
            ?.getCharSequence(NotificationReply.KEY)
        val text = NotificationReply.clean(raw)
        if (text == null) {
            ResponseWatcherService.notifyReplyFailed(app, sessionId, "Reply was empty or too long.")
            return
        }
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val currentBaseUrl = api.getConfig()?.baseUrl?.takeIf { it.isNotBlank() } ?: api.getBaseUrl()
                if (!NotificationReply.serverMatches(capturedBaseUrl, currentBaseUrl)) {
                    ResponseWatcherService.notifyReplyFailed(app, sessionId, "The active server changed before the reply was sent.")
                    return@launch
                }
                if (sessionDao.getSessionById(sessionId) == null) {
                    ResponseWatcherService.notifyReplyFailed(app, sessionId, "That chat no longer exists.")
                    return@launch
                }
                if (runController.isBusy(sessionId)) {
                    ResponseWatcherService.notifyReplyFailed(app, sessionId, "Hermes is already working in that chat.")
                    return@launch
                }
                ResponseWatcherService.notifyReplyAccepted(app, sessionId)
                runController.startTurn(
                    sessionId = sessionId,
                    query = text,
                    model = api.savedModelForSession(sessionId).orEmpty(),
                    provider = api.savedModelSlugForSession(sessionId).takeIf { it.isNotBlank() },
                    onAdmitError = { reason ->
                        ResponseWatcherService.notifyReplyFailed(app, sessionId, reason)
                    }
                )
            } catch (e: Exception) {
                ResponseWatcherService.notifyReplyFailed(app, sessionId, e.message ?: "Could not start the reply.")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REPLY = "com.hermes.mobile.ACTION_NOTIFICATION_REPLY"
    }
}
