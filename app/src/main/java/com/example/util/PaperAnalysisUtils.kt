package com.example.util

import com.example.model.AnalyzedTopic
import com.example.model.AppLanguage
import com.example.model.PaperAnalysisAiResult
import com.example.model.PaperAnalysisExamTrack
import com.example.model.PredictedQuestion
import com.example.model.QuestionTypeTrend
import com.example.model.StudyPlanTask
import com.example.model.TopicPriority
import com.example.model.TopicTrend
import kotlin.math.roundToInt

/**
 * Pure Kotlin utility functions for resilient Past Paper Analysis across JEE Advanced and all competitive exams.
 * Free of Android-framework JSON stubs so all parsing, batching, and recovery rules run identically on Android and JVM tests.
 */
object PaperAnalysisUtils {

    const val PDF_IMAGE_FALLBACK_SIZE_BYTES = 3_500_000L // 3.5 MB
    const val PDF_IMAGE_FALLBACK_PAGE_COUNT = 16       // Render any PDF > 16 pages to JPEG chunks
    const val MAX_PAPER_AI_BATCH_BYTES = 4_200_000L    // Safe binary ceiling per Gemini request
    const val MAX_PAPER_IMAGES_PER_BATCH = 9
    const val MAX_PAPER_PDFS_PER_BATCH = 1
    const val MAX_RENDERED_PAGES_PER_PDF = 18
    const val MAX_RENDERED_PAGES_MULTI_PDF = 14

    private val NON_RETRYABLE_AUTH_REGEX = Regex("\\b(?:400|401|403)\\b")
    private val APP_CHECK_OR_AUTH_KEYWORDS = listOf(
        "api key",
        "api_key",
        "gemini_api_key",
        "permission_denied",
        "permission denied",
        "unauthenticated",
        "invalid_argument",
        "thinking_level",
        "thinkinglevel"
    )

    private fun errorChainText(error: Throwable?): String {
        if (error == null) return ""
        return generateSequence(error) { it.cause }
            .mapNotNull { t ->
                val simple = t.javaClass.simpleName
                val msg = t.message?.trim().orEmpty()
                if (msg.isNotEmpty()) "$simple: $msg" else simple
            }
            .joinToString(" | ")
    }

    /**
     * Dense JEE Advanced & compilation PDFs under 10 MB can still have 40-120 pages full of vector equations
     * and diagrams that overwhelm single-request PDF token ingestion.
     * Inspect both byte size AND page count so dense multi-page PDFs are cleanly rendered and chunked.
     */
    fun shouldRenderPdfAsPageImages(sizeBytes: Long, pageCount: Int): Boolean {
        if (sizeBytes > PDF_IMAGE_FALLBACK_SIZE_BYTES) return true
        if (pageCount <= 0 || pageCount > PDF_IMAGE_FALLBACK_PAGE_COUNT) return true
        return false
    }

    /**
     * Selects up to [maxCount] evenly-distributed page indices across a multi-page PDF
     * (covering start, middle, and end — critical when Paper 1 & Paper 2 or multiple subjects live in one file).
     */
    fun selectRepresentativePages(totalPages: Int, maxCount: Int = MAX_RENDERED_PAGES_PER_PDF): List<Int> {
        if (totalPages <= 0) return emptyList()
        if (totalPages <= maxCount) return (0 until totalPages).toList()
        if (maxCount == 1) return listOf(0)
        val chosen = linkedSetOf<Int>()
        chosen.add(0)
        for (i in 1 until maxCount - 1) {
            val idx = ((i.toFloat() / (maxCount - 1).toFloat()) * (totalPages - 1)).roundToInt()
            chosen.add(idx.coerceIn(0, totalPages - 1))
        }
        chosen.add(totalPages - 1)
        return chosen.sorted()
    }

    data class BatchItemDescriptor(
        val approxBytes: Long,
        val isPdf: Boolean,
    )

