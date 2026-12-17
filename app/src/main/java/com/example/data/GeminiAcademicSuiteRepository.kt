package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.model.AnswerEvaluation
import com.example.model.AppLanguage
import com.example.model.CurrentAffairItem
import com.example.model.CurrentAffairsQuizQuestion
import com.example.model.DailyCurrentAffairsDigest
import com.example.model.DifficultyLevel
import com.example.model.FlashcardItem
import com.example.model.GeneratedFlashcardDraft
import com.example.model.MistakeCaptureCandidate
import com.example.model.MockTestQuestion
import com.example.model.PracticeBankQuestion
import com.example.model.QuizDifficulty
import com.example.model.QuizSource
import com.example.model.RubricCriterionGrade
import com.example.model.StudyPlan
import com.example.model.StudyPlanSlot
import com.example.model.TutorChatMessage
import com.example.model.TutorStyleMode
import com.example.model.TutorTurnResult
import com.example.util.AcademicSuiteLogic
import com.example.util.BitmapUtils
import com.example.util.PaperAnalysisUtils
import com.example.ai.Content
import com.example.ai.DirectGemini
import com.example.ai.GenerateContentResponse
import com.example.ai.GenerativeModel
import com.example.ai.Schema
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

private const val SUITE_TAG = "GeminiAcademicSuite"
private const val SUITE_PRIMARY_MODEL = "gemini-4-hydrogen"
private const val SUITE_FAST_MODEL = "gemini-3.5-flash-lite"

class GeminiAcademicSuiteRepository {

    private fun languageDirective(language: AppLanguage): String = when (language) {
        AppLanguage.EN -> "Simple, encouraging, clear English."
        AppLanguage.HI -> "सरल और स्पष्ट हिंदी (Devanagari script, easy student-friendly vocabulary; keep standard formulas/symbols clear)."
        AppLanguage.MR -> "सोपी आणि स्पष्ट मराठी (Devanagari script, student-friendly vocabulary; keep standard formulas/symbols clear)."
    }

