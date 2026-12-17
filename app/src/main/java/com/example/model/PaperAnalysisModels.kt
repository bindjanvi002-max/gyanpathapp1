package com.example.model

import android.graphics.Bitmap

const val MAX_PAPER_BATCH_BYTES: Long = 30L * 1024L * 1024L // 30 MB total upload budget
const val MAX_AI_SINGLE_REQUEST_BYTES: Long = 12L * 1024L * 1024L // 12 MB safe single-request ceiling

enum class PaperAnalysisStage {
    IDLE,
    PREPARING_FILES,
    COMPRESSING_PDF,
    SEARCHING_TRENDS,
    ANALYZING_BATCH,
    SYNTHESIZING_PLAN,
    SAVING_REPORT
}

enum class PaperAnalysisExamTrack(
    val shortName: String,
    val fullName: String,
    val promptProfile: String,
    val suggestedFocus: String,
) {
    JEE_MAIN(
        shortName = "JEE Main",
        fullName = "JEE Main (NTA)",
        promptProfile = "JEE Main NTA B.E./B.Tech (Physics, Chemistry, Mathematics — 75 Qs: Single Choice MCQs + Numerical Value questions with +4/-1 marking; NCERT Chemistry precision, speed formulas, calculation traps)",
        suggestedFocus = "e.g., Physics Electrochemistry Rotational"
    ),
    JEE_ADV(
        shortName = "JEE Adv",
        fullName = "JEE Advanced (IIT)",
        promptProfile = "JEE Advanced Paper 1 & Paper 2 (Physics, Chemistry, Mathematics — Single Correct, One-or-More Multiple Correct with +4/-2 partial marking, Non-Negative Integer/Numerical Value, Matrix/List Match, Paragraph/Stem Comprehension; deep multi-concept derivations, limiting cases, and negative-marking traps)",
        suggestedFocus = "e.g., Rotational Mechanics & Calculus"
    ),
    NEET(
        shortName = "NEET",
        fullName = "NEET UG Medical",
        promptProfile = "NEET UG Medical (NCERT Biology, Physics, Chemistry — Single Choice, Statement I/II, Assertion-Reason, Match the Following; +4/-1 speed & NCERT exception line accuracy)",
        suggestedFocus = "e.g., Human Physiology & Organic Chemistry"
    ),
    UPSC(
        shortName = "UPSC",
        fullName = "UPSC CSE Prelims & Mains",
        promptProfile = "UPSC Civil Services (Statement-based, 'How many pairs are correctly matched', Assertion-Reason, Conceptual GS Prelims +2/-0.66 & analytical GS Mains depth)",
        suggestedFocus = "e.g., Indian Polity & Environment"
    ),
    GATE(
        shortName = "GATE",
        fullName = "GATE Engineering",
        promptProfile = "GATE Graduate Aptitude Test (1-mark & 2-mark MCQ with negative marking, MSQ Multiple-Select Questions, NAT Numerical Answer Type without negative marking; Engineering Maths + core undergraduate rigor)",
        suggestedFocus = "e.g., Algorithms, OS & Engineering Maths"
    ),
    CET(
        shortName = "CET",
        fullName = "MHT-CET / State CET",
        promptProfile = "MHT-CET & State Engineering/Pharmacy CETs (High-speed board-aligned MCQs, zero negative marking, formula shortcuts, Class 11 & 12 weightage splits)",
        suggestedFocus = "e.g., Vectors, Integration & Magnetism"
    ),
    SSC(
        shortName = "SSC",
        fullName = "SSC CGL / CHSL",
        promptProfile = "SSC CGL / CHSL Tier I & Tier II (Quantitative Aptitude, Reasoning, English Comprehension, General Awareness; speed ratio/algebra tricks & negative marking discipline)",
        suggestedFocus = "e.g., Trigonometry, DI & Syllogism"
    ),
    CUSTOM(
        shortName = "Custom",
        fullName = "Custom Competitive Exam",
        promptProfile = "Competitive entrance/recruitment exam (extract exact section layout, question formats, topic weightages, negative-marking traps, and high-ROI study roadmap)",
        suggestedFocus = "e.g., Quantitative & Core Section"
    );

    fun displayLabel(customName: String?): String =
        if (this == CUSTOM && !customName.isNullOrBlank()) customName.trim() else fullName

    fun chipLabel(customName: String?): String =
        if (this == CUSTOM && !customName.isNullOrBlank()) customName.trim().take(18) else shortName

    fun descriptionForPrompt(customName: String?): String =
        if (this == CUSTOM && !customName.isNullOrBlank()) {
            "${customName.trim()} ($promptProfile)"
        } else {
            promptProfile
        }

    companion object {
        fun fromCode(raw: String?): PaperAnalysisExamTrack =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: JEE_MAIN

        fun defaultFromCompetitiveExam(exam: CompetitiveExam?): PaperAnalysisExamTrack = when (exam) {
            CompetitiveExam.JEE -> JEE_ADV
            CompetitiveExam.NEET -> NEET
            CompetitiveExam.UPSC -> UPSC
            CompetitiveExam.GATE -> GATE
            CompetitiveExam.MHT_CET -> CET
            CompetitiveExam.SSC -> SSC
            CompetitiveExam.CUSTOM -> CUSTOM
            null -> JEE_ADV
        }
    }
}

data class PaperAnalysisProgress(
    val stage: PaperAnalysisStage = PaperAnalysisStage.IDLE,
    val currentStep: Int = 0,
    val totalSteps: Int = 0,
    val fraction: Float = 0f,
    val detailHint: String = "",
)

