package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.model.AppLanguage
import com.example.model.ExtractedLineQuestion
import com.example.model.PageExtractionAiResult
import com.example.model.PageExtractorProgress
import com.example.model.PageExtractorStage
import com.example.model.PageQuestionCategory
import com.example.util.BitmapUtils
import com.example.util.PageQuestionUtils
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

private const val TAG = "GeminiPageQuestionRepo"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"

private const val PRIMARY_TIMEOUT_MS = 30_000L
private const val FALLBACK_TIMEOUT_MS = 24_000L

class GeminiPageQuestionRepository {

    private val systemPrompt = content {
        text(
            "You are GyanPath Competitive Exam Line-by-Line Question Architect for NEET, JEE, UPSC, MHT-CET, and NCERT textbooks. " +
                "Given an image of a single textbook page, you MUST read every single printed section carefully from top to bottom—" +
                "every definition, exception clause ('only', 'except', 'always', 'never'), numerical value, chemical reaction, " +
                "table entry, italicized species/law, bold highlight, and diagram caption/label. " +
                "Turn EVERY high-value sentence/statement into a sharp competitive-exam question anchored to the exact quoted textbook line. " +
                "Include a strong mix of direct MCQs (MCQ), examiner wording/exception traps (TRAP_ALERT), and Assertion-Reason pairs (ASSERTION_REASON). " +
                "Use readable Unicode math symbols (x², √, π, Δ, θ, →, ≤, ≥, μ, λ, ∝) without raw LaTeX backslashes."
        )
    }

