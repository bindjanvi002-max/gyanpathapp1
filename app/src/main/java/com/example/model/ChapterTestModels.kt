package com.example.model

import androidx.annotation.Keep

const val CHAPTER_TEST_TOTAL_MARKS: Int = 200

enum class ChapterTestStage {
    IDLE,
    PREPARING_FILES,
    COMPRESSING_PDF,
    EXTRACTING_CHAPTER,
    SEARCHING_SYLLABUS,
    GENERATING_PAPER,
    SAVING_PAPER,
    GRADING_ANSWERS
}

enum class ChapterTestScoringMode(
    val code: String,
    val questionCount: Int,
    val positiveMarks: Int,
    val negativeMarks: Int,
) {
    COMPETITIVE(
        code = "COMPETITIVE",
        questionCount = 50,
        positiveMarks = 4,
        negativeMarks = 1
    ),
    STANDARD(
        code = "STANDARD",
        questionCount = 50,
        positiveMarks = 1,
        negativeMarks = 0
    );

    val totalMarks: Int
        get() = questionCount * positiveMarks

    val minPossibleMarks: Double
        get() = -(questionCount * negativeMarks).toDouble()

    companion object {
        fun fromCode(raw: String?): ChapterTestScoringMode =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: COMPETITIVE
    }
}

data class ChapterTestProgress(
    val stage: ChapterTestStage = ChapterTestStage.IDLE,
    val currentStep: Int = 0,
    val totalSteps: Int = 0,
    val fraction: Float = 0f,
    val detailHint: String = "",
)

enum class ChapterTestSection(val code: String, val targetMarks: Int) {
    A("A", 200),
    B("B", 0),
    C("C", 0),
    D("D", 0);

    companion object {
        fun fromCode(raw: String?): ChapterTestSection =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: A
    }
}

enum class ChapterQuestionType(val code: String) {
    MCQ("MCQ"),
    SHORT("SHORT"),
    LONG("LONG");

    companion object {
        fun fromCode(raw: String?): ChapterQuestionType =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: MCQ
    }
}

@Keep
data class ChapterTestQuestion(
    val id: String = "",
    val section: String = ChapterTestSection.A.code,
    val questionType: String = ChapterQuestionType.MCQ.code,
    val marks: Int = 4,
    val prompt: String = "",
    val options: List<String> = emptyList(),
    val correctOptionIndex: Int = 0,
    val hint: String = "",
    val modelAnswer: String = "",
    val markingPoints: List<String> = emptyList(),
) {
    fun sectionEnum(): ChapterTestSection = ChapterTestSection.fromCode(section)
    fun typeEnum(): ChapterQuestionType = ChapterQuestionType.fromCode(questionType)
    fun isMcq(): Boolean = typeEnum() == ChapterQuestionType.MCQ && options.size >= 2
}

@Keep
data class ChapterQuestionGrade(
    val questionId: String = "",
    val awardedMarks: Double = 0.0,
    val maxMarks: Int = 4,
    val feedback: String = "",
    val missingPoints: List<String> = emptyList(),
)

@Keep
data class ChapterTestPaper(
    val id: String = "",
    val userId: String = "",
    val title: String = "",
    val subject: String = "General",
    val sourceSummary: String = "",
    val language: String = AppLanguage.EN.code,
    val difficulty: String = QuizDifficulty.MIXED.code,
    val scoringMode: String = ChapterTestScoringMode.COMPETITIVE.code,
    val totalMarks: Int = CHAPTER_TEST_TOTAL_MARKS,
    val questions: List<ChapterTestQuestion> = emptyList(),
    val submittedMcqAnswers: Map<String, Int> = emptyMap(),
    val submittedTextAnswers: Map<String, String> = emptyMap(),
    val grades: List<ChapterQuestionGrade> = emptyList(),
    val totalAwardedMarks: Double = 0.0,
    val overallFeedback: String = "",
    val graded: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
) {
    fun appLanguage(): AppLanguage = AppLanguage.fromCode(language)
    fun difficultyEnum(): QuizDifficulty = QuizDifficulty.fromCode(difficulty)

    fun isMcqOnlyPaper(): Boolean = questions.isNotEmpty() && questions.all { it.isMcq() }

    fun scoringModeEnum(): ChapterTestScoringMode = when {
        questions.any { !it.isMcq() } -> ChapterTestScoringMode.STANDARD
        scoringMode.equals(ChapterTestScoringMode.STANDARD.code, ignoreCase = true) -> ChapterTestScoringMode.STANDARD
        scoringMode.equals(ChapterTestScoringMode.COMPETITIVE.code, ignoreCase = true) -> ChapterTestScoringMode.COMPETITIVE
        questions.isNotEmpty() && questions.all { it.marks >= 4 } -> ChapterTestScoringMode.COMPETITIVE
        questions.size > 15 -> ChapterTestScoringMode.STANDARD
        else -> ChapterTestScoringMode.fromCode(scoringMode)
    }

    fun questionsForSection(section: ChapterTestSection): List<ChapterTestQuestion> =
        questions.filter { it.sectionEnum() == section }

    fun marksForSection(section: ChapterTestSection): Int =
        questionsForSection(section).sumOf { it.marks }

    fun awardedMarksForSection(section: ChapterTestSection): Double {
        val ids = questionsForSection(section).map { it.id }.toSet()
        return grades.filter { it.questionId in ids }.sumOf { it.awardedMarks }
    }

    fun gradeForQuestion(questionId: String): ChapterQuestionGrade? =
        grades.firstOrNull { it.questionId == questionId }
}

data class ChapterTestAiResult(
    val title: String,
    val subject: String,
    val scoringMode: ChapterTestScoringMode,
    val questions: List<ChapterTestQuestion>,
)

data class ChapterGradingAiResult(
    val grades: List<ChapterQuestionGrade>,
    val totalAwardedMarks: Double,
    val overallFeedback: String,
)
