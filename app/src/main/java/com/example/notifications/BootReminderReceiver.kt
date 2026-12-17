package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val appContext = context.applicationContext
            val config = StudyReminderPrefs(appContext).load()
            if (config.enabled && StudyNotificationManager.hasNotificationPermission(appContext)) {
                StudyNotificationManager.scheduleDailyReminder(appContext, config.hour, config.minute)
            }
        }
    }
}