    private val extractionSchema = Schema.obj(
        properties = mapOf(
            "detectedTitle" to Schema.string(description = "Detected chapter/topic or page heading."),
            "detectedSubject" to Schema.string(description = "Academic subject e.g. Biology, Chemistry, Physics, Polity."),
            "pageSummary" to Schema.string(description = "Concise 2-3 sentence summary of what this textbook page teaches."),
            "questions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(),
                        "lineNumber" to Schema.integer(description = "Sequential 1-based line/statement number top to bottom."),
                        "pageSection" to Schema.string(description = "Location cue e.g. Para 1, Table 2.1, Diagram Caption, Key Note."),
                        "quotedLine" to Schema.string(description = "Exact or faithfully transcribed sentence/fact from that line of the page."),
                        "category" to Schema.enumeration(listOf("MCQ", "TRAP_ALERT", "ASSERTION_REASON")),
                        "questionText" to Schema.string(
                            description = "Exam-level MCQ stem. For ASSERTION_REASON format cleanly as 'Assertion (A): ...\\nReason (R): ...'"
                        ),
                        "options" to Schema.array(
                            items = Schema.string(),
                            description = "Exactly 4 distinct plausible options without A/B/C/D letter prefixes."
                        ),
                        "correctIndex" to Schema.integer(description = "0-based index (0..3) of the single correct option."),
                        "hint" to Schema.string(description = "Short 1-sentence solving cue."),
                        "trapNote" to Schema.string(description = "Specific examiner trap, inverted keyword, or wrong-option warning for this line."),
                        "explanation" to Schema.string(description = "Clear 2-3 sentence concept explanation proving the correct option."),
                        "highYield" to Schema.boolean(description = "True if frequently tested in NEET/JEE/competitive exams.")
                    ),
                    optionalProperties = listOf("hint", "highYield")
                ),
                description = "Comprehensive list (12 to 28 items when page is text-dense) covering every testable line top to bottom."
            )
        )
    )

    private fun createModel(modelName: String, deepThinking: Boolean): GenerativeModel {
        // CRITICAL: Never set ThinkingLevel.MINIMAL on gemini-4-hydrogen (causes HTTP 400).
        val level = when {
            modelName == PRIMARY_MODEL && deepThinking -> ThinkingLevel.LOW
            modelName == PRIMARY_MODEL -> ThinkingLevel.LOW
            else -> ThinkingLevel.LOW
        }
        return DirectGemini.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                temperature = if (deepThinking) 0.2f else 0.3f
                maxOutputTokens = 8192
                responseMimeType = "application/json"
                responseSchema = extractionSchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )
    }

    suspend fun extractQuestionsFromPage(
        bitmap: Bitmap,
        examTrack: String,
        titleHint: String,
        subjectHint: String,
        sourceLabel: String,
        language: AppLanguage,
        deepReasoning: Boolean,
        onProgress: (PageExtractorProgress) -> Unit = {},
    ): PageExtractionAiResult = withContext(Dispatchers.IO) {
        onProgress(PageExtractorProgress(PageExtractorStage.PREPARING_PAGE, sourceLabel))

        val jpegBytes = BitmapUtils.prepareForOcrJpeg(
            bitmap = bitmap,
            maxDimension = 1600,
            quality = 82,
            enhanceContrast = true
        )

        onProgress(PageExtractorProgress(PageExtractorStage.SCANNING_LINES, examTrack))

        val prompt = buildPrompt(
            examTrack = examTrack,
            titleHint = titleHint,
            subjectHint = subjectHint,
            language = language
        )
        val inputContent = content {
            inlineData(jpegBytes, "image/jpeg")
            text(prompt)
        }

        val candidates = if (deepReasoning) {
            listOf(
                Triple(createModel(PRIMARY_MODEL, true), PRIMARY_TIMEOUT_MS, "Deep-$PRIMARY_MODEL"),
                Triple(createModel(FALLBACK_MODEL, false), FALLBACK_TIMEOUT_MS, "Balanced-$FALLBACK_MODEL")
            )
        } else {
            listOf(
                Triple(createModel(FALLBACK_MODEL, false), FALLBACK_TIMEOUT_MS, "Balanced-$FALLBACK_MODEL"),
                Triple(createModel(PRIMARY_MODEL, false), PRIMARY_TIMEOUT_MS, "Backup-$PRIMARY_MODEL")
            )
        }

        var lastError: Throwable? = null
        for ((model, timeoutMs, label) in candidates) {
            currentCoroutineContext().ensureActive()
            val buffer = StringBuilder()
            try {
                withTimeout(timeoutMs) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                        buffer.setLength(0)
                        model.generateContentStream(inputContent).collect { chunk ->
                            val text = chunk.text.orEmpty()
                            if (text.isNotEmpty()) buffer.append(text)
                        }
                    }
                }
                parseExtractionJson(
                    rawText = buffer.toString(),
                    fallbackTitle = titleHint.ifBlank { sourceLabel },
                    fallbackSubject = subjectHint,
                    language = language
                )?.let { return@withContext it }

                // Fallback non-streaming attempt on same model if stream JSON was empty/incomplete
                val directText = withTimeout(timeoutMs) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                        model.generateContent(inputContent).text.orEmpty()
                    }
                }
                parseExtractionJson(
                    rawText = directText,
                    fallbackTitle = titleHint.ifBlank { sourceLabel },
                    fallbackSubject = subjectHint,
                    language = language
                )?.let { return@withContext it }
                lastError = IllegalStateException("AI returned incomplete page questions for $label.")
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    Log.w(TAG, "Page extraction timed out on $label (chars=${buffer.length})")
                    parseExtractionJson(
                        rawText = buffer.toString(),
                        fallbackTitle = titleHint.ifBlank { sourceLabel },
                        fallbackSubject = subjectHint,
                        language = language
                    )?.let { return@withContext it }
                    lastError = e
                } else {
                    throw e
                }
            } catch (e: Exception) {
                if (isNonTransientAuthError(e)) throw e
                Log.w(TAG, "Page extraction failed on $label: ${e.message}")
                parseExtractionJson(
                    rawText = buffer.toString(),
                    fallbackTitle = titleHint.ifBlank { sourceLabel },
                    fallbackSubject = subjectHint,
                    language = language
                )?.let { return@withContext it }
                lastError = e
            }
            delay(250L)
        }

        throw (lastError ?: IllegalStateException("Could not extract questions from this textbook page. Please retry."))
    }

    private fun buildPrompt(
        examTrack: String,
        titleHint: String,
        subjectHint: String,
        language: AppLanguage,
    ): String = buildString {
        appendLine("Analyze this uploaded textbook page carefully LINE BY LINE for $examTrack.")
        if (titleHint.isNotBlank()) appendLine("Topic / Page Hint: $titleHint")
        if (subjectHint.isNotBlank()) appendLine("Subject Hint: $subjectHint")
        appendLine("Output Language: ${language.promptName}")
        appendLine()
        appendLine("Strict Extraction Rules:")
        appendLine("1. Scan the page top to bottom and cover EVERY informative sentence, bold term, constant, reaction, table row, exception, and diagram label—do not skip small lines or margin boxes.")
        appendLine("2. Produce 12 to 28 high-quality expected questions (proportional to the page's content density, up to 30 max) in sequential lineNumber order.")
        appendLine("3. Mix all three categories: direct conceptual/numerical MCQs ('MCQ'), subtle keyword/exception traps ('TRAP_ALERT'), and statement-pair 'ASSERTION_REASON' questions.")
        appendLine("4. For EVERY question:")
        appendLine("   - Quote the exact line/phrase from the page in `quotedLine` (keep original scientific terms accurate; translate stems/options/explanations into ${language.promptName}).")
        appendLine("   - Provide 4 distinct options (A-D without letter prefixes) and accurate `correctIndex` (0..3).")
        appendLine("   - Explain the exact examiner trap in `trapNote` and clear reasoning in `explanation`.")
        appendLine("Return strictly valid JSON matching the schema.")
    }

    private fun parseExtractionJson(
        rawText: String,
        fallbackTitle: String,
        fallbackSubject: String,
        language: AppLanguage,
    ): PageExtractionAiResult? {
        val repaired = repairJsonObject(rawText) ?: return null
        val root = runCatching { JSONObject(repaired) }.getOrNull() ?: return null
        val questionsArr = root.optJSONArray("questions") ?: return null
        if (questionsArr.length() == 0) return null

        val parsedQuestions = buildList {
            for (i in 0 until questionsArr.length()) {
                val obj = questionsArr.optJSONObject(i) ?: continue
                val stem = obj.optString("questionText").trim()
                if (stem.isBlank()) continue
                val category = PageQuestionCategory.fromCode(obj.optString("category"))
                val rawOptions = parseStringList(obj.optJSONArray("options"))
                val rawCorrect = obj.optInt("correctIndex", 0)
                val (options, safeCorrect) = PageQuestionUtils.normalizeOptionsAndIndex(
                    rawOptions = rawOptions,
                    rawCorrectIndex = rawCorrect,
                    category = category
                )
                val quoted = obj.optString("quotedLine").trim()
                    .ifBlank { stem.take(120) }
                val lineNum = obj.optInt("lineNumber", i + 1).coerceIn(1, 200)
                val section = obj.optString("pageSection").trim()
                    .ifBlank { "Line $lineNum" }

                add(
                    ExtractedLineQuestion(
                        id = obj.optString("id").trim().ifBlank { "lq_${i + 1}" }.take(36),
                        lineNumber = lineNum,
                        pageSection = section.take(80),
                        quotedLine = quoted.take(400),
                        category = category.code,
                        questionText = stem.take(1200),
                        options = options,
                        correctIndex = safeCorrect,
                        hint = obj.optString("hint").trim().take(280),
                        trapNote = obj.optString("trapNote").trim()
                            .ifBlank { "Watch closely for exact conditions and units in this line." }
                            .take(450),
                        explanation = obj.optString("explanation").trim()
                            .ifBlank { "Directly derived from the stated textbook line." }
                            .take(1200),
                        highYield = obj.optBoolean("highYield", true)
                    )
                )
                if (size >= 40) break
            }
        }
        if (parsedQuestions.isEmpty()) return null

        val detectedTitle = root.optString("detectedTitle").trim()
            .ifBlank { fallbackTitle.trim().ifBlank { "Textbook Page Analysis" } }
            .take(140)
        val detectedSubject = root.optString("detectedSubject").trim()
            .ifBlank { fallbackSubject.trim().ifBlank { "Science" } }
            .take(60)
        val summary = root.optString("pageSummary").trim()
            .ifBlank {
                when (language) {
                    AppLanguage.HI -> "$detectedTitle पृष्ठ से ${parsedQuestions.size} संभावित परीक्षा प्रश्न।"
                    AppLanguage.MR -> "$detectedTitle पानातून ${parsedQuestions.size} संभाव्य परीक्षा प्रश्न."
                    AppLanguage.EN -> "${parsedQuestions.size} expected exam questions mapped line-by-line from $detectedTitle."
                }
            }
            .take(1000)

        return PageExtractionAiResult(
            detectedTitle = detectedTitle,
            detectedSubject = detectedSubject,
            pageSummary = summary,
            questions = parsedQuestions
        )
    }

    private fun parseStringList(arr: JSONArray?): List<String> = buildList {
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotBlank()) add(item)
            }
        }
    }

    private fun repairJsonObject(rawText: String): String? {
        val cleaned = rawText
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        if (start < 0) return null
        val sub = cleaned.substring(start)
        if (runCatching { JSONObject(sub) }.isSuccess) return sub

        val trimmedTail = sub.trimEnd(',', ' ', '\n', '\r', '\t')
        val stack = ArrayDeque<Char>()
        var inString = false
        var escape = false
        for (ch in trimmedTail) {
            if (escape) {
                escape = false
                continue
            }
            if (ch == '\\' && inString) {
                escape = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                when (ch) {
                    '{' -> stack.addLast('}')
                    '[' -> stack.addLast(']')
                    '}', ']' -> if (stack.lastOrNull() == ch) stack.removeLast()
                }
            }
        }
        val repaired = buildString {
            append(trimmedTail)
            if (inString) append('"')
            while (stack.isNotEmpty()) append(stack.removeLast())
        }
        return if (runCatching { JSONObject(repaired) }.isSuccess) repaired else null
    }

    private fun isNonTransientAuthError(e: Exception): Boolean =
        FirebaseAiSupport.isNonRetryableClientOrAuthError(e)
}
