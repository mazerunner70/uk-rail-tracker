package com.ukrailtracker.localtimetable.boarding

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ukrailtracker.localtimetable.MainActivity
import com.ukrailtracker.localtimetable.R
import com.ukrailtracker.localtimetable.domain.boarding.OngoingNotificationContent
import com.ukrailtracker.localtimetable.domain.boarding.PendingBoardingPrompt

/**
 * Posts and dismisses non-interrupting Epic 1 (SCRUM-105) boarding notifications.
 * Mirrors the channel/SecurityException pattern of `GeofenceProximityNotifier`.
 */
class BoardingNotifier(
    context: Context,
) {
    private val appContext = context.applicationContext

    fun showBoardingPrompt(prompt: PendingBoardingPrompt) {
        ensurePromptChannel()
        val candidate = prompt.candidate
        val destLabel = candidate.destinationCrs ?: candidate.originCrs
        val title = "Are you on this train?"
        val text = if (prompt.isNextStopRematch) {
            "Matched ${candidate.originCrs} → $destLabel from your next stop"
        } else {
            "${candidate.originCrs} → $destLabel"
        }

        val notification = NotificationCompat.Builder(appContext, PROMPT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setSilent(true)
            .addAction(
                0,
                "Yes",
                actionPendingIntent(BoardingActionReceiver.ACTION_ACCEPT_BOARDING, REQUEST_ACCEPT),
            )
            .addAction(
                0,
                "Not this train",
                actionPendingIntent(BoardingActionReceiver.ACTION_REJECT_BOARDING, REQUEST_REJECT),
            )
            .build()

        try {
            NotificationManagerCompat.from(appContext).notify(PROMPT_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS denied on API 33+; manual tap-to-board still works.
        }
    }

    fun dismissBoardingPrompt() {
        NotificationManagerCompat.from(appContext).cancel(PROMPT_NOTIFICATION_ID)
    }

    fun showOngoingJourney(content: OngoingNotificationContent) {
        ensureOngoingChannel()
        val openHomeIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openHomePendingIntent = PendingIntent.getActivity(
            appContext,
            REQUEST_OPEN_HOME,
            openHomeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(appContext, ONGOING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(content.line1)
            .setContentIntent(openHomePendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .addAction(
                0,
                "End journey",
                actionPendingIntent(BoardingActionReceiver.ACTION_END_JOURNEY, REQUEST_END_JOURNEY),
            )

        if (content.line2 != null) {
            builder.setContentText(content.line2)
        }

        try {
            NotificationManagerCompat.from(appContext).notify(ONGOING_NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS denied on API 33+.
        }
    }

    fun dismissOngoingJourney() {
        NotificationManagerCompat.from(appContext).cancel(ONGOING_NOTIFICATION_ID)
    }

    private fun actionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(appContext, BoardingActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensurePromptChannel() {
        val manager = appContext.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            PROMPT_CHANNEL_ID,
            "Boarding check",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Non-interrupting prompt asking if you boarded a train"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun ensureOngoingChannel() {
        val manager = appContext.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            ONGOING_CHANNEL_ID,
            "Active journey",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Ongoing live status for your current train journey"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val PROMPT_CHANNEL_ID = "boarding_prompt"
        const val ONGOING_CHANNEL_ID = "ongoing_journey"
        const val PROMPT_NOTIFICATION_ID = 7301
        const val ONGOING_NOTIFICATION_ID = 7302
        private const val REQUEST_ACCEPT = 7311
        private const val REQUEST_REJECT = 7312
        private const val REQUEST_OPEN_HOME = 7313
        private const val REQUEST_END_JOURNEY = 7314
    }
}
