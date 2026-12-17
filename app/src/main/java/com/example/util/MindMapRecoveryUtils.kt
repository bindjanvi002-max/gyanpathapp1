package com.example.util

import com.example.model.AppLanguage
import com.example.model.MindMapAiResult
import com.example.model.MindMapBranch
import com.example.model.MindMapLeafNode

object MindMapRecoveryUtils {

    fun buildFallbackMindMap(
        topicTitleHint: String,
        subjectHint: String,
        subtopics: List<String>,
        formulasAndFacts: List<String>,
        pastedText: String,
        attachmentLabels: List<String>,
        language: AppLanguage,
    ): MindMapAiResult {
        val cleanTitle = topicTitleHint.trim()
            .ifBlank {
                subtopics.firstOrNull()?.take(60)
                    ?: attachmentLabels.firstOrNull()?.substringBeforeLast('.')?.take(60)
                    ?: "Study Mind Map"
            }
        val cleanSubject = subjectHint.trim().ifBlank { "General" }

        val textSentences = pastedText
            .split(Regex("(?<=[.!?\\n।])\\s+"))
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.length >= 16 }

        val allConcepts = (subtopics + textSentences)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(12)

        val allFormulas = formulasAndFacts
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(8)

        val coreLabel = when (language) {
            AppLanguage.EN -> "Core Concepts"
            AppLanguage.HI -> "मुख्य अवधारणाएँ"
            AppLanguage.MR -> "मुख्य संकल्पना"
        }
        val keyPointsLabel = when (language) {
            AppLanguage.EN -> "Key Takeaways"
            AppLanguage.HI -> "प्रमुख बिंदु"
            AppLanguage.MR -> "महत्त्वाचे मुद्दे"
        }
        val formulaBranchLabel = when (language) {
            AppLanguage.EN -> "Formulas & Rules"
            AppLanguage.HI -> "सूत्र व नियम"
            AppLanguage.MR -> "सूत्रे व नियम"
        }
        val examTipText = when (language) {
            AppLanguage.EN -> "Revise definitions, units, and boundary cases before attempting MCQs."
            AppLanguage.HI -> "MCQ हल करने से पहले परिभाषा, मात्रक और शर्तें दोहराएं।"
            AppLanguage.MR -> "MCQ सोडवण्यापूर्वी व्याख्या, एकके आणि अटी उजळणी करा."
        }

        val branches = mutableListOf<MindMapBranch>()

        if (allConcepts.isNotEmpty()) {
            val mid = (allConcepts.size + 1) / 2
            val firstHalf = allConcepts.take(mid)
            val secondHalf = allConcepts.drop(mid)

            branches.add(
                MindMapBranch(
                    id = "b_1",
                    title = coreLabel,
                    summary = firstHalf.firstOrNull()?.take(140) ?: cleanTitle,
                    colorIndex = 0,
                    nodes = firstHalf.take(4).mapIndexed { i, text ->
                        MindMapLeafNode(
                            id = "n_1_${i + 1}",
                            title = text.take(44).trimEnd('.', ',', ';'),
                            detail = text.take(240),
                            formulaOrFact = allFormulas.getOrNull(i).orEmpty(),
                            examTip = if (i == 0) examTipText else ""
                        )
                    }
                )
            )
            if (secondHalf.isNotEmpty()) {
                branches.add(
                    MindMapBranch(
                        id = "b_2",
                        title = keyPointsLabel,
                        summary = secondHalf.firstOrNull()?.take(140) ?: cleanTitle,
                        colorIndex = 1,
                        nodes = secondHalf.take(4).mapIndexed { i, text ->
                            MindMapLeafNode(
                                id = "n_2_${i + 1}",
                                title = text.take(44).trimEnd('.', ',', ';'),
                                detail = text.take(240),
                                formulaOrFact = "",
                                examTip = ""
                            )
                        }
                    )
                )
            }
        }

        if (allFormulas.isNotEmpty()) {
            branches.add(
                MindMapBranch(
                    id = "b_${branches.size + 1}",
                    title = formulaBranchLabel,
                    summary = allFormulas.first().take(140),
                    colorIndex = branches.size % 7,
                    nodes = allFormulas.take(4).mapIndexed { i, f ->
                        MindMapLeafNode(
                            id = "n_f_${i + 1}",
                            title = f.take(44),
                            detail = f.take(240),
                            formulaOrFact = f,
                            examTip = examTipText
                        )
                    }
                )
            )
        }

        if (branches.isEmpty()) {
            val sourceDesc = attachmentLabels.joinToString(", ").take(120).ifBlank { cleanTitle }
            branches.add(
                MindMapBranch(
                    id = "b_1",
                    title = coreLabel,
                    summary = sourceDesc,
                    colorIndex = 0,
                    nodes = listOf(
                        MindMapLeafNode(
                            id = "n_1_1",
                            title = cleanTitle.take(44),
                            detail = "$cleanTitle ($cleanSubject) — ${examTipText}",
                            formulaOrFact = "",
                            examTip = examTipText
                        )
                    )
                )
            )
        }

        return MindMapAiResult(
            title = cleanTitle.take(150),
            subject = cleanSubject.take(60),
            centralTopic = cleanTitle.take(80),
            centralSummary = (allConcepts.firstOrNull() ?: "$cleanTitle — structured visual revision overview.").take(800),
            branches = branches
        )
    }
}