    /** Generic chunk partitioner keeping every request well inside Gemini payload limits. */
    fun <T> partitionItemsIntoSafeBatches(
        items: List<T>,
        descriptorOf: (T) -> BatchItemDescriptor,
        maxBytes: Long = MAX_PAPER_AI_BATCH_BYTES,
        maxImagesPerBatch: Int = MAX_PAPER_IMAGES_PER_BATCH,
        maxPdfsPerBatch: Int = MAX_PAPER_PDFS_PER_BATCH,
    ): List<List<T>> {
        if (items.isEmpty()) return emptyList()
        val batches = mutableListOf<MutableList<T>>()
        var current = mutableListOf<T>()
        var currentBytes = 0L
        var currentImages = 0
        var currentPdfs = 0

        for (item in items) {
            val desc = descriptorOf(item)
            val isImage = !desc.isPdf
            val exceedsBytes = current.isNotEmpty() && (currentBytes + desc.approxBytes > maxBytes)
            val exceedsImages = isImage && currentImages >= maxImagesPerBatch
            val exceedsPdfs = desc.isPdf && currentPdfs >= maxPdfsPerBatch

            if (exceedsBytes || exceedsImages || exceedsPdfs) {
                batches.add(current)
                current = mutableListOf()
                currentBytes = 0L
                currentImages = 0
                currentPdfs = 0
            }

            current.add(item)
            currentBytes += desc.approxBytes
            if (isImage) currentImages++ else currentPdfs++
        }
        if (current.isNotEmpty()) {
            batches.add(current)
        }
        return batches
    }

    /** Returns true when a batch error is recoverable by rendering PDFs or splitting the batch in half. */
    fun isRecoverableBatchError(error: Throwable): Boolean {
        val chain = errorChainText(error).lowercase()
        if (NON_RETRYABLE_AUTH_REGEX.containsMatchIn(chain)) return false
        if (APP_CHECK_OR_AUTH_KEYWORDS.any { it in chain }) return false
        return true
    }

    /** Cleans markdown fences and repairs truncated JSON objects emitted by streaming inference. */
    fun extractAndRepairJsonObject(raw: String): String {
        var trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .trim()
        if (trimmed.endsWith("```")) {
            trimmed = trimmed.removeSuffix("```").trim()
        }
        val firstBrace = trimmed.indexOf('{')
        if (firstBrace < 0) return trimmed
        val candidate = sanitizeControlCharsInStrings(trimmed.substring(firstBrace))
        // If there is trailing prose after the root JSON object, try strict parse first;
        // repair handles unclosed braces, truncated keys/values, and trailing garbage.
        try {
            parseJsonObjectStrict(candidate)
            return candidate
        } catch (_: Exception) {
            // Fall through to deterministic repair
        }
        val primaryRepair = repairJsonObjectPure(candidate)
        try {
            parseJsonObjectStrict(primaryRepair)
            return primaryRepair
        } catch (_: Exception) {
            // Secondary rollback: walk backwards across top-level/nested commas or braces
            // to recover all complete fields before the malformed tail.
            return rollbackRepairJsonObject(candidate) ?: primaryRepair
        }
    }

    /** Escapes raw control chars inside JSON string literals so PureJsonParser never chokes on stray newlines/tabs. */
    private fun sanitizeControlCharsInStrings(input: String): String {
        val sb = StringBuilder(input.length + 16)
        var inString = false
        var escaped = false
        for (i in input.indices) {
            val ch = input[i]
            if (inString) {
                if (escaped) {
                    sb.append(ch)
                    escaped = false
                } else {
                    when (ch) {
                        '\\' -> {
                            sb.append(ch)
                            escaped = true
                        }
                        '"' -> {
                            sb.append(ch)
                            inString = false
                        }
                        '\n' -> sb.append("\\n")
                        '\r' -> { /* strip raw CR */ }
                        '\t' -> sb.append("\\t")
                        else -> if (ch.code >= 0x20) sb.append(ch)
                    }
                }
            } else {
                sb.append(ch)
                if (ch == '"') inString = true
            }
        }
        return sb.toString()
    }

    private data class JsonFrame(
        val isObject: Boolean,
        val openPos: Int,
        var lastCompletePos: Int,
        // Object phases: 0 = expect key/}, 1 = key read/reading expect :, 2 = after : expect value
        // Array phases: 0 = expect value/], 1 = inside/after value
        var phase: Int = 0,
        var valueStartPos: Int = -1,
    )

