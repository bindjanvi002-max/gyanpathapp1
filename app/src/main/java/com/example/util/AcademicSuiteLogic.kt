package com.example.util

import com.example.model.FlashcardItem
import com.example.model.MarkingSchemePreset
import com.example.model.MockTestQuestion
import com.example.model.MockTestScorecard
import com.example.model.OverallAnalyticsSnapshot
import com.example.model.PerformanceLog
import com.example.model.SrsReviewGrade
import com.example.model.SubjectAnalyticsSummary
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Pure-Kotlin business logic helpers for SM-2 Spaced Repetition, Streaks, XP,
 * Negative-Marking Mock Scoring, Analytics Aggregation, and Invite Codes.
 * Kept Android/Firebase-free so JVM unit tests execute directly.
 */
object AcademicSuiteLogic {

    private const val ONE_DAY_MS = 86_400_000L
    private const val INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    data class SrsUpdateResult(
        val intervalDays: Int,
        val easeFactor: Double,
        val repetitions: Int,
        val nextReviewEpochMs: Long
    )

    /**
     * Standard SM-2 spaced repetition calculation bounded to Firestore rule constraints:
     * - intervalDays in [0..3650]
     * - easeFactor in [1.3..4.0]
     * - repetitions in [0..500]
     */
    fun computeSm2NextReview(
        currentIntervalDays: Int,
        currentEaseFactor: Double,
        currentRepetitions: Int,
        grade: SrsReviewGrade,
        nowEpochMs: Long = System.currentTimeMillis()
    ): SrsUpdateResult {
        val q = grade.quality.coerceIn(0, 5)
        val clampedPrevEase = currentEaseFactor.coerceIn(1.3, 4.0)

        var reps = currentRepetitions.coerceAtLeast(0)
        var interval: Int

        if (q < 3) {
            reps = 0
            interval = 0 // Re-queue immediately / same day for "Again"
        } else {
            interval = when (reps) {
                0 -> 1
                1 -> 6
                else -> (currentIntervalDays.coerceAtLeast(1) * clampedPrevEase).roundToInt().coerceAtLeast(1)
            }
            if (grade == SrsReviewGrade.HARD && reps >= 1) {
                interval = max(1, (interval * 0.8).roundToInt())
            } else if (grade == SrsReviewGrade.EASY) {
                interval = max(interval + 1, (interval * 1.3).roundToInt())
            }
            reps += 1
        }

        val delta = 0.1 - (5 - q) * (0.08 + (5 - q) * 0.02)
        val nextEase = (clampedPrevEase + delta).coerceIn(1.3, 4.0)
        val safeInterval = interval.coerceIn(0, 3650)
        val safeReps = reps.coerceIn(0, 500)
        val nextDueMs = if (safeInterval == 0) {
            nowEpochMs + 10 * 60_000L // 10 minutes later for failed recall
        } else {
            nowEpochMs + safeInterval * ONE_DAY_MS
        }

        return SrsUpdateResult(
            intervalDays = safeInterval,
            easeFactor = ((nextEase * 100.0).roundToInt() / 100.0),
            repetitions = safeReps,
            nextReviewEpochMs = nextDueMs
        )
    }

    fun isCardDue(card: FlashcardItem, nowEpochMs: Long = System.currentTimeMillis()): Boolean =
        card.nextReviewEpochMs <= nowEpochMs

    fun computeMockScorecard(
        questions: List<MockTestQuestion>,
        selectedAnswers: Map<Int, Int>,
        markingScheme: MarkingSchemePreset,
        durationSeconds: Int
    ): MockTestScorecard {
        var correct = 0
        var wrong = 0
        var skipped = 0

        questions.forEachIndexed { idx, q ->
            val choice = selectedAnswers[idx]
            when {
                choice == null -> skipped++
                choice == q.correctIndex -> correct++
                else -> wrong++
            }
        }

        val total = questions.size.coerceAtLeast(1)
        val rawMarks = (correct * markingScheme.positiveMarks) - (wrong * markingScheme.negativeMarks)
        val roundedMarks = (rawMarks * 100.0).roundToInt() / 100.0
        val maxMarks = total * markingScheme.positiveMarks
        val attempted = correct + wrong
        val accuracy = if (attempted > 0) ((correct * 100.0) / attempted).roundToInt().coerceIn(0, 100) else 0
        val safeDuration = durationSeconds.coerceAtLeast(1)
        val avgSec = (safeDuration.toDouble() / total).roundToInt().coerceIn(1, 3600)

        return MockTestScorecard(
            totalQuestions = total,
            correctCount = correct,
            wrongCount = wrong,
            skippedCount = skipped,
            scoredMarks = roundedMarks,
            maxMarks = maxMarks,
            accuracyPercent = accuracy,
            durationSeconds = safeDuration,
            avgSecondsPerQuestion = avgSec
        )
    }

