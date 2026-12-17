package com.example.util

import com.example.localization.PageExtractorStrings
import com.example.model.AppLanguage
import com.example.model.DoubtQuestionContext
import com.example.model.ExtractedLineQuestion
import com.example.model.PageExtractionAiResult
import com.example.model.PageQuestionCategory
import com.example.model.PageQuestionFilter
import com.example.model.PageQuizStats
import com.example.model.TextbookPageAnalysis
import kotlin.math.roundToInt

/**
 * Pure-Kotlin utilities for normalizing, scoring, filtering, and narrating
 * line-by-line extracted textbook exam questions (safe on JVM without Android stubs).
 */
object PageQuestionUtils {

    fun normalizeOptionsAndIndex(
        rawOptions: List<String>,
        rawCorrectIndex: Int,
        category: PageQuestionCategory,
    ): Pair<List<String>, Int> {
        val cleaned = rawOptions
            .map { it.trim().take(280) }
            .filter { it.isNotBlank() }
            .take(4)

        val padded = if (cleaned.size >= 4) {
            cleaned
        } else if (category == PageQuestionCategory.ASSERTION_REASON) {
            val defaults = listOf(
                "Both A and R are true, and R is the correct explanation of A",
                "Both A and R are true, but R is not the correct explanation of A",
                "A is true, but R is false",
                "Both A and R are false"
            )
            cleaned + defaults.drop(cleaned.size)
        } else {
            val fill = listOf("Statement I only", "Statement II only", "Both I and II", "None of the above")
            cleaned + fill.drop(cleaned.size)
        }.take(4)

        val safeIndex = rawCorrectIndex.coerceIn(0, padded.lastIndex)
        return padded to safeIndex
    }

    fun filterQuestions(
        questions: List<ExtractedLineQuestion>,
        filter: PageQuestionFilter,
    ): List<ExtractedLineQuestion> = when (filter) {
        PageQuestionFilter.ALL -> questions
        PageQuestionFilter.MCQ -> questions.filter { it.categoryEnum() == PageQuestionCategory.MCQ }
        PageQuestionFilter.TRAP_ALERT -> questions.filter { it.categoryEnum() == PageQuestionCategory.TRAP_ALERT }
        PageQuestionFilter.ASSERTION_REASON -> questions.filter { it.categoryEnum() == PageQuestionCategory.ASSERTION_REASON }
    }

    fun calculateQuizStats(
        questions: List<ExtractedLineQuestion>,
        attemptedAnswers: Map<String, Int>,
    ): PageQuizStats {
        if (questions.isEmpty()) {
            return PageQuizStats(total = 0, answered = 0, correct = 0, wrong = 0, accuracyPercent = 0)
        }
        var answered = 0
        var correct = 0
        var wrong = 0
        questions.forEach { q ->
            val chosen = attemptedAnswers[q.id]
            if (chosen != null && chosen in q.options.indices) {
                answered++
                if (chosen == q.correctIndex) correct++ else wrong++
            }
        }
        val accuracy = if (answered > 0) ((correct * 100f) / answered.toFloat()).roundToInt() else 0
        return PageQuizStats(
            total = questions.size,
            answered = answered,
            correct = correct,
            wrong = wrong,
            accuracyPercent = accuracy
        )
    }

    fun buildSpeechScript(
        question: ExtractedLineQuestion,
        strings: PageExtractorStrings,
    ): String = buildString {
        if (question.quotedLine.isNotBlank()) {
            append(strings.speechLinePrefix)
            append(' ')
            append(question.quotedLine.trim())
            append(". ")
        }
        append(question.questionText.trim())
        append(". ")
        val answerText = question.options.getOrNull(question.correctIndex).orEmpty()
        if (answerText.isNotBlank()) {
            val letter = listOf("A", "B", "C", "D").getOrElse(question.correctIndex) { "${question.correctIndex + 1}" }
            append("$letter: $answerText. ")
        }
        if (question.explanation.isNotBlank()) {
            append(question.explanation.trim())
            append(". ")
        }
        if (question.trapNote.isNotBlank()) {
            append(strings.speechTrapPrefix)
            append(' ')
            append(question.trapNote.trim())
        }
    }

