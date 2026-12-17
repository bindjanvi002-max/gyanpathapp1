package com.example.notifications

import java.util.Calendar
import java.util.TimeZone

data class HinglishReminderCopy(
    val title: String,
    val message: String,
    val targetTab: String = TARGET_EXAMS,
) {
    companion object {
        const val TARGET_EXAMS = "exams"
        const val TARGET_PAPER_ANALYSIS = "paper_analysis"
    }
}

/**
 * Pure-Kotlin Hinglish motivational notification catalog & daily schedule calculator
 * (safe for JVM unit testing without Android framework dependencies).
 */
object HinglishNotificationCatalog {

    val DEFAULT_JEE_ENGINEERING_MESSAGE = HinglishReminderCopy(
        title = "GyanPath • Dream College Calling!",
        message = "Bhul gye kyaa engineer banna hai? Aao aur paper analysis karke first step pura karo apne dream college ka!",
        targetTab = HinglishReminderCopy.TARGET_PAPER_ANALYSIS
    )

    private val commonHinglishPool = listOf(
        HinglishReminderCopy(
            title = "GyanPath • Revision Time!",
            message = "Sirf 15 minute de do aaj! Prepare Notes me jaake colourful diagram aur Hinglish AI tutor ke saath 1 chapter pakka karo.",
            targetTab = HinglishReminderCopy.TARGET_EXAMS
        ),
        HinglishReminderCopy(
            title = "GyanPath • Test Mode On!",
            message = "Taiyari check karni hai? Aaj 50-MCQ chapter test deke dekho kitna score aata hai — rank booster wait kar raha hai!",
            targetTab = HinglishReminderCopy.TARGET_EXAMS
        ),
        HinglishReminderCopy(
            title = "GyanPath • NCERT Line-by-Line!",
            message = "Har ek line se question ban sakta hai! Textbook page scan karo aur saare expected MCQs aur traps abhi solve karo.",
            targetTab = HinglishReminderCopy.TARGET_EXAMS
        ),
        HinglishReminderCopy(
            title = "GyanPath • Streak Mat Todo!",
            message = "Aaj ka ek doubt ya PYQ practice complete karo — chhote daily steps hi dream rank dilate hain!",
            targetTab = HinglishReminderCopy.TARGET_EXAMS
        )
    )

    fun messagesForExam(examCode: String?): List<HinglishReminderCopy> {
        val code = examCode?.trim()?.uppercase().orEmpty()
        val heroReminder = when (code) {
            "NEET" -> HinglishReminderCopy(
                title = "GyanPath • Dream Medical College!",
                message = "Bhul gye kyaa doctor banna hai? Aao aur paper analysis + NCERT line-by-line practice karke first step pura karo apne dream college ka!",
                targetTab = HinglishReminderCopy.TARGET_PAPER_ANALYSIS
            )
            "UPSC" -> HinglishReminderCopy(
                title = "GyanPath • UPSC Mission Ready!",
                message = "Bhul gye kyaa officer banna hai? Aao aur paper analysis karke first step pura karo apne dream goal ka!",
                targetTab = HinglishReminderCopy.TARGET_PAPER_ANALYSIS
            )
            "MHT_CET", "GATE", "JEE", "" -> DEFAULT_JEE_ENGINEERING_MESSAGE
            else -> HinglishReminderCopy(
                title = "GyanPath • Dream Goal Check-In!",
                message = "Bhul gye kyaa topper banna hai? Aao aur paper analysis karke first step pura karo apne dream college ka!",
                targetTab = HinglishReminderCopy.TARGET_PAPER_ANALYSIS
            )
        }
        return listOf(heroReminder) + commonHinglishPool
    }

    fun pickMessage(examCode: String?, index: Int): HinglishReminderCopy {
        val list = messagesForExam(examCode)
        val safeIdx = ((index % list.size) + list.size) % list.size
        return list[safeIdx]
    }

    fun computeNextTriggerMillis(
        hour: Int,
        minute: Int,
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, safeHour)
            set(Calendar.MINUTE, safeMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        // Leave a 5-second safety buffer so scheduling right at the current minute moves to tomorrow.
        if (cal.timeInMillis <= nowMillis + 5_000L) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    fun formatTime12Hour(hour: Int, minute: Int): String {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val amPm = if (safeHour < 12) "AM" else "PM"
        val hour12 = when {
            safeHour == 0 -> 12
            safeHour > 12 -> safeHour - 12
            else -> safeHour
        }
        val minStr = safeMinute.toString().padStart(2, '0')
        return "$hour12:$minStr $amPm"
    }
}
