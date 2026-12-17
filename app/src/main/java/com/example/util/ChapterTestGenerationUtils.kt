package com.example.util

import com.example.model.ChapterTestScoringMode

object ChapterTestGenerationUtils {

    private const val MIN_SUBSTANTIAL_NOTES_CHARS = 180

    fun isTopicOnlyInput(
        hasMediaUploads: Boolean,
        pastedText: String,
    ): Boolean = !hasMediaUploads && pastedText.trim().length < MIN_SUBSTANTIAL_NOTES_CHARS

    fun buildTopicDescriptor(
        chapterTitleHint: String,
        subjectHint: String,
        classOrExamHint: String,
        pastedText: String,
    ): String {
        val parts = listOf(
            chapterTitleHint.trim(),
            subjectHint.trim(),
            classOrExamHint.trim()
        ).filter { it.isNotBlank() }
        val base = parts.joinToString(" | ")
        val snippet = pastedText.trim().take(180)
        return when {
            base.isNotBlank() && snippet.isNotBlank() -> "$base | Note: $snippet"
            base.isNotBlank() -> base
            else -> snippet
        }
    }

    fun minimumAcceptableQuestions(scoringMode: ChapterTestScoringMode): Int = when (scoringMode) {
        ChapterTestScoringMode.COMPETITIVE -> 40
        ChapterTestScoringMode.STANDARD -> 40
    }

    fun nextTopUpRequestCount(
        currentUniqueCount: Int,
        targetCount: Int,
        maxPerCall: Int = 10,
    ): Int {
        val deficit = (targetCount - currentUniqueCount).coerceAtLeast(0)
        return deficit.coerceIn(0, maxPerCall)
    }

    fun parseSyllabusResearchText(
        rawText: String,
        fallbackChapter: String,
        fallbackSubject: String,
    ): Triple<List<String>, List<String>, List<String>> {
        val cleaned = rawText.trim()
        if (cleaned.isBlank()) {
            return Triple(
                listOfNotNull(fallbackChapter.trim().takeIf { it.isNotBlank() }),
                emptyList(),
                emptyList()
            )
        }

        val concepts = mutableListOf<String>()
        val formulas = mutableListOf<String>()
        val problems = mutableListOf<String>()
        var currentBucket = 0 // 0 = concepts, 1 = formulas, 2 = problems

        cleaned.lines().forEach { rawLine ->
            val line = rawLine.trim()
                .replace("**", "")
                .removePrefix("- ")
                .removePrefix("* ")
                .removePrefix("• ")
                .trim()
            if (line.isEmpty()) return@forEach
            val upper = line.uppercase()
            when {
                upper.startsWith("CONCEPTS:") || upper.startsWith("TOPICS:") || upper.startsWith("SUBTOPICS:") -> {
                    currentBucket = 0
                    val inline = line.substringAfter(":").trim()
                    if (inline.isNotEmpty() && concepts.size < 18) concepts.add(inline.take(240))
                }
                upper.startsWith("FORMULAS:") || upper.startsWith("LAWS:") || upper.startsWith("FACTS:") || upper.startsWith("FORMULAS_FACTS:") -> {
                    currentBucket = 1
                    val inline = line.substringAfter(":").trim()
                    if (inline.isNotEmpty() && formulas.size < 16) formulas.add(inline.take(240))
                }
                upper.startsWith("PROBLEMS:") || upper.startsWith("QUESTIONS:") || upper.startsWith("PATTERNS:") || upper.startsWith("EXAM_PATTERNS:") -> {
                    currentBucket = 2
                    val inline = line.substringAfter(":").trim()
                    if (inline.isNotEmpty() && problems.size < 14) problems.add(inline.take(240))
                }
                else -> {
                    when (currentBucket) {
                        0 -> if (concepts.size < 18) concepts.add(line.take(240))
                        1 -> if (formulas.size < 16) formulas.add(line.take(240))
                        2 -> if (problems.size < 14) problems.add(line.take(240))
                    }
                }
            }
        }

        if (concepts.isEmpty() && formulas.isEmpty() && problems.isEmpty()) {
            val fallbackLabel = listOf(fallbackChapter.trim(), fallbackSubject.trim())
                .filter { it.isNotBlank() }
                .joinToString(" - ")
            if (fallbackLabel.isNotBlank()) concepts.add(fallbackLabel)
        }
        return Triple(concepts, formulas, problems)
    }
}
