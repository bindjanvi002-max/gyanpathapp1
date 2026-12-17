package com.example.model

import androidx.annotation.Keep

enum class PageSourceType(val code: String) {
    CAMERA("CAMERA"),
    GALLERY("GALLERY"),
    PDF_PAGE("PDF_PAGE");

    companion object {
        fun fromCode(raw: String?): PageSourceType =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: GALLERY
    }
}

enum class PageQuestionCategory(val code: String) {
    MCQ("MCQ"),
    TRAP_ALERT("TRAP_ALERT"),
    ASSERTION_REASON("ASSERTION_REASON");

    companion object {
        fun fromCode(raw: String?): PageQuestionCategory {
            val clean = raw.orEmpty().trim().uppercase()
            return when {
                clean.contains("ASSERT") || clean.contains("REASON") -> ASSERTION_REASON
                clean.contains("TRAP") || clean.contains("EXCEPT") -> TRAP_ALERT
                else -> MCQ
            }
        }
    }
}

enum class PageQuestionFilter {
    ALL, MCQ, TRAP_ALERT, ASSERTION_REASON
}

enum class PageExtractorStage {
    PREPARING_PAGE,
    SCANNING_LINES,
    SAVING_BANK,
    DONE
}

data class PageExtractorProgress(
    val stage: PageExtractorStage = PageExtractorStage.PREPARING_PAGE,
    val detail: String = ""
)

@Keep
data class ExtractedLineQuestion(
    val id: String = "",
    val lineNumber: Int = 1,
    val pageSection: String = "",
    val quotedLine: String = "",
    val category: String = PageQuestionCategory.MCQ.code,
    val questionText: String = "",
    val options: List<String> = emptyList(),
    val correctIndex: Int = 0,
    val hint: String = "",
    val trapNote: String = "",
    val explanation: String = "",
    val highYield: Boolean = true,
) {
    fun categoryEnum(): PageQuestionCategory = PageQuestionCategory.fromCode(category)
}

@Keep
data class TextbookPageAnalysis(
    val id: String = "",
    val userId: String = "",
    val title: String = "",
    val subject: String = "Science",
    val examTrack: String = "NEET",
    val sourceType: String = PageSourceType.GALLERY.code,
    val sourceLabel: String = "",
    val pdfPageNumber: Int = 1,
    val language: String = AppLanguage.EN.code,
    val pageSummary: String = "",
    val questions: List<ExtractedLineQuestion> = emptyList(),
    val attemptedAnswers: Map<String, Int> = emptyMap(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
) {
    fun appLanguage(): AppLanguage = AppLanguage.fromCode(language)
    fun sourceEnum(): PageSourceType = PageSourceType.fromCode(sourceType)
}

data class PageQuizStats(
    val total: Int,
    val answered: Int,
    val correct: Int,
    val wrong: Int,
    val accuracyPercent: Int,
)

data class PageExtractionAiResult(
    val detectedTitle: String,
    val detectedSubject: String,
    val pageSummary: String,
    val questions: List<ExtractedLineQuestion>,
)
