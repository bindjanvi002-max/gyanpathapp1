package com.example.data

import android.util.Log
import com.example.model.AppLanguage
import com.example.model.DifficultyLevel
import com.example.model.ExamMockQuestion
import com.example.model.GeneratedMcqResult
import com.example.model.GeneratedMockResult
import com.example.model.GeneratedPyqResult
import com.example.model.McqQuestion
import com.example.model.PyqPracticeQuestion
import com.example.model.QuizDifficulty
import com.example.model.QuizSource
import com.example.model.StudyItem
import com.example.model.StudyStep
import com.example.ai.Content
import com.example.ai.DirectGemini
import com.example.ai.GenerateContentResponse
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
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

private const val TAG = "GeminiQuizEngine"
private const val FAST_MODEL = "gemini-3.5-flash-lite"
private const val DEEP_MODEL = "gemini-4-hydrogen"

private const val RESEARCH_FAST_TIMEOUT_MS = 28_000L
private const val RESEARCH_DEEP_TIMEOUT_MS = 40_000L
private const val MCQ_BATCH_FAST_TIMEOUT_MS = 35_000L
private const val MCQ_BATCH_DEEP_TIMEOUT_MS = 48_000L

private const val SAFE_MCQ_BATCH_SIZE = 9
private const val SAFE_DEEP_MCQ_BATCH_SIZE = 6
private const val SAFE_MOCK_BATCH_SIZE = 8
private const val SAFE_DEEP_MOCK_BATCH_SIZE = 5
private const val MAX_CUSTOM_MCQS = 50
private const val MAX_CONCURRENT_BATCH_CALLS = 2

private val QUIZ_TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val QUIZ_NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val QUIZ_TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val QUIZ_ANGLES = listOf(
    "core definitions, factual accuracy, and foundational principles",
    "conceptual application, formulas, cause-effect, and calculations",
    "comparisons, exceptions, real-world scenarios, and statement checks",
    "tricky edge cases, common student misconceptions, and exam-level traps",
    "multi-concept synthesis, assertion-reason, and analytical problems"
)

private data class WebResearchBundle(
    val brief: String = "",
    val sources: List<QuizSource> = emptyList(),
    val searchQueries: List<String> = emptyList()
)

