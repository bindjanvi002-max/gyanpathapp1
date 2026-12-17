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
import com.example.model.CHAPTER_TEST_TOTAL_MARKS
import com.example.model.ChapterGradingAiResult
import com.example.model.ChapterQuestionGrade
import com.example.model.ChapterQuestionType
import com.example.model.ChapterTestAiResult
import com.example.model.ChapterTestPaper
import com.example.model.ChapterTestProgress
import com.example.model.ChapterTestQuestion
import com.example.model.ChapterTestScoringMode
import com.example.model.ChapterTestSection
import com.example.model.ChapterTestStage
import com.example.model.MAX_AI_SINGLE_REQUEST_BYTES
import com.example.model.QuizDifficulty
import com.example.util.ChapterTestGenerationUtils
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

private const val TAG = "GeminiChapterTest"
private const val FAST_MODEL = "gemini-3.5-flash-lite"
private const val DEEP_MODEL = "gemini-4-hydrogen"

private const val FAST_TIMEOUT_MS = 38_000L
private const val DEEP_TIMEOUT_MS = 55_000L
private const val SUMMARY_TIMEOUT_MS = 15_000L
private const val SYLLABUS_SEARCH_TIMEOUT_MS = 18_000L
private const val MAX_CONCURRENT_BATCH_CALLS = 4

private const val OVERSIZED_PDF_THRESHOLD_BYTES = 10L * 1024L * 1024L
private const val MAX_BATCH_BYTES = MAX_AI_SINGLE_REQUEST_BYTES
private const val MAX_IMAGES_PER_BATCH = 16
private const val MAX_PDFS_PER_BATCH = 3
private const val MAX_RENDERED_PAGES_PER_OVERSIZED_PDF = 24

private val NON_TRANSIENT_STATUS_REGEX = Regex("\\b(?:401|403)\\b")

private sealed interface ChapterMediaPart {
    val approxBytes: Long
    val displayLabel: String

    data class PdfPart(
        override val displayLabel: String,
        val bytes: ByteArray,
    ) : ChapterMediaPart {
        override val approxBytes: Long get() = bytes.size.toLong()
    }

    data class ImagePart(
        override val displayLabel: String,
        val jpegBytes: ByteArray,
    ) : ChapterMediaPart {
        override val approxBytes: Long get() = jpegBytes.size.toLong()
    }
}

private data class ChapterBatchSummary(
    val batchLabel: String,
    val chapterTitle: String,
    val subject: String,
    val keyConcepts: List<String>,
    val formulasAndFacts: List<String>,
    val sampleProblems: List<String>,
)

private data class McqBatchPlan(
    val batchIndex: Int,
    val count: Int,
    val focusHint: String,
)

class GeminiChapterTestRepository {

    private val generatorSystemPrompt = content {
        text(
            "You are GyanPath MCQ Assessment Architect, an expert Indian school-board (CBSE/NCERT/ICSE/State) and competitive-exam (JEE/NEET/UPSC/CET/GATE) paper setter. " +
                "Whether given uploaded chapter PDFs/photos/notes OR a Chapter Name, Subject, and Class/Exam syllabus request without files, " +
                "you ALWAYS design the EXACT requested number of unique, 100% MCQ-only questions (never stop at 1 question!). " +
                "When files or notes are provided, ground questions in that material; when only chapter/subject/class is given, draw fully on the official curriculum syllabus and search brief. " +
                "Never generate short-answer or long-answer subjective questions. Every single question MUST be a single-best-answer MCQ " +
                "with exactly 4 distinct options (without 'A.'/'B.'/'C.'/'D.' prefixes), a valid 0-based correctOptionIndex (0-3), " +
                "a concise 1-sentence hint, a thorough conceptual modelAnswer explaining why the right option works and why traps fail, " +
                "and 1 to 3 crisp key takeaways in markingPoints. " +
                "Avoid raw LaTeX backslashes; use readable Unicode math (x², √, π, Δ, θ, →). " +
                "Respond strictly in the requested output language (English, Hindi in Devanagari, or Marathi in Devanagari)."
        )
    }

    private val syllabusSearchSystemPrompt = content {
        text(
            "You are an Indian curriculum & competitive-exam syllabus researcher with live Google Search access. " +
                "Look up the official syllabus, NCERT/board subtopics, key formulas, laws, reactions, and typical MCQ question patterns " +
                "for the specified Chapter, Subject, and Class/Exam. Output concise plain text (no JSON, no markdown code blocks)."
        )
    }

    private val graderSystemPrompt = content {
        text(
            "You are GyanPath Examiner, a supportive academic coach. " +
                "Evaluate subjective answers fairly if provided, and write concise, motivating feedback on missed MCQ concepts. " +
                "Respond strictly in the requested language."
        )
    }

