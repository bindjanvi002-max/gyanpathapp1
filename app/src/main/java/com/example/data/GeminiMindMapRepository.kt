package com.example.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import com.example.model.AppLanguage
import com.example.model.AttachedPaperPdf
import com.example.model.AttachedPaperPhoto
import com.example.model.MAX_AI_SINGLE_REQUEST_BYTES
import com.example.model.MindMapAiResult
import com.example.model.MindMapBranch
import com.example.model.MindMapLeafNode
import com.example.model.MindMapProgress
import com.example.model.MindMapStage
import com.example.util.MindMapRecoveryUtils
import com.example.ai.Content
import com.example.ai.DirectGemini
import com.example.ai.GenerativeModel
import com.example.ai.QuotaExceededException
import com.example.ai.RequestTimeoutException
import com.example.ai.ResponseStoppedException
import com.example.ai.Schema
import com.example.ai.ServerException
import com.example.ai.ThinkingLevel
import com.example.ai.content
import com.example.ai.generationConfig
import com.example.ai.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

private const val TAG = "GeminiMindMapRepo"
private const val FAST_MODEL = "gemini-3.5-flash-lite"
private const val DEEP_MODEL = "gemini-4-hydrogen"

private const val FAST_TIMEOUT_MS = 35_000L
private const val DEEP_TIMEOUT_MS = 52_000L

private const val OVERSIZED_PDF_THRESHOLD_BYTES = 10L * 1024L * 1024L
private const val MAX_BATCH_BYTES = MAX_AI_SINGLE_REQUEST_BYTES
private const val MAX_IMAGES_PER_BATCH = 16
private const val MAX_PDFS_PER_BATCH = 3
private const val MAX_RENDERED_PAGES_PER_OVERSIZED_PDF = 24

private val MIND_MAP_NON_TRANSIENT_HTTP = Regex("\\b(?:401|403)\\b")

private sealed interface MindMapMediaPart {
    val approxBytes: Long
    val displayLabel: String

    data class PdfPart(override val displayLabel: String, val bytes: ByteArray) : MindMapMediaPart {
        override val approxBytes: Long get() = bytes.size.toLong()
    }

    data class ImagePart(override val displayLabel: String, val jpegBytes: ByteArray) : MindMapMediaPart {
        override val approxBytes: Long get() = jpegBytes.size.toLong()
    }
}

private data class NoteBatchDigest(
    val batchLabel: String,
    val detectedTitle: String,
    val subject: String,
    val subtopics: List<String>,
    val formulasAndFacts: List<String>,
)

class GeminiMindMapRepository {

    private val mindMapSystemPrompt = content {
        text(
            "You are GyanPath Concept Architect. Given uploaded chapter PDFs, note photos, pasted study notes, " +
                "OR simply a Chapter/Topic Name and Subject without uploaded files, you build a crystal-clear, hierarchical visual Mind Map " +
                "that helps students revise rapidly and see how concepts connect. " +
                "Avoid raw LaTeX backslashes; use readable symbols (x², √, π, Δ, θ, →). " +
                "Respond strictly in the requested output language (English, Hindi in Devanagari, or Marathi in Devanagari)."
        )
    }

