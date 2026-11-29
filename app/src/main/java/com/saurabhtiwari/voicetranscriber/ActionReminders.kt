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
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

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
            actionId.hashCode(),
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_meeting_workspace)
            .setContentTitle("Meeting action due")
            .setContentText(actionText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(actionText))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        return try {
            NotificationManagerCompat.from(applicationContext)
                .notify(actionId.hashCode(), notification)
            Result.success()
        } catch (_: SecurityException) {
            Result.success()
        }
    }

    companion object {
        const val KEY_ACTION_ID = "action_id"
        const val KEY_TEXT = "action_text"
        private const val CHANNEL_ID = "meeting_action_reminders"

        fun schedule(context: Context, action: WorkspaceActionItem) {
            val workName = "meeting-action-reminder-${action.id}"
            if (action.status != "open" || action.dueDate.isNullOrBlank()) {
                WorkManager.getInstance(context).cancelUniqueWork(workName)
                return
            }
            val due = runCatching {
                LocalDate.parse(action.dueDate)
                    .atTime(LocalTime.of(9, 0))
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
            }.getOrNull() ?: return
            val delay = (due.toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(0L)
            val request = OneTimeWorkRequestBuilder<ActionReminderWorker>()
                .setInputData(
                    workDataOf(
                        KEY_ACTION_ID to action.id,
                        KEY_TEXT to action.text
                    )
                )
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                workName,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancel(context: Context, actionId: String) {
            WorkManager.getInstance(context).cancelUniqueWork("meeting-action-reminder-$actionId")
        }
    }
}
