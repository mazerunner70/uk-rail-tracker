package com.ukrailtracker.localtimetable.alerts

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ukrailtracker.localtimetable.MainActivity
import com.ukrailtracker.localtimetable.R
import com.ukrailtracker.localtimetable.domain.alerts.LocalJourneyAlert

/**
 * Posts local notifications for Epic 4 (`SCRUM-112` / Story 4.1):
 * - Approaching destination (3, 2, 1 min)
 * - Platform change (boarded & watched services)
 * - Delay increase (Fibonacci buckets: 2, 3, 5, 8, 13, 21… min)
 */
class LocalJourneyAlertNotifier(
    context: Context,
) {
    private val appContext = context.applicationContext

    fun notify(alert: LocalJourneyAlert) {
        ensureChannel()
        val (id, title, text) = when (alert) {
            is LocalJourneyAlert.ApproachingDestination -> Triple(
                ID_APPROACHING_BASE + alert.minutesAway,
                "Approaching ${alert.destinationCrs}",
                "${alert.minutesAway} min away from your destination",
            )
            is LocalJourneyAlert.PlatformChanged -> Triple(
                ID_PLATFORM_CHANGE_BASE + alert.serviceGuid.hashCode().and(0x0fff),
                "Platform changed",
                "Now Platform ${alert.toPlatform} (was ${alert.fromPlatform})",
            )
            is LocalJourneyAlert.DelayIncreased -> Triple(
                ID_DELAY_INCREASE_BASE + alert.serviceGuid.hashCode().and(0x0fff),
                "Delay increased",
                "Running ${alert.delayMinutes} min late",
            )
        }

        val openHomeIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            id,
            openHomeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(appContext).notify(id, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS denied on API 33+.
        }
    }

    private fun ensureChannel() {
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Journey alerts",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Alerts for approaching destination, platform changes, and delay increases"
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "local_journey_alerts"
        private const val ID_APPROACHING_BASE = 4100
        private const val ID_PLATFORM_CHANGE_BASE = 4200
        private const val ID_DELAY_INCREASE_BASE = 4300
    }
}