    private val mindMapSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Concise study title for the mind map."),
            "subject" to Schema.string(description = "Detected subject e.g. Physics, Biology, History."),
            "centralTopic" to Schema.string(description = "Short 2-5 word core topic displayed at center of mind map."),
            "centralSummary" to Schema.string(description = "2-3 sentence big-picture overview connecting all branches."),
            "branches" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(),
                        "title" to Schema.string(description = "Short 2-5 word branch heading."),
                        "summary" to Schema.string(description = "1-2 sentence overview of this branch."),
                        "nodes" to Schema.array(
                            items = Schema.obj(
                                properties = mapOf(
                                    "id" to Schema.string(),
                                    "title" to Schema.string(description = "Short 2-6 word sub-concept title."),
                                    "detail" to Schema.string(description = "Clear 2-3 sentence concept explanation."),
                                    "formulaOrFact" to Schema.string(description = "Key formula, law, equation, or crisp factual hook (optional)."),
                                    "examTip" to Schema.string(description = "High-yield exam mnemonic, exception, or trap warning (optional).")
                                ),
                                optionalProperties = listOf("formulaOrFact", "examTip")
                            ),
                            description = "2 to 5 key child concept nodes under this branch."
                        )
                    )
                ),
                description = "4 to 7 primary branches radiating from centralTopic."
            )
        )
    )

    private val digestExtractSchema = Schema.obj(
        properties = mapOf(
            "detectedTitle" to Schema.string(),
            "subject" to Schema.string(),
            "subtopics" to Schema.array(items = Schema.string(), description = "Up to 18 subtopics & brief explanations."),
            "formulasAndFacts" to Schema.array(items = Schema.string(), description = "Up to 14 formulas, laws, dates, or definitions.")
        )
    )

    private fun mapConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = mindMapSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun extractConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = digestExtractSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val fastMapModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = mapConfig(ThinkingLevel.MINIMAL),
            systemInstruction = mindMapSystemPrompt
        )
    }

    private val deepMapModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = mapConfig(ThinkingLevel.LOW),
            systemInstruction = mindMapSystemPrompt
        )
    }

    private val fastExtractModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = extractConfig(ThinkingLevel.MINIMAL),
            systemInstruction = mindMapSystemPrompt
        )
    }

    private val deepExtractModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = extractConfig(ThinkingLevel.LOW),
            systemInstruction = mindMapSystemPrompt
        )
    }

    suspend fun generateMindMap(
        cacheDir: File,
        topicTitleHint: String,
        subjectHint: String,
        pdfs: List<AttachedPaperPdf>,
        photos: List<AttachedPaperPhoto>,
        pastedText: String,
        language: AppLanguage,
        deepReasoning: Boolean = false,
        onProgress: (MindMapProgress) -> Unit = {},
    ): MindMapAiResult {
        onProgress(MindMapProgress(stage = MindMapStage.PREPARING_FILES, currentStep = 0, totalSteps = 1, fraction = 0.08f))

        val mediaParts = prepareMediaParts(
            cacheDir = cacheDir,
            pdfs = pdfs,
            photos = photos,
            onCompressing = { hint ->
                onProgress(
                    MindMapProgress(
                        stage = MindMapStage.COMPRESSING_PDF,
                        currentStep = 1,
                        totalSteps = 1,
                        fraction = 0.16f,
                        detailHint = hint
                    )
                )
            }
        )

        val batches = partitionIntoSafeBatches(mediaParts)
        val cleanText = pastedText.trim().take(12_000)

        // Single-pass path when media fits in <= 1 batch (or topic/subject-only mode)
        if (batches.size <= 1) {
            onProgress(MindMapProgress(stage = MindMapStage.SYNTHESIZING_MAP, currentStep = 1, totalSteps = 1, fraction = 0.55f))
            val parts = batches.firstOrNull().orEmpty()
            if (parts.isEmpty() && cleanText.isBlank() && topicTitleHint.isBlank() && subjectHint.isBlank()) {
                throw IllegalStateException("Please enter a topic or subject name, or attach notes/PDFs.")
            }
            val prompt = buildSinglePassMapPrompt(
                topicTitleHint = topicTitleHint,
                subjectHint = subjectHint,
                parts = parts,
                cleanText = cleanText,
                language = language
            )
            val candidates = if (deepReasoning) {
                listOf(deepMapModel to DEEP_TIMEOUT_MS, fastMapModel to FAST_TIMEOUT_MS)
            } else {
                listOf(fastMapModel to FAST_TIMEOUT_MS, deepMapModel to DEEP_TIMEOUT_MS)
            }
            return runCatching {
                generateMapWithResilientFallback(
                    candidates = candidates,
                    prompt = prompt,
                    topicTitleHint = topicTitleHint,
                    subjectHint = subjectHint
                )
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                if (isNonRetryableError(error)) throw error
                if (cleanText.isNotBlank()) {
                    Log.w(TAG, "Single-pass mind map AI failed (${error.message}); using local structured synthesis from notes")
                    MindMapRecoveryUtils.buildFallbackMindMap(
                        topicTitleHint = topicTitleHint,
                        subjectHint = subjectHint,
                        subtopics = emptyList(),
                        formulasAndFacts = emptyList(),
                        pastedText = cleanText,
                        attachmentLabels = parts.map { it.displayLabel },
                        language = language
                    )
                } else {
                    throw error
                }
            }
        }

        // Multi-batch extraction then synthesis
        val digests = mutableListOf<NoteBatchDigest>()
        val totalBatches = batches.size
        batches.forEachIndexed { idx, batchParts ->
            currentCoroutineContext().ensureActive()
            val stepNum = idx + 1
            onProgress(
                MindMapProgress(
                    stage = MindMapStage.EXTRACTING_CONTENT,
                    currentStep = stepNum,
                    totalSteps = totalBatches,
                    fraction = 0.20f + 0.40f * (stepNum.toFloat() / totalBatches.toFloat()),
                    detailHint = batchParts.joinToString(", ") { it.displayLabel }.take(80)
                )
            )
            try {
                val extractPrompt = buildExtractPrompt(topicTitleHint, subjectHint, stepNum, totalBatches, batchParts, language)
                val raw = streamWithFailover(
                    primary = fastExtractModel,
                    fallback = deepExtractModel,
                    primaryTimeoutMs = FAST_TIMEOUT_MS,
                    fallbackTimeoutMs = DEEP_TIMEOUT_MS,
                    prompt = extractPrompt
                )
                digests.add(parseDigestJson(stepNum, raw))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isNonRetryableError(e)) throw e
                Log.w(TAG, "Mind map batch $stepNum extraction failed: ${e.message}", e)
                if (digests.isEmpty() && stepNum == totalBatches && cleanText.isBlank() && topicTitleHint.isBlank()) throw e
            }
        }

        if (digests.isEmpty() && cleanText.isBlank() && topicTitleHint.isBlank()) {
            throw IllegalStateException("Could not read chapter or notes content. Please try clearer images or smaller PDFs.")
        }

        onProgress(MindMapProgress(stage = MindMapStage.SYNTHESIZING_MAP, currentStep = 1, totalSteps = 1, fraction = 0.78f))
        val synthesisPrompt = buildSynthesisPrompt(topicTitleHint, subjectHint, digests, cleanText, language)
        val candidates = if (deepReasoning) {
            listOf(deepMapModel to DEEP_TIMEOUT_MS, fastMapModel to FAST_TIMEOUT_MS)
        } else {
            listOf(fastMapModel to FAST_TIMEOUT_MS, deepMapModel to DEEP_TIMEOUT_MS)
        }
        return runCatching {
            generateMapWithResilientFallback(
                candidates = candidates,
                prompt = synthesisPrompt,
                topicTitleHint = topicTitleHint,
                subjectHint = subjectHint
            )
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            if (isNonRetryableError(error)) throw error
            Log.w(TAG, "Multi-batch mind map synthesis failed (${error.message}); using digest synthesis")
            MindMapRecoveryUtils.buildFallbackMindMap(
                topicTitleHint = topicTitleHint.ifBlank { digests.firstNotNullOfOrNull { it.detectedTitle.takeIf { t -> t.isNotBlank() } }.orEmpty() },
                subjectHint = subjectHint.ifBlank { digests.firstNotNullOfOrNull { it.subject.takeIf { s -> s.isNotBlank() } }.orEmpty() },
                subtopics = digests.flatMap { it.subtopics },
                formulasAndFacts = digests.flatMap { it.formulasAndFacts },
                pastedText = cleanText,
                attachmentLabels = pdfs.map { it.displayName } + photos.map { it.displayName },
                language = language
            )
        }
    }

    private fun buildSinglePassMapPrompt(
        topicTitleHint: String,
        subjectHint: String,
        parts: List<MindMapMediaPart>,
        cleanText: String,
        language: AppLanguage,
    ): Content = content {
        parts.forEach { part ->
            when (part) {
                is MindMapMediaPart.PdfPart -> inlineData(part.bytes, "application/pdf")
                is MindMapMediaPart.ImagePart -> inlineData(part.jpegBytes, "image/jpeg")
            }
        }
        if (cleanText.isNotBlank()) {
            text("Student Notes / Chapter Text:\n$cleanText")
        }
        text(
            buildString {
                if (parts.isEmpty() && cleanText.isBlank()) {
                    appendLine("Create a comprehensive, exam-ready visual Mind Map from the official curriculum syllabus for the topic and subject below (no files were attached):")
                    appendLine("Topic / Chapter: ${topicTitleHint.trim().ifBlank { subjectHint.trim() }}")
                    if (subjectHint.isNotBlank()) appendLine("Subject: ${subjectHint.trim()}")
                } else {
                    appendLine("Create a well-structured, comprehensive visual Mind Map strictly grounded in the uploaded chapter or student notes.")
                    if (topicTitleHint.isNotBlank()) appendLine("Topic / Title hint: ${topicTitleHint.trim()}")
                    if (subjectHint.isNotBlank()) appendLine("Subject hint: ${subjectHint.trim()}")
                }
                appendLine("Design 4 to 7 primary branches radiating from a crisp centralTopic (2-5 words).")
                appendLine("Each branch must contain 2 to 5 focused child concept nodes with clear detail (2-3 sentences), optional formulaOrFact, and optional examTip.")
                appendLine("Keep branch and node titles concise so they read cleanly inside visual map cards.")
                appendLine("Respond strictly in ${language.promptName} using plain readable notation.")
            }
        )
    }

    private fun buildExtractPrompt(
        topicTitleHint: String,
        subjectHint: String,
        batchIndex: Int,
        totalBatches: Int,
        parts: List<MindMapMediaPart>,
        language: AppLanguage,
    ): Content = content {
        parts.forEach { part ->
            when (part) {
                is MindMapMediaPart.PdfPart -> inlineData(part.bytes, "application/pdf")
                is MindMapMediaPart.ImagePart -> inlineData(part.jpegBytes, "image/jpeg")
            }
        }
        text(
            buildString {
                appendLine("Extract key concepts, subtopics, formulas, and facts from batch $batchIndex of $totalBatches.")
                if (topicTitleHint.isNotBlank()) appendLine("Topic hint: ${topicTitleHint.trim()}")
                if (subjectHint.isNotBlank()) appendLine("Subject hint: ${subjectHint.trim()}")
                appendLine("Respond concisely in ${language.promptName}.")
            }
        )
    }

    private fun buildSynthesisPrompt(
        topicTitleHint: String,
        subjectHint: String,
        digests: List<NoteBatchDigest>,
        cleanText: String,
        language: AppLanguage,
    ): Content = content {
        text(
            buildString {
                appendLine("Synthesize the following extracted study digests into one cohesive, hierarchical visual Mind Map.")
                if (topicTitleHint.isNotBlank()) appendLine("Topic hint: ${topicTitleHint.trim()}")
                if (subjectHint.isNotBlank()) appendLine("Subject hint: ${subjectHint.trim()}")
                digests.forEach { d ->
                    appendLine("--- ${d.batchLabel}: ${d.detectedTitle} (${d.subject}) ---")
                    if (d.subtopics.isNotEmpty()) appendLine("Subtopics: ${d.subtopics.joinToString("; ")}")
                    if (d.formulasAndFacts.isNotEmpty()) appendLine("Formulas/Facts: ${d.formulasAndFacts.joinToString("; ")}")
                }
                if (cleanText.isNotBlank()) {
                    appendLine("--- Additional Student Notes ---")
                    appendLine(cleanText.take(4500))
                }
                appendLine()
                appendLine("Create 4 to 7 distinct branches with 2 to 5 child nodes each. Include centralTopic (2-5 words), centralSummary, detail, formulaOrFact, and examTip.")
                appendLine("Respond strictly in ${language.promptName} using plain readable notation.")
            }
        )
    }

    private suspend fun prepareMediaParts(
        cacheDir: File,
        pdfs: List<AttachedPaperPdf>,
        photos: List<AttachedPaperPhoto>,
        onCompressing: (String) -> Unit,
    ): List<MindMapMediaPart> = withContext(Dispatchers.IO) {
        val parts = mutableListOf<MindMapMediaPart>()
        for (pdf in pdfs) {
            currentCoroutineContext().ensureActive()
            if (pdf.sizeBytes <= OVERSIZED_PDF_THRESHOLD_BYTES) {
                parts.add(MindMapMediaPart.PdfPart(pdf.displayName, pdf.bytes))
            } else {
                onCompressing(pdf.displayName)
                parts.addAll(renderOversizedPdfToJpegs(cacheDir, pdf))
            }
        }
        photos.forEach { photo ->
            parts.add(MindMapMediaPart.ImagePart(photo.displayName, photo.jpegBytes))
        }
        parts
    }

    private fun renderOversizedPdfToJpegs(cacheDir: File, pdf: AttachedPaperPdf): List<MindMapMediaPart.ImagePart> {
        val tempFile = File(cacheDir, "mindmap_${UUID.randomUUID()}.pdf")
        return try {
            tempFile.writeBytes(pdf.bytes)
            val result = mutableListOf<MindMapMediaPart.ImagePart>()
            ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = renderer.pageCount.coerceAtMost(MAX_RENDERED_PAGES_PER_OVERSIZED_PDF)
                    for (i in 0 until count) {
                        renderer.openPage(i).use { page ->
                            val maxEdge = 1350f
                            val scale = (maxEdge / maxOf(page.width, page.height).coerceAtLeast(1)).coerceAtMost(1.8f)
                            val w = (page.width * scale).toInt().coerceAtLeast(400)
                            val h = (page.height * scale).toInt().coerceAtLeast(400)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            try {
                                Canvas(bmp).drawColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val baos = ByteArrayOutputStream()
                                bmp.compress(Bitmap.CompressFormat.JPEG, 74, baos)
                                result.add(MindMapMediaPart.ImagePart("${pdf.displayName} p${i + 1}", baos.toByteArray()))
                            } finally {
                                bmp.recycle()
                            }
                        }
                    }
                }
            }
            result
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun partitionIntoSafeBatches(parts: List<MindMapMediaPart>): List<List<MindMapMediaPart>> {
        if (parts.isEmpty()) return emptyList()
        val batches = mutableListOf<List<MindMapMediaPart>>()
        var current = mutableListOf<MindMapMediaPart>()
        var bytes = 0L
        var images = 0
        var pdfs = 0

        for (part in parts) {
            val isPdf = part is MindMapMediaPart.PdfPart
            val exceedsBytes = current.isNotEmpty() && (bytes + part.approxBytes > MAX_BATCH_BYTES)
            val exceedsImages = current.isNotEmpty() && !isPdf && images >= MAX_IMAGES_PER_BATCH
            val exceedsPdfs = current.isNotEmpty() && isPdf && pdfs >= MAX_PDFS_PER_BATCH
            if (exceedsBytes || exceedsImages || exceedsPdfs) {
                batches.add(current)
                current = mutableListOf()
                bytes = 0L
                images = 0
                pdfs = 0
            }
            current.add(part)
            bytes += part.approxBytes
            if (isPdf) pdfs++ else images++
        }
        if (current.isNotEmpty()) batches.add(current)
        return batches
    }

    private suspend fun generateMapWithResilientFallback(
        candidates: List<Pair<GenerativeModel, Long>>,
        prompt: Content,
        topicTitleHint: String,
        subjectHint: String,
    ): MindMapAiResult {
        var lastError: Throwable? = null

        for ((index, candidate) in candidates.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (index > 0) delay(350L)
            val (model, timeoutMs) = candidate
            val buffer = StringBuilder()

            try {
                withTimeout(timeoutMs) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                        buffer.setLength(0)
                        model.generateContentStream(prompt).collect { chunk ->
                            chunk.text?.let { buffer.append(it) }
                        }
                    }
                }
                val streamedParsed = runCatching {
                    parseMindMapJson(buffer.toString(), topicTitleHint, subjectHint)
                }.getOrNull()
                if (streamedParsed != null) return streamedParsed

                // Stream completed with truncated/unparseable JSON: try direct non-streaming call on same model
                val directText = withTimeout((timeoutMs / 2L).coerceAtLeast(12_000L)) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                        model.generateContent(prompt).text.orEmpty()
                    }
                }
                val directParsed = runCatching {
                    parseMindMapJson(directText, topicTitleHint, subjectHint)
                }.getOrNull()
                if (directParsed != null) return directParsed

                lastError = IllegalStateException("Model returned incomplete mind map JSON.")
                Log.w(TAG, "Mind map candidate #$index returned invalid JSON (${buffer.length} chars)")
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                val partialParsed = runCatching {
                    parseMindMapJson(buffer.toString(), topicTitleHint, subjectHint)
                }.getOrNull()
                if (partialParsed != null) return partialParsed
                lastError = e
                Log.w(TAG, "Mind map candidate #$index timed out after ${timeoutMs}ms; trying next candidate", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isNonRetryableError(e)) throw e
                val partialParsed = runCatching {
                    parseMindMapJson(buffer.toString(), topicTitleHint, subjectHint)
                }.getOrNull()
                if (partialParsed != null) return partialParsed

                val nonStreamRecovered = runCatching {
                    withTimeout((timeoutMs / 2L).coerceAtLeast(12_000L)) {
                        FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                            val raw = model.generateContent(prompt).text.orEmpty()
                            parseMindMapJson(raw, topicTitleHint, subjectHint)
                        }
                    }
                }.onFailure { retryErr ->
                    if (retryErr is CancellationException && retryErr !is TimeoutCancellationException) throw retryErr
                    if (isNonRetryableError(retryErr)) throw retryErr
                }.getOrNull()
                if (nonStreamRecovered != null) return nonStreamRecovered

                lastError = e
                Log.w(TAG, "Mind map candidate #$index failed (${e.message}); trying next candidate", e)
            }
        }

        throw (lastError ?: IllegalStateException("AI could not generate the mind map. Please try again."))
    }

    private suspend fun streamWithFailover(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        primaryTimeoutMs: Long,
        fallbackTimeoutMs: Long,
        prompt: Content,
    ): String {
        val candidates = listOf(primary to primaryTimeoutMs, fallback to fallbackTimeoutMs)
        var lastError: Throwable? = null
        for ((index, candidate) in candidates.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (index > 0) delay(300L)
            val (model, timeoutMs) = candidate
            val buffer = StringBuilder()
            try {
                withTimeout(timeoutMs) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                        buffer.setLength(0)
                        model.generateContentStream(prompt).collect { chunk ->
                            chunk.text?.let { buffer.append(it) }
                        }
                    }
                }
                val text = buffer.toString().trim()
                if (text.isNotEmpty()) return text
                val direct = withTimeout((timeoutMs / 2L).coerceAtLeast(10_000L)) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                        model.generateContent(prompt).text.orEmpty().trim()
                    }
                }
                if (direct.isNotEmpty()) return direct
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                val partial = buffer.toString().trim()
                if (partial.length > 160) return partial
                lastError = e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isNonRetryableError(e)) throw e
                val partial = buffer.toString().trim()
                if (partial.length > 160) return partial
                val direct = runCatching {
                    withTimeout((timeoutMs / 2L).coerceAtLeast(10_000L)) {
                        FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                            model.generateContent(prompt).text.orEmpty().trim()
                        }
                    }
                }.onFailure { retryErr ->
                    if (retryErr is CancellationException && retryErr !is TimeoutCancellationException) throw retryErr
                    if (isNonRetryableError(retryErr)) throw retryErr
                }.getOrNull().orEmpty()
                if (direct.isNotEmpty()) return direct
                lastError = e
            }
        }
        throw (lastError ?: IllegalStateException("AI could not extract the chapter content. Please try again."))
    }

    private fun isNonRetryableError(e: Throwable): Boolean =
        FirebaseAiSupport.isNonRetryableClientOrAuthError(e)

    private fun parseDigestJson(batchIndex: Int, rawJson: String): NoteBatchDigest {
        val root = runCatching { JSONObject(repairJsonObject(rawJson)) }.getOrElse { JSONObject() }
        fun JSONArray?.toList(): List<String> = buildList {
            if (this@toList == null) return@buildList
            for (i in 0 until length()) {
                val s = optString(i).trim()
                if (s.isNotEmpty()) add(s)
            }
        }
        return NoteBatchDigest(
            batchLabel = "Part $batchIndex",
            detectedTitle = root.optString("detectedTitle").trim(),
            subject = root.optString("subject").trim(),
            subtopics = root.optJSONArray("subtopics").toList(),
            formulasAndFacts = root.optJSONArray("formulasAndFacts").toList()
        )
    }
}

