package com.example.model

import androidx.annotation.Keep

enum class ChapterNotesStage {
    IDLE,
    RESEARCHING_SYLLABUS,
    GENERATING_NOTES_DIAGRAM,
    FINALIZING,
    DONE
}

data class ChapterNotesProgress(
    val stage: ChapterNotesStage = ChapterNotesStage.IDLE,
    val detail: String = "",
)

enum class DiagramTier(val code: String) {
    CORE("CORE"),
    MECHANISM("MECHANISM"),
    APPLICATION("APPLICATION"),
    TRAP("TRAP");

    companion object {
        fun fromCode(raw: String?): DiagramTier =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: CORE
    }
}

@Keep
data class ChapterNoteSection(
    val id: String = "",
    val heading: String = "",
    val summary: String = "",
    val keyPoints: List<String> = emptyList(),
    val formulasOrFacts: List<String> = emptyList(),
    val memoryHook: String = "",
)

@Keep
data class DiagramNode(
    val id: String = "",
    val label: String = "",
    val subtitle: String = "",
    val detail: String = "",
    val formulaOrFact: String = "",
    val tier: String = DiagramTier.CORE.code,
) {
    fun tierEnum(): DiagramTier = DiagramTier.fromCode(tier)
}

@Keep
data class DiagramEdge(
    val fromId: String = "",
    val toId: String = "",
    val relationLabel: String = "",
)

@Keep
data class PreparedChapterNotes(
    val id: String = "",
    val userId: String = "",
    val chapterName: String = "",
    val subject: String = "General",
    val classOrExam: String = "",
    val overview: String = "",
    val sections: List<ChapterNoteSection> = emptyList(),
    val keyFormulas: List<String> = emptyList(),
    val workedExample: String = "",
    val examTraps: List<String> = emptyList(),
    val diagramTitle: String = "",
    val diagramNodes: List<DiagramNode> = emptyList(),
    val diagramEdges: List<DiagramEdge> = emptyList(),
    val tutorExplanations: Map<String, String> = emptyMap(),
    val webSources: List<QuizSource> = emptyList(),
    val primaryLanguage: String = AppLanguage.EN.code,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
) {
    fun tutorScriptFor(language: AppLanguage): String =
        tutorExplanations[language.code]?.takeIf { it.isNotBlank() }
            ?: tutorExplanations[AppLanguage.EN.code]?.takeIf { it.isNotBlank() }
            ?: tutorExplanations.values.firstOrNull { it.isNotBlank() }
            ?: overview
}

data class ChapterNotesAiResult(
    val chapterName: String,
    val subject: String,
    val classOrExam: String,
    val overview: String,
    val sections: List<ChapterNoteSection>,
    val keyFormulas: List<String>,
    val workedExample: String,
    val examTraps: List<String>,
    val diagramTitle: String,
    val diagramNodes: List<DiagramNode>,
    val diagramEdges: List<DiagramEdge>,
    val tutorEn: String,
    val tutorHi: String,
    val tutorMr: String,
    val webSources: List<QuizSource> = emptyList(),
)
