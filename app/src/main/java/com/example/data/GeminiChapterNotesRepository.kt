package com.example.data

import android.util.Log
import com.example.model.AppLanguage
import com.example.model.ChapterNoteSection
import com.example.model.ChapterNotesAiResult
import com.example.model.ChapterNotesProgress
import com.example.model.ChapterNotesStage
import com.example.model.DiagramEdge
import com.example.model.DiagramNode
import com.example.model.FollowUpMessage
import com.example.model.PreparedChapterNotes
import com.example.model.QuizSource
import com.example.util.ChapterNotesUtils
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "GeminiChapterNotes"
private const val FAST_MODEL = "gemini-3.5-flash-lite"
private const val DEEP_MODEL = "gemini-4-hydrogen"

private const val SEARCH_TIMEOUT_MS = 16_000L
private const val DEEP_TIMEOUT_MS = 40_000L
private const val FAST_TIMEOUT_MS = 30_000L
private const val CHAT_TIMEOUT_MS = 22_000L

private val NOTES_NON_TRANSIENT_HTTP = Regex("\\b(?:401|403)\\b")

class GeminiChapterNotesRepository {

    private val systemPrompt = content {
        text(
            "You are GyanPath Master Chapter Architect and Trilingual Tutor. Given a Chapter Name, optional Subject, " +
                "and target Class/Board or Competitive Exam, you craft comprehensive, exam-ready study notes, " +
                "a 4-tier colourful concept flowchart (CORE -> MECHANISM -> APPLICATION -> TRAP), and warm, crystal-clear " +
                "tutor explanations in ALL THREE languages: English (tutorEn), Hindi in Devanagari (tutorHi), and Marathi in Devanagari (tutorMr). " +
                "Avoid raw LaTeX backslashes; use readable math symbols (x², √, π, Δ, θ, →, ∑, ≤, ≥)."
        )
    }