    private fun repairJsonObjectPure(slice: String): String {
        val out = StringBuilder(slice.length + 24)
        val stack = ArrayDeque<JsonFrame>()
        var inString = false
        var escaped = false

        for (i in slice.indices) {
            val ch = slice[i]
            val top = stack.lastOrNull()
            if (inString) {
                out.append(ch)
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
                continue
            }

            when {
                ch.isWhitespace() -> out.append(ch)
                ch == '"' -> {
                    if (top != null) {
                        if (top.isObject && top.phase == 0) {
                            top.phase = 1
                        } else if (top.isObject && top.phase == 2 && top.valueStartPos < 0) {
                            top.valueStartPos = out.length
                        } else if (!top.isObject && top.phase == 0) {
                            top.phase = 1
                            top.valueStartPos = out.length
                        }
                    }
                    out.append(ch)
                    inString = true
                }
                ch == ':' -> {
                    if (top != null && top.isObject && top.phase == 1) {
                        top.phase = 2
                        top.valueStartPos = out.length + 1
                    }
                    out.append(ch)
                }
                ch == '{' -> {
                    if (top != null) {
                        if (top.isObject && top.phase == 2 && top.valueStartPos < 0) {
                            top.valueStartPos = out.length
                        } else if (!top.isObject && top.phase == 0) {
                            top.phase = 1
                            top.valueStartPos = out.length
                        }
                    }
                    out.append(ch)
                    stack.addLast(JsonFrame(isObject = true, openPos = out.length - 1, lastCompletePos = out.length))
                }
                ch == '[' -> {
                    if (top != null) {
                        if (top.isObject && top.phase == 2 && top.valueStartPos < 0) {
                            top.valueStartPos = out.length
                        } else if (!top.isObject && top.phase == 0) {
                            top.phase = 1
                            top.valueStartPos = out.length
                        }
                    }
                    out.append(ch)
                    stack.addLast(JsonFrame(isObject = false, openPos = out.length - 1, lastCompletePos = out.length))
                }
                ch == ',' -> {
                    if (top != null) {
                        top.lastCompletePos = out.length
                        top.phase = 0
                        top.valueStartPos = -1
                    }
                    out.append(ch)
                }
                ch == '}' -> {
                    out.append(ch)
                    if (stack.lastOrNull()?.isObject == true) {
                        stack.removeLast()
                        // If we reached the end of the root object cleanly, ignore trailing LLM commentary
                        if (stack.isEmpty()) break
                    }
                }
                ch == ']' -> {
                    out.append(ch)
                    if (stack.lastOrNull()?.isObject == false) {
                        stack.removeLast()
                    }
                }
                else -> {
                    if (top != null) {
                        if (top.isObject && top.phase == 2 && top.valueStartPos < 0) {
                            top.valueStartPos = out.length
                        } else if (!top.isObject && top.phase == 0) {
                            top.phase = 1
                            top.valueStartPos = out.length
                        }
                    }
                    out.append(ch)
                }
            }
        }

        if (stack.isEmpty()) {
            return out.toString()
        }

        val top = stack.last()
        if (inString) {
            if (top.isObject && top.phase == 1) {
                // Truncated mid-key inside an object -> drop the incomplete key cleanly
                out.setLength(top.lastCompletePos.coerceAtMost(out.length))
            } else {
                // Truncated inside a string value -> close the string cleanly
                if (escaped && out.isNotEmpty()) out.setLength(out.length - 1)
                out.append('"')
            }
        } else {
            while (out.isNotEmpty() && out.last().isWhitespace()) out.setLength(out.length - 1)
            val tailToken = if (top.valueStartPos in 0..out.length) {
                out.substring(top.valueStartPos).trim()
            } else ""

            val shouldRollbackTail = when {
                top.isObject && top.phase < 2 -> true // trailing comma, or key without ':'
                top.isObject && top.phase == 2 -> tailToken.isEmpty() || !isCompletePrimitiveOrClosedContainer(tailToken)
                !top.isObject && top.phase == 0 -> true // trailing comma in array
                !top.isObject && top.phase == 1 -> tailToken.isEmpty() || !isCompletePrimitiveOrClosedContainer(tailToken)
                else -> false
            }
            if (shouldRollbackTail) {
                out.setLength(top.lastCompletePos.coerceAtMost(out.length))
            }
        }

        while (out.isNotEmpty() && out.last().isWhitespace()) out.setLength(out.length - 1)
        if (out.isNotEmpty() && out.last() == ',') out.setLength(out.length - 1)
        while (stack.isNotEmpty()) {
            out.append(if (stack.removeLast().isObject) '}' else ']')
        }
        return out.toString()
    }

    private fun isCompletePrimitiveOrClosedContainer(token: String): Boolean {
        if (token.isEmpty()) return false
        if (token == "true" || token == "false" || token == "null") return true
        if (token.endsWith("\"") || token.endsWith("}") || token.endsWith("]")) return true
        // Must be a valid finished JSON number (cannot end with '-', '.', 'e', '+')
        val last = token.last()
        if (!last.isDigit()) return false
        return token.toDoubleOrNull() != null
    }

