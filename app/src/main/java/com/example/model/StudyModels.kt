package com.example.model

import androidx.annotation.Keep

enum class AppLanguage(
    val code: String,
    val nativeLabel: String,
    val shortChip: String,
    val promptName: String
) {
    EN("EN", "English", "EN", "English"),
    HI("HI", "हिन्दी", "हिं", "Hindi (Devanagari script, clear simple academic Hindi)"),
    MR("MR", "मराठी", "मर", "Marathi (Devanagari script, clear simple academic Marathi)");

    companion object {
        fun fromCode(raw: String?): AppLanguage =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: EN
    }
}

enum class ThemeMode {
    SYSTEM, LIGHT, DARK;

    companion object {
        fun fromCode(raw: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SYSTEM
    }
}

enum class InputSource {
    CAMERA, GALLERY, TEXT;

    companion object {
        fun fromCode(raw: String?): InputSource =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: TEXT
    }
}

enum class DifficultyLevel {
    EASY, MEDIUM, HARD;

    companion object {
        fun fromCode(raw: String?): DifficultyLevel =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEDIUM
    }
}

enum class CompetitiveExam(
    val shortName: String,
    val fullName: String,
    val positiveMarks: Double,
    val negativeMarks: Double,
    val secondsPerQuestion: Int,
    val markingLabel: String,
    val syllabusHint: String,
    val suggestedTopics: List<String>
) {
    JEE(
        shortName = "JEE",
        fullName = "JEE Main & Advanced",
        positiveMarks = 4.0,
        negativeMarks = 1.0,
        secondsPerQuestion = 120,
        markingLabel = "+4 / -1",
        syllabusHint = "JEE Main & Advanced (Physics, Chemistry, Mathematics — rigorous numerical, multi-concept, dimensional & limiting-case checks)",
        suggestedTopics = listOf("Electrostatics", "Quadratic Equations", "Thermodynamics", "Organic Mechanisms", "Calculus & Limits", "Rotational Motion")
    ),
    NEET(
        shortName = "NEET",
        fullName = "NEET UG Medical",
        positiveMarks = 4.0,
        negativeMarks = 1.0,
        secondsPerQuestion = 60,
        markingLabel = "+4 / -1",
        syllabusHint = "NEET UG Medical (NCERT-aligned Biology, Physics, Chemistry — fast accuracy, assertion-reason & tricky exceptions)",
        suggestedTopics = listOf("Human Physiology", "Genetics & DNA", "Chemical Bonding", "Optics", "Plant Kingdom", "Biomolecules")
    ),
    UPSC(
        shortName = "UPSC",
        fullName = "UPSC CSE Prelims",
        positiveMarks = 2.0,
        negativeMarks = 0.66,
        secondsPerQuestion = 72,
        markingLabel = "+2 / -0.66",
        syllabusHint = "UPSC Civil Services Prelims (statement-based Polity, Economy, History, Geography, Environment, Sci-Tech — nuanced elimination logic)",
        suggestedTopics = listOf("Indian Polity", "Modern History", "Indian Economy", "Environment & Ecology", "Geography", "Science & Tech")
    ),
    MHT_CET(
        shortName = "MHT-CET",
        fullName = "MHT-CET Engineering & Pharmacy",
        positiveMarks = 2.0,
        negativeMarks = 0.0,
        secondsPerQuestion = 90,
        markingLabel = "+2 / 0",
        syllabusHint = "Maharashtra MHT-CET (Maharashtra State Board Class 11-12 PCM/PCB — speed-focused formula shortcuts, zero negative marking)",
        suggestedTopics = listOf("Vectors & 3D", "Differentiation", "Current Electricity", "Aldehydes & Ketones", "Control & Coordination", "Oscillations")
    ),
    SSC(
        shortName = "SSC",
        fullName = "SSC CGL / CHSL",
        positiveMarks = 2.0,
        negativeMarks = 0.5,
        secondsPerQuestion = 45,
        markingLabel = "+2 / -0.5",
        syllabusHint = "SSC CGL / CHSL (Quantitative Aptitude, Logical Reasoning, English, General Awareness — ultra-fast mental math & ratio tricks)",
        suggestedTopics = listOf("Percentage & Ratio", "Time & Work", "Number Series", "Trigonometry", "Syllogism", "General Awareness")
    ),
    GATE(
        shortName = "GATE",
        fullName = "GATE Engineering",
        positiveMarks = 2.0,
        negativeMarks = 0.66,
        secondsPerQuestion = 150,
        markingLabel = "+2 / -0.66",
        syllabusHint = "GATE Engineering (deep undergraduate fundamentals, edge cases, formal proofs, numerical precision)",
        suggestedTopics = listOf("Engineering Maths", "Algorithms & DS", "Operating Systems", "DBMS & SQL", "Digital Logic", "Signals & Systems")
    ),
    CUSTOM(
        shortName = "Other",
        fullName = "Custom Competitive Exam",
        positiveMarks = 4.0,
        negativeMarks = 1.0,
        secondsPerQuestion = 90,
        markingLabel = "+4 / -1",
        syllabusHint = "Competitive entrance exam (high accuracy, shortcut methods, distractor traps, and exam-level reasoning)",
        suggestedTopics = listOf("Quantitative Aptitude", "Logical Reasoning", "General Science", "Current Affairs", "Verbal Ability", "Core Concept")
    );

    fun displayLabel(customName: String?): String =
        if (this == CUSTOM && !customName.isNullOrBlank()) customName.trim() else shortName

    fun promptDescription(customName: String?): String =
        if (this == CUSTOM && !customName.isNullOrBlank()) {
            "${customName.trim()} ($syllabusHint)"
        } else {
            "$fullName ($syllabusHint)"
        }

    companion object {
        fun fromCode(raw: String?): CompetitiveExam? =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
    }
}

@Keep
data class StudyStep(
    val stepNumber: Int = 1,
    val title: String = "",
    val explanation: String = ""
)

@Keep
data class ShortNotes(
    val topicTitle: String = "",
    val summaryPoints: List<String> = emptyList(),
    val formulas: List<String> = emptyList(),
    val examTip: String = ""
)

@Keep
data class McqQuestion(
    val question: String = "",
    val options: List<String> = emptyList(),
    val correctIndex: Int = 0,
    val explanation: String = ""
)

@Keep
data class StudyItem(
    val id: String = "",
    val userId: String = "",
    val questionText: String = "",
    val inputSource: String = InputSource.TEXT.name,
    val subject: String = "General",
    val language: String = AppLanguage.EN.name,
    val difficulty: String = DifficultyLevel.MEDIUM.name,
    val finalAnswer: String = "",
    val steps: List<StudyStep> = emptyList(),
    val keyConcept: String = "",
    val shortNotes: ShortNotes? = null,
    val mcqs: List<McqQuestion>? = null,
    val lastQuizScore: Int? = null,
    val lastQuizTotal: Int? = null,
    val bookmarked: Boolean = false,
    val examTrack: String? = null,
    val shortcutMethod: String? = null,
    val commonTraps: List<String>? = null,
    val eliminationStrategy: String? = null,
    val verificationNote: String? = null,
    val searchVerified: Boolean = false,
    val webSources: List<QuizSource>? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun appLanguage(): AppLanguage = AppLanguage.fromCode(language)
    fun sourceEnum(): InputSource = InputSource.fromCode(inputSource)
    fun difficultyEnum(): DifficultyLevel = DifficultyLevel.fromCode(difficulty)
    fun isCompetitive(): Boolean = !examTrack.isNullOrBlank()
}

@Keep
data class UserPreferences(
    val userId: String = "",
    val language: String = AppLanguage.EN.name,
    val themeMode: String = ThemeMode.SYSTEM.name,
    val targetExam: String? = null,
    val customExamName: String? = null,
    val updatedAt: Timestamp? = null
) {
    fun appLanguage(): AppLanguage = AppLanguage.fromCode(language)
    fun themeModeEnum(): ThemeMode = ThemeMode.fromCode(themeMode)
    fun targetExamEnum(): CompetitiveExam? = CompetitiveExam.fromCode(targetExam)
}

data class SolvedQuestionResult(
    val questionText: String,
    val subject: String,
    val difficulty: DifficultyLevel,
    val finalAnswer: String,
    val steps: List<StudyStep>,
    val keyConcept: String,
    val shortcutMethod: String? = null,
    val commonTraps: List<String>? = null,
    val eliminationStrategy: String? = null,
    val verificationNote: String? = null,
    val searchVerified: Boolean = false,
    val webSources: List<QuizSource> = emptyList(),
)

data class PyqPracticeQuestion(
    val id: String,
    val yearTag: String,
    val topic: String,
    val difficulty: DifficultyLevel,
    val questionText: String,
    val options: List<String> = emptyList(),
    val correctIndex: Int = 0,
    val explanation: String = "",
    val hint: String,
    val finalAnswer: String,
    val steps: List<StudyStep> = emptyList(),
    val shortcutMethod: String,
    val commonTrap: String,
    val verificationNote: String = "",
    val savedToLibrary: Boolean = false
)

data class ExamMockQuestion(
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String,
    val shortcutTip: String,
    val eliminationTip: String
)

enum class QuizDifficulty(val code: String, val promptGuidance: String) {
    EASY(
        code = "EASY",
        promptGuidance = "foundational definitions, direct concept checks, and single-step formulas"
    ),
    MEDIUM(
        code = "MEDIUM",
        promptGuidance = "moderate conceptual application, 2-step numericals, and standard exam patterns"
    ),
    HARD(
        code = "HARD",
        promptGuidance = "challenging multi-concept reasoning, tricky edge cases, and high-level distractors"
    ),
    MIXED(
        code = "MIXED",
        promptGuidance = "balanced progression from conceptual basics to challenging exam-grade traps"
    );

