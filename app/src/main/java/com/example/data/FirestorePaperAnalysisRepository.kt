package com.example.data

import android.content.Context
import android.util.Log
import com.example.data.local.GyanPathLocalDatabase
import com.example.data.local.LOCAL_STUDENT_UID
import com.example.data.local.LocalJsonHelpers
import com.example.data.local.LocalRecordDao
import com.example.data.local.LocalRecordEntity
import com.example.model.AnalyzedTopic
import com.example.model.AppLanguage
import com.example.model.PaperAnalysisAiResult
import com.example.model.PaperAnalysisReport
import com.example.model.PredictedQuestion
import com.example.model.QuestionTypeTrend
import com.example.model.StudyPlanTask
import com.example.model.Timestamp
import com.example.model.TopicPriority
import com.example.model.TopicTrend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class FirestorePaperAnalysisRepository(private val dao: LocalRecordDao) {

    constructor(context: Context) : this(
        GyanPathLocalDatabase.getInstance(context).recordDao()
    )

    companion object {
        private const val TAG = "LocalPaperAnalysisRepo"
        private const val COL_PAPER_ANALYSES = "paperAnalyses"
    }

    fun observeReports(userId: String): Flow<List<PaperAnalysisReport>> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeCollection(COL_PAPER_ANALYSES).map { entities ->
            entities.mapNotNull { entity ->
                runCatching { decodeReport(entity, uid) }
                    .onFailure { Log.w(TAG, "Skipping corrupt paper analysis ${entity.recordId}", it) }
                    .getOrNull()
            }
        }
    }

    suspend fun createReport(
        examTrack: String,
        examKey: String = "",
        subjectFocus: String = "",
        yearSpanLabel: String,
        sourceSummary: String,
        language: AppLanguage,
        planDays: Int,
        dailyHours: Int,
        aiResult: PaperAnalysisAiResult,
        completedTaskIds: List<String> = emptyList(),
    ): Result<String> {
        return try {
            val now = System.currentTimeMillis()
            val id = UUID.randomUUID().toString()
            val safeTopics = aiResult.topics.take(25).map { t ->
                AnalyzedTopic(
                    name = t.name.trim().ifBlank { "Core Topic" }.take(120),
                    subject = t.subject.trim().ifBlank { "General" }.take(60),
                    weightagePercent = t.weightagePercent.coerceIn(0, 100),
                    priority = t.priorityEnum().name,
                    trend = t.trendEnum().name,
                    expectedReason = t.expectedReason.trim().take(500)
                )
            }
            val safeQuestionTypes = aiResult.questionTypes.take(10).map { qt ->
                QuestionTypeTrend(
                    questionType = qt.questionType.trim().ifBlank { "Objective" }.take(80),
                    sharePercent = qt.sharePercent.coerceIn(0, 100),
                    markingNote = qt.markingNote.trim().take(260)
                )
            }
            val safePredicted = sanitizePredictedQuestions(aiResult.predictedQuestions)
            val safeTasks = aiResult.studyPlanTasks.take(40).mapIndexed { idx, task ->
                StudyPlanTask(
                    id = task.id.trim().ifBlank { "t_${idx + 1}" }.take(40),
                    phaseTitle = task.phaseTitle.trim().ifBlank { "Phase 1" }.take(100),
                    dayLabel = task.dayLabel.trim().ifBlank { "Day ${idx + 1}" }.take(40),
                    topic = task.topic.trim().ifBlank { "Revision" }.take(120),
                    focusSummary = task.focusSummary.trim().take(500),
                    estimatedHours = task.estimatedHours.coerceIn(1, 24)
                )
            }
            val cleanCompleted = completedTaskIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(40)
            val report = PaperAnalysisReport(
                id = id,
                userId = LOCAL_STUDENT_UID,
                examTrack = examTrack.trim().ifBlank { "Exam" }.take(60),
                examKey = examKey.trim().take(40),
                subjectFocus = subjectFocus.trim().take(200),
                yearSpanLabel = yearSpanLabel.trim().ifBlank { "Past Papers" }.take(40),
                sourceSummary = sourceSummary.trim().ifBlank { "Uploaded papers" }.take(300),
                language = language.code,
                planDays = planDays.coerceIn(1, 365),
                dailyHours = dailyHours.coerceIn(1, 16),
                executiveSummary = aiResult.executiveSummary.trim()
                    .ifBlank { "Focus on top-weightage topics first." }.take(2000),
                topics = safeTopics,
                difficultyEasyPct = aiResult.difficultyEasyPct.coerceIn(0, 100),
                difficultyMediumPct = aiResult.difficultyMediumPct.coerceIn(0, 100),
                difficultyHardPct = aiResult.difficultyHardPct.coerceIn(0, 100),
                questionTypes = safeQuestionTypes,
                commonTraps = aiResult.commonTraps.map { it.trim().take(260) }.filter { it.isNotEmpty() }.take(10),
                predictedQuestions = safePredicted,
                expectedHotTopics = aiResult.expectedHotTopics.map { it.trim().take(160) }.filter { it.isNotEmpty() }.take(12),
                strategyTips = aiResult.strategyTips.map { it.trim().take(300) }.filter { it.isNotEmpty() }.take(12),
                studyPlanTasks = safeTasks,
                completedTaskIds = cleanCompleted,
                createdAt = Timestamp.fromEpochMillis(now),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_PAPER_ANALYSES,
                    recordId = id,
                    payloadJson = encodeReport(report).toString(),
                    createdAtMs = now,
                    updatedAtMs = now
                )
            )
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "createReport failed", e)
            Result.failure(e)
        }
    }

    suspend fun createReportFromReport(report: PaperAnalysisReport): Result<String> {
        val lang = AppLanguage.entries.firstOrNull { it.code == report.language } ?: AppLanguage.EN
        val aiResult = PaperAnalysisAiResult(
            executiveSummary = report.executiveSummary,
            topics = report.topics,
            difficultyEasyPct = report.difficultyEasyPct,
            difficultyMediumPct = report.difficultyMediumPct,
            difficultyHardPct = report.difficultyHardPct,
            questionTypes = report.questionTypes,
            commonTraps = report.commonTraps,
            predictedQuestions = report.predictedQuestions,
            expectedHotTopics = report.expectedHotTopics,
            strategyTips = report.strategyTips,
            studyPlanTasks = report.studyPlanTasks
        )
        return createReport(
            examTrack = report.examTrack,
            examKey = report.examKey,
            subjectFocus = report.subjectFocus,
            yearSpanLabel = report.yearSpanLabel,
            sourceSummary = report.sourceSummary,
            language = lang,
            planDays = report.planDays,
            dailyHours = report.dailyHours,
            aiResult = aiResult,
            completedTaskIds = report.completedTaskIds
        )
    }

    suspend fun updateCompletedTasks(reportId: String, completedTaskIds: List<String>): Result<Unit> {
        return try {
            val entity = dao.getRecord(COL_PAPER_ANALYSES, reportId)
                ?: return Result.failure(IllegalStateException("Report not found."))
            val current = decodeReport(entity, LOCAL_STUDENT_UID)
            val clean = completedTaskIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(40)
            val now = System.currentTimeMillis()
            val updated = current.copy(
                completedTaskIds = clean,
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                entity.copy(
                    payloadJson = encodeReport(updated).toString(),
                    updatedAtMs = now
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "updateCompletedTasks failed", e)
            Result.failure(e)
        }
    }

    suspend fun updatePredictedQuestions(
        reportId: String,
        predictedQuestions: List<PredictedQuestion>
    ): Result<Unit> {
        return try {
            val entity = dao.getRecord(COL_PAPER_ANALYSES, reportId)
                ?: return Result.failure(IllegalStateException("Report not found."))
            val current = decodeReport(entity, LOCAL_STUDENT_UID)
            val now = System.currentTimeMillis()
            val updated = current.copy(
                predictedQuestions = sanitizePredictedQuestions(predictedQuestions),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                entity.copy(
                    payloadJson = encodeReport(updated).toString(),
                    updatedAtMs = now
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "updatePredictedQuestions failed", e)
            Result.failure(e)
        }
    }

    suspend fun deleteReport(reportId: String): Result<Unit> {
        return try {
            dao.delete(COL_PAPER_ANALYSES, reportId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "deleteReport failed", e)
            Result.failure(e)
        }
    }

    private fun sanitizePredictedQuestions(items: List<PredictedQuestion>): List<PredictedQuestion> {
        return items.take(12).mapIndexed { idx, q ->
            PredictedQuestion(
                id = q.id.trim().ifBlank { "pq_${idx + 1}" }.take(40),
                topic = q.topic.trim().ifBlank { "Core Topic" }.take(120),
                questionType = q.questionType.trim().ifBlank { "Objective" }.take(60),
                difficulty = q.difficulty.trim().ifBlank { "MEDIUM" }.take(20),
                questionText = q.questionText.trim().take(1200),
                options = q.options.map { it.trim().take(260) }.filter { it.isNotEmpty() }.take(4),
                correctAnswer = q.correctAnswer.trim().take(260),
                stepByStepSolution = q.stepByStepSolution.trim().take(2400),
                trapWarning = q.trapWarning.trim().take(320)
            )
        }
    }

    private fun encodeReport(r: PaperAnalysisReport): JSONObject = JSONObject().apply {
        put("userId", r.userId.ifBlank { LOCAL_STUDENT_UID })
        put("examTrack", r.examTrack)
        put("examKey", r.examKey)
        put("subjectFocus", r.subjectFocus)
        put("yearSpanLabel", r.yearSpanLabel)
        put("sourceSummary", r.sourceSummary)
        put("language", r.language)
        put("planDays", r.planDays)
        put("dailyHours", r.dailyHours)
        put("executiveSummary", r.executiveSummary)
        put("topics", JSONArray().apply {
            r.topics.forEach { t ->
                put(JSONObject().apply {
                    put("name", t.name)
                    put("subject", t.subject)
                    put("weightagePercent", t.weightagePercent)
                    put("priority", t.priority)
                    put("trend", t.trend)
                    put("expectedReason", t.expectedReason)
                })
            }
        })
        put("difficultyEasyPct", r.difficultyEasyPct)
        put("difficultyMediumPct", r.difficultyMediumPct)
        put("difficultyHardPct", r.difficultyHardPct)
        put("questionTypes", JSONArray().apply {
            r.questionTypes.forEach { qt ->
                put(JSONObject().apply {
                    put("questionType", qt.questionType)
                    put("sharePercent", qt.sharePercent)
                    put("markingNote", qt.markingNote)
                })
            }
        })
        put("commonTraps", LocalJsonHelpers.stringListToJson(r.commonTraps))
        put("predictedQuestions", JSONArray().apply {
            r.predictedQuestions.forEach { q ->
                put(JSONObject().apply {
                    put("id", q.id)
                    put("topic", q.topic)
                    put("questionType", q.questionType)
                    put("difficulty", q.difficulty)
                    put("questionText", q.questionText)
                    put("options", LocalJsonHelpers.stringListToJson(q.options))
                    put("correctAnswer", q.correctAnswer)
                    put("stepByStepSolution", q.stepByStepSolution)
                    put("trapWarning", q.trapWarning)
                })
            }
        })
        put("expectedHotTopics", LocalJsonHelpers.stringListToJson(r.expectedHotTopics))
        put("strategyTips", LocalJsonHelpers.stringListToJson(r.strategyTips))
        put("studyPlanTasks", JSONArray().apply {
            r.studyPlanTasks.forEach { task ->
                put(JSONObject().apply {
                    put("id", task.id)
                    put("phaseTitle", task.phaseTitle)
                    put("dayLabel", task.dayLabel)
                    put("topic", task.topic)
                    put("focusSummary", task.focusSummary)
                    put("estimatedHours", task.estimatedHours)
                })
            }
        })
        put("completedTaskIds", LocalJsonHelpers.stringListToJson(r.completedTaskIds))
    }

    private fun decodeReport(entity: LocalRecordEntity, fallbackUid: String): PaperAnalysisReport {
        val obj = JSONObject(entity.payloadJson)
        val topicsArr = obj.optJSONArray("topics")
        val topics = buildList {
            if (topicsArr != null) {
                for (i in 0 until topicsArr.length()) {
                    val t = topicsArr.optJSONObject(i) ?: continue
                    add(
                        AnalyzedTopic(
                            name = t.optString("name", ""),
                            subject = t.optString("subject", ""),
                            weightagePercent = t.optInt("weightagePercent", 0),
                            priority = t.optString("priority", TopicPriority.HIGH.name),
                            trend = t.optString("trend", TopicTrend.CONSISTENT.name),
                            expectedReason = t.optString("expectedReason", "")
                        )
                    )
                }
            }
        }
        val qtArr = obj.optJSONArray("questionTypes")
        val questionTypes = buildList {
            if (qtArr != null) {
                for (i in 0 until qtArr.length()) {
                    val qt = qtArr.optJSONObject(i) ?: continue
                    add(
                        QuestionTypeTrend(
                            questionType = qt.optString("questionType", ""),
                            sharePercent = qt.optInt("sharePercent", 0),
                            markingNote = qt.optString("markingNote", "")
                        )
                    )
                }
            }
        }
        val pqArr = obj.optJSONArray("predictedQuestions")
        val predictedQuestions = buildList {
            if (pqArr != null) {
                for (i in 0 until pqArr.length()) {
                    val q = pqArr.optJSONObject(i) ?: continue
                    add(
                        PredictedQuestion(
                            id = q.optString("id", "pq_${i + 1}"),
                            topic = q.optString("topic", ""),
                            questionType = q.optString("questionType", ""),
                            difficulty = q.optString("difficulty", "MEDIUM"),
                            questionText = q.optString("questionText", ""),
                            options = LocalJsonHelpers.jsonToStringList(q.optJSONArray("options")),
                            correctAnswer = q.optString("correctAnswer", ""),
                            stepByStepSolution = q.optString("stepByStepSolution", ""),
                            trapWarning = q.optString("trapWarning", "")
                        )
                    )
                }
            }
        }
        val tasksArr = obj.optJSONArray("studyPlanTasks")
        val studyPlanTasks = buildList {
            if (tasksArr != null) {
                for (i in 0 until tasksArr.length()) {
                    val task = tasksArr.optJSONObject(i) ?: continue
                    add(
                        StudyPlanTask(
                            id = task.optString("id", "t_${i + 1}"),
                            phaseTitle = task.optString("phaseTitle", ""),
                            dayLabel = task.optString("dayLabel", ""),
                            topic = task.optString("topic", ""),
                            focusSummary = task.optString("focusSummary", ""),
                            estimatedHours = task.optInt("estimatedHours", 2)
                        )
                    )
                }
            }
        }
        return PaperAnalysisReport(
            id = entity.recordId,
            userId = obj.optString("userId", fallbackUid),
            examTrack = obj.optString("examTrack", ""),
            examKey = obj.optString("examKey", ""),
            subjectFocus = obj.optString("subjectFocus", ""),
            yearSpanLabel = obj.optString("yearSpanLabel", ""),
            sourceSummary = obj.optString("sourceSummary", ""),
            language = obj.optString("language", AppLanguage.EN.code),
            planDays = obj.optInt("planDays", 30),
            dailyHours = obj.optInt("dailyHours", 4),
            executiveSummary = obj.optString("executiveSummary", ""),
            topics = topics,
            difficultyEasyPct = obj.optInt("difficultyEasyPct", 30),
            difficultyMediumPct = obj.optInt("difficultyMediumPct", 50),
            difficultyHardPct = obj.optInt("difficultyHardPct", 20),
            questionTypes = questionTypes,
            commonTraps = LocalJsonHelpers.jsonToStringList(obj.optJSONArray("commonTraps")),
            predictedQuestions = predictedQuestions,
            expectedHotTopics = LocalJsonHelpers.jsonToStringList(obj.optJSONArray("expectedHotTopics")),
            strategyTips = LocalJsonHelpers.jsonToStringList(obj.optJSONArray("strategyTips")),
            studyPlanTasks = studyPlanTasks,
            completedTaskIds = LocalJsonHelpers.jsonToStringList(obj.optJSONArray("completedTaskIds")),
            createdAt = Timestamp.fromEpochMillis(entity.createdAtMs),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }
}
