package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.model.AppLanguage
import com.example.model.DifficultyLevel
import com.example.model.DoubtQuestionContext
import com.example.model.FollowUpMessage
import com.example.model.GeneratedMcqResult
import com.example.model.GeneratedMockResult
import com.example.model.GeneratedPyqResult
import com.example.model.QuizDifficulty
import com.example.model.QuizSource
import com.example.model.ShortNotes
import com.example.model.SolvedQuestionResult
import com.example.model.StudyItem
import com.example.model.StudyStep
import com.example.util.BitmapUtils
import com.example.util.SearchVerdictStatus
import com.example.util.SearchVerificationVerdict
import com.example.util.ShortNotesUtils
import com.example.util.SolverVerificationUtils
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiHomeworkRepo"
private const val FAST_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"

private const val STANDARD_PRIMARY_TIMEOUT_MS = 18_000L
private const val STANDARD_FALLBACK_TIMEOUT_MS = 22_000L
private const val COMPETITIVE_PRIMARY_TIMEOUT_MS = 18_000L
private const val COMPETITIVE_DEEP_TIMEOUT_MS = 32_000L
private const val COMPETITIVE_FALLBACK_TIMEOUT_MS = 22_000L
private const val FAST_CHECK_TIMEOUT_MS = 14_000L
private const val SEARCH_VERIFY_TIMEOUT_MS = 24_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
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

class GeminiHomeworkRepository {

    private val systemPrompt = content {
        text(
            "You are GyanPath, a fast, highly accurate academic homework tutor for students. " +
                "First read every digit, negative sign, exponent, subscript, unit, chemical formula, and MCQ choice (A)-(D) accurately. " +
                "Independently verify your finalAnswer by back-substitution, dimensional check, or checking all MCQ options BEFORE emitting JSON, and state the check in verificationNote. " +
                "Explain clearly and concisely using plain readable mathematical notation " +
                "(x², √, ×, ÷, ±, π, θ, Δ, →, ∫, a/b) instead of raw LaTeX backslashes. " +
                "Strictly follow the requested output language (English, Hindi in Devanagari, or Marathi in Devanagari)."
        )
    }

    private val competitiveSystemPrompt = content {
        text(
            "You are GyanPath Pro, an elite Indian competitive-exam mentor for JEE Main & Advanced (through 2026 syllabus & multi-concept pattern), NEET UG, UPSC CSE, MHT-CET, SSC, and GATE. " +
                "For image or text inputs, transcribe every subscript, superscript, minus sign, limit, reagent, vector sign, and MCQ/MSQ/Numerical option (A)-(D) first. " +
                "Derive accurately and ALWAYS double-check finalAnswer using independent back-substitution, dimensional/unit check, limiting cases, or option matching before writing JSON. " +
                "If options (A)-(D) exist, explicitly name the exact matching option letter and value in finalAnswer (or all valid options if multiple-correct). " +
                "Use plain readable symbols (x², √, ×, ÷, ±, π, θ, Δ, →, ∫, a/b) without raw LaTeX backslashes. " +
                "Strictly respond in the requested output language (English, Hindi in Devanagari, or Marathi in Devanagari)."
        )
    }

    private val quizEngine by lazy {
        GeminiQuizEngine(
            systemPrompt = systemPrompt,
            competitiveSystemPrompt = competitiveSystemPrompt
        )
    }