enum class YearSpanPreset(val defaultLabelEn: String) {
    TWO_YEARS("Last 2 Years"),
    FIVE_YEARS("Last 5 Years"),
    TEN_YEARS("Last 10 Years"),
    CUSTOM("Custom Range");
}

enum class TopicPriority {
    MUST_DO,
    HIGH,
    MEDIUM;

    companion object {
        fun fromString(raw: String?): TopicPriority = when (raw?.uppercase()?.trim()) {
            "MUST_DO", "MUST DO", "CRITICAL" -> MUST_DO
            "HIGH" -> HIGH
            else -> MEDIUM
        }
    }
}

enum class TopicTrend {
    RISING,
    CONSISTENT,
    REPEATED;

    companion object {
        fun fromString(raw: String?): TopicTrend = when (raw?.uppercase()?.trim()) {
            "RISING", "INCREASING" -> RISING
            "REPEATED", "FREQUENT", "REPEATED_FREQUENTLY" -> REPEATED
            else -> CONSISTENT
        }
    }
}

data class AnalyzedTopic(
    val name: String = "",
    val subject: String = "",
    val weightagePercent: Int = 0,
    val priority: String = TopicPriority.HIGH.name,
    val trend: String = TopicTrend.CONSISTENT.name,
    val expectedReason: String = "",
) {
    fun priorityEnum(): TopicPriority = TopicPriority.fromString(priority)
    fun trendEnum(): TopicTrend = TopicTrend.fromString(trend)
}

data class QuestionTypeTrend(
    val questionType: String = "",
    val sharePercent: Int = 0,
    val markingNote: String = "",
)

data class PredictedQuestion(
    val id: String = "",
    val topic: String = "",
    val questionType: String = "",
    val difficulty: String = "MEDIUM",
    val questionText: String = "",
    val options: List<String> = emptyList(),
    val correctAnswer: String = "",
    val stepByStepSolution: String = "",
    val trapWarning: String = "",
)

data class StudyPlanTask(
    val id: String = "",
    val phaseTitle: String = "",
    val dayLabel: String = "",
    val topic: String = "",
    val focusSummary: String = "",
    val estimatedHours: Int = 2,
)

data class PaperAnalysisReport(
    val id: String = "",
    val userId: String = "",
    val examTrack: String = "",
    val examKey: String = "",
    val subjectFocus: String = "",
    val yearSpanLabel: String = "",
    val sourceSummary: String = "",
    val language: String = AppLanguage.EN.code,
    val planDays: Int = 30,
    val dailyHours: Int = 4,
    val executiveSummary: String = "",
    val topics: List<AnalyzedTopic> = emptyList(),
    val difficultyEasyPct: Int = 30,
    val difficultyMediumPct: Int = 50,
    val difficultyHardPct: Int = 20,
    val questionTypes: List<QuestionTypeTrend> = emptyList(),
    val commonTraps: List<String> = emptyList(),
    val predictedQuestions: List<PredictedQuestion> = emptyList(),
    val expectedHotTopics: List<String> = emptyList(),
    val strategyTips: List<String> = emptyList(),
    val studyPlanTasks: List<StudyPlanTask> = emptyList(),
    val completedTaskIds: List<String> = emptyList(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
) {
    fun isPendingLocalSync(): Boolean = id.startsWith("local_")

    fun completionFraction(): Float {
        if (studyPlanTasks.isEmpty()) return 0f
        val validIds = studyPlanTasks.map { it.id }.toSet()
        val done = completedTaskIds.count { it in validIds }
        return (done.toFloat() / studyPlanTasks.size.toFloat()).coerceIn(0f, 1f)
    }

    fun completedCount(): Int {
        val validIds = studyPlanTasks.map { it.id }.toSet()
        return completedTaskIds.count { it in validIds }
    }
}

/** Transient in-memory PDF attachment before sending to Gemini AI Logic. */
data class AttachedPaperPdf(
    val id: String,
    val displayName: String,
    val bytes: ByteArray,
    val sizeBytes: Long = bytes.size.toLong(),
    val pageCount: Int = 0,
) {
    override fun equals(other: Any?): Boolean = other is AttachedPaperPdf && id == other.id
    override fun hashCode(): Int = id.hashCode()
}

/** Transient in-memory photo attachment (already downscaled and JPEG-compressed for AI inference). */
data class AttachedPaperPhoto(
    val id: String,
    val displayName: String,
    val bitmap: Bitmap,
    val jpegBytes: ByteArray,
    val estimatedBytes: Long = jpegBytes.size.toLong(),
) {
    override fun equals(other: Any?): Boolean = other is AttachedPaperPhoto && id == other.id
    override fun hashCode(): Int = id.hashCode()
}

/** Parsed structured output returned by GeminiPaperAnalysisRepository. */
data class PaperAnalysisAiResult(
    val executiveSummary: String,
    val topics: List<AnalyzedTopic>,
    val difficultyEasyPct: Int,
    val difficultyMediumPct: Int,
    val difficultyHardPct: Int,
    val questionTypes: List<QuestionTypeTrend> = emptyList(),
    val commonTraps: List<String> = emptyList(),
    val predictedQuestions: List<PredictedQuestion> = emptyList(),
    val expectedHotTopics: List<String>,
    val strategyTips: List<String>,
    val studyPlanTasks: List<StudyPlanTask>,
)
