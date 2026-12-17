package com.example.data

import android.content.Context
import android.util.Log
import com.example.data.local.GyanPathLocalDatabase
import com.example.data.local.LOCAL_STUDENT_UID
import com.example.data.local.LocalJsonHelpers
import com.example.data.local.LocalRecordDao
import com.example.data.local.LocalRecordEntity
import com.example.model.AnswerEvaluation
import com.example.model.AppLanguage
import com.example.model.FlashcardItem
import com.example.model.FriendCircle
import com.example.model.LeaderboardEntry
import com.example.model.MistakeEntry
import com.example.model.PerformanceLog
import com.example.model.RubricCriterionGrade
import com.example.model.SrsReviewGrade
import com.example.model.StudyPlan
import com.example.model.StudyPlanSlot
import com.example.model.Timestamp
import com.example.model.UserStudyStats
import com.example.util.AcademicSuiteLogic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

class FirestoreAcademicSuiteRepository(private val dao: LocalRecordDao) {

    constructor(context: Context) : this(
        GyanPathLocalDatabase.getInstance(context).recordDao()
    )

    companion object {
        private const val TAG = "LocalAcademicSuiteRepo"
        private const val COL_STUDY_PLANS = "studyPlans"
        private const val COL_FLASHCARDS = "flashcards"
        private const val COL_MISTAKES = "mistakes"
        private const val COL_EVALUATED_ANSWERS = "evaluatedAnswers"
        private const val COL_PERFORMANCE_LOGS = "performanceLogs"
        private const val COL_USER_STATS = "userStats"
        private const val COL_LEADERBOARD = "leaderboard"
        private const val COL_FRIEND_CIRCLES = "friendCircles"
        private const val STATS_RECORD_ID = "main"
    }

    // -------------------------------------------------------------------------
    // Observers
    // -------------------------------------------------------------------------