    fun aggregateAnalytics(logs: List<PerformanceLog>): OverallAnalyticsSnapshot {
        if (logs.isEmpty()) return OverallAnalyticsSnapshot()

        val totalSessions = logs.size
        val totalQuestions = logs.sumOf { it.totalQuestions.coerceAtLeast(0) }
        val totalCorrect = logs.sumOf { it.correctCount.coerceAtLeast(0) }
        val totalWrong = logs.sumOf { it.wrongCount.coerceAtLeast(0) }
        val attempted = totalCorrect + totalWrong
        val overallAccuracy = if (attempted > 0) {
            ((totalCorrect * 100.0) / attempted).roundToInt().coerceIn(0, 100)
        } else {
            logs.map { it.accuracyPercent }.average().roundToInt().coerceIn(0, 100)
        }
        val totalDuration = logs.sumOf { it.durationSeconds.coerceAtLeast(0) }
        val avgSecPerQuestion = if (totalQuestions > 0 && totalDuration > 0) {
            (totalDuration.toDouble() / totalQuestions).roundToInt().coerceIn(1, 3600)
        } else {
            logs.map { it.avgSecondsPerQuestion }.average().roundToInt().coerceIn(0, 3600)
        }
        val totalScored = logs.sumOf { it.scoredMarks }
        val totalMax = logs.sumOf { it.maxMarks.coerceAtLeast(1.0) }
        val avgScorePct = if (totalMax > 0.0) {
            ((totalScored * 100.0) / totalMax).roundToInt().coerceIn(0, 100)
        } else {
            0
        }

        val bySubject = logs.groupBy { it.subject.trim().ifBlank { "General" } }
            .map { (subject, group) ->
                val qCount = group.sumOf { it.totalQuestions.coerceAtLeast(0) }
                val cCount = group.sumOf { it.correctCount.coerceAtLeast(0) }
                val wCount = group.sumOf { it.wrongCount.coerceAtLeast(0) }
                val subAttempted = cCount + wCount
                val acc = if (subAttempted > 0) {
                    ((cCount * 100.0) / subAttempted).roundToInt().coerceIn(0, 100)
                } else {
                    group.map { it.accuracyPercent }.average().roundToInt().coerceIn(0, 100)
                }
                val subDur = group.sumOf { it.durationSeconds.coerceAtLeast(0) }
                val subAvgSec = if (qCount > 0 && subDur > 0) {
                    (subDur.toDouble() / qCount).roundToInt().coerceIn(1, 3600)
                } else {
                    group.map { it.avgSecondsPerQuestion }.average().roundToInt().coerceIn(0, 3600)
                }
                val subScored = group.sumOf { it.scoredMarks }
                val subMax = group.sumOf { it.maxMarks.coerceAtLeast(1.0) }
                val subScorePct = if (subMax > 0.0) {
                    ((subScored * 100.0) / subMax).roundToInt().coerceIn(0, 100)
                } else {
                    acc
                }
                SubjectAnalyticsSummary(
                    subject = subject,
                    totalQuestions = qCount,
                    correctCount = cCount,
                    accuracyPercent = acc,
                    avgSecondsPerQuestion = subAvgSec,
                    averageScorePercent = subScorePct,
                    sessionsCount = group.size,
                    weakFlag = acc < 60 || subAvgSec > 150
                )
            }
            .sortedBy { it.accuracyPercent }

        return OverallAnalyticsSnapshot(
            totalSessions = totalSessions,
            totalQuestions = totalQuestions,
            totalCorrect = totalCorrect,
            overallAccuracyPercent = overallAccuracy,
            avgSecondsPerQuestion = avgSecPerQuestion,
            averageScorePercent = avgScorePct,
            weakSubjects = bySubject.filter { it.weakFlag },
            strongSubjects = bySubject.filter { !it.weakFlag }.sortedByDescending { it.accuracyPercent },
            subjectBreakdowns = bySubject
        )
    }

    data class StreakUpdateResult(
        val currentStreak: Int,
        val longestStreak: Int,
        val lastActiveDayKey: String
    )

    fun computeStreakUpdate(
        previousStreak: Int,
        previousLongest: Int,
        lastActiveDayKey: String,
        today: LocalDate = LocalDate.now(ZoneId.systemDefault())
    ): StreakUpdateResult {
        val todayKey = today.toString()
        if (lastActiveDayKey == todayKey) {
            val safeCurr = max(1, previousStreak)
            return StreakUpdateResult(
                currentStreak = safeCurr,
                longestStreak = max(previousLongest, safeCurr),
                lastActiveDayKey = todayKey
            )
        }
        val yesterdayKey = today.minusDays(1).toString()
        val nextStreak = if (lastActiveDayKey == yesterdayKey) {
            (previousStreak.coerceAtLeast(0) + 1).coerceAtMost(3650)
        } else {
            1
        }
        return StreakUpdateResult(
            currentStreak = nextStreak,
            longestStreak = max(previousLongest, nextStreak).coerceAtMost(3650),
            lastActiveDayKey = todayKey
        )
    }

    fun computeEarnedXp(
        questionsSolved: Int,
        correctCount: Int,
        streakBonusDays: Int = 0
    ): Int {
        val base = (questionsSolved.coerceAtLeast(0) * 5) + (correctCount.coerceAtLeast(0) * 10)
        val streakBonus = (streakBonusDays.coerceIn(0, 30) * 2)
        return (base + streakBonus).coerceAtLeast(10)
    }

    fun generateInviteCode(length: Int = 8, random: Random = Random.Default): String {
        val safeLen = length.coerceIn(6, 12)
        return buildString(safeLen) {
            repeat(safeLen) {
                append(INVITE_ALPHABET[random.nextInt(INVITE_ALPHABET.length)])
            }
        }
    }

    fun normalizeInviteCode(raw: String): String =
        raw.trim().uppercase().filter { it.isLetterOrDigit() }.take(12)

    const val MIN_GENERATED_QUESTIONS = 5
    const val MAX_GENERATED_QUESTIONS = 150

    fun clampQuestionGenCount(count: Int): Int =
        count.coerceIn(MIN_GENERATED_QUESTIONS, MAX_GENERATED_QUESTIONS)

    fun planQuestionGenWaveSizes(targetCount: Int, maxPerBatch: Int = 15): List<Int> {
        val safeTarget = clampQuestionGenCount(targetCount)
        val safeMax = maxPerBatch.coerceIn(5, 20)
        val batches = mutableListOf<Int>()
        var remaining = safeTarget
        while (remaining > 0) {
            val next = minOf(safeMax, remaining)
            batches.add(next)
            remaining -= next
        }
        return batches
    }
}