    private fun rollbackRepairJsonObject(candidate: String): String? {
        var cut = candidate.length
        var attempts = 0
        while (cut > 1 && attempts < 24) {
            val prevComma = candidate.lastIndexOf(',', cut - 1)
            val prevBrace = candidate.lastIndexOf('{', cut - 1)
            val prevBracket = candidate.lastIndexOf('[', cut - 1)
            val boundary = maxOf(prevComma, prevBrace, prevBracket)
            if (boundary <= 0) break
            val sliceEnd = if (candidate[boundary] == ',') boundary else boundary + 1
            val attempt = repairJsonObjectPure(candidate.substring(0, sliceEnd))
            try {
                parseJsonObjectStrict(attempt)
                return attempt
            } catch (_: Exception) {
                cut = boundary
                attempts++
            }
        }
        return null
    }

    fun parseJsonObjectMap(rawJson: String): Map<String, Any?> {
        val clean = extractAndRepairJsonObject(rawJson)
        return parseJsonObjectStrict(clean)
    }

    fun parseAnalysisResult(
        rawJson: String,
        examTrack: PaperAnalysisExamTrack,
        examDisplayName: String,
        subjectFocus: String = "",
    ): PaperAnalysisAiResult {
        val obj = parseJsonObjectMap(rawJson)
        val focusNote = if (subjectFocus.isNotBlank()) " focusing on $subjectFocus" else ""
        val summary = obj.str("executiveSummary").ifBlank {
            "Strategic breakdown for $examDisplayName$focusNote: focus on high-weightage recurring topics, question-format accuracy, and timed negative-marking discipline."
        }

        var easy = obj.int("difficultyEasyPct", 25).coerceIn(0, 100)
        var med = obj.int("difficultyMediumPct", 45).coerceIn(0, 100)
        var hard = obj.int("difficultyHardPct", 30).coerceIn(0, 100)
        val totalDiff = easy + med + hard
        if (totalDiff <= 0) {
            easy = 25; med = 45; hard = 30
        } else if (totalDiff != 100) {
            easy = (easy * 100) / totalDiff
            med = (med * 100) / totalDiff
            hard = (100 - easy - med).coerceAtLeast(0)
        }

        val topics = obj.objList("topics").mapNotNull { item ->
            val name = item.str("name")
            if (name.isEmpty()) return@mapNotNull null
            AnalyzedTopic(
                name = name,
                subject = item.str("subject").ifBlank { "General" },
                weightagePercent = item.int("weightagePercent", 8).coerceIn(1, 100),
                priority = TopicPriority.fromString(item.str("priority")).name,
                trend = TopicTrend.fromString(item.str("trend")).name,
                expectedReason = item.str("expectedReason")
            )
        }.sortedByDescending { it.weightagePercent }
            .ifEmpty {
                listOf(
                    AnalyzedTopic(
                        name = subjectFocus.ifBlank { "Core High-Yield Syllabus" },
                        subject = examTrack.shortName,
                        weightagePercent = 100,
                        priority = TopicPriority.MUST_DO.name,
                        trend = TopicTrend.CONSISTENT.name,
                        expectedReason = "Primary concepts identified for $examDisplayName."
                    )
                )
            }

        val questionTypes = obj.objList("questionTypes").mapNotNull { item ->
            val label = item.str("questionType")
            if (label.isEmpty()) return@mapNotNull null
            QuestionTypeTrend(
                questionType = label,
                sharePercent = item.int("sharePercent", 20).coerceIn(1, 100),
                markingNote = item.str("markingNote")
            )
        }.ifEmpty { defaultQuestionTypesFor(examTrack) }

        val commonTraps = obj.strList("commonTraps").ifEmpty { defaultTrapsFor(examTrack) }
        val predictedQuestions = extractPredictedQuestionsFromMap(obj, idPrefix = "pq")
        val hotTopics = obj.strList("expectedHotTopics")
        val tips = obj.strList("strategyTips")

        val tasks = obj.objList("studyPlanTasks").mapIndexedNotNull { i, item ->
            val topic = item.str("topic")
            val focus = item.str("focusSummary")
            if (topic.isEmpty() && focus.isEmpty()) return@mapIndexedNotNull null
            StudyPlanTask(
                id = item.str("id").ifBlank { "t_${i + 1}" },
                phaseTitle = item.str("phaseTitle").ifBlank { "Phase 1" },
                dayLabel = item.str("dayLabel").ifBlank { "Day ${i + 1}" },
                topic = topic.ifBlank { "Core Revision" },
                focusSummary = focus.ifBlank { "Revise core derivations and practice PYQs." },
                estimatedHours = item.int("estimatedHours", 2).coerceIn(1, 24)
            )
        }.ifEmpty {
            listOf(
                StudyPlanTask(
                    id = "t_1",
                    phaseTitle = "Phase 1: High-Yield Foundation",
                    dayLabel = "Day 1",
                    topic = topics.first().name,
                    focusSummary = "Review core concepts, derivations, and past exam traps.",
                    estimatedHours = 3
                )
            )
        }

        return PaperAnalysisAiResult(
            executiveSummary = summary,
            topics = topics,
            difficultyEasyPct = easy,
            difficultyMediumPct = med,
            difficultyHardPct = hard,
            questionTypes = questionTypes,
            commonTraps = commonTraps,
            predictedQuestions = predictedQuestions,
            expectedHotTopics = hotTopics,
            strategyTips = tips,
            studyPlanTasks = tasks
        )
    }

