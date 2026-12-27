package com.ukrailtracker.localtimetable.boarding

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Handles **Yes** and **Not this train** actions from the non-interrupting
 * Epic 1 (SCRUM-105) boarding notification.
 */
class BoardingActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val notifier = BoardingNotifier(context)
        val store = BoardingTransitionStore.shared
        when (intent.action) {
            ACTION_ACCEPT_BOARDING -> {
                val result = store.acceptPrompt()
                if (result.dismissBoardingNotification) {
                    notifier.dismissBoardingPrompt()
                }
            }
            ACTION_REJECT_BOARDING -> {
                val result = store.rejectPrompt()
                if (result.dismissBoardingNotification) {
                    notifier.dismissBoardingPrompt()
                }
            }
            ACTION_END_JOURNEY -> {
                val result = store.endJourney()
                if (result.dismissOngoingNotification) {
                    notifier.dismissOngoingJourney()
                }
            }
        }
    }

    companion object {
        const val ACTION_ACCEPT_BOARDING = "com.ukrailtracker.localtimetable.action.ACCEPT_BOARDING"
        const val ACTION_REJECT_BOARDING = "com.ukrailtracker.localtimetable.action.REJECT_BOARDING"
        const val ACTION_END_JOURNEY = "com.ukrailtracker.localtimetable.action.END_JOURNEY"
    }
}
