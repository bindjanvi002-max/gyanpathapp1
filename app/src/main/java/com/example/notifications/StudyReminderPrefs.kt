package com.example.notifications

import android.content.Context

data class StudyReminderConfig(
    val enabled: Boolean = false,
    val hour: Int = 20,
    val minute: Int = 0,
    val promptDismissed: Boolean = false,
    val targetExamCode: String = "JEE",
    val messageCursor: Int = 0,
)

class StudyReminderPrefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): StudyReminderConfig = StudyReminderConfig(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        hour = prefs.getInt(KEY_HOUR, DEFAULT_HOUR).coerceIn(0, 23),
        minute = prefs.getInt(KEY_MINUTE, DEFAULT_MINUTE).coerceIn(0, 59),
        promptDismissed = prefs.getBoolean(KEY_PROMPT_DISMISSED, false),
        targetExamCode = prefs.getString(KEY_TARGET_EXAM, "JEE").orEmpty().ifBlank { "JEE" },
        messageCursor = prefs.getInt(KEY_CURSOR, 0).coerceAtLeast(0),
    )

    fun setEnabled(enabled: Boolean): StudyReminderConfig {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
        return load()
    }

    fun setReminderTime(hour: Int, minute: Int): StudyReminderConfig {
        prefs.edit()
            .putInt(KEY_HOUR, hour.coerceIn(0, 23))
            .putInt(KEY_MINUTE, minute.coerceIn(0, 59))
            .apply()
        return load()
    }

    fun setPromptDismissed(dismissed: Boolean): StudyReminderConfig {
        prefs.edit().putBoolean(KEY_PROMPT_DISMISSED, dismissed).apply()
        return load()
    }

    fun setTargetExamCode(examCode: String?): StudyReminderConfig {
        val safe = examCode?.trim()?.takeIf { it.isNotBlank() } ?: "JEE"
        prefs.edit().putString(KEY_TARGET_EXAM, safe).apply()
        return load()
    }

    fun consumeNextMessageIndex(): Int {
        val cur = prefs.getInt(KEY_CURSOR, 0).coerceAtLeast(0)
        prefs.edit().putInt(KEY_CURSOR, (cur + 1) % 1000).apply()
        return cur
    }

    private companion object {
        const val PREFS_NAME = "gyanpath_study_reminders"
        const val KEY_ENABLED = "reminders_enabled"
        const val KEY_HOUR = "reminder_hour"
        const val KEY_MINUTE = "reminder_minute"
        const val KEY_PROMPT_DISMISSED = "prompt_dismissed"
        const val KEY_TARGET_EXAM = "target_exam_code"
        const val KEY_CURSOR = "message_cursor"
        const val DEFAULT_HOUR = 20 // 8:00 PM
        const val DEFAULT_MINUTE = 0
    }
}