    fun parsePredictedQuestions(rawJson: String, idPrefix: String = "pq"): List<PredictedQuestion> {
        val obj = parseJsonObjectMap(rawJson)
        return extractPredictedQuestionsFromMap(obj, idPrefix = idPrefix)
    }

    private fun extractPredictedQuestionsFromMap(
        obj: Map<String, Any?>,
        idPrefix: String,
    ): List<PredictedQuestion> {
        return obj.objList("predictedQuestions").mapIndexedNotNull { idx, item ->
            val qText = item.str("questionText")
            val sol = item.str("stepByStepSolution")
            if (qText.isEmpty() || sol.isEmpty()) return@mapIndexedNotNull null
            val rawDiff = item.str("difficulty").uppercase()
            val normDiff = when {
                rawDiff.contains("EASY") -> "EASY"
                rawDiff.contains("HARD") || rawDiff.contains("ADV") -> "HARD"
                else -> "MEDIUM"
            }
            val cleanOptions = item.strList("options").take(4)
            val ans = item.str("correctAnswer").ifBlank { cleanOptions.firstOrNull().orEmpty() }
            PredictedQuestion(
                id = item.str("id").ifBlank { "${idPrefix}_${idx + 1}" },
                topic = item.str("topic").ifBlank { "Core Concept" },
                questionType = item.str("questionType").ifBlank {
                    if (cleanOptions.isNotEmpty()) "Single Choice MCQ" else "Numerical Value"
                },
                difficulty = normDiff,
                questionText = qText,
                options = cleanOptions,
                correctAnswer = ans,
                stepByStepSolution = sol,
                trapWarning = item.str("trapWarning")
            )
        }
    }