    private val chapterNotesSchema = Schema.obj(
        properties = mapOf(
            "chapterName" to Schema.string(description = "Clean official chapter name."),
            "subject" to Schema.string(description = "Detected subject e.g. Physics, Biology, Indian Polity."),
            "classOrExam" to Schema.string(description = "Target class or competitive exam."),
            "overview" to Schema.string(description = "3-4 sentence big-picture summary of the chapter and why it matters in exams."),
            "sections" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(),
                        "heading" to Schema.string(description = "Clear topic heading."),
                        "summary" to Schema.string(description = "1-2 sentence conceptual summary."),
                        "keyPoints" to Schema.array(items = Schema.string(), description = "3 to 5 crisp, high-yield study bullets."),
                        "formulasOrFacts" to Schema.array(items = Schema.string(), description = "Key formulas, laws, equations, or dates."),
                        "memoryHook" to Schema.string(description = "Short mnemonic or recall hook.")
                    ),
                    optionalProperties = listOf("formulasOrFacts", "memoryHook")
                ),
                description = "4 to 6 structured, detailed concept sections covering the entire chapter."
            ),
            "keyFormulas" to Schema.array(items = Schema.string(), description = "5 to 10 essential formulas, definitions, or rules."),
            "workedExample" to Schema.string(description = "One concrete, step-by-step solved numerical or case example."),
            "examTraps" to Schema.array(items = Schema.string(), description = "3 to 5 tricky exceptions or common mistakes students make."),
            "diagramTitle" to Schema.string(description = "Title for the visual concept flowchart."),
            "diagramNodes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Short node ID like n1, n2..."),
                        "label" to Schema.string(description = "2-5 word node title."),
                        "subtitle" to Schema.string(description = "Short 3-6 word tagline."),
                        "detail" to Schema.string(description = "2-3 sentence explanation when tapped."),
                        "formulaOrFact" to Schema.string(description = "Optional formula or law for this node."),
                        "tier" to Schema.enumeration(listOf("CORE", "MECHANISM", "APPLICATION", "TRAP"))
                    ),
                    optionalProperties = listOf("formulaOrFact")
                ),
                description = "6 to 8 flowchart nodes spanning CORE (1), MECHANISM (2-3), APPLICATION (2), and TRAP (1-2)."
            ),
            "diagramEdges" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "fromId" to Schema.string(),
                        "toId" to Schema.string(),
                        "relationLabel" to Schema.string(description = "2-3 word connector label e.g. governs, derives, leads to, caution.")
                    )
                ),
                description = "6 to 10 directed links connecting diagramNodes cleanly."
            ),
            "tutorEn" to Schema.string(description = "Warm, engaging personal-tutor explanation of the chapter in clear English (4-6 short paragraphs/points)."),
            "tutorHi" to Schema.string(description = "Warm, engaging personal-tutor explanation of the SAME chapter in natural academic Hindi (Devanagari script, 4-6 short paragraphs/points)."),
            "tutorMr" to Schema.string(description = "Warm, engaging personal-tutor explanation of the SAME chapter in natural academic Marathi (Devanagari script, 4-6 short paragraphs/points).")
        )
    )

    private fun thinkingLevelFor(modelName: String, deepThinking: Boolean): ThinkingLevel =
        if (modelName == DEEP_MODEL) {
            if (deepThinking) ThinkingLevel.LOW else ThinkingLevel.LOW
        } else {
            if (deepThinking) ThinkingLevel.LOW else ThinkingLevel.LOW
        }

    private fun createStructuredModel(
        modelName: String,
        deepThinking: Boolean,
    ): GenerativeModel = DirectGemini.generativeModel(
        modelName = modelName,
        systemInstruction = systemPrompt,
        generationConfig = generationConfig {
            temperature = if (deepThinking) 0.25f else 0.35f
            maxOutputTokens = if (deepThinking) 8192 else 6144
            responseMimeType = "application/json"
            responseSchema = chapterNotesSchema
            thinkingConfig = thinkingConfig {
                thinkingLevel = thinkingLevelFor(modelName, deepThinking)
            }
        }
    )

    private fun createSearchResearchModel(modelName: String): GenerativeModel =
        DirectGemini.generativeModel(
            modelName = modelName,
            tools = listOf(Tool.googleSearch()),
            generationConfig = generationConfig {
                temperature = 0.2f
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = if (modelName == DEEP_MODEL) ThinkingLevel.LOW else ThinkingLevel.MINIMAL
                }
            }
        )

    private fun createTutorChatModel(modelName: String, deepThinking: Boolean): GenerativeModel =
        DirectGemini.generativeModel(
            modelName = modelName,
            systemInstruction = content {
                text(
                    "You are GyanPath Personal AI Tutor. Explain chapter concepts warmly, clearly, and accurately " +
                        "strictly in the requested language (English, Hindi in Devanagari, or Marathi in Devanagari). " +
                        "Use bullet points and simple readable math symbols (no LaTeX backslashes)."
                )
            },
            generationConfig = generationConfig {
                temperature = if (deepThinking) 0.3f else 0.4f
                maxOutputTokens = 1600
                thinkingConfig = thinkingConfig {
                    thinkingLevel = thinkingLevelFor(modelName, deepThinking)
                }
            }
        )

    suspend fun generateChapterNotes(
        chapterName: String,
        subject: String,
        classOrExam: String,
        focusHint: String,
        deepReasoning: Boolean,
        onProgress: (ChapterNotesProgress) -> Unit = {},
    ): ChapterNotesAiResult = withContext(Dispatchers.IO) {
        val cleanChapter = chapterName.trim()
        val cleanSubject = subject.trim()
        val cleanLevel = classOrExam.trim()
        val cleanFocus = focusHint.trim()

        onProgress(ChapterNotesProgress(ChapterNotesStage.RESEARCHING_SYLLABUS, "$cleanChapter ($cleanLevel)"))

        val (syllabusBrief, sources) = researchSyllabusWithSearch(
            chapterName = cleanChapter,
            subject = cleanSubject,
            classOrExam = cleanLevel,
            focusHint = cleanFocus,
            deepReasoning = deepReasoning
        )

        onProgress(ChapterNotesProgress(ChapterNotesStage.GENERATING_NOTES_DIAGRAM, cleanChapter))

        val prompt = buildNotesPrompt(
            chapterName = cleanChapter,
            subject = cleanSubject,
            classOrExam = cleanLevel,
            focusHint = cleanFocus,
            syllabusBrief = syllabusBrief
        )

        val primaryDeep = createStructuredModel(DEEP_MODEL, deepThinking = true)
        val balancedFast = createStructuredModel(FAST_MODEL, deepThinking = false)
        val candidates = if (deepReasoning) {
            listOf(
                Triple(primaryDeep, DEEP_TIMEOUT_MS, "Deep-$DEEP_MODEL"),
                Triple(balancedFast, FAST_TIMEOUT_MS, "Balanced-$FAST_MODEL")
            )
        } else {
            listOf(
                Triple(balancedFast, FAST_TIMEOUT_MS, "Balanced-$FAST_MODEL"),
                Triple(createStructuredModel(DEEP_MODEL, deepThinking = false), DEEP_TIMEOUT_MS, "Backup-$DEEP_MODEL")
            )
        }

        val parsed = generateStructuredWithFallback(
            prompt = prompt,
            candidates = candidates,
            chapterName = cleanChapter,
            subject = cleanSubject,
            classOrExam = cleanLevel,
            sources = sources
        )

        onProgress(ChapterNotesProgress(ChapterNotesStage.FINALIZING, cleanChapter))
        parsed
    }

    private suspend fun researchSyllabusWithSearch(
        chapterName: String,
        subject: String,
        classOrExam: String,
        focusHint: String,
        deepReasoning: Boolean,
    ): Pair<String, List<QuizSource>> {
        val searchPrompt = buildString {
            appendLine("Search the latest official Indian syllabus and exam pattern for:")
            appendLine("Chapter: $chapterName")
            if (subject.isNotBlank()) appendLine("Subject: $subject")
            appendLine("Class / Exam: $classOrExam")
            if (focusHint.isNotBlank()) appendLine("Focus: $focusHint")
            appendLine("Return 8-10 concise bullet points covering:")
            appendLine("- Official subtopics & sequence of concepts")
            appendLine("- Important formulas, laws, reactions, articles, or dates")
            appendLine("- One standard numerical/conceptual example & top exam traps")
        }

        val modelOrder = if (deepReasoning) listOf(DEEP_MODEL, FAST_MODEL) else listOf(FAST_MODEL, DEEP_MODEL)
        val sourcesMap = linkedMapOf<String, QuizSource>()

        for (modelId in modelOrder) {
            currentCoroutineContext().ensureActive()
            val model = createSearchResearchModel(modelId)
            try {
                val response = withTimeout(SEARCH_TIMEOUT_MS) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                        model.generateContent(searchPrompt)
                    }
                }
                extractGroundingSources(response, sourcesMap)
                val text = response.text.orEmpty().trim()
                if (text.length >= 40) {
                    return text to sourcesMap.values.take(4)
                }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    Log.w(TAG, "Search grounding timed out on $modelId")
                } else {
                    throw e
                }
            } catch (e: Exception) {
                if (isNonTransientAuthError(e)) throw e
                Log.w(TAG, "Search grounding failed on $modelId: ${e.message}")
            }
        }
        return "" to sourcesMap.values.take(4)
    }

    private suspend fun generateStructuredWithFallback(
        prompt: String,
        candidates: List<Triple<GenerativeModel, Long, String>>,
        chapterName: String,
        subject: String,
        classOrExam: String,
        sources: List<QuizSource>,
    ): ChapterNotesAiResult {
        var lastError: Throwable? = null
        for ((model, timeoutMs, label) in candidates) {
            currentCoroutineContext().ensureActive()
            val buffer = StringBuilder()
            try {
                withTimeout(timeoutMs) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                        buffer.setLength(0)
                        model.generateContentStream(prompt).collect { chunk ->
                            val part = chunk.text.orEmpty()
                            if (part.isNotEmpty()) buffer.append(part)
                        }
                    }
                }
                val streamedRaw = buffer.toString().trim()
                parseChapterNotesJson(streamedRaw, chapterName, subject, classOrExam, sources)?.let {
                    return it
                }

                // Fallback to non-streaming call if stream returned partial/unparseable JSON.
                val direct = withTimeout(timeoutMs) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                        model.generateContent(prompt).text.orEmpty().trim()
                    }
                }
                parseChapterNotesJson(direct, chapterName, subject, classOrExam, sources)?.let {
                    return it
                }
                lastError = IllegalStateException("AI returned incomplete notes for $label.")
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    Log.w(TAG, "Notes generation timed out on $label (buffer=${buffer.length})")
                    parseChapterNotesJson(buffer.toString(), chapterName, subject, classOrExam, sources)?.let {
                        return it
                    }
                    lastError = e
                } else {
                    throw e
                }
            } catch (e: Exception) {
                if (isNonTransientAuthError(e)) throw e
                Log.w(TAG, "Notes generation failed on $label: ${e.message}")
                parseChapterNotesJson(buffer.toString(), chapterName, subject, classOrExam, sources)?.let {
                    return it
                }
                lastError = e
            }
            delay(250L)
        }
        throw (lastError ?: IllegalStateException("Could not generate chapter notes. Please try again."))
    }

    suspend fun askChapterNotesFollowUpStream(
        notes: PreparedChapterNotes,
        history: List<FollowUpMessage>,
        userQuestion: String,
        targetLanguage: AppLanguage,
        deepReasoning: Boolean,
        onPartialUpdate: (String) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val prompt = buildString {
            appendLine("Chapter: ${notes.chapterName}")
            appendLine("Subject: ${notes.subject} | Target: ${notes.classOrExam}")
            appendLine("Overview: ${notes.overview}")
            if (notes.keyFormulas.isNotEmpty()) {
                appendLine("Key formulas/laws: ${notes.keyFormulas.joinToString(" | ")}")
            }
            appendLine("Section summaries: ${notes.sections.joinToString(" ; ") { "${it.heading}: ${it.summary}" }}")
            if (history.isNotEmpty()) {
                appendLine()
                appendLine("Recent conversation:")
                history.takeLast(4).forEach { msg ->
                    val role = if (msg.isUser) "Student" else "Tutor"
                    appendLine("$role: ${msg.text}")
                }
            }
            appendLine()
            appendLine("Student's Doubt: $userQuestion")
            appendLine("Respond warmly as a personal tutor strictly in ${targetLanguage.promptName}.")
        }

        val models = if (deepReasoning) {
            listOf(createTutorChatModel(DEEP_MODEL, deepThinking = true), createTutorChatModel(FAST_MODEL, deepThinking = false))
        } else {
            listOf(createTutorChatModel(FAST_MODEL, deepThinking = false), createTutorChatModel(DEEP_MODEL, deepThinking = false))
        }

        var lastError: Exception? = null
        for (model in models) {
            currentCoroutineContext().ensureActive()
            val sb = StringBuilder()
            try {
                withTimeout(CHAT_TIMEOUT_MS) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                        sb.setLength(0)
                        model.generateContentStream(prompt).collect { chunk ->
                            val txt = chunk.text.orEmpty()
                            if (txt.isNotEmpty()) {
                                sb.append(txt)
                                onPartialUpdate(sb.toString())
                            }
                        }
                    }
                }
                val result = sb.toString().trim()
                if (result.isNotBlank()) return@withContext result

                val nonStreamed = withTimeout(CHAT_TIMEOUT_MS) {
                    FirebaseAiSupport.executeWithAppCheckRefresh(TAG) {
                        model.generateContent(prompt).text.orEmpty().trim()
                    }
                }
                if (nonStreamed.isNotBlank()) {
                    onPartialUpdate(nonStreamed)
                    return@withContext nonStreamed
                }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    val partial = sb.toString().trim()
                    if (partial.length >= 24) return@withContext partial
                    lastError = e
                } else {
                    throw e
                }
            } catch (e: Exception) {
                if (isNonTransientAuthError(e)) throw e
                val partial = sb.toString().trim()
                if (partial.length >= 24) return@withContext partial
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("AI Tutor could not answer right now. Please retry.")
    }

    private fun buildNotesPrompt(
        chapterName: String,
        subject: String,
        classOrExam: String,
        focusHint: String,
        syllabusBrief: String,
    ): String = buildString {
        appendLine("Prepare complete, exam-focused Chapter Notes + Visual Flowchart Diagram + 3-Language Tutor Scripts:")
        appendLine("- Chapter Name: $chapterName")
        if (subject.isNotBlank()) appendLine("- Subject: $subject")
        appendLine("- Class / Competitive Exam: $classOrExam")
        if (focusHint.isNotBlank()) appendLine("- Student Focus: $focusHint")
        if (syllabusBrief.isNotBlank()) {
            appendLine()
            appendLine("Verified Syllabus Grounding Notes:")
            appendLine(syllabusBrief)
        }
        appendLine()
        appendLine("Requirements:")
        appendLine("1. Detailed Notes: 4-6 clear sections covering definitions, derivations/mechanisms, formulas, 1 worked example, and 3-5 common exam traps.")
        appendLine("2. Visual Flowchart Diagram: 6-8 interconnected nodes across tiers CORE, MECHANISM, APPLICATION, and TRAP with directed diagramEdges linking them logically.")
        appendLine("3. Trilingual AI Tutor: Write complete, natural, teacher-style explanations in ALL THREE fields:")
        appendLine("   - tutorEn: Clear conversational English")
        appendLine("   - tutorHi: Clear academic Hindi (Devanagari)")
        appendLine("   - tutorMr: Clear academic Marathi (Devanagari)")
        appendLine("Return ONLY valid JSON matching the responseSchema.")
    }

    private fun parseChapterNotesJson(
        rawText: String,
        fallbackChapter: String,
        fallbackSubject: String,
        fallbackLevel: String,
        sources: List<QuizSource>,
    ): ChapterNotesAiResult? {
        val repaired = repairJsonObject(rawText) ?: return null
        val root = runCatching { JSONObject(repaired) }.getOrNull() ?: return null

        val chapter = root.optString("chapterName").trim().ifBlank { fallbackChapter }
        val subject = root.optString("subject").trim().ifBlank { fallbackSubject.ifBlank { "General" } }
        val level = root.optString("classOrExam").trim().ifBlank { fallbackLevel }
        val overview = root.optString("overview").trim()

        val sectionsArr = root.optJSONArray("sections")
        val sections = buildList {
            if (sectionsArr != null) {
                for (i in 0 until sectionsArr.length()) {
                    val obj = sectionsArr.optJSONObject(i) ?: continue
                    val heading = obj.optString("heading").trim()
                    val summary = obj.optString("summary").trim()
                    val points = parseStringList(obj.optJSONArray("keyPoints"))
                    val formulas = parseStringList(obj.optJSONArray("formulasOrFacts"))
                    val hook = obj.optString("memoryHook").trim()
                    if (heading.isBlank() && points.isEmpty()) continue
                    add(
                        ChapterNoteSection(
                            id = obj.optString("id").trim().ifBlank { "sec_${i + 1}" },
                            heading = heading.ifBlank { "Concept ${i + 1}" },
                            summary = summary,
                            keyPoints = points,
                            formulasOrFacts = formulas,
                            memoryHook = hook
                        )
                    )
                }
            }
        }
        if (sections.isEmpty() && overview.isBlank()) return null

        val rawNodesArr = root.optJSONArray("diagramNodes")
        val rawNodes = buildList {
            if (rawNodesArr != null) {
                for (i in 0 until rawNodesArr.length()) {
                    val obj = rawNodesArr.optJSONObject(i) ?: continue
                    val label = obj.optString("label").trim()
                    if (label.isBlank()) continue
                    add(
                        DiagramNode(
                            id = obj.optString("id").trim().ifBlank { "n${i + 1}" },
                            label = label,
                            subtitle = obj.optString("subtitle").trim(),
                            detail = obj.optString("detail").trim(),
                            formulaOrFact = obj.optString("formulaOrFact").trim(),
                            tier = obj.optString("tier", "CORE").trim()
                        )
                    )
                }
            }
        }

        val rawEdgesArr = root.optJSONArray("diagramEdges")
        val rawEdges = buildList {
            if (rawEdgesArr != null) {
                for (i in 0 until rawEdgesArr.length()) {
                    val obj = rawEdgesArr.optJSONObject(i) ?: continue
                    val fromId = obj.optString("fromId").trim()
                    val toId = obj.optString("toId").trim()
                    if (fromId.isBlank() || toId.isBlank()) continue
                    add(
                        DiagramEdge(
                            fromId = fromId,
                            toId = toId,
                            relationLabel = obj.optString("relationLabel").trim()
                        )
                    )
                }
            }
        }

        val (nodes, edges) = ChapterNotesUtils.normalizeDiagram(chapter, rawNodes, rawEdges, sections)
        val fallbackPack = ChapterNotesUtils.buildFallbackChapterNotes(
            chapterName = chapter,
            subject = subject,
            classOrExam = level,
            focusHint = "",
            syllabusBrief = overview,
            sources = sources
        )

        val tutorEn = root.optString("tutorEn").trim().ifBlank { fallbackPack.tutorEn }
        val tutorHi = root.optString("tutorHi").trim().ifBlank { fallbackPack.tutorHi }
        val tutorMr = root.optString("tutorMr").trim().ifBlank { fallbackPack.tutorMr }

        return ChapterNotesAiResult(
            chapterName = chapter,
            subject = subject,
            classOrExam = level,
            overview = overview.ifBlank { fallbackPack.overview },
            sections = sections.ifEmpty { fallbackPack.sections },
            keyFormulas = parseStringList(root.optJSONArray("keyFormulas")).ifEmpty { fallbackPack.keyFormulas },
            workedExample = root.optString("workedExample").trim().ifBlank { fallbackPack.workedExample },
            examTraps = parseStringList(root.optJSONArray("examTraps")).ifEmpty { fallbackPack.examTraps },
            diagramTitle = root.optString("diagramTitle").trim().ifBlank { "$chapter — Concept Flowchart" },
            diagramNodes = nodes,
            diagramEdges = edges,
            tutorEn = tutorEn,
            tutorHi = tutorHi,
            tutorMr = tutorMr,
            webSources = sources
        )
    }

    private fun parseStringList(arr: JSONArray?): List<String> = buildList {
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val v = arr.optString(i).trim()
                if (v.isNotBlank()) add(v)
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
                    val title = web.title.orEmpty().trim().ifEmpty { domain.ifEmpty { "Verified Web Source" } }
                    sourcesOut.putIfAbsent(rawUri, QuizSource(title = title, url = rawUri, domain = domain))
                }
            }
        }
    }

    private fun isNonTransientAuthError(e: Exception): Boolean =
        FirebaseAiSupport.isNonRetryableClientOrAuthError(e)
}
