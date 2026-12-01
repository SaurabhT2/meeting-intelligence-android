package com.saurabhtiwari.voicetranscriber

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * P5-12: FCM push delivery for Android.
 *
 * Push is only active when the build contains a Firebase configuration (`app/google-services.json`,
 * supplied by CI or the developer and never committed). Without it [PushRegistrar.isAvailable] is
 * false, the settings switch explains why, and nothing here touches the network.
 */
internal class PushRegistrationStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("meeting_workspace_push", Context.MODE_PRIVATE)

    var subscriptionId: String?
        get() = prefs.getString("subscription_id", null)
        set(value) = prefs.edit().apply { if (value == null) remove("subscription_id") else putString("subscription_id", value) }.apply()

    var token: String?
        get() = prefs.getString("fcm_token", null)
        set(value) = prefs.edit().apply { if (value == null) remove("fcm_token") else putString("fcm_token", value) }.apply()

    fun clear() = prefs.edit().clear().apply()
}

object PushRegistrar {
    /** True only when Firebase was initialised from a bundled google-services.json. */
    fun isAvailable(context: Context): Boolean =
        runCatching { FirebaseApp.getApps(context.applicationContext).isNotEmpty() }.getOrDefault(false)

    private suspend fun fetchToken(): String = suspendCancellableCoroutine { continuation ->
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            val token = task.result
            when {
                task.isSuccessful && !token.isNullOrBlank() -> continuation.resume(token)
                else -> continuation.resumeWithException(
                    task.exception ?: IllegalStateException("Firebase returned no push token.")
                )
            }
        }
    }

    /** Registers (or refreshes) this device. Safe to call repeatedly; the API upserts on endpoint. */
    suspend fun enable(context: Context, backend: WorkspaceBackend) {
        check(isAvailable(context)) { "Push notifications are not configured in this build." }
        val store = PushRegistrationStore(context)
        val token = fetchToken()
        if (store.token == token && store.subscriptionId != null) return
        val previous = store.subscriptionId
        val id = backend.registerPushSubscription(token, "${Build.MANUFACTURER} ${Build.MODEL}".trim())
        store.token = token
        store.subscriptionId = id
        // A rotated token creates a new subscription row; retire the stale one.
        if (previous != null && previous != id) runCatching { backend.deletePushSubscription(previous) }
    }

    suspend fun disable(context: Context, backend: WorkspaceBackend) {
        val store = PushRegistrationStore(context)
        store.subscriptionId?.let { backend.deletePushSubscription(it) }
        store.clear()
    }

    /** Called by [WhisperMessagingService] when FCM rotates the token. */
    suspend fun onTokenRotated(context: Context, backend: WorkspaceBackend, newToken: String) {
        val store = PushRegistrationStore(context)
        if (store.subscriptionId == null) return // push not enabled by the user
        val previous = store.subscriptionId
        val id = backend.registerPushSubscription(newToken, "${Build.MANUFACTURER} ${Build.MODEL}".trim())
        store.token = newToken
        store.subscriptionId = id
        if (previous != null && previous != id) runCatching { backend.deletePushSubscription(previous) }
    }
}

/** Shared notification posting for push messages. Mirrors the permission rules of [ActionReminderWorker]. */
internal object ReminderNotifications {
    private const val CHANNEL_ID = "meeting_action_reminders"

    fun post(context: Context, key: String, title: String, text: String) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Action reminders", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Reminders for open Meeting Intelligence actions." }
            )
        }
        val openApp = PendingIntent.getActivity(
            context,
            key.hashCode(),
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_meeting_workspace)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(key.hashCode(), notification)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the call; nothing to show.
        }
    }
}

/**
 * Receives FCM data messages. The API sends data-only messages so this callback always runs and the
 * app controls presentation. Message payload contract: `title`, `body`, optional `notification_id`.
 */
class WhisperMessagingService : FirebaseMessagingService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        val context = applicationContext
        scope.launch {
            runCatching { PushRegistrar.onTokenRotated(context, WorkspaceServices.from(context).backend, token) }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val (title, body) = Phase5Rules.pushNotificationText(message.data) ?: return
        ReminderNotifications.post(
            applicationContext,
            key = message.data["notification_id"] ?: message.messageId ?: "$title|$body",
            title = title,
            text = body
        )
    }
}
