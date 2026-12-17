package com.example.data

import android.content.Context
import android.util.Log
import com.example.data.local.GyanPathLocalDatabase
import com.example.data.local.LOCAL_STUDENT_UID
import com.example.data.local.LocalJsonHelpers
import com.example.data.local.LocalRecordDao
import com.example.data.local.LocalRecordEntity
import com.example.model.AppLanguage
import com.example.model.ChapterNoteSection
import com.example.model.ChapterNotesAiResult
import com.example.model.DiagramEdge
import com.example.model.DiagramNode
import com.example.model.DiagramTier
import com.example.model.PreparedChapterNotes
import com.example.model.QuizSource
import com.example.model.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class FirestoreChapterNotesRepository(private val dao: LocalRecordDao) {

    constructor(context: Context) : this(
        GyanPathLocalDatabase.getInstance(context).recordDao()
    )

    companion object {
        private const val TAG = "LocalChapterNotesRepo"
        private const val COL_CHAPTER_NOTES = "chapterNotes"
    }

    fun observeChapterNotes(userId: String): Flow<List<PreparedChapterNotes>> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeCollection(COL_CHAPTER_NOTES).map { entities ->
            entities.mapNotNull { entity ->
                runCatching { decodeNote(entity, uid) }
                    .onFailure { Log.w(TAG, "Skipping corrupt note ${entity.recordId}", it) }
                    .getOrNull()
            }
        }
    }

    suspend fun createChapterNote(
        primaryLanguage: AppLanguage,
        aiResult: ChapterNotesAiResult,
    ): Result<String> {
        return try {
            val now = System.currentTimeMillis()
            val id = UUID.randomUUID().toString()
            val safeSections = aiResult.sections.take(8).mapIndexed { idx, s ->
                ChapterNoteSection(
                    id = s.id.trim().ifBlank { "sec_${idx + 1}" }.take(36),
                    heading = s.heading.trim().ifBlank { "Section ${idx + 1}" }.take(150),
                    summary = s.summary.trim().take(500),
                    keyPoints = s.keyPoints.map { it.trim().take(350) }.filter { it.isNotBlank() }.take(8),
                    formulasOrFacts = s.formulasOrFacts.map { it.trim().take(250) }.filter { it.isNotBlank() }.take(6),
                    memoryHook = s.memoryHook.trim().take(240)
                )
            }
            val safeNodes = aiResult.diagramNodes.take(10).mapIndexed { idx, n ->
                DiagramNode(
                    id = n.id.trim().ifBlank { "node_${idx + 1}" }.take(36),
                    label = n.label.trim().ifBlank { "Concept ${idx + 1}" }.take(80),
                    subtitle = n.subtitle.trim().take(140),
                    detail = n.detail.trim().take(500),
                    formulaOrFact = n.formulaOrFact.trim().take(220),
                    tier = n.tierEnum().code
                )
            }
            val safeEdges = aiResult.diagramEdges.take(16).map { e ->
                DiagramEdge(
                    fromId = e.fromId.trim().take(36),
                    toId = e.toId.trim().take(36),
                    relationLabel = e.relationLabel.trim().take(48)
                )
            }
            val safeSources = aiResult.webSources.take(5).map { src ->
                QuizSource(
                    title = src.title.trim().take(160),
                    url = src.url.trim().take(360),
                    domain = src.domain.trim().take(120)
                )
            }
            val tutorMap = mapOf(
                AppLanguage.EN.code to aiResult.tutorEn.trim().take(4000),
                AppLanguage.HI.code to aiResult.tutorHi.trim().take(4000),
                AppLanguage.MR.code to aiResult.tutorMr.trim().take(4000)
            )
            val note = PreparedChapterNotes(
                id = id,
                userId = LOCAL_STUDENT_UID,
                chapterName = aiResult.chapterName.trim().ifBlank { "Chapter Notes" }.take(140),
                subject = aiResult.subject.trim().ifBlank { "General" }.take(60),
                classOrExam = aiResult.classOrExam.trim().ifBlank { "Standard Prep" }.take(80),
                overview = aiResult.overview.trim().take(1200),
                sections = safeSections,
                keyFormulas = aiResult.keyFormulas.map { it.trim().take(240) }.filter { it.isNotBlank() }.take(12),
                workedExample = aiResult.workedExample.trim().take(1600),
                examTraps = aiResult.examTraps.map { it.trim().take(260) }.filter { it.isNotBlank() }.take(8),
                diagramTitle = aiResult.diagramTitle.trim().take(140),
                diagramNodes = safeNodes,
                diagramEdges = safeEdges,
                tutorExplanations = tutorMap,
                webSources = safeSources,
                primaryLanguage = primaryLanguage.code,
                createdAt = Timestamp.fromEpochMillis(now),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_CHAPTER_NOTES,
                    recordId = id,
                    payloadJson = encodeNote(note).toString(),
                    createdAtMs = now,
                    updatedAtMs = now
                )
            )
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "createChapterNote failed", e)
            Result.failure(e)
        }
    }

    suspend fun deleteChapterNote(noteId: String): Result<Unit> {
        return try {
            dao.delete(COL_CHAPTER_NOTES, noteId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "deleteChapterNote failed", e)
            Result.failure(e)
        }
    }

    private fun encodeNote(note: PreparedChapterNotes): JSONObject = JSONObject().apply {
        put("userId", note.userId.ifBlank { LOCAL_STUDENT_UID })
        put("chapterName", note.chapterName)
        put("subject", note.subject)
        put("classOrExam", note.classOrExam)
        put("overview", note.overview)
        put("sections", JSONArray().apply {
            note.sections.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("heading", s.heading)
                    put("summary", s.summary)
                    put("keyPoints", LocalJsonHelpers.stringListToJson(s.keyPoints))
                    put("formulasOrFacts", LocalJsonHelpers.stringListToJson(s.formulasOrFacts))
                    put("memoryHook", s.memoryHook)
                })
            }
        })
        put("keyFormulas", LocalJsonHelpers.stringListToJson(note.keyFormulas))
        put("workedExample", note.workedExample)
        put("examTraps", LocalJsonHelpers.stringListToJson(note.examTraps))
        put("diagramTitle", note.diagramTitle)
        put("diagramNodes", JSONArray().apply {
            note.diagramNodes.forEach { n ->
                put(JSONObject().apply {
                    put("id", n.id)
                    put("label", n.label)
                    put("subtitle", n.subtitle)
                    put("detail", n.detail)
                    put("formulaOrFact", n.formulaOrFact)
                    put("tier", n.tier)
                })
            }
        })
        put("diagramEdges", JSONArray().apply {
            note.diagramEdges.forEach { e ->
                put(JSONObject().apply {
                    put("fromId", e.fromId)
                    put("toId", e.toId)
                    put("relationLabel", e.relationLabel)
                })
            }
        })
        put("tutorExplanations", LocalJsonHelpers.stringMapToJson(note.tutorExplanations))
        put("webSources", JSONArray().apply {
            note.webSources.forEach { src ->
                put(JSONObject().apply {
                    put("title", src.title)
                    put("url", src.url)
                    put("domain", src.domain)
                })
            }
        })
        put("primaryLanguage", note.primaryLanguage)
    }

    private fun decodeNote(entity: LocalRecordEntity, fallbackUid: String): PreparedChapterNotes {
        val obj = JSONObject(entity.payloadJson)
        val sectionsArr = obj.optJSONArray("sections")
        val sections = buildList {
            if (sectionsArr != null) {
                for (i in 0 until sectionsArr.length()) {
                    val s = sectionsArr.optJSONObject(i) ?: continue
                    add(
                        ChapterNoteSection(
                            id = s.optString("id", "sec_${i + 1}"),
                            heading = s.optString("heading", ""),
                            summary = s.optString("summary", ""),
                            keyPoints = LocalJsonHelpers.jsonToStringList(s.optJSONArray("keyPoints")),
                            formulasOrFacts = LocalJsonHelpers.jsonToStringList(s.optJSONArray("formulasOrFacts")),
                            memoryHook = s.optString("memoryHook", "")
                        )
                    )
                }
            }
        }
        val nodesArr = obj.optJSONArray("diagramNodes")
        val nodes = buildList {
            if (nodesArr != null) {
                for (i in 0 until nodesArr.length()) {
                    val n = nodesArr.optJSONObject(i) ?: continue
                    add(
                        DiagramNode(
                            id = n.optString("id", "node_${i + 1}"),
                            label = n.optString("label", ""),
                            subtitle = n.optString("subtitle", ""),
                            detail = n.optString("detail", ""),
                            formulaOrFact = n.optString("formulaOrFact", ""),
                            tier = n.optString("tier", DiagramTier.CORE.code)
                        )
                    )
                }
            }
        }
        val edgesArr = obj.optJSONArray("diagramEdges")
        val edges = buildList {
            if (edgesArr != null) {
                for (i in 0 until edgesArr.length()) {
                    val e = edgesArr.optJSONObject(i) ?: continue
                    add(
                        DiagramEdge(
                            fromId = e.optString("fromId", ""),
                            toId = e.optString("toId", ""),
                            relationLabel = e.optString("relationLabel", "")
                        )
                    )
                }
            }
        }
        val sourcesArr = obj.optJSONArray("webSources")
        val sources = buildList {
            if (sourcesArr != null) {
                for (i in 0 until sourcesArr.length()) {
                    val w = sourcesArr.optJSONObject(i) ?: continue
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
        return PreparedChapterNotes(
            id = entity.recordId,
            userId = obj.optString("userId", fallbackUid),
            chapterName = obj.optString("chapterName", ""),
            subject = obj.optString("subject", "General"),
            classOrExam = obj.optString("classOrExam", ""),
            overview = obj.optString("overview", ""),
            sections = sections,
            keyFormulas = LocalJsonHelpers.jsonToStringList(obj.optJSONArray("keyFormulas")),
            workedExample = obj.optString("workedExample", ""),
            examTraps = LocalJsonHelpers.jsonToStringList(obj.optJSONArray("examTraps")),
            diagramTitle = obj.optString("diagramTitle", ""),
            diagramNodes = nodes,
            diagramEdges = edges,
            tutorExplanations = LocalJsonHelpers.jsonToStringMap(obj.optJSONObject("tutorExplanations")),
            webSources = sources,
            primaryLanguage = obj.optString("primaryLanguage", AppLanguage.EN.code),
            createdAt = Timestamp.fromEpochMillis(entity.createdAtMs),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }
}
