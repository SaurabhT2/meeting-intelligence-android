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
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

internal data class ActionReminderOccurrence(
    val leadDays: Int,
    val fireAt: Instant
)

/** Mirrors the user's server-owned reminder preferences for Android's local fallback channel. */
internal object ActionReminderSchedule {
    val supportedLeadDays = setOf(0, 1, 2, 3, 7)

    fun occurrences(
        action: WorkspaceActionItem,
        prefs: NotificationPrefs,
        now: Instant
    ): List<ActionReminderOccurrence> {
        if (!prefs.remindersEnabled || prefs.pushEnabled || action.status != "open") return emptyList()
        val dueDate = action.dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return emptyList()
        val zone = runCatching { ZoneId.of(prefs.timezone) }.getOrElse { ZoneId.of("UTC") }
        return prefs.reminderLeadDays.distinct()
            .filter { it in supportedLeadDays }
            .sortedDescending()
            .mapNotNull { leadDays ->
                val fireAt = dueDate.minusDays(leadDays.toLong())
                    .atTime(LocalTime.of(9, 0))
                    .atZone(zone)
                    .toInstant()
                if (fireAt.isBefore(now)) null else ActionReminderOccurrence(leadDays, fireAt)
            }
    }
}

class ActionReminderWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }
        if (!NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) {
            return Result.success()
        }

        val actionText = inputData.getString(KEY_TEXT)?.takeIf { it.isNotBlank() }
            ?: return Result.failure()
        val actionId = inputData.getString(KEY_ACTION_ID).orEmpty()
        val leadDays = inputData.getInt(KEY_LEAD_DAYS, 0)
        val notificationId = inputData.getString(KEY_NOTIFICATION_ID).orEmpty().ifBlank { actionId }
        val channelManager = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            channelManager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Action reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "Reminders for open Meeting Intelligence actions." }
            )
        }
        val openApp = PendingIntent.getActivity(
            applicationContext,
            notificationId.hashCode(),
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (leadDays == 0) "Meeting action due" else "Meeting action due in $leadDays day${if (leadDays == 1) "" else "s"}"
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_meeting_workspace)
            .setContentTitle(title)
            .setContentText(actionText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(actionText))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        return try {
            NotificationManagerCompat.from(applicationContext)
                .notify(notificationId.hashCode(), notification)
            Result.success()
        } catch (_: SecurityException) {
            Result.success()
        }
    }

    companion object {
        const val KEY_ACTION_ID = "action_id"
        const val KEY_TEXT = "action_text"
        private const val KEY_LEAD_DAYS = "lead_days"
        private const val KEY_NOTIFICATION_ID = "notification_id"
        private const val CHANNEL_ID = "meeting_action_reminders"
        private const val LEGACY_WORK_PREFIX = "meeting-action-reminder-"

        private fun workName(actionId: String, leadDays: Int) =
            "$LEGACY_WORK_PREFIX$actionId-$leadDays"

        fun schedule(
            context: Context,
            action: WorkspaceActionItem,
            prefs: NotificationPrefs,
            now: Instant = Instant.now()
        ) {
            cancel(context, action.id)
            ActionReminderSchedule.occurrences(action, prefs, now).forEach { occurrence ->
                val notificationId = "${action.id}:${occurrence.leadDays}"
                val delay = (occurrence.fireAt.toEpochMilli() - now.toEpochMilli()).coerceAtLeast(0L)
                val request = OneTimeWorkRequestBuilder<ActionReminderWorker>()
                    .setInputData(
                        workDataOf(
                            KEY_ACTION_ID to action.id,
                            KEY_TEXT to action.text,
                            KEY_LEAD_DAYS to occurrence.leadDays,
                            KEY_NOTIFICATION_ID to notificationId
                        )
                    )
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork(
                    workName(action.id, occurrence.leadDays),
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            }
        }

        fun cancel(context: Context, actionId: String) {
            val workManager = WorkManager.getInstance(context)
            // Cancel the pre-preferences work name as well as all supported lead-time schedules.
            workManager.cancelUniqueWork("$LEGACY_WORK_PREFIX$actionId")
            ActionReminderSchedule.supportedLeadDays.forEach { leadDays ->
                workManager.cancelUniqueWork(workName(actionId, leadDays))
            }
        }
    }
}