class GeminiQuizEngine(
    private val systemPrompt: Content,
    private val competitiveSystemPrompt: Content
) {

    // --- Step 1 Models: Google Search Grounded Research (NO responseSchema allowed alongside Tool.googleSearch()) ---
    private val searchSystemPrompt = content {
        text(
            "You are GyanPath Research Assistant. Use Google Search to verify accurate, up-to-date facts, " +
                "definitions, syllabus concepts, formulas, dates, and common exam misconceptions for the student's topic. " +
                "Output concise, fact-dense study bullet points using plain readable notation without LaTeX backslashes."
        )
    }

    private fun researchConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val fastSearchModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = researchConfig(ThinkingLevel.MINIMAL),
            tools = listOf(Tool.googleSearch()),
            systemInstruction = searchSystemPrompt
        )
    }

    private val deepSearchModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = researchConfig(ThinkingLevel.LOW),
            tools = listOf(Tool.googleSearch()),
            systemInstruction = searchSystemPrompt
        )
    }

    // --- Step 2A Models: Standard & Topic MCQ Schema ---
    private val mcqSchema = Schema.obj(
        properties = mapOf(
            "mcqs" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "question" to Schema.string(),
                        "options" to Schema.array(
                            items = Schema.string(),
                            description = "Exactly 4 plausible answer choices without A/B/C/D prefixes."
                        ),
                        "correctIndex" to Schema.integer(description = "Zero-based index (0-3)."),
                        "explanation" to Schema.string(description = "Concise 1-2 sentence explanation.")
                    )
                )
            )
        )
    )

    private fun mcqConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = mcqSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val fastMcqModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = mcqConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private val standardMcqModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = mcqConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val deepMcqModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = mcqConfig(ThinkingLevel.MEDIUM),
            systemInstruction = systemPrompt
        )
    }

    // --- Step 2B Models: Competitive Timed Mock Schema ---
    private val examMockSchema = Schema.obj(
        properties = mapOf(
            "questions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "question" to Schema.string(),
                        "options" to Schema.array(
                            items = Schema.string(),
                            description = "Exactly 4 plausible options without A/B/C/D prefixes."
                        ),
                        "correctIndex" to Schema.integer(description = "Zero-based index (0-3)."),
                        "explanation" to Schema.string(),
                        "shortcutTip" to Schema.string(),
                        "eliminationTip" to Schema.string()
                    )
                )
            )
        )
    )

    private fun examMockConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = examMockSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val fastExamMockModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = examMockConfig(ThinkingLevel.MINIMAL),
            systemInstruction = competitiveSystemPrompt
        )
    }

    private val standardExamMockModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = examMockConfig(ThinkingLevel.LOW),
            systemInstruction = competitiveSystemPrompt
        )
    }

    private val deepExamMockModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = examMockConfig(ThinkingLevel.MEDIUM),
            systemInstruction = competitiveSystemPrompt
        )
    }

    // --- Step 2C Models: Interactive PYQ-Style Practice MCQs (5 to 50) ---
    private val pyqMcqSchema = Schema.obj(
        properties = mapOf(
            "questions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "yearTag" to Schema.string(description = "Pattern/year badge e.g. 'JEE Main Pattern • High-Yield'."),
                        "difficulty" to Schema.enumeration(values = listOf("EASY", "MEDIUM", "HARD")),
                        "question" to Schema.string(description = "Clear PYQ-style question stem."),
                        "options" to Schema.array(
                            items = Schema.string(),
                            description = "Exactly 4 plausible options without A/B/C/D prefixes."
                        ),
                        "correctIndex" to Schema.integer(description = "Zero-based index (0-3)."),
                        "hint" to Schema.string(description = "1-sentence nudge before revealing answer."),
                        "explanation" to Schema.string(description = "Complete concept & step-by-step reasoning in 2-4 crisp sentences."),
                        "shortcutMethod" to Schema.string(description = "Fast exam shortcut or formula trick."),
                        "commonTrap" to Schema.string(description = "Common mistake students make here."),
                        "verificationNote" to Schema.string(description = "1-sentence cross-check of answer/units.")
                    ),
                    optionalProperties = listOf("verificationNote")
                )
            )
        )
    )

    private fun pyqMcqConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = pyqMcqSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val fastPyqMcqModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = pyqMcqConfig(ThinkingLevel.MINIMAL),
            systemInstruction = competitiveSystemPrompt
        )
    }

    private val standardPyqMcqModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = pyqMcqConfig(ThinkingLevel.LOW),
            systemInstruction = competitiveSystemPrompt
        )
    }

    private val deepPyqMcqModel by lazy {
        DirectGemini.generativeModel(
            modelName = DEEP_MODEL,
            generationConfig = pyqMcqConfig(ThinkingLevel.MEDIUM),
            systemInstruction = competitiveSystemPrompt
        )
    }

    suspend fun generateSolutionMcqs(
        item: StudyItem,
        language: AppLanguage,
        count: Int,
        difficulty: QuizDifficulty,
        useWebSearch: Boolean,
        deepReasoning: Boolean,
        onStage: ((String) -> Unit)? = null,
        onProgress: ((generated: Int, total: Int) -> Unit)? = null
    ): GeneratedMcqResult {
        val targetCount = count.coerceIn(1, MAX_CUSTOM_MCQS)
        val research = if (useWebSearch) {
            onStage?.invoke("SEARCHING")
            researchTopicWithGoogleSearch(
                topicQuery = "${item.subject}: ${item.keyConcept.ifBlank { item.questionText.take(180) }}",
                contextNote = "Homework question: ${item.questionText.take(260)} | Answer: ${item.finalAnswer.take(120)}",
                difficulty = difficulty,
                deepReasoning = deepReasoning
            )
        } else {
            WebResearchBundle()
        }

        onStage?.invoke("GENERATING")
        val contextBlock = buildString {
            appendLine("Question: ${item.questionText}")
            appendLine("Subject: ${item.subject}")
            appendLine("Final Answer: ${item.finalAnswer}")
            if (item.keyConcept.isNotBlank()) appendLine("Key Concept: ${item.keyConcept}")
            if (!item.examTrack.isNullOrBlank()) appendLine("Target Exam: ${item.examTrack}")
            if (research.brief.isNotBlank()) {
                appendLine()
                appendLine("Verified Web Research Facts:")
                appendLine(research.brief.take(3600))
            }
        }

        val mcqs = generateMcqsOrchestrated(
            subjectOrTopic = "${item.subject} — ${item.questionText.take(120)}",
            contextBlock = contextBlock,
            language = language,
            targetCount = targetCount,
            difficulty = difficulty,
            deepReasoning = deepReasoning,
            onProgress = onProgress
        )

        return GeneratedMcqResult(
            mcqs = mcqs,
            sources = research.sources,
            searchQueries = research.searchQueries
        )
    }

    suspend fun generateTopicQuiz(
        topic: String,
        subjectHint: String?,
        difficulty: QuizDifficulty,
        count: Int,
        language: AppLanguage,
        useWebSearch: Boolean,
        deepReasoning: Boolean,
        onStage: ((String) -> Unit)? = null,
        onProgress: ((generated: Int, total: Int) -> Unit)? = null
    ): GeneratedMcqResult {
        val cleanTopic = topic.trim()
        val targetCount = count.coerceIn(1, MAX_CUSTOM_MCQS)
        val research = if (useWebSearch) {
            onStage?.invoke("SEARCHING")
            researchTopicWithGoogleSearch(
                topicQuery = if (!subjectHint.isNullOrBlank() && subjectHint != "Auto") {
                    "$subjectHint — $cleanTopic"
                } else {
                    cleanTopic
                },
                contextNote = "Comprehensive chapter/topic quiz for students at ${difficulty.code} difficulty.",
                difficulty = difficulty,
                deepReasoning = deepReasoning
            )
        } else {
            WebResearchBundle()
        }

        onStage?.invoke("GENERATING")
        val contextBlock = buildString {
            appendLine("Topic / Chapter: $cleanTopic")
            if (!subjectHint.isNullOrBlank() && subjectHint != "Auto") {
                appendLine("Subject Area: $subjectHint")
            }
            if (research.brief.isNotBlank()) {
                appendLine()
                appendLine("Verified Web Research Facts & Latest Syllabus Notes:")
                appendLine(research.brief.take(4000))
            }
        }

        val mcqs = generateMcqsOrchestrated(
            subjectOrTopic = cleanTopic,
            contextBlock = contextBlock,
            language = language,
            targetCount = targetCount,
            difficulty = difficulty,
            deepReasoning = deepReasoning,
            onProgress = onProgress
        )

        return GeneratedMcqResult(
            mcqs = mcqs,
            sources = research.sources,
            searchQueries = research.searchQueries
        )
    }

    suspend fun generateExamMockQuiz(
        examName: String,
        examDescription: String,
        topic: String,
        questionCount: Int,
        difficulty: QuizDifficulty,
        useWebSearch: Boolean,
        language: AppLanguage,
        deepReasoning: Boolean,
        onStage: ((String) -> Unit)? = null,
        onProgress: ((generated: Int, total: Int) -> Unit)? = null
    ): GeneratedMockResult {
        val cleanTopic = topic.trim()
        val targetCount = questionCount.coerceIn(5, MAX_CUSTOM_MCQS)
        val research = if (useWebSearch) {
            onStage?.invoke("SEARCHING")
            researchTopicWithGoogleSearch(
                topicQuery = "$examName $cleanTopic",
                contextNote = "Competitive exam mock test: $examDescription at ${difficulty.code} difficulty.",
                difficulty = difficulty,
                deepReasoning = deepReasoning
            )
        } else {
            WebResearchBundle()
        }

        onStage?.invoke("GENERATING")
        onProgress?.invoke(0, targetCount)

        val collected = mutableListOf<ExamMockQuestion>()
        val seenQuestions = mutableSetOf<String>()
        val firstError = AtomicReference<Throwable?>(null)
        val progressCounter = AtomicInteger(0)
        val semaphore = Semaphore(MAX_CONCURRENT_BATCH_CALLS)

        val batchMax = if (deepReasoning) SAFE_DEEP_MOCK_BATCH_SIZE else SAFE_MOCK_BATCH_SIZE
        val batchSizes = splitIntoBalancedBatchCounts(targetCount, batchMax)
        val primary = if (deepReasoning) deepExamMockModel else standardExamMockModel
        val fallback = if (deepReasoning) standardExamMockModel else fastExamMockModel
        val primaryTimeout = if (deepReasoning) MCQ_BATCH_DEEP_TIMEOUT_MS else MCQ_BATCH_FAST_TIMEOUT_MS

        val batchResults = coroutineScope {
            batchSizes.mapIndexed { idx, batchSize ->
                async {
                    semaphore.withPermit {
                        val angle = QUIZ_ANGLES[idx % QUIZ_ANGLES.size]
                        val prompt = buildString {
                            appendLine("Create exactly $batchSize unique timed mock MCQ questions for $examDescription.")
                            appendLine("Topic / Syllabus focus: $cleanTopic")
                            appendLine("Target Difficulty: ${difficulty.code} (${difficulty.promptGuidance}).")
                            appendLine("Calibrate difficulty and distractors to real $examName standards.")
                            appendLine("Double-check every numerical calculation, sign, unit, and verify that ONLY ONE option matches correctIndex.")
                            if (research.brief.isNotBlank()) {
                                appendLine()
                                appendLine("Verified Web Research Context:")
                                appendLine(research.brief.take(3600))
                            }
                            if (batchSizes.size > 1) {
                                appendLine("Batch ${idx + 1}/${batchSizes.size} focus angle: $angle (avoid duplicating stems).")
                            }
                            appendLine("Provide 4 plausible options per question without A/B/C/D prefixes, explanation, shortcutTip, and eliminationTip.")
                            appendLine("Write strictly in ${language.promptName} using plain readable symbols.")
                        }

                        try {
                            val parsed = runBatchWithRecovery(
                                primary = primary,
                                fallback = fallback,
                                rescue = fastExamMockModel,
                                primaryTimeoutMs = primaryTimeout,
                                fallbackTimeoutMs = MCQ_BATCH_DEEP_TIMEOUT_MS,
                                prompt = prompt,
                                parser = ::parseMockBatchResilient
                            )
                            val done = progressCounter.addAndGet(parsed.size).coerceAtMost(targetCount)
                            onProgress?.invoke(done, targetCount)
                            parsed
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "Mock batch ${idx + 1} failed: ${e.message}")
                            firstError.compareAndSet(null, e)
                            emptyList()
                        }
                    }
                }
            }.awaitAll()
        }

        batchResults.flatten().forEach { q ->
            if (collected.size < targetCount) {
                val normalized = normalizeStem(q.question)
                if (seenQuestions.add(normalized)) {
                    collected.add(q)
                }
            }
        }

        // Up to 2 sequential top-ups if bounded batches fell short
        var topUpAttempt = 0
        while (collected.size < targetCount && topUpAttempt < 2) {
            currentCoroutineContext().ensureActive()
            topUpAttempt++
            val remaining = (targetCount - collected.size).coerceAtMost(batchMax)
            val priorStems = collected.takeLast(25).mapIndexed { idx, q -> "${idx + 1}. ${q.question.take(90)}" }
            val topUpPrompt = buildString {
                appendLine("Create $remaining unique $examName mock MCQ questions on $cleanTopic.")
                appendLine("Target Difficulty: ${difficulty.code} (${difficulty.promptGuidance}).")
                if (research.brief.isNotBlank()) {
                    appendLine("Reference context: ${research.brief.take(2000)}")
                }
                if (priorStems.isNotEmpty()) {
                    appendLine("Do NOT repeat:")
                    priorStems.forEach { appendLine(it) }
                }
                appendLine("Provide 4 options without A/B/C/D prefixes, explanation, shortcutTip, eliminationTip in ${language.promptName}.")
            }
            try {
                val parsed = runBatchWithRecovery(
                    primary = primary,
                    fallback = fallback,
                    rescue = fastExamMockModel,
                    primaryTimeoutMs = primaryTimeout,
                    fallbackTimeoutMs = MCQ_BATCH_DEEP_TIMEOUT_MS,
                    prompt = topUpPrompt,
                    parser = ::parseMockBatchResilient
                )
                parsed.forEach { q ->
                    if (collected.size < targetCount && seenQuestions.add(normalizeStem(q.question))) {
                        collected.add(q)
                    }
                }
                onProgress?.invoke(collected.size.coerceAtMost(targetCount), targetCount)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                firstError.compareAndSet(null, e)
                Log.w(TAG, "Mock top-up attempt $topUpAttempt failed: ${e.message}")
                break
            }
        }

        if (collected.isEmpty()) {
            throw (firstError.get() ?: IllegalStateException("Could not generate mock questions. Please check your connection and retry."))
        }

        return GeneratedMockResult(
            questions = collected.take(targetCount),
            sources = research.sources,
            searchQueries = research.searchQueries
        )
    }

    suspend fun generatePyqMcqPractice(
        examName: String,
        examDescription: String,
        topic: String,
        questionCount: Int,
        difficultyFilter: String,
        useWebSearch: Boolean,
        language: AppLanguage,
        deepReasoning: Boolean,
        onStage: ((String) -> Unit)? = null,
        onProgress: ((generated: Int, total: Int) -> Unit)? = null
    ): GeneratedPyqResult {
        val cleanTopic = topic.trim()
        val targetCount = questionCount.coerceIn(5, MAX_CUSTOM_MCQS)
        val quizDiff = when (difficultyFilter.trim().lowercase()) {
            "hard" -> QuizDifficulty.HARD
            "moderate", "medium" -> QuizDifficulty.MEDIUM
            "easy" -> QuizDifficulty.EASY
            else -> QuizDifficulty.MIXED
        }

        val research = if (useWebSearch) {
            onStage?.invoke("SEARCHING")
            researchTopicWithGoogleSearch(
                topicQuery = "$examName $cleanTopic previous year exam questions key concepts",
                contextNote = "PYQ-pattern competitive practice for $examDescription ($difficultyFilter difficulty).",
                difficulty = quizDiff,
                deepReasoning = deepReasoning
            )
        } else {
            WebResearchBundle()
        }

        onStage?.invoke("GENERATING")
        onProgress?.invoke(0, targetCount)

        val collected = mutableListOf<PyqPracticeQuestion>()
        val seenStems = mutableSetOf<String>()
        val firstError = AtomicReference<Throwable?>(null)
        val progressCounter = AtomicInteger(0)
        val semaphore = Semaphore(MAX_CONCURRENT_BATCH_CALLS)
        val idPrefix = "pyq_${System.currentTimeMillis()}"

        val batchMax = if (deepReasoning) SAFE_DEEP_MOCK_BATCH_SIZE else SAFE_MOCK_BATCH_SIZE
        val batchSizes = splitIntoBalancedBatchCounts(targetCount, batchMax)
        val primary = if (deepReasoning) deepPyqMcqModel else standardPyqMcqModel
        val fallback = if (deepReasoning) standardPyqMcqModel else fastPyqMcqModel
        val primaryTimeout = if (deepReasoning) MCQ_BATCH_DEEP_TIMEOUT_MS else MCQ_BATCH_FAST_TIMEOUT_MS

        val batchResults = coroutineScope {
            batchSizes.mapIndexed { idx, batchSize ->
                async {
                    semaphore.withPermit {
                        val angle = QUIZ_ANGLES[idx % QUIZ_ANGLES.size]
                        val prompt = buildString {
                            appendLine("Generate exactly $batchSize unique authentic Previous-Year-Question (PYQ) style MCQ problems for $examDescription.")
                            appendLine("Topic: $cleanTopic")
                            appendLine("Difficulty focus: $difficultyFilter (${quizDiff.promptGuidance}).")
                            appendLine("Label yearTag as a realistic exam pattern badge (e.g., '$examName Pattern • High-Yield').")
                            appendLine("Each MCQ MUST have 4 distinct plausible options without A/B/C/D prefixes and unambiguous correctIndex (0-3).")
                            appendLine("Verify every calculation and unit before finalizing correctIndex, and include a clear explanation teaching the underlying concept, hint, shortcutMethod, commonTrap, and verificationNote.")
                            if (research.brief.isNotBlank()) {
                                appendLine()
                                appendLine("Verified Web Search Syllabus & PYQ Context:")
                                appendLine(research.brief.take(3600))
                            }
                            if (batchSizes.size > 1) {
                                appendLine("Batch ${idx + 1}/${batchSizes.size} focus angle: $angle (avoid repeating stems).")
                            }
                            appendLine("Write strictly in ${language.promptName} using plain readable symbols.")
                        }

                        try {
                            val parsed = runBatchWithRecovery(
                                primary = primary,
                                fallback = fallback,
                                rescue = fastPyqMcqModel,
                                primaryTimeoutMs = primaryTimeout,
                                fallbackTimeoutMs = MCQ_BATCH_DEEP_TIMEOUT_MS,
                                prompt = prompt,
                                parser = { raw -> parsePyqMcqBatchResilient(raw, examName, cleanTopic, "${idPrefix}_b$idx") }
                            )
                            val done = progressCounter.addAndGet(parsed.size).coerceAtMost(targetCount)
                            onProgress?.invoke(done, targetCount)
                            parsed
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "PYQ batch ${idx + 1} failed: ${e.message}")
                            firstError.compareAndSet(null, e)
                            emptyList()
                        }
                    }
                }
            }.awaitAll()
        }

        batchResults.flatten().forEach { q ->
            if (collected.size < targetCount && seenStems.add(normalizeStem(q.questionText))) {
                collected.add(q)
            }
        }

        var topUpAttempt = 0
        while (collected.size < targetCount && topUpAttempt < 2) {
            currentCoroutineContext().ensureActive()
            topUpAttempt++
            val remaining = (targetCount - collected.size).coerceAtMost(batchMax)
            val priorStems = collected.takeLast(25).mapIndexed { i, q -> "${i + 1}. ${q.questionText.take(90)}" }
            val topUpPrompt = buildString {
                appendLine("Generate $remaining additional unique $examName PYQ-style MCQs on $cleanTopic ($difficultyFilter).")
                if (research.brief.isNotBlank()) {
                    appendLine("Web reference: ${research.brief.take(1800)}")
                }
                if (priorStems.isNotEmpty()) {
                    appendLine("Do NOT repeat:")
                    priorStems.forEach { appendLine(it) }
                }
                appendLine("Include 4 options without A/B/C/D prefixes, correctIndex, hint, explanation, shortcutMethod, commonTrap, verificationNote in ${language.promptName}.")
            }
            try {
                val parsed = runBatchWithRecovery(
                    primary = primary,
                    fallback = fallback,
                    rescue = fastPyqMcqModel,
                    primaryTimeoutMs = primaryTimeout,
                    fallbackTimeoutMs = MCQ_BATCH_DEEP_TIMEOUT_MS,
                    prompt = topUpPrompt,
                    parser = { raw -> parsePyqMcqBatchResilient(raw, examName, cleanTopic, "${idPrefix}_tu$topUpAttempt") }
                )
                parsed.forEach { q ->
                    if (collected.size < targetCount && seenStems.add(normalizeStem(q.questionText))) {
                        collected.add(q)
                    }
                }
                onProgress?.invoke(collected.size.coerceAtMost(targetCount), targetCount)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                firstError.compareAndSet(null, e)
                Log.w(TAG, "PYQ top-up attempt $topUpAttempt failed: ${e.message}")
                break
            }
        }

        if (collected.isEmpty()) {
            throw (firstError.get() ?: IllegalStateException("Could not generate PYQ MCQs right now. Please try again."))
        }

        return GeneratedPyqResult(
            questions = collected.take(targetCount),
            sources = research.sources,
            searchQueries = research.searchQueries
        )
    }

    private suspend fun researchTopicWithGoogleSearch(
        topicQuery: String,
        contextNote: String,
        difficulty: QuizDifficulty,
        deepReasoning: Boolean
    ): WebResearchBundle {
        val prompt = buildString {
            appendLine("Use Google Search to verify key syllabus facts, accurate formulas, dates, rules, real-world examples, and high-yield exam subtleties for:")
            appendLine("Topic: $topicQuery")
            appendLine("Context: $contextNote")
            appendLine("Difficulty level: ${difficulty.code} (${difficulty.promptGuidance}).")
            appendLine("Summarize authoritative facts concisely in plain bullet points.")
        }

        val primary = if (deepReasoning) deepSearchModel else fastSearchModel
        val fallback = if (deepReasoning) fastSearchModel else deepSearchModel
        val primaryTimeout = if (deepReasoning) RESEARCH_DEEP_TIMEOUT_MS else RESEARCH_FAST_TIMEOUT_MS

        return try {
            val first = collectSearchStream(primary, prompt, primaryTimeout)
            if (first.brief.isNotBlank() || first.sources.isNotEmpty()) {
                first
            } else {
                Log.w(TAG, "Primary web search returned empty brief; trying fallback search model")
                collectSearchStream(fallback, prompt, RESEARCH_DEEP_TIMEOUT_MS)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (primaryErr: Exception) {
            if (isNonRetryableAuthFailure(primaryErr)) throw primaryErr
            Log.w(TAG, "Primary web search failed (${primaryErr.message}); trying fallback search model")
            try {
                delay(500L)
                collectSearchStream(fallback, prompt, RESEARCH_DEEP_TIMEOUT_MS)
            } catch (e: CancellationException) {
                throw e
            } catch (fallbackErr: Exception) {
                if (isNonRetryableAuthFailure(fallbackErr)) throw fallbackErr
                Log.w(TAG, "Web search fallback failed (${fallbackErr.message}); continuing without web grounding")
                WebResearchBundle()
            }
        }
    }

    private suspend fun collectSearchStream(
        model: GenerativeModel,
        prompt: String,
        timeoutMs: Long
    ): WebResearchBundle {
        val textBuffer = StringBuilder()
        val queries = linkedSetOf<String>()
        val sourcesByUrl = linkedMapOf<String, QuizSource>()

        withTimeout(timeoutMs) {
            FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                textBuffer.setLength(0)
                model.generateContentStream(prompt).collect { response ->
                    textBuffer.append(response.text.orEmpty())
                    extractGroundingFromResponse(response, queries, sourcesByUrl)
                }
            }
        }

        return WebResearchBundle(
            brief = textBuffer.toString().trim(),
            sources = sourcesByUrl.values.take(8),
            searchQueries = queries.take(6)
        )
    }

    private fun extractGroundingFromResponse(
        response: GenerateContentResponse,
        queriesOut: MutableSet<String>,
        sourcesOut: MutableMap<String, QuizSource>
    ) {
        response.candidates.forEach { candidate ->
            val metadata = candidate.groundingMetadata ?: return@forEach
            metadata.webSearchQueries.forEach { q ->
                val clean = q.trim()
                if (clean.isNotEmpty()) queriesOut.add(clean)
            }
            metadata.groundingChunks.forEach { chunk ->
                val web = chunk.web ?: return@forEach
                val rawUri = web.uri.orEmpty().trim()
                if (rawUri.startsWith("https://") || rawUri.startsWith("http://")) {
                    val domain = web.domain.orEmpty().trim()
                    val title = web.title.orEmpty().trim()
                        .ifEmpty { domain.ifEmpty { "Verified Web Source" } }
                    sourcesOut.putIfAbsent(
                        rawUri,
                        QuizSource(title = title, url = rawUri, domain = domain)
                    )
                }
            }
        }
    }

    private suspend fun generateMcqsOrchestrated(
        subjectOrTopic: String,
        contextBlock: String,
        language: AppLanguage,
        targetCount: Int,
        difficulty: QuizDifficulty,
        deepReasoning: Boolean,
        onProgress: ((generated: Int, total: Int) -> Unit)?
    ): List<McqQuestion> {
        val collected = mutableListOf<McqQuestion>()
        val seenQuestions = mutableSetOf<String>()
        val firstError = AtomicReference<Throwable?>(null)
        val progressCounter = AtomicInteger(0)
        val semaphore = Semaphore(MAX_CONCURRENT_BATCH_CALLS)

        onProgress?.invoke(0, targetCount)

        val batchMax = if (deepReasoning) SAFE_DEEP_MCQ_BATCH_SIZE else SAFE_MCQ_BATCH_SIZE
        val batchSizes = splitIntoBalancedBatchCounts(targetCount, batchMax)
        val primary = if (deepReasoning) deepMcqModel else standardMcqModel
        val fallback = if (deepReasoning) standardMcqModel else fastMcqModel
        val primaryTimeout = if (deepReasoning) MCQ_BATCH_DEEP_TIMEOUT_MS else MCQ_BATCH_FAST_TIMEOUT_MS

        val batchResults = coroutineScope {
            batchSizes.mapIndexed { idx, batchSize ->
                async {
                    semaphore.withPermit {
                        val angle = QUIZ_ANGLES[idx % QUIZ_ANGLES.size]
                        val prompt = buildString {
                            appendLine("Generate exactly $batchSize unique, conceptually crisp practice MCQs.")
                            appendLine(contextBlock)
                            appendLine("Target Difficulty: ${difficulty.code} (${difficulty.promptGuidance}).")
                            appendLine("Self-check calculations, signs, and units so that ONLY ONE option is unambiguously correct.")
                            if (batchSizes.size > 1) {
                                appendLine("Set ${idx + 1}/${batchSizes.size} focus angle: $angle (avoid repeating earlier angles).")
                            }
                            appendLine("Each question MUST have 4 distinct options without A/B/C/D prefixes, accurate zero-based correctIndex (0-3), and a crisp 1-2 sentence explanation.")
                            appendLine("Write strictly in ${language.promptName} using plain readable symbols.")
                        }

                        try {
                            val parsed = runBatchWithRecovery(
                                primary = primary,
                                fallback = fallback,
                                rescue = fastMcqModel,
                                primaryTimeoutMs = primaryTimeout,
                                fallbackTimeoutMs = MCQ_BATCH_DEEP_TIMEOUT_MS,
                                prompt = prompt,
                                parser = ::parseMcqBatchResilient
                            )
                            val done = progressCounter.addAndGet(parsed.size).coerceAtMost(targetCount)
                            onProgress?.invoke(done, targetCount)
                            parsed
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "MCQ batch ${idx + 1} failed: ${e.message}")
                            firstError.compareAndSet(null, e)
                            emptyList()
                        }
                    }
                }
            }.awaitAll()
        }

        batchResults.flatten().forEach { mcq ->
            if (collected.size < targetCount && seenQuestions.add(normalizeStem(mcq.question))) {
                collected.add(mcq)
            }
        }

        // Up to 2 sequential top-ups if deduplication or truncation left us short
        var topUpAttempt = 0
        while (collected.size < targetCount && topUpAttempt < 2) {
            currentCoroutineContext().ensureActive()
            topUpAttempt++
            val remaining = (targetCount - collected.size).coerceAtMost(batchMax)
            val priorStems = collected.takeLast(25).mapIndexed { idx, q -> "${idx + 1}. ${q.question.take(90)}" }
            val topUpPrompt = buildString {
                appendLine("Generate exactly $remaining additional unique practice MCQs on: $subjectOrTopic")
                appendLine("Target Difficulty: ${difficulty.code} (${difficulty.promptGuidance}).")
                appendLine(contextBlock.take(2400))
                if (priorStems.isNotEmpty()) {
                    appendLine("Do NOT repeat these questions:")
                    priorStems.forEach { appendLine(it) }
                }
                appendLine("Provide 4 options without A/B/C/D prefixes and concise explanation in ${language.promptName}.")
            }
            try {
                val parsed = runBatchWithRecovery(
                    primary = primary,
                    fallback = fallback,
                    rescue = fastMcqModel,
                    primaryTimeoutMs = primaryTimeout,
                    fallbackTimeoutMs = MCQ_BATCH_DEEP_TIMEOUT_MS,
                    prompt = topUpPrompt,
                    parser = ::parseMcqBatchResilient
                )
                parsed.forEach { mcq ->
                    if (collected.size < targetCount && seenQuestions.add(normalizeStem(mcq.question))) {
                        collected.add(mcq)
                    }
                }
                onProgress?.invoke(collected.size.coerceAtMost(targetCount), targetCount)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                firstError.compareAndSet(null, e)
                Log.w(TAG, "MCQ top-up attempt $topUpAttempt failed: ${e.message}")
                break
            }
        }

        if (collected.isEmpty()) {
            throw (firstError.get() ?: IllegalStateException("Could not generate MCQs right now. Please try again."))
        }
        return collected.take(targetCount)
    }

    private suspend fun <T> runBatchWithRecovery(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        rescue: GenerativeModel,
        primaryTimeoutMs: Long,
        fallbackTimeoutMs: Long,
        prompt: String,
        parser: (String) -> List<T>
    ): List<T> {
        val primaryBuffer = StringBuilder()
        var primaryFailure: Exception? = null
        try {
            withTimeout(primaryTimeoutMs) {
                FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                    primaryBuffer.setLength(0)
                    primary.generateContentStream(prompt).collect { chunk ->
                        primaryBuffer.append(chunk.text.orEmpty())
                    }
                }
            }
            val parsed = parser(primaryBuffer.toString())
            if (parsed.isNotEmpty()) return parsed
            primaryFailure = IllegalStateException("Primary model returned no valid questions.")
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            val recovered = parser(primaryBuffer.toString())
            if (recovered.isNotEmpty()) {
                Log.w(TAG, "Primary batch timed out; recovered ${recovered.size} partial questions")
                return recovered
            }
            primaryFailure = e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val recovered = parser(primaryBuffer.toString())
            if (recovered.isNotEmpty()) {
                Log.w(TAG, "Primary batch interrupted (${e.message}); recovered ${recovered.size} questions")
                return recovered
            }
            if (isNonRetryableAuthFailure(e)) throw e
            primaryFailure = e
        }

        Log.w(TAG, "Switching to fallback MCQ model after: ${primaryFailure.message}")
        delay(650L)

        val fallbackBuffer = StringBuilder()
        var fallbackFailure: Exception? = null
        try {
            withTimeout(fallbackTimeoutMs) {
                FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                    fallbackBuffer.setLength(0)
                    fallback.generateContentStream(prompt).collect { chunk ->
                        fallbackBuffer.append(chunk.text.orEmpty())
                    }
                }
            }
            val parsed = parser(fallbackBuffer.toString())
            if (parsed.isNotEmpty()) return parsed
            fallbackFailure = IllegalStateException("Fallback model returned no valid questions.")
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            val recovered = parser(fallbackBuffer.toString())
            if (recovered.isNotEmpty()) return recovered
            fallbackFailure = e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val recovered = parser(fallbackBuffer.toString())
            if (recovered.isNotEmpty()) return recovered
            if (isNonRetryableAuthFailure(e)) throw e
            fallbackFailure = e
        }

        // Final fast-model rescue after transient overload/timeout/empty response
        if (isTransientFailure(fallbackFailure) || isTransientFailure(primaryFailure)) {
            delay(1000L)
            val retryBuffer = StringBuilder()
            try {
                withTimeout(fallbackTimeoutMs) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                        retryBuffer.setLength(0)
                        rescue.generateContentStream(prompt).collect { chunk ->
                            retryBuffer.append(chunk.text.orEmpty())
                        }
                    }
                }
                val parsed = parser(retryBuffer.toString())
                if (parsed.isNotEmpty()) return parsed
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val recovered = parser(retryBuffer.toString())
                if (recovered.isNotEmpty()) return recovered
                if (isNonRetryableAuthFailure(e)) throw e
                fallbackFailure = e
            }
        }

        throw fallbackFailure
    }

    private fun isNonRetryableAuthFailure(e: Throwable?): Boolean =
        FirebaseAiSupport.isNonRetryableClientOrAuthError(e)

    private fun isTransientFailure(e: Throwable?): Boolean =
        FirebaseAiSupport.isTransientAiFailure(e)

    private fun parseMcqBatchResilient(raw: String): List<McqQuestion> {
        val cleaned = cleanJsonPayload(raw)
        if (cleaned.isBlank()) return emptyList()

        // 1. Try standard whole-JSON parse
        val wholeParsed = runCatching {
            val root = JSONObject(cleaned)
            val arr = root.optJSONArray("mcqs") ?: root.optJSONArray("questions")
            buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.toMcqOrNull()?.let { add(it) }
                    }
                }
            }
        }.getOrNull()

        if (!wholeParsed.isNullOrEmpty()) return wholeParsed

        // 2. Fallback: extract every complete JSON object inside the truncated stream
        return extractCompleteJsonObjects(raw).mapNotNull { objStr ->
            runCatching { JSONObject(objStr).toMcqOrNull() }.getOrNull()
        }
    }

    private fun parseMockBatchResilient(raw: String): List<ExamMockQuestion> {
        val cleaned = cleanJsonPayload(raw)
        if (cleaned.isBlank()) return emptyList()

        val wholeParsed = runCatching {
            val root = JSONObject(cleaned)
            val arr = root.optJSONArray("questions") ?: root.optJSONArray("mcqs")
            buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.toMockOrNull()?.let { add(it) }
                    }
                }
            }
        }.getOrNull()

        if (!wholeParsed.isNullOrEmpty()) return wholeParsed

        return extractCompleteJsonObjects(raw).mapNotNull { objStr ->
            runCatching { JSONObject(objStr).toMockOrNull() }.getOrNull()
        }
    }

    private fun parsePyqMcqBatchResilient(
        raw: String,
        examName: String,
        topic: String,
        idPrefix: String
    ): List<PyqPracticeQuestion> {
        val cleaned = cleanJsonPayload(raw)
        if (cleaned.isBlank()) return emptyList()

        val wholeParsed = runCatching {
            val root = JSONObject(cleaned)
            val arr = root.optJSONArray("questions") ?: root.optJSONArray("mcqs")
            buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.toPyqMcqOrNull(examName, topic, "${idPrefix}_$i")?.let { add(it) }
                    }
                }
            }
        }.getOrNull()

        if (!wholeParsed.isNullOrEmpty()) return wholeParsed

        return extractCompleteJsonObjects(raw).mapIndexedNotNull { idx, objStr ->
            runCatching { JSONObject(objStr).toPyqMcqOrNull(examName, topic, "${idPrefix}_r$idx") }.getOrNull()
        }
    }

    private fun JSONObject.toPyqMcqOrNull(
        examName: String,
        topic: String,
        id: String
    ): PyqPracticeQuestion? {
        val q = optString("question").ifBlank { optString("questionText") }.trim()
        if (q.isEmpty()) return null
        val optsArr = optJSONArray("options") ?: return null
        val options = (0 until optsArr.length())
            .map { stripOptionPrefix(optsArr.optString(it).trim()) }
            .filter { it.isNotEmpty() }
            .take(4)
        if (options.size < 2) return null
        val idx = optInt("correctIndex", 0).coerceIn(0, options.lastIndex)
        val explanation = optString("explanation").trim()
        val finalAnswer = options[idx]
        val shortcut = optString("shortcutMethod").trim()
        val steps = buildList {
            if (explanation.isNotBlank()) {
                add(StudyStep(1, "Concept & Derivation", explanation))
            }
            if (shortcut.isNotBlank()) {
                add(StudyStep(2, "Quick Trick", shortcut))
            }
        }
        return PyqPracticeQuestion(
            id = id,
            yearTag = optString("yearTag").ifBlank { "$examName Pattern" },
            topic = topic,
            difficulty = DifficultyLevel.fromCode(optString("difficulty")),
            questionText = q,
            options = options,
            correctIndex = idx,
            explanation = explanation,
            hint = optString("hint").trim(),
            finalAnswer = finalAnswer,
            steps = steps.ifEmpty { listOf(StudyStep(1, "Answer", finalAnswer)) },
            shortcutMethod = shortcut,
            commonTrap = optString("commonTrap").trim(),
            verificationNote = optString("verificationNote").trim()
        )
    }

    private fun JSONObject.toMcqOrNull(): McqQuestion? {
        val q = optString("question").trim()
        if (q.isEmpty()) return null
        val optsArr = optJSONArray("options") ?: return null
        val options = (0 until optsArr.length())
            .map { stripOptionPrefix(optsArr.optString(it).trim()) }
            .filter { it.isNotEmpty() }
            .take(4)
        if (options.size < 2) return null
        return McqQuestion(
            question = q,
            options = options,
            correctIndex = optInt("correctIndex", 0).coerceIn(0, options.lastIndex),
            explanation = optString("explanation").trim()
        )
    }

    private fun JSONObject.toMockOrNull(): ExamMockQuestion? {
        val q = optString("question").trim()
        if (q.isEmpty()) return null
        val optsArr = optJSONArray("options") ?: return null
        val options = (0 until optsArr.length())
            .map { stripOptionPrefix(optsArr.optString(it).trim()) }
            .filter { it.isNotEmpty() }
            .take(4)
        if (options.size < 2) return null
        return ExamMockQuestion(
            question = q,
            options = options,
            correctIndex = optInt("correctIndex", 0).coerceIn(0, options.lastIndex),
            explanation = optString("explanation").trim(),
            shortcutTip = optString("shortcutTip").trim(),
            eliminationTip = optString("eliminationTip").trim()
        )
    }

    private fun stripOptionPrefix(opt: String): String =
        opt.replace(Regex("^(?:\\([A-Da-d]\\)|[A-Da-d][).:]\\s+)"), "").trim()

    private fun cleanJsonPayload(raw: String): String {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
    }

    /**
     * Scans a potentially truncated JSON stream and extracts every balanced `{...}` item object
     * inside `"mcqs": [ ... ]` or `"questions": [ ... ]` so valid MCQs are never lost on cutoff.
     */
    private fun extractCompleteJsonObjects(raw: String): List<String> {
        val arrIdx = raw.indexOf('[')
        if (arrIdx < 0) return emptyList()
        val objects = mutableListOf<String>()
        var depth = 0
        var startIdx = -1
        var inString = false
        var escaped = false

        for (i in arrIdx until raw.length) {
            val ch = raw[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{' -> {
                    if (depth == 0) startIdx = i
                    depth++
                }
                '}' -> {
                    if (depth > 0) {
                        depth--
                        if (depth == 0 && startIdx >= 0) {
                            objects.add(raw.substring(startIdx, i + 1))
                            startIdx = -1
                        }
                    }
                }
            }
        }
        return objects
    }

    private fun normalizeStem(stem: String): String =
        stem.lowercase().replace(Regex("\\s+"), " ").trim()

    private fun splitIntoBalancedBatchCounts(total: Int, maxBatch: Int): List<Int> {
        if (total <= maxBatch) return listOf(total)
        val batchCount = (total + maxBatch - 1) / maxBatch
        val base = total / batchCount
        val rem = total % batchCount
        return List(batchCount) { idx -> base + if (idx < rem) 1 else 0 }
    }
}