    fun buildDoubtContext(
        question: ExtractedLineQuestion,
        analysis: TextbookPageAnalysis,
        selectedIndex: Int?,
    ): DoubtQuestionContext {
        val enrichedStem = buildString {
            if (question.quotedLine.isNotBlank()) {
                appendLine("[Textbook Line #${question.lineNumber}]: \"${question.quotedLine.trim()}\"")
            }
            append(question.questionText.trim())
        }
        val enrichedExplanation = buildString {
            append(question.explanation.trim())
            if (question.trapNote.isNotBlank()) {
                if (isNotEmpty()) appendLine()
                append("Examiner Trap: ${question.trapNote.trim()}")
            }
        }
        return DoubtQuestionContext(
            id = "${analysis.id}_${question.id}",
            question = enrichedStem,
            options = question.options,
            correctIndex = question.correctIndex,
            selectedIndex = selectedIndex,
            explanation = enrichedExplanation,
            sourceLanguage = analysis.appLanguage(),
            examTrack = analysis.examTrack
        )
    }

    fun buildFallbackExtraction(
        titleHint: String,
        subjectHint: String,
        examLabel: String,
        language: AppLanguage,
        rawSnippet: String = "",
    ): PageExtractionAiResult {
        val safeTitle = titleHint.trim().ifBlank { "$examLabel Textbook Page" }
        val safeSubject = subjectHint.trim().ifBlank { "General Science" }
        val previewLine = rawSnippet.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.length >= 20 }
            ?.take(220)
            ?: "Core definitions, exceptions, equations, and diagram conditions shown on this $safeTitle page."

        val (summary, trap, explanation, qPrompt) = when (language) {
            AppLanguage.HI -> listOf(
                "$safeTitle पृष्ठ से मुख्य संकल्पनाओं, परिभाषाओं और परीक्षा-उपयोगी अपवादों का विश्लेषण।",
                "अक्सर छात्र शर्तों (जैसे केवल/हमेशा/अधिकतम/न्यूनतम) और इकाइयों में गलती करते हैं।",
                "पेज पर दी गई मुख्य शर्तों, संख्यात्मक मानों और अपवादों को मूल सिद्धांत के साथ मिलाकर सही विकल्प चुनें।",
                "$safeTitle पृष्ठ के अनुसार, इस मुख्य सिद्धांत के लिए कौन सा कथन सबसे सटीक है?"
            )
            AppLanguage.MR -> listOf(
                "$safeTitle पानावरील मुख्य संकल्पना, व्याख्या आणि परीक्षा-उपयुक्त अपवादांचे विश्लेषण.",
                "अनेकदा विद्यार्थी अटी (जसे केवळ/नेहमी/कमाल/किमान) आणि एककांमध्ये चूक करतात.",
                "पानावरील मुख्य अटी, संख्यात्मक मूल्ये आणि अपवाद मूळ तत्त्वाशी जोडून अचूक पर्याय निवडा.",
                "$safeTitle पानानुसार खालीलपैकी कोणते विधान मूळ तत्त्वाचे अचूक वर्णन करते?"
            )
            AppLanguage.EN -> listOf(
                "Line-by-line revision extract from $safeTitle highlighting core facts, conditions, and exam traps.",
                "Examiners commonly invert boundary words such as always/never, units, or exception clauses on this page.",
                "Match every condition directly against the textbook statement and verify units or limiting cases before selecting.",
                "Which statement accurately reflects the core condition stated in this $safeTitle textbook excerpt?"
            )
        }

        val defaultQuestions = listOf(
            ExtractedLineQuestion(
                id = "lq_1",
                lineNumber = 1,
                pageSection = "Core Concept",
                quotedLine = previewLine,
                category = PageQuestionCategory.MCQ.code,
                questionText = qPrompt,
                options = listOf(
                    "Direct textbook condition holds under stated limits",
                    "Condition holds without any limiting exceptions",
                    "Reversed proportionality regardless of units",
                    "Independent of temperature or medium parameters"
                ),
                correctIndex = 0,
                hint = "Check the exact boundary wording on the textbook page.",
                trapNote = trap,
                explanation = explanation,
                highYield = true
            )
        )

        return PageExtractionAiResult(
            detectedTitle = safeTitle,
            detectedSubject = safeSubject,
            pageSummary = summary,
            questions = defaultQuestions
        )
    }
}
