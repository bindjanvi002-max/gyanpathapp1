package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class StudyReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val appContext = context.applicationContext
        val prefs = StudyReminderPrefs(appContext)
        val config = prefs.load()
        if (!config.enabled) return

        StudyNotificationManager.showHinglishReminderNotification(appContext, isTestPreview = false)
        // Re-arm for tomorrow at the user's selected hour and minute.
        StudyNotificationManager.scheduleDailyReminder(appContext, config.hour, config.minute)
    }
}
