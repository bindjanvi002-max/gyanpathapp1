package com.example.model

import androidx.annotation.Keep

enum class MindMapStage {
    IDLE,
    PREPARING_FILES,
    COMPRESSING_PDF,
    EXTRACTING_CONTENT,
    SYNTHESIZING_MAP,
    SAVING_MAP
}

data class MindMapProgress(
    val stage: MindMapStage = MindMapStage.IDLE,
    val currentStep: Int = 0,
    val totalSteps: Int = 0,
    val fraction: Float = 0f,
    val detailHint: String = "",
)

@Keep
data class MindMapLeafNode(
    val id: String = "",
    val title: String = "",
    val detail: String = "",
    val formulaOrFact: String = "",
    val examTip: String = "",
)

@Keep
data class MindMapBranch(
    val id: String = "",
    val title: String = "",
    val summary: String = "",
    val colorIndex: Int = 0,
    val nodes: List<MindMapLeafNode> = emptyList(),
)

@Keep
data class MindMapDocument(
    val id: String = "",
    val userId: String = "",
    val title: String = "",
    val subject: String = "General",
    val sourceSummary: String = "",
    val language: String = AppLanguage.EN.code,
    val centralTopic: String = "",
    val centralSummary: String = "",
    val branches: List<MindMapBranch> = emptyList(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
) {
    fun appLanguage(): AppLanguage = AppLanguage.fromCode(language)

    fun totalLeafCount(): Int = branches.sumOf { it.nodes.size }
}

data class MindMapAiResult(
    val title: String,
    val subject: String,
    val centralTopic: String,
    val centralSummary: String,
    val branches: List<MindMapBranch>,
)