internal fun parseMindMapJson(
    rawJson: String,
    topicTitleHint: String,
    subjectHint: String,
): MindMapAiResult {
    val repaired = repairJsonObject(rawJson)
    val root = runCatching { JSONObject(repaired) }.getOrElse {
        throw IllegalStateException("Could not parse mind map response. Please try again.")
    }

    val title = root.optString("title").trim()
        .ifBlank { topicTitleHint.trim().ifBlank { "Chapter Mind Map" } }
    val subject = root.optString("subject").trim()
        .ifBlank { subjectHint.trim().ifBlank { "General" } }
    val centralTopic = root.optString("centralTopic").trim().ifBlank { title }
    val centralSummary = root.optString("centralSummary").trim()

    val branchArr = root.optJSONArray("branches")
        ?: root.optJSONArray("topics")
        ?: root.optJSONArray("sections")
        ?: root.optJSONArray("categories")

    val branches = buildList {
        if (branchArr != null) {
            for (bIdx in 0 until branchArr.length().coerceAtMost(8)) {
                val bObj = branchArr.optJSONObject(bIdx) ?: continue
                val bTitle = bObj.optString("title").trim()
                    .ifBlank { bObj.optString("name").trim() }
                    .ifBlank { bObj.optString("heading").trim() }
                if (bTitle.isEmpty()) continue
                val bSummary = bObj.optString("summary").trim()
                    .ifBlank { bObj.optString("description").trim() }
                val nodesArr = bObj.optJSONArray("nodes")
                    ?: bObj.optJSONArray("subtopics")
                    ?: bObj.optJSONArray("children")
                    ?: bObj.optJSONArray("items")
                    ?: bObj.optJSONArray("concepts")

                val leafNodes = buildList {
                    if (nodesArr != null) {
                        for (nIdx in 0 until nodesArr.length().coerceAtMost(8)) {
                            val nObj = nodesArr.optJSONObject(nIdx)
                            if (nObj != null) {
                                val nTitle = nObj.optString("title").trim()
                                    .ifBlank { nObj.optString("name").trim() }
                                    .ifBlank { nObj.optString("heading").trim() }
                                val nDetail = nObj.optString("detail").trim()
                                    .ifBlank { nObj.optString("description").trim() }
                                    .ifBlank { nObj.optString("summary").trim() }
                                if (nTitle.isEmpty() && nDetail.isEmpty()) continue
                                add(
                                    MindMapLeafNode(
                                        id = nObj.optString("id").trim().ifBlank { "n_${bIdx + 1}_${nIdx + 1}" },
                                        title = nTitle.ifBlank { "Concept ${nIdx + 1}" },
                                        detail = nDetail.ifBlank { bSummary.ifBlank { nTitle } },
                                        formulaOrFact = nObj.optString("formulaOrFact").trim()
                                            .ifBlank { nObj.optString("formula").trim() },
                                        examTip = nObj.optString("examTip").trim()
                                            .ifBlank { nObj.optString("tip").trim() }
                                    )
                                )
                            } else {
                                val strNode = nodesArr.optString(nIdx).trim()
                                if (strNode.isNotEmpty()) {
                                    add(
                                        MindMapLeafNode(
                                            id = "n_${bIdx + 1}_${nIdx + 1}",
                                            title = strNode.take(44),
                                            detail = strNode,
                                            formulaOrFact = "",
                                            examTip = ""
                                        )
                                    )
                                }
                            }
                        }
                    }
                }.ifEmpty {
                    listOf(
                        MindMapLeafNode(
                            id = "n_${bIdx + 1}_1",
                            title = bTitle,
                            detail = bSummary.ifBlank { bTitle },
                            formulaOrFact = "",
                            examTip = ""
                        )
                    )
                }

                add(
                    MindMapBranch(
                        id = bObj.optString("id").trim().ifBlank { "b_${bIdx + 1}" },
                        title = bTitle,
                        summary = bSummary,
                        colorIndex = bIdx % 7,
                        nodes = leafNodes
                    )
                )
            }
        }
    }

    if (branches.isEmpty()) {
        throw IllegalStateException("AI could not extract enough branches for this mind map. Please add more detail or retry.")
    }

    return MindMapAiResult(
        title = title.take(150),
        subject = subject.take(60),
        centralTopic = centralTopic.take(150),
        centralSummary = centralSummary.take(800),
        branches = branches
    )
}

