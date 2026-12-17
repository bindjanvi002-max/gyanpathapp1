package com.example.data

import android.content.Context
import android.util.Log
import com.example.data.local.GyanPathLocalDatabase
import com.example.data.local.LOCAL_STUDENT_UID
import com.example.data.local.LocalRecordDao
import com.example.data.local.LocalRecordEntity
import com.example.model.AppLanguage
import com.example.model.MindMapAiResult
import com.example.model.MindMapBranch
import com.example.model.MindMapDocument
import com.example.model.MindMapLeafNode
import com.example.model.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class FirestoreMindMapRepository(private val dao: LocalRecordDao) {

    constructor(context: Context) : this(
        GyanPathLocalDatabase.getInstance(context).recordDao()
    )

    companion object {
        private const val TAG = "LocalMindMapRepo"
        private const val COL_MIND_MAPS = "mindMaps"
    }

    fun observeMindMaps(userId: String): Flow<List<MindMapDocument>> {
        val uid = userId.ifBlank { LOCAL_STUDENT_UID }
        return dao.observeCollection(COL_MIND_MAPS).map { entities ->
            entities.mapNotNull { entity ->
                runCatching { decodeMindMap(entity, uid) }
                    .onFailure { Log.w(TAG, "Skipping corrupt mind map ${entity.recordId}", it) }
                    .getOrNull()
            }
        }
    }

    suspend fun createMindMap(
        sourceSummary: String,
        language: AppLanguage,
        aiResult: MindMapAiResult,
    ): Result<String> {
        return try {
            val now = System.currentTimeMillis()
            val id = UUID.randomUUID().toString()
            val safeBranches = aiResult.branches.take(8).mapIndexed { bIdx, branch ->
                val safeNodes = branch.nodes.take(8).mapIndexed { nIdx, node ->
                    MindMapLeafNode(
                        id = node.id.trim().ifBlank { "n_${bIdx + 1}_${nIdx + 1}" }.take(40),
                        title = node.title.trim().ifBlank { "Concept ${nIdx + 1}" }.take(140),
                        detail = node.detail.trim().ifBlank { "Core idea in ${branch.title}." }.take(800),
                        formulaOrFact = node.formulaOrFact.trim().take(320),
                        examTip = node.examTip.trim().take(320)
                    )
                }
                MindMapBranch(
                    id = branch.id.trim().ifBlank { "b_${bIdx + 1}" }.take(40),
                    title = branch.title.trim().ifBlank { "Branch ${bIdx + 1}" }.take(120),
                    summary = branch.summary.trim().take(600),
                    colorIndex = (branch.colorIndex % 7).coerceAtLeast(0),
                    nodes = safeNodes
                )
            }
            val doc = MindMapDocument(
                id = id,
                userId = LOCAL_STUDENT_UID,
                title = aiResult.title.trim().ifBlank { "Chapter Mind Map" }.take(150),
                subject = aiResult.subject.trim().ifBlank { "General" }.take(60),
                sourceSummary = sourceSummary.trim().ifBlank { "Uploaded notes" }.take(300),
                language = language.code,
                centralTopic = aiResult.centralTopic.trim().ifBlank { aiResult.title }.take(150),
                centralSummary = aiResult.centralSummary.trim().take(800),
                branches = safeBranches,
                createdAt = Timestamp.fromEpochMillis(now),
                updatedAt = Timestamp.fromEpochMillis(now)
            )
            dao.upsert(
                LocalRecordEntity(
                    collection = COL_MIND_MAPS,
                    recordId = id,
                    payloadJson = encodeMindMap(doc).toString(),
                    createdAtMs = now,
                    updatedAtMs = now
                )
            )
            Result.success(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "createMindMap failed", e)
            Result.failure(e)
        }
    }

    suspend fun deleteMindMap(mapId: String): Result<Unit> {
        return try {
            dao.delete(COL_MIND_MAPS, mapId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "deleteMindMap failed", e)
            Result.failure(e)
        }
    }

    private fun encodeMindMap(doc: MindMapDocument): JSONObject = JSONObject().apply {
        put("userId", doc.userId.ifBlank { LOCAL_STUDENT_UID })
        put("title", doc.title)
        put("subject", doc.subject)
        put("sourceSummary", doc.sourceSummary)
        put("language", doc.language)
        put("centralTopic", doc.centralTopic)
        put("centralSummary", doc.centralSummary)
        put("branches", JSONArray().apply {
            doc.branches.forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id)
                    put("title", b.title)
                    put("summary", b.summary)
                    put("colorIndex", b.colorIndex)
                    put("nodes", JSONArray().apply {
                        b.nodes.forEach { n ->
                            put(JSONObject().apply {
                                put("id", n.id)
                                put("title", n.title)
                                put("detail", n.detail)
                                put("formulaOrFact", n.formulaOrFact)
                                put("examTip", n.examTip)
                            })
                        }
                    })
                })
            }
        })
    }

    private fun decodeMindMap(entity: LocalRecordEntity, fallbackUid: String): MindMapDocument {
        val obj = JSONObject(entity.payloadJson)
        val branchesArr = obj.optJSONArray("branches")
        val branches = buildList {
            if (branchesArr != null) {
                for (i in 0 until branchesArr.length()) {
                    val b = branchesArr.optJSONObject(i) ?: continue
                    val nodesArr = b.optJSONArray("nodes")
                    val nodes = buildList {
                        if (nodesArr != null) {
                            for (j in 0 until nodesArr.length()) {
                                val n = nodesArr.optJSONObject(j) ?: continue
                                add(
                                    MindMapLeafNode(
                                        id = n.optString("id", "n_${i + 1}_${j + 1}"),
                                        title = n.optString("title", ""),
                                        detail = n.optString("detail", ""),
                                        formulaOrFact = n.optString("formulaOrFact", ""),
                                        examTip = n.optString("examTip", "")
                                    )
                                )
                            }
                        }
                    }
                    add(
                        MindMapBranch(
                            id = b.optString("id", "b_${i + 1}"),
                            title = b.optString("title", ""),
                            summary = b.optString("summary", ""),
                            colorIndex = b.optInt("colorIndex", i % 7),
                            nodes = nodes
                        )
                    )
                }
            }
        }
        return MindMapDocument(
            id = entity.recordId,
            userId = obj.optString("userId", fallbackUid),
            title = obj.optString("title", ""),
            subject = obj.optString("subject", "General"),
            sourceSummary = obj.optString("sourceSummary", ""),
            language = obj.optString("language", AppLanguage.EN.code),
            centralTopic = obj.optString("centralTopic", ""),
            centralSummary = obj.optString("centralSummary", ""),
            branches = branches,
            createdAt = Timestamp.fromEpochMillis(entity.createdAtMs),
            updatedAt = Timestamp.fromEpochMillis(entity.updatedAtMs)
        )
    }
}