    fun observeStudyPlans(userId: String): Flow<List<StudyPlan>> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeCollection(COL_STUDY_PLANS).map { list ->
            list.take(20).mapNotNull { runCatching { decodeStudyPlan(it, uid) }.getOrNull() }
        }
    }

    fun observeFlashcards(userId: String): Flow<List<FlashcardItem>> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeCollection(COL_FLASHCARDS).map { list ->
            list.mapNotNull { runCatching { decodeFlashcard(it, uid) }.getOrNull() }
                .sortedBy { it.nextReviewEpochMs }
                .take(150)
        }
    }

    fun observeMistakes(userId: String): Flow<List<MistakeEntry>> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeCollection(COL_MISTAKES).map { list ->
            list.take(120).mapNotNull { runCatching { decodeMistake(it, uid) }.getOrNull() }
        }
    }

    fun observeEvaluatedAnswers(userId: String): Flow<List<AnswerEvaluation>> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeCollection(COL_EVALUATED_ANSWERS).map { list ->
            list.take(40).mapNotNull { runCatching { decodeEvaluation(it, uid) }.getOrNull() }
        }
    }

    fun observePerformanceLogs(userId: String): Flow<List<PerformanceLog>> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeCollection(COL_PERFORMANCE_LOGS).map { list ->
            list.take(100).mapNotNull { runCatching { decodePerformanceLog(it, uid) }.getOrNull() }
        }
    }

    fun observeUserStats(userId: String): Flow<UserStudyStats?> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeRecord(COL_USER_STATS, STATS_RECORD_ID).map { entity ->
            entity?.let { runCatching { decodeUserStats(it, uid) }.getOrNull() }
        }
    }

    fun observePublicLeaderboard(userId: String): Flow<List<LeaderboardEntry>> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeCollection(COL_LEADERBOARD).map { list ->
            list.mapNotNull { runCatching { decodeLeaderboardEntry(it, uid) }.getOrNull() }
                .filter { it.optedIn }
                .sortedByDescending { it.totalXp }
                .take(50)
        }
    }

    fun observeFriendCircles(userId: String): Flow<List<FriendCircle>> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeCollection(COL_FRIEND_CIRCLES).map { list ->
            list.mapNotNull { runCatching { decodeFriendCircle(it) }.getOrNull() }
                .filter { uid in it.memberUids || LOCAL_STUDENT_UID in it.memberUids }
        }
    }

    // -------------------------------------------------------------------------
    // Study Plans
    // -------------------------------------------------------------------------

    suspend fun saveStudyPlan(plan: StudyPlan): Result<String> {
        return try {
            val now = System.currentTimeMillis()
            val id = UUID.randomUUID().toString()
            val safeTasks = plan.tasks.take(60).ifEmpty {
                listOf(
                    StudyPlanSlot(
                        id = "slot_1",
                        dayLabel = "Day 1",
                        timeSlot = "06:00 - 07:30 AM",
                        subject = plan.examTrack.ifBlank { "Core Subject" },
                        topic = "High-Yield Foundation",
                        activityType = "CONCEPT",
                        durationMinutes = 90,
                        priority = "HIGH"
                    )
                )
            }.mapIndexed { idx, s ->
                StudyPlanSlot(
                    id = s.id.trim().take(40).ifBlank { "slot_${idx + 1}" },
                    dayLabel = s.dayLabel.trim().take(40).ifBlank { "Day ${idx + 1}" },
                    timeSlot = s.timeSlot.trim().take(60).ifBlank { "Morning" },
                    subject = s.subject.trim().take(60).ifBlank { "General" },
                    topic = s.topic.trim().take(120).ifBlank { "Core Revision" },
                    activityType = s.activityType.trim().take(30).ifBlank { "CONCEPT" },
                    durationMinutes = s.durationMinutes.coerceIn(15, 360),
                    priority = s.priority.trim().take(20).ifBlank { "HIGH" }
                )
            }
            val saved = StudyPlan(
                id = id,
                userId = LOCAL_STUDENT_UID,
                title = plan.title.trim().take(140).ifBlank { "${plan.examTrack} Study Plan" },
                examTrack = plan.examTrack.trim().take(60).ifBlank { "Exam Prep" },
                examDateLabel = plan.examDateLabel.trim().take(40).ifBlank { "Upcoming" },
                daysRemaining = plan.daysRemaining.coerceIn(1, 1000),
                dailyHours = plan.dailyHours.coerceIn(1, 16),
                weakAreas = plan.weakAreas.map { it.trim().take(120) }.filter { it.isNotBlank() }.take(12),
                language = AppLanguage.fromCode(plan.language).name,
                strategyOverview = plan.strategyOverview.trim().take(1600),
                tasks = safeTasks,
                completedTaskIds = plan.completedTaskIds.map { it.trim().take(40) }.filter { it.isNotBlank() }.take(60),
                createdAt = Timestamp.fromEpochMillis(now),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_STUDY_PLANS,
                    recordId = id,
                    payloadJson = encodeStudyPlan(saved).toString(),
                    createdAtMs = now,
                    updatedAtMs = now
                )
            )
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "saveStudyPlan failed", e)
            Result.failure(e)
        }
    }

    suspend fun toggleStudyPlanTask(planId: String, completedIds: List<String>): Result<Unit> {
        return try {
            val entity = dao.getRecord(COL_STUDY_PLANS, planId)
                ?: return Result.failure(IllegalStateException("Study plan not found."))
            val current = decodeStudyPlan(entity, LOCAL_STUDENT_UID)
            val now = System.currentTimeMillis()
            val updated = current.copy(
                completedTaskIds = completedIds.map { it.trim().take(40) }.distinct().take(60),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(entity.copy(payloadJson = encodeStudyPlan(updated).toString(), updatedAtMs = now))
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "toggleStudyPlanTask failed", e)
            Result.failure(e)
        }
    }

    suspend fun deleteStudyPlan(planId: String): Result<Unit> {
        return try {
            dao.delete(COL_STUDY_PLANS, planId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "deleteStudyPlan failed", e)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Flashcards (SM-2 Spaced Repetition)
    // -------------------------------------------------------------------------

    suspend fun saveFlashcards(cards: List<FlashcardItem>): Result<Int> {
        return try {
            val now = System.currentTimeMillis()
            val records = mutableListOf<LocalRecordEntity>()
            cards.take(25).forEachIndexed { idx, card ->
                val front = card.front.trim().take(1000)
                val back = card.back.trim().take(2000)
                if (front.isNotBlank() && back.isNotBlank()) {
                    val id = UUID.randomUUID().toString()
                    val clean = FlashcardItem(
                        id = id,
                        userId = LOCAL_STUDENT_UID,
                        subject = card.subject.trim().take(60).ifBlank { "General" },
                        topic = card.topic.trim().take(120).ifBlank { "Core Concept" },
                        front = front,
                        back = back,
                        hint = card.hint.trim().take(500),
                        language = AppLanguage.fromCode(card.language).name,
                        intervalDays = card.intervalDays.coerceIn(0, 3650),
                        easeFactor = card.easeFactor.coerceIn(1.3, 4.0),
                        repetitions = card.repetitions.coerceIn(0, 500),
                        nextReviewEpochMs = if (card.nextReviewEpochMs > 0L) card.nextReviewEpochMs else now,
                        createdAt = Timestamp.fromEpochMillis(now + idx),
                        updatedAt = Timestamp.fromEpochMillis(now + idx)
                    )
                    records += LocalRecordEntity(
                        collection = COL_FLASHCARDS,
                        recordId = id,
                        payloadJson = encodeFlashcard(clean).toString(),
                        createdAtMs = now + idx,
                        updatedAtMs = now + idx
                    )
                }
            }
            if (records.isNotEmpty()) dao.upsertAll(records)
            Result.success(records.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "saveFlashcards failed", e)
            Result.failure(e)
        }
    }

    suspend fun reviewFlashcard(card: FlashcardItem, grade: SrsReviewGrade): Result<Unit> {
        return try {
            require(card.id.isNotBlank()) { "Flashcard ID required." }
            val entity = dao.getRecord(COL_FLASHCARDS, card.id)
                ?: return Result.failure(IllegalStateException("Flashcard not found."))
            val current = decodeFlashcard(entity, LOCAL_STUDENT_UID)
            val next = AcademicSuiteLogic.computeSm2NextReview(
                currentIntervalDays = card.intervalDays,
                currentEaseFactor = card.easeFactor,
                currentRepetitions = card.repetitions,
                grade = grade
            )
            val now = System.currentTimeMillis()
            val updated = current.copy(
                intervalDays = next.intervalDays,
                easeFactor = next.easeFactor,
                repetitions = next.repetitions,
                nextReviewEpochMs = next.nextReviewEpochMs,
                lastReviewedAt = Timestamp.fromEpochMillis(now),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(entity.copy(payloadJson = encodeFlashcard(updated).toString(), updatedAtMs = now))
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "reviewFlashcard failed", e)
            Result.failure(e)
        }
    }

    suspend fun deleteFlashcard(cardId: String): Result<Unit> {
        return try {
            dao.delete(COL_FLASHCARDS, cardId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "deleteFlashcard failed", e)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Mistake Notebook
    // -------------------------------------------------------------------------

    suspend fun saveMistakes(entries: List<MistakeEntry>): Result<Int> {
        return try {
            val now = System.currentTimeMillis()
            val records = mutableListOf<LocalRecordEntity>()
            entries.take(25).forEachIndexed { idx, m ->
                val q = m.questionText.trim().take(3000)
                val correct = m.correctAnswer.trim().take(1000).ifBlank { "Review answer" }
                if (q.isNotBlank()) {
                    val id = UUID.randomUUID().toString()
                    val clean = MistakeEntry(
                        id = id,
                        userId = LOCAL_STUDENT_UID,
                        questionText = q,
                        subject = m.subject.trim().take(60).ifBlank { "General" },
                        topic = m.topic.trim().take(120).ifBlank { "Practice" },
                        sourceFeature = m.sourceFeature.trim().take(60).ifBlank { "QUIZ" },
                        options = m.options.map { it.trim().take(400) }.take(6),
                        selectedIndex = m.selectedIndex.coerceIn(-1, 5),
                        correctIndex = m.correctIndex.coerceIn(-1, 5),
                        selectedAnswer = m.selectedAnswer.trim().take(1000),
                        correctAnswer = correct,
                        wrongReason = m.wrongReason.trim().take(2000),
                        conceptFix = m.conceptFix.trim().take(2000),
                        language = AppLanguage.fromCode(m.language).name,
                        resolved = m.resolved,
                        reviewCount = m.reviewCount.coerceIn(0, 500),
                        createdAt = Timestamp.fromEpochMillis(now + idx),
                        updatedAt = Timestamp.fromEpochMillis(now + idx)
                    )
                    records += LocalRecordEntity(
                        collection = COL_MISTAKES,
                        recordId = id,
                        payloadJson = encodeMistake(clean).toString(),
                        createdAtMs = now + idx,
                        updatedAtMs = now + idx
                    )
                }
            }
            if (records.isNotEmpty()) dao.upsertAll(records)
            Result.success(records.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "saveMistakes failed", e)
            Result.failure(e)
        }
    }

    suspend fun updateMistakeReview(
        mistakeId: String,
        resolved: Boolean,
        reviewCount: Int,
        wrongReason: String? = null,
        conceptFix: String? = null
    ): Result<Unit> {
        return try {
            val entity = dao.getRecord(COL_MISTAKES, mistakeId)
                ?: return Result.failure(IllegalStateException("Mistake entry not found."))
            val current = decodeMistake(entity, LOCAL_STUDENT_UID)
            val now = System.currentTimeMillis()
            val updated = current.copy(
                resolved = resolved,
                reviewCount = reviewCount.coerceIn(0, 500),
                wrongReason = wrongReason?.trim()?.take(2000) ?: current.wrongReason,
                conceptFix = conceptFix?.trim()?.take(2000) ?: current.conceptFix,
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(entity.copy(payloadJson = encodeMistake(updated).toString(), updatedAtMs = now))
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "updateMistakeReview failed", e)
            Result.failure(e)
        }
    }

    suspend fun deleteMistake(mistakeId: String): Result<Unit> {
        return try {
            dao.delete(COL_MISTAKES, mistakeId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "deleteMistake failed", e)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Answer Evaluator
    // -------------------------------------------------------------------------

    suspend fun saveAnswerEvaluation(eval: AnswerEvaluation): Result<String> {
        return try {
            val now = System.currentTimeMillis()
            val id = UUID.randomUUID().toString()
            val maxMarks = eval.maxMarks.coerceIn(1.0, 100.0)
            val awarded = eval.awardedMarks.coerceIn(0.0, maxMarks)
            val clean = AnswerEvaluation(
                id = id,
                userId = LOCAL_STUDENT_UID,
                examTrack = eval.examTrack.trim().take(60).ifBlank { "Descriptive" },
                subject = eval.subject.trim().take(60).ifBlank { "General" },
                questionPrompt = eval.questionPrompt.trim().take(2500).ifBlank { "Evaluated Question" },
                studentAnswerText = eval.studentAnswerText.trim().take(8000),
                maxMarks = maxMarks,
                awardedMarks = awarded,
                overallFeedback = eval.overallFeedback.trim().take(2500).ifBlank { "Evaluated." },
                criteriaBreakdown = eval.criteriaBreakdown.take(10).map { c ->
                    val cMax = c.maxScore.coerceIn(0.0, maxMarks)
                    RubricCriterionGrade(
                        criterion = c.criterion.trim().take(120).ifBlank { "Criteria" },
                        score = c.score.coerceIn(0.0, cMax),
                        maxScore = cMax,
                        remark = c.remark.trim().take(500)
                    )
                },
                strengths = eval.strengths.map { it.trim().take(400) }.filter { it.isNotBlank() }.take(10),
                improvements = eval.improvements.map { it.trim().take(400) }.filter { it.isNotBlank() }.take(10),
                modelRewrite = eval.modelRewrite.trim().take(4000),
                language = AppLanguage.fromCode(eval.language).name,
                createdAt = Timestamp.fromEpochMillis(now),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_EVALUATED_ANSWERS,
                    recordId = id,
                    payloadJson = encodeEvaluation(clean).toString(),
                    createdAtMs = now,
                    updatedAtMs = now
                )
            )
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "saveAnswerEvaluation failed", e)
            Result.failure(e)
        }
    }

    suspend fun deleteAnswerEvaluation(evalId: String): Result<Unit> {
        return try {
            dao.delete(COL_EVALUATED_ANSWERS, evalId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "deleteAnswerEvaluation failed", e)
            Result.failure(e)
        }
    }

    // -------------------------------------------------------------------------
    // Performance Logs, Streaks, XP & Local Leaderboard
    // -------------------------------------------------------------------------

    suspend fun recordPerformanceAndStreak(
        sourceFeature: String,
        examTrack: String,
        subject: String,
        topic: String,
        totalQuestions: Int,
        correctCount: Int,
        wrongCount: Int,
        skippedCount: Int,
        scoredMarks: Double,
        maxMarks: Double,
        durationSeconds: Int,
        displayNameFallback: String,
        photoUrlFallback: String
    ): Result<UserStudyStats> {
        return try {
            val uid = LOCAL_STUDENT_UID
            val now = System.currentTimeMillis()
            val safeTotal = totalQuestions.coerceIn(1, 200)
            val safeCorrect = correctCount.coerceIn(0, safeTotal)
            val safeWrong = wrongCount.coerceIn(0, safeTotal)
            val safeSkipped = skippedCount.coerceIn(0, safeTotal)
            val attempted = safeCorrect + safeWrong
            val accuracy = if (attempted > 0) ((safeCorrect * 100) / attempted).coerceIn(0, 100) else 0
            val safeDuration = durationSeconds.coerceIn(1, 43200)
            val avgSec = (safeDuration / safeTotal).coerceIn(0, 3600)
            val safeMax = maxMarks.coerceIn(1.0, 800.0)
            val safeScored = scoredMarks.coerceIn(-200.0, safeMax)

            val logId = UUID.randomUUID().toString()
            val logEntry = PerformanceLog(
                id = logId,
                userId = uid,
                sourceFeature = sourceFeature.trim().take(60).ifBlank { "PRACTICE" },
                examTrack = examTrack.trim().take(60).ifBlank { "General" },
                subject = subject.trim().take(60).ifBlank { "General" },
                topic = topic.trim().take(120),
                totalQuestions = safeTotal,
                correctCount = safeCorrect,
                wrongCount = safeWrong,
                skippedCount = safeSkipped,
                scoredMarks = safeScored,
                maxMarks = safeMax,
                accuracyPercent = accuracy,
                avgSecondsPerQuestion = avgSec,
                durationSeconds = safeDuration,
                createdAt = Timestamp.fromEpochMillis(now),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_PERFORMANCE_LOGS,
                    recordId = logId,
                    payloadJson = encodePerformanceLog(logEntry).toString(),
                    createdAtMs = now,
                    updatedAtMs = now
                )
            )

            val updatedStats = incrementStatsAndLeaderboard(
                uid = uid,
                questionsDelta = safeTotal,
                correctDelta = safeCorrect,
                minutesDelta = (safeDuration / 60).coerceAtLeast(1),
                targetExam = examTrack.trim().take(60).ifBlank { "JEE" },
                displayNameFallback = displayNameFallback,
                photoUrlFallback = photoUrlFallback
            ).getOrThrow()

            Result.success(updatedStats)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "recordPerformanceAndStreak failed", e)
            Result.failure(e)
        }
    }

    suspend fun incrementStatsAndLeaderboard(
        uid: String,
        questionsDelta: Int,
        correctDelta: Int,
        minutesDelta: Int,
        targetExam: String,
        displayNameFallback: String,
        photoUrlFallback: String
    ): Result<UserStudyStats> {
        return try {
            val effectiveUid = uid.ifBlank { LOCAL_STUDENT_UID }
            val existingEntity = dao.getRecord(COL_USER_STATS, STATS_RECORD_ID)
            val prev = existingEntity?.let { runCatching { decodeUserStats(it, effectiveUid) }.getOrNull() }
            val streak = AcademicSuiteLogic.computeStreakUpdate(
                previousStreak = prev?.currentStreak ?: 0,
                previousLongest = prev?.longestStreak ?: 0,
                lastActiveDayKey = prev?.lastActiveDayKey.orEmpty(),
                today = LocalDate.now()
            )
            val earnedXp = AcademicSuiteLogic.computeEarnedXp(
                questionsSolved = questionsDelta,
                correctCount = correctDelta,
                streakBonusDays = streak.currentStreak
            )
            val newXp = ((prev?.totalXp ?: 0) + earnedXp).coerceIn(0, 10_000_000)
            val newSolved = ((prev?.totalQuestionsSolved ?: 0) + questionsDelta).coerceIn(0, 1_000_000)
            val newCorrect = ((prev?.totalCorrect ?: 0) + correctDelta).coerceIn(0, newSolved)
            val newMinutes = ((prev?.totalStudyMinutes ?: 0) + minutesDelta).coerceIn(0, 1_000_000)
            val safeName = (displayNameFallback.takeIf { it.isNotBlank() } ?: prev?.displayName ?: "Student")
                .trim().take(80).ifBlank { "Student" }
            val safePhoto = (prev?.photoUrl?.takeIf { it.isNotBlank() } ?: photoUrlFallback).trim().take(500)
            val safeExam = targetExam.trim().take(60).ifBlank { prev?.targetExam ?: "JEE" }
            val optedIn = prev?.optedInLeaderboard ?: false
            val circles = prev?.friendCircleIds ?: emptyList()
            val now = System.currentTimeMillis()

            val updated = UserStudyStats(
                id = STATS_RECORD_ID,
                userId = effectiveUid,
                displayName = safeName,
                photoUrl = safePhoto,
                targetExam = safeExam,
                totalXp = newXp,
                currentStreak = streak.currentStreak,
                longestStreak = streak.longestStreak,
                lastActiveDayKey = streak.lastActiveDayKey,
                totalQuestionsSolved = newSolved,
                totalCorrect = newCorrect,
                totalStudyMinutes = newMinutes,
                optedInLeaderboard = optedIn,
                friendCircleIds = circles.take(20),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_USER_STATS,
                    recordId = STATS_RECORD_ID,
                    payloadJson = encodeUserStats(updated).toString(),
                    createdAtMs = existingEntity?.createdAtMs ?: now,
                    updatedAtMs = now
                )
            )
            val accPct = if (newSolved > 0) ((newCorrect * 100) / newSolved).coerceIn(0, 100) else 0
            if (optedIn) {
                syncLeaderboardEntry(effectiveUid, safeName, safePhoto, safeExam, newXp, streak.currentStreak, accPct, newSolved, true)
            }
            syncFriendCirclesScore(effectiveUid, circles, safeName, newXp)
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "incrementStatsAndLeaderboard failed", e)
            Result.failure(e)
        }
    }

    suspend fun setLeaderboardOptIn(
        optedIn: Boolean,
        displayName: String,
        photoUrl: String,
        targetExam: String
    ): Result<Unit> {
        return try {
            val uid = LOCAL_STUDENT_UID
            val existingEntity = dao.getRecord(COL_USER_STATS, STATS_RECORD_ID)
            val prev = existingEntity?.let { runCatching { decodeUserStats(it, uid) }.getOrNull() }
            val safeName = displayName.trim().take(80).ifBlank { prev?.displayName ?: "Student" }
            val safePhoto = photoUrl.trim().take(500)
            val safeExam = targetExam.trim().take(60).ifBlank { prev?.targetExam ?: "JEE" }
            val totalXp = prev?.totalXp ?: 0
            val streak = prev?.currentStreak ?: 0
            val solved = prev?.totalQuestionsSolved ?: 0
            val correct = prev?.totalCorrect ?: 0
            val acc = if (solved > 0) ((correct * 100) / solved).coerceIn(0, 100) else 0
            val now = System.currentTimeMillis()

            val updated = UserStudyStats(
                id = STATS_RECORD_ID,
                userId = uid,
                displayName = safeName,
                photoUrl = safePhoto,
                targetExam = safeExam,
                totalXp = totalXp,
                currentStreak = streak,
                longestStreak = prev?.longestStreak ?: streak,
                lastActiveDayKey = prev?.lastActiveDayKey ?: "",
                totalQuestionsSolved = solved,
                totalCorrect = correct,
                totalStudyMinutes = prev?.totalStudyMinutes ?: 0,
                optedInLeaderboard = optedIn,
                friendCircleIds = (prev?.friendCircleIds ?: emptyList()).take(20),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_USER_STATS,
                    recordId = STATS_RECORD_ID,
                    payloadJson = encodeUserStats(updated).toString(),
                    createdAtMs = existingEntity?.createdAtMs ?: now,
                    updatedAtMs = now
                )
            )
            syncLeaderboardEntry(uid, safeName, safePhoto, safeExam, totalXp, streak, acc, solved, optedIn)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "setLeaderboardOptIn failed", e)
            Result.failure(e)
        }
    }

    private suspend fun syncLeaderboardEntry(
        uid: String,
        displayName: String,
        photoUrl: String,
        targetExam: String,
        totalXp: Int,
        currentStreak: Int,
        accuracyPercent: Int,
        totalSolved: Int,
        optedIn: Boolean
    ) {
        runCatching {
            val now = System.currentTimeMillis()
            val entry = LeaderboardEntry(
                id = uid,
                userId = uid,
                displayName = displayName.take(80).ifBlank { "Student" },
                photoUrl = photoUrl.take(500),
                targetExam = targetExam.take(60).ifBlank { "JEE" },
                totalXp = totalXp.coerceIn(0, 10_000_000),
                currentStreak = currentStreak.coerceIn(0, 3650),
                accuracyPercent = accuracyPercent.coerceIn(0, 100),
                totalSolved = totalSolved.coerceIn(0, 1_000_000),
                optedIn = optedIn,
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            val existing = dao.getRecord(COL_LEADERBOARD, uid)
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_LEADERBOARD,
                    recordId = uid,
                    payloadJson = encodeLeaderboardEntry(entry).toString(),
                    createdAtMs = existing?.createdAtMs ?: now,
                    updatedAtMs = now
                )
            )
        }
    }

    private suspend fun syncFriendCirclesScore(
        uid: String,
        circleIds: List<String>,
        displayName: String,
        totalXp: Int
    ) {
        circleIds.take(10).forEach { code ->
            runCatching {
                val entity = dao.getRecord(COL_FRIEND_CIRCLES, code) ?: return@runCatching
                val circle = decodeFriendCircle(entity)
                if (uid in circle.memberUids) {
                    val now = System.currentTimeMillis()
                    val updated = circle.copy(
                        memberNames = circle.memberNames + (uid to displayName),
                        memberScores = circle.memberScores + (uid to totalXp.toLong()),
                        updatedAt = Timestamp.fromEpochMillis(now)
                    )
                    dao.upsert(entity.copy(payloadJson = encodeFriendCircle(updated).toString(), updatedAtMs = now))
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Local Study Squads (On-Device Circles)
    // -------------------------------------------------------------------------

    suspend fun createFriendCircle(
        circleName: String,
        displayName: String,
        currentXp: Int
    ): Result<String> {
        return try {
            val uid = LOCAL_STUDENT_UID
            val code = AcademicSuiteLogic.generateInviteCode(8)
            val now = System.currentTimeMillis()
            val safeName = circleName.trim().take(80).ifBlank { "Study Squad" }
            val safeMemberName = displayName.trim().take(80).ifBlank { "Student" }
            val circle = FriendCircle(
                id = code,
                name = safeName,
                inviteCode = code,
                ownerUid = uid,
                memberUids = listOf(uid),
                memberNames = mapOf(uid to safeMemberName),
                memberScores = mapOf(uid to currentXp.toLong()),
                createdAt = Timestamp.fromEpochMillis(now),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_FRIEND_CIRCLES,
                    recordId = code,
                    payloadJson = encodeFriendCircle(circle).toString(),
                    createdAtMs = now,
                    updatedAtMs = now
                )
            )
            addCircleToUserStats(uid, code, safeMemberName, currentXp)
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "createFriendCircle failed", e)
            Result.failure(e)
        }
    }

    suspend fun joinFriendCircle(
        rawInviteCode: String,
        displayName: String,
        currentXp: Int
    ): Result<String> {
        val code = AcademicSuiteLogic.normalizeInviteCode(rawInviteCode)
        if (code.length < 6) {
            return Result.failure(IllegalArgumentException("Invite code must be at least 6 characters."))
        }
        return try {
            val uid = LOCAL_STUDENT_UID
            val entity = dao.getRecord(COL_FRIEND_CIRCLES, code)
                ?: return Result.failure(
                    IllegalStateException("Squad '$code' was not found on this device. Create a study squad here to track goals locally.")
                )
            val existing = decodeFriendCircle(entity)
            val safeMemberName = displayName.trim().take(80).ifBlank { "Student" }
            val updatedMembers = if (uid in existing.memberUids) existing.memberUids else existing.memberUids + uid
            val now = System.currentTimeMillis()
            val updated = existing.copy(
                memberUids = updatedMembers,
                memberNames = existing.memberNames + (uid to safeMemberName),
                memberScores = existing.memberScores + (uid to currentXp.toLong()),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(entity.copy(payloadJson = encodeFriendCircle(updated).toString(), updatedAtMs = now))
            addCircleToUserStats(uid, code, safeMemberName, currentXp)
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "joinFriendCircle failed", e)
            Result.failure(e)
        }
    }

    private suspend fun addCircleToUserStats(
        uid: String,
        code: String,
        displayName: String,
        currentXp: Int
    ) {
        runCatching {
            val existingEntity = dao.getRecord(COL_USER_STATS, STATS_RECORD_ID)
            val prev = existingEntity?.let { runCatching { decodeUserStats(it, uid) }.getOrNull() }
            val now = System.currentTimeMillis()
            val updated = (prev ?: UserStudyStats(
                id = STATS_RECORD_ID,
                userId = uid,
                displayName = displayName,
                totalXp = currentXp.coerceAtLeast(0)
            )).copy(
                friendCircleIds = ((prev?.friendCircleIds ?: emptyList()) + code).distinct().take(20),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_USER_STATS,
                    recordId = STATS_RECORD_ID,
                    payloadJson = encodeUserStats(updated).toString(),
                    createdAtMs = existingEntity?.createdAtMs ?: now,
                    updatedAtMs = now
                )
            )
        }
    }

    // -------------------------------------------------------------------------
    // JSON Codecs
    // -------------------------------------------------------------------------

    private fun encodeStudyPlan(p: StudyPlan): JSONObject = JSONObject().apply {
        put("userId", p.userId.ifBlank { LOCAL_STUDENT_UID })
        put("title", p.title)
        put("examTrack", p.examTrack)
        put("examDateLabel", p.examDateLabel)
        put("daysRemaining", p.daysRemaining)
        put("dailyHours", p.dailyHours)
        put("weakAreas", LocalJsonHelpers.stringListToJson(p.weakAreas))
        put("language", p.language)
        put("strategyOverview", p.strategyOverview)
        put("tasks", JSONArray().apply {
            p.tasks.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("dayLabel", t.dayLabel)
                    put("timeSlot", t.timeSlot)
                    put("subject", t.subject)
                    put("topic", t.topic)
                    put("activityType", t.activityType)
                    put("durationMinutes", t.durationMinutes)
                    put("priority", t.priority)
                })
            }
        })
        put("completedTaskIds", LocalJsonHelpers.stringListToJson(p.completedTaskIds))
    }

    private fun decodeStudyPlan(entity: LocalRecordEntity, fallbackUid: String): StudyPlan {
        val obj = JSONObject(entity.payloadJson)
        val arr = obj.optJSONArray("tasks")
        val tasks = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val t = arr.optJSONObject(i) ?: continue
                    add(
                        StudyPlanSlot(
                            id = t.optString("id", "slot_${i + 1}"),
                            dayLabel = t.optString("dayLabel", ""),
                            timeSlot = t.optString("timeSlot", ""),
                            subject = t.optString("subject", ""),
                            topic = t.optString("topic", ""),
                            activityType = t.optString("activityType", "CONCEPT"),
                            durationMinutes = t.optInt("durationMinutes", 60),
                            priority = t.optString("priority", "HIGH")
                        )
                    )
                }
            }
        }
        return StudyPlan(
            id = entity.recordId,
            userId = obj.optString("userId", fallbackUid),
            title = obj.optString("title", ""),
            examTrack = obj.optString("examTrack", ""),
            examDateLabel = obj.optString("examDateLabel", ""),
            daysRemaining = obj.optInt("daysRemaining", 30),
            dailyHours = obj.optInt("dailyHours", 4),
            weakAreas = LocalJsonHelpers.jsonToStringList(obj.optJSONArray("weakAreas")),
            language = obj.optString("language", AppLanguage.EN.name),
            strategyOverview = obj.optString("strategyOverview", ""),
            tasks = tasks,
            completedTaskIds = LocalJsonHelpers.jsonToStringList(obj.optJSONArray("completedTaskIds")),
            createdAt = Timestamp.fromEpochMillis(entity.createdAtMs),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }

    private fun encodeFlashcard(c: FlashcardItem): JSONObject = JSONObject().apply {
        put("userId", c.userId.ifBlank { LOCAL_STUDENT_UID })
        put("subject", c.subject)
        put("topic", c.topic)
        put("front", c.front)
        put("back", c.back)
        put("hint", c.hint)
        put("language", c.language)
        put("intervalDays", c.intervalDays)
        put("easeFactor", c.easeFactor)
        put("repetitions", c.repetitions)
        put("nextReviewEpochMs", c.nextReviewEpochMs)
        c.lastReviewedAt?.let { put("lastReviewedMs", it.toEpochMillis()) }
    }

    private fun decodeFlashcard(entity: LocalRecordEntity, fallbackUid: String): FlashcardItem {
        val obj = JSONObject(entity.payloadJson)
        val lastRevMs = if (obj.has("lastReviewedMs") && !obj.isNull("lastReviewedMs")) {
            obj.optLong("lastReviewedMs", 0L).takeIf { it > 0L }
        } else null
        return FlashcardItem(
            id = entity.recordId,
            userId = obj.optString("userId", fallbackUid),
            subject = obj.optString("subject", "General"),
            topic = obj.optString("topic", ""),
            front = obj.optString("front", ""),
            back = obj.optString("back", ""),
            hint = obj.optString("hint", ""),
            language = obj.optString("language", AppLanguage.EN.name),
            intervalDays = obj.optInt("intervalDays", 0),
            easeFactor = obj.optDouble("easeFactor", 2.5),
            repetitions = obj.optInt("repetitions", 0),
            nextReviewEpochMs = obj.optLong("nextReviewEpochMs", 0L),
            lastReviewedAt = lastRevMs?.let { Timestamp.fromEpochMillis(it) },
            createdAt = Timestamp.fromEpochMillis(entity.createdAtMs),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }

    private fun encodeMistake(m: MistakeEntry): JSONObject = JSONObject().apply {
        put("userId", m.userId.ifBlank { LOCAL_STUDENT_UID })
        put("questionText", m.questionText)
        put("subject", m.subject)
        put("topic", m.topic)
        put("sourceFeature", m.sourceFeature)
        put("options", LocalJsonHelpers.stringListToJson(m.options))
        put("selectedIndex", m.selectedIndex)
        put("correctIndex", m.correctIndex)
        put("selectedAnswer", m.selectedAnswer)
        put("correctAnswer", m.correctAnswer)
        put("wrongReason", m.wrongReason)
        put("conceptFix", m.conceptFix)
        put("language", m.language)
        put("resolved", m.resolved)
        put("reviewCount", m.reviewCount)
    }

    private fun decodeMistake(entity: LocalRecordEntity, fallbackUid: String): MistakeEntry {
        val obj = JSONObject(entity.payloadJson)
        return MistakeEntry(
            id = entity.recordId,
            userId = obj.optString("userId", fallbackUid),
            questionText = obj.optString("questionText", ""),
            subject = obj.optString("subject", "General"),
            topic = obj.optString("topic", ""),
            sourceFeature = obj.optString("sourceFeature", "QUIZ"),
            options = LocalJsonHelpers.jsonToStringList(obj.optJSONArray("options")),
            selectedIndex = obj.optInt("selectedIndex", -1),
            correctIndex = obj.optInt("correctIndex", 0),
            selectedAnswer = obj.optString("selectedAnswer", ""),
            correctAnswer = obj.optString("correctAnswer", ""),
            wrongReason = obj.optString("wrongReason", ""),
            conceptFix = obj.optString("conceptFix", ""),
            language = obj.optString("language", AppLanguage.EN.name),
            resolved = obj.optBoolean("resolved", false),
            reviewCount = obj.optInt("reviewCount", 0),
            createdAt = Timestamp.fromEpochMillis(entity.createdAtMs),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }

    private fun encodeEvaluation(e: AnswerEvaluation): JSONObject = JSONObject().apply {
        put("userId", e.userId.ifBlank { LOCAL_STUDENT_UID })
        put("examTrack", e.examTrack)
        put("subject", e.subject)
        put("questionPrompt", e.questionPrompt)
        put("studentAnswerText", e.studentAnswerText)
        put("maxMarks", e.maxMarks)
        put("awardedMarks", e.awardedMarks)
        put("overallFeedback", e.overallFeedback)
        put("criteriaBreakdown", JSONArray().apply {
            e.criteriaBreakdown.forEach { c ->
                put(JSONObject().apply {
                    put("criterion", c.criterion)
                    put("score", c.score)
                    put("maxScore", c.maxScore)
                    put("remark", c.remark)
                })
            }
        })
        put("strengths", LocalJsonHelpers.stringListToJson(e.strengths))
        put("improvements", LocalJsonHelpers.stringListToJson(e.improvements))
        put("modelRewrite", e.modelRewrite)
        put("language", e.language)
    }

    private fun decodeEvaluation(entity: LocalRecordEntity, fallbackUid: String): AnswerEvaluation {
        val obj = JSONObject(entity.payloadJson)
        val cArr = obj.optJSONArray("criteriaBreakdown")
        val criteria = buildList {
            if (cArr != null) {
                for (i in 0 until cArr.length()) {
                    val c = cArr.optJSONObject(i) ?: continue
                    add(
                        RubricCriterionGrade(
                            criterion = c.optString("criterion", ""),
                            score = c.optDouble("score", 0.0),
                            maxScore = c.optDouble("maxScore", 0.0),
                            remark = c.optString("remark", "")
                        )
                    )
                }
            }
        }
        return AnswerEvaluation(
            id = entity.recordId,
            userId = obj.optString("userId", fallbackUid),
            examTrack = obj.optString("examTrack", ""),
            subject = obj.optString("subject", "General"),
            questionPrompt = obj.optString("questionPrompt", ""),
            studentAnswerText = obj.optString("studentAnswerText", ""),
            maxMarks = obj.optDouble("maxMarks", 10.0),
            awardedMarks = obj.optDouble("awardedMarks", 0.0),
            overallFeedback = obj.optString("overallFeedback", ""),
            criteriaBreakdown = criteria,
            strengths = LocalJsonHelpers.jsonToStringList(obj.optJSONArray("strengths")),
            improvements = LocalJsonHelpers.jsonToStringList(obj.optJSONArray("improvements")),
            modelRewrite = obj.optString("modelRewrite", ""),
            language = obj.optString("language", AppLanguage.EN.name),
            createdAt = Timestamp.fromEpochMillis(entity.createdAtMs),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }

    private fun encodePerformanceLog(l: PerformanceLog): JSONObject = JSONObject().apply {
        put("userId", l.userId.ifBlank { LOCAL_STUDENT_UID })
        put("sourceFeature", l.sourceFeature)
        put("examTrack", l.examTrack)
        put("subject", l.subject)
        put("topic", l.topic)
        put("totalQuestions", l.totalQuestions)
        put("correctCount", l.correctCount)
        put("wrongCount", l.wrongCount)
        put("skippedCount", l.skippedCount)
        put("scoredMarks", l.scoredMarks)
        put("maxMarks", l.maxMarks)
        put("accuracyPercent", l.accuracyPercent)
        put("avgSecondsPerQuestion", l.avgSecondsPerQuestion)
        put("durationSeconds", l.durationSeconds)
    }

    private fun decodePerformanceLog(entity: LocalRecordEntity, fallbackUid: String): PerformanceLog {
        val obj = JSONObject(entity.payloadJson)
        return PerformanceLog(
            id = entity.recordId,
            userId = obj.optString("userId", fallbackUid),
            sourceFeature = obj.optString("sourceFeature", ""),
            examTrack = obj.optString("examTrack", ""),
            subject = obj.optString("subject", "General"),
            topic = obj.optString("topic", ""),
            totalQuestions = obj.optInt("totalQuestions", 0),
            correctCount = obj.optInt("correctCount", 0),
            wrongCount = obj.optInt("wrongCount", 0),
            skippedCount = obj.optInt("skippedCount", 0),
            scoredMarks = obj.optDouble("scoredMarks", 0.0),
            maxMarks = obj.optDouble("maxMarks", 0.0),
            accuracyPercent = obj.optInt("accuracyPercent", 0),
            avgSecondsPerQuestion = obj.optInt("avgSecondsPerQuestion", 0),
            durationSeconds = obj.optInt("durationSeconds", 0),
            createdAt = Timestamp.fromEpochMillis(entity.createdAtMs),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }

    private fun encodeUserStats(s: UserStudyStats): JSONObject = JSONObject().apply {
        put("userId", s.userId.ifBlank { LOCAL_STUDENT_UID })
        put("displayName", s.displayName)
        put("photoUrl", s.photoUrl)
        put("targetExam", s.targetExam)
        put("totalXp", s.totalXp)
        put("currentStreak", s.currentStreak)
        put("longestStreak", s.longestStreak)
        put("lastActiveDayKey", s.lastActiveDayKey)
        put("totalQuestionsSolved", s.totalQuestionsSolved)
        put("totalCorrect", s.totalCorrect)
        put("totalStudyMinutes", s.totalStudyMinutes)
        put("optedInLeaderboard", s.optedInLeaderboard)
        put("friendCircleIds", LocalJsonHelpers.stringListToJson(s.friendCircleIds))
    }

    private fun decodeUserStats(entity: LocalRecordEntity, fallbackUid: String): UserStudyStats {
        val obj = JSONObject(entity.payloadJson)
        return UserStudyStats(
            id = entity.recordId,
            userId = obj.optString("userId", fallbackUid),
            displayName = obj.optString("displayName", "Student"),
            photoUrl = obj.optString("photoUrl", ""),
            targetExam = obj.optString("targetExam", "JEE"),
            totalXp = obj.optInt("totalXp", 0),
            currentStreak = obj.optInt("currentStreak", 0),
            longestStreak = obj.optInt("longestStreak", 0),
            lastActiveDayKey = obj.optString("lastActiveDayKey", ""),
            totalQuestionsSolved = obj.optInt("totalQuestionsSolved", 0),
            totalCorrect = obj.optInt("totalCorrect", 0),
            totalStudyMinutes = obj.optInt("totalStudyMinutes", 0),
            optedInLeaderboard = obj.optBoolean("optedInLeaderboard", false),
            friendCircleIds = LocalJsonHelpers.jsonToStringList(obj.optJSONArray("friendCircleIds")),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }

    private fun encodeLeaderboardEntry(e: LeaderboardEntry): JSONObject = JSONObject().apply {
        put("userId", e.userId.ifBlank { LOCAL_STUDENT_UID })
        put("displayName", e.displayName)
        put("photoUrl", e.photoUrl)
        put("targetExam", e.targetExam)
        put("totalXp", e.totalXp)
        put("currentStreak", e.currentStreak)
        put("accuracyPercent", e.accuracyPercent)
        put("totalSolved", e.totalSolved)
        put("optedIn", e.optedIn)
    }

    private fun decodeLeaderboardEntry(entity: LocalRecordEntity, fallbackUid: String): LeaderboardEntry {
        val obj = JSONObject(entity.payloadJson)
        return LeaderboardEntry(
            id = entity.recordId,
            userId = obj.optString("userId", fallbackUid),
            displayName = obj.optString("displayName", "Student"),
            photoUrl = obj.optString("photoUrl", ""),
            targetExam = obj.optString("targetExam", "JEE"),
            totalXp = obj.optInt("totalXp", 0),
            currentStreak = obj.optInt("currentStreak", 0),
            accuracyPercent = obj.optInt("accuracyPercent", 0),
            totalSolved = obj.optInt("totalSolved", 0),
            optedIn = obj.optBoolean("optedIn", true),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }

    private fun encodeFriendCircle(c: FriendCircle): JSONObject = JSONObject().apply {
        put("name", c.name)
        put("inviteCode", c.inviteCode)
        put("ownerUid", c.ownerUid)
        put("memberUids", LocalJsonHelpers.stringListToJson(c.memberUids))
        put("memberNames", LocalJsonHelpers.stringMapToJson(c.memberNames))
        put("memberScores", LocalJsonHelpers.stringLongMapToJson(c.memberScores))
    }

    private fun decodeFriendCircle(entity: LocalRecordEntity): FriendCircle {
        val obj = JSONObject(entity.payloadJson)
        return FriendCircle(
            id = entity.recordId,
            name = obj.optString("name", ""),
            inviteCode = obj.optString("inviteCode", entity.recordId),
            ownerUid = obj.optString("ownerUid", LOCAL_STUDENT_UID),
            memberUids = LocalJsonHelpers.jsonToStringList(obj.optJSONArray("memberUids")),
            memberNames = LocalJsonHelpers.jsonToStringMap(obj.optJSONObject("memberNames")),
            memberScores = LocalJsonHelpers.jsonToStringLongMap(obj.optJSONObject("memberScores")),
            createdAt = Timestamp.fromEpochMillis(entity.createdAtMs),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }
}
