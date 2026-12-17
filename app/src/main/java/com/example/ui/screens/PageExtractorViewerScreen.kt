package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.localization.AppStrings
import com.example.localization.PageExtractorStrings
import com.example.model.AppLanguage
import com.example.model.DoubtQuestionContext
import com.example.model.ExtractedLineQuestion
import com.example.model.PageQuestionCategory
import com.example.model.PageQuestionFilter
import com.example.model.TextbookPageAnalysis
import com.example.ui.components.QuestionDoubtActionRow
import com.example.util.PageQuestionUtils
import com.example.viewmodel.VoiceAssistantUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageExtractorViewerScreen(
    analysis: TextbookPageAnalysis?,
    activeFilter: PageQuestionFilter,
    attemptedAnswers: Map<String, Int>,
    sourceBitmap: Bitmap?,
    voiceState: VoiceAssistantUiState,
    strings: AppStrings,
    pageStrings: PageExtractorStrings,
    onBack: () -> Unit,
    onSelectFilter: (PageQuestionFilter) -> Unit,
    onSelectOption: (questionId: String, optionIndex: Int) -> Unit,
    onResetQuiz: () -> Unit,
    onSpeakOrToggle: (speechId: String, rawText: String, contentLang: AppLanguage) -> Unit,
    onOpenDoubtAssistant: (DoubtQuestionContext) -> Unit,
) {
    if (analysis == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(pageStrings.screenTitle, fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = pageStrings.viewerNotFound,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    var showPagePreview by rememberSaveable(analysis.id) { mutableStateOf(false) }

    val stats by remember(analysis.questions, attemptedAnswers) {
        derivedStateOf {
            PageQuestionUtils.calculateQuizStats(analysis.questions, attemptedAnswers)
        }
    }
    val filteredQuestions by remember(analysis.questions, activeFilter) {
        derivedStateOf {
            PageQuestionUtils.filterQuestions(analysis.questions, activeFilter)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = analysis.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${analysis.examTrack} • ${analysis.subject} • ${analysis.sourceLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("page_viewer_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (sourceBitmap != null) {
                        IconButton(
                            onClick = { showPagePreview = !showPagePreview },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("page_viewer_toggle_source_btn")
                        ) {
                            Icon(
                                imageVector = if (showPagePreview) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showPagePreview) pageStrings.hideSourcePage else pageStrings.showSourcePage
                            )
                        }
                    }
                    if (stats.answered > 0) {
                        IconButton(
                            onClick = onResetQuiz,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("page_viewer_reset_quiz_btn")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = pageStrings.resetQuizCta)
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (showPagePreview && sourceBitmap != null) {
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Image(
                                bitmap = sourceBitmap.asImageBitmap(),
                                contentDescription = "Uploaded textbook page image",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(280.dp)
                            )
                        }
                    }
                }

                // Live Quiz Stats & Summary Strip
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (analysis.pageSummary.isNotBlank()) {
                                Text(
                                    text = analysis.pageSummary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatPill(
                                    label = pageStrings.answeredLabel,
                                    value = "${stats.answered}/${stats.total}",
                                    modifier = Modifier.weight(1f)
                                )
                                StatPill(
                                    label = pageStrings.correctLabel,
                                    value = "${stats.correct}",
                                    modifier = Modifier.weight(1f)
                                )
                                StatPill(
                                    label = pageStrings.accuracyLabel,
                                    value = "${stats.accuracyPercent}%",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Category Filter Bar
                item {
                    val mcqCount = analysis.questions.count { it.categoryEnum() == PageQuestionCategory.MCQ }
                    val trapCount = analysis.questions.count { it.categoryEnum() == PageQuestionCategory.TRAP_ALERT }
                    val arCount = analysis.questions.count { it.categoryEnum() == PageQuestionCategory.ASSERTION_REASON }
                    val tabs = listOf(
                        Triple(PageQuestionFilter.ALL, "${pageStrings.filterAll} (${analysis.questions.size})", "filter_all"),
                        Triple(PageQuestionFilter.MCQ, "${pageStrings.filterMcq} ($mcqCount)", "filter_mcq"),
                        Triple(PageQuestionFilter.TRAP_ALERT, "${pageStrings.filterTrap} ($trapCount)", "filter_trap"),
                        Triple(PageQuestionFilter.ASSERTION_REASON, "${pageStrings.filterAssertion} ($arCount)", "filter_ar")
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        tabs.forEach { (filter, label, tag) ->
                            FilterChip(
                                selected = activeFilter == filter,
                                onClick = { onSelectFilter(filter) },
                                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.testTag(tag)
                            )
                        }
                    }
                }

                if (filteredQuestions.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = pageStrings.emptyFilteredQuestions,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(18.dp)
                            )
                        }
                    }
                } else {
                    items(filteredQuestions, key = { it.id }) { q ->
                        LineQuestionPracticeCard(
                            analysisId = analysis.id,
                            question = q,
                            selectedOption = attemptedAnswers[q.id],
                            voiceState = voiceState,
                            strings = strings,
                            pageStrings = pageStrings,
                            onSelectOption = { opt -> onSelectOption(q.id, opt) },
                            onSpeakOrToggle = {
                                val speechId = "page_q_${analysis.id}_${q.id}"
                                val script = PageQuestionUtils.buildSpeechScript(q, pageStrings)
                                onSpeakOrToggle(speechId, script, analysis.appLanguage())
                            },
                            onAskDoubt = {
                                onOpenDoubtAssistant(
                                    PageQuestionUtils.buildDoubtContext(
                                        question = q,
                                        analysis = analysis,
                                        selectedIndex = attemptedAnswers[q.id]
                                    )
                                )
                            }
                        )
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun StatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LineQuestionPracticeCard(
    analysisId: String,
    question: ExtractedLineQuestion,
    selectedOption: Int?,
    voiceState: VoiceAssistantUiState,
    strings: AppStrings,
    pageStrings: PageExtractorStrings,
    onSelectOption: (Int) -> Unit,
    onSpeakOrToggle: () -> Unit,
    onAskDoubt: () -> Unit,
) {
    var showHint by rememberSaveable(question.id) { mutableStateOf(false) }
    val isAnswered = selectedOption != null
    val category = question.categoryEnum()
    val (catLabel, catContainer, catTint) = when (category) {
        PageQuestionCategory.MCQ -> Triple(
            pageStrings.categoryMcq,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.primary
        )
        PageQuestionCategory.TRAP_ALERT -> Triple(
            pageStrings.categoryTrap,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.tertiary
        )
        PageQuestionCategory.ASSERTION_REASON -> Triple(
            pageStrings.categoryAssertion,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.secondary
        )
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("line_q_card_${question.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Line header & category badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Text(
                            text = "${pageStrings.linePrefix} #${question.lineNumber} • ${question.pageSection}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Surface(shape = RoundedCornerShape(50), color = catContainer) {
                        Text(
                            text = catLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = catTint,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Exact Quoted Textbook Line
            if (question.quotedLine.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, catTint.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(Icons.Filled.FormatQuote, contentDescription = null, tint = catTint, modifier = Modifier.size(16.dp))
                            Text(
                                text = pageStrings.exactLineHeader,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = catTint
                            )
                        }
                        Text(
                            text = "\"${question.quotedLine}\"",
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Question stem
            Text(
                text = question.questionText,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Interactive Options
            val letters = listOf("A", "B", "C", "D")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                question.options.forEachIndexed { idx, optText ->
                    val isSelected = selectedOption == idx
                    val isCorrect = idx == question.correctIndex
                    val bgColor = when {
                        !isAnswered -> MaterialTheme.colorScheme.surfaceContainerLow
                        isCorrect -> MaterialTheme.colorScheme.secondaryContainer
                        isSelected && !isCorrect -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                    }
                    val borderColor = when {
                        !isAnswered -> MaterialTheme.colorScheme.outlineVariant
                        isCorrect -> MaterialTheme.colorScheme.secondary
                        isSelected && !isCorrect -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.outlineVariant
                    }

                    Surface(
                        onClick = { onSelectOption(idx) },
                        shape = RoundedCornerShape(12.dp),
                        color = bgColor,
                        border = BorderStroke(if (isSelected || (isAnswered && isCorrect)) 1.5.dp else 1.dp, borderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("line_q_${question.id}_opt_$idx")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "${letters.getOrElse(idx) { "${idx + 1}" }}.",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = optText,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            if (isAnswered && isCorrect) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = "Correct", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                            } else if (isAnswered && isSelected && !isCorrect) {
                                Icon(Icons.Filled.Cancel, contentDescription = "Incorrect", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            if (!isAnswered && question.hint.isNotBlank()) {
                TextButton(
                    onClick = { showHint = !showHint },
                    modifier = Modifier.testTag("line_q_hint_${question.id}")
                ) {
                    Icon(Icons.Filled.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (showHint) pageStrings.hideHint else pageStrings.showHint)
                }
                AnimatedVisibility(visible = showHint) {
                    Text(
                        text = question.hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            AnimatedVisibility(visible = isAnswered) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (question.trapNote.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                                Column {
                                    Text(pageStrings.trapWarningLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
                                    Text(question.trapNote, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    if (question.explanation.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(pageStrings.explanationLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.height(2.dp))
                                Text(question.explanation, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            QuestionDoubtActionRow(
                speechId = "page_q_${analysisId}_${question.id}",
                voiceState = voiceState,
                strings = strings,
                onListenOrStop = onSpeakOrToggle,
                onAskAiTutor = onAskDoubt,
                testTagPrefix = "line_q_${question.id}"
            )
        }
    }
}
