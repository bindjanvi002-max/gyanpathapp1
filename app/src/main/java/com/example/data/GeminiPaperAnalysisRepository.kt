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
import com.example.model.PaperAnalysisAiResult
import com.example.model.PaperAnalysisExamTrack
import com.example.model.PaperAnalysisProgress
import com.example.model.PaperAnalysisStage
import com.example.model.PredictedQuestion
import com.example.util.PaperAnalysisUtils
import com.example.ai.Content
import com.example.ai.DirectGemini
import com.example.ai.GenerativeModel
import com.example.ai.QuotaExceededException
import com.example.ai.RequestTimeoutException
import com.example.ai.ResponseStoppedException
import com.example.ai.Schema
import com.example.ai.ServerException
import com.example.ai.ThinkingLevel
import com.example.ai.Tool
import com.example.ai.content
import com.example.ai.generationConfig
import com.example.ai.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

private const val TAG = "GeminiPaperAnalysis"
private const val FAST_MODEL = "gemini-3.5-flash-lite"
private const val DEEP_MODEL = "gemini-4-hydrogen"

private const val BATCH_FAST_TIMEOUT_MS = 26_000L
private const val BATCH_DEEP_TIMEOUT_MS = 38_000L
private const val SYNTHESIS_FAST_TIMEOUT_MS = 32_000L
private const val SYNTHESIS_DEEP_TIMEOUT_MS = 45_000L
private const val TREND_SEARCH_TIMEOUT_MS = 16_000L
private const val PREDICT_MORE_DEEP_TIMEOUT_MS = 36_000L
private const val PREDICT_MORE_FAST_TIMEOUT_MS = 28_000L
private const val MAX_CONCURRENT_BATCH_EXTRACTIONS = 4

private val TRANSIENT_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_AUTH_REGEX = Regex("\\b(?:401|403)\\b")

private sealed interface MediaChunkPart {
    val approxBytes: Long
    val displayLabel: String

    data class PdfPart(
        override val displayLabel: String,
        val bytes: ByteArray,
        val sourcePdf: AttachedPaperPdf,
    ) : MediaChunkPart {
        override val approxBytes: Long get() = bytes.size.toLong()
    }

    data class ImagePart(
        override val displayLabel: String,
        val jpegBytes: ByteArray,
    ) : MediaChunkPart {
        override val approxBytes: Long get() = jpegBytes.size.toLong()
    }
}

private data class BatchExtractionFinding(
    val batchLabel: String,
    val summary: String,
    val topicLines: List<String>,
    val questionTypeLines: List<String>,
    val trapLines: List<String>,
    val hotConcepts: List<String>,
    val easyPct: Int,
    val mediumPct: Int,
    val hardPct: Int,
)

class GeminiPaperAnalysisRepository {

    private val analystSystemPrompt = content {
        text(
            "You are GyanPath Pro, an elite Indian competitive-exam paper analyst and rank strategist " +
                "covering JEE Advanced (IIT Paper 1 & Paper 2, including latest 2026 syllabus & patterns), JEE Main, NEET UG, UPSC CSE, GATE, MHT-CET/State CETs, " +
                "SSC CGL/CHSL, and custom competitive examinations. " +
                "Inspect every page, equation, diagram, table, and pasted/searched prompt thoroughly. " +
                "Pay special attention to JEE Advanced multi-concept combinations, Multiple-Correct (+4/-2) partial marking strategies, " +
                "Integer/Numerical Value questions, Matrix Match, Paragraph/Comprehension stems, and negative-marking pitfalls. " +
                "Extract recurring topics with realistic weightage percentages (summing roughly to 100%), " +
                "difficulty mix (easy + medium + hard = 100), question-type distributions (questionType + sharePercent + markingNote), " +
                "common examiner traps, high-probability upcoming concepts, and a concrete phased daily study roadmap fitting the user's exact days & daily hours. " +
                "Use readable Unicode math notation (x², √, π, Δ, θ, →) without raw LaTeX backslashes. " +
                "Respond strictly in the requested output language (English, Hindi in Devanagari, or Marathi in Devanagari)."
        )
    }

    private val trendSearchSystemPrompt = content {
        text(
            "You are an Indian competitive-exam PYQ trend researcher with live Google Search access. " +
                "Research recent official question-paper patterns, chapter weightages, question-type distributions " +
                "(e.g., Multiple Correct, Numerical Value, Matrix Match, Statement-based, MSQ, NAT), difficulty shifts, " +
                "and high-frequency examiner traps for the requested exam, subject/topic focus, and year span. " +
                "Output concise, factual plain-text bullets only (no JSON, no markdown code blocks)."
        )
    }