internal fun repairJsonObject(raw: String): String {
    val stripped = raw.trim()
        .removePrefix("```json")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()
    val start = stripped.indexOf('{')
    if (start < 0) return ""
    val slice = stripped.substring(start)

    runCatching {
        val end = slice.lastIndexOf('}')
        if (end > 0) {
            val candidate = slice.substring(0, end + 1)
            JSONObject(candidate)
            return candidate
        }
    }

    val out = StringBuilder(slice.length + 16)
    val stack = ArrayDeque<Char>()
    var inString = false
    var escaped = false

    for (i in slice.indices) {
        val ch = slice[i]
        out.append(ch)
        if (inString) {
            if (escaped) escaped = false
            else if (ch == '\\') escaped = true
            else if (ch == '"') inString = false
        } else {
            when (ch) {
                '"' -> inString = true
                '{' -> stack.addLast('}')
                '[' -> stack.addLast(']')
                '}' -> if (stack.lastOrNull() == '}') stack.removeLast()
                ']' -> if (stack.lastOrNull() == ']') stack.removeLast()
            }
        }
    }

    if (inString) {
        if (escaped && out.isNotEmpty()) out.setLength(out.length - 1)
        out.append('"')
    }
    while (out.isNotEmpty() && out.last().isWhitespace()) out.setLength(out.length - 1)
    if (out.isNotEmpty() && out.last() == ',') out.setLength(out.length - 1)
    else if (out.isNotEmpty() && out.last() == ':') out.append("null")
    while (stack.isNotEmpty()) out.append(stack.removeLast())
    return out.toString()
}