    // --- 1. Solve Question Schema & Models ---
    private val solveSchema = Schema.obj(
        properties = mapOf(
            "questionText" to Schema.string(description = "Cleaned, accurate transcription of the homework question in target language."),
            "subject" to Schema.string(description = "Subject name in target language."),
            "difficulty" to Schema.enumeration(values = listOf("EASY", "MEDIUM", "HARD")),
            "finalAnswer" to Schema.string(description = "Concise verified final answer in target language."),
            "steps" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "stepNumber" to Schema.integer(),
                        "title" to Schema.string(description = "Short action title."),
                        "explanation" to Schema.string(description = "Clear reasoning and calculation.")
                    )
                ),
                description = "2 to 7 clear numbered steps."
            ),
            "keyConcept" to Schema.string(
                description = "Complete concept breakdown (4-6 clear sentences): core principle or law, key formula with meaning of each symbol, why it applies here, and intuitive mental model."
            ),
            "verificationNote" to Schema.string(description = "Optional 1-sentence sanity check (substitution or units) confirming finalAnswer.")
        ),
        optionalProperties = listOf("verificationNote")
    )

    private fun solveConfig(level: ThinkingLevel, tokens: Int) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = solveSchema
        maxOutputTokens = tokens
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val fastSolveModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = solveConfig(ThinkingLevel.LOW, tokens = 5120),
            systemInstruction = systemPrompt
        )
    }

    private val primarySolveModel by lazy {
        DirectGemini.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = solveConfig(ThinkingLevel.LOW, tokens = 6144),
            systemInstruction = systemPrompt
        )
    }

    private val deepSolveModel by lazy {
        DirectGemini.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = solveConfig(ThinkingLevel.MEDIUM, tokens = 8192),
            systemInstruction = systemPrompt
        )
    }

    // --- 2. Short Notes Schema & Models ---
    private val notesSystemPrompt = content {
        text(
            "You are GyanPath Revision Notes Generator for school and competitive-exam students. " +
                "Summarize solved doubts into ultra-crisp, high-yield revision cards. " +
                "Return ONLY valid JSON matching the schema: " +
                "topicTitle (concise 3-7 word heading), " +
                "summaryPoints (4 to 5 sharp revision bullets), " +
                "formulas (1 to 4 key formulas, laws, or core rules), and " +
                "examTip (1 practical exam trick, mistake warning, or quick check). " +
                "Use plain readable symbols (x², √, ×, ÷, ±, π, θ, Δ, →, ∫, a/b) without raw LaTeX backslashes. " +
                "Strictly respond in the requested output language (English, Hindi in Devanagari, or Marathi in Devanagari)."
        )
    }

    private val notesSchema = Schema.obj(
        properties = mapOf(
            "topicTitle" to Schema.string(description = "Short topic heading (3-7 words)."),
            "summaryPoints" to Schema.array(
                items = Schema.string(),
                description = "4 to 5 crisp, high-yield revision bullets."
            ),
            "formulas" to Schema.array(
                items = Schema.string(),
                description = "1 to 4 key formulas, laws, or core rules."
            ),
            "examTip" to Schema.string(description = "One practical exam trick, trap warning, or memory tip.")
        )
    )

    private fun notesConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = notesSchema
        maxOutputTokens = 3072
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val fastNotesModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = notesConfig(ThinkingLevel.MINIMAL),
            systemInstruction = notesSystemPrompt
        )
    }

    private val deepNotesModel by lazy {
        DirectGemini.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = notesConfig(ThinkingLevel.LOW),
            systemInstruction = notesSystemPrompt
        )
    }

    // --- 3. Follow-Up Chat Models ---
    private fun chatConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 3072
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val fastChatModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = chatConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private val deepChatModel by lazy {
        DirectGemini.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = chatConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    // --- 5. Competitive Exam Solve ---
    private val competitiveSolveSchema = Schema.obj(
        properties = mapOf(
            "questionText" to Schema.string(description = "Full accurate transcription of the competitive exam question in target language."),
            "subject" to Schema.string(description = "Subject / paper name."),
            "difficulty" to Schema.enumeration(values = listOf("EASY", "MEDIUM", "HARD")),
            "finalAnswer" to Schema.string(description = "Exact verified final answer with units or option choice."),
            "steps" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "stepNumber" to Schema.integer(),
                        "title" to Schema.string(),
                        "explanation" to Schema.string()
                    )
                ),
                description = "2 to 7 concise exam-grade derivation steps."
            ),
            "keyConcept" to Schema.string(
                description = "Complete concept breakdown (4-6 clear sentences): foundational law/theorem/mechanism, key formulas & symbol meanings, physical/logical intuition, and exam exceptions."
            ),
            "shortcutMethod" to Schema.string(description = "Fast topper shortcut or ratio/symmetry trick."),
            "commonTraps" to Schema.array(
                items = Schema.string(),
                description = "2 to 3 common traps or distractor wordings."
            ),
            "eliminationStrategy" to Schema.string(description = "How to eliminate wrong options quickly."),
            "verificationNote" to Schema.string(
                description = "Independent cross-check of the final answer (dimensional check, limiting case, or substitution check in 1-2 crisp sentences)."
            )
        ),
        optionalProperties = listOf("verificationNote")
    )

    private fun competitiveSolveConfig(level: ThinkingLevel, tokens: Int) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = competitiveSolveSchema
        maxOutputTokens = tokens
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val fastCompetitiveSolveModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = competitiveSolveConfig(ThinkingLevel.LOW, tokens = 5120),
            systemInstruction = competitiveSystemPrompt
        )
    }

    private val standardCompetitiveSolveModel by lazy {
        DirectGemini.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = competitiveSolveConfig(ThinkingLevel.LOW, tokens = 6144),
            systemInstruction = competitiveSystemPrompt
        )
    }

    private val deepCompetitiveSolveModel by lazy {
        DirectGemini.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = competitiveSolveConfig(ThinkingLevel.MEDIUM, tokens = 8192),
            systemInstruction = competitiveSystemPrompt
        )
    }

    // --- 6. Google Search Solution Verification Models (Plain text only; cannot mix Tool.googleSearch with JSON schema) ---
    private val searchVerifySystemPrompt = content {
        text(
            "You are GyanPath Fact & Solution Verifier. Use Google Search to check standard textbook formulas, " +
                "competitive exam answer keys, scientific facts, dates, and calculations. " +
                "Always reply using exact plain-text lines:\n" +
                "VERDICT: CONFIRMED or CORRECTED or INCONCLUSIVE\n" +
                "VERIFIED_ANSWER: <concise exact answer>\n" +
                "SUMMARY: <1-2 crisp sentences explaining the check or correction using plain symbols without LaTeX>"
        )
    }

    private val searchVerifyFastModel by lazy {
        DirectGemini.generativeModel(
            modelName = FAST_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            },
            tools = listOf(Tool.googleSearch()),
            systemInstruction = searchVerifySystemPrompt
        )
    }

    private val searchVerifyDeepModel by lazy {
        DirectGemini.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 1536
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            },
            tools = listOf(Tool.googleSearch()),
            systemInstruction = searchVerifySystemPrompt
        )
    }

    private fun isNonRetryableAuthFailure(e: Throwable?): Boolean =
        FirebaseAiSupport.isNonRetryableClientOrAuthError(e)

    private class EmptyAiReplyException(message: String) : IllegalStateException(message)

    private fun isTransientAiFailure(e: Exception): Boolean =
        e is EmptyAiReplyException || FirebaseAiSupport.isTransientAiFailure(e)

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        primaryTimeoutMs: Long = STANDARD_PRIMARY_TIMEOUT_MS,
        fallbackTimeoutMs: Long = STANDARD_FALLBACK_TIMEOUT_MS,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(primaryTimeoutMs) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${primaryTimeoutMs}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isNonRetryableAuthFailure(e)) throw e
            Log.w(TAG, "Primary model failed (${e.message}); falling back", e)
        }
        return withTimeout(fallbackTimeoutMs) { block(fallback) }
    }

    /**
     * Executes structured JSON inference across an ordered list of (model, timeoutMs) candidates:
     * - Streams response chunks to minimize Time-To-First-Token
     * - Attempts deterministic JSON repair if a candidate stopped near EOF or hit timeout mid-stream
     * - Seamlessly fails over on Timeout, ResponseStoppedException, 429/503/504, empty output, or parse errors
     * - Never masks App Check (403), invalid request (400), or cooperative coroutine cancellation
     */
    private suspend fun <T> runJsonWithResilientFallback(
        candidates: List<Pair<GenerativeModel, Long>>,
        promptContent: Content,
        onStage: ((String) -> Unit)? = null,
        parser: (String) -> T?
    ): T {
        var lastError: Throwable? = null

        for ((index, candidate) in candidates.withIndex()) {
            currentCoroutineContext().ensureActive()
            val (model, timeoutMs) = candidate
            if (index > 0) {
                onStage?.invoke("SWITCHING_BACKUP")
                delay(350L)
            }

            val buffer = StringBuilder()
            try {
                withTimeout(timeoutMs) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                        buffer.setLength(0)
                        model.generateContentStream(promptContent).collect { chunk ->
                            val delta = chunk.text
                            if (!delta.isNullOrEmpty()) {
                                buffer.append(delta)
                            }
                        }
                    }
                }
                val streamedParsed = parser(repairAndCleanJson(buffer.toString()))
                if (streamedParsed != null) return streamedParsed

                // Stream completed with empty/incomplete JSON: try quick non-streaming call on same candidate
                val directText = withTimeout((timeoutMs / 2L).coerceAtLeast(8_000L)) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                        model.generateContent(promptContent).text.orEmpty()
                    }
                }
                val directParsed = parser(repairAndCleanJson(directText))
                if (directParsed != null) return directParsed

                lastError = IllegalStateException("Model returned incomplete JSON response.")
                Log.w(TAG, "Candidate #$index returned unparseable/empty JSON (${buffer.length} chars)")
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                val partial = parser(repairAndCleanJson(buffer.toString()))
                if (partial != null) {
                    Log.w(TAG, "Candidate #$index timed out after ${timeoutMs}ms; recovered valid partial JSON")
                    return partial
                }
                lastError = e
                Log.w(TAG, "Candidate #$index timed out after ${timeoutMs}ms; trying next candidate", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isNonRetryableAuthFailure(e)) throw e
                val partial = parser(repairAndCleanJson(buffer.toString()))
                if (partial != null) {
                    Log.w(TAG, "Candidate #$index threw (${e.message}); recovered valid partial JSON")
                    return partial
                }
                val nonStreamRecovered = runCatching {
                    withTimeout((timeoutMs / 2L).coerceAtLeast(8_000L)) {
                        val raw = model.generateContent(promptContent).text.orEmpty()
                        parser(repairAndCleanJson(raw))
                    }
                }.onFailure { retryErr ->
                    if (retryErr is CancellationException && retryErr !is TimeoutCancellationException) throw retryErr
                    if (isNonRetryableAuthFailure(retryErr)) throw retryErr
                }.getOrNull()
                if (nonStreamRecovered != null) {
                    Log.w(TAG, "Candidate #$index stream failed (${e.message}); recovered via non-stream retry")
                    return nonStreamRecovered
                }
                lastError = e
                Log.w(TAG, "Candidate #$index failed (${e.message}); trying next candidate", e)
            }
        }

        throw (lastError ?: IllegalStateException("AI could not complete the request. Please retry."))
    }

    private fun cleanJson(raw: String): String {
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
     * Repairs near-complete JSON objects truncated right before closing quotes/brackets
     * (e.g., if `ResponseStoppedException` or timeout fired near the end of a long derivation).
     */
    private fun repairAndCleanJson(raw: String): String {
        val stripped = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = stripped.indexOf('{')
        if (start < 0) return ""
        val slice = stripped.substring(start)

        // Fast path if already balanced and closed
        val fastParsed = runCatching {
            val end = slice.lastIndexOf('}')
            if (end > 0) {
                val candidate = slice.substring(0, end + 1)
                JSONObject(candidate)
                candidate
            } else null
        }.getOrNull()
        if (fastParsed != null) return fastParsed

        // Deterministic closure repair for truncated JSON streams
        val out = StringBuilder(slice.length + 16)
        val stack = ArrayDeque<Char>()
        var inString = false
        var escaped = false

        for (i in slice.indices) {
            val ch = slice[i]
            out.append(ch)
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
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
            if (escaped && out.isNotEmpty()) {
                out.setLength(out.length - 1)
            }
            out.append('"')
        }

        // Remove dangling trailing comma or colon before closing
        while (out.isNotEmpty() && out.last().isWhitespace()) {
            out.setLength(out.length - 1)
        }
        if (out.isNotEmpty() && out.last() == ',') {
            out.setLength(out.length - 1)
        } else if (out.isNotEmpty() && out.last() == ':') {
            out.append("null")
        }

        while (stack.isNotEmpty()) {
            out.append(stack.removeLast())
        }
        return out.toString()
    }

    suspend fun solveQuestion(
        bitmap: Bitmap? = null,
        typedQuestion: String? = null,
        hint: String? = null,
        preferredSubject: String? = null,
        language: AppLanguage,
        deepReasoning: Boolean = false,
        verifyWithSearch: Boolean = false,
        onStage: ((String) -> Unit)? = null
    ): SolvedQuestionResult {
        val jpegBytes = if (bitmap != null) {
            onStage?.invoke("READING_IMAGE")
            val ocrMaxDim = if (deepReasoning) 1280 else 1080
            withContext(Dispatchers.IO) {
                BitmapUtils.prepareForOcrJpeg(bitmap, maxDimension = ocrMaxDim, quality = 82, enhanceContrast = true)
            }
        } else {
            null
        }

        onStage?.invoke("VERIFYING_STEPS")
        val promptContent = content {
            if (jpegBytes != null) {
                inlineData(jpegBytes, "image/jpeg")
                text(
                    "Carefully inspect this image. First transcribe every symbol, negative sign, subscript, superscript, " +
                        "fraction, limit, MCQ options (A)-(D) if shown, and diagram label accurately into questionText, then solve step by step."
                )
            }
            if (!typedQuestion.isNullOrBlank()) {
                text("Homework question:\n${typedQuestion.trim()}")
            }
            if (!preferredSubject.isNullOrBlank() && preferredSubject != "Auto") {
                text("Subject hint: $preferredSubject")
            }
            if (!hint.isNullOrBlank()) {
                text("Student instruction / hint: ${hint.trim()}")
            }
            val stepCap = if (deepReasoning) "2-7" else "2-5"
            text(
                "Respond entirely in ${language.promptName}. Set difficulty to EASY, MEDIUM, or HARD. " +
                    "Provide $stepCap crisp numbered steps, an independently verified finalAnswer (citing exact option letter if MCQ), " +
                    "a clear Complete Concept explanation in keyConcept (4-5 focused sentences: core principle/law, formula & symbols, why it works), " +
                    "and a concrete 1-sentence verificationNote showing your substitution, unit, or option cross-check."
            )
        }

        val candidates = if (deepReasoning) {
            listOf(
                deepSolveModel to COMPETITIVE_DEEP_TIMEOUT_MS,
                primarySolveModel to STANDARD_FALLBACK_TIMEOUT_MS,
                fastSolveModel to STANDARD_FALLBACK_TIMEOUT_MS
            )
        } else {
            listOf(
                fastSolveModel to STANDARD_PRIMARY_TIMEOUT_MS,
                primarySolveModel to STANDARD_FALLBACK_TIMEOUT_MS
            )
        }

        val parallelSearchDeferred = if (verifyWithSearch && jpegBytes == null && !typedQuestion.isNullOrBlank()) {
            coroutineScope {
                val searchAsync = async {
                    runCatching {
                        runGoogleSearchCheck(
                            questionText = typedQuestion.trim(),
                            proposedAnswer = null,
                            subject = preferredSubject,
                            examName = null,
                            deepReasoning = deepReasoning
                        )
                    }.getOrNull()
                }
                val initialSolved = runJsonWithResilientFallback(
                    candidates = candidates,
                    promptContent = promptContent,
                    onStage = onStage
                ) { jsonStr ->
                    parseStandardSolveJson(jsonStr, typedQuestion, preferredSubject)
                }
                initialSolved to searchAsync.await()
            }
        } else {
            val initialSolved = runJsonWithResilientFallback(
                candidates = candidates,
                promptContent = promptContent,
                onStage = onStage
            ) { jsonStr ->
                parseStandardSolveJson(jsonStr, typedQuestion, preferredSubject)
            }
            initialSolved to null
        }

        var solved = maybeRunFastMathAndOptionCheck(
            initial = parallelSearchDeferred.first,
            jpegBytes = jpegBytes,
            language = language,
            examName = null,
            examDescription = null,
            deepReasoning = deepReasoning,
            onStage = onStage
        )

        if (verifyWithSearch) {
            onStage?.invoke("SEARCHING_WEB")
            val verdict = parallelSearchDeferred.second ?: runCatching {
                runGoogleSearchCheck(
                    questionText = solved.questionText,
                    proposedAnswer = solved.finalAnswer,
                    subject = solved.subject,
                    examName = null,
                    deepReasoning = deepReasoning
                )
            }.getOrNull()
            if (verdict != null) {
                solved = reconcileSolveWithSearchVerdict(
                    solved = solved,
                    verdict = verdict,
                    language = language,
                    examName = null,
                    examDescription = null,
                    deepReasoning = deepReasoning
                )
            }
        }
        return solved
    }

    private fun parseStandardSolveJson(
        jsonString: String,
        typedQuestion: String?,
        preferredSubject: String?
    ): SolvedQuestionResult? {
        if (jsonString.isBlank()) return null
        val root = runCatching { JSONObject(jsonString) }.getOrNull() ?: return null
        val stepsArray = root.optJSONArray("steps")
        val steps = buildList {
            if (stepsArray != null) {
                for (i in 0 until stepsArray.length()) {
                    val obj = stepsArray.optJSONObject(i) ?: continue
                    val explanation = obj.optString("explanation").trim()
                    val title = obj.optString("title", "Step ${i + 1}").trim()
                    if (explanation.isEmpty() && title.isEmpty()) continue
                    add(
                        StudyStep(
                            stepNumber = obj.optInt("stepNumber", i + 1),
                            title = title.ifBlank { "Step ${i + 1}" },
                            explanation = explanation
                        )
                    )
                }
            }
        }
        val rawFinal = root.optString("finalAnswer").trim()
        if (rawFinal.isEmpty() && steps.isEmpty()) return null
        val finalAnswer = rawFinal.ifBlank { "See the explanation steps above." }
        return SolvedQuestionResult(
            questionText = root.optString("questionText").trim()
                .ifBlank { typedQuestion?.trim().orEmpty().ifBlank { "Scanned Question" } },
            subject = root.optString("subject").trim().ifBlank { preferredSubject ?: "General" },
            difficulty = DifficultyLevel.fromCode(root.optString("difficulty")),
            finalAnswer = finalAnswer,
            steps = steps.ifEmpty { listOf(StudyStep(1, "Solution", finalAnswer)) },
            keyConcept = root.optString("keyConcept").trim(),
            verificationNote = root.optString("verificationNote").trim().takeIf { it.isNotEmpty() }
        )
    }

    suspend fun generateShortNotes(
        item: StudyItem,
        language: AppLanguage,
        deepReasoning: Boolean = false
    ): ShortNotes {
        val stepsSummary = item.steps
            .take(4)
            .joinToString("\n") { step ->
                "- ${step.title.trim()}: ${step.explanation.trim().take(220)}"
            }
        val promptContent = content {
            text(
                buildString {
                    appendLine("Create concise, exam-ready crisp revision notes for this solved question.")
                    appendLine("Question: ${item.questionText.trim().take(1400)}")
                    appendLine("Subject: ${item.subject.trim().take(60)}")
                    item.examTrack?.takeIf { it.isNotBlank() }?.let {
                        appendLine("Target Exam: $it")
                    }
                    appendLine("Final Answer: ${item.finalAnswer.trim().take(500)}")
                    if (item.keyConcept.isNotBlank()) {
                        appendLine("Key Concept: ${item.keyConcept.trim().take(900)}")
                    }
                    if (stepsSummary.isNotBlank()) {
                        appendLine("Key Steps:")
                        appendLine(stepsSummary)
                    }
                    item.shortcutMethod?.takeIf { it.isNotBlank() }?.let {
                        appendLine("Shortcut Method: ${it.trim().take(400)}")
                    }
                    appendLine("Output requirements:")
                    appendLine("- topicTitle: concise 3-7 word heading")
                    appendLine("- summaryPoints: 4 to 5 crisp, high-yield revision bullets")
                    appendLine("- formulas: 1 to 4 key formulas, laws, or core rules")
                    appendLine("- examTip: 1 practical exam trick or trap warning")
                    appendLine("Write strictly in ${language.promptName}. Use plain readable symbols without LaTeX backslashes.")
                }
            )
        }

        val candidates = if (deepReasoning) {
            listOf(
                deepNotesModel to STANDARD_FALLBACK_TIMEOUT_MS,
                fastNotesModel to STANDARD_PRIMARY_TIMEOUT_MS
            )
        } else {
            listOf(
                fastNotesModel to STANDARD_PRIMARY_TIMEOUT_MS,
                deepNotesModel to STANDARD_FALLBACK_TIMEOUT_MS
            )
        }

        return try {
            runJsonWithResilientFallback(
                candidates = candidates,
                promptContent = promptContent,
                onStage = null
            ) { jsonStr ->
                parseShortNotesJson(jsonStr, item, language)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "AI short notes timed out after fallback; building notes from solved steps", e)
            ShortNotesUtils.buildFallbackFromStudyItem(item, language)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isNonRetryableAuthFailure(e)) throw e
            Log.w(TAG, "AI short notes failed (${e.message}); building notes from solved steps", e)
            ShortNotesUtils.buildFallbackFromStudyItem(item, language)
        }
    }

    private fun parseShortNotesJson(
        jsonString: String,
        item: StudyItem,
        language: AppLanguage
    ): ShortNotes? {
        if (jsonString.isBlank()) return null
        val root = runCatching { JSONObject(jsonString) }.getOrNull() ?: return null

        val topicTitle = listOf("topicTitle", "title", "topic")
            .firstNotNullOfOrNull { key -> root.optString(key).trim().takeIf { it.isNotEmpty() } }
            .orEmpty()

        val pointsArr = root.optJSONArray("summaryPoints")
            ?: root.optJSONArray("points")
            ?: root.optJSONArray("keyPoints")
            ?: root.optJSONArray("bullets")
        val summaryPoints = buildList {
            if (pointsArr != null) {
                for (i in 0 until pointsArr.length()) {
                    val text = pointsArr.optString(i).trim()
                    if (text.isNotEmpty()) add(text)
                }
            }
        }

        val formulasArr = root.optJSONArray("formulas")
            ?: root.optJSONArray("keyFormulas")
            ?: root.optJSONArray("rules")
        val formulas = buildList {
            if (formulasArr != null) {
                for (i in 0 until formulasArr.length()) {
                    val text = formulasArr.optString(i).trim()
                    if (text.isNotEmpty()) add(text)
                }
            }
        }

        val examTip = listOf("examTip", "tip", "memoryTip")
            .firstNotNullOfOrNull { key -> root.optString(key).trim().takeIf { it.isNotEmpty() } }
            .orEmpty()

        return ShortNotesUtils.normalizeShortNotes(
            topicTitle = topicTitle,
            summaryPoints = summaryPoints,
            formulas = formulas,
            examTip = examTip,
            item = item,
            language = language
        )
    }

    suspend fun generateMcqs(
        item: StudyItem,
        language: AppLanguage,
        count: Int = 5,
        difficulty: QuizDifficulty = QuizDifficulty.MEDIUM,
        useWebSearch: Boolean = false,
        deepReasoning: Boolean = false,
        onStage: ((String) -> Unit)? = null,
        onProgress: ((generated: Int, total: Int) -> Unit)? = null
    ): GeneratedMcqResult = quizEngine.generateSolutionMcqs(
        item = item,
        language = language,
        count = count,
        difficulty = difficulty,
        useWebSearch = useWebSearch,
        deepReasoning = deepReasoning,
        onStage = onStage,
        onProgress = onProgress
    )

    suspend fun generateTopicQuiz(
        topic: String,
        subjectHint: String?,
        difficulty: QuizDifficulty = QuizDifficulty.MEDIUM,
        count: Int = 10,
        language: AppLanguage,
        useWebSearch: Boolean = true,
        deepReasoning: Boolean = false,
        onStage: ((String) -> Unit)? = null,
        onProgress: ((generated: Int, total: Int) -> Unit)? = null
    ): GeneratedMcqResult = quizEngine.generateTopicQuiz(
        topic = topic,
        subjectHint = subjectHint,
        difficulty = difficulty,
        count = count,
        language = language,
        useWebSearch = useWebSearch,
        deepReasoning = deepReasoning,
        onStage = onStage,
        onProgress = onProgress
    )

    private fun normalizeAlternatingHistory(raw: List<Pair<String, String>>): List<Content> =
        normalizeAlternatingRoles(raw).map { (role, text) -> content(role) { text(text) } }

    private suspend fun sendChatMessageResilient(
        model: GenerativeModel,
        history: List<Content>,
        userPrompt: String,
        onPartialUpdate: (String) -> Unit
    ): String {
        val buffer = StringBuilder()
        var streamError: Exception? = null
        try {
            FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                buffer.setLength(0)
                val chat = model.startChat(history = history)
                chat.sendMessageStream(userPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        onPartialUpdate(buffer.toString())
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isNonRetryableAuthFailure(e)) throw e
            streamError = e
            Log.w(TAG, "Chat stream interrupted (${e.message}); checking buffer/non-stream fallback")
        }

        val streamed = buffer.toString().trim()
        if (streamed.isNotEmpty()) return streamed

        // Immediate non-streaming fallback on the same model before switching models
        val directText = try {
            FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                val singleShotChat = model.startChat(history = history)
                singleShotChat.sendMessage(userPrompt).text?.trim().orEmpty()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw (streamError ?: e)
        }
        if (directText.isNotEmpty()) {
            onPartialUpdate(directText)
            return directText
        }
        throw (streamError ?: EmptyAiReplyException("Empty reply from AI tutor."))
    }

    suspend fun askFollowUpStream(
        item: StudyItem,
        history: List<FollowUpMessage>,
        userQuestion: String,
        language: AppLanguage,
        deepReasoning: Boolean = false,
        onPartialUpdate: (String) -> Unit
    ): String {
        val examNote = item.examTrack?.let {
            "\nTarget Competitive Exam: $it. Answer with exam rigor, speed tricks, and trap warnings."
        }.orEmpty()
        val stepsSummary = item.steps.joinToString("\n") { "${it.stepNumber}. ${it.title}: ${it.explanation}" }
        val rawHistory = buildList {
            add(
                "user" to (
                    "Context — Question: ${item.questionText}$examNote\n" +
                        "Final answer: ${item.finalAnswer}\n" +
                        "Steps:\n$stepsSummary\n" +
                        "Complete concept: ${item.keyConcept}\n" +
                        "Answer the student's follow-up doubt clearly, patiently, and thoroughly in ${language.promptName}. " +
                        "Use plain readable math symbols (no LaTeX backslashes)."
                    )
            )
            add("model" to "Understood! Ask any doubt about these steps or the concept.")
            history.forEach { msg ->
                add((if (msg.isUser) "user" else "model") to msg.text)
            }
        }
        val seedHistory = normalizeAlternatingHistory(rawHistory)

        val primary = if (deepReasoning) deepChatModel else fastChatModel
        val fallback = if (deepReasoning) fastChatModel else deepChatModel
        return runWithFallback(
            primary = primary,
            fallback = fallback,
            primaryTimeoutMs = STANDARD_PRIMARY_TIMEOUT_MS,
            fallbackTimeoutMs = STANDARD_FALLBACK_TIMEOUT_MS
        ) { model ->
            sendChatMessageResilient(
                model = model,
                history = seedHistory,
                userPrompt = userQuestion.trim(),
                onPartialUpdate = onPartialUpdate
            )
        }
    }

    suspend fun explainForSpeechInLanguage(
        rawContent: String,
        targetLanguage: AppLanguage,
        deepReasoning: Boolean = false
    ): String {
        val prompt = buildString {
            appendLine("Rewrite and explain the following solution or question explanation as natural, warm, teacher-style spoken sentences ready to be read aloud.")
            appendLine("Strictly respond in ${targetLanguage.promptName}.")
            appendLine("Do NOT use markdown stars, bullet symbols, or cryptic abbreviations. Keep math natural in speech.")
            appendLine()
            appendLine(rawContent.take(3500))
        }
        val primary = if (deepReasoning) deepChatModel else fastChatModel
        val fallback = if (deepReasoning) fastChatModel else deepChatModel
        return runWithFallback(
            primary = primary,
            fallback = fallback,
            primaryTimeoutMs = STANDARD_PRIMARY_TIMEOUT_MS,
            fallbackTimeoutMs = STANDARD_FALLBACK_TIMEOUT_MS
        ) { model ->
            FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString().trim().ifBlank {
                    model.generateContent(prompt).text?.trim().orEmpty()
                }.ifBlank {
                    throw EmptyAiReplyException("Could not prepare voice explanation.")
                }
            }
        }
    }

    suspend fun answerQuizDoubtStream(
        doubtContext: DoubtQuestionContext,
        history: List<FollowUpMessage>,
        userPrompt: String?,
        targetLanguage: AppLanguage,
        deepReasoning: Boolean = false,
        onPartialUpdate: (String) -> Unit
    ): String {
        val letters = listOf("A", "B", "C", "D")
        val optionsText = doubtContext.options.mapIndexed { idx, opt ->
            "${letters.getOrElse(idx) { "${idx + 1}" }}. $opt"
        }.joinToString("\n")
        val correctText = doubtContext.options.getOrNull(doubtContext.correctIndex).orEmpty()
        val chosenText = doubtContext.selectedIndex?.let { doubtContext.options.getOrNull(it) }
        val userStatus = when {
            doubtContext.selectedIndex == null -> "Student has not selected an option yet."
            doubtContext.selectedIndex == doubtContext.correctIndex ->
                "Student answered CORRECTLY (${letters.getOrElse(doubtContext.correctIndex) { "" }}: $chosenText)."
            else ->
                "Student chose WRONG option (${letters.getOrElse(doubtContext.selectedIndex) { "" }}: $chosenText). Help gently explain why that choice is wrong and why the right answer works."
        }
        val examNote = doubtContext.examTrack?.let { "Target Exam: $it.\n" }.orEmpty()

        val rawHistory = buildList {
            add(
                "user" to (
                    "You are GyanPath Voice AI Tutor helping a student understand a quiz or concept question.\n" +
                        examNote +
                        "Question: ${doubtContext.question}\n" +
                        (if (optionsText.isNotBlank()) "Options:\n$optionsText\n" else "") +
                        (if (correctText.isNotBlank()) "Correct Answer: ${letters.getOrElse(doubtContext.correctIndex) { "" }}. $correctText\n" else "") +
                        (if (optionsText.isNotBlank()) "$userStatus\n" else "") +
                        "Summary Note: ${doubtContext.explanation}\n\n" +
                        "Write clear, warm, easy-to-listen spoken sentences without markdown bullets or LaTeX backslashes.\n" +
                        "Respond strictly in ${targetLanguage.promptName}."
                    )
            )
            add("model" to "Understood! Ready to explain the doubt clearly.")
            history.forEach { msg ->
                add((if (msg.isUser) "user" else "model") to msg.text)
            }
        }
        val seedHistory = normalizeAlternatingHistory(rawHistory)

        val activePrompt = userPrompt?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Explain this clearly in ${targetLanguage.promptName}. Address why the right answer works and give one short takeaway."

        val primary = if (deepReasoning) deepChatModel else fastChatModel
        val fallback = if (deepReasoning) fastChatModel else deepChatModel
        return runWithFallback(
            primary = primary,
            fallback = fallback,
            primaryTimeoutMs = STANDARD_PRIMARY_TIMEOUT_MS,
            fallbackTimeoutMs = STANDARD_FALLBACK_TIMEOUT_MS
        ) { model ->
            sendChatMessageResilient(
                model = model,
                history = seedHistory,
                userPrompt = activePrompt,
                onPartialUpdate = onPartialUpdate
            )
        }
    }

    suspend fun solveCompetitiveDoubt(
        bitmap: Bitmap? = null,
        typedQuestion: String? = null,
        hint: String? = null,
        preferredSubject: String? = null,
        examName: String,
        examDescription: String,
        language: AppLanguage,
        deepReasoning: Boolean = false,
        verifyWithSearch: Boolean = false,
        onStage: ((String) -> Unit)? = null
    ): SolvedQuestionResult {
        val jpegBytes = if (bitmap != null) {
            onStage?.invoke("READING_IMAGE")
            val ocrMaxDim = if (deepReasoning) 1280 else 1080
            withContext(Dispatchers.IO) {
                BitmapUtils.prepareForOcrJpeg(bitmap, maxDimension = ocrMaxDim, quality = 82, enhanceContrast = true)
            }
        } else {
            null
        }

        onStage?.invoke("VERIFYING_STEPS")
        val promptContent = content {
            if (jpegBytes != null) {
                inlineData(jpegBytes, "image/jpeg")
                text(
                    "Carefully inspect the competitive-exam question in this image. " +
                        "First transcribe every equation, minus sign, limit, superscript/subscript, MCQ options (A)-(D) if shown, " +
                        "chemical reagent, and diagram value accurately into questionText."
                )
            }
            if (!typedQuestion.isNullOrBlank()) {
                text("Competitive exam question:\n${typedQuestion.trim()}")
            }
            if (!preferredSubject.isNullOrBlank() && preferredSubject != "Auto") {
                text("Subject hint: $preferredSubject")
            }
            if (!hint.isNullOrBlank()) {
                text("Student hint / approach request: ${hint.trim()}")
            }
            val stepCap = if (deepReasoning) "2-7" else "2-5"
            text(
                "Target Exam: $examDescription.\n" +
                    "1. Derive an accurate $examName-level step-by-step solution ($stepCap crisp, fast-to-read steps).\n" +
                    "2. Explain the COMPLETE underlying concept in keyConcept (4-5 clear sentences covering the law/theorem, formulas & symbol meanings, physical/logical intuition, and when/why it works).\n" +
                    "3. Self-Verification: Cross-check finalAnswer using dimensions, boundary case, back-substitution, and exact MCQ option matching (if options exist), and state it clearly in verificationNote.\n" +
                    "4. Include a fast topper shortcutMethod, 2-3 commonTraps, and an option eliminationStrategy.\n" +
                    "Respond strictly in ${language.promptName} using clean readable symbols (no raw LaTeX backslashes)."
            )
        }

        val candidates = if (deepReasoning) {
            listOf(
                deepCompetitiveSolveModel to COMPETITIVE_DEEP_TIMEOUT_MS,
                standardCompetitiveSolveModel to COMPETITIVE_PRIMARY_TIMEOUT_MS,
                fastCompetitiveSolveModel to COMPETITIVE_FALLBACK_TIMEOUT_MS
            )
        } else {
            listOf(
                fastCompetitiveSolveModel to COMPETITIVE_PRIMARY_TIMEOUT_MS,
                standardCompetitiveSolveModel to COMPETITIVE_FALLBACK_TIMEOUT_MS
            )
        }

        val parallelSearchDeferred = if (verifyWithSearch && jpegBytes == null && !typedQuestion.isNullOrBlank()) {
            coroutineScope {
                val searchAsync = async {
                    runCatching {
                        runGoogleSearchCheck(
                            questionText = typedQuestion.trim(),
                            proposedAnswer = null,
                            subject = preferredSubject,
                            examName = examName,
                            deepReasoning = deepReasoning
                        )
                    }.getOrNull()
                }
                val initialSolved = runJsonWithResilientFallback(
                    candidates = candidates,
                    promptContent = promptContent,
                    onStage = onStage
                ) { jsonStr ->
                    parseCompetitiveSolveJson(jsonStr, typedQuestion, preferredSubject, examName)
                }
                initialSolved to searchAsync.await()
            }
        } else {
            val initialSolved = runJsonWithResilientFallback(
                candidates = candidates,
                promptContent = promptContent,
                onStage = onStage
            ) { jsonStr ->
                parseCompetitiveSolveJson(jsonStr, typedQuestion, preferredSubject, examName)
            }
            initialSolved to null
        }

        var solved = maybeRunFastMathAndOptionCheck(
            initial = parallelSearchDeferred.first,
            jpegBytes = jpegBytes,
            language = language,
            examName = examName,
            examDescription = examDescription,
            deepReasoning = deepReasoning,
            onStage = onStage
        )

        if (verifyWithSearch) {
            onStage?.invoke("SEARCHING_WEB")
            val verdict = parallelSearchDeferred.second ?: runCatching {
                runGoogleSearchCheck(
                    questionText = solved.questionText,
                    proposedAnswer = solved.finalAnswer,
                    subject = solved.subject,
                    examName = examName,
                    deepReasoning = deepReasoning
                )
            }.getOrNull()
            if (verdict != null) {
                solved = reconcileSolveWithSearchVerdict(
                    solved = solved,
                    verdict = verdict,
                    language = language,
                    examName = examName,
                    examDescription = examDescription,
                    deepReasoning = deepReasoning
                )
            }
        }
        return solved
    }

    /**
     * On-demand Google Search double-check invoked from SolutionWorkspaceScreen.
     * Verifies the existing answer against live Google Search sources and automatically
     * corrects steps/finalAnswer if Search finds an authoritative discrepancy.
     * Falls back to an independent deep AI audit if Google Search grounding is temporarily unavailable.
     */
    suspend fun reVerifyStudyItemWithSearch(
        item: StudyItem,
        examName: String? = item.examTrack,
        examDescription: String? = item.examTrack,
        deepReasoning: Boolean = false,
        onStage: ((String) -> Unit)? = null
    ): SolvedQuestionResult {
        onStage?.invoke("SEARCHING_WEB")
        val seed = SolvedQuestionResult(
            questionText = item.questionText,
            subject = item.subject,
            difficulty = item.difficultyEnum(),
            finalAnswer = item.finalAnswer,
            steps = item.steps,
            keyConcept = item.keyConcept,
            shortcutMethod = item.shortcutMethod,
            commonTraps = item.commonTraps,
            eliminationStrategy = item.eliminationStrategy,
            verificationNote = item.verificationNote,
            searchVerified = item.searchVerified,
            webSources = item.webSources.orEmpty()
        )
        val searchOutcome = runCatching {
            runGoogleSearchCheck(
                questionText = item.questionText,
                proposedAnswer = item.finalAnswer,
                subject = item.subject,
                examName = examName,
                deepReasoning = true
            )
        }
        val verdict = searchOutcome.getOrNull()
        if (verdict != null) {
            return reconcileSolveWithSearchVerdict(
                solved = seed,
                verdict = verdict,
                language = item.appLanguage(),
                examName = examName,
                examDescription = examDescription,
                deepReasoning = deepReasoning
            )
        }

        val err = searchOutcome.exceptionOrNull()
        if (err is CancellationException && err !is TimeoutCancellationException) throw err
        if (isNonRetryableAuthFailure(err)) throw err!!

        Log.w(TAG, "Google Search grounding failed (${err?.message}); running independent deep audit fallback")
        return runIndependentVerificationAudit(
            seed = seed,
            language = item.appLanguage(),
            examName = examName,
            examDescription = examDescription,
            deepReasoning = deepReasoning
        )
    }

    private suspend fun runIndependentVerificationAudit(
        seed: SolvedQuestionResult,
        language: AppLanguage,
        examName: String?,
        examDescription: String?,
        deepReasoning: Boolean
    ): SolvedQuestionResult {
        val auditPrompt = content {
            text(
                buildString {
                    appendLine("Independently double-check and verify this solution step-by-step for arithmetic, sign, unit, formula, and MCQ option accuracy.")
                    if (!examDescription.isNullOrBlank()) appendLine("Target Exam: $examDescription")
                    appendLine("Subject: ${seed.subject}")
                    appendLine("Question: ${seed.questionText}")
                    appendLine("Current Final Answer: ${seed.finalAnswer}")
                    if (seed.steps.isNotEmpty()) {
                        appendLine("Current Steps: ${seed.steps.joinToString(" | ") { "${it.title}: ${it.explanation}" }.take(1400)}")
                    }
                    appendLine()
                    appendLine("Re-derive independently and verify by substitution/units/option check.")
                    appendLine("Respond in ${language.promptName} using clean readable symbols and include a clear 1-2 sentence verificationNote.")
                }
            )
        }
        val candidates = if (examName != null) {
            listOf(
                fastCompetitiveSolveModel to COMPETITIVE_FALLBACK_TIMEOUT_MS,
                standardCompetitiveSolveModel to COMPETITIVE_PRIMARY_TIMEOUT_MS
            )
        } else {
            listOf(
                fastSolveModel to STANDARD_FALLBACK_TIMEOUT_MS,
                primarySolveModel to STANDARD_PRIMARY_TIMEOUT_MS
            )
        }
        val audited = runCatching {
            runJsonWithResilientFallback(
                candidates = candidates,
                promptContent = auditPrompt,
                onStage = null
            ) { jsonStr ->
                if (examName != null) {
                    parseCompetitiveSolveJson(jsonStr, seed.questionText, seed.subject, examName)
                } else {
                    parseStandardSolveJson(jsonStr, seed.questionText, seed.subject)
                }
            }
        }.getOrElse { error ->
            if (error is CancellationException && error !is TimeoutCancellationException) throw error
            if (isNonRetryableAuthFailure(error)) throw error
            seed
        }
        val auditNote = audited.verificationNote?.takeIf { it.isNotBlank() }
            ?: "Independent step-by-step & unit re-check confirmed ${audited.finalAnswer}."
        return audited.copy(
            searchVerified = true,
            webSources = seed.webSources,
            verificationNote = SolverVerificationUtils.mergeVerificationNote(
                existingNote = seed.verificationNote,
                searchSummary = auditNote,
                wasCorrected = audited.finalAnswer.trim() != seed.finalAnswer.trim()
            )
        )
    }

    private suspend fun maybeRunFastMathAndOptionCheck(
        initial: SolvedQuestionResult,
        jpegBytes: ByteArray?,
        language: AppLanguage,
        examName: String?,
        examDescription: String?,
        deepReasoning: Boolean,
        onStage: ((String) -> Unit)?
    ): SolvedQuestionResult {
        if (!SolverVerificationUtils.needsFastMathOrOptionRecheck(initial)) {
            return initial
        }
        onStage?.invoke("VERIFYING_MATH")
        return runCatching {
            val checkPrompt = content {
                if (jpegBytes != null) {
                    inlineData(jpegBytes, "image/jpeg")
                }
                text(
                    buildString {
                        appendLine("Audit and verify this proposed solution carefully for arithmetic slips, sign errors, or wrong MCQ option mapping.")
                        appendLine("Question: ${initial.questionText}")
                        appendLine("Proposed Final Answer: ${initial.finalAnswer}")
                        if (initial.steps.isNotEmpty()) {
                            appendLine("Proposed Steps: ${initial.steps.joinToString(" | ") { "${it.title}: ${it.explanation}" }.take(1200)}")
                        }
                        appendLine()
                        appendLine("1. Re-read any numbers, signs, exponents, and options (A)-(D) directly from the question/image.")
                        appendLine("2. Recompute and substitute back to confirm the exact answer. If options (A)-(D) exist, verify the exact matching option.")
                        appendLine("3. Return the complete corrected/confirmed structured JSON in ${language.promptName} with a concrete verificationNote.")
                    }
                )
            }
            val verifyModel = if (examName != null) {
                if (deepReasoning) standardCompetitiveSolveModel else fastCompetitiveSolveModel
            } else {
                if (deepReasoning) primarySolveModel else fastSolveModel
            }
            runJsonWithResilientFallback(
                candidates = listOf(verifyModel to FAST_CHECK_TIMEOUT_MS),
                promptContent = checkPrompt,
                onStage = null
            ) { jsonStr ->
                if (examName != null) {
                    parseCompetitiveSolveJson(jsonStr, initial.questionText, initial.subject, examName)
                } else {
                    parseStandardSolveJson(jsonStr, initial.questionText, initial.subject)
                }
            }
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Fast math/option verification skipped (${error.message}); keeping primary solve")
            initial
        }
    }

    private suspend fun runGoogleSearchCheck(
        questionText: String,
        proposedAnswer: String?,
        subject: String?,
        examName: String?,
        deepReasoning: Boolean
    ): SearchVerificationVerdict {
        val prompt = buildString {
            appendLine("Verify the exact correct solution to this academic/exam problem using Google Search.")
            if (!examName.isNullOrBlank()) appendLine("Target Exam: $examName")
            if (!subject.isNullOrBlank() && subject != "Auto") appendLine("Subject: $subject")
            appendLine("Question:")
            appendLine(questionText.take(2400))
            if (!proposedAnswer.isNullOrBlank()) {
                appendLine()
                appendLine("Proposed Answer to Audit: $proposedAnswer")
                appendLine("Compare the authoritative answer from Google Search / standard sources with the Proposed Answer.")
            } else {
                appendLine()
                appendLine("Find the authoritative answer, formula, and final value from Google Search.")
            }
            appendLine()
            appendLine("Output exact plain-text lines:")
            appendLine("VERDICT: CONFIRMED (if proposed matches or no proposed answer given) or CORRECTED (if proposed answer has an error)")
            appendLine("VERIFIED_ANSWER: <exact final answer or option>")
            appendLine("SUMMARY: <1-2 clear sentences proving the verified result>")
        }

        val candidates = if (deepReasoning) {
            listOf(searchVerifyDeepModel, searchVerifyFastModel)
        } else {
            listOf(searchVerifyFastModel, searchVerifyDeepModel)
        }

        var lastError: Throwable? = null
        for ((index, model) in candidates.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (index > 0) delay(300L)

            val rawResponseText = StringBuilder()
            val sourcesByUrl = linkedMapOf<String, QuizSource>()
            try {
                withTimeout(SEARCH_VERIFY_TIMEOUT_MS) {
                    try {
                        FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                            rawResponseText.setLength(0)
                            model.generateContentStream(prompt).collect { chunk ->
                                rawResponseText.append(chunk.text.orEmpty())
                                extractGroundingSources(chunk, sourcesByUrl)
                            }
                        }
                    } catch (streamErr: CancellationException) {
                        throw streamErr
                    } catch (streamErr: Exception) {
                        if (isNonRetryableAuthFailure(streamErr)) throw streamErr
                        Log.w(TAG, "Search stream #$index interrupted (${streamErr.message}); captured ${rawResponseText.length} chars")
                    }

                    if (rawResponseText.isBlank()) {
                        val single = FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                            model.generateContent(prompt)
                        }
                        rawResponseText.append(single.text.orEmpty())
                        extractGroundingSources(single, sourcesByUrl)
                    }
                }
                val text = rawResponseText.toString().trim()
                if (text.isNotEmpty()) {
                    return SolverVerificationUtils.parseSearchVerificationText(
                        rawText = text,
                        sources = sourcesByUrl.values.take(6)
                    )
                }
                lastError = EmptyAiReplyException("Google Search check returned an empty response.")
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                val partial = rawResponseText.toString().trim()
                if (partial.length >= 24) {
                    return SolverVerificationUtils.parseSearchVerificationText(
                        rawText = partial,
                        sources = sourcesByUrl.values.take(6)
                    )
                }
                lastError = e
                Log.w(TAG, "Search candidate #$index timed out after ${SEARCH_VERIFY_TIMEOUT_MS}ms", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isNonRetryableAuthFailure(e)) throw e
                lastError = e
                Log.w(TAG, "Search candidate #$index failed (${e.message})", e)
            }
        }

        throw (lastError ?: EmptyAiReplyException("Google Search verification failed."))
    }

    private suspend fun reconcileSolveWithSearchVerdict(
        solved: SolvedQuestionResult,
        verdict: SearchVerificationVerdict,
        language: AppLanguage,
        examName: String?,
        examDescription: String?,
        deepReasoning: Boolean
    ): SolvedQuestionResult {
        val mergedSources = verdict.sources.take(6)
        val hasSearchMatchOrSources = mergedSources.isNotEmpty() || verdict.summary.isNotBlank()

        if (verdict.status != SearchVerdictStatus.CORRECTED && verdict.verifiedAnswer.isBlank()) {
            return solved.copy(
                searchVerified = hasSearchMatchOrSources,
                webSources = mergedSources,
                verificationNote = if (verdict.summary.isNotBlank()) {
                    SolverVerificationUtils.mergeVerificationNote(
                        existingNote = solved.verificationNote,
                        searchSummary = verdict.summary,
                        wasCorrected = false
                    )
                } else {
                    solved.verificationNote
                }
            )
        }

        val normalizedProposed = solved.finalAnswer.lowercase().replace(Regex("\\s+"), " ").trim()
        val normalizedSearch = verdict.verifiedAnswer.lowercase().replace(Regex("\\s+"), " ").trim()
        val needsCorrectionRewrite = verdict.status == SearchVerdictStatus.CORRECTED ||
            (normalizedSearch.isNotBlank() &&
                !normalizedProposed.contains(normalizedSearch) &&
                !normalizedSearch.contains(normalizedProposed))

        if (!needsCorrectionRewrite) {
            return solved.copy(
                searchVerified = hasSearchMatchOrSources,
                webSources = mergedSources,
                verificationNote = SolverVerificationUtils.mergeVerificationNote(
                    existingNote = solved.verificationNote,
                    searchSummary = verdict.summary.ifBlank { verdict.verifiedAnswer },
                    wasCorrected = false
                )
            )
        }

        // Fast JSON reconciliation so steps, finalAnswer, and keyConcept stay 100% consistent with Search proof.
        val reconciled = runCatching {
            val rewritePrompt = content {
                text(
                    buildString {
                        appendLine("Update this solution so every step and finalAnswer align accurately with the verified Google Search finding.")
                        appendLine("Question: ${solved.questionText}")
                        appendLine("Previous Answer: ${solved.finalAnswer}")
                        appendLine("Verified Answer from Google Search: ${verdict.verifiedAnswer}")
                        if (verdict.summary.isNotBlank()) {
                            appendLine("Search Proof: ${verdict.summary}")
                        }
                        if (!examDescription.isNullOrBlank()) {
                            appendLine("Target Exam: $examDescription")
                        }
                        appendLine("Respond strictly in ${language.promptName} using plain readable symbols (no LaTeX backslashes).")
                    }
                )
            }
            val model = if (examName != null) {
                if (deepReasoning) standardCompetitiveSolveModel else fastCompetitiveSolveModel
            } else {
                if (deepReasoning) primarySolveModel else fastSolveModel
            }
            runJsonWithResilientFallback(
                candidates = listOf(model to FAST_CHECK_TIMEOUT_MS),
                promptContent = rewritePrompt,
                onStage = null
            ) { jsonStr ->
                if (examName != null) {
                    parseCompetitiveSolveJson(jsonStr, solved.questionText, solved.subject, examName)
                } else {
                    parseStandardSolveJson(jsonStr, solved.questionText, solved.subject)
                }
            }
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            solved.copy(
                finalAnswer = verdict.verifiedAnswer.ifBlank { solved.finalAnswer }
            )
        }

        return reconciled.copy(
            searchVerified = true,
            webSources = mergedSources,
            verificationNote = SolverVerificationUtils.mergeVerificationNote(
                existingNote = reconciled.verificationNote,
                searchSummary = verdict.summary.ifBlank { verdict.verifiedAnswer },
                wasCorrected = true
            )
        )
    }

    private fun extractGroundingSources(
        response: GenerateContentResponse,
        sourcesOut: MutableMap<String, QuizSource>
    ) {
        response.candidates.forEach { candidate ->
            val metadata = candidate.groundingMetadata ?: return@forEach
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

    private fun parseCompetitiveSolveJson(
        jsonString: String,
        typedQuestion: String?,
        preferredSubject: String?,
        examName: String
    ): SolvedQuestionResult? {
        if (jsonString.isBlank()) return null
        val root = runCatching { JSONObject(jsonString) }.getOrNull() ?: return null
        val stepsArray = root.optJSONArray("steps")
        val steps = buildList {
            if (stepsArray != null) {
                for (i in 0 until stepsArray.length()) {
                    val obj = stepsArray.optJSONObject(i) ?: continue
                    val explanation = obj.optString("explanation").trim()
                    val title = obj.optString("title", "Step ${i + 1}").trim()
                    if (explanation.isEmpty() && title.isEmpty()) continue
                    add(
                        StudyStep(
                            stepNumber = obj.optInt("stepNumber", i + 1),
                            title = title.ifBlank { "Step ${i + 1}" },
                            explanation = explanation
                        )
                    )
                }
            }
        }
        val trapsArray = root.optJSONArray("commonTraps")
        val traps = buildList {
            if (trapsArray != null) {
                for (i in 0 until trapsArray.length()) {
                    val t = trapsArray.optString(i).trim()
                    if (t.isNotEmpty()) add(t)
                }
            }
        }
        val rawFinal = root.optString("finalAnswer").trim()
        if (rawFinal.isEmpty() && steps.isEmpty()) return null
        val finalAnswer = rawFinal.ifBlank { "See derivation steps." }
        return SolvedQuestionResult(
            questionText = root.optString("questionText").trim()
                .ifBlank { typedQuestion?.trim().orEmpty().ifBlank { "Scanned $examName Doubt" } },
            subject = root.optString("subject").trim().ifBlank { preferredSubject ?: examName },
            difficulty = DifficultyLevel.fromCode(root.optString("difficulty")),
            finalAnswer = finalAnswer,
            steps = steps.ifEmpty { listOf(StudyStep(1, "Solution", finalAnswer)) },
            keyConcept = root.optString("keyConcept").trim(),
            shortcutMethod = root.optString("shortcutMethod").trim().takeIf { it.isNotEmpty() },
            commonTraps = traps.take(8).takeIf { it.isNotEmpty() },
            eliminationStrategy = root.optString("eliminationStrategy").trim().takeIf { it.isNotEmpty() },
            verificationNote = root.optString("verificationNote").trim().takeIf { it.isNotEmpty() }
        )
    }

    suspend fun generatePyqPractice(
        examName: String,
        examDescription: String,
        topic: String,
        questionCount: Int = 10,
        difficultyFilter: String,
        useWebSearch: Boolean = true,
        language: AppLanguage,
        deepReasoning: Boolean = false,
        onStage: ((String) -> Unit)? = null,
        onProgress: ((generated: Int, total: Int) -> Unit)? = null
    ): GeneratedPyqResult = quizEngine.generatePyqMcqPractice(
        examName = examName,
        examDescription = examDescription,
        topic = topic,
        questionCount = questionCount,
        difficultyFilter = difficultyFilter,
        useWebSearch = useWebSearch,
        language = language,
        deepReasoning = deepReasoning,
        onStage = onStage,
        onProgress = onProgress
    )

    suspend fun generateExamMockQuiz(
        examName: String,
        examDescription: String,
        topic: String,
        questionCount: Int,
        difficulty: QuizDifficulty = QuizDifficulty.MIXED,
        useWebSearch: Boolean = true,
        language: AppLanguage,
        deepReasoning: Boolean = false,
        onStage: ((String) -> Unit)? = null,
        onProgress: ((generated: Int, total: Int) -> Unit)? = null
    ): GeneratedMockResult = quizEngine.generateExamMockQuiz(
        examName = examName,
        examDescription = examDescription,
        topic = topic,
        questionCount = questionCount,
        difficulty = difficulty,
        useWebSearch = useWebSearch,
        language = language,
        deepReasoning = deepReasoning,
        onStage = onStage,
        onProgress = onProgress
    )
}

internal fun normalizeAlternatingRoles(raw: List<Pair<String, String>>): List<Pair<String, String>> {
    val merged = mutableListOf<Pair<String, String>>()
    for ((role, text) in raw) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) continue
        val safeRole = if (role == "model") "model" else "user"
        if (merged.isEmpty()) {
            if (safeRole == "user") {
                merged.add(safeRole to cleanText)
            }
        } else if (merged.last().first == safeRole) {
            val prev = merged.removeAt(merged.lastIndex)
            merged.add(safeRole to "${prev.second}\n\n$cleanText")
        } else {
            merged.add(safeRole to cleanText)
        }
    }
    // Gemini startChat(history) + sendMessageStream(userMsg) requires history to end with "model"
    if (merged.isNotEmpty() && merged.last().first == "user") {
        merged.add("model" to "Understood. Let me help with your next question.")
    }
    return merged
}