    companion object {
        fun fromCode(raw: String?): QuizDifficulty =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEDIUM
    }
}

@Keep
data class QuizSource(
    val title: String = "",
    val url: String = "",
    val domain: String = ""
)

data class GeneratedMcqResult(
    val mcqs: List<McqQuestion>,
    val sources: List<QuizSource> = emptyList(),
    val searchQueries: List<String> = emptyList()
)

data class GeneratedMockResult(
    val questions: List<ExamMockQuestion>,
    val sources: List<QuizSource> = emptyList(),
    val searchQueries: List<String> = emptyList()
)

data class GeneratedPyqResult(
    val questions: List<PyqPracticeQuestion>,
    val sources: List<QuizSource> = emptyList(),
    val searchQueries: List<String> = emptyList()
)

data class DoubtQuestionContext(
    val id: String,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val selectedIndex: Int?,
    val explanation: String,
    val sourceLanguage: AppLanguage = AppLanguage.EN,
    val examTrack: String? = null
)

data class FollowUpMessage(
    val isUser: Boolean,
    val text: String
)

sealed interface AsyncUiState<out T> {
    data object Loading : AsyncUiState<Nothing>
    data class Success<T>(val data: T) : AsyncUiState<T>
    data class Error(val message: String) : AsyncUiState<Nothing>
}
