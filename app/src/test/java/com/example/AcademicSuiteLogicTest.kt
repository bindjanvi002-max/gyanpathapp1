package com.example

import com.example.localization.academicSuiteStrings
import com.example.model.AppLanguage
import com.example.model.FlashcardItem
import com.example.model.MarkingSchemePreset
import com.example.model.MockTestQuestion
import com.example.model.PerformanceLog
import com.example.model.SrsReviewGrade
import com.example.util.AcademicSuiteLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AcademicSuiteLogicTest {

    @Test
    fun `SM-2 spaced repetition handles AGAIN GOOD HARD EASY and clamps bounds`() {
        val now = 1_700_000_000_000L

        // First review GOOD -> interval 1 day, reps 1
        val firstGood = AcademicSuiteLogic.computeSm2NextReview(0, 2.5, 0, SrsReviewGrade.GOOD, now)
        assertEquals(1, firstGood.intervalDays)
        assertEquals(1, firstGood.repetitions)
        assertEquals(now + 86_400_000L, firstGood.nextReviewEpochMs)

        // Second review GOOD -> interval 6 days, reps 2
        val secondGood = AcademicSuiteLogic.computeSm2NextReview(firstGood.intervalDays, firstGood.easeFactor, firstGood.repetitions, SrsReviewGrade.GOOD, now)
        assertEquals(6, secondGood.intervalDays)
        assertEquals(2, secondGood.repetitions)

        // Third review EASY -> strictly larger than interval 6 * ease
        val thirdEasy = AcademicSuiteLogic.computeSm2NextReview(secondGood.intervalDays, secondGood.easeFactor, secondGood.repetitions, SrsReviewGrade.EASY, now)
        assertTrue(thirdEasy.intervalDays > 15)
        assertEquals(3, thirdEasy.repetitions)
        assertTrue(thirdEasy.easeFactor in 1.3..4.0)

        // AGAIN resets repetitions and re-queues in 10 minutes
        val failed = AcademicSuiteLogic.computeSm2NextReview(18, 2.6, 4, SrsReviewGrade.AGAIN, now)
        assertEquals(0, failed.intervalDays)
        assertEquals(0, failed.repetitions)
        assertEquals(now + 10 * 60_000L, failed.nextReviewEpochMs)
        assertTrue(failed.easeFactor >= 1.3)

        // Hard on huge interval remains bounded <= 3650
        val capped = AcademicSuiteLogic.computeSm2NextReview(3600, 3.8, 12, SrsReviewGrade.EASY, now)
        assertEquals(3650, capped.intervalDays)

        // Due detection
        assertTrue(AcademicSuiteLogic.isCardDue(FlashcardItem(nextReviewEpochMs = now - 1000L), now))
        assertFalse(AcademicSuiteLogic.isCardDue(FlashcardItem(nextReviewEpochMs = now + 5000L), now))
    }

    @Test
    fun `mock scorecard calculates all negative marking presets accurately`() {
        val qs = (1..6).map { i ->
            MockTestQuestion(
                id = "mq_$i",
                subject = "Physics",
                topic = "Mechanics",
                question = "Q$i",
                options = listOf("A", "B", "C", "D"),
                correctIndex = 0,
                explanation = "A is right."
            )
        }
        // 3 right (0,1,2), 2 wrong (3,4), 1 skipped (5) -> attempted=5, accuracy=60%
        val answers = mapOf(0 to 0, 1 to 0, 2 to 0, 3 to 1, 4 to 2)

        val jee = AcademicSuiteLogic.computeMockScorecard(qs, answers, MarkingSchemePreset.PLUS4_MINUS1, 300)
        assertEquals(3, jee.correctCount)
        assertEquals(2, jee.wrongCount)
        assertEquals(1, jee.skippedCount)
        assertEquals(10.0, jee.scoredMarks, 0.01) // 3*4 - 2*1 = 10
        assertEquals(24.0, jee.maxMarks, 0.01)
        assertEquals(60, jee.accuracyPercent)
        assertEquals(50, jee.avgSecondsPerQuestion)

        val upsc = AcademicSuiteLogic.computeMockScorecard(qs, answers, MarkingSchemePreset.PLUS2_MINUS066, 300)
        assertEquals(4.68, upsc.scoredMarks, 0.01) // 3*2 - 2*0.66 = 4.68

        val noNeg = AcademicSuiteLogic.computeMockScorecard(qs, answers, MarkingSchemePreset.NO_NEGATIVE, 300)
        assertEquals(6.0, noNeg.scoredMarks, 0.01)
    }

    @Test
    fun `analytics aggregation identifies weak and strong subjects accurately`() {
        val logs = listOf(
            PerformanceLog(
                id = "l1",
                subject = "Physics",
                totalQuestions = 10,
                correctCount = 8,
                wrongCount = 2,
                scoredMarks = 30.0,
                maxMarks = 40.0,
                durationSeconds = 400
            ),
            PerformanceLog(
                id = "l2",
                subject = "Organic Chemistry",
                totalQuestions = 10,
                correctCount = 4,
                wrongCount = 6,
                scoredMarks = 10.0,
                maxMarks = 40.0,
                durationSeconds = 600
            ),
            PerformanceLog(
                id = "l3",
                subject = "Maths",
                totalQuestions = 5,
                correctCount = 4,
                wrongCount = 1,
                scoredMarks = 15.0,
                maxMarks = 20.0,
                durationSeconds = 900 // 180s/q > 150s -> flagged slow/weak!
            )
        )
        val snap = AcademicSuiteLogic.aggregateAnalytics(logs)
        assertEquals(3, snap.totalSessions)
        assertEquals(25, snap.totalQuestions)
        assertEquals(16, snap.totalCorrect)
        assertEquals(64, snap.overallAccuracyPercent)
        assertEquals(76, snap.avgSecondsPerQuestion)
        assertEquals(listOf("Physics"), snap.strongSubjects.map { it.subject })
        assertEquals(setOf("Organic Chemistry", "Maths"), snap.weakSubjects.map { it.subject }.toSet())
    }

    @Test
    fun `streak calculation handles new day, consecutive day, gap reset, XP and invite codes`() {
        val today = LocalDate.of(2026, 12, 13)
        val yesterday = today.minusDays(1).toString()
        val twoDaysAgo = today.minusDays(2).toString()

        // First active day
        val start = AcademicSuiteLogic.computeStreakUpdate(0, 0, "", today)
        assertEquals(1, start.currentStreak)
        assertEquals(1, start.longestStreak)
        assertEquals("2026-12-13", start.lastActiveDayKey)

        // Same day stays idempotent
        val sameDay = AcademicSuiteLogic.computeStreakUpdate(5, 8, today.toString(), today)
        assertEquals(5, sameDay.currentStreak)
        assertEquals(8, sameDay.longestStreak)

        // Consecutive day increments
        val nextDay = AcademicSuiteLogic.computeStreakUpdate(5, 5, yesterday, today)
        assertEquals(6, nextDay.currentStreak)
        assertEquals(6, nextDay.longestStreak)

        // Missed a day resets current streak while preserving longestStreak
        val broken = AcademicSuiteLogic.computeStreakUpdate(5, 10, twoDaysAgo, today)
        assertEquals(1, broken.currentStreak)
        assertEquals(10, broken.longestStreak)

        // XP and invite code helpers
        assertEquals(140, AcademicSuiteLogic.computeEarnedXp(10, 8, streakBonusDays = 5))
        val code = AcademicSuiteLogic.generateInviteCode(8)
        assertEquals(8, code.length)
        assertEquals("AB12CD34", AcademicSuiteLogic.normalizeInviteCode("  ab12-cd34! "))
    }

    @Test
    fun `academic suite strings are non-empty across EN HI MR`() {
        AppLanguage.entries.forEach { lang ->
            val s = academicSuiteStrings(lang)
            assertTrue(s.studyHubTitle.isNotBlank())
            assertTrue(s.tutorTitle.isNotBlank())
            assertTrue(s.qGenTitle.isNotBlank())
            assertTrue(s.analyticsTitle.isNotBlank())
            assertTrue(s.plannerTitle.isNotBlank())
            assertTrue(s.revisionTitle.isNotBlank())
            assertTrue(s.mistakeTitle.isNotBlank())
            assertTrue(s.mockCentreTitle.isNotBlank())
            assertTrue(s.evaluatorTitle.isNotBlank())
            assertTrue(s.caTitle.isNotBlank())
            assertTrue(s.leaderboardTitle.isNotBlank())
            assertTrue(s.retryLabel.isNotBlank())
            assertTrue(s.caEmptyMessage.isNotBlank())
            assertTrue(s.qGenStreamingFormat.contains("%1"))
        }
    }

    @Test
    fun `question generator supports 5 to 150 questions and plans streamed batch waves cleanly`() {
        assertEquals(5, AcademicSuiteLogic.clampQuestionGenCount(1))
        assertEquals(50, AcademicSuiteLogic.clampQuestionGenCount(50))
        assertEquals(150, AcademicSuiteLogic.clampQuestionGenCount(150))
        assertEquals(150, AcademicSuiteLogic.clampQuestionGenCount(300))

        val waves150 = AcademicSuiteLogic.planQuestionGenWaveSizes(150)
        assertEquals(10, waves150.size)
        assertEquals(150, waves150.sum())
        assertTrue(waves150.all { it in 5..15 })

        val waves50 = AcademicSuiteLogic.planQuestionGenWaveSizes(50)
        assertEquals(4, waves50.size)
        assertEquals(50, waves50.sum())
    }
}