    private val analysisSchema = Schema.obj(
        properties = mapOf(
            "executiveSummary" to Schema.string(
                description = "2-4 sentence strategic summary of paper patterns, scoring ROI, and top marks-maximizing takeaway."
            ),
            "difficultyEasyPct" to Schema.integer(description = "Estimated % Easy / direct questions (0-100)."),
            "difficultyMediumPct" to Schema.integer(description = "Estimated % Moderate / conceptual questions (0-100)."),
            "difficultyHardPct" to Schema.integer(description = "Estimated % Hard / multi-concept questions (0-100)."),
            "topics" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(description = "Specific chapter or topic name."),
                        "subject" to Schema.string(description = "Subject name (e.g., Physics, Chemistry, Mathematics, Biology, CS, Polity)."),
                        "weightagePercent" to Schema.integer(description = "Estimated % weightage in exam (1-60)."),
                        "priority" to Schema.enumeration(
                            values = listOf("MUST_DO", "HIGH", "MEDIUM"),
                            description = "Study priority tier."
                        ),
                        "trend" to Schema.enumeration(
                            values = listOf("RISING", "CONSISTENT", "REPEATED"),
                            description = "Frequency trend across analyzed years."
                        ),
                        "expectedReason" to Schema.string(
                            description = "1-2 sentence rationale on why this topic carries high ROI/repeat probability."
                        )
                    )
                ),
                description = "8 to 14 ranked topics ordered from highest weightage to lowest."
            ),
            "questionTypes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "questionType" to Schema.string(
                            description = "Format name, e.g., Multiple Correct MCQ, Numerical Value, Matrix Match, Paragraph Stem, Single Choice, MSQ, NAT, Statement-Based."
                        ),
                        "sharePercent" to Schema.integer(description = "Estimated % of paper/marks for this format (1-100)."),
                        "markingNote" to Schema.string(description = "Concise marking behavior and solving approach for this format.")
                    )
                ),
                description = "3 to 6 observed question-type formats in this exam."
            ),
            "commonTraps" to Schema.array(
                items = Schema.string(),
                description = "4 to 6 common conceptual, calculation, sign, or negative-marking traps examiners set in this exam."
            ),
            "predictedQuestions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Unique short ID like pq1, pq2."),
                        "topic" to Schema.string(description = "Specific chapter/concept tested."),
                        "questionType" to Schema.string(description = "Exact exam format e.g. Single Choice MCQ, Multiple Correct (+4/-2), Numerical Value, Statement-Based, MSQ, NAT."),
                        "difficulty" to Schema.enumeration(values = listOf("EASY", "MEDIUM", "HARD")),
                        "questionText" to Schema.string(description = "Exam-authentic question stem with readable Unicode math (x², √, π, Δ, θ, →)."),
                        "options" to Schema.array(items = Schema.string(), description = "4 concise options for MCQ/MSQ, or empty [] for Numerical Value."),
                        "correctAnswer" to Schema.string(description = "Exact correct option text or exact numerical answer."),
                        "stepByStepSolution" to Schema.string(description = "Clear numbered step-by-step solution derivation."),
                        "trapWarning" to Schema.string(description = "1 concise examiner trap or negative-marking warning.")
                    )
                ),
                description = "4 high-probability predicted exam questions with verified step-by-step solutions."
            ),
            "expectedHotTopics" to Schema.array(
                items = Schema.string(),
                description = "5 to 8 concise high-probability subtopics/concepts expected in upcoming papers."
            ),
            "strategyTips" to Schema.array(
                items = Schema.string(),
                description = "4 to 6 sharp exam execution and time-management tips."
            ),
            "studyPlanTasks" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Short unique ID such as t1, t2, t3."),
                        "phaseTitle" to Schema.string(description = "Phase or week heading, e.g., Week 1: High-Yield Foundation."),
                        "dayLabel" to Schema.string(description = "Day range fitting planDays, e.g., Days 1-2 or Day 3."),
                        "topic" to Schema.string(description = "Specific topic to study."),
                        "focusSummary" to Schema.string(description = "Actionable task: concepts to revise, question formats to drill, and pitfalls to avoid."),
                        "estimatedHours" to Schema.integer(description = "Estimated study hours (1-20).")
                    )
                ),
                description = "10 to 16 ordered, checkable study plan blocks spanning the full target duration."
            )
        )
    )

    private val predictedOnlySchema = Schema.obj(
        properties = mapOf(
            "predictedQuestions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Unique short ID like pq_m1, pq_m2."),
                        "topic" to Schema.string(description = "Specific chapter/concept tested."),
                        "questionType" to Schema.string(description = "Exact exam format e.g. Multiple Correct (+4/-2), Numerical Value, Single Choice MCQ, Statement-Based, MSQ, NAT."),
                        "difficulty" to Schema.enumeration(values = listOf("EASY", "MEDIUM", "HARD")),
                        "questionText" to Schema.string(description = "Exam-authentic question stem with readable Unicode math (x², √, π, Δ, θ, →)."),
                        "options" to Schema.array(items = Schema.string(), description = "4 concise options for MCQ/MSQ, or empty [] for Numerical Value."),
                        "correctAnswer" to Schema.string(description = "Exact correct option text or exact numerical answer."),
                        "stepByStepSolution" to Schema.string(description = "Clear numbered step-by-step solution derivation."),
                        "trapWarning" to Schema.string(description = "1 concise examiner trap or negative-marking warning.")
                    )
                ),
                description = "4 to 5 fresh, non-duplicate high-probability exam questions with step-by-step solutions."
            )
        )
    )

    private val batchExtractSchema = Schema.obj(
        properties = mapOf(
            "batchSummary" to Schema.string(description = "Concise 2-3 sentence summary of papers, shifts, or subjects in this batch."),
            "difficultyEasyPct" to Schema.integer(description = "Estimated % easy questions (0-100)."),
            "difficultyMediumPct" to Schema.integer(description = "Estimated % medium questions (0-100)."),
            "difficultyHardPct" to Schema.integer(description = "Estimated % hard multi-concept questions (0-100)."),
            "topicsFound" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(),
                        "subject" to Schema.string(),
                        "estimatedSharePct" to Schema.integer(),
                        "frequencyNote" to Schema.string()
                    )
                ),
                description = "Up to 12 key chapters/topics observed in this batch."
            ),
            "questionTypesFound" to Schema.array(
                items = Schema.string(),
                description = "Up to 6 observed question formats in this batch (e.g., Multiple Correct, Integer Type, Matrix Match)."
            ),
            "observedTraps" to Schema.array(
                items = Schema.string(),
                description = "Up to 5 tricky conditions, multi-concept links, or negative-marking traps seen in these questions."
            ),
            "hotConcepts" to Schema.array(
                items = Schema.string(),
                description = "Up to 8 recurring subtopics, laws, reactions, or theorem patterns in this batch."
            )
        )
    )

    private fun fullAnalysisConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = analysisSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun batchExtractConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = batchExtractSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun predictedOnlyConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = predictedOnlySchema
        maxOutputTokens = 6144
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    // gemini-3.5-flash-lite supports ThinkingLevel.MINIMAL; gemini-4-hydrogen requires LOW/MEDIUM/HIGH (never MINIMAL)
    private val fastAnalysisModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = fullAnalysisConfig(ThinkingLevel.MINIMAL),
            systemInstruction = analystSystemPrompt
        )
    }

    private val balancedDeepAnalysisModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = fullAnalysisConfig(ThinkingLevel.LOW),
            systemInstruction = analystSystemPrompt
        )
    }

    private val highReasoningAnalysisModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = fullAnalysisConfig(ThinkingLevel.MEDIUM),
            systemInstruction = analystSystemPrompt
        )
    }

    private val fastPredictedModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = predictedOnlyConfig(ThinkingLevel.MINIMAL),
            systemInstruction = analystSystemPrompt
        )
    }

    private val deepPredictedModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = predictedOnlyConfig(ThinkingLevel.MEDIUM),
            systemInstruction = analystSystemPrompt
        )
    }

    private val fastBatchModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = batchExtractConfig(ThinkingLevel.MINIMAL),
            systemInstruction = analystSystemPrompt
        )
    }

    private val deepBatchModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = batchExtractConfig(ThinkingLevel.LOW),
            systemInstruction = analystSystemPrompt
        )
    }

    // Plain-text Google Search models (never mix Tool.googleSearch() with responseSchema)
    private val trendSearchFastModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            },
            tools = listOf(Tool.googleSearch()),
            systemInstruction = trendSearchSystemPrompt
        )
    }

    private val trendSearchDeepModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            },
            tools = listOf(Tool.googleSearch()),
            systemInstruction = trendSearchSystemPrompt
        )
    }

    /** Inspects PDF page count safely on IO without holding file locks afterward. */
    suspend fun inspectPdfPageCount(cacheDir: File, pdfBytes: ByteArray): Int = withContext(Dispatchers.IO) {
        val tempFile = File(cacheDir, "gp_inspect_${UUID.randomUUID()}.pdf")
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            tempFile.writeBytes(pdfBytes)
            pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            renderer.pageCount.coerceAtLeast(0)
        } catch (e: Exception) {
            Log.w(TAG, "PDF page inspection fallback: ${e.message}")
            0
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
            try { tempFile.delete() } catch (_: Exception) {}
        }
    }

    suspend fun analyzePapers(
        cacheDir: File,
        examTrack: PaperAnalysisExamTrack,
        examName: String,
        examDescription: String,
        subjectFocus: String = "",
        yearSpanLabel: String,
        planDays: Int,
        dailyHours: Int,
        pdfs: List<AttachedPaperPdf>,
        photos: List<AttachedPaperPhoto>,
        pastedText: String,
        language: AppLanguage,
        deepReasoning: Boolean = false,
        onProgress: (PaperAnalysisProgress) -> Unit = {},
    ): PaperAnalysisAiResult {
        onProgress(
            PaperAnalysisProgress(
                stage = PaperAnalysisStage.PREPARING_FILES,
                currentStep = 0,
                totalSteps = 1,
                fraction = 0.08f
            )
        )

        val totalHours = planDays * dailyHours
        val cleanText = pastedText.trim().take(12_000)
        val cleanFocus = subjectFocus.trim().take(200)
        // Fast parallel extraction + balanced quick synthesis by default; reserve heavy MEDIUM thinking for explicit Deep Reasoning toggle.
        val preferDeepPrimary = deepReasoning

        val primarySynthesisModel = if (preferDeepPrimary) highReasoningAnalysisModel else balancedDeepAnalysisModel
        val fallbackSynthesisModel = fastAnalysisModel
        val hasMediaInputs = pdfs.isNotEmpty() || photos.isNotEmpty()

        val (mediaParts, precomputedTrendBrief) = coroutineScope {
            val mediaDeferred = async {
                prepareMediaParts(
                    cacheDir = cacheDir,
                    pdfs = pdfs,
                    photos = photos,
                    onCompressing = { hint ->
                        onProgress(
                            PaperAnalysisProgress(
                                stage = PaperAnalysisStage.COMPRESSING_PDF,
                                currentStep = 1,
                                totalSteps = 1,
                                fraction = 0.16f,
                                detailHint = hint
                            )
                        )
                    }
                )
            }
            val trendDeferred = if (hasMediaInputs && cleanFocus.isNotBlank()) {
                async {
                    fetchLiveExamTrendBrief(
                        examName = examName,
                        examDescription = examDescription,
                        subjectFocus = cleanFocus,
                        yearSpanLabel = yearSpanLabel,
                        required = false,
                        deepReasoning = preferDeepPrimary
                    )
                }
            } else {
                null
            }
            mediaDeferred.await() to (trendDeferred?.await() ?: "")
        }

        val batches = partitionIntoSafeBatches(mediaParts)
        var liveTrendBrief = precomputedTrendBrief
        if (batches.isEmpty()) {
            onProgress(
                PaperAnalysisProgress(
                    stage = PaperAnalysisStage.SEARCHING_TRENDS,
                    currentStep = 1,
                    totalSteps = 1,
                    fraction = 0.30f,
                    detailHint = listOf(examName, cleanFocus, yearSpanLabel)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                        .take(90)
                )
            )
            liveTrendBrief = fetchLiveExamTrendBrief(
                examName = examName,
                examDescription = examDescription,
                subjectFocus = cleanFocus,
                yearSpanLabel = yearSpanLabel,
                required = cleanText.isBlank(),
                deepReasoning = preferDeepPrimary
            )
        }

        // Direct path when 0 or 1 small batch (up to ~4.2 MB, <= 12 pages or <= 8 photos)
        if (batches.size <= 1) {
            val singleBatch = batches.firstOrNull().orEmpty()
            onProgress(
                PaperAnalysisProgress(
                    stage = PaperAnalysisStage.ANALYZING_BATCH,
                    currentStep = 1,
                    totalSteps = 1,
                    fraction = 0.54f,
                    detailHint = singleBatch.joinToString(", ") { it.displayLabel }.ifBlank {
                        listOf(examName, cleanFocus).filter { it.isNotBlank() }.joinToString(" · ")
                    }.take(90)
                )
            )

            try {
                val promptContent = buildSinglePassPrompt(
                    examName = examName,
                    examDescription = examDescription,
                    subjectFocus = cleanFocus,
                    yearSpanLabel = yearSpanLabel,
                    planDays = planDays,
                    dailyHours = dailyHours,
                    totalHours = totalHours,
                    parts = singleBatch,
                    cleanText = cleanText,
                    liveTrendBrief = liveTrendBrief,
                    language = language
                )
                val rawJson = streamWithModelPair(
                    primary = primarySynthesisModel,
                    fallback = fallbackSynthesisModel,
                    primaryTimeoutMs = if (preferDeepPrimary) SYNTHESIS_DEEP_TIMEOUT_MS else SYNTHESIS_FAST_TIMEOUT_MS,
                    fallbackTimeoutMs = SYNTHESIS_DEEP_TIMEOUT_MS,
                    prompt = promptContent
                )
                return PaperAnalysisUtils.parseAnalysisResult(
                    rawJson = rawJson,
                    examTrack = examTrack,
                    examDisplayName = examName,
                    subjectFocus = cleanFocus
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // If single media batch failed (e.g. quirky coaching-institute raw PDF or multi-page image cluster),
                // convert PDF to JPEG pages & split-retry before giving up!
                if (singleBatch.isNotEmpty() && PaperAnalysisUtils.isRecoverableBatchError(e)) {
                    Log.w(TAG, "Single-pass media analysis failed; recovering via JPEG conversion + split-retry", e)
                    val recoveryFindings = extractBatchWithSplitRetry(
                        cacheDir = cacheDir,
                        examName = examName,
                        examDescription = examDescription,
                        subjectFocus = cleanFocus,
                        yearSpanLabel = yearSpanLabel,
                        batchLabel = "Paper Set",
                        parts = singleBatch,
                        language = language,
                        preferDeepPrimary = preferDeepPrimary,
                        onProgressHint = { hint ->
                            onProgress(
                                PaperAnalysisProgress(
                                    stage = PaperAnalysisStage.COMPRESSING_PDF,
                                    currentStep = 1,
                                    totalSteps = 1,
                                    fraction = 0.62f,
                                    detailHint = hint
                                )
                            )
                        }
                    )
                    if (recoveryFindings.isNotEmpty()) {
                        onProgress(
                            PaperAnalysisProgress(
                                stage = PaperAnalysisStage.SYNTHESIZING_PLAN,
                                currentStep = 1,
                                totalSteps = 1,
                                fraction = 0.85f
                            )
                        )
                        val recoverySynthesisPrompt = buildSynthesisPrompt(
                            examName = examName,
                            examDescription = examDescription,
                            subjectFocus = cleanFocus,
                            yearSpanLabel = yearSpanLabel,
                            planDays = planDays,
                            dailyHours = dailyHours,
                            totalHours = totalHours,
                            findings = recoveryFindings,
                            cleanText = cleanText,
                            liveTrendBrief = liveTrendBrief,
                            language = language
                        )
                        val rawRecovered = streamWithModelPair(
                            primary = primarySynthesisModel,
                            fallback = fallbackSynthesisModel,
                            primaryTimeoutMs = SYNTHESIS_DEEP_TIMEOUT_MS,
                            fallbackTimeoutMs = SYNTHESIS_DEEP_TIMEOUT_MS,
                            prompt = recoverySynthesisPrompt
                        )
                        return PaperAnalysisUtils.parseAnalysisResult(
                            rawJson = rawRecovered,
                            examTrack = examTrack,
                            examDisplayName = examName,
                            subjectFocus = cleanFocus
                        )
                    }
                }
                throw IllegalStateException(PaperAnalysisUtils.humanizeAnalysisError(e), e)
            }
        }

        // Multi-batch parallel Map-Reduce path with per-batch PDF-to-JPEG & split-retry recovery
        val totalBatches = batches.size
        val completedCount = AtomicInteger(0)
        val semaphore = Semaphore(MAX_CONCURRENT_BATCH_EXTRACTIONS)

        onProgress(
            PaperAnalysisProgress(
                stage = PaperAnalysisStage.ANALYZING_BATCH,
                currentStep = 1,
                totalSteps = totalBatches,
                fraction = 0.28f,
                detailHint = "Extracting $totalBatches paper chunks in parallel…"
            )
        )

        val batchOutcomes = coroutineScope {
            batches.mapIndexed { idx, batchParts ->
                async {
                    semaphore.withPermit {
                        currentCoroutineContext().ensureActive()
                        val stepNum = idx + 1
                        try {
                            val extracted = extractBatchWithSplitRetry(
                                cacheDir = cacheDir,
                                examName = examName,
                                examDescription = examDescription,
                                subjectFocus = cleanFocus,
                                yearSpanLabel = yearSpanLabel,
                                batchLabel = "Batch $stepNum/$totalBatches",
                                parts = batchParts,
                                language = language,
                                preferDeepPrimary = preferDeepPrimary,
                                onProgressHint = { /* Keep parallel progress clean */ }
                            )
                            val done = completedCount.incrementAndGet()
                            val batchFraction = 0.28f + (0.48f * (done.toFloat() / totalBatches.toFloat()))
                            onProgress(
                                PaperAnalysisProgress(
                                    stage = PaperAnalysisStage.ANALYZING_BATCH,
                                    currentStep = done,
                                    totalSteps = totalBatches,
                                    fraction = batchFraction,
                                    detailHint = batchParts.joinToString(", ") { it.displayLabel }.take(90)
                                )
                            )
                            Result.success(extracted)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (!PaperAnalysisUtils.isRecoverableBatchError(e)) throw e
                            completedCount.incrementAndGet()
                            Log.w(TAG, "Batch $stepNum/$totalBatches failed even after split recovery: ${e.message}", e)
                            Result.failure(e)
                        }
                    }
                }
            }.awaitAll()
        }

        val findings = mutableListOf<BatchExtractionFinding>()
        var lastError: Exception? = null
        batchOutcomes.forEach { outcome ->
            outcome.onSuccess { findings.addAll(it) }
            outcome.onFailure { err ->
                if (err is Exception) lastError = err
            }
        }

        if (findings.isEmpty()) {
            val friendly = lastError?.let { PaperAnalysisUtils.humanizeAnalysisError(it) }
                ?: "Could not extract questions from the uploaded papers. Please ensure the PDF is readable and unencrypted."
            throw IllegalStateException(friendly, lastError)
        }

        onProgress(
            PaperAnalysisProgress(
                stage = PaperAnalysisStage.SYNTHESIZING_PLAN,
                currentStep = totalBatches,
                totalSteps = totalBatches,
                fraction = 0.86f
            )
        )

        val synthesisPrompt = buildSynthesisPrompt(
            examName = examName,
            examDescription = examDescription,
            subjectFocus = cleanFocus,
            yearSpanLabel = yearSpanLabel,
            planDays = planDays,
            dailyHours = dailyHours,
            totalHours = totalHours,
            findings = findings,
            cleanText = cleanText,
            liveTrendBrief = liveTrendBrief,
            language = language
        )
        val finalRawJson = try {
            streamWithModelPair(
                primary = primarySynthesisModel,
                fallback = fallbackSynthesisModel,
                primaryTimeoutMs = SYNTHESIS_DEEP_TIMEOUT_MS,
                fallbackTimeoutMs = SYNTHESIS_DEEP_TIMEOUT_MS,
                prompt = synthesisPrompt
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException(PaperAnalysisUtils.humanizeAnalysisError(e), e)
        }

        return PaperAnalysisUtils.parseAnalysisResult(
            rawJson = finalRawJson,
            examTrack = examTrack,
            examDisplayName = examName,
            subjectFocus = cleanFocus
        )
    }

    private suspend fun fetchLiveExamTrendBrief(
        examName: String,
        examDescription: String,
        subjectFocus: String,
        yearSpanLabel: String,
        required: Boolean,
        deepReasoning: Boolean,
    ): String {
        val searchPrompt = content {
            text(
                buildString {
                    appendLine("Competitive Exam: $examName ($examDescription)")
                    appendLine("Target Year Span: $yearSpanLabel")
                    if (subjectFocus.isNotBlank()) {
                        appendLine("Focused Subject / Chapters: $subjectFocus")
                    }
                    appendLine(
                        "Search recent official paper analyses, syllabus weightages, question-type distributions " +
                            "(such as Multiple Correct, Numerical Value, Matrix Match, Paragraph, Assertion-Reason, MSQ, NAT), " +
                            "difficulty shifts, and recurring examiner traps for this exam and span. Summarize concisely in plain bullets."
                    )
                }
            )
        }
        return try {
            val raw = streamWithModelPair(
                primary = if (deepReasoning) trendSearchDeepModel else trendSearchFastModel,
                fallback = if (deepReasoning) trendSearchFastModel else trendSearchDeepModel,
                primaryTimeoutMs = TREND_SEARCH_TIMEOUT_MS,
                fallbackTimeoutMs = TREND_SEARCH_TIMEOUT_MS,
                prompt = searchPrompt,
                cleanAsJson = false
            )
            raw.trim().take(4500)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (FirebaseAiSupport.isNonRetryableClientOrAuthError(e)) throw e
            Log.w(TAG, "Live trend search fallback: ${e.message}")
            if (required) {
                ""
            } else {
                ""
            }
        }
    }

    private suspend fun extractBatchWithSplitRetry(
        cacheDir: File,
        examName: String,
        examDescription: String,
        subjectFocus: String,
        yearSpanLabel: String,
        batchLabel: String,
        parts: List<MediaChunkPart>,
        language: AppLanguage,
        preferDeepPrimary: Boolean,
        onProgressHint: (String) -> Unit,
    ): List<BatchExtractionFinding> {
        if (parts.isEmpty()) return emptyList()
        currentCoroutineContext().ensureActive()

        val primaryBatch = if (preferDeepPrimary) deepBatchModel else fastBatchModel
        val fallbackBatch = if (preferDeepPrimary) fastBatchModel else deepBatchModel

        try {
            val batchPrompt = buildBatchExtractionPrompt(
                examName = examName,
                examDescription = examDescription,
                subjectFocus = subjectFocus,
                yearSpanLabel = yearSpanLabel,
                batchLabel = batchLabel,
                parts = parts,
                language = language
            )
            val rawBatch = streamWithModelPair(
                primary = primaryBatch,
                fallback = fallbackBatch,
                primaryTimeoutMs = if (preferDeepPrimary) BATCH_DEEP_TIMEOUT_MS else BATCH_FAST_TIMEOUT_MS,
                fallbackTimeoutMs = BATCH_DEEP_TIMEOUT_MS,
                prompt = batchPrompt
            )
            return listOf(parseBatchFinding(batchLabel, rawBatch))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!PaperAnalysisUtils.isRecoverableBatchError(e)) throw e

            // Case 1: Batch contains a raw PDF that failed ingestion -> render PDF pages to JPEG chunks and retry
            val pdfPart = parts.filterIsInstance<MediaChunkPart.PdfPart>().firstOrNull()
            if (pdfPart != null && parts.size == 1) {
                Log.w(TAG, "Raw PDF batch failed for ${pdfPart.displayLabel}; rendering pages to JPEGs for recovery", e)
                onProgressHint("Rendering ${pdfPart.displayLabel} pages…")
                val renderedImages = withContext(Dispatchers.IO) {
                    renderPdfToJpegs(cacheDir, pdfPart.sourcePdf)
                }
                val subBatches = PaperAnalysisUtils.partitionItemsIntoSafeBatches(
                    items = renderedImages,
                    descriptorOf = { PaperAnalysisUtils.BatchItemDescriptor(it.approxBytes, isPdf = false) },
                    maxBytes = 3_000_000L,
                    maxImagesPerBatch = 6
                )
                val out = mutableListOf<BatchExtractionFinding>()
                subBatches.forEachIndexed { subIdx, subParts ->
                    runCatching {
                        extractBatchWithSplitRetry(
                            cacheDir = cacheDir,
                            examName = examName,
                            examDescription = examDescription,
                            subjectFocus = subjectFocus,
                            yearSpanLabel = yearSpanLabel,
                            batchLabel = "$batchLabel·${subIdx + 1}",
                            parts = subParts,
                            language = language,
                            preferDeepPrimary = preferDeepPrimary,
                            onProgressHint = onProgressHint
                        )
                    }.onSuccess { out.addAll(it) }
                }
                if (out.isNotEmpty()) return out
            }

            // Case 2: Multi-part batch failed -> binary split in half
            if (parts.size > 1) {
                val mid = parts.size / 2
                val left = parts.subList(0, mid)
                val right = parts.subList(mid, parts.size)
                Log.w(TAG, "Splitting $batchLabel (${parts.size} parts) into ${left.size} + ${right.size}", e)
                onProgressHint("Splitting $batchLabel (${parts.size} pages)…")
                val out = mutableListOf<BatchExtractionFinding>()
                runCatching {
                    extractBatchWithSplitRetry(
                        cacheDir, examName, examDescription, subjectFocus, yearSpanLabel,
                        "$batchLabel·A", left, language, preferDeepPrimary, onProgressHint
                    )
                }.onSuccess { out.addAll(it) }
                runCatching {
                    extractBatchWithSplitRetry(
                        cacheDir, examName, examDescription, subjectFocus, yearSpanLabel,
                        "$batchLabel·B", right, language, preferDeepPrimary, onProgressHint
                    )
                }.onSuccess { out.addAll(it) }
                if (out.isNotEmpty()) return out
            }

            throw e
        }
    }

    private suspend fun prepareMediaParts(
        cacheDir: File,
        pdfs: List<AttachedPaperPdf>,
        photos: List<AttachedPaperPhoto>,
        onCompressing: (String) -> Unit,
    ): List<MediaChunkPart> = withContext(Dispatchers.IO) {
        val maxPagesPerPdf = if (pdfs.size >= 2) {
            PaperAnalysisUtils.MAX_RENDERED_PAGES_MULTI_PDF
        } else {
            PaperAnalysisUtils.MAX_RENDERED_PAGES_PER_PDF
        }

        val pdfParts = coroutineScope {
            pdfs.map { pdf ->
                async(Dispatchers.IO) {
                    currentCoroutineContext().ensureActive()
                    val pageCount = if (pdf.pageCount > 0) pdf.pageCount else inspectPdfPageCount(cacheDir, pdf.bytes)
                    if (PaperAnalysisUtils.shouldRenderPdfAsPageImages(pdf.sizeBytes, pageCount)) {
                        onCompressing("${pdf.displayName}${if (pageCount > 0) " ($pageCount pages)" else ""}")
                        renderPdfToJpegs(cacheDir, pdf, maxPagesPerPdf)
                    } else {
                        listOf(MediaChunkPart.PdfPart(pdf.displayName, pdf.bytes, pdf))
                    }
                }
            }.awaitAll().flatten()
        }

        val photoParts = photos.map { photo ->
            currentCoroutineContext().ensureActive()
            MediaChunkPart.ImagePart(photo.displayName, photo.jpegBytes)
        }

        pdfParts + photoParts
    }

    private suspend fun renderPdfToJpegs(
        cacheDir: File,
        pdf: AttachedPaperPdf,
        maxPages: Int = PaperAnalysisUtils.MAX_RENDERED_PAGES_PER_PDF,
    ): List<MediaChunkPart.ImagePart> {
        val tempFile = File(cacheDir, "gp_paper_${UUID.randomUUID()}.pdf")
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            tempFile.writeBytes(pdf.bytes)
            pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            val totalPages = renderer.pageCount
            if (totalPages <= 0) {
                throw IllegalStateException("PDF \"${pdf.displayName}\" has no readable pages.")
            }

            val indices = PaperAnalysisUtils.selectRepresentativePages(
                totalPages = totalPages,
                maxCount = maxPages
            )
            val out = mutableListOf<MediaChunkPart.ImagePart>()

            for (pageIndex in indices) {
                currentCoroutineContext().ensureActive()
                val page = renderer.openPage(pageIndex)
                var bitmap: Bitmap? = null
                try {
                    val targetWidth = (page.width * 1.3f).roundToInt().coerceIn(768, 1080)
                    val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                    val targetHeight = (targetWidth * aspect).roundToInt().coerceIn(400, 1600)
                    bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                    val baos = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 70, baos)
                    out.add(
                        MediaChunkPart.ImagePart(
                            displayLabel = "${pdf.displayName} (p.${pageIndex + 1})",
                            jpegBytes = baos.toByteArray()
                        )
                    )
                } finally {
                    bitmap?.recycle()
                    page.close()
                }
            }

            if (out.isEmpty()) {
                throw IllegalStateException("Could not extract pages from \"${pdf.displayName}\".")
            }
            out
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "PdfRenderer failed on ${pdf.displayName}", e)
            throw IllegalStateException(
                "Could not read \"${pdf.displayName}\". Make sure it is a valid, unencrypted PDF."
            )
        } finally {
            try { renderer?.close() } catch (_: Exception) {}
            try { pfd?.close() } catch (_: Exception) {}
            try { tempFile.delete() } catch (_: Exception) {}
        }
    }

    private fun partitionIntoSafeBatches(parts: List<MediaChunkPart>): List<List<MediaChunkPart>> =
        PaperAnalysisUtils.partitionItemsIntoSafeBatches(
            items = parts,
            descriptorOf = { part ->
                PaperAnalysisUtils.BatchItemDescriptor(
                    approxBytes = part.approxBytes,
                    isPdf = part is MediaChunkPart.PdfPart
                )
            }
        )

    private fun buildSinglePassPrompt(
        examName: String,
        examDescription: String,
        subjectFocus: String,
        yearSpanLabel: String,
        planDays: Int,
        dailyHours: Int,
        totalHours: Int,
        parts: List<MediaChunkPart>,
        cleanText: String,
        liveTrendBrief: String,
        language: AppLanguage,
    ): Content = content {
        parts.forEach { part ->
            when (part) {
                is MediaChunkPart.PdfPart -> inlineData(part.bytes, "application/pdf")
                is MediaChunkPart.ImagePart -> inlineData(part.jpegBytes, "image/jpeg")
            }
        }
        val attachmentNote = if (parts.isNotEmpty()) {
            "Attached paper sources (${parts.size}): ${parts.joinToString(", ") { it.displayLabel }.take(400)}"
        } else {
            "Input Mode: Exam & Topic Trend Analysis (no files attached — use exam profile, topic focus & search brief)."
        }
        text(
            buildString {
                appendLine("Target Competitive Exam: $examName ($examDescription)")
                appendLine("Past Paper Span: $yearSpanLabel")
                if (subjectFocus.isNotBlank()) appendLine("Focused Subject / Chapters: $subjectFocus")
                appendLine("Requested Output Language: ${language.promptName}")
                appendLine("Study Plan Budget: $planDays days at $dailyHours hours/day (~$totalHours total study hours).")
                appendLine(attachmentNote)
                if (liveTrendBrief.isNotBlank()) {
                    appendLine()
                    appendLine("=== LIVE PYQ & PATTERN RESEARCH BRIEF ===")
                    appendLine(liveTrendBrief)
                }
                if (cleanText.isNotBlank()) {
                    appendLine()
                    appendLine("=== PAST PAPER QUESTIONS / NOTES ===")
                    appendLine(cleanText)
                }
                appendLine()
                appendLine(
                    "Perform a thorough competitive-exam analysis (incorporating 2026 syllabus updates where applicable). " +
                        "1) Rank 8–12 key topics with realistic % weightages (prioritizing focused subjects if given). " +
                        "2) Break down difficultyEasyPct + difficultyMediumPct + difficultyHardPct = 100. " +
                        "3) Break down 3–6 questionTypes (e.g., Multiple Correct, Numerical/Integer, Matrix Match, Paragraph, Single Choice, Assertion-Reason, MSQ, NAT) with sharePercent & markingNote. " +
                        "4) Identify 4–6 specific examiner traps / negative-marking pitfalls in commonTraps. " +
                        "5) Generate 4 high-probability predictedQuestions with exact options (or [] for numerical), correctAnswer, stepByStepSolution, and trapWarning. " +
                        "6) List expectedHotTopics, smart strategyTips, and a phased $planDays-day studyPlanTasks roadmap fitting $dailyHours hrs/day. " +
                        "Return strictly valid JSON matching the schema."
                )
            }
        )
    }

    private fun buildBatchExtractionPrompt(
        examName: String,
        examDescription: String,
        subjectFocus: String,
        yearSpanLabel: String,
        batchLabel: String,
        parts: List<MediaChunkPart>,
        language: AppLanguage,
    ): Content = content {
        parts.forEach { part ->
            when (part) {
                is MediaChunkPart.PdfPart -> inlineData(part.bytes, "application/pdf")
                is MediaChunkPart.ImagePart -> inlineData(part.jpegBytes, "image/jpeg")
            }
        }
        text(
            buildString {
                appendLine("Target Exam: $examName ($examDescription) | Paper Span: $yearSpanLabel")
                if (subjectFocus.isNotBlank()) appendLine("User Focus: $subjectFocus")
                appendLine("Processing $batchLabel (${parts.joinToString(", ") { it.displayLabel }.take(300)}).")
                appendLine(
                    "Carefully inspect every question/page visible in THIS batch. " +
                        "Extract chapters/topics, estimated % share, difficulty mix (sum=100), observed question formats " +
                        "(e.g., Multiple Correct +4/-2, Integer/Numerical, Matrix Match, Paragraph, Assertion-Reason), " +
                        "examiner traps, and recurring concepts. Write topic names and notes in ${language.promptName}. Return concise JSON."
                )
            }
        )
    }

    private fun buildSynthesisPrompt(
        examName: String,
        examDescription: String,
        subjectFocus: String,
        yearSpanLabel: String,
        planDays: Int,
        dailyHours: Int,
        totalHours: Int,
        findings: List<BatchExtractionFinding>,
        cleanText: String,
        liveTrendBrief: String,
        language: AppLanguage,
    ): Content = content {
        text(
            buildString {
                appendLine("Target Competitive Exam: $examName ($examDescription)")
                appendLine("Past Paper Span: $yearSpanLabel")
                if (subjectFocus.isNotBlank()) appendLine("Focused Subject / Chapters: $subjectFocus")
                appendLine("Requested Output Language: ${language.promptName}")
                appendLine("Study Plan Budget: $planDays days at $dailyHours hours/day (~$totalHours total study hours).")
                appendLine()
                appendLine("=== EXTRACTED FINDINGS ACROSS ${findings.size} PAPER CHUNKS ===")
                findings.forEach { f ->
                    appendLine("${f.batchLabel}: ${f.summary}")
                    appendLine("Difficulty approx: Easy=${f.easyPct}%, Med=${f.mediumPct}%, Hard=${f.hardPct}%")
                    if (f.topicLines.isNotEmpty()) appendLine("Topics: ${f.topicLines.joinToString(" | ")}")
                    if (f.questionTypeLines.isNotEmpty()) appendLine("Question Formats: ${f.questionTypeLines.joinToString(", ")}")
                    if (f.trapLines.isNotEmpty()) appendLine("Traps: ${f.trapLines.joinToString(" ; ")}")
                    if (f.hotConcepts.isNotEmpty()) appendLine("Hot Concepts: ${f.hotConcepts.joinToString(", ")}")
                    appendLine()
                }
                if (liveTrendBrief.isNotBlank()) {
                    appendLine("=== LIVE PYQ & PATTERN RESEARCH BRIEF ===")
                    appendLine(liveTrendBrief)
                    appendLine()
                }
                if (cleanText.isNotBlank()) {
                    appendLine("=== ADDITIONAL PASTED PAPER TEXT / NOTES ===")
                    appendLine(cleanText)
                    appendLine()
                }
                appendLine(
                    "Synthesize ALL findings above into a unified Paper Analysis Report in ${language.promptName}. " +
                        "Merge duplicate topics, rank by combined weightage (sum ~100%), normalize difficultyEasyPct+Medium+Hard=100, " +
                        "populate questionTypes (with sharePercent and markingNote) and commonTraps, " +
                        "generate 4 high-probability predictedQuestions with complete stepByStepSolution & trapWarning, " +
                        "list expectedHotTopics and strategyTips, and generate a complete $planDays-day phased studyPlanTasks roadmap fitting $dailyHours hrs/day."
                )
            }
        )
    }

    suspend fun generateMorePredictedQuestions(
        examTrackLabel: String,
        subjectFocus: String,
        topTopics: List<String>,
        questionTypes: List<String>,
        commonTraps: List<String>,
        existingQuestionTexts: List<String>,
        language: AppLanguage,
        existingCount: Int,
    ): List<PredictedQuestion> {
        val prompt = content {
            text(
                buildString {
                    appendLine("Competitive Exam: $examTrackLabel")
                    if (subjectFocus.isNotBlank()) appendLine("Subject Focus: $subjectFocus")
                    appendLine("Output Language: ${language.promptName}")
                    if (topTopics.isNotEmpty()) appendLine("Top Weighted Topics: ${topTopics.joinToString(", ")}")
                    if (questionTypes.isNotEmpty()) appendLine("Target Question Formats: ${questionTypes.joinToString(", ")}")
                    if (commonTraps.isNotEmpty()) appendLine("Common Traps to Test: ${commonTraps.joinToString(" | ")}")
                    if (existingQuestionTexts.isNotEmpty()) {
                        appendLine("Already generated questions (DO NOT repeat these concepts):")
                        existingQuestionTexts.take(8).forEachIndexed { i, q ->
                            appendLine("${i + 1}. ${q.take(140)}")
                        }
                    }
                    appendLine()
                    appendLine(
                        "Generate 4 fresh, challenging, exam-accurate predictedQuestions with clear stepByStepSolution and trapWarning " +
                            "in ${language.promptName}. Use readable Unicode math symbols (x², √, π, Δ, θ, →) without raw LaTeX backslashes."
                    )
                }
            )
        }
        val raw = try {
            streamWithModelPair(
                primary = deepPredictedModel,
                fallback = fastPredictedModel,
                primaryTimeoutMs = PREDICT_MORE_DEEP_TIMEOUT_MS,
                fallbackTimeoutMs = PREDICT_MORE_FAST_TIMEOUT_MS,
                prompt = prompt
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException(PaperAnalysisUtils.humanizeAnalysisError(e), e)
        }
        val parsed = PaperAnalysisUtils.parsePredictedQuestions(raw, idPrefix = "pq_${existingCount + 1}")
        if (parsed.isEmpty()) {
            throw IllegalStateException("Could not format predicted questions. Please try again.")
        }
        return parsed
    }

    private suspend fun streamWithModelPair(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        primaryTimeoutMs: Long,
        fallbackTimeoutMs: Long,
        prompt: Content,
        cleanAsJson: Boolean = true,
    ): String {
        return try {
            withTimeout(primaryTimeoutMs) {
                collectStreamText(primary, prompt, cleanAsJson)
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            if (e is TimeoutCancellationException) {
                Log.w(TAG, "Primary model timed out after ${primaryTimeoutMs}ms; falling back")
                withTimeout(fallbackTimeoutMs) {
                    collectStreamText(fallback, prompt, cleanAsJson)
                }
            } else {
                throw e
            }
        } catch (e: Exception) {
            if (shouldFailoverToBackupModel(e)) {
                Log.w(TAG, "Primary model error (${e.javaClass.simpleName}: ${e.message}); falling back", e)
                withTimeout(fallbackTimeoutMs) {
                    collectStreamText(fallback, prompt, cleanAsJson)
                }
            } else {
                throw e
            }
        }
    }

    private suspend fun collectStreamText(
        model: GenerativeModel,
        prompt: Content,
        cleanAsJson: Boolean = true,
    ): String = FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
        val sb = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            chunk.text?.let { sb.append(it) }
        }
        val raw = sb.toString().trim()
        val out = if (cleanAsJson) PaperAnalysisUtils.extractAndRepairJsonObject(raw) else raw
        if (out.isEmpty()) {
            throw IllegalStateException("AI returned an empty analysis response. Please retry.")
        }
        if (cleanAsJson) {
            // Verify strict parseability inside streamWithModelPair so malformed output triggers automatic model failover.
            PaperAnalysisUtils.parseJsonObjectMap(out)
        }
        out
    }

    private fun shouldFailoverToBackupModel(e: Exception): Boolean {
        if (FirebaseAiSupport.isNonRetryableClientOrAuthError(e)) return false
        if (FirebaseAiSupport.isTransientAiFailure(e)) return true
        if (e is IllegalArgumentException) return true
        val msg = FirebaseAiSupport.messageChain(e).lowercase()
        return msg.contains("json") || msg.contains("stopped") || msg.contains("empty") || msg.contains("unterminated")
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseBatchFinding(batchLabel: String, rawJson: String): BatchExtractionFinding {
        val obj = PaperAnalysisUtils.parseJsonObjectMap(rawJson)
        val summary = (obj["batchSummary"] as? String)?.trim().orEmpty()
        val topicsArr = (obj["topicsFound"] as? List<*>)?.mapNotNull { it as? Map<String, Any?> }.orEmpty()
        val topicLines = topicsArr.mapNotNull { t ->
            val name = (t["name"] as? String)?.trim().orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            val subj = (t["subject"] as? String)?.trim().orEmpty().ifBlank { "General" }
            val share = (t["estimatedSharePct"] as? Number)?.toInt() ?: 8
            val note = (t["frequencyNote"] as? String)?.trim().orEmpty()
            "$name ($subj, ~$share%${if (note.isNotEmpty()) ", $note" else ""})"
        }
        val questionTypeLines = (obj["questionTypesFound"] as? List<*>)
            ?.mapNotNull { (it as? String)?.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        val trapLines = (obj["observedTraps"] as? List<*>)
            ?.mapNotNull { (it as? String)?.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        val hot = (obj["hotConcepts"] as? List<*>)
            ?.mapNotNull { (it as? String)?.trim() }?.filter { it.isNotEmpty() }.orEmpty()

        return BatchExtractionFinding(
            batchLabel = batchLabel,
            summary = summary,
            topicLines = topicLines,
            questionTypeLines = questionTypeLines,
            trapLines = trapLines,
            hotConcepts = hot,
            easyPct = ((obj["difficultyEasyPct"] as? Number)?.toInt() ?: 25).coerceIn(0, 100),
            mediumPct = ((obj["difficultyMediumPct"] as? Number)?.toInt() ?: 45).coerceIn(0, 100),
            hardPct = ((obj["difficultyHardPct"] as? Number)?.toInt() ?: 30).coerceIn(0, 100)
        )
    }
}