    fun defaultQuestionTypesFor(examTrack: PaperAnalysisExamTrack): List<QuestionTypeTrend> = when (examTrack) {
        PaperAnalysisExamTrack.JEE_ADV -> listOf(
            QuestionTypeTrend("Multiple Correct (One or More)", 35, "+4 full / partial / -2 negative — never blind-guess extra options"),
            QuestionTypeTrend("Numerical / Non-Negative Integer", 30, "Decimal rounding & exact value precision; usually zero negative marks"),
            QuestionTypeTrend("Single Correct MCQ", 20, "Multi-concept screening questions (+3/-1); check boundary cases"),
            QuestionTypeTrend("Matrix / List Match & Comprehension", 15, "Stem-linked questions; solve shared setup carefully")
        )
        PaperAnalysisExamTrack.JEE_MAIN -> listOf(
            QuestionTypeTrend("Single Correct MCQs", 80, "20 MCQs per subject (+4/-1); prioritize speed & NCERT clarity"),
            QuestionTypeTrend("Numerical Value Questions", 20, "5 compulsory numericals per subject; watch rounding & sign")
        )
        PaperAnalysisExamTrack.NEET -> listOf(
            QuestionTypeTrend("Direct & Concept MCQs", 72, "NCERT line-by-line recall & numerical accuracy (+4/-1)"),
            QuestionTypeTrend("Statement I / II & Assertion-Reason", 18, "Verify logical 'because' link carefully"),
            QuestionTypeTrend("Match the Following", 10, "Fast elimination using 1-2 confident row anchors")
        )
        PaperAnalysisExamTrack.UPSC -> listOf(
            QuestionTypeTrend("Statement-Based Analytical MCQs", 55, "Distinguish absolute qualifiers ('only', 'always') and statutory details"),
            QuestionTypeTrend("'How Many Pairs' Matching", 30, "Old option-elimination tricks fail; know each pair independently"),
            QuestionTypeTrend("Factual Concept & Map Application", 15, "Cross-link current affairs with static syllabus")
        )
        PaperAnalysisExamTrack.GATE -> listOf(
            QuestionTypeTrend("Single-Choice MCQ (1 & 2 Marks)", 55, "1/3 negative marking; validate dimensional & asymptotic limits"),
            QuestionTypeTrend("NAT (Numerical Answer Type)", 30, "Zero negative marking; pay attention to units & decimal tolerance"),
            QuestionTypeTrend("MSQ (Multiple Select Questions)", 15, "Zero partial credit; test edge cases for every option")
        )
        PaperAnalysisExamTrack.CET -> listOf(
            QuestionTypeTrend("Single-Choice Speed MCQs", 85, "No negative marking; emphasize direct substitution & formula fluency"),
            QuestionTypeTrend("Application / Multi-Step Numericals", 15, "Do not leave blanks — attempt all questions cleanly")
        )
        PaperAnalysisExamTrack.SSC -> listOf(
            QuestionTypeTrend("Speed Aptitude & Reasoning MCQs", 60, "Use ratio, unit-digit & approximation shortcuts under tight time"),
            QuestionTypeTrend("Comprehension, Grammar & Static GK", 40, "High-ROI accuracy zone (+2/-0.5) before lengthy calculations")
        )
        PaperAnalysisExamTrack.CUSTOM -> listOf(
            QuestionTypeTrend("Objective Multiple-Choice", 70, "Check exam marking scheme before guessing"),
            QuestionTypeTrend("Analytical / Numerical / Statement", 30, "Verify units, constraints, and statement qualifiers")
        )
    }

    fun defaultTrapsFor(examTrack: PaperAnalysisExamTrack): List<String> = when (examTrack) {
        PaperAnalysisExamTrack.JEE_ADV -> listOf(
            "Multiple-Correct -2 penalty trap: ticking one doubtful option turns a +1/+2 partial score into -2.",
            "Hidden domain & limiting constraints (e.g., variable mass, non-inertial frame, stereochemistry R/S inversion, function continuity at boundaries).",
            "Decimal precision & unit mismatch in Numerical Value problems (e.g., cm vs m, J vs kJ, log10 vs ln)."
        )
        PaperAnalysisExamTrack.JEE_MAIN -> listOf(
            "Sign convention mistakes in Work-Energy, Electrochemistry Nernst equation, and Lens/Mirror formulas.",
            "Overlooking NCERT Inorganic/Organic exceptions that NTA tests verbatim."
        )
        PaperAnalysisExamTrack.NEET -> listOf(
            "Assertion-Reason trap: both Assertion and Reason are individually true from NCERT, yet Reason does NOT explain Assertion.",
            "Negation words ('NOT', 'incorrect', 'except') and swapped X/Y axes on Biology/Chemistry graphs."
        )
        PaperAnalysisExamTrack.UPSC -> listOf(
            "Extreme modifiers ('exclusively', 'only', 'drastically') and swapped Constitutional vs Statutory body powers.",
            "Confusing 'How many statements/pairs are correct' with old 'which of the following' elimination."
        )
        PaperAnalysisExamTrack.GATE -> listOf(
            "Edge cases in MSQs (n=0, empty set, boundary equality, overflow/zero-indexing) costing the entire question.",
            "Unit conversion traps (Mbps vs MB/s, radians vs degrees, log2 vs ln)."
        )
        else -> listOf(
            "Spending over 2 minutes on a single tricky question and losing easy marks in later sections.",
            "Misreading units or inverse ratios in multi-step numericals."
        )
    }