    private val testPaperSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Concise chapter MCQ test title (e.g., Rotational Motion — 50-MCQ Test)."),
            "subject" to Schema.string(description = "Detected subject name (e.g., Physics, Chemistry, Biology, History, Mathematics)."),
            "questions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Unique ID such as q_1 .. q_50."),
                        "marks" to Schema.integer(description = "4 for Competitive +4/-1 mode, or 1 for Standard MCQ mode."),
                        "prompt" to Schema.string(description = "Clear self-contained MCQ stem grounded in the chapter or syllabus."),
                        "options" to Schema.array(
                            items = Schema.string(),
                            description = "Exactly 4 distinct, plausible options without A/B/C/D prefixes."
                        ),
                        "correctOptionIndex" to Schema.integer(
                            description = "0-based correct option index from 0 to 3."
                        ),
                        "hint" to Schema.string(description = "Brief 1-sentence hint."),
                        "modelAnswer" to Schema.string(
                            description = "Concise 1-2 sentence concept explanation for the right option."
                        ),
                        "markingPoints" to Schema.array(
                            items = Schema.string(),
                            description = "1 to 2 crisp formula or exam-trap takeaways."
                        )
                    )
                ),
                description = "Exact requested batch count of unique MCQs."
            )
        )
    )

    private val chapterExtractSchema = Schema.obj(
        properties = mapOf(
            "chapterTitle" to Schema.string(description = "Detected chapter heading or topic."),
            "subject" to Schema.string(description = "Detected subject."),
            "keyConcepts" to Schema.array(
                items = Schema.string(),
                description = "Up to 16 core concepts, definitions, mechanisms, reactions, or historical events covered."
            ),
            "formulasAndFacts" to Schema.array(
                items = Schema.string(),
                description = "Up to 14 key formulas, theorems, dates, laws, or boundary conditions."
            ),
            "sampleProblems" to Schema.array(
                items = Schema.string(),
                description = "Up to 12 potential MCQ scenarios, numericals, assertion cases, or conceptual contrasts."
            )
        )
    )

    private val gradingSchema = Schema.obj(
        properties = mapOf(
            "overallFeedback" to Schema.string(
                description = "2-3 sentence constructive performance summary highlighting strong concepts and what to revise next."
            ),
            "subjectiveGrades" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "questionId" to Schema.string(description = "Matching question ID from the prompt."),
                        "awardedMarks" to Schema.double(description = "Marks awarded from 0.0 up to maxMarks in 0.5 increments."),
                        "feedback" to Schema.string(description = "1-2 sentence explanation of why marks were awarded or deducted."),
                        "missingPoints" to Schema.array(
                            items = Schema.string(),
                            description = "Up to 4 concise key points missing from the student's response."
                        )
                    )
                ),
                description = "Empty array [] for MCQ-only tests; subjective evaluations otherwise."
            )
        )
    )

    private fun testPaperConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = testPaperSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun extractConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = chapterExtractSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun gradingConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = gradingSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val fastPaperModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = testPaperConfig(ThinkingLevel.MINIMAL),
            systemInstruction = generatorSystemPrompt
        )
    }

    private val deepPaperModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = testPaperConfig(ThinkingLevel.LOW),
            systemInstruction = generatorSystemPrompt
        )
    }

    private val fastExtractModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = extractConfig(ThinkingLevel.MINIMAL),
            systemInstruction = generatorSystemPrompt
        )
    }

    private val deepExtractFallbackModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = extractConfig(ThinkingLevel.LOW),
            systemInstruction = generatorSystemPrompt
        )
    }

    private val fastGraderModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = gradingConfig(ThinkingLevel.MINIMAL),
            systemInstruction = graderSystemPrompt
        )
    }

    private val deepGraderFallbackModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = gradingConfig(ThinkingLevel.LOW),
            systemInstruction = graderSystemPrompt
        )
    }

    // Plain-text Google Search models (never combine Tool.googleSearch() with responseSchema/JSON)
    private val syllabusSearchFastModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            },
            tools = listOf(Tool.googleSearch()),
            systemInstruction = syllabusSearchSystemPrompt
        )
    }

    private val syllabusSearchDeepModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            },
            tools = listOf(Tool.googleSearch()),
            systemInstruction = syllabusSearchSystemPrompt
        )
    }

    suspend fun generateChapterTestPaper(
        cacheDir: File,
        chapterTitleHint: String,
        subjectHint: String,
        classOrExamHint: String = "",
        difficulty: QuizDifficulty,
        scoringMode: ChapterTestScoringMode,
        pdfs: List<AttachedPaperPdf>,
        photos: List<AttachedPaperPhoto>,
        pastedText: String,
        language: AppLanguage,
        deepReasoning: Boolean = false,
        onProgress: (ChapterTestProgress) -> Unit = {},
    ): ChapterTestAiResult {
        onProgress(
            ChapterTestProgress(
                stage = ChapterTestStage.PREPARING_FILES,
                currentStep = 0,
                totalSteps = 1,
                fraction = 0.08f
            )
        )

        val mediaParts = prepareMediaParts(
            cacheDir = cacheDir,
            pdfs = pdfs,
            photos = photos,
            onCompressing = { hint ->
                onProgress(
                    ChapterTestProgress(
                        stage = ChapterTestStage.COMPRESSING_PDF,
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
        val marksPerQuestion = scoringMode.positiveMarks
        val targetCount = scoringMode.questionCount
        val isTopicOnly = ChapterTestGenerationUtils.isTopicOnlyInput(
            hasMediaUploads = batches.isNotEmpty(),
            pastedText = cleanText
        )

        if (batches.isEmpty() && cleanText.isBlank() && chapterTitleHint.isBlank() && subjectHint.isBlank() && classOrExamHint.isBlank()) {
            throw IllegalStateException("Please enter a chapter, subject, or exam name, or attach chapter notes/PDFs.")
        }

        // Gather Chapter Summaries: either from uploaded batches OR from Google Search syllabus research
        val summaries = mutableListOf<ChapterBatchSummary>()
        if (batches.isNotEmpty()) {
            val totalExtractBatches = batches.size
            batches.forEachIndexed { idx, batchParts ->
                currentCoroutineContext().ensureActive()
                val stepNum = idx + 1
                val extractFraction = 0.20f + (0.24f * (stepNum.toFloat() / totalExtractBatches.toFloat()))
                onProgress(
                    ChapterTestProgress(
                        stage = ChapterTestStage.EXTRACTING_CHAPTER,
                        currentStep = stepNum,
                        totalSteps = totalExtractBatches,
                        fraction = extractFraction,
                        detailHint = batchParts.joinToString(", ") { it.displayLabel }.take(80)
                    )
                )
                try {
                    val extractPrompt = buildBatchExtractPrompt(
                        chapterTitleHint = chapterTitleHint,
                        subjectHint = subjectHint,
                        batchIndex = stepNum,
                        totalBatches = totalExtractBatches,
                        parts = batchParts,
                        language = language
                    )
                    val rawBatch = streamWithModelPair(
                        primary = if (deepReasoning) deepExtractFallbackModel else fastExtractModel,
                        fallback = if (deepReasoning) fastExtractModel else deepExtractFallbackModel,
                        primaryTimeoutMs = FAST_TIMEOUT_MS,
                        fallbackTimeoutMs = DEEP_TIMEOUT_MS,
                        prompt = extractPrompt
                    )
                    summaries.add(parseBatchSummary(stepNum, rawBatch))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Chapter batch $stepNum/$totalExtractBatches extraction failed: ${e.message}", e)
                    if (summaries.isEmpty() && stepNum == totalExtractBatches && cleanText.isBlank() && chapterTitleHint.isBlank()) {
                        throw e
                    }
                }
            }
        } else if (isTopicOnly) {
            onProgress(
                ChapterTestProgress(
                    stage = ChapterTestStage.SEARCHING_SYLLABUS,
                    currentStep = 1,
                    totalSteps = 1,
                    fraction = 0.26f,
                    detailHint = listOf(classOrExamHint.trim(), subjectHint.trim(), chapterTitleHint.trim())
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                        .take(80)
                )
            )
            val syllabusSummary = researchSyllabusWithGoogleSearch(
                chapterTitleHint = chapterTitleHint,
                subjectHint = subjectHint,
                classOrExamHint = classOrExamHint,
                shortNote = cleanText,
                language = language,
                deepReasoning = deepReasoning
            )
            summaries.add(syllabusSummary)
        }

        if (summaries.isEmpty() && cleanText.isBlank() && !isTopicOnly) {
            throw IllegalStateException("Could not extract chapter content from the uploaded files. Please try clearer pages or smaller PDFs.")
        }

        // 50 MCQs for both Competitive (+4/-1 = 200M) and Standard (+1 = 50M):
        // 5 parallel 10-MCQ batches + top-up pass up to targetCount (50)
        val plans = listOf(
            McqBatchPlan(1, 10, "Core definitions, fundamental laws, terminology, and direct concept recall."),
            McqBatchPlan(2, 10, "Key formulas, equations, graphs, units/dimensions, reactions, and mechanisms."),
            McqBatchPlan(3, 10, "Quantitative numericals, multi-concept derivations, and real-world applications."),
            McqBatchPlan(4, 10, "Conceptual contrasts, statement comparison, and cause-effect relationships."),
            McqBatchPlan(5, 10, "Exam traps, exceptions, boundary conditions, and assertion-reason style MCQs.")
        )

        val completedCounter = AtomicInteger(0)
        onProgress(
            ChapterTestProgress(
                stage = ChapterTestStage.GENERATING_PAPER,
                currentStep = 0,
                totalSteps = targetCount,
                fraction = 0.48f
            )
        )

        var firstNonRetryableError: Exception? = null
        val semaphore = Semaphore(MAX_CONCURRENT_BATCH_CALLS)
        val batchResults = coroutineScope {
            plans.map { plan ->
                async {
                    semaphore.withPermit {
                        currentCoroutineContext().ensureActive()
                        val prompt = buildSummaryMcqPrompt(
                            chapterTitleHint = chapterTitleHint,
                            subjectHint = subjectHint,
                            classOrExamHint = classOrExamHint,
                            isTopicOnly = isTopicOnly,
                            difficulty = difficulty,
                            scoringMode = scoringMode,
                            questionCount = plan.count,
                            focusHint = plan.focusHint,
                            avoidStems = emptyList(),
                            summaries = summaries,
                            cleanText = cleanText,
                            language = language
                        )
                        try {
                            val raw = streamWithModelPair(
                                primary = if (deepReasoning) deepPaperModel else fastPaperModel,
                                fallback = if (deepReasoning) fastPaperModel else deepPaperModel,
                                primaryTimeoutMs = if (deepReasoning) DEEP_TIMEOUT_MS else FAST_TIMEOUT_MS,
                                fallbackTimeoutMs = DEEP_TIMEOUT_MS,
                                prompt = prompt
                            )
                            val parsed = extractMcqPaperPartial(raw, marksPerQuestion)
                            val done = completedCounter.addAndGet(parsed.questions.size).coerceAtMost(targetCount)
                            onProgress(
                                ChapterTestProgress(
                                    stage = ChapterTestStage.GENERATING_PAPER,
                                    currentStep = done,
                                    totalSteps = targetCount,
                                    fraction = 0.48f + 0.40f * (done.toFloat() / targetCount.toFloat())
                                )
                            )
                            parsed
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (FirebaseAiSupport.isNonRetryableClientOrAuthError(e)) {
                                firstNonRetryableError = firstNonRetryableError ?: e
                            }
                            Log.w(TAG, "Chapter 50-MCQ batch ${plan.batchIndex} failed: ${e.message}", e)
                            null
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }

        firstNonRetryableError?.let { throw it }

        val resolvedTitle = batchResults.firstNotNullOfOrNull { it.title.takeIf { t -> t.isNotBlank() } }
            ?: summaries.firstOrNull()?.chapterTitle?.takeIf { it.isNotBlank() }
            ?: chapterTitleHint.trim().ifBlank {
                listOf(subjectHint.trim(), classOrExamHint.trim()).filter { it.isNotBlank() }.joinToString(" • ")
                    .ifBlank { "Chapter 50-MCQ Test" }
            }

        val resolvedSubject = batchResults.firstNotNullOfOrNull { it.subject.takeIf { s -> s.isNotBlank() } }
            ?: summaries.firstOrNull()?.subject?.takeIf { it.isNotBlank() }
            ?: subjectHint.trim().ifBlank { "General" }

        val combined = LinkedHashMap<String, ChapterTestQuestion>()
        batchResults.flatMap { it.questions }.forEach { q ->
            val key = normalizePromptKey(q.prompt)
            if (key.isNotEmpty() && !combined.containsKey(key)) {
                combined[key] = q
            }
        }

        // Top-up pass until all 50 unique MCQs are collected (never abort on first transient failure)
        var topUpAttempt = 0
        var lastTopUpError: Exception? = null
        while (combined.size < targetCount && topUpAttempt < 8) {
            currentCoroutineContext().ensureActive()
            val remaining = ChapterTestGenerationUtils.nextTopUpRequestCount(
                currentUniqueCount = combined.size,
                targetCount = targetCount,
                maxPerCall = 10
            )
            if (remaining <= 0) break
            topUpAttempt++
            val useDeepFirst = deepReasoning || (topUpAttempt % 2 == 0)
            val topUpPrompt = buildSummaryMcqPrompt(
                chapterTitleHint = resolvedTitle,
                subjectHint = resolvedSubject,
                classOrExamHint = classOrExamHint,
                isTopicOnly = isTopicOnly,
                difficulty = difficulty,
                scoringMode = scoringMode,
                questionCount = remaining,
                focusHint = "Generate EXACTLY $remaining fresh, non-overlapping chapter MCQs (attempt $topUpAttempt) covering untested subtopics.",
                avoidStems = combined.values.toList().takeLast(20).map { it.prompt.take(90) },
                summaries = summaries,
                cleanText = cleanText,
                language = language
            )
            try {
                val raw = streamWithModelPair(
                    primary = if (useDeepFirst) deepPaperModel else fastPaperModel,
                    fallback = if (useDeepFirst) fastPaperModel else deepPaperModel,
                    primaryTimeoutMs = FAST_TIMEOUT_MS,
                    fallbackTimeoutMs = DEEP_TIMEOUT_MS,
                    prompt = topUpPrompt
                )
                val extra = extractMcqPaperPartial(raw, marksPerQuestion)
                extra.questions.forEach { q ->
                    val key = normalizePromptKey(q.prompt)
                    if (key.isNotEmpty() && !combined.containsKey(key) && combined.size < targetCount) {
                        combined[key] = q
                    }
                }
                val done = combined.size.coerceAtMost(targetCount)
                onProgress(
                    ChapterTestProgress(
                        stage = ChapterTestStage.GENERATING_PAPER,
                        currentStep = done,
                        totalSteps = targetCount,
                        fraction = 0.48f + 0.40f * (done.toFloat() / targetCount.toFloat())
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (FirebaseAiSupport.isNonRetryableClientOrAuthError(e)) throw e
                lastTopUpError = e
                Log.w(TAG, "Chapter 50-MCQ top-up attempt $topUpAttempt failed: ${e.message}", e)
                kotlinx.coroutines.delay(450L * topUpAttempt)
            }
        }

        if (combined.isEmpty() && lastTopUpError != null) {
            throw lastTopUpError
        }

        return finalizeMcqResult(
            questions = combined.values.toList(),
            title = resolvedTitle,
            subject = resolvedSubject,
            scoringMode = scoringMode
        )
    }

    private fun finalizeMcqResult(
        questions: List<ChapterTestQuestion>,
        title: String,
        subject: String,
        scoringMode: ChapterTestScoringMode,
    ): ChapterTestAiResult {
        val finalQuestions = normalizeMcqQuestionMarks(
            questions = questions,
            scoringMode = scoringMode
        )
        val minRequired = ChapterTestGenerationUtils.minimumAcceptableQuestions(scoringMode)
        if (finalQuestions.size < minRequired) {
            throw IllegalStateException(
                "Only ${finalQuestions.size} MCQs could be generated instead of ${scoringMode.questionCount}. Please check the chapter/subject name and tap Retry."
            )
        }
        return ChapterTestAiResult(
            title = title.take(150),
            subject = subject.take(60),
            scoringMode = scoringMode,
            questions = finalQuestions
        )
    }

    private suspend fun researchSyllabusWithGoogleSearch(
        chapterTitleHint: String,
        subjectHint: String,
        classOrExamHint: String,
        shortNote: String,
        language: AppLanguage,
        deepReasoning: Boolean = false,
    ): ChapterBatchSummary {
        val topicDescriptor = ChapterTestGenerationUtils.buildTopicDescriptor(
            chapterTitleHint = chapterTitleHint,
            subjectHint = subjectHint,
            classOrExamHint = classOrExamHint,
            pastedText = shortNote
        )
        val prompt = content {
            text(
                buildString {
                    appendLine("Search the syllabus, NCERT/board curriculum, and exam topics for:")
                    appendLine("Target: $topicDescriptor")
                    if (chapterTitleHint.isNotBlank()) appendLine("Chapter: ${chapterTitleHint.trim()}")
                    if (subjectHint.isNotBlank()) appendLine("Subject: ${subjectHint.trim()}")
                    if (classOrExamHint.isNotBlank()) appendLine("Class / Exam Level: ${classOrExamHint.trim()}")
                    appendLine("Output Language: ${language.promptName}")
                    appendLine()
                    appendLine("Return concise plain text using these exact section headers:")
                    appendLine("CONCEPTS: <12 to 16 core subtopics, laws, reactions, or definitions covered in this chapter>")
                    appendLine("FORMULAS: <10 to 14 key formulas, constants, rules, or factual dates/conditions>")
                    appendLine("PROBLEMS: <8 to 12 high-yield MCQ numerical scenarios, conceptual contrasts, or exam traps>")
                }
            )
        }

        val rawBrief = try {
            streamPlainTextWithPair(
                primary = if (deepReasoning) syllabusSearchDeepModel else syllabusSearchFastModel,
                fallback = if (deepReasoning) syllabusSearchFastModel else syllabusSearchDeepModel,
                timeoutMs = SYLLABUS_SEARCH_TIMEOUT_MS,
                prompt = prompt
            )
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            ""
        } catch (e: Exception) {
            if (FirebaseAiSupport.isNonRetryableClientOrAuthError(e)) throw e
            Log.w(TAG, "Google Search syllabus lookup failed; using built-in syllabus knowledge: ${e.message}")
            ""
        }

        val (concepts, formulas, problems) = ChapterTestGenerationUtils.parseSyllabusResearchText(
            rawText = rawBrief,
            fallbackChapter = chapterTitleHint,
            fallbackSubject = subjectHint
        )
        val label = listOf(classOrExamHint.trim(), subjectHint.trim(), chapterTitleHint.trim())
            .filter { it.isNotBlank() }
            .joinToString(" • ")
            .ifBlank { "Syllabus Research" }

        return ChapterBatchSummary(
            batchLabel = if (rawBrief.isNotBlank()) "Google Search Syllabus ($label)" else "Curriculum Syllabus ($label)",
            chapterTitle = chapterTitleHint.trim().ifBlank { "Chapter MCQ Test" },
            subject = subjectHint.trim().ifBlank { "General" },
            keyConcepts = concepts,
            formulasAndFacts = formulas,
            sampleProblems = problems
        )
    }

    private suspend fun streamPlainTextWithPair(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        timeoutMs: Long,
        prompt: Content,
    ): String {
        return try {
            withTimeout(timeoutMs) {
                FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                    val sb = StringBuilder()
                    primary.generateContentStream(prompt).collect { chunk ->
                        chunk.text?.let { sb.append(it) }
                    }
                    sb.toString().trim()
                }
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            withTimeout(timeoutMs) {
                FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                    val sb = StringBuilder()
                    fallback.generateContentStream(prompt).collect { chunk ->
                        chunk.text?.let { sb.append(it) }
                    }
                    sb.toString().trim()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFallbackError(e)) throw e
            withTimeout(timeoutMs) {
                FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                    val sb = StringBuilder()
                    fallback.generateContentStream(prompt).collect { chunk ->
                        chunk.text?.let { sb.append(it) }
                    }
                    sb.toString().trim()
                }
            }
        }
    }

    suspend fun gradeTestSubmission(
        paper: ChapterTestPaper,
        mcqAnswers: Map<String, Int>,
        textAnswers: Map<String, String>,
        language: AppLanguage,
        deepReasoning: Boolean = false,
        blankAnswerNotice: String,
    ): ChapterGradingAiResult {
        val isMcqOnly = paper.isMcqOnlyPaper()
        val scoringMode = paper.scoringModeEnum()
        val mcqEval = evaluateMcqPaperLocally(
            paper = paper,
            mcqAnswers = mcqAnswers,
            blankAnswerNotice = blankAnswerNotice
        )
        val mcqGrades = mcqEval.grades
        val subjectiveQuestions = paper.questions.filter { !it.isMcq() }
        val correctCount = mcqEval.correctCount
        val wrongCount = mcqEval.wrongCount
        val skippedCount = mcqEval.skippedCount
        val missedPrompts = mcqEval.missedPrompts

        val answeredSubjective = subjectiveQuestions.filter {
            !textAnswers[it.id].isNullOrBlank()
        }
        val blankSubjectiveGrades = subjectiveQuestions
            .filter { textAnswers[it.id].isNullOrBlank() }
            .map { q ->
                ChapterQuestionGrade(
                    questionId = q.id,
                    awardedMarks = 0.0,
                    maxMarks = q.marks,
                    feedback = blankAnswerNotice,
                    missingPoints = q.markingPoints.take(3)
                )
            }

        val evaluatedSubjective = mutableListOf<ChapterQuestionGrade>()
        var overallFeedback = ""

        if (answeredSubjective.isNotEmpty()) {
            val prompt = buildGradingPrompt(
                paperTitle = paper.title,
                language = language,
                questions = answeredSubjective,
                textAnswers = textAnswers
            )
            val rawGradeJson = streamWithModelPair(
                primary = if (deepReasoning) deepGraderFallbackModel else fastGraderModel,
                fallback = if (deepReasoning) fastGraderModel else deepGraderFallbackModel,
                primaryTimeoutMs = FAST_TIMEOUT_MS,
                fallbackTimeoutMs = DEEP_TIMEOUT_MS,
                prompt = prompt
            )
            val parsed = parseGradingResult(rawGradeJson, answeredSubjective)
            evaluatedSubjective.addAll(parsed.first)
            overallFeedback = parsed.second
        }

        val allById = (mcqGrades + blankSubjectiveGrades + evaluatedSubjective)
            .associateBy { it.questionId }
        val orderedGrades = paper.questions.map { q ->
            allById[q.id] ?: ChapterQuestionGrade(
                questionId = q.id,
                awardedMarks = 0.0,
                maxMarks = q.marks,
                feedback = blankAnswerNotice,
                missingPoints = emptyList()
            )
        }

        val maxTotal = paper.totalMarks.takeIf { it > 0 }?.toDouble()
            ?: paper.questions.sumOf { it.marks.coerceAtLeast(1) }.toDouble().coerceAtLeast(1.0)
        val minTotal = if (isMcqOnly && scoringMode == ChapterTestScoringMode.COMPETITIVE) {
            -(paper.questions.size * 1.0)
        } else {
            0.0
        }
        val totalAwarded = orderedGrades.sumOf { it.awardedMarks }
            .coerceIn(minTotal, maxTotal)
        val roundedTotal = (totalAwarded * 2.0).roundToInt() / 2.0

        // Lightweight AI examiner feedback for MCQ-only tests (with safe instant fallback)
        if (overallFeedback.isBlank() && isMcqOnly) {
            overallFeedback = generateFastMcqSummary(
                paperTitle = paper.title,
                scoringMode = scoringMode,
                correctCount = correctCount,
                wrongCount = wrongCount,
                skippedCount = skippedCount,
                netMarks = roundedTotal,
                totalMarks = paper.totalMarks,
                missedPrompts = missedPrompts,
                language = language
            )
        }

        val finalOverallFeedback = overallFeedback.ifBlank {
            buildLocalFallbackSummary(
                correctCount = correctCount,
                wrongCount = wrongCount,
                skippedCount = skippedCount,
                scoringMode = scoringMode,
                netMarks = roundedTotal,
                totalMarks = paper.totalMarks
            )
        }

        return ChapterGradingAiResult(
            grades = orderedGrades,
            totalAwardedMarks = roundedTotal,
            overallFeedback = finalOverallFeedback
        )
    }

    private suspend fun generateFastMcqSummary(
        paperTitle: String,
        scoringMode: ChapterTestScoringMode,
        correctCount: Int,
        wrongCount: Int,
        skippedCount: Int,
        netMarks: Double,
        totalMarks: Int,
        missedPrompts: List<String>,
        language: AppLanguage,
    ): String {
        val fallback = buildLocalFallbackSummary(
            correctCount = correctCount,
            wrongCount = wrongCount,
            skippedCount = skippedCount,
            scoringMode = scoringMode,
            netMarks = netMarks,
            totalMarks = totalMarks
        )
        return try {
            val prompt = content {
                text(
                    buildString {
                        appendLine("Test: $paperTitle | Pattern: ${scoringMode.code}")
                        appendLine("Stats: $correctCount correct, $wrongCount wrong, $skippedCount skipped. Net Score: $netMarks / $totalMarks.")
                        if (missedPrompts.isNotEmpty()) {
                            appendLine("Missed question topics:")
                            missedPrompts.take(8).forEach { appendLine("- $it") }
                        }
                        appendLine("Output Language: ${language.promptName}")
                        appendLine("Return JSON with overallFeedback (2-3 crisp actionable study sentences) and subjectiveGrades=[].")
                    }
                )
            }
            val raw = withTimeout(SUMMARY_TIMEOUT_MS) {
                collectStreamText(fastGraderModel, prompt)
            }
            JSONObject(raw).optString("overallFeedback").trim().ifBlank { fallback }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            fallback
        } catch (_: Exception) {
            fallback
        }
    }

    private fun buildLocalFallbackSummary(
        correctCount: Int,
        wrongCount: Int,
        skippedCount: Int,
        scoringMode: ChapterTestScoringMode,
        netMarks: Double,
        totalMarks: Int,
    ): String {
        val scoreFmt = if (netMarks % 1.0 == 0.0) netMarks.toInt().toString() else String.format("%.1f", netMarks)
        val ruleNote = if (scoringMode == ChapterTestScoringMode.COMPETITIVE) {
            " (+4 / -1 rule applied)."
        } else {
            "."
        }
        return "You scored $scoreFmt / $totalMarks ($correctCount correct, $wrongCount wrong, $skippedCount skipped)$ruleNote " +
            "Review the highlighted concept explanations below or tap Ask AI Tutor on any missed question."
    }

    private suspend fun prepareMediaParts(
        cacheDir: File,
        pdfs: List<AttachedPaperPdf>,
        photos: List<AttachedPaperPhoto>,
        onCompressing: (String) -> Unit,
    ): List<ChapterMediaPart> = withContext(Dispatchers.IO) {
        val parts = mutableListOf<ChapterMediaPart>()
        for (pdf in pdfs) {
            currentCoroutineContext().ensureActive()
            if (pdf.sizeBytes <= OVERSIZED_PDF_THRESHOLD_BYTES) {
                parts.add(ChapterMediaPart.PdfPart(pdf.displayName, pdf.bytes))
            } else {
                onCompressing(pdf.displayName)
                parts.addAll(compressOversizedPdfToJpegs(cacheDir, pdf))
            }
        }
        for (photo in photos) {
            currentCoroutineContext().ensureActive()
            parts.add(ChapterMediaPart.ImagePart(photo.displayName, photo.jpegBytes))
        }
        parts
    }

    private suspend fun compressOversizedPdfToJpegs(
        cacheDir: File,
        pdf: AttachedPaperPdf
    ): List<ChapterMediaPart.ImagePart> {
        val tempFile = File(cacheDir, "gp_chap_${UUID.randomUUID()}.pdf")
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

            val indices = selectRepresentativePages(totalPages, MAX_RENDERED_PAGES_PER_OVERSIZED_PDF)
            val out = mutableListOf<ChapterMediaPart.ImagePart>()

            for (pageIndex in indices) {
                currentCoroutineContext().ensureActive()
                val page = renderer.openPage(pageIndex)
                var bitmap: Bitmap? = null
                try {
                    val targetWidth = (page.width * 1.5f).roundToInt().coerceIn(850, 1240)
                    val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                    val targetHeight = (targetWidth * aspect).roundToInt().coerceIn(400, 1800)
                    bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                    val baos = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 72, baos)
                    out.add(
                        ChapterMediaPart.ImagePart(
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
                throw IllegalStateException("Could not read pages from \"${pdf.displayName}\".")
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
            try {
                renderer?.close()
            } catch (_: Exception) {
            }
            try {
                pfd?.close()
            } catch (_: Exception) {
            }
            try {
                tempFile.delete()
            } catch (_: Exception) {
            }
        }
    }

    private fun selectRepresentativePages(totalPages: Int, maxCount: Int): List<Int> {
        if (totalPages <= maxCount) return (0 until totalPages).toList()
        val chosen = linkedSetOf<Int>()
        chosen.add(0)
        for (i in 1 until maxCount - 1) {
            val idx = ((i.toFloat() / (maxCount - 1).toFloat()) * (totalPages - 1)).roundToInt()
            chosen.add(idx.coerceIn(0, totalPages - 1))
        }
        chosen.add(totalPages - 1)
        return chosen.sorted()
    }

    private fun partitionIntoSafeBatches(parts: List<ChapterMediaPart>): List<List<ChapterMediaPart>> {
        if (parts.isEmpty()) return emptyList()
        val batches = mutableListOf<MutableList<ChapterMediaPart>>()
        var current = mutableListOf<ChapterMediaPart>()
        var currentBytes = 0L
        var currentImages = 0
        var currentPdfs = 0

        for (part in parts) {
            val isImage = part is ChapterMediaPart.ImagePart
            val isPdf = part is ChapterMediaPart.PdfPart
            val exceedsBytes = current.isNotEmpty() && (currentBytes + part.approxBytes > MAX_BATCH_BYTES)
            val exceedsImages = isImage && currentImages >= MAX_IMAGES_PER_BATCH
            val exceedsPdfs = isPdf && currentPdfs >= MAX_PDFS_PER_BATCH

            if (exceedsBytes || exceedsImages || exceedsPdfs) {
                batches.add(current)
                current = mutableListOf()
                currentBytes = 0L
                currentImages = 0
                currentPdfs = 0
            }
            current.add(part)
            currentBytes += part.approxBytes
            if (isImage) currentImages++
            if (isPdf) currentPdfs++
        }
        if (current.isNotEmpty()) batches.add(current)
        return batches
    }

    private fun mcqInstructionBlock(
        chapterTitleHint: String,
        subjectHint: String,
        classOrExamHint: String,
        isTopicOnly: Boolean,
        difficulty: QuizDifficulty,
        scoringMode: ChapterTestScoringMode,
        questionCount: Int,
        language: AppLanguage,
        focusHint: String,
        avoidStems: List<String>,
    ): String = buildString {
        if (chapterTitleHint.isNotBlank()) appendLine("Chapter Name: ${chapterTitleHint.trim()}")
        if (subjectHint.isNotBlank()) appendLine("Subject: ${subjectHint.trim()}")
        if (classOrExamHint.isNotBlank()) appendLine("Class / Board / Exam Level: ${classOrExamHint.trim()}")
        appendLine("Difficulty Target: ${difficulty.code} (${difficulty.promptGuidance})")
        appendLine("Output Language: ${language.promptName}")
        appendLine("Scoring Pattern: ${scoringMode.code}")
        appendLine("REQUIRED QUESTION COUNT: You MUST output ALL $questionCount unique single-choice MCQs (marks=${scoringMode.positiveMarks} each). Do NOT return only 1 question.")
        if (isTopicOnly) {
            appendLine("Mode: NO PDF/textbook was uploaded. Use the syllabus brief above and official ${classOrExamHint.trim().ifBlank { "school & competitive exam" }} curriculum knowledge to craft all $questionCount high-quality chapter MCQs.")
        }
        if (scoringMode == ChapterTestScoringMode.COMPETITIVE) {
            appendLine("Competitive Exam Standard (50 MCQs × 4M = 200 Marks total; +4 right / -1 wrong): include multi-concept application, numericals, or careful conceptual traps.")
        } else {
            appendLine("Standard Chapter Test (50 MCQs × 1M = 50 Marks total; no negative marks): keep questions crisp, clear, and well-distributed across the chapter.")
        }
        if (focusHint.isNotBlank()) appendLine("Batch Focus: $focusHint")
        if (avoidStems.isNotEmpty()) {
            appendLine("Avoid repeating these already-written questions:")
            avoidStems.forEach { appendLine("- $it") }
        }
        appendLine("Every MCQ must have exactly 4 distinct options (no A/B/C/D prefixes), correctOptionIndex 0..3, a 1-sentence hint, a clear conceptual modelAnswer, and 1-3 markingPoints.")
        appendLine("Return strictly valid JSON matching the schema with questions.length == $questionCount.")
    }

    private fun buildSinglePassMcqPrompt(
        chapterTitleHint: String,
        subjectHint: String,
        classOrExamHint: String,
        difficulty: QuizDifficulty,
        scoringMode: ChapterTestScoringMode,
        parts: List<ChapterMediaPart>,
        cleanText: String,
        language: AppLanguage,
        overrideCount: Int? = null,
        avoidStems: List<String> = emptyList(),
    ): Content = content {
        parts.forEach { part ->
            when (part) {
                is ChapterMediaPart.PdfPart -> inlineData(part.bytes, "application/pdf")
                is ChapterMediaPart.ImagePart -> inlineData(part.jpegBytes, "image/jpeg")
            }
        }
        val count = overrideCount ?: scoringMode.questionCount
        text(
            buildString {
                appendLine("Generate $count unique MCQs for a ${scoringMode.totalMarks}-mark MCQ-only test paper grounded in the attached chapter material.")
                if (parts.isNotEmpty()) {
                    appendLine("Attached chapter files (${parts.size}): ${parts.joinToString(", ") { it.displayLabel }.take(350)}")
                }
                if (cleanText.isNotBlank()) {
                    appendLine()
                    appendLine("Chapter Notes / Text:")
                    appendLine(cleanText)
                }
                appendLine()
                append(
                    mcqInstructionBlock(
                        chapterTitleHint = chapterTitleHint,
                        subjectHint = subjectHint,
                        classOrExamHint = classOrExamHint,
                        isTopicOnly = false,
                        difficulty = difficulty,
                        scoringMode = scoringMode,
                        questionCount = count,
                        language = language,
                        focusHint = "Cover the breadth of the entire chapter evenly.",
                        avoidStems = avoidStems
                    )
                )
            }
        )
    }

    private fun buildBatchExtractPrompt(
        chapterTitleHint: String,
        subjectHint: String,
        batchIndex: Int,
        totalBatches: Int,
        parts: List<ChapterMediaPart>,
        language: AppLanguage,
    ): Content = content {
        parts.forEach { part ->
            when (part) {
                is ChapterMediaPart.PdfPart -> inlineData(part.bytes, "application/pdf")
                is ChapterMediaPart.ImagePart -> inlineData(part.jpegBytes, "image/jpeg")
            }
        }
        text(
            buildString {
                if (chapterTitleHint.isNotBlank()) appendLine("Chapter Hint: $chapterTitleHint")
                if (subjectHint.isNotBlank()) appendLine("Subject Hint: $subjectHint")
                appendLine("Extracting Chapter Batch $batchIndex of $totalBatches (${parts.joinToString(", ") { it.displayLabel }.take(280)}).")
                appendLine("Extract all key concepts, definitions, formulas/facts, reactions/dates, and potential MCQ problems from THIS batch in ${language.promptName}.")
            }
        )
    }

    private fun buildSummaryMcqPrompt(
        chapterTitleHint: String,
        subjectHint: String,
        classOrExamHint: String,
        isTopicOnly: Boolean,
        difficulty: QuizDifficulty,
        scoringMode: ChapterTestScoringMode,
        questionCount: Int,
        focusHint: String,
        avoidStems: List<String>,
        summaries: List<ChapterBatchSummary>,
        cleanText: String,
        language: AppLanguage,
    ): Content = content {
        text(
            buildString {
                if (isTopicOnly) {
                    appendLine("Create ALL $questionCount unique MCQs for the target chapter, subject, and class/exam below using the syllabus brief and curriculum knowledge:")
                } else {
                    appendLine("Create ALL $questionCount unique MCQs strictly grounded in the chapter material below:")
                }
                appendLine()
                summaries.forEach { s ->
                    appendLine("=== ${s.batchLabel}: ${s.chapterTitle} (${s.subject}) ===")
                    if (s.keyConcepts.isNotEmpty()) appendLine("Concepts: ${s.keyConcepts.joinToString("; ")}")
                    if (s.formulasAndFacts.isNotEmpty()) appendLine("Formulas/Facts: ${s.formulasAndFacts.joinToString("; ")}")
                    if (s.sampleProblems.isNotEmpty()) appendLine("Key Scenarios: ${s.sampleProblems.joinToString("; ")}")
                    appendLine()
                }
                if (cleanText.isNotBlank()) {
                    appendLine("Additional Chapter Note / Prompt:")
                    appendLine(cleanText)
                    appendLine()
                }
                append(
                    mcqInstructionBlock(
                        chapterTitleHint = chapterTitleHint,
                        subjectHint = subjectHint,
                        classOrExamHint = classOrExamHint,
                        isTopicOnly = isTopicOnly,
                        difficulty = difficulty,
                        scoringMode = scoringMode,
                        questionCount = questionCount,
                        language = language,
                        focusHint = focusHint,
                        avoidStems = avoidStems
                    )
                )
            }
        )
    }

    private fun buildGradingPrompt(
        paperTitle: String,
        language: AppLanguage,
        questions: List<ChapterTestQuestion>,
        textAnswers: Map<String, String>,
    ): Content = content {
        text(
            buildString {
                appendLine("Test Paper: $paperTitle")
                appendLine("Output Language: ${language.promptName}")
                appendLine("Evaluate each student answer below against its maxMarks, modelAnswer, and markingPoints.")
                appendLine("Award marks from 0.0 to maxMarks in 0.5 increments. Return JSON matching the schema.")
                appendLine()
                questions.forEach { q ->
                    appendLine("--- Question ID: ${q.id} | Max Marks: ${q.marks} ---")
                    appendLine("Question: ${q.prompt}")
                    appendLine("Model Answer: ${q.modelAnswer}")
                    if (q.markingPoints.isNotEmpty()) {
                        appendLine("Rubric Points: ${q.markingPoints.joinToString(" | ")}")
                    }
                    appendLine("Student Answer: ${textAnswers[q.id]?.trim().orEmpty()}")
                    appendLine()
                }
            }
        )
    }

    private suspend fun streamWithModelPair(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        primaryTimeoutMs: Long,
        fallbackTimeoutMs: Long,
        prompt: Content
    ): String {
        return try {
            withTimeout(primaryTimeoutMs) {
                collectStreamText(primary, prompt)
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            if (e is TimeoutCancellationException) {
                Log.w(TAG, "Primary model timed out after ${primaryTimeoutMs}ms; falling back")
                withTimeout(fallbackTimeoutMs) {
                    collectStreamText(fallback, prompt)
                }
            } else {
                throw e
            }
        } catch (e: Exception) {
            if (isTransientFallbackError(e)) {
                Log.w(TAG, "Primary model transient error (${e.javaClass.simpleName}); falling back", e)
                withTimeout(fallbackTimeoutMs) {
                    collectStreamText(fallback, prompt)
                }
            } else {
                throw e
            }
        }
    }

    private suspend fun collectStreamText(
        model: GenerativeModel,
        prompt: Content
    ): String {
        val sb = StringBuilder()
        var streamError: Exception? = null
        try {
            FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                sb.setLength(0)
                model.generateContentStream(prompt).collect { chunk ->
                    chunk.text?.let { sb.append(it) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (FirebaseAiSupport.isNonRetryableClientOrAuthError(e)) throw e
            streamError = e
            Log.w(TAG, "Stream interrupted with ${sb.length} chars captured: ${e.message}")
        }
        val captured = cleanJsonPayload(sb.toString())
        if (captured.contains("\"questions\"") || (captured.startsWith("{") && captured.endsWith("}"))) {
            return captured
        }
        // Fallback to non-streaming call on the same model if stream yielded empty/incomplete payload
        val direct = runCatching {
            FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                cleanJsonPayload(model.generateContent(prompt).text.orEmpty())
            }
        }.onFailure { err ->
            if (err is CancellationException) throw err
            if (FirebaseAiSupport.isNonRetryableClientOrAuthError(err)) throw err
        }.getOrNull().orEmpty()
        if (direct.isNotEmpty()) {
            return direct
        }
        if (captured.isNotEmpty()) {
            return captured
        }
        if (streamError != null) {
            throw streamError
        }
        throw IllegalStateException("AI returned an empty response. Please retry.")
    }

    private fun cleanJsonPayload(raw: String): String {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        return if (firstBrace >= 0 && lastBrace > firstBrace) {
            trimmed.substring(firstBrace, lastBrace + 1)
        } else {
            trimmed
        }
    }

    private fun isTransientFallbackError(e: Exception): Boolean =
        FirebaseAiSupport.isTransientAiFailure(e)

    private fun parseBatchSummary(batchNum: Int, rawJson: String): ChapterBatchSummary {
        val obj = JSONObject(rawJson)
        val concepts = buildList {
            val arr = obj.optJSONArray("keyConcepts")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
        }
        val facts = buildList {
            val arr = obj.optJSONArray("formulasAndFacts")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
        }
        val problems = buildList {
            val arr = obj.optJSONArray("sampleProblems")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
        }
        return ChapterBatchSummary(
            batchLabel = "Part $batchNum",
            chapterTitle = obj.optString("chapterTitle").trim().ifBlank { "Chapter Part $batchNum" },
            subject = obj.optString("subject").trim().ifBlank { "General" },
            keyConcepts = concepts,
            formulasAndFacts = facts,
            sampleProblems = problems
        )
    }

    private fun parseAndNormalizeMcqPaper(
        rawJson: String,
        chapterTitleHint: String,
        subjectHint: String,
        scoringMode: ChapterTestScoringMode,
    ): ChapterTestAiResult {
        val partial = extractMcqPaperPartial(rawJson, scoringMode.positiveMarks)
        val normalized = normalizeMcqQuestionMarks(partial.questions, scoringMode)
        if (normalized.isEmpty()) {
            throw IllegalStateException("Could not generate MCQs from the uploaded chapter. Please try again.")
        }
        return ChapterTestAiResult(
            title = partial.title
                .ifBlank { chapterTitleHint.trim() }
                .ifBlank { "Chapter 50-MCQ Test" }
                .take(150),
            subject = partial.subject
                .ifBlank { subjectHint.trim() }
                .ifBlank { "General" }
                .take(60),
            scoringMode = scoringMode,
            questions = normalized
        )
    }

    private fun extractMcqPaperPartial(
        rawJson: String,
        defaultMarks: Int,
    ): ChapterTestAiResult {
        val questions = mutableListOf<ChapterTestQuestion>()
        var title = ""
        var subject = ""

        try {
            val obj = JSONObject(rawJson)
            title = obj.optString("title").trim()
            subject = obj.optString("subject").trim()
            val arr = obj.optJSONArray("questions")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    parseMcqItem(item, i, defaultMarks)?.let { questions.add(it) }
                }
            }
        } catch (_: Exception) {
            val recovered = recoverObjectsFromTruncatedArray(rawJson, "questions")
            recovered.forEachIndexed { idx, item ->
                parseMcqItem(item, idx, defaultMarks)?.let { questions.add(it) }
            }
        }

        return ChapterTestAiResult(
            title = title,
            subject = subject,
            scoringMode = ChapterTestScoringMode.COMPETITIVE,
            questions = questions
        )
    }

    private fun parseMcqItem(
        item: JSONObject,
        index: Int,
        defaultMarks: Int,
    ): ChapterTestQuestion? {
        val prompt = item.optString("prompt").trim()
        if (prompt.isEmpty()) return null
        val opts = buildList {
            val optArr = item.optJSONArray("options")
            if (optArr != null) {
                for (j in 0 until optArr.length()) {
                    val opt = optArr.optString(j).trim()
                        .replace(Regex("^[A-Da-d][).:]\\s*"), "")
                    if (opt.isNotEmpty()) add(opt)
                }
            }
        }.take(4)
        if (opts.size < 2) return null

        val rubric = buildList {
            val rArr = item.optJSONArray("markingPoints")
            if (rArr != null) {
                for (k in 0 until rArr.length()) {
                    val pt = rArr.optString(k).trim()
                    if (pt.isNotEmpty()) add(pt)
                }
            }
        }.take(4)

        return ChapterTestQuestion(
            id = item.optString("id").trim().ifBlank { "q_${index + 1}" },
            section = ChapterTestSection.A.code,
            questionType = ChapterQuestionType.MCQ.code,
            marks = defaultMarks,
            prompt = prompt,
            options = opts,
            correctOptionIndex = item.optInt("correctOptionIndex", 0)
                .coerceIn(0, (opts.size - 1).coerceAtLeast(0)),
            hint = item.optString("hint").trim(),
            modelAnswer = item.optString("modelAnswer").trim()
                .ifBlank { "Refer to the core chapter concept behind Option ${'A' + item.optInt("correctOptionIndex", 0).coerceIn(0, opts.size - 1)}." },
            markingPoints = rubric
        )
    }

    private fun normalizeMcqQuestionMarks(
        questions: List<ChapterTestQuestion>,
        scoringMode: ChapterTestScoringMode,
    ): List<ChapterTestQuestion> {
        val deduped = questions.distinctBy { normalizePromptKey(it.prompt) }
        val targetCount = scoringMode.questionCount
        val selected = deduped.take(targetCount)
        if (selected.isEmpty()) return emptyList()

        val baseMarks = scoringMode.positiveMarks
        return selected.mapIndexed { idx, q ->
            q.copy(
                id = "q_${idx + 1}",
                section = ChapterTestSection.A.code,
                questionType = ChapterQuestionType.MCQ.code,
                marks = baseMarks
            )
        }
    }

    private fun recoverObjectsFromTruncatedArray(raw: String, arrayKey: String): List<JSONObject> {
        val keyIdx = raw.indexOf("\"$arrayKey\"")
        if (keyIdx < 0) return emptyList()
        val arrStart = raw.indexOf('[', keyIdx)
        if (arrStart < 0) return emptyList()

        val objects = mutableListOf<JSONObject>()
        var depth = 0
        var inString = false
        var escape = false
        var objStart = -1

        for (i in arrStart + 1 until raw.length) {
            val c = raw[i]
            if (escape) {
                escape = false
                continue
            }
            if (c == '\\' && inString) {
                escape = true
                continue
            }
            if (c == '"') {
                inString = !inString
                continue
            }
            if (inString) continue
            when (c) {
                '{' -> {
                    if (depth == 0) objStart = i
                    depth++
                }
                '}' -> {
                    depth--
                    if (depth == 0 && objStart >= 0) {
                        val slice = raw.substring(objStart, i + 1)
                        try {
                            objects.add(JSONObject(slice))
                        } catch (_: Exception) {
                        }
                        objStart = -1
                    }
                }
                ']' -> if (depth == 0) break
            }
        }
        return objects
    }

    private fun normalizePromptKey(prompt: String): String =
        prompt.lowercase().replace(Regex("[^a-z0-9\\u0900-\\u097f]"), "").take(110)

    private fun parseGradingResult(
        rawJson: String,
        questions: List<ChapterTestQuestion>,
    ): Pair<List<ChapterQuestionGrade>, String> {
        val obj = JSONObject(rawJson)
        val overallFeedback = obj.optString("overallFeedback").trim()
        val arr = obj.optJSONArray("subjectiveGrades")
        val questionById = questions.associateBy { it.id }
        val parsed = mutableListOf<ChapterQuestionGrade>()

        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val qId = item.optString("questionId").trim()
                val targetQ = questionById[qId] ?: continue
                val rawMarks = item.optDouble("awardedMarks", 0.0)
                val clamped = rawMarks.coerceIn(0.0, targetQ.marks.toDouble())
                val roundedHalf = (clamped * 2.0).roundToInt() / 2.0

                val missing = buildList {
                    val mArr = item.optJSONArray("missingPoints")
                    if (mArr != null) {
                        for (j in 0 until mArr.length()) {
                            val pt = mArr.optString(j).trim()
                            if (pt.isNotEmpty()) add(pt)
                        }
                    }
                }.take(6)

                parsed.add(
                    ChapterQuestionGrade(
                        questionId = qId,
                        awardedMarks = roundedHalf,
                        maxMarks = targetQ.marks,
                        feedback = item.optString("feedback").trim()
                            .ifBlank { "Evaluated against chapter rubric." },
                        missingPoints = missing
                    )
                )
            }
        }
        return parsed to overallFeedback
    }
}

internal data class McqLocalEvaluation(
    val grades: List<ChapterQuestionGrade>,
    val correctCount: Int,
    val wrongCount: Int,
    val skippedCount: Int,
    val missedPrompts: List<String>,
    val netMcqMarks: Double,
)

internal fun evaluateMcqPaperLocally(
    paper: ChapterTestPaper,
    mcqAnswers: Map<String, Int>,
    blankAnswerNotice: String,
): McqLocalEvaluation {
    val isMcqOnly = paper.isMcqOnlyPaper()
    val scoringMode = paper.scoringModeEnum()
    val mcqGrades = mutableListOf<ChapterQuestionGrade>()
    var correctCount = 0
    var wrongCount = 0
    var skippedCount = 0
    val missedPrompts = mutableListOf<String>()

    for (q in paper.questions) {
        if (!q.isMcq()) continue
        val chosen = mcqAnswers[q.id]
        val positiveMarks = q.marks.coerceAtLeast(1).toDouble()
        val penalty = if (isMcqOnly && scoringMode == ChapterTestScoringMode.COMPETITIVE) 1.0 else 0.0

        val isCorrect = chosen != null && chosen == q.correctOptionIndex
        val awarded = when {
            chosen == null -> {
                skippedCount++
                0.0
            }
            isCorrect -> {
                correctCount++
                positiveMarks
            }
            else -> {
                wrongCount++
                missedPrompts.add(q.prompt.take(120))
                -penalty
            }
        }
        val feedback = when {
            chosen == null -> blankAnswerNotice
            isCorrect -> q.modelAnswer.ifBlank { "Correct!" }
            else -> q.modelAnswer.ifBlank { "Review the concept and correct option below." }
        }
        mcqGrades.add(
            ChapterQuestionGrade(
                questionId = q.id,
                awardedMarks = awarded,
                maxMarks = q.marks.coerceAtLeast(1),
                feedback = feedback,
                missingPoints = emptyList()
            )
        )
    }
    return McqLocalEvaluation(
        grades = mcqGrades,
        correctCount = correctCount,
        wrongCount = wrongCount,
        skippedCount = skippedCount,
        missedPrompts = missedPrompts,
        netMcqMarks = mcqGrades.sumOf { it.awardedMarks }
    )
}
