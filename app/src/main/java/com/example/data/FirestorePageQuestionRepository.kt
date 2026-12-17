package com.example.data

import android.content.Context
import android.util.Log
import com.example.data.local.GyanPathLocalDatabase
import com.example.data.local.LOCAL_STUDENT_UID
import com.example.data.local.LocalJsonHelpers
import com.example.data.local.LocalRecordDao
import com.example.data.local.LocalRecordEntity
import com.example.model.AppLanguage
import com.example.model.ExtractedLineQuestion
import com.example.model.PageExtractionAiResult
import com.example.model.PageQuestionCategory
import com.example.model.PageSourceType
import com.example.model.TextbookPageAnalysis
import com.example.model.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class FirestorePageQuestionRepository(private val dao: LocalRecordDao) {

    constructor(context: Context) : this(
        GyanPathLocalDatabase.getInstance(context).recordDao()
    )

    companion object {
        private const val TAG = "LocalPageQuestionRepo"
        private const val COL_PAGE_QUESTIONS = "pageQuestions"
    }

    fun observePageAnalyses(userId: String): Flow<List<TextbookPageAnalysis>> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeCollection(COL_PAGE_QUESTIONS).map { entities ->
            entities.mapNotNull { entity ->
                runCatching { decodeAnalysis(entity, uid) }
                    .onFailure { Log.w(TAG, "Skipping corrupt page analysis ${entity.recordId}", it) }
                    .getOrNull()
            }
        }
    }

    suspend fun createPageAnalysis(
        examTrack: String,
        sourceType: PageSourceType,
        sourceLabel: String,
        pdfPageNumber: Int,
        language: AppLanguage,
        aiResult: PageExtractionAiResult,
    ): Result<String> {
        return try {
            val now = System.currentTimeMillis()
            val id = UUID.randomUUID().toString()
            val safeQuestions = aiResult.questions.take(40).mapIndexed { idx, q ->
                ExtractedLineQuestion(
                    id = q.id.trim().ifBlank { "lq_${idx + 1}" }.take(36),
                    lineNumber = q.lineNumber.coerceIn(1, 500),
                    pageSection = q.pageSection.trim().ifBlank { "Line ${idx + 1}" }.take(80),
                    quotedLine = q.quotedLine.trim().take(400),
                    category = q.categoryEnum().code,
                    questionText = q.questionText.trim().take(1200),
                    options = q.options.map { it.trim().take(280) }.filter { it.isNotBlank() }.take(4),
                    correctIndex = q.correctIndex.coerceIn(0, 3),
                    hint = q.hint.trim().take(280),
                    trapNote = q.trapNote.trim().take(450),
                    explanation = q.explanation.trim().take(1200),
                    highYield = q.highYield
                )
            }
            val analysis = TextbookPageAnalysis(
                id = id,
                userId = LOCAL_STUDENT_UID,
                title = aiResult.detectedTitle.trim().ifBlank { "Textbook Page Analysis" }.take(150),
                subject = aiResult.detectedSubject.trim().ifBlank { "Science" }.take(60),
                examTrack = examTrack.trim().ifBlank { "NEET" }.take(60),
                sourceType = sourceType.code,
                sourceLabel = sourceLabel.trim().ifBlank { sourceType.code }.take(160),
                pdfPageNumber = pdfPageNumber.coerceIn(1, 5000),
                language = language.code,
                pageSummary = aiResult.pageSummary.trim().take(1200),
                questions = safeQuestions,
                attemptedAnswers = emptyMap(),
                createdAt = Timestamp.fromEpochMillis(now),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_PAGE_QUESTIONS,
                    recordId = id,
                    payloadJson = encodeAnalysis(analysis).toString(),
                    createdAtMs = now,
                    updatedAtMs = now
                )
            )
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "createPageAnalysis failed", e)
            Result.failure(e)
        }
    }

    suspend fun updateAttemptedAnswers(
        pageId: String,
        attemptedAnswers: Map<String, Int>,
    ): Result<Unit> {
        return try {
            val entity = dao.getRecord(COL_PAGE_QUESTIONS, pageId)
                ?: return Result.failure(IllegalStateException("Page analysis not found."))
            val current = decodeAnalysis(entity, LOCAL_STUDENT_UID)
            val sanitized = attemptedAnswers.entries
                .take(40)
                .associate { (k, v) -> k.take(36) to v.coerceIn(0, 3) }
            val now = System.currentTimeMillis()
            val updated = current.copy(
                attemptedAnswers = sanitized,
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                entity.copy(
                    payloadJson = encodeAnalysis(updated).toString(),
                    updatedAtMs = now
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "updateAttemptedAnswers failed", e)
            Result.failure(e)
        }
    }

    suspend fun deletePageAnalysis(pageId: String): Result<Unit> {
        return try {
            dao.delete(COL_PAGE_QUESTIONS, pageId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "deletePageAnalysis failed", e)
            Result.failure(e)
        }
    }

    private fun encodeAnalysis(a: TextbookPageAnalysis): JSONObject = JSONObject().apply {
        put("userId", a.userId.ifBlank { LOCAL_STUDENT_UID })
        put("title", a.title)
        put("subject", a.subject)
        put("examTrack", a.examTrack)
        put("sourceType", a.sourceType)
        put("sourceLabel", a.sourceLabel)
        put("pdfPageNumber", a.pdfPageNumber)
        put("language", a.language)
        put("pageSummary", a.pageSummary)
        put("questions", JSONArray().apply {
            a.questions.forEach { q ->
                put(JSONObject().apply {
                    put("id", q.id)
                    put("lineNumber", q.lineNumber)
                    put("pageSection", q.pageSection)
                    put("quotedLine", q.quotedLine)
                    put("category", q.category)
                    put("questionText", q.questionText)
                    put("options", LocalJsonHelpers.stringListToJson(q.options))
                    put("correctIndex", q.correctIndex)
                    put("hint", q.hint)
                    put("trapNote", q.trapNote)
                    put("explanation", q.explanation)
                    put("highYield", q.highYield)
                })
            }
        })
        put("attemptedAnswers", LocalJsonHelpers.stringIntMapToJson(a.attemptedAnswers))
    }

    private fun decodeAnalysis(entity: LocalRecordEntity, fallbackUid: String): TextbookPageAnalysis {
        val obj = JSONObject(entity.payloadJson)
        val qArr = obj.optJSONArray("questions")
        val questions = buildList {
            if (qArr != null) {
                for (i in 0 until qArr.length()) {
                    val q = qArr.optJSONObject(i) ?: continue
                    add(
                        ExtractedLineQuestion(
                            id = q.optString("id", "lq_${i + 1}"),
                            lineNumber = q.optInt("lineNumber", i + 1),
                            pageSection = q.optString("pageSection", ""),
                            quotedLine = q.optString("quotedLine", ""),
                            category = q.optString("category", PageQuestionCategory.MCQ.code),
                            questionText = q.optString("questionText", ""),
                            options = LocalJsonHelpers.jsonToStringList(q.optJSONArray("options")),
                            correctIndex = q.optInt("correctIndex", 0),
                            hint = q.optString("hint", ""),
                            trapNote = q.optString("trapNote", ""),
                            explanation = q.optString("explanation", ""),
                            highYield = q.optBoolean("highYield", true)
                        )
                    )
                }
            }
        }
        return TextbookPageAnalysis(
            id = entity.recordId,
            userId = obj.optString("userId", fallbackUid),
            title = obj.optString("title", ""),
            subject = obj.optString("subject", "Science"),
            examTrack = obj.optString("examTrack", "NEET"),
            sourceType = obj.optString("sourceType", PageSourceType.GALLERY.code),
            sourceLabel = obj.optString("sourceLabel", ""),
            pdfPageNumber = obj.optInt("pdfPageNumber", 1),
            language = obj.optString("language", AppLanguage.EN.code),
            pageSummary = obj.optString("pageSummary", ""),
            questions = questions,
            attemptedAnswers = LocalJsonHelpers.jsonToStringIntMap(obj.optJSONObject("attemptedAnswers")),
            createdAt = Timestamp.fromEpochMillis(entity.createdAtMs),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }
}
