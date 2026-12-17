package com.example.model

import androidx.annotation.Keep

// ============================================================================
// 1. AI Personal Tutor Models
// ============================================================================

enum class TutorStyleMode {
    SIMPLE_STEPS,
    EXAM_TOPPER,
    CONCEPT_FIRST
}

data class TutorChatMessage(
    val id: String,
    val fromUser: Boolean,
    val text: String,
    val subjectHint: String = "",
    val stepHighlights: List<String> = emptyList(),
    val takeawayFormula: String = "",
    val hasImage: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

data class TutorTurnResult(
    val replyText: String,
    val stepHighlights: List<String> = emptyList(),
    val takeawayFormula: String = "",
    val subjectHint: String = ""
)

// ============================================================================
// 2. AI Question Generator Models
// ============================================================================

data class PracticeBankQuestion(
    val id: String,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String,
    val hint: String = "",
    val difficulty: DifficultyLevel = DifficultyLevel.MEDIUM,
    val subject: String = "General",
    val chapter: String = ""
)

// ============================================================================
// 3. Performance Analytics & Leaderboard / Streaks Models
// ============================================================================

@Keep
data class PerformanceLog(
    val id: String = "",
    val userId: String = "",
    val sourceFeature: String = "",
    val examTrack: String = "",
    val subject: String = "General",
    val topic: String = "",
    val totalQuestions: Int = 0,
    val correctCount: Int = 0,
    val wrongCount: Int = 0,
    val skippedCount: Int = 0,
    val scoredMarks: Double = 0.0,
    val maxMarks: Double = 0.0,
    val accuracyPercent: Int = 0,
    val avgSecondsPerQuestion: Int = 0,
    val durationSeconds: Int = 0,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class SubjectAnalyticsSummary(
    val subject: String,
    val totalQuestions: Int,
    val correctCount: Int,
    val accuracyPercent: Int,
    val avgSecondsPerQuestion: Int,
    val averageScorePercent: Int,
    val sessionsCount: Int,
    val weakFlag: Boolean
)

data class OverallAnalyticsSnapshot(
    val totalSessions: Int = 0,
    val totalQuestions: Int = 0,
    val totalCorrect: Int = 0,
    val overallAccuracyPercent: Int = 0,
    val avgSecondsPerQuestion: Int = 0,
    val averageScorePercent: Int = 0,
    val weakSubjects: List<SubjectAnalyticsSummary> = emptyList(),
    val strongSubjects: List<SubjectAnalyticsSummary> = emptyList(),
    val subjectBreakdowns: List<SubjectAnalyticsSummary> = emptyList()
)

@Keep
data class UserStudyStats(
    val id: String = "",
    val userId: String = "",
    val displayName: String = "Student",
    val photoUrl: String = "",
    val targetExam: String = "JEE",
    val totalXp: Int = 0,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val lastActiveDayKey: String = "",
    val totalQuestionsSolved: Int = 0,
    val totalCorrect: Int = 0,
    val totalStudyMinutes: Int = 0,
    val optedInLeaderboard: Boolean = false,
    val friendCircleIds: List<String> = emptyList(),
    val updatedAt: Timestamp? = null
)

@Keep
data class LeaderboardEntry(
    val id: String = "",
    val userId: String = "",
    val displayName: String = "Student",
    val photoUrl: String = "",
    val targetExam: String = "JEE",
    val totalXp: Int = 0,
    val currentStreak: Int = 0,
    val accuracyPercent: Int = 0,
    val totalSolved: Int = 0,
    val optedIn: Boolean = true,
    val updatedAt: Timestamp? = null
)

@Keep
data class FriendCircle(
    val id: String = "",
    val name: String = "",
    val inviteCode: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val memberScores: Map<String, Long> = emptyMap(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

// ============================================================================
// 4. Smart Study Planner Models
// ============================================================================

@Keep
data class StudyPlanSlot(
    val id: String = "",
    val dayLabel: String = "",
    val timeSlot: String = "",
    val subject: String = "",
    val topic: String = "",
    val activityType: String = "CONCEPT",
    val durationMinutes: Int = 60,
    val priority: String = "HIGH"
)

@Keep
data class StudyPlan(
    val id: String = "",
    val userId: String = "",
    val title: String = "",
    val examTrack: String = "",
    val examDateLabel: String = "",
    val daysRemaining: Int = 30,
    val dailyHours: Int = 4,
    val weakAreas: List<String> = emptyList(),
    val language: String = AppLanguage.EN.name,
    val strategyOverview: String = "",
    val tasks: List<StudyPlanSlot> = emptyList(),
    val completedTaskIds: List<String> = emptyList(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

// ============================================================================
// 5. Smart Revision (Flashcards & SM-2 Spaced Repetition) Models
// ============================================================================

enum class SrsReviewGrade(val quality: Int) {
    AGAIN(1),
    HARD(3),
    GOOD(4),
    EASY(5)
}

@Keep
data class FlashcardItem(
    val id: String = "",
    val userId: String = "",
    val subject: String = "General",
    val topic: String = "",
    val front: String = "",
    val back: String = "",
    val hint: String = "",
    val language: String = AppLanguage.EN.name,
    val intervalDays: Int = 0,
    val easeFactor: Double = 2.5,
    val repetitions: Int = 0,
    val nextReviewEpochMs: Long = 0L,
    val lastReviewedAt: Timestamp? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class GeneratedFlashcardDraft(
    val front: String,
    val back: String,
    val hint: String
)

// ============================================================================
// 6. Mistake Notebook Models
// ============================================================================

@Keep
data class MistakeEntry(
    val id: String = "",
    val userId: String = "",
    val questionText: String = "",
    val subject: String = "General",
    val topic: String = "",
    val sourceFeature: String = "QUIZ",
    val options: List<String> = emptyList(),
    val selectedIndex: Int = -1,
    val correctIndex: Int = 0,
    val selectedAnswer: String = "",
    val correctAnswer: String = "",
    val wrongReason: String = "",
    val conceptFix: String = "",
    val language: String = AppLanguage.EN.name,
    val resolved: Boolean = false,
    val reviewCount: Int = 0,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class MistakeCaptureCandidate(
    val questionText: String,
    val subject: String,
    val topic: String,
    val sourceFeature: String,
    val options: List<String>,
    val selectedIndex: Int,
    val correctIndex: Int,
    val selectedAnswer: String,
    val correctAnswer: String,
    val baseExplanation: String
)

// ============================================================================
// 7. Mock Test Centre Models
// ============================================================================

enum class MarkingSchemePreset(
    val label: String,
    val positiveMarks: Double,
    val negativeMarks: Double
) {
    PLUS4_MINUS1("+4 / -1 (JEE / NEET)", 4.0, 1.0),
    PLUS4_MINUS2("+4 / -2 (JEE Adv Multi)", 4.0, 2.0),
    PLUS2_MINUS066("+2 / -0.66 (UPSC)", 2.0, 0.66),
    PLUS2_MINUS05("+2 / -0.5 (SSC)", 2.0, 0.5),
    PLUS1_MINUS033("+1 / -0.33 (GATE / Banking)", 1.0, 0.33),
    NO_NEGATIVE("+2 / 0 (MHT-CET / No Negative)", 2.0, 0.0)
}

data class MockTestQuestion(
    val id: String,
    val subject: String,
    val topic: String,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String,
    val difficulty: DifficultyLevel = DifficultyLevel.MEDIUM
)

data class MockTestSession(
    val id: String,
    val title: String,
    val examTrack: String,
    val subjectFocus: String,
    val durationMinutes: Int,
    val markingScheme: MarkingSchemePreset,
    val questions: List<MockTestQuestion>,
    val selectedAnswers: Map<Int, Int> = emptyMap(),
    val markedForReview: Set<Int> = emptySet(),
    val remainingSeconds: Int = durationMinutes * 60,
    val startedEpochMs: Long = System.currentTimeMillis(),
    val submitted: Boolean = false
)

data class MockTestScorecard(
    val totalQuestions: Int,
    val correctCount: Int,
    val wrongCount: Int,
    val skippedCount: Int,
    val scoredMarks: Double,
    val maxMarks: Double,
    val accuracyPercent: Int,
    val durationSeconds: Int,
    val avgSecondsPerQuestion: Int
)

// ============================================================================
// 8. Answer Evaluator (Subjective Rubric Grading) Models
// ============================================================================

@Keep
data class RubricCriterionGrade(
    val criterion: String = "",
    val score: Double = 0.0,
    val maxScore: Double = 0.0,
    val remark: String = ""
)

@Keep
data class AnswerEvaluation(
    val id: String = "",
    val userId: String = "",
    val examTrack: String = "",
    val subject: String = "General",
    val questionPrompt: String = "",
    val studentAnswerText: String = "",
    val maxMarks: Double = 10.0,
    val awardedMarks: Double = 0.0,
    val overallFeedback: String = "",
    val criteriaBreakdown: List<RubricCriterionGrade> = emptyList(),
    val strengths: List<String> = emptyList(),
    val improvements: List<String> = emptyList(),
    val modelRewrite: String = "",
    val language: String = AppLanguage.EN.name,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

// ============================================================================
// 9. Daily Current Affairs Models
// ============================================================================

data class CurrentAffairItem(
    val id: String,
    val headline: String,
    val category: String,
    val summary: String,
    val examRelevance: String,
    val keyFacts: List<String>,
    val sourceTitle: String,
    val sourceUrl: String
)

data class CurrentAffairsQuizQuestion(
    val id: String,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
)

data class DailyCurrentAffairsDigest(
    val dateLabel: String,
    val examFocus: String,
    val language: AppLanguage,
    val items: List<CurrentAffairItem>,
    val quiz: List<CurrentAffairsQuizQuestion>,
    val webSources: List<QuizSource> = emptyList(),
    val fetchedAtMs: Long = System.currentTimeMillis()
)