    fun humanizeAnalysisError(error: Throwable, language: AppLanguage = AppLanguage.EN): String {
        val raw = (error.message ?: "").trim()
        val chain = errorChainText(error)
        val lower = chain.lowercase()
        val isMissingKey = lower.contains("gemini_api_key is missing") ||
            lower.contains("missinggeminiapikey")
        val isInvalidKey = lower.contains("api key not valid") ||
            lower.contains("api_key_invalid") ||
            lower.contains("invalidgeminiapikey") ||
            Regex("\\b(?:401|403)\\b").containsMatchIn(lower) ||
            lower.contains("permission_denied") ||
            lower.contains("permission denied") ||
            lower.contains("unauthenticated")

        return when {
            lower.contains("encrypted") || lower.contains("not read") -> raw.ifBlank { chain }
            error is SecurityException || (lower.contains("uri") && lower.contains("permission")) -> when (language) {
                AppLanguage.HI -> "चयनित PDF/फ़ोटो की फ़ाइल अनुमति समाप्त हो गई है। कृपया फ़ाइल फिर से चुनें और पुनः प्रयास करें।"
                AppLanguage.MR -> "निवडलेल्या PDF/फोटोची परवानगी कालबाह्य झाली आहे. कृपया फाइल पुन्हा निवडा आणि प्रयत्न करा."
                AppLanguage.EN -> "File access expired for one of the selected PDFs/photos. Please re-pick the file and tap Retry."
            }
            isMissingKey -> when (language) {
                AppLanguage.HI -> "Gemini API कुंजी सेट नहीं है। कृपया AI Studio के Secrets पैनल में GEMINI_API_KEY जोड़ें और ऐप को दोबारा बिल्ड करें।"
                AppLanguage.MR -> "Gemini API की सेट केलेली नाही. कृपया AI Studio च्या Secrets पॅनेलमध्ये GEMINI_API_KEY जोडा आणि अॅप पुन्हा बिल्ड करा."
                AppLanguage.EN -> "Gemini API key is not configured. Add GEMINI_API_KEY in the Secrets panel in AI Studio and rebuild the APK."
            }
            isInvalidKey -> when (language) {
                AppLanguage.HI -> "Gemini API कुंजी अमान्य है या अनुमति नहीं है (401/403)। कृपया AI Studio के Secrets पैनल में GEMINI_API_KEY जाँचें।"
                AppLanguage.MR -> "Gemini API की अवैध आहे किंवा परवानगी नाही (401/403). कृपया AI Studio च्या Secrets पॅनेलमध्ये GEMINI_API_KEY तपासा."
                AppLanguage.EN -> "Gemini API key was rejected (401/403). Please verify your GEMINI_API_KEY in the Secrets panel in AI Studio."
            }
            Regex("\\b400\\b").containsMatchIn(lower) || lower.contains("invalid_argument") -> when (language) {
                AppLanguage.HI -> "AI अनुरोध अमान्य था। कृपया पेपर की फ़ाइल या पाठ जांचकर पुनः प्रयास करें।"
                AppLanguage.MR -> "AI विनंती अवैध होती. कृपया पेपर फाइल किंवा मजकूर तपासून पुन्हा प्रयत्न करा."
                AppLanguage.EN -> "The AI request could not be processed. Please simplify or check your paper inputs and retry."
            }
            lower.contains("413") || lower.contains("payload") || lower.contains("too large") || lower.contains("request size") -> when (language) {
                AppLanguage.HI -> "यह PDF सेट बहुत बड़ा है। कृपया एक बार में 1 पेपर अपलोड करें या Topic Search चुनें।"
                AppLanguage.MR -> "हा PDF संच खूप मोठा आहे. कृपया एका वेळी 1 पेपर अपलोड करा किंवा Topic Search वापरा."
                AppLanguage.EN -> "This PDF set is very large. Try uploading one paper at a time or switching to Exam + Topic Search."
            }
            lower.contains("quota") || lower.contains("429") || lower.contains("resource exhausted") || lower.contains("resource_exhausted") -> when (language) {
                AppLanguage.HI -> "AI सेवा अभी बहुत व्यस्त है। कृपया कुछ सेकंड प्रतीक्षा करके पुनः प्रयास करें।"
                AppLanguage.MR -> "AI सेवा सध्या खूप व्यस्त आहे. कृपया काही सेकंद थांबून पुन्हा प्रयत्न करा."
                AppLanguage.EN -> "AI service is temporarily busy. Please wait a few seconds and tap Retry."
            }
            lower.contains("503") || lower.contains("504") || lower.contains("unavailable") || lower.contains("overloaded") -> when (language) {
                AppLanguage.HI -> "AI सर्वर अस्थायी रूप से अनुपलब्ध है। कृपया थोड़ी देर में पुनः प्रयास करें।"
                AppLanguage.MR -> "AI सर्व्हर तात्पुरता उपलब्ध नाही. कृपया थोड्या वेळाने पुन्हा प्रयत्न करा."
                AppLanguage.EN -> "AI server is temporarily unavailable. Please try again shortly."
            }
            lower.contains("timeout") || lower.contains("timed out") || lower.contains("deadline") -> when (language) {
                AppLanguage.HI -> "कठिन समीकरणों के कारण विश्लेषण में अधिक समय लगा। पुनः प्रयास करें या 1 PDF आज़माएं।"
                AppLanguage.MR -> "कठीण समीकरणांमुळे विश्लेषणास वेळ लागला. पुन्हा प्रयत्न करा किंवा 1 PDF निवडा."
                AppLanguage.EN -> "Paper analysis took longer than usual due to heavy equations/pages. Tap Retry or test 1 PDF at a time."
            }
            lower.contains("json") -> when (language) {
                AppLanguage.HI -> "रिपोर्ट फ़ॉर्मेट करते समय आंशिक AI उत्तर मिला। कृपया पुनः प्रयास करें।"
                AppLanguage.MR -> "अहवाल तयार करताना अपूर्ण AI प्रतिसाद मिळाला. कृपया पुन्हा प्रयत्न करा."
                AppLanguage.EN -> "Received a partial response from AI while formatting the report. Please tap Retry."
            }
            raw.isNotBlank() && !raw.startsWith("com.google.") -> raw
            else -> when (language) {
                AppLanguage.HI -> "अभी पेपर विश्लेषण पूरा नहीं हो सका। कृपया पुनः प्रयास करें।"
                AppLanguage.MR -> "सध्या पेपर विश्लेषण पूर्ण करता आले नाही. कृपया पुन्हा प्रयत्न करा."
                AppLanguage.EN -> "Could not complete paper analysis right now. Please tap Retry."
            }
        }
    }