    private suspend fun <T> runWithFallback(
        primaryTimeoutMs: Long = 20_000L,
        fallbackTimeoutMs: Long = 20_000L,
        primaryBlock: suspend () -> T,
        fallbackBlock: suspend () -> T
    ): T {
        return try {
            FirebaseAiSupport.executeWithAppCheckRefresh(SUITE_TAG) {
                withTimeout(primaryTimeoutMs) { primaryBlock() }
            }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                Log.w(SUITE_TAG, "Primary call timed out after ${primaryTimeoutMs}ms; trying backup model")
                FirebaseAiSupport.executeWithAppCheckRefresh(SUITE_TAG) {
                    withTimeout(fallbackTimeoutMs) { fallbackBlock() }
                }
            } else {
                throw e
            }
        } catch (e: Exception) {
            if (FirebaseAiSupport.isNonRetryableClientOrAuthError(e)) throw e
            Log.w(SUITE_TAG, "Primary call failed, trying backup model: ${e.message}")
            FirebaseAiSupport.executeWithAppCheckRefresh(SUITE_TAG) {
                withTimeout(fallbackTimeoutMs) { fallbackBlock() }
            }
        }
    }

    private fun extractCleanJson(raw: String): JSONObject {
        val repaired = PaperAnalysisUtils.extractAndRepairJsonObject(raw)
        if (repaired.startsWith("{")) {
            return JSONObject(repaired)
        }
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        val candidate = if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
        return JSONObject(candidate)
    }

    private suspend fun collectStreamResult(
        flow: Flow<GenerateContentResponse>
    ): Pair<String, List<QuizSource>> {
        val sb = StringBuilder()
        val sources = LinkedHashMap<String, QuizSource>()
        flow.collect { chunk ->
            chunk.text?.let { sb.append(it) }
            extractGroundingSources(chunk).forEach { src ->
                sources.putIfAbsent(src.url, src)
            }
        }
        val text = sb.toString().trim()
        if (text.isEmpty() && sources.isEmpty()) {
            throw IllegalStateException("AI returned an empty stream response.")
        }
        return text to sources.values.take(8)
    }

    private suspend fun streamJsonWithFallback(
        primaryTimeoutMs: Long = 26_000L,
        fallbackTimeoutMs: Long = 24_000L,
        primaryModel: GenerativeModel,
        fallbackModel: GenerativeModel,
        prompt: String
    ): JSONObject {
        return runWithFallback(
            primaryTimeoutMs = primaryTimeoutMs,
            fallbackTimeoutMs = fallbackTimeoutMs,
            primaryBlock = {
                val (text, _) = collectStreamResult(primaryModel.generateContentStream(prompt))
                extractCleanJson(text)
            },
            fallbackBlock = {
                val (text, _) = collectStreamResult(fallbackModel.generateContentStream(prompt))
                extractCleanJson(text)
            }
        )
    }

    private fun safeUrl(url: String?): String? {
        val trimmed = url?.trim()?.take(500) ?: return null
        if (trimmed.length >= 10 && (trimmed.startsWith("https://") || trimmed.startsWith("http://"))) {
            return trimmed
        }
        return null
    }

    private fun extractGroundingSources(response: GenerateContentResponse): List<QuizSource> {
        val rawChunks = response.candidates.firstOrNull()?.groundingMetadata?.groundingChunks.orEmpty()
        return rawChunks.mapNotNull { chunk ->
            val web = chunk.web ?: return@mapNotNull null
            val url = safeUrl(web.uri) ?: return@mapNotNull null
            val domain = runCatching { java.net.URI(url).host.orEmpty().removePrefix("www.") }.getOrDefault("")
            QuizSource(
                title = web.title?.trim()?.take(140).orEmpty().ifBlank { domain.ifBlank { "Source" } },
                url = url,
                domain = domain
            )
        }.distinctBy { it.url }.take(8)
    }

    // =========================================================================
    // 1. AI Personal Tutor (Text + Optional Photo, Live Word-by-Word Streaming)
    // =========================================================================

    private fun tutorStreamingModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        DirectGemini.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.35f
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    suspend fun askPersonalTutor(
        question: String,
        history: List<TutorChatMessage>,
        language: AppLanguage,
        examTrack: String,
        styleMode: TutorStyleMode,
        attachedImage: Bitmap? = null
    ): TutorTurnResult = askPersonalTutorStreaming(
        question = question,
        history = history,
        language = language,
        examTrack = examTrack,
        styleMode = styleMode,
        attachedImage = attachedImage,
        onPartialReply = {}
    )

    suspend fun askPersonalTutorStreaming(
        question: String,
        history: List<TutorChatMessage>,
        language: AppLanguage,
        examTrack: String,
        styleMode: TutorStyleMode,
        attachedImage: Bitmap? = null,
        onPartialReply: (String) -> Unit
    ): TutorTurnResult = withContext(Dispatchers.IO) {
        val stylePrompt = when (styleMode) {
            TutorStyleMode.SIMPLE_STEPS -> "Explain like a patient 1-on-1 home tutor using intuition and short clear numbered steps."
            TutorStyleMode.EXAM_TOPPER -> "Explain with exam-oriented precision, common trap alerts, and speed shortcuts for $examTrack."
            TutorStyleMode.CONCEPT_FIRST -> "Build the foundational 'why' from first principles before showing calculations."
        }
        val recentHistory = history.takeLast(6).joinToString("\n") { msg ->
            val role = if (msg.fromUser) "Student" else "Tutor"
            "$role: ${msg.text.take(360)}"
        }
        val scaledImage: Bitmap? = attachedImage?.let { BitmapUtils.normalizeBitmap(it) }

        val promptText = buildString {
            appendLine("You are GyanPath Personal AI Tutor.")
            appendLine("Target Exam / Class: $examTrack")
            appendLine("Output Language: ${languageDirective(language)}")
            appendLine("Teaching Style: $stylePrompt")
            appendLine("Formatting rules:")
            appendLine("- Write directly in clean, student-friendly plain text (do NOT output JSON or code fences).")
            appendLine("- Use readable math symbols (x², √, ×, ÷, ±, π, θ, Δ, →, ∫) without raw LaTeX backslashes.")
            appendLine("- Break the solution into clear short paragraphs or numbered steps (1., 2., 3.) ending with the final answer.")
            appendLine("- If a key formula or rule applies, add one final line starting strictly with: Key Formula: <formula or rule>")
            appendLine("- Add one very last line starting strictly with: Subject: <short subject name>")
            if (recentHistory.isNotBlank()) {
                appendLine("\nRecent conversation:")
                appendLine(recentHistory)
            }
            appendLine("\nStudent's current doubt:")
            appendLine(question.trim().ifBlank { "Please explain the question shown in the attached photo step by step." })
        }

        val inputContent: Content = content {
            if (scaledImage != null) image(scaledImage)
            text(promptText)
        }

        val modelPlans = listOf(
            Triple(SUITE_FAST_MODEL, ThinkingLevel.LOW, 22_000L),
            Triple(SUITE_PRIMARY_MODEL, ThinkingLevel.LOW, 24_000L)
        )

        var lastError: Throwable? = null
        for ((modelName, level, timeoutMs) in modelPlans) {
            currentCoroutineContext().ensureActive()
            val streamed = StringBuilder()
            val model = tutorStreamingModel(modelName, level)
            try {
                withTimeout(timeoutMs) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(SUITE_TAG) {
                        model.generateContentStream(inputContent).collect { chunk ->
                            val delta = chunk.text.orEmpty()
                            if (delta.isNotEmpty()) {
                                streamed.append(delta)
                                onPartialReply(formatLiveTutorPreview(streamed.toString()))
                            }
                        }
                    }
                }
                val finalRaw = streamed.toString().trim()
                if (finalRaw.isNotEmpty()) {
                    return@withContext parseTutorStreamOutput(finalRaw, examTrack)
                }

                // Fallback non-streaming call on same model if SSE stream returned empty text
                val directText = withTimeout(16_000L) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(SUITE_TAG) {
                        model.generateContent(inputContent).text.orEmpty().trim()
                    }
                }
                if (directText.isNotEmpty()) {
                    onPartialReply(formatLiveTutorPreview(directText))
                    return@withContext parseTutorStreamOutput(directText, examTrack)
                }
                lastError = IllegalStateException("AI Tutor returned an empty reply.")
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    val partial = streamed.toString().trim()
                    if (partial.length >= 48) {
                        return@withContext parseTutorStreamOutput(partial, examTrack)
                    }
                    Log.w(SUITE_TAG, "Tutor stream timed out on $modelName; trying next model")
                    lastError = e
                } else {
                    throw e
                }
            } catch (e: Exception) {
                if (FirebaseAiSupport.isNonRetryableClientOrAuthError(e)) throw e
                val partial = streamed.toString().trim()
                if (partial.length >= 60) {
                    return@withContext parseTutorStreamOutput(partial, examTrack)
                }
                Log.w(SUITE_TAG, "Tutor stream failed on $modelName (${e.message}); trying backup")
                lastError = e
            }
        }

        throw (lastError ?: IllegalStateException("Could not reach AI Tutor right now. Please tap Retry."))
    }

    // =========================================================================
    // 2. AI Question Generator (Unlimited Deduplicated Batches)
    // =========================================================================

    private val questionGenSchema = Schema.obj(
        properties = mapOf(
            "questions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "question" to Schema.string(),
                        "options" to Schema.array(items = Schema.string()),
                        "correctIndex" to Schema.integer(),
                        "explanation" to Schema.string(),
                        "hint" to Schema.string()
                    )
                )
            )
        )
    )

    private fun questionGenModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        DirectGemini.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = questionGenSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private fun normalizeQuestionStem(text: String): String =
        text.lowercase()
            .replace(Regex("[^a-z0-9\\u0900-\\u097f]+"), " ")
            .trim()
            .take(90)

    suspend fun generatePracticeQuestions(
        subject: String,
        chapter: String,
        examTrack: String,
        difficulty: QuizDifficulty,
        count: Int,
        language: AppLanguage,
        existingQuestions: List<String>
    ): List<PracticeBankQuestion> = generatePracticeQuestionsStreamed(
        subject = subject,
        chapter = chapter,
        examTrack = examTrack,
        difficulty = difficulty,
        count = count,
        language = language,
        existingQuestions = existingQuestions,
        onBatch = {}
    )

    suspend fun generatePracticeQuestionsStreamed(
        subject: String,
        chapter: String,
        examTrack: String,
        difficulty: QuizDifficulty,
        count: Int,
        language: AppLanguage,
        existingQuestions: List<String>,
        onBatch: suspend (List<PracticeBankQuestion>) -> Unit,
        onProgress: suspend (generated: Int, target: Int) -> Unit = { _, _ -> }
    ): List<PracticeBankQuestion> = withContext(Dispatchers.IO) {
        val target = AcademicSuiteLogic.clampQuestionGenCount(count)
        val batchSizes = AcademicSuiteLogic.planQuestionGenWaveSizes(targetCount = target, maxPerBatch = 15)
        val mappedDiff = when (difficulty) {
            QuizDifficulty.EASY -> DifficultyLevel.EASY
            QuizDifficulty.HARD -> DifficultyLevel.HARD
            else -> DifficultyLevel.MEDIUM
        }

        val stateMutex = Mutex()
        val emitMutex = Mutex()
        val seenStems = LinkedHashSet<String>().apply {
            existingQuestions.forEach { q ->
                val norm = normalizeQuestionStem(q)
                if (norm.isNotBlank()) add(norm)
            }
        }
        val collected = mutableListOf<PracticeBankQuestion>()
        var lastError: Exception? = null

        val diversityAngles = listOf(
            "Focus on core principles, definitions, and fundamental laws.",
            "Focus on numerical problem-solving, calculations, and unit analysis.",
            "Focus on conceptual traps, edge cases, and statement-based variations.",
            "Focus on multi-concept synthesis and previous-year exam style questions.",
            "Focus on graphical, tabular, or experimental/real-world applications.",
            "Focus on tricky exceptions, limiting cases, and reverse-reasoning questions."
        )

        suspend fun runBatch(batchSize: Int, batchIndex: Int): List<PracticeBankQuestion> {
            val avoidList = stateMutex.withLock {
                (existingQuestions + collected.map { it.question })
                    .takeLast(14)
                    .joinToString("\n") { "- ${it.take(110)}" }
            }
            val angle = diversityAngles[batchIndex % diversityAngles.size]
            val prompt = buildString {
                appendLine("Generate $batchSize unique, exam-grade 4-option MCQs (Batch #${batchIndex + 1}).")
                appendLine("Subject: $subject")
                appendLine("Chapter / Topic: ${chapter.ifBlank { subject }}")
                appendLine("Exam Track: $examTrack (up to 2026 pattern)")
                appendLine("Difficulty: ${difficulty.name} (${difficulty.promptGuidance})")
                appendLine("Language: ${languageDirective(language)}")
                appendLine("Question Angle: $angle")
                if (avoidList.isNotBlank()) {
                    appendLine("Do NOT repeat or paraphrase any of these already-generated stems:\n$avoidList")
                }
                appendLine("Each question must have 4 distinct options (indices 0..3), accurate correctIndex, a 1-line hint, and a crisp 1-2 sentence verified explanation.")
            }

            val json = streamJsonWithFallback(
                primaryTimeoutMs = 24_000L,
                fallbackTimeoutMs = 28_000L,
                primaryModel = questionGenModel(SUITE_FAST_MODEL, ThinkingLevel.MINIMAL),
                fallbackModel = questionGenModel(SUITE_PRIMARY_MODEL, ThinkingLevel.LOW),
                prompt = prompt
            )
            return parsePracticeQuestionsJson(json, subject, chapter, mappedDiff)
        }

        suspend fun registerAndEmit(rawBatch: List<PracticeBankQuestion>) {
            if (rawBatch.isEmpty()) return
            val accepted = stateMutex.withLock {
                val unique = mutableListOf<PracticeBankQuestion>()
                for (q in rawBatch) {
                    if (collected.size >= target) break
                    val norm = normalizeQuestionStem(q.question)
                    if (norm.isNotBlank() && seenStems.add(norm)) {
                        collected.add(q)
                        unique.add(q)
                    }
                }
                unique
            }
            if (accepted.isNotEmpty()) {
                val totalNow = stateMutex.withLock { collected.size }
                emitMutex.withLock {
                    onBatch(accepted)
                    onProgress(totalNow, target)
                }
            }
        }

        // Run planned batches in concurrent waves of 3 so Wave 1 streams to UI immediately
        val waves = batchSizes.chunked(3)
        var globalBatchIdx = 0
        for (wave in waves) {
            currentCoroutineContext().ensureActive()
            val alreadyDone = stateMutex.withLock { collected.size >= target }
            if (alreadyDone) break

            val startIdx = globalBatchIdx
            globalBatchIdx += wave.size
            coroutineScope {
                wave.mapIndexed { offset, size ->
                    async {
                        try {
                            val batch = runBatch(size, startIdx + offset)
                            registerAndEmit(batch)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (FirebaseAiSupport.isNonRetryableClientOrAuthError(e)) throw e
                            lastError = e
                            Log.w(SUITE_TAG, "QGen batch ${startIdx + offset + 1} failed: ${e.message}")
                        }
                    }
                }.awaitAll()
            }
        }

        // Up to 2 lightweight top-up rounds if deduplication or a transient hiccup left a deficit
        var topUpRound = 0
        while (topUpRound < 2) {
            currentCoroutineContext().ensureActive()
            val deficit = stateMutex.withLock { target - collected.size }
            if (deficit <= 0) break
            topUpRound++
            try {
                val batch = runBatch(deficit.coerceAtMost(15), globalBatchIdx++)
                registerAndEmit(batch)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (FirebaseAiSupport.isNonRetryableClientOrAuthError(e)) throw e
                lastError = e
                Log.w(SUITE_TAG, "QGen top-up round $topUpRound failed: ${e.message}")
                break
            }
        }

        val finalQuestions = stateMutex.withLock { collected.toList() }
        if (finalQuestions.isEmpty()) {
            throw (lastError ?: IllegalStateException("Could not generate questions. Please retry."))
        }
        finalQuestions
    }

    private fun parsePracticeQuestionsJson(
        json: JSONObject,
        subject: String,
        chapter: String,
        mappedDiff: DifficultyLevel
    ): List<PracticeBankQuestion> {
        val arr = json.optJSONArray("questions") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val qText = obj.optString("question").trim()
                val optsArr = obj.optJSONArray("options") ?: continue
                val opts = buildList {
                    for (j in 0 until optsArr.length()) {
                        optsArr.optString(j).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }.take(4)
                if (qText.isNotBlank() && opts.size >= 2) {
                    val paddedOpts = if (opts.size < 4) opts + List(4 - opts.size) { "Option ${opts.size + it + 1}" } else opts
                    add(
                        PracticeBankQuestion(
                            id = UUID.randomUUID().toString().take(8),
                            question = qText,
                            options = paddedOpts,
                            correctIndex = obj.optInt("correctIndex", 0).coerceIn(0, 3),
                            explanation = obj.optString("explanation").trim().ifBlank { "Check the formula step by step." },
                            hint = obj.optString("hint").trim(),
                            difficulty = mappedDiff,
                            subject = subject,
                            chapter = chapter
                        )
                    )
                }
            }
        }
    }

    // =========================================================================
    // 3. Smart Study Planner
    // =========================================================================

    private val studyPlanSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(),
            "strategyOverview" to Schema.string(),
            "tasks" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "dayLabel" to Schema.string(),
                        "timeSlot" to Schema.string(),
                        "subject" to Schema.string(),
                        "topic" to Schema.string(),
                        "activityType" to Schema.enumeration(listOf("CONCEPT", "PRACTICE", "REVISION", "MOCK")),
                        "durationMinutes" to Schema.integer(),
                        "priority" to Schema.enumeration(listOf("HIGH", "MEDIUM", "LOW"))
                    )
                )
            )
        )
    )

    private fun studyPlanModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        DirectGemini.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = studyPlanSchema
                maxOutputTokens = 6144
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    suspend fun generateSmartStudyPlan(
        userId: String,
        examTrack: String,
        examDateLabel: String,
        daysRemaining: Int,
        dailyHours: Int,
        weakAreas: List<String>,
        language: AppLanguage
    ): StudyPlan = withContext(Dispatchers.IO) {
        val safeDays = daysRemaining.coerceIn(1, 1000)
        val safeHours = dailyHours.coerceIn(1, 16)
        val weakText = weakAreas.filter { it.isNotBlank() }.joinToString(", ").ifBlank { "Balanced full-syllabus coverage" }

        val prompt = buildString {
            appendLine("Create a realistic, actionable study timetable for an Indian student.")
            appendLine("Exam: $examTrack")
            appendLine("Exam Date: $examDateLabel ($safeDays days remaining)")
            appendLine("Daily Available Hours: $safeHours hours/day")
            appendLine("Priority Weak Subjects/Topics: $weakText")
            appendLine("Output Language: ${languageDirective(language)}")
            appendLine("Generate 14 to 24 structured study slots spanning Day 1 to Day 7 (weekly template + revision milestones scaled to $safeHours hrs/day) covering CONCEPT, PRACTICE, REVISION, and MOCK.")
        }

        val json = streamJsonWithFallback(
            primaryTimeoutMs = 20_000L,
            fallbackTimeoutMs = 22_000L,
            primaryModel = studyPlanModel(SUITE_FAST_MODEL, ThinkingLevel.LOW),
            fallbackModel = studyPlanModel(SUITE_PRIMARY_MODEL, ThinkingLevel.LOW),
            prompt = prompt
        )
        val tasksArr = json.optJSONArray("tasks")
        val slots = buildList {
            if (tasksArr != null) {
                for (i in 0 until tasksArr.length()) {
                    val obj = tasksArr.optJSONObject(i) ?: continue
                    val topic = obj.optString("topic").trim()
                    if (topic.isNotBlank()) {
                        add(
                            StudyPlanSlot(
                                id = "slot_${i + 1}",
                                dayLabel = obj.optString("dayLabel").trim().ifBlank { "Day ${(i / 3) + 1}" },
                                timeSlot = obj.optString("timeSlot").trim().ifBlank { "Slot ${i + 1}" },
                                subject = obj.optString("subject").trim().ifBlank { examTrack },
                                topic = topic,
                                activityType = obj.optString("activityType").trim().ifBlank { "CONCEPT" },
                                durationMinutes = obj.optInt("durationMinutes", 60).coerceIn(20, 240),
                                priority = obj.optString("priority").trim().ifBlank { "HIGH" }
                            )
                        )
                    }
                }
            }
        }

        StudyPlan(
            userId = userId,
            title = json.optString("title").trim().ifBlank { "$examTrack ${safeDays}-Day Sprint Plan" },
            examTrack = examTrack,
            examDateLabel = examDateLabel,
            daysRemaining = safeDays,
            dailyHours = safeHours,
            weakAreas = weakAreas.filter { it.isNotBlank() }.take(12),
            language = language.name,
            strategyOverview = json.optString("strategyOverview").trim().ifBlank {
                "Daily $safeHours-hour schedule focusing on $weakText with active recall and mock testing."
            },
            tasks = slots.take(60),
            completedTaskIds = emptyList()
        )
    }

    // =========================================================================
    // 4. Smart Revision Flashcards Generator
    // =========================================================================

    private val flashcardSchema = Schema.obj(
        properties = mapOf(
            "cards" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "front" to Schema.string(),
                        "back" to Schema.string(),
                        "hint" to Schema.string()
                    )
                )
            )
        )
    )

    private fun flashcardModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        DirectGemini.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = flashcardSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    suspend fun generateFlashcards(
        subject: String,
        topic: String,
        examTrack: String,
        count: Int,
        language: AppLanguage
    ): List<GeneratedFlashcardDraft> = withContext(Dispatchers.IO) {
        val safeCount = count.coerceIn(4, 12)
        val prompt = buildString {
            appendLine("Create $safeCount crisp active-recall flashcards for spaced repetition.")
            appendLine("Subject: $subject")
            appendLine("Topic: $topic")
            appendLine("Exam Track: $examTrack")
            appendLine("Language: ${languageDirective(language)}")
            appendLine("Each card must have a focused question/formula cue on 'front', crisp answer/derivation on 'back', and a 1-line memory 'hint'.")
        }

        val json = streamJsonWithFallback(
            primaryTimeoutMs = 18_000L,
            fallbackTimeoutMs = 20_000L,
            primaryModel = flashcardModel(SUITE_FAST_MODEL, ThinkingLevel.LOW),
            fallbackModel = flashcardModel(SUITE_PRIMARY_MODEL, ThinkingLevel.LOW),
            prompt = prompt
        )
        val arr = json.optJSONArray("cards") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val f = obj.optString("front").trim()
                val b = obj.optString("back").trim()
                if (f.isNotBlank() && b.isNotBlank()) {
                    add(GeneratedFlashcardDraft(front = f, back = b, hint = obj.optString("hint").trim()))
                }
            }
        }
    }

    // =========================================================================
    // 5. Mistake Diagnostic Explainer
    // =========================================================================

    private val mistakeSchema = Schema.obj(
        properties = mapOf(
            "wrongReason" to Schema.string(description = "Why the student's selected option was wrong / likely misconception."),
            "conceptFix" to Schema.string(description = "Actionable concept rule or check so they never repeat this mistake.")
        )
    )

    private fun mistakeModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        DirectGemini.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = mistakeSchema
                maxOutputTokens = 1536
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    suspend fun explainWrongAnswer(
        candidate: MistakeCaptureCandidate,
        language: AppLanguage
    ): Pair<String, String> = withContext(Dispatchers.IO) {
        val prompt = buildString {
            appendLine("A student answered a question incorrectly. Explain specifically why their chosen option is wrong and how to fix the concept.")
            appendLine("Language: ${languageDirective(language)}")
            appendLine("Subject: ${candidate.subject} | Topic: ${candidate.topic}")
            appendLine("Question: ${candidate.questionText.take(1200)}")
            appendLine("Student's Wrong Selection: ${candidate.selectedAnswer}")
            appendLine("Correct Answer: ${candidate.correctAnswer}")
            if (candidate.baseExplanation.isNotBlank()) {
                appendLine("Reference Solution: ${candidate.baseExplanation.take(800)}")
            }
        }

        val json = streamJsonWithFallback(
            primaryTimeoutMs = 15_000L,
            fallbackTimeoutMs = 16_000L,
            primaryModel = mistakeModel(SUITE_FAST_MODEL, ThinkingLevel.LOW),
            fallbackModel = mistakeModel(SUITE_PRIMARY_MODEL, ThinkingLevel.LOW),
            prompt = prompt
        )
        val wrongReason = json.optString("wrongReason").trim()
            .ifBlank { "Selected '${candidate.selectedAnswer}' instead of '${candidate.correctAnswer}'." }
        val conceptFix = json.optString("conceptFix").trim()
            .ifBlank { candidate.baseExplanation.ifBlank { "Verify the core rule before picking an option." } }
        wrongReason to conceptFix
    }

    // =========================================================================
    // 6. Mock Test Centre Generator
    // =========================================================================

    private val mockTestSchema = Schema.obj(
        properties = mapOf(
            "questions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "subject" to Schema.string(),
                        "topic" to Schema.string(),
                        "question" to Schema.string(),
                        "options" to Schema.array(items = Schema.string()),
                        "correctIndex" to Schema.integer(),
                        "explanation" to Schema.string(),
                        "difficulty" to Schema.enumeration(listOf("EASY", "MEDIUM", "HARD"))
                    )
                )
            )
        )
    )

    private fun mockTestModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        DirectGemini.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = mockTestSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    suspend fun generateMockTestQuestions(
        examTrack: String,
        subjectFocus: String,
        questionCount: Int,
        language: AppLanguage
    ): List<MockTestQuestion> = withContext(Dispatchers.IO) {
        val safeCount = questionCount.coerceIn(5, 30)
        val batchSizes = AcademicSuiteLogic.planQuestionGenWaveSizes(targetCount = safeCount, maxPerBatch = 10)
        val mutex = Mutex()
        val seenStems = LinkedHashSet<String>()
        val collected = mutableListOf<MockTestQuestion>()
        var lastError: Exception? = null

        val mockBatchAngles = listOf(
            "Section A: Core foundational concepts & direct formula application.",
            "Section B: Multi-concept numericals & conceptual negative-marking traps.",
            "Section C: High-yield previous-year style analytical & assertion problems."
        )

        suspend fun runMockBatch(batchSize: Int, batchIdx: Int): List<MockTestQuestion> {
            val avoidList = mutex.withLock {
                collected.takeLast(10).joinToString("\n") { "- ${it.question.take(100)}" }
            }
            val prompt = buildString {
                appendLine("Build Section ${batchIdx + 1} of an authentic timed Mock Test: $batchSize single-choice 4-option MCQs.")
                appendLine("Exam: $examTrack (up to 2026 difficulty & syllabus)")
                appendLine("Subject Focus: ${subjectFocus.ifBlank { "Full Syllabus Mixed" }}")
                appendLine("Section Focus: ${mockBatchAngles[batchIdx % mockBatchAngles.size]}")
                appendLine("Language: ${languageDirective(language)}")
                if (avoidList.isNotBlank()) {
                    appendLine("Avoid repeating these questions:\n$avoidList")
                }
                appendLine("Include realistic distractors where negative marking punishes guessing, plus crisp 1-2 sentence solutions.")
            }

            val json = streamJsonWithFallback(
                primaryTimeoutMs = 26_000L,
                fallbackTimeoutMs = 30_000L,
                primaryModel = mockTestModel(SUITE_FAST_MODEL, ThinkingLevel.MINIMAL),
                fallbackModel = mockTestModel(SUITE_PRIMARY_MODEL, ThinkingLevel.LOW),
                prompt = prompt
            )
            val arr = json.optJSONArray("questions") ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val qText = obj.optString("question").trim()
                    val optsArr = obj.optJSONArray("options") ?: continue
                    val opts = buildList {
                        for (j in 0 until optsArr.length()) {
                            optsArr.optString(j).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }.take(4)
                    if (qText.isNotBlank() && opts.size >= 2) {
                        val paddedOpts = if (opts.size < 4) opts + List(4 - opts.size) { "Option ${opts.size + it + 1}" } else opts
                        add(
                            MockTestQuestion(
                                id = "mq_tmp",
                                subject = obj.optString("subject").trim().ifBlank { subjectFocus.ifBlank { examTrack } },
                                topic = obj.optString("topic").trim().ifBlank { "Core Concept" },
                                question = qText,
                                options = paddedOpts,
                                correctIndex = obj.optInt("correctIndex", 0).coerceIn(0, 3),
                                explanation = obj.optString("explanation").trim().ifBlank { "Verify key concepts." },
                                difficulty = DifficultyLevel.fromCode(obj.optString("difficulty"))
                            )
                        )
                    }
                }
            }
        }

        val semaphore = Semaphore(3)
        coroutineScope {
            batchSizes.mapIndexed { idx, size ->
                async {
                    semaphore.withPermit {
                        currentCoroutineContext().ensureActive()
                        try {
                            val batch = runMockBatch(size, idx)
                            mutex.withLock {
                                for (q in batch) {
                                    if (collected.size >= safeCount) break
                                    val norm = normalizeQuestionStem(q.question)
                                    if (norm.isNotBlank() && seenStems.add(norm)) {
                                        collected.add(q.copy(id = "mq_${collected.size + 1}"))
                                    }
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (FirebaseAiSupport.isNonRetryableClientOrAuthError(e)) throw e
                            lastError = e
                            Log.w(SUITE_TAG, "Mock test batch ${idx + 1} failed: ${e.message}")
                        }
                    }
                }
            }.awaitAll()
        }

        // Single lightweight top-up if a batch failed or duplicates trimmed the count
        if (collected.size < safeCount) {
            val deficit = (safeCount - collected.size).coerceAtMost(10)
            try {
                val topUp = runMockBatch(deficit, batchSizes.size)
                mutex.withLock {
                    for (q in topUp) {
                        if (collected.size >= safeCount) break
                        val norm = normalizeQuestionStem(q.question)
                        if (norm.isNotBlank() && seenStems.add(norm)) {
                            collected.add(q.copy(id = "mq_${collected.size + 1}"))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (FirebaseAiSupport.isNonRetryableClientOrAuthError(e)) throw e
                lastError = e
                Log.w(SUITE_TAG, "Mock test top-up failed: ${e.message}")
            }
        }

        if (collected.isEmpty()) {
            throw (lastError ?: IllegalStateException("Could not generate mock test questions right now. Please retry."))
        }
        collected.mapIndexed { index, q -> q.copy(id = "mq_${index + 1}") }
    }

    // =========================================================================
    // 7. Answer Evaluator (Subjective Written / Photo Rubric Grader)
    // =========================================================================

    private val answerEvalSchema = Schema.obj(
        properties = mapOf(
            "transcribedAnswer" to Schema.string(description = "Clean transcription of the student's written answer."),
            "awardedMarks" to Schema.double(),
            "overallFeedback" to Schema.string(),
            "criteriaBreakdown" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "criterion" to Schema.string(),
                        "score" to Schema.double(),
                        "maxScore" to Schema.double(),
                        "remark" to Schema.string()
                    )
                )
            ),
            "strengths" to Schema.array(items = Schema.string()),
            "improvements" to Schema.array(items = Schema.string()),
            "modelRewrite" to Schema.string(description = "High-scoring model answer rewrite.")
        )
    )

    private fun answerEvalModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        DirectGemini.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = answerEvalSchema
                maxOutputTokens = 6144
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    suspend fun evaluateWrittenAnswer(
        userId: String,
        examTrack: String,
        subject: String,
        questionPrompt: String,
        typedAnswer: String,
        maxMarks: Double,
        language: AppLanguage,
        answerPhotos: List<Bitmap>
    ): AnswerEvaluation = withContext(Dispatchers.IO) {
        val safeMax = maxMarks.coerceIn(1.0, 100.0)
        val scaledImages: List<Bitmap> = answerPhotos.take(3).map { BitmapUtils.normalizeBitmap(it) }

        val prompt = buildString {
            appendLine("You are an official examiner evaluating a student's written answer against a strict marking rubric.")
            appendLine("Exam / Board: $examTrack | Subject: $subject | Maximum Marks: $safeMax")
            appendLine("Question Prompt: ${questionPrompt.trim()}")
            if (typedAnswer.isNotBlank()) {
                appendLine("Student's Typed Answer:\n${typedAnswer.trim()}")
            }
            if (scaledImages.isNotEmpty()) {
                appendLine("Handwritten answer sheet photo(s) are attached. Transcribe faithfully first, then grade fairly.")
            }
            appendLine("Output Language: ${languageDirective(language)}")
            appendLine("Ensure the sum of criteriaBreakdown maxScore roughly equals $safeMax and awardedMarks is strictly between 0 and $safeMax.")
        }

        val input = content {
            scaledImages.forEach { image(it) }
            text(prompt)
        }

        val json = runWithFallback(
            primaryTimeoutMs = 22_000L,
            fallbackTimeoutMs = 24_000L,
            primaryBlock = {
                val (text, _) = collectStreamResult(answerEvalModel(SUITE_FAST_MODEL, ThinkingLevel.LOW).generateContentStream(input))
                extractCleanJson(text)
            },
            fallbackBlock = {
                val (text, _) = collectStreamResult(answerEvalModel(SUITE_PRIMARY_MODEL, ThinkingLevel.LOW).generateContentStream(input))
                extractCleanJson(text)
            }
        )
        val breakdownArr = json.optJSONArray("criteriaBreakdown")
        val breakdown = buildList {
            if (breakdownArr != null) {
                for (i in 0 until breakdownArr.length()) {
                    val c = breakdownArr.optJSONObject(i) ?: continue
                    val cMax = c.optDouble("maxScore", safeMax / 3.0).coerceIn(0.5, safeMax)
                    val cScore = c.optDouble("score", 0.0).coerceIn(0.0, cMax)
                    add(
                        RubricCriterionGrade(
                            criterion = c.optString("criterion").trim().ifBlank { "Criterion ${i + 1}" },
                            score = cScore,
                            maxScore = cMax,
                            remark = c.optString("remark").trim()
                        )
                    )
                }
            }
        }
        fun readStrings(key: String): List<String> {
            val a = json.optJSONArray(key) ?: return emptyList()
            return buildList {
                for (i in 0 until a.length()) {
                    a.optString(i).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }.take(8)
        }

        val awarded = json.optDouble("awardedMarks", 0.0).coerceIn(0.0, safeMax)
        val finalAnswerText = json.optString("transcribedAnswer").trim().ifBlank { typedAnswer.trim() }

        AnswerEvaluation(
            userId = userId,
            examTrack = examTrack,
            subject = subject,
            questionPrompt = questionPrompt.trim(),
            studentAnswerText = finalAnswerText,
            maxMarks = safeMax,
            awardedMarks = awarded,
            overallFeedback = json.optString("overallFeedback").trim().ifBlank { "Evaluation complete." },
            criteriaBreakdown = breakdown,
            strengths = readStrings("strengths"),
            improvements = readStrings("improvements"),
            modelRewrite = json.optString("modelRewrite").trim(),
            language = language.name
        )
    }

    // =========================================================================
    // 8. Daily Current Affairs (2-Step: Live Google Search -> JSON Digest)
    // =========================================================================

    private val currentAffairsSchema = Schema.obj(
        properties = mapOf(
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "headline" to Schema.string(),
                        "category" to Schema.string(),
                        "summary" to Schema.string(),
                        "examRelevance" to Schema.string(),
                        "keyFacts" to Schema.array(items = Schema.string()),
                        "sourceTitle" to Schema.string(),
                        "sourceUrl" to Schema.string()
                    )
                )
            ),
            "quiz" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "question" to Schema.string(),
                        "options" to Schema.array(items = Schema.string()),
                        "correctIndex" to Schema.integer(),
                        "explanation" to Schema.string()
                    )
                )
            )
        )
    )

    private fun currentAffairsSearchModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        DirectGemini.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            },
            tools = listOf(Tool.googleSearch())
        )

    private fun currentAffairsJsonModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        DirectGemini.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = currentAffairsSchema
                maxOutputTokens = 6144
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    suspend fun fetchDailyCurrentAffairs(
        examFocus: String,
        language: AppLanguage
    ): DailyCurrentAffairsDigest = withContext(Dispatchers.IO) {
        val todayStr = LocalDate.now().toString()
        val searchPrompt = buildString {
            appendLine("Search for the latest verified Indian & global current affairs relevant to $examFocus (UPSC / SSC / Banking) around $todayStr.")
            appendLine("Focus on PIB releases, RBI / Economy updates, Supreme Court / Polity milestones, International summits, Science & Tech, and Sports/Awards.")
            appendLine("Summarize 5 top factual news briefs with official source names and verified URLs.")
        }

        // Step 1: Plain-text live Google Search call with streaming + fast fallback (NEVER mix Tool.googleSearch with responseSchema)
        val (rawResearch, groundedSources) = runWithFallback(
            primaryTimeoutMs = 20_000L,
            fallbackTimeoutMs = 22_000L,
            primaryBlock = {
                val res = collectStreamResult(currentAffairsSearchModel(SUITE_FAST_MODEL, ThinkingLevel.LOW).generateContentStream(searchPrompt))
                if (res.first.isBlank()) throw IllegalStateException("Empty search research response.")
                res
            },
            fallbackBlock = {
                val res = collectStreamResult(currentAffairsSearchModel(SUITE_PRIMARY_MODEL, ThinkingLevel.LOW).generateContentStream(searchPrompt))
                if (res.first.isBlank()) throw IllegalStateException("Empty search research response.")
                res
            }
        )

        val sourcesListing = groundedSources.joinToString("\n") { "- ${it.title}: ${it.url}" }

        // Step 2: Synthesize grounded research into trilingual digest + daily quiz JSON
        val jsonPrompt = buildString {
            appendLine("Convert the following verified current affairs research into 5 structured study cards in 'items' and a 5-question MCQ quiz in 'quiz'.")
            appendLine("Date: $todayStr | Exam Focus: $examFocus")
            appendLine("Output Language: ${languageDirective(language)}")
            appendLine("Ensure 'items' is non-empty with 5 clear news briefs. Only attach https:// source URLs present in the grounded sources list below (do not invent URLs).")
            appendLine("\nResearch Summary:\n$rawResearch")
            if (sourcesListing.isNotBlank()) {
                appendLine("\nVerified Grounded URLs:\n$sourcesListing")
            }
        }

        fun parseDigestJson(json: JSONObject): Pair<List<CurrentAffairItem>, List<CurrentAffairsQuizQuestion>> {
            val itemsArr = json.optJSONArray("items")
            val parsedItems = buildList {
                if (itemsArr != null) {
                    for (i in 0 until itemsArr.length()) {
                        val obj = itemsArr.optJSONObject(i) ?: continue
                        val headline = obj.optString("headline").trim()
                        if (headline.isBlank()) continue
                        val factsArr = obj.optJSONArray("keyFacts")
                        val facts = buildList {
                            if (factsArr != null) {
                                for (k in 0 until factsArr.length()) {
                                    factsArr.optString(k).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                                }
                            }
                        }.take(4)
                        val fallbackSrc = groundedSources.getOrNull(i % groundedSources.size.coerceAtLeast(1))
                        val url = safeUrl(obj.optString("sourceUrl")) ?: fallbackSrc?.url.orEmpty()
                        val title = obj.optString("sourceTitle").trim().ifBlank { fallbackSrc?.title ?: "News Source" }
                        add(
                            CurrentAffairItem(
                                id = "ca_${i + 1}",
                                headline = headline,
                                category = obj.optString("category").trim().ifBlank { "National" },
                                summary = obj.optString("summary").trim().ifBlank { facts.firstOrNull().orEmpty() },
                                examRelevance = obj.optString("examRelevance").trim().ifBlank { "$examFocus Prelims & Mains" },
                                keyFacts = facts,
                                sourceTitle = title,
                                sourceUrl = url
                            )
                        )
                    }
                }
            }

            val quizArr = json.optJSONArray("quiz")
            val parsedQuiz = buildList {
                if (quizArr != null) {
                    for (i in 0 until quizArr.length()) {
                        val obj = quizArr.optJSONObject(i) ?: continue
                        val qText = obj.optString("question").trim()
                        val optsArr = obj.optJSONArray("options") ?: continue
                        val opts = buildList {
                            for (j in 0 until optsArr.length()) {
                                optsArr.optString(j).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                            }
                        }.take(4)
                        if (qText.isNotBlank() && opts.size >= 2) {
                            val padded = if (opts.size < 4) opts + List(4 - opts.size) { "Option ${opts.size + it + 1}" } else opts
                            add(
                                CurrentAffairsQuizQuestion(
                                    id = "caq_${i + 1}",
                                    question = qText,
                                    options = padded,
                                    correctIndex = obj.optInt("correctIndex", 0).coerceIn(0, 3),
                                    explanation = obj.optString("explanation").trim()
                                )
                            )
                        }
                    }
                }
            }
            return parsedItems to parsedQuiz
        }

        val json = streamJsonWithFallback(
            primaryTimeoutMs = 18_000L,
            fallbackTimeoutMs = 22_000L,
            primaryModel = currentAffairsJsonModel(SUITE_FAST_MODEL, ThinkingLevel.MINIMAL),
            fallbackModel = currentAffairsJsonModel(SUITE_PRIMARY_MODEL, ThinkingLevel.LOW),
            prompt = jsonPrompt
        )

        var (items, quiz) = parseDigestJson(json)
        if (items.isEmpty()) {
            val retryJson = runCatching {
                FirebaseAiSupport.executeWithAppCheckRefresh(SUITE_TAG) {
                    withTimeout(20_000L) {
                        val (text, _) = collectStreamResult(
                            currentAffairsJsonModel(SUITE_PRIMARY_MODEL, ThinkingLevel.LOW).generateContentStream(jsonPrompt)
                        )
                        extractCleanJson(text)
                    }
                }
            }.getOrNull()
            if (retryJson != null) {
                val retried = parseDigestJson(retryJson)
                items = retried.first
                if (retried.second.isNotEmpty()) quiz = retried.second
            }
        }

        if (items.isEmpty()) {
            throw IllegalStateException("Could not format daily current affairs right now. Please tap Retry.")
        }

        DailyCurrentAffairsDigest(
            dateLabel = todayStr,
            examFocus = examFocus,
            language = language,
            items = items,
            quiz = quiz,
            webSources = groundedSources
        )
    }

    companion object {
        private val SUBJECT_LINE_REGEX = Regex("^(?:\\*{0,2})Subject\\s*:\\s*(.+?)(?:\\*{0,2})$", RegexOption.IGNORE_CASE)
        private val FORMULA_LINE_REGEX = Regex("^(?:\\*{0,2})(?:Key\\s+Formula|Formula|Key\\s+Rule)\\s*:\\s*(.+?)(?:\\*{0,2})$", RegexOption.IGNORE_CASE)

        internal fun formatLiveTutorPreview(raw: String): String {
            val cleaned = raw
                .replace("```json", "")
                .replace("```", "")
                .replace("\r\n", "\n")
            return cleaned
                .lines()
                .filterNot { line ->
                    val t = line.trim()
                    SUBJECT_LINE_REGEX.matches(t)
                }
                .joinToString("\n")
                .trimEnd()
        }

        internal fun parseTutorStreamOutput(raw: String, defaultSubject: String): TutorTurnResult {
            val normalized = raw
                .replace("```json", "")
                .replace("```", "")
                .replace("\r\n", "\n")
                .trim()

            // Graceful rescue if a model still replies with JSON
            if (normalized.startsWith("{") && normalized.endsWith("}")) {
                val parsedJson = runCatching { JSONObject(normalized) }.getOrNull()
                if (parsedJson != null && parsedJson.has("replyText")) {
                    val stepsArr = parsedJson.optJSONArray("stepHighlights")
                    val steps = buildList {
                        if (stepsArr != null) {
                            for (i in 0 until stepsArr.length()) {
                                stepsArr.optString(i).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                            }
                        }
                    }
                    val body = parsedJson.optString("replyText").trim().ifBlank { normalized }
                    return TutorTurnResult(
                        replyText = body,
                        stepHighlights = steps.take(6),
                        takeawayFormula = parsedJson.optString("takeawayFormula").trim(),
                        subjectHint = parsedJson.optString("subjectHint").trim().ifBlank { defaultSubject }
                    )
                }
            }

            var detectedSubject = defaultSubject.ifBlank { "General" }
            var detectedFormula = ""
            val bodyLines = mutableListOf<String>()

            for (line in normalized.lines()) {
                val trimmed = line.trim()
                val subjectMatch = SUBJECT_LINE_REGEX.matchEntire(trimmed)
                if (subjectMatch != null) {
                    val candidate = subjectMatch.groupValues[1].trim().trim('*', '`', '.')
                    if (candidate.isNotBlank()) detectedSubject = candidate.take(40)
                    continue
                }
                val formulaMatch = FORMULA_LINE_REGEX.matchEntire(trimmed)
                if (formulaMatch != null && detectedFormula.isBlank()) {
                    val candidate = formulaMatch.groupValues[1].trim().trim('*', '`')
                    if (candidate.isNotBlank() && !candidate.equals("none", ignoreCase = true) && candidate != "-") {
                        detectedFormula = candidate.take(220)
                        continue
                    }
                }
                bodyLines.add(line)
            }

            val cleanBody = bodyLines.joinToString("\n").trim().ifBlank { normalized }
            return TutorTurnResult(
                replyText = cleanBody,
                stepHighlights = emptyList(),
                takeawayFormula = detectedFormula,
                subjectHint = detectedSubject
            )
        }
    }
}
