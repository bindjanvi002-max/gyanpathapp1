package com.example.data

import android.content.Context
import android.util.Log
import com.example.data.local.GyanPathLocalDatabase
import com.example.data.local.LOCAL_STUDENT_UID
import com.example.data.local.LocalJsonHelpers
import com.example.data.local.LocalJsonHelpers.optNullableInt
import com.example.data.local.LocalJsonHelpers.optNullableString
import com.example.data.local.LocalRecordDao
import com.example.data.local.LocalRecordEntity
import com.example.model.AppLanguage
import com.example.model.DifficultyLevel
import com.example.model.InputSource
import com.example.model.McqQuestion
import com.example.model.QuizSource
import com.example.model.ShortNotes
import com.example.model.SolvedQuestionResult
import com.example.model.StudyItem
import com.example.model.StudyStep
import com.example.model.ThemeMode
import com.example.model.Timestamp
import com.example.model.UserPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class FirestoreStudyRepository(private val dao: LocalRecordDao) {

    constructor(context: Context) : this(
        GyanPathLocalDatabase.getInstance(context).recordDao()
    )

    companion object {
        private const val TAG = "LocalStudyRepo"
        private const val COL_STUDY_ITEMS = "studyItems"
        private const val COL_PREFERENCES = "preferences"
        private const val PREF_RECORD_ID = "main"
    }

    fun observeStudyItems(userId: String): Flow<List<StudyItem>> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeCollection(COL_STUDY_ITEMS).map { entities ->
            entities.mapNotNull { entity ->
                runCatching { decodeStudyItem(entity, uid) }
                    .onFailure { Log.w(TAG, "Skipping corrupt study item ${entity.recordId}", it) }
                    .getOrNull()
            }
        }
    }

    fun observeStudyItem(userId: String, itemId: String): Flow<StudyItem?> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeRecord(COL_STUDY_ITEMS, itemId).map { entity ->
            entity?.let {
                runCatching { decodeStudyItem(it, uid) }
                    .onFailure { err -> Log.w(TAG, "Failed to decode study item $itemId", err) }
                    .getOrNull()
            }
        }
    }

    fun observePreferences(userId: String): Flow<UserPreferences> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeRecord(COL_PREFERENCES, PREF_RECORD_ID).map { entity ->
            if (entity == null) {
                UserPreferences(userId = uid)
            } else {
                runCatching { decodePreferences(entity, uid) }
                    .getOrElse { UserPreferences(userId = uid) }
            }
        }
    }

    suspend fun createStudyItem(
        solved: SolvedQuestionResult,
        inputSource: InputSource,
        language: AppLanguage,
        examTrack: String? = null
    ): Result<String> {
        return try {
            val now = System.currentTimeMillis()
            val id = UUID.randomUUID().toString()
            val cleanQuestion = solved.questionText.trim().take(4000).ifBlank { "Scanned Question" }
            val cleanSubject = solved.subject.trim().take(60).ifBlank { "General" }
            val cleanAnswer = solved.finalAnswer.trim().take(2000).ifBlank { "See steps below." }
            val cleanConcept = solved.keyConcept.trim().take(2000)
            val safeSteps = solved.steps
                .take(20)
                .ifEmpty { listOf(StudyStep(1, "Solution", cleanAnswer)) }
                .mapIndexed { idx, step ->
                    StudyStep(
                        stepNumber = if (step.stepNumber > 0) step.stepNumber else idx + 1,
                        title = step.title.trim().take(200).ifBlank { "Step ${idx + 1}" },
                        explanation = step.explanation.trim().take(2000)
                    )
                }
            val safeSources = sanitizeWebSources(solved.webSources)
            val item = StudyItem(
                id = id,
                userId = LOCAL_STUDENT_UID,
                questionText = cleanQuestion,
                inputSource = inputSource.name,
                subject = cleanSubject,
                language = language.name,
                difficulty = solved.difficulty.name,
                finalAnswer = cleanAnswer,
                steps = safeSteps,
                keyConcept = cleanConcept,
                bookmarked = false,
                examTrack = examTrack?.trim()?.take(60)?.takeIf { it.isNotBlank() },
                shortcutMethod = solved.shortcutMethod?.trim()?.take(2000)?.takeIf { it.isNotBlank() },
                commonTraps = solved.commonTraps
                    ?.map { it.trim().take(400) }
                    ?.filter { it.isNotBlank() }
                    ?.take(8)
                    ?.takeIf { it.isNotEmpty() },
                eliminationStrategy = solved.eliminationStrategy?.trim()?.take(1500)?.takeIf { it.isNotBlank() },
                verificationNote = solved.verificationNote?.trim()?.take(1200)?.takeIf { it.isNotBlank() },
                searchVerified = solved.searchVerified,
                webSources = safeSources.ifEmpty { null },
                createdAt = Timestamp.fromEpochMillis(now),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_STUDY_ITEMS,
                    recordId = id,
                    payloadJson = encodeStudyItem(item).toString(),
                    createdAtMs = now,
                    updatedAtMs = now
                )
            )
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "createStudyItem failed", e)
            Result.failure(e)
        }
    }

    suspend fun toggleBookmark(itemId: String, bookmarked: Boolean): Result<Unit> =
        updateStudyItem(itemId) { it.copy(bookmarked = bookmarked) }

    suspend fun saveShortNotes(itemId: String, notes: ShortNotes): Result<Unit> {
        val sanitized = ShortNotes(
            topicTitle = notes.topicTitle.trim().take(200).ifBlank { "Revision Notes" },
            summaryPoints = notes.summaryPoints.map { it.trim().take(600) }.filter { it.isNotBlank() }.take(15),
            formulas = notes.formulas.map { it.trim().take(400) }.filter { it.isNotBlank() }.take(15),
            examTip = notes.examTip.trim().take(1000)
        )
        return updateStudyItem(itemId) { it.copy(shortNotes = sanitized) }
    }

    suspend fun saveMcqs(itemId: String, mcqs: List<McqQuestion>): Result<Unit> {
        val sanitized = mcqs.take(50).map { mcq ->
            val opts = mcq.options.take(4).map { it.trim().take(300) }
            McqQuestion(
                question = mcq.question.trim().take(600),
                options = opts,
                correctIndex = mcq.correctIndex.coerceIn(0, (opts.size - 1).coerceAtLeast(0)),
                explanation = mcq.explanation.trim().take(800)
            )
        }
        return updateStudyItem(itemId) { it.copy(mcqs = sanitized) }
    }

    suspend fun saveQuizScore(itemId: String, score: Int, total: Int): Result<Unit> {
        val safeTotal = total.coerceIn(0, 50)
        val safeScore = score.coerceIn(0, safeTotal)
        return updateStudyItem(itemId) {
            it.copy(lastQuizScore = safeScore, lastQuizTotal = safeTotal)
        }
    }

    suspend fun updateReExplainedItem(
        itemId: String,
        solved: SolvedQuestionResult,
        newLanguage: AppLanguage
    ): Result<Unit> {
        val cleanQuestion = solved.questionText.trim().take(4000).ifBlank { "Question" }
        val cleanSubject = solved.subject.trim().take(60).ifBlank { "General" }
        val cleanAnswer = solved.finalAnswer.trim().take(2000).ifBlank { "See steps below." }
        val safeSteps = solved.steps
            .take(20)
            .ifEmpty { listOf(StudyStep(1, "Solution", cleanAnswer)) }
            .mapIndexed { idx, step ->
                StudyStep(
                    stepNumber = if (step.stepNumber > 0) step.stepNumber else idx + 1,
                    title = step.title.trim().take(200).ifBlank { "Step ${idx + 1}" },
                    explanation = step.explanation.trim().take(2000)
                )
            }
        val safeSources = sanitizeWebSources(solved.webSources)
        return updateStudyItem(itemId) { current ->
            current.copy(
                language = newLanguage.name,
                questionText = cleanQuestion,
                subject = cleanSubject,
                difficulty = solved.difficulty.name,
                finalAnswer = cleanAnswer,
                steps = safeSteps,
                keyConcept = solved.keyConcept.trim().take(2000),
                shortNotes = null,
                mcqs = null,
                lastQuizScore = null,
                lastQuizTotal = null,
                shortcutMethod = solved.shortcutMethod?.trim()?.take(2000) ?: current.shortcutMethod,
                commonTraps = solved.commonTraps?.map { it.trim().take(400) }?.filter { it.isNotBlank() }?.take(8)
                    ?: current.commonTraps,
                eliminationStrategy = solved.eliminationStrategy?.trim()?.take(1500) ?: current.eliminationStrategy,
                verificationNote = solved.verificationNote?.trim()?.take(1200) ?: current.verificationNote,
                searchVerified = solved.searchVerified,
                webSources = safeSources.ifEmpty { null }
            )
        }
    }

    suspend fun updateSearchVerification(
        itemId: String,
        solved: SolvedQuestionResult
    ): Result<Unit> {
        val cleanQuestion = solved.questionText.trim().take(4000).ifBlank { "Question" }
        val cleanSubject = solved.subject.trim().take(60).ifBlank { "General" }
        val cleanAnswer = solved.finalAnswer.trim().take(2000).ifBlank { "See steps below." }
        val safeSteps = solved.steps
            .take(20)
            .ifEmpty { listOf(StudyStep(1, "Solution", cleanAnswer)) }
            .mapIndexed { idx, step ->
                StudyStep(
                    stepNumber = if (step.stepNumber > 0) step.stepNumber else idx + 1,
                    title = step.title.trim().take(200).ifBlank { "Step ${idx + 1}" },
                    explanation = step.explanation.trim().take(2000)
                )
            }
        val safeSources = sanitizeWebSources(solved.webSources)
        return updateStudyItem(itemId) { current ->
            current.copy(
                questionText = cleanQuestion,
                subject = cleanSubject,
                difficulty = solved.difficulty.name,
                finalAnswer = cleanAnswer,
                steps = safeSteps,
                keyConcept = solved.keyConcept.trim().take(2000),
                searchVerified = solved.searchVerified,
                webSources = safeSources.ifEmpty { null },
                shortcutMethod = solved.shortcutMethod?.trim()?.take(2000) ?: current.shortcutMethod,
                commonTraps = solved.commonTraps?.map { it.trim().take(400) }?.filter { it.isNotBlank() }?.take(8)
                    ?: current.commonTraps,
                eliminationStrategy = solved.eliminationStrategy?.trim()?.take(1500) ?: current.eliminationStrategy,
                verificationNote = solved.verificationNote?.trim()?.take(1200) ?: current.verificationNote
            )
        }
    }

    suspend fun deleteStudyItem(itemId: String): Result<Unit> {
        return try {
            require(itemId.isNotBlank()) { "Study item ID must not be blank." }
            dao.delete(COL_STUDY_ITEMS, itemId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "deleteStudyItem failed", e)
            Result.failure(e)
        }
    }

    suspend fun savePreferences(
        language: AppLanguage,
        themeMode: ThemeMode,
        targetExam: String? = null,
        customExamName: String? = null
    ): Result<Unit> {
        return try {
            val now = System.currentTimeMillis()
            val obj = JSONObject().apply {
                put("userId", LOCAL_STUDENT_UID)
                put("language", language.name)
                put("themeMode", themeMode.name)
                targetExam?.takeIf { it.isNotBlank() }?.let { put("targetExam", it) }
                customExamName?.trim()?.take(60)?.takeIf { it.isNotBlank() }?.let { put("customExamName", it) }
            }
            val existing = dao.getRecord(COL_PREFERENCES, PREF_RECORD_ID)
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_PREFERENCES,
                    recordId = PREF_RECORD_ID,
                    payloadJson = obj.toString(),
                    createdAtMs = existing?.createdAtMs ?: now,
                    updatedAtMs = now
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "savePreferences failed", e)
            Result.failure(e)
        }
    }

    private suspend fun updateStudyItem(
        itemId: String,
        transform: (StudyItem) -> StudyItem
    ): Result<Unit> {
        return try {
            require(itemId.isNotBlank()) { "Study item ID must not be blank." }
            val entity = dao.getRecord(COL_STUDY_ITEMS, itemId)
                ?: return Result.failure(IllegalStateException("Study item not found."))
            val current = decodeStudyItem(entity, LOCAL_STUDENT_UID)
            val now = System.currentTimeMillis()
            val updated = transform(current).copy(updatedAt = Timestamp.fromEpochMillis(now))
            dao.upsert(
                entity.copy(
                    payloadJson = encodeStudyItem(updated).toString(),
                    updatedAtMs = now
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "updateStudyItem failed for $itemId", e)
            Result.failure(e)
        }
    }

    private fun sanitizeWebSources(sources: List<QuizSource>): List<QuizSource> {
        return sources.mapNotNull { src ->
            val url = src.url.trim().take(500)
            if (url.length >= 8 && (url.startsWith("https://") || url.startsWith("http://"))) {
                QuizSource(
                    title = src.title.trim().take(160).ifBlank { "Verified Web Source" },
                    url = url,
                    domain = src.domain.trim().take(120)
                )
            } else {
                null
            }
        }.take(8)
    }

    private fun encodeStudyItem(item: StudyItem): JSONObject = JSONObject().apply {
        put("userId", item.userId.ifBlank { LOCAL_STUDENT_UID })
        put("questionText", item.questionText)
        put("inputSource", item.inputSource)
        put("subject", item.subject)
        put("language", item.language)
        put("difficulty", item.difficulty)
        put("finalAnswer", item.finalAnswer)
        put("steps", JSONArray().apply {
            item.steps.forEach { step ->
                put(JSONObject().apply {
                    put("stepNumber", step.stepNumber)
                    put("title", step.title)
                    put("explanation", step.explanation)
                })
            }
        })
        put("keyConcept", item.keyConcept)
        item.shortNotes?.let { notes ->
            put("shortNotes", JSONObject().apply {
                put("topicTitle", notes.topicTitle)
                put("summaryPoints", LocalJsonHelpers.stringListToJson(notes.summaryPoints))
                put("formulas", LocalJsonHelpers.stringListToJson(notes.formulas))
                put("examTip", notes.examTip)
            })
        }
        item.mcqs?.let { mcqs ->
            put("mcqs", JSONArray().apply {
                mcqs.forEach { mcq ->
                    put(JSONObject().apply {
                        put("question", mcq.question)
                        put("options", LocalJsonHelpers.stringListToJson(mcq.options))
                        put("correctIndex", mcq.correctIndex)
                        put("explanation", mcq.explanation)
                    })
                }
            })
        }
        item.lastQuizScore?.let { put("lastQuizScore", it) }
        item.lastQuizTotal?.let { put("lastQuizTotal", it) }
        put("bookmarked", item.bookmarked)
        item.examTrack?.let { put("examTrack", it) }
        item.shortcutMethod?.let { put("shortcutMethod", it) }
        item.commonTraps?.let { put("commonTraps", LocalJsonHelpers.stringListToJson(it)) }
        item.eliminationStrategy?.let { put("eliminationStrategy", it) }
        item.verificationNote?.let { put("verificationNote", it) }
        put("searchVerified", item.searchVerified)
        item.webSources?.let { sources ->
            put("webSources", JSONArray().apply {
                sources.forEach { src ->
                    put(JSONObject().apply {
                        put("title", src.title)
                        put("url", src.url)
                        put("domain", src.domain)
                    })
                }
            })
        }
    }

    private fun decodeStudyItem(entity: LocalRecordEntity, fallbackUid: String): StudyItem {
        val obj = JSONObject(entity.payloadJson)
        val stepsArr = obj.optJSONArray("steps")
        val steps = buildList {
            if (stepsArr != null) {
                for (i in 0 until stepsArr.length()) {
                    val s = stepsArr.optJSONObject(i) ?: continue
                    add(
                        StudyStep(
                            stepNumber = s.optInt("stepNumber", i + 1),
                            title = s.optString("title", ""),
                            explanation = s.optString("explanation", "")
                        )
                    )
                }
            }
        }
        val notesObj = obj.optJSONObject("shortNotes")
        val shortNotes = notesObj?.let {
            ShortNotes(
                topicTitle = it.optString("topicTitle", ""),
                summaryPoints = LocalJsonHelpers.jsonToStringList(it.optJSONArray("summaryPoints")),
                formulas = LocalJsonHelpers.jsonToStringList(it.optJSONArray("formulas")),
                examTip = it.optString("examTip", "")
            )
        }
        val mcqsArr = obj.optJSONArray("mcqs")
        val mcqs = mcqsArr?.let { arr ->
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val m = arr.optJSONObject(i) ?: continue
                    add(
                        McqQuestion(
                            question = m.optString("question", ""),
                            options = LocalJsonHelpers.jsonToStringList(m.optJSONArray("options")),
                            correctIndex = m.optInt("correctIndex", 0),
                            explanation = m.optString("explanation", "")
                        )
                    )
                }
            }
        }
        val webArr = obj.optJSONArray("webSources")
        val webSources = webArr?.let { arr ->
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val w = arr.optJSONObject(i) ?: continue
                    add(
                        QuizSource(
                            title = w.optString("title", ""),
                            url = w.optString("url", ""),
                            domain = w.optString("domain", "")
                        )
                    )
                }
            }
        }
        val trapsArr = obj.optJSONArray("commonTraps")
        val commonTraps = trapsArr?.let { LocalJsonHelpers.jsonToStringList(it) }
        return StudyItem(
            id = entity.recordId,
            userId = obj.optString("userId", fallbackUid),
            questionText = obj.optString("questionText", ""),
            inputSource = obj.optString("inputSource", InputSource.TEXT.name),
            subject = obj.optString("subject", "General"),
            language = obj.optString("language", AppLanguage.EN.name),
            difficulty = obj.optString("difficulty", DifficultyLevel.MEDIUM.name),
            finalAnswer = obj.optString("finalAnswer", ""),
            steps = steps,
            keyConcept = obj.optString("keyConcept", ""),
            shortNotes = shortNotes,
            mcqs = mcqs,
            lastQuizScore = obj.optNullableInt("lastQuizScore"),
            lastQuizTotal = obj.optNullableInt("lastQuizTotal"),
            bookmarked = obj.optBoolean("bookmarked", false),
            examTrack = obj.optNullableString("examTrack"),
            shortcutMethod = obj.optNullableString("shortcutMethod"),
            commonTraps = commonTraps,
            eliminationStrategy = obj.optNullableString("eliminationStrategy"),
            verificationNote = obj.optNullableString("verificationNote"),
            searchVerified = obj.optBoolean("searchVerified", false),
            webSources = webSources,
            createdAt = Timestamp.fromEpochMillis(entity.createdAtMs),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }

    private fun decodePreferences(entity: LocalRecordEntity, fallbackUid: String): UserPreferences {
        val obj = JSONObject(entity.payloadJson)
        return UserPreferences(
            userId = obj.optString("userId", fallbackUid),
            language = obj.optString("language", AppLanguage.EN.name),
            themeMode = obj.optString("themeMode", ThemeMode.SYSTEM.name),
            targetExam = obj.optNullableString("targetExam"),
            customExamName = obj.optNullableString("customExamName"),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }
}
