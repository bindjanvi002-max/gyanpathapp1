package com.example.data

import android.content.Context
import android.util.Log
import com.example.data.local.GyanPathLocalDatabase
import com.example.data.local.LOCAL_STUDENT_UID
import com.example.data.local.LocalJsonHelpers
import com.example.data.local.LocalRecordDao
import com.example.data.local.LocalRecordEntity
import com.example.model.AppLanguage
import com.example.model.CHAPTER_TEST_TOTAL_MARKS
import com.example.model.ChapterGradingAiResult
import com.example.model.ChapterQuestionGrade
import com.example.model.ChapterQuestionType
import com.example.model.ChapterTestAiResult
import com.example.model.ChapterTestPaper
import com.example.model.ChapterTestQuestion
import com.example.model.ChapterTestScoringMode
import com.example.model.ChapterTestSection
import com.example.model.QuizDifficulty
import com.example.model.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class FirestoreChapterTestRepository(private val dao: LocalRecordDao) {

    constructor(context: Context) : this(
        GyanPathLocalDatabase.getInstance(context).recordDao()
    )

    companion object {
        private const val TAG = "LocalChapterTestRepo"
        private const val COL_CHAPTER_TESTS = "chapterTests"
    }

    fun observeTests(userId: String): Flow<List<ChapterTestPaper>> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeCollection(COL_CHAPTER_TESTS).map { entities ->
            entities.mapNotNull { entity ->
                runCatching { decodePaper(entity, uid) }
                    .onFailure { Log.w(TAG, "Skipping corrupt chapter test ${entity.recordId}", it) }
                    .getOrNull()
            }
        }
    }

    suspend fun createTestPaper(
        sourceSummary: String,
        language: AppLanguage,
        difficulty: QuizDifficulty,
        aiResult: ChapterTestAiResult,
    ): Result<String> {
        return try {
            val now = System.currentTimeMillis()
            val id = UUID.randomUUID().toString()
            val safeQuestions = aiResult.questions.take(50).mapIndexed { idx, q ->
                ChapterTestQuestion(
                    id = q.id.trim().ifBlank { "q_${idx + 1}" }.take(40),
                    section = q.sectionEnum().code,
                    questionType = q.typeEnum().code,
                    marks = q.marks.coerceIn(1, 10),
                    prompt = q.prompt.trim().ifBlank { "Question ${idx + 1}" }.take(1200),
                    options = q.options.map { it.trim().take(400) }.filter { it.isNotEmpty() }.take(4),
                    correctOptionIndex = q.correctOptionIndex.coerceIn(0, 3),
                    hint = q.hint.trim().take(400),
                    modelAnswer = q.modelAnswer.trim().ifBlank { "Refer to key chapter concepts." }.take(2400),
                    markingPoints = q.markingPoints.map { it.trim().take(300) }.filter { it.isNotEmpty() }.take(8)
                )
            }
            val computedTotalMarks = safeQuestions.sumOf { it.marks }.coerceIn(1, CHAPTER_TEST_TOTAL_MARKS)
            val paper = ChapterTestPaper(
                id = id,
                userId = LOCAL_STUDENT_UID,
                title = aiResult.title.trim().ifBlank { "Chapter 50-MCQ Test" }.take(150),
                subject = aiResult.subject.trim().ifBlank { "General" }.take(60),
                sourceSummary = sourceSummary.trim().ifBlank { "Uploaded chapter" }.take(300),
                language = language.code,
                difficulty = difficulty.code,
                scoringMode = aiResult.scoringMode.code,
                totalMarks = computedTotalMarks,
                questions = safeQuestions,
                submittedMcqAnswers = emptyMap(),
                submittedTextAnswers = emptyMap(),
                grades = emptyList(),
                totalAwardedMarks = 0.0,
                overallFeedback = "",
                graded = false,
                createdAt = Timestamp.fromEpochMillis(now),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_CHAPTER_TESTS,
                    recordId = id,
                    payloadJson = encodePaper(paper).toString(),
                    createdAtMs = now,
                    updatedAtMs = now
                )
            )
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "createTestPaper failed", e)
            Result.failure(e)
        }
    }

    suspend fun saveAttemptAndGrades(
        testId: String,
        mcqAnswers: Map<String, Int>,
        textAnswers: Map<String, String>,
        gradingResult: ChapterGradingAiResult,
        maxTotalMarks: Int = CHAPTER_TEST_TOTAL_MARKS,
    ): Result<Unit> {
        return try {
            val entity = dao.getRecord(COL_CHAPTER_TESTS, testId)
                ?: return Result.failure(IllegalStateException("Chapter test not found."))
            val current = decodePaper(entity, LOCAL_STUDENT_UID)
            val safeMcqs = mcqAnswers.entries
                .filter { it.key.isNotBlank() }
                .take(50)
                .associate { it.key.take(40) to it.value.coerceIn(0, 3) }
            val safeText = textAnswers.entries
                .filter { it.key.isNotBlank() }
                .take(50)
                .associate { it.key.take(40) to it.value.trim().take(3000) }
            val safeGrades = gradingResult.grades.take(50).map { g ->
                ChapterQuestionGrade(
                    questionId = g.questionId.trim().take(40),
                    awardedMarks = g.awardedMarks.coerceIn(-4.0, g.maxMarks.toDouble().coerceAtLeast(1.0)),
                    maxMarks = g.maxMarks.coerceIn(1, 10),
                    feedback = g.feedback.trim().take(800),
                    missingPoints = g.missingPoints.map { it.trim().take(250) }.filter { it.isNotEmpty() }.take(6)
                )
            }
            val maxBound = maxTotalMarks.coerceIn(1, CHAPTER_TEST_TOTAL_MARKS).toDouble()
            val now = System.currentTimeMillis()
            val updated = current.copy(
                submittedMcqAnswers = safeMcqs,
                submittedTextAnswers = safeText,
                grades = safeGrades,
                totalAwardedMarks = gradingResult.totalAwardedMarks.coerceIn(-50.0, maxBound),
                overallFeedback = gradingResult.overallFeedback.trim().take(2000),
                graded = true,
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                entity.copy(
                    payloadJson = encodePaper(updated).toString(),
                    updatedAtMs = now
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "saveAttemptAndGrades failed", e)
            Result.failure(e)
        }
    }

    suspend fun resetAttempt(testId: String): Result<Unit> {
        return try {
            val entity = dao.getRecord(COL_CHAPTER_TESTS, testId)
                ?: return Result.failure(IllegalStateException("Chapter test not found."))
            val current = decodePaper(entity, LOCAL_STUDENT_UID)
            val now = System.currentTimeMillis()
            val updated = current.copy(
                submittedMcqAnswers = emptyMap(),
                submittedTextAnswers = emptyMap(),
                grades = emptyList(),
                totalAwardedMarks = 0.0,
                overallFeedback = "",
                graded = false,
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                entity.copy(
                    payloadJson = encodePaper(updated).toString(),
                    updatedAtMs = now
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "resetAttempt failed", e)
            Result.failure(e)
        }
    }

    suspend fun deleteTestPaper(testId: String): Result<Unit> {
        return try {
            dao.delete(COL_CHAPTER_TESTS, testId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "deleteTestPaper failed", e)
            Result.failure(e)
        }
    }

    private fun encodePaper(paper: ChapterTestPaper): JSONObject = JSONObject().apply {
        put("userId", paper.userId.ifBlank { LOCAL_STUDENT_UID })
        put("title", paper.title)
        put("subject", paper.subject)
        put("sourceSummary", paper.sourceSummary)
        put("language", paper.language)
        put("difficulty", paper.difficulty)
        put("scoringMode", paper.scoringMode)
        put("totalMarks", paper.totalMarks)
        put("questions", JSONArray().apply {
            paper.questions.forEach { q ->
                put(JSONObject().apply {
                    put("id", q.id)
                    put("section", q.section)
                    put("questionType", q.questionType)
                    put("marks", q.marks)
                    put("prompt", q.prompt)
                    put("options", LocalJsonHelpers.stringListToJson(q.options))
                    put("correctOptionIndex", q.correctOptionIndex)
                    put("hint", q.hint)
                    put("modelAnswer", q.modelAnswer)
                    put("markingPoints", LocalJsonHelpers.stringListToJson(q.markingPoints))
                })
            }
        })
        put("submittedMcqAnswers", LocalJsonHelpers.stringIntMapToJson(paper.submittedMcqAnswers))
        put("submittedTextAnswers", LocalJsonHelpers.stringMapToJson(paper.submittedTextAnswers))
        put("grades", JSONArray().apply {
            paper.grades.forEach { g ->
                put(JSONObject().apply {
                    put("questionId", g.questionId)
                    put("awardedMarks", g.awardedMarks)
                    put("maxMarks", g.maxMarks)
                    put("feedback", g.feedback)
                    put("missingPoints", LocalJsonHelpers.stringListToJson(g.missingPoints))
                })
            }
        })
        put("totalAwardedMarks", paper.totalAwardedMarks)
        put("overallFeedback", paper.overallFeedback)
        put("graded", paper.graded)
    }

    private fun decodePaper(entity: LocalRecordEntity, fallbackUid: String): ChapterTestPaper {
        val obj = JSONObject(entity.payloadJson)
        val qArr = obj.optJSONArray("questions")
        val questions = buildList {
            if (qArr != null) {
                for (i in 0 until qArr.length()) {
                    val q = qArr.optJSONObject(i) ?: continue
                    add(
                        ChapterTestQuestion(
                            id = q.optString("id", "q_${i + 1}"),
                            section = q.optString("section", ChapterTestSection.A.code),
                            questionType = q.optString("questionType", ChapterQuestionType.MCQ.code),
                            marks = q.optInt("marks", 4),
                            prompt = q.optString("prompt", ""),
                            options = LocalJsonHelpers.jsonToStringList(q.optJSONArray("options")),
                            correctOptionIndex = q.optInt("correctOptionIndex", 0),
                            hint = q.optString("hint", ""),
                            modelAnswer = q.optString("modelAnswer", ""),
                            markingPoints = LocalJsonHelpers.jsonToStringList(q.optJSONArray("markingPoints"))
                        )
                    )
                }
            }
        }
        val gArr = obj.optJSONArray("grades")
        val grades = buildList {
            if (gArr != null) {
                for (i in 0 until gArr.length()) {
                    val g = gArr.optJSONObject(i) ?: continue
                    add(
                        ChapterQuestionGrade(
                            questionId = g.optString("questionId", ""),
                            awardedMarks = g.optDouble("awardedMarks", 0.0),
                            maxMarks = g.optInt("maxMarks", 4),
                            feedback = g.optString("feedback", ""),
                            missingPoints = LocalJsonHelpers.jsonToStringList(g.optJSONArray("missingPoints"))
                        )
                    )
                }
            }
        }
        return ChapterTestPaper(
            id = entity.recordId,
            userId = obj.optString("userId", fallbackUid),
            title = obj.optString("title", ""),
            subject = obj.optString("subject", "General"),
            sourceSummary = obj.optString("sourceSummary", ""),
            language = obj.optString("language", AppLanguage.EN.code),
            difficulty = obj.optString("difficulty", QuizDifficulty.MIXED.code),
            scoringMode = obj.optString("scoringMode", ChapterTestScoringMode.COMPETITIVE.code),
            totalMarks = obj.optInt("totalMarks", CHAPTER_TEST_TOTAL_MARKS),
            questions = questions,
            submittedMcqAnswers = LocalJsonHelpers.jsonToStringIntMap(obj.optJSONObject("submittedMcqAnswers")),
            submittedTextAnswers = LocalJsonHelpers.jsonToStringMap(obj.optJSONObject("submittedTextAnswers")),
            grades = grades,
            totalAwardedMarks = obj.optDouble("totalAwardedMarks", 0.0),
            overallFeedback = obj.optString("overallFeedback", ""),
            graded = obj.optBoolean("graded", false),
            createdAt = Timestamp.fromEpochMillis(entity.createdAtMs),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }
}