    // ---- Pure Kotlin JSON Reader & Map Helpers ----

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.str(key: String): String =
        (this[key] as? String)?.trim().orEmpty()

    private fun Map<String, Any?>.int(key: String, default: Int): Int = when (val v = this[key]) {
        is Number -> v.toInt()
        is String -> v.trim().toDoubleOrNull()?.toInt() ?: default
        else -> default
    }

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.objList(key: String): List<Map<String, Any?>> =
        (this[key] as? List<*>)?.mapNotNull { it as? Map<String, Any?> }.orEmpty()

    private fun Map<String, Any?>.strList(key: String): List<String> =
        (this[key] as? List<*>)?.mapNotNull { (it as? String)?.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    private fun parseJsonObjectStrict(input: String): Map<String, Any?> {
        val parser = PureJsonParser(input)
        val result = parser.parseObject()
        parser.skipWhitespace()
        if (!parser.isAtEnd()) {
            throw IllegalArgumentException("Unexpected trailing JSON content at pos ${parser.pos}")
        }
        return result
    }

    private class PureJsonParser(private val src: String) {
        var pos = 0

        fun isAtEnd(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            if (isAtEnd()) throw IllegalArgumentException("Unexpected end of JSON")
            return when (val ch = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected char '$ch' at $pos")
            }
        }

        fun parseObject(): Map<String, Any?> {
            skipWhitespace()
            if (isAtEnd() || src[pos] != '{') throw IllegalArgumentException("Expected '{' at $pos")
            pos++
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                if (isAtEnd() || src[pos] != ':') throw IllegalArgumentException("Expected ':' at $pos")
                pos++
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                if (isAtEnd()) throw IllegalArgumentException("Unterminated JSON object")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                if (isAtEnd()) throw IllegalArgumentException("Unterminated JSON array")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            if (isAtEnd() || src[pos] != '"') throw IllegalArgumentException("Expected '\"' at $pos")
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (isAtEnd()) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Bad unicode escape")
                                val hex = src.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun parseBoolean(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4
                true
            } else if (src.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                throw IllegalArgumentException("Invalid boolean at $pos")
            }
        }

        private fun parseNull(): Any? {
            if (src.startsWith("null", pos)) {
                pos += 4
                return null
            }
            throw IllegalArgumentException("Invalid null at $pos")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && (src[pos].isDigit() || src[pos] in ".eE+-")) pos++
            val rawNum = src.substring(start, pos)
            return if (rawNum.contains('.') || rawNum.contains('e', ignoreCase = true)) {
                rawNum.toDouble()
            } else {
                rawNum.toLong()
            }
        }
    }
}
