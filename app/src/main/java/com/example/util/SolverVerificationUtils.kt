package com.example.util

import com.example.model.QuizSource
import com.example.model.SolvedQuestionResult

enum class SearchVerdictStatus {
    CONFIRMED,
    CORRECTED,
    INCONCLUSIVE
}

data class SearchVerificationVerdict(
    val status: SearchVerdictStatus,
    val verifiedAnswer: String,
    val summary: String,
    val sources: List<QuizSource>
)

object SolverVerificationUtils {

    private val MCQ_OPTION_MARKER_REGEX = Regex(
        pattern = "(?:^|\\s)(?:\\(?[A-Da-d]\\)|[A-Da-d]\\.|Option\\s+[A-Da-d]\\b)",
        option = RegexOption.MULTILINE
    )

    private val OPTION_CHOICE_IN_ANSWER_REGEX = Regex(
        pattern = "(?:\\bOption\\s*[A-Da-d]\\b|\\([A-Da-d]\\)|\\b[A-Da-d]\\s*[).:])",
        option = RegexOption.IGNORE_CASE
    )

    private val UNCERTAINTY_MARKERS = listOf(
        "uncertain",
        "cannot verify",
        "unable to verify",
        "not sure",
        "approximate",
        "approx",
        "guess",
        "illegible",
        "blurry",
        "might be",
        "possibly"
    )

    fun containsMultipleChoiceOptions(questionText: String): Boolean {
        val matches = MCQ_OPTION_MARKER_REGEX.findAll(questionText).count()
        return matches >= 2
    }

    fun needsFastMathOrOptionRecheck(result: SolvedQuestionResult): Boolean {
        val note = result.verificationNote?.trim().orEmpty()
        if (note.isBlank()) return true

        val lowerNote = note.lowercase()
        if (UNCERTAINTY_MARKERS.any { it in lowerNote }) return true

        val lowerAns = result.finalAnswer.trim().lowercase()
        if (lowerAns.isBlank() || lowerAns.startsWith("see ")) return true

        // If the problem clearly includes MCQ options, verify the finalAnswer explicitly anchors an option or checked value.
        if (containsMultipleChoiceOptions(result.questionText)) {
            val citesOptionInAnswer = OPTION_CHOICE_IN_ANSWER_REGEX.containsMatchIn(result.finalAnswer)
            val citesOptionInNote = OPTION_CHOICE_IN_ANSWER_REGEX.containsMatchIn(note) || "option" in lowerNote
            if (!citesOptionInAnswer && !citesOptionInNote) {
                return true
            }
        }
        return false
    }

    fun parseSearchVerificationText(
        rawText: String,
        sources: List<QuizSource>
    ): SearchVerificationVerdict {
        val cleaned = rawText.trim()
        if (cleaned.isBlank()) {
            return SearchVerificationVerdict(
                status = SearchVerdictStatus.INCONCLUSIVE,
                verifiedAnswer = "",
                summary = "",
                sources = sources
            )
        }

        var status = SearchVerdictStatus.INCONCLUSIVE
        var verifiedAnswer = ""
        val summaryLines = mutableListOf<String>()
        var inSummary = false

        cleaned.lines().forEach { rawLine ->
            val line = rawLine.trim().replace("**", "")
            val upper = line.uppercase()
            when {
                upper.startsWith("VERDICT:") -> {
                    val v = line.substringAfter(":").trim().uppercase()
                    status = when {
                        "CORRECT" in v || "WRONG" in v || "UPDATE" in v || "MISMATCH" in v ->
                            SearchVerdictStatus.CORRECTED
                        "CONFIRM" in v || "MATCH" in v || "VERIFIED" in v ->
                            SearchVerdictStatus.CONFIRMED
                        else -> SearchVerdictStatus.INCONCLUSIVE
                    }
                    inSummary = false
                }
                upper.startsWith("VERIFIED_ANSWER:") || upper.startsWith("VERIFIED ANSWER:") -> {
                    verifiedAnswer = line.substringAfter(":").trim()
                    inSummary = false
                }
                upper.startsWith("SUMMARY:") -> {
                    val rest = line.substringAfter(":").trim()
                    if (rest.isNotEmpty()) summaryLines.add(rest)
                    inSummary = true
                }
                inSummary && line.isNotEmpty() -> summaryLines.add(line)
            }
        }

        val finalSummary = summaryLines.joinToString(" ").trim()
            .ifBlank {
                cleaned.lines()
                    .map { it.trim().replace("**", "") }
                    .filter {
                        it.isNotEmpty() &&
                            !it.uppercase().startsWith("VERDICT:") &&
                            !it.uppercase().startsWith("VERIFIED_ANSWER:") &&
                            !it.uppercase().startsWith("VERIFIED ANSWER:")
                    }
                    .joinToString(" ")
                    .take(450)
            }

        return SearchVerificationVerdict(
            status = status,
            verifiedAnswer = verifiedAnswer,
            summary = finalSummary,
            sources = sources
        )
    }

    fun mergeVerificationNote(
        existingNote: String?,
        searchSummary: String,
        wasCorrected: Boolean
    ): String {
        val cleanExisting = existingNote?.trim().orEmpty()
        val cleanSearch = searchSummary.trim()
        val prefix = if (wasCorrected) {
            "Google Search Correction"
        } else {
            "Google Search Confirmed"
        }
        val searchClause = if (cleanSearch.isNotEmpty()) "$prefix: $cleanSearch" else prefix

        return when {
            cleanExisting.isBlank() -> searchClause.take(1150)
            cleanExisting.contains(prefix, ignoreCase = true) -> searchClause.take(1150)
            wasCorrected -> searchClause.take(1150)
            else -> "$searchClause | Auto-check: $cleanExisting".take(1150)
        }
    }
}
