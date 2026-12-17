package com.example.util

import com.example.model.AppLanguage
import com.example.model.ShortNotes
import com.example.model.StudyItem

object ShortNotesUtils {

    private val LEADING_MARKER_REGEX = Regex("^(?:[•\\-*]+\\s*|\\d+[.)]\\s*)")
    private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?।])\\s+|\\n+")
    private val FORMULA_SIGNAL_REGEX = Regex(
        pattern = "(=|→|∝|√|∫|²|³|±|×|÷|\\bformula\\b|\\blaw\\b|\\brule\\b|सूत्र|नियम)",
        option = RegexOption.IGNORE_CASE
    )

    fun cleanBulletText(raw: String): String =
        raw.trim()
            .replace("**", "")
            .replace(LEADING_MARKER_REGEX, "")
            .replace(Regex("\\s+"), " ")
            .trim()

    fun normalizeShortNotes(
        topicTitle: String,
        summaryPoints: List<String>,
        formulas: List<String>,
        examTip: String,
        item: StudyItem,
        language: AppLanguage
    ): ShortNotes? {
        val cleanedPoints = summaryPoints
            .map(::cleanBulletText)
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .map { it.take(580) }
            .toMutableList()

        val cleanedFormulas = formulas
            .map(::cleanBulletText)
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .map { it.take(380) }
            .toMutableList()

        val cleanedTip = cleanBulletText(examTip).take(900)
        val cleanedTitle = cleanBulletText(topicTitle).take(180)

        // Reject completely empty payloads so model failover can run first.
        if (cleanedPoints.isEmpty() && cleanedFormulas.isEmpty() && cleanedTip.isBlank()) {
            return null
        }

        // Top up crisp points to 4-5 bullets if AI returned fewer than 4
        if (cleanedPoints.size < 4) {
            val supplement = collectPointsFromItem(item, language)
            for (candidate in supplement) {
                if (cleanedPoints.size >= 5) break
                val normalized = candidate.lowercase()
                if (cleanedPoints.none { it.lowercase() == normalized || it.lowercase().contains(normalized) || normalized.contains(it.lowercase()) }) {
                    cleanedPoints.add(candidate.take(580))
                }
            }
        }

        if (cleanedFormulas.isEmpty()) {
            cleanedFormulas.addAll(extractFormulasFromItem(item).take(4))
        }

        val finalTitle = cleanedTitle.ifBlank { buildDefaultTopicTitle(item, language) }.take(180)
        val finalTip = cleanedTip.ifBlank { buildDefaultExamTip(item, language) }.take(900)

        return ShortNotes(
            topicTitle = finalTitle,
            summaryPoints = cleanedPoints.take(5),
            formulas = cleanedFormulas.take(4),
            examTip = finalTip
        )
    }

    fun buildFallbackFromStudyItem(
        item: StudyItem,
        language: AppLanguage
    ): ShortNotes {
        val points = collectPointsFromItem(item, language)
            .distinctBy { it.lowercase() }
            .take(5)
            .ifEmpty {
                listOf(
                    item.questionText.trim().take(240).ifBlank { defaultRevisionFallbackLine(language) }
                )
            }
        val formulas = extractFormulasFromItem(item).take(4)
        val title = buildDefaultTopicTitle(item, language)
        val tip = buildDefaultExamTip(item, language)

        return ShortNotes(
            topicTitle = title,
            summaryPoints = points,
            formulas = formulas,
            examTip = tip
        )
    }

    private fun collectPointsFromItem(
        item: StudyItem,
        language: AppLanguage
    ): List<String> {
        val result = mutableListOf<String>()

        if (item.keyConcept.isNotBlank()) {
            item.keyConcept
                .split(SENTENCE_SPLIT_REGEX)
                .map(::cleanBulletText)
                .filter { it.length >= 12 }
                .take(3)
                .forEach { result.add(it.take(260)) }
        }

        item.steps
            .filter { it.title.isNotBlank() || it.explanation.isNotBlank() }
            .take(4)
            .forEach { step ->
                val title = cleanBulletText(step.title)
                val firstSentence = step.explanation
                    .split(SENTENCE_SPLIT_REGEX)
                    .map(::cleanBulletText)
                    .firstOrNull { it.isNotBlank() }
                    .orEmpty()
                val combined = when {
                    title.isNotBlank() && firstSentence.isNotBlank() ->
                        if (firstSentence.startsWith(title, ignoreCase = true)) firstSentence else "$title: $firstSentence"
                    title.isNotBlank() -> title
                    else -> firstSentence
                }
                if (combined.isNotBlank()) {
                    result.add(combined.take(260))
                }
            }

        val cleanAnswer = cleanBulletText(item.finalAnswer)
        if (cleanAnswer.isNotBlank() && !cleanAnswer.startsWith("See ", ignoreCase = true)) {
            val prefix = when (language) {
                AppLanguage.EN -> "Final Result"
                AppLanguage.HI -> "अंतिम उत्तर"
                AppLanguage.MR -> "अंतिम उत्तर"
            }
            result.add("$prefix: ${cleanAnswer.take(220)}")
        }

        return result.distinctBy { it.lowercase() }
    }

    private fun extractFormulasFromItem(item: StudyItem): List<String> {
        val candidates = mutableListOf<String>()
        item.shortcutMethod?.takeIf { it.isNotBlank() }?.let { shortcut ->
            candidates.add(cleanBulletText(shortcut).take(220))
        }

        val sources = buildList {
            if (item.keyConcept.isNotBlank()) add(item.keyConcept)
            item.steps.forEach { add(it.explanation) }
        }

        for (block in sources) {
            block.split(SENTENCE_SPLIT_REGEX)
                .map(::cleanBulletText)
                .filter { it.length in 5..220 && FORMULA_SIGNAL_REGEX.containsMatchIn(it) }
                .forEach { candidates.add(it) }
        }

        return candidates
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .take(4)
    }

    private fun buildDefaultTopicTitle(
        item: StudyItem,
        language: AppLanguage
    ): String {
        val subject = cleanBulletText(item.subject)
            .takeIf { it.isNotBlank() && !it.equals("Auto", ignoreCase = true) }
        val snippet = cleanBulletText(item.questionText)
            .substringBefore('\n')
            .take(72)
            .trimEnd('.', ':', '-', ' ')

        return when {
            subject != null && snippet.isNotBlank() -> "$subject — $snippet".take(160)
            subject != null -> subject.take(160)
            snippet.isNotBlank() -> snippet.take(160)
            else -> when (language) {
                AppLanguage.EN -> "Quick Revision Notes"
                AppLanguage.HI -> "त्वरित रिवीज़न नोट्स"
                AppLanguage.MR -> "त्वरित उजळणी नोट्स"
            }
        }
    }

    private fun buildDefaultExamTip(
        item: StudyItem,
        language: AppLanguage
    ): String {
        val trap = item.commonTraps?.firstOrNull { it.isNotBlank() }?.let(::cleanBulletText)
        if (!trap.isNullOrBlank()) return trap.take(600)

        val verification = item.verificationNote?.takeIf { it.isNotBlank() }?.let(::cleanBulletText)
        if (!verification.isNullOrBlank()) return verification.take(600)

        val shortcut = item.shortcutMethod?.takeIf { it.isNotBlank() }?.let(::cleanBulletText)
        if (!shortcut.isNullOrBlank()) return shortcut.take(600)

        return when (language) {
            AppLanguage.EN -> "Double-check units, signs, and boundary values before locking your final answer."
            AppLanguage.HI -> "अंतिम उत्तर चुनने से पहले इकाइयों (units), चिह्नों (+/−) और मानों की दोबारा जांच करें।"
            AppLanguage.MR -> "अंतिम उत्तर निवडण्यापूर्वी एकके (units), चिन्हे (+/−) आणि किमती पुन्हा तपासा."
        }
    }

    private fun defaultRevisionFallbackLine(language: AppLanguage): String = when (language) {
        AppLanguage.EN -> "Review the step-by-step derivation and key concept carefully."
        AppLanguage.HI -> "चरण-दर-चरण हल और मुख्य अवधारणा को ध्यान से दोहराएं।"
        AppLanguage.MR -> "टप्प्याटप्प्याने दिलेले उत्तर आणि मुख्य संकल्पना नीट उजळणी करा."
    }
}
