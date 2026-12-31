package com.hermes.mobile.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.hermes.mobile.MainActivity
import com.hermes.mobile.R
import com.hermes.mobile.security.AppLock
import com.hermes.mobile.security.LockPolicy

/**
 * Foreground service that runs while a response is generating.
 *
 * Two jobs:
 * 1. Raise the process to foreground priority so MIUI/Android don't kill
 *    the app mid-generation when the user backgrounds it.
 * 2. When the stream completes while the app is NOT in the foreground,
 *    post a "Response ready" notification (tap → opens the session).
 *
 * TELEGRAM-STYLE: the notification shows the Hermes circle logo as the
 * notification avatar and uses MessagingStyle — the user's message and
 * Hermes's reply appear as stacked chat bubbles, exactly like a Telegram
 * notification. No progress bar, no "working…" chrome — just the logo
 * and the message stack.
 *
 * No FCM, no server changes — purely local, powered by the existing
 * stream lifecycle in HermesRepository.sendMessage.
 */
class ResponseWatcherService : Service() {

    private var startedAt = 0L
    private var currentSession = ""
    private var currentQuery = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        currentSession = intent?.getStringExtra(EXTRA_SESSION_ID).orEmpty()
        currentQuery = intent?.getStringExtra(EXTRA_QUERY).orEmpty()
        startedAt = SystemClock.elapsedRealtime()
        startForeground(NOTIF_ID_ONGOING, ongoingNotification())
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        // Cleanly stop the foreground service; notification is dismissible
        stopForeground(true)
        super.onDestroy()
    }

    private fun hermesPerson(): Person {
        val avatar: Bitmap? = try {
            BitmapFactory.decodeResource(resources, R.drawable.hermes_logo_circle)
        } catch (_: Exception) { null }
        return Person.Builder()
            .setName("Hermes")
            .setIcon(if (avatar != null) androidx.core.graphics.drawable.IconCompat.createWithBitmap(avatar) else null)
            .setBot(true)
            .build()
    }

    private fun ongoingNotification(): Notification {
            val pi = tapIntent(currentSession)
            val now = System.currentTimeMillis()
            // TELEGRAM-STYLE: no "typing..." notification in the shade.
            // Only the ready reply is shown (see notifyReady). This avoids
            // the zombie notification that can't be swiped away.
            // We still need a foreground service for priority, but with a
            // minimal, dismissible notification.
            return NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.hermes_notif_icon)
                .setLargeIcon(hermesAvatarBitmap())
                .setColor(0xFF0088CC.toInt())
                .setContentTitle("Hermes")
                .setContentText("Generating response…")
                .setSubText(if (currentQuery.isNotBlank()) "Re: " + currentQuery.replace("\n", " ").take(60) + "…" else null)
                .setOngoing(false)
                .setOnlyAlertOnce(true)
                .setWhen(now)
                .setShowWhen(true)
                .setVisibility(LockPolicy.visibilityFor(AppLock.isEnabled(this)))
                .setContentIntent(pi)
                .build()
        }

    private fun hermesAvatarBitmap(): Bitmap? {
        return try {
            BitmapFactory.decodeResource(resources, R.drawable.hermes_logo_circle)
        } catch (_: Exception) { null }
    }

    private fun tapIntent(sessionId: String): PendingIntent {
        val open = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_SESSION_ID, sessionId)
        }
        return PendingIntent.getActivity(
            this, 0, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val CHANNEL_ID = "agent_responses"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_QUERY = "query"
        const val EXTRA_BASE_URL = "base_url"
        // Approval notification action buttons (see notifyApproval): each button
        // broadcasts ACTION_APPROVAL_CHOICE carrying the session + the choice.
        const val ACTION_APPROVAL_CHOICE = "com.hermes.mobile.ACTION_APPROVAL_CHOICE"
        const val EXTRA_RUN_ID = "run_id"
        const val EXTRA_REQUEST_ID = "request_id"
        const val EXTRA_CHOICE = "choice"
        // ONE id for both states: the ready reply REPLACES the ongoing
        // "is typing…" notification in place. Two ids left the typing
        // notification visible on top of the reply (user bug report).
        private const val NOTIF_ID_ONGOING = 1001
        // The ready reply must OUTLIVE the foreground service: onDestroy calls
        // stopForeground(true), which removes NOTIF_ID_ONGOING by id. Posting
        // the reply there made it flash and disappear the instant stop() ran.
        private const val NOTIF_ID_READY = 1003
        // "Reply sent" status while a notification-reply turn is running —
        // separate id so the new turn starting does not cancel it.
        private const val NOTIF_ID_REPLY_STATUS = 1004
        // Approval prompts are a SEPARATE row: they must survive the typing
        // notification being replaced and outlive the reply (the decision is
        // still pending after the run finishes or fails).
        const val NOTIF_ID_APPROVAL = 1002

        /** Set the moment a ready notification replaces the ongoing one —
         * the ticker stops re-posting "is typing…" over the reply. */
        @Volatile
        private var readyPosted = false

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Agent responses",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply { description = "Notifies when Hermes finishes a response in the background" }
                )
            }
        }

        fun start(context: Context, sessionId: String, query: String = "") {
            if (sessionId.isBlank()) return
            readyPosted = false
            ensureChannel(context)
            // A new turn supersedes an untapped reply from the previous one.
            runCatching { NotificationManagerCompat.from(context).cancel(NOTIF_ID_READY) }
            val intent = Intent(context, ResponseWatcherService::class.java)
                .putExtra(EXTRA_SESSION_ID, sessionId)
                .putExtra(EXTRA_QUERY, query)
            // Android 12+: startForegroundService from the background throws
            // ForegroundServiceStartNotAllowedException and force-closes the
            // app — the auto-recover path re-adopted a waiting_for_approval
            // turn from the background. When backgrounded the service can't
            // start anyway; notifyReady/notifyApproval post the notification
            // without it, so skip instead of crashing.
            if (!AppForeground.isForeground) return
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Android rejected the foreground start (battery policy,
                // background launch restriction) — never crash the app.
            }
        }

        /** Stream finished (or failed). Stop the watcher; if the app is
         *  backgrounded, REPLACE the ongoing notification with the reply
         *  (same id — no stale "is typing…" bubble left behind). */
        fun notifyReady(context: Context, sessionId: String, preview: String, query: String = "", baseUrl: String = "") {
            if (AppForeground.isForeground) {
                runCatching { NotificationManagerCompat.from(context).cancel(NOTIF_ID_READY) }
                runCatching { NotificationManagerCompat.from(context).cancel(NOTIF_ID_REPLY_STATUS) }
                return
            }
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
            ensureChannel(context)
            val pi = PendingIntent.getActivity(
                context, 1,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(EXTRA_SESSION_ID, sessionId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val avatar: Bitmap? = try {
                BitmapFactory.decodeResource(context.resources, R.drawable.hermes_logo_circle)
            } catch (_: Exception) { null }
            val hermes = Person.Builder()
                .setName("Hermes")
                .setIcon(if (avatar != null) androidx.core.graphics.drawable.IconCompat.createWithBitmap(avatar) else null)
                .setBot(true)
                .build()
            val text = preview.lineSequence().firstOrNull()?.take(120) ?: "Tap to open"
            val now = System.currentTimeMillis()
            // Telegram-style stacked bubbles: the user's message + Hermes's
            // reply, under the Hermes logo + conversation title + timestamp.
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                // The ACTUAL Hermes logo (same as the ongoing notification) —
                // the shade shows the real girl image, Telegram-contact style.
                .setSmallIcon(R.drawable.hermes_notif_icon)
                .setLargeIcon(avatar)
                .setColor(0xFF0088CC.toInt())
                .setContentTitle("Hermes")
                .setContentText(text)
                // Chat text must not surface over a secure lockscreen; when
                // app lock is on, hide notification content entirely.
                .setVisibility(LockPolicy.visibilityFor(AppLock.isEnabled(context)))
                .setSubText(if (query.isNotBlank()) "Re: " + query.replace("\n", " ").take(60) + "\u2026" else null)
                .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setWhen(now)
                .setShowWhen(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
            if (LockPolicy.allowReplyAction(
                    AppLock.isEnabled(context),
                    sessionId.isNotBlank() && baseUrl.isNotBlank(),
                )
            ) {
                val remoteInput = RemoteInput.Builder(NotificationReply.KEY).setLabel("Reply").build()
                val replyPi = PendingIntent.getBroadcast(
                    context, 20 + (sessionId.hashCode() and 0xFFFF),
                    Intent(context, NotificationReplyReceiver::class.java).apply {
                        action = NotificationReplyReceiver.ACTION_REPLY
                        putExtra(EXTRA_SESSION_ID, sessionId)
                        putExtra(EXTRA_BASE_URL, baseUrl)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                )
                builder.addAction(
                    NotificationCompat.Action.Builder(0, "Reply", replyPi)
                        .addRemoteInput(remoteInput)
                        .setAllowGeneratedReplies(true)
                        .build()
                )
            }
            val notif = builder.build()
            // Stop the ticker BEFORE posting the reply so it can't overwrite
            // it, then replace the ongoing notification IN PLACE (same id).
            readyPosted = true
            // Wakes the screen briefly on phones that allow it; never
            // throws when the app is restricted (MIUI battery saver).
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            try {
                if (pm?.isInteractive == false) {
                    pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK, "hermes:ready")
                        .apply { acquire(1500) }
                }
            } catch (_: Exception) { }
            try {
                NotificationManagerCompat.from(context).notify(NOTIF_ID_READY, notif)
            } catch (_: SecurityException) { }
            runCatching { NotificationManagerCompat.from(context).cancel(NOTIF_ID_REPLY_STATUS) }
        }

        /** Direct reply accepted: show a running row until the reply is ready. */
        fun notifyReplyAccepted(context: Context, sessionId: String) {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
            ensureChannel(context)
            readyPosted = true
            val pi = PendingIntent.getActivity(
                context, 3,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(EXTRA_SESSION_ID, sessionId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.hermes_notif_icon)
                .setColor(0xFF0088CC.toInt())
                .setContentTitle("Hermes")
                .setContentText("Reply sent")
                .setVisibility(LockPolicy.visibilityFor(AppLock.isEnabled(context)))
                .setOngoing(false)
                .setOnlyAlertOnce(true)
                .setContentIntent(pi)
                .build()
            try { NotificationManagerCompat.from(context).notify(NOTIF_ID_REPLY_STATUS, notif) } catch (_: SecurityException) { }
        }

        /** Direct reply could not start — never drop it silently. */
        fun notifyReplyFailed(context: Context, sessionId: String, reason: String) {
            runCatching { NotificationManagerCompat.from(context).cancel(NOTIF_ID_REPLY_STATUS) }
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
            ensureChannel(context)
            val pi = PendingIntent.getActivity(
                context, 4,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(EXTRA_SESSION_ID, sessionId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.hermes_notif_icon)
                .setColor(0xFFFF3B30.toInt())
                .setContentTitle("Reply not sent")
                .setContentText(reason)
                .setVisibility(LockPolicy.visibilityFor(AppLock.isEnabled(context)))
                .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            try { NotificationManagerCompat.from(context).notify(NOTIF_ID_READY, notif) } catch (_: SecurityException) { }
        }

        /** Drop the foreground service (success, failure, retry, cancel). */
        fun stop(context: Context) {
            runCatching { NotificationManagerCompat.from(context).cancel(NOTIF_ID_REPLY_STATUS) }
            context.stopService(Intent(context, ResponseWatcherService::class.java))
        }

        /** A tool call is waiting for the user's Approve/Deny decision.
         * The phone's core job (Codex/Devin pattern): wake the user with the
         * exact command; tapping opens the session where the approval card
         * lives. Separate id — never replaces the ongoing "typing" row.
         *
         * Action buttons mirror the chat session's approval card: up to
         * THREE notification actions (Android's hard cap) from the run's
         * server choice set; each fires [ACTION_APPROVAL_CHOICE], handled
         * by the Hilt receiver that resolves through RunController (or the
         * API directly after process death, when no live turn exists). */
        fun notifyApproval(context: Context, sessionId: String, command: String, description: String,
                          choices: List<String> = listOf("once", "deny"),
                          runId: String = "", requestId: String = "") {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
            ensureChannel(context)
            val pi = PendingIntent.getActivity(
                context, 2,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(EXTRA_SESSION_ID, sessionId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val avatar: Bitmap? = try {
                BitmapFactory.decodeResource(context.resources, R.drawable.hermes_logo_circle)
            } catch (_: Exception) { null }
            // Buttons mirror the chat approval card (server's choice set, in order).
            // Android caps a notification at 3 actions — keep the FIRST three
            // (server order: once/session/always/deny), deny is the last element
            // so it survives the cap for any 4-choice set.
            val shown = choices.take(3) + (choices.drop(3).takeLast(1).filter { "deny" == it })
            .distinct().take(3)
            val label = { c: String -> mapOf(
                "once" to "Once", "session" to "Session",
                "always" to "Always", "deny" to "Deny")[c] ?: c.replaceFirstChar { it.uppercase() } }
            val lockEnabled = AppLock.isEnabled(context)
            val actions = if (!LockPolicy.allowNotificationActions(lockEnabled)) emptyList() else shown.map { c ->
                val extra = Intent(ACTION_APPROVAL_CHOICE).apply {
                    setPackage(context.packageName)
                    putExtra(EXTRA_SESSION_ID, sessionId)
                    putExtra(EXTRA_RUN_ID, runId)
                    putExtra(EXTRA_REQUEST_ID, requestId)
                    putExtra(EXTRA_CHOICE, c)
                }
                NotificationCompat.Action(
                    0, label(c),
                    PendingIntent.getBroadcast(context, c.hashCode(), extra,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                )
            }
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.hermes_notif_icon)
                .setLargeIcon(avatar)
                .setColor(0xFFE5A100.toInt())
                .setContentTitle("Hermes needs your approval")
                .setContentText(command.take(120).ifBlank { description.take(120) })
                .setVisibility(LockPolicy.visibilityFor(AppLock.isEnabled(context)))
                .setStyle(NotificationCompat.BigTextStyle()
                    .bigText(listOf(command, description).filter { it.isNotBlank() }.joinToString("\n")))
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pi)
                .apply { actions.forEach { addAction(it) } }
                .build()
            try {
                NotificationManagerCompat.from(context).notify(NOTIF_ID_APPROVAL, notif)
            } catch (_: SecurityException) { }
        }
    }
}

/** Tracks whether the app is in the foreground (started/stopped
 *  activities) — the notifier only pings when the user is away. */
object AppForeground {
    @Volatile var isForeground: Boolean = true
        private set
    // 0 = no activity started yet. onActivityStarted() is the first thing to
    // touch this object, so a non-zero seed makes the first `stop` land at 1
    // and the app never reports background — which silently kills notifications.
    private val started = java.util.concurrent.atomic.AtomicInteger(0)

    fun onActivityStarted() {
        started.incrementAndGet()
        isForeground = true
    }

    fun onActivityStopped() {
        val count = started.decrementAndGet().coerceAtLeast(0)
        if (count == 0) isForeground = false
    }
}
