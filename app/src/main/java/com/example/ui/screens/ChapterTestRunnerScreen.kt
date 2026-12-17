package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.localization.AppStrings
import com.example.localization.ChapterTestStrings
import com.example.model.AppLanguage
import com.example.model.ChapterQuestionGrade
import com.example.model.ChapterTestPaper
import com.example.model.ChapterTestQuestion
import com.example.model.ChapterTestScoringMode
import com.example.model.ChapterTestSection
import com.example.model.DoubtQuestionContext
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.QuestionDoubtActionRow
import com.example.ui.components.VoiceReadAloudBar
import com.example.ui.theme.HeroGradientEnd
import com.example.ui.theme.HeroGradientStart
import com.example.viewmodel.ChapterMcqFilter
import com.example.viewmodel.ChapterTestRunnerState
import com.example.viewmodel.VoiceAssistantUiState
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterTestRunnerScreen(
    paper: ChapterTestPaper?,
    runnerState: ChapterTestRunnerState,
    voiceState: VoiceAssistantUiState,
    strings: AppStrings,
    chapterStrings: ChapterTestStrings,
    onOpenPaper: (ChapterTestPaper) -> Unit,
    onBack: () -> Unit,
    onSelectSection: (ChapterTestSection) -> Unit,
    onSelectMcqFilter: (ChapterMcqFilter) -> Unit,
    onSelectMcqOption: (questionId: String, optionIdx: Int) -> Unit,
    onClearMcqOption: (questionId: String) -> Unit,
    onTextAnswerChange: (questionId: String, text: String) -> Unit,
    onToggleHint: (questionId: String) -> Unit,
    onToggleAnswerKeyPreview: () -> Unit,
    onSubmitAndGrade: (ChapterTestPaper) -> Unit,
    onRetakeTest: (ChapterTestPaper) -> Unit,
    onSelectSpeechLanguage: (AppLanguage) -> Unit,
    onSpeakOrToggle: (speechId: String, rawText: String, contentLanguage: AppLanguage) -> Unit,
    onOpenDoubtAssistant: (DoubtQuestionContext) -> Unit,
) {
    LaunchedEffect(paper?.id) {
        if (paper != null) {
            onOpenPaper(paper)
        }
    }

    var showSubmitConfirm by remember { mutableStateOf(false) }

    if (paper == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(chapterStrings.screenTitle) },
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
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }
        return
    }

    val isMcqOnly = paper.isMcqOnlyPaper()
    val scoringMode = paper.scoringModeEnum()
    val modeLabel = if (isMcqOnly) {
        if (scoringMode == ChapterTestScoringMode.COMPETITIVE) chapterStrings.competitiveModeBadge
        else chapterStrings.standardModeBadge
    } else null

    val isReviewMode = paper.graded || runnerState.showAnswerKeyPreview
    val totalQuestions = paper.questions.size
    val answeredCount = paper.questions.count { q ->
        if (q.isMcq()) runnerState.mcqAnswers.containsKey(q.id)
        else !runnerState.textAnswers[q.id].isNullOrBlank()
    }
    val unansweredCount = (totalQuestions - answeredCount).coerceAtLeast(0)

    if (showSubmitConfirm) {
        AlertDialog(
            onDismissRequest = { showSubmitConfirm = false },
            title = { Text(chapterStrings.confirmSubmitTitle, fontWeight = FontWeight.Bold) },
            text = {
                Text("${chapterStrings.confirmSubmitBodyPrefix} $unansweredCount / $totalQuestions")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSubmitConfirm = false
                        onSubmitAndGrade(paper)
                    },
                    modifier = Modifier.testTag("confirm_submit_chapter_test_btn")
                ) {
                    Text(chapterStrings.confirmSubmitConfirm, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSubmitConfirm = false }) { Text(strings.cancel) }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = paper.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = listOfNotNull(
                                paper.subject.takeIf { it.isNotBlank() },
                                "${paper.totalMarks} ${chapterStrings.marksSuffix}",
                                modeLabel
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chapter_runner_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (!paper.graded && !runnerState.isGrading) {
                        TextButton(
                            onClick = onToggleAnswerKeyPreview,
                            modifier = Modifier.testTag("toggle_answer_key_btn")
                        ) {
                            Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (runnerState.showAnswerKeyPreview) chapterStrings.retakeTestCta else chapterStrings.viewAnswerKeyCta,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (!runnerState.isGrading) {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 8.dp,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (paper.graded) {
                                OutlinedButton(
                                    onClick = onBack,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("chapter_all_papers_btn")
                                ) {
                                    Text(chapterStrings.backToSetupCta)
                                }
                                Button(
                                    onClick = { onRetakeTest(paper) },
                                    enabled = !runnerState.isResetting,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("chapter_retake_test_btn")
                                ) {
                                    if (runnerState.isResetting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(chapterStrings.retakeTestCta, fontWeight = FontWeight.Bold)
                                    }
                                }
                            } else if (runnerState.showAnswerKeyPreview) {
                                Button(
                                    onClick = onToggleAnswerKeyPreview,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                ) {
                                    Text(chapterStrings.retakeTestCta, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text(
                                    text = "${chapterStrings.answeredProgressPrefix}: $answeredCount/$totalQuestions",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Button(
                                    onClick = {
                                        if (unansweredCount > 0) showSubmitConfirm = true
                                        else onSubmitAndGrade(paper)
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("submit_chapter_test_btn")
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(chapterStrings.submitAndGradeCta, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            if (runnerState.isGrading) {
                GradingInProgressView(
                    chapterStrings = chapterStrings,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 600.dp)
                        .padding(24.dp)
                )
                return@Box
            }

            val visibleQuestions = when {
                isReviewMode -> paper.questions
                isMcqOnly -> when (runnerState.mcqFilter) {
                    ChapterMcqFilter.ALL -> paper.questions
                    ChapterMcqFilter.ANSWERED -> paper.questions.filter { runnerState.mcqAnswers.containsKey(it.id) }
                    ChapterMcqFilter.UNANSWERED -> paper.questions.filter { !runnerState.mcqAnswers.containsKey(it.id) }
                }
                else -> paper.questionsForSection(runnerState.selectedSection).ifEmpty { paper.questions }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (runnerState.gradingError != null) {
                    item {
                        ErrorBannerCard(
                            message = runnerState.gradingError,
                            retryLabel = strings.retry,
                            onRetry = { onSubmitAndGrade(paper) }
                        )
                    }
                }

                if (paper.graded) {
                    item {
                        GradedSummaryHeroCard(
                            paper = paper,
                            chapterStrings = chapterStrings
                        )
                    }
                    item {
                        val summarySpeechText = buildString {
                            append(paper.title).append(". ")
                            append("${formatMarks(paper.totalAwardedMarks)} / ${paper.totalMarks}. ")
                            append(paper.overallFeedback)
                        }
                        VoiceReadAloudBar(
                            speechId = "chapter_summary_${paper.id}",
                            voiceState = voiceState,
                            strings = strings,
                            onSelectSpeechLanguage = onSelectSpeechLanguage,
                            onListenOrStop = {
                                onSpeakOrToggle(
                                    "chapter_summary_${paper.id}",
                                    summarySpeechText,
                                    paper.appLanguage()
                                )
                            }
                        )
                    }
                } else if (!runnerState.showAnswerKeyPreview) {
                    if (isMcqOnly) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (scoringMode == ChapterTestScoringMode.COMPETITIVE) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.3f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = chapterStrings.negativeRuleBanner,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = runnerState.mcqFilter == ChapterMcqFilter.ALL,
                                        onClick = { onSelectMcqFilter(ChapterMcqFilter.ALL) },
                                        label = { Text("${chapterStrings.filterAllLabel} ($totalQuestions)") },
                                        modifier = Modifier.testTag("chapter_filter_all")
                                    )
                                    FilterChip(
                                        selected = runnerState.mcqFilter == ChapterMcqFilter.ANSWERED,
                                        onClick = { onSelectMcqFilter(ChapterMcqFilter.ANSWERED) },
                                        label = { Text("${chapterStrings.filterAnsweredLabel} ($answeredCount)") },
                                        modifier = Modifier.testTag("chapter_filter_answered")
                                    )
                                    FilterChip(
                                        selected = runnerState.mcqFilter == ChapterMcqFilter.UNANSWERED,
                                        onClick = { onSelectMcqFilter(ChapterMcqFilter.UNANSWERED) },
                                        label = { Text("${chapterStrings.filterUnansweredLabel} ($unansweredCount)") },
                                        modifier = Modifier.testTag("chapter_filter_unanswered")
                                    )
                                }
                            }
                        }
                    } else {
                        // Legacy mixed paper section tabs
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ChapterTestSection.entries.forEach { sec ->
                                    val secQs = paper.questionsForSection(sec)
                                    if (secQs.isNotEmpty()) {
                                        val secDone = secQs.count { q ->
                                            if (q.isMcq()) runnerState.mcqAnswers.containsKey(q.id)
                                            else !runnerState.textAnswers[q.id].isNullOrBlank()
                                        }
                                        val label = "${sectionTabTitle(sec, chapterStrings)} ($secDone/${secQs.size})"
                                        FilterChip(
                                            selected = runnerState.selectedSection == sec,
                                            onClick = { onSelectSection(sec) },
                                            label = { Text(label) },
                                            modifier = Modifier.testTag("section_tab_${sec.code.lowercase()}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                itemsIndexed(visibleQuestions, key = { _, q -> q.id }) { idx, question ->
                    val globalNumber = paper.questions.indexOfFirst { it.id == question.id }.let {
                        if (it >= 0) it + 1 else idx + 1
                    }
                    if (isReviewMode) {
                        ChapterReviewQuestionCard(
                            number = globalNumber,
                            question = question,
                            scoringMode = scoringMode,
                            isMcqOnly = isMcqOnly,
                            paperLanguage = paper.appLanguage(),
                            paperTitle = paper.title,
                            selectedMcq = if (paper.graded) paper.submittedMcqAnswers[question.id] else runnerState.mcqAnswers[question.id],
                            submittedText = if (paper.graded) paper.submittedTextAnswers[question.id].orEmpty() else runnerState.textAnswers[question.id].orEmpty(),
                            grade = if (paper.graded) paper.gradeForQuestion(question.id) else null,
                            showGradeBadge = paper.graded,
                            voiceState = voiceState,
                            strings = strings,
                            chapterStrings = chapterStrings,
                            onSpeakOrToggle = onSpeakOrToggle,
                            onOpenDoubtAssistant = onOpenDoubtAssistant
                        )
                    } else {
                        ChapterAttemptQuestionCard(
                            number = globalNumber,
                            question = question,
                            scoringMode = scoringMode,
                            isMcqOnly = isMcqOnly,
                            selectedOption = runnerState.mcqAnswers[question.id],
                            typedAnswer = runnerState.textAnswers[question.id].orEmpty(),
                            hintExpanded = question.id in runnerState.expandedHintIds,
                            paperLanguage = paper.appLanguage(),
                            voiceState = voiceState,
                            strings = strings,
                            chapterStrings = chapterStrings,
                            onSelectMcqOption = { opt -> onSelectMcqOption(question.id, opt) },
                            onClearMcqOption = { onClearMcqOption(question.id) },
                            onTextAnswerChange = { txt -> onTextAnswerChange(question.id, txt) },
                            onToggleHint = { onToggleHint(question.id) },
                            onSpeakQuestion = {
                                onSpeakOrToggle(
                                    "chapter_q_${question.id}",
                                    question.prompt,
                                    paper.appLanguage()
                                )
                            }
                        )
                    }
                }

                item { Spacer(Modifier.height(18.dp)) }
            }
        }
    }
}

@Composable
private fun GradingInProgressView(
    chapterStrings: ChapterTestStrings,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(18.dp))
        Text(
            text = chapterStrings.gradingTitle,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = chapterStrings.gradingSubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun GradedSummaryHeroCard(
    paper: ChapterTestPaper,
    chapterStrings: ChapterTestStrings
) {
    val pct = ((paper.totalAwardedMarks / paper.totalMarks.toDouble()) * 100.0)
        .roundToInt()
        .coerceIn(0, 100)
    val isMcqOnly = paper.isMcqOnlyPaper()
    val scoringMode = paper.scoringModeEnum()

    val mcqStats = remember(paper.id, paper.submittedMcqAnswers, paper.questions) {
        var right = 0
        var wrong = 0
        var skipped = 0
        paper.questions.forEach { q ->
            val chosen = paper.submittedMcqAnswers[q.id]
            when {
                chosen == null -> skipped++
                chosen == q.correctOptionIndex -> right++
                else -> wrong++
            }
        }
        Triple(right, wrong, skipped)
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(listOf(HeroGradientStart, HeroGradientEnd)))
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Text(
                                text = chapterStrings.overallScoreTitle,
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.9f),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${formatMarks(paper.totalAwardedMarks)} / ${paper.totalMarks} ${chapterStrings.marksSuffix}",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        if (isMcqOnly && scoringMode == ChapterTestScoringMode.COMPETITIVE) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = chapterStrings.competitiveModeBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.22f)
                    ) {
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = chapterStrings.sectionBreakdownTitle,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                if (isMcqOnly) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ScoreBreakdownChip(
                            label = chapterStrings.correctCountLabel,
                            count = mcqStats.first,
                            deltaText = "+${mcqStats.first * scoringMode.positiveMarks}",
                            container = MaterialTheme.colorScheme.secondaryContainer,
                            content = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        ScoreBreakdownChip(
                            label = chapterStrings.wrongCountLabel,
                            count = mcqStats.second,
                            deltaText = if (scoringMode.negativeMarks > 0 && mcqStats.second > 0) {
                                "-${mcqStats.second * scoringMode.negativeMarks}"
                            } else "0",
                            container = MaterialTheme.colorScheme.errorContainer,
                            content = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        ScoreBreakdownChip(
                            label = chapterStrings.skippedCountLabel,
                            count = mcqStats.third,
                            deltaText = "0",
                            container = MaterialTheme.colorScheme.surfaceContainerLow,
                            content = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ChapterTestSection.entries.forEach { sec ->
                            val maxSec = paper.marksForSection(sec)
                            if (maxSec > 0) {
                                val earned = paper.awardedMarksForSection(sec)
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        text = "${sec.code}: ${formatMarks(earned)}/$maxSec",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (paper.overallFeedback.isNotBlank()) {
                    HorizontalDivider()
                    Text(
                        text = chapterStrings.aiFeedbackTitle,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = paper.overallFeedback,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun ScoreBreakdownChip(
    label: String,
    count: Int,
    deltaText: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = container,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "$count ($deltaText)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = content
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ChapterAttemptQuestionCard(
    number: Int,
    question: ChapterTestQuestion,
    scoringMode: ChapterTestScoringMode,
    isMcqOnly: Boolean,
    selectedOption: Int?,
    typedAnswer: String,
    hintExpanded: Boolean,
    paperLanguage: AppLanguage,
    voiceState: VoiceAssistantUiState,
    strings: AppStrings,
    chapterStrings: ChapterTestStrings,
    onSelectMcqOption: (Int) -> Unit,
    onClearMcqOption: () -> Unit,
    onTextAnswerChange: (String) -> Unit,
    onToggleHint: () -> Unit,
    onSpeakQuestion: () -> Unit,
) {
    val marksBadgeText = when {
        isMcqOnly && scoringMode == ChapterTestScoringMode.COMPETITIVE -> "+${question.marks} / -1"
        isMcqOnly -> "${question.marks} ${chapterStrings.marksSuffix}"
        else -> "${question.marks} ${chapterStrings.marksSuffix}"
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("chapter_q_card_${question.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = if (isMcqOnly) "Q$number" else "Q$number • Sec ${question.sectionEnum().code}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = marksBadgeText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                if (question.hint.isNotBlank()) {
                    TextButton(
                        onClick = onToggleHint,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Filled.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (hintExpanded) chapterStrings.hideHintLabel else chapterStrings.showHintLabel,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            Text(
                text = question.prompt,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            AnimatedVisibility(visible = hintExpanded && question.hint.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = question.hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (question.isMcq()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    question.options.forEachIndexed { idx, opt ->
                        val isChosen = selectedOption == idx
                        val letter = ('A' + idx).toString()
                        Surface(
                            onClick = { onSelectMcqOption(idx) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isChosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                width = if (isChosen) 2.dp else 1.dp,
                                color = if (isChosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chapter_mcq_${question.id}_opt_$idx")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isChosen) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surface
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = letter,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isChosen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = opt,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    if (selectedOption != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = onClearMcqOption) {
                                Text(chapterStrings.clearOptionLabel, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            } else {
                // Backward-compatible fallback for previously saved legacy mixed papers
                val words = remember(typedAnswer) {
                    typedAnswer.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
                }
                OutlinedTextField(
                    value = typedAnswer,
                    onValueChange = onTextAnswerChange,
                    label = { Text(chapterStrings.answerFieldLabel) },
                    placeholder = { Text(chapterStrings.answerFieldPlaceholder) },
                    minLines = if (question.marks >= 4) 5 else 3,
                    maxLines = 10,
                    shape = RoundedCornerShape(14.dp),
                    supportingText = { Text("$words ${chapterStrings.wordCountSuffix}") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chapter_text_answer_${question.id}")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                val isSpeakingThis = voiceState.activeSpeechId == "chapter_q_${question.id}" &&
                    (voiceState.isSpeaking || voiceState.isPreparingSpeech)
                TextButton(
                    onClick = onSpeakQuestion,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isSpeakingThis) strings.stopListeningLabel else "${strings.listenLabel} (${paperLanguage.shortChip})",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun ChapterReviewQuestionCard(
    number: Int,
    question: ChapterTestQuestion,
    scoringMode: ChapterTestScoringMode,
    isMcqOnly: Boolean,
    paperLanguage: AppLanguage,
    paperTitle: String,
    selectedMcq: Int?,
    submittedText: String,
    grade: ChapterQuestionGrade?,
    showGradeBadge: Boolean,
    voiceState: VoiceAssistantUiState,
    strings: AppStrings,
    chapterStrings: ChapterTestStrings,
    onSpeakOrToggle: (speechId: String, rawText: String, contentLanguage: AppLanguage) -> Unit,
    onOpenDoubtAssistant: (DoubtQuestionContext) -> Unit,
) {
    val earnedMarks = grade?.awardedMarks ?: 0.0
    val badgeColor = when {
        !showGradeBadge -> MaterialTheme.colorScheme.primaryContainer
        earnedMarks > 0.0 && earnedMarks >= question.marks.toDouble() -> MaterialTheme.colorScheme.secondaryContainer
        earnedMarks > 0.0 -> MaterialTheme.colorScheme.tertiaryContainer
        earnedMarks < 0.0 -> MaterialTheme.colorScheme.errorContainer
        selectedMcq == null && isMcqOnly -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.errorContainer
    }
    val badgeTextColor = when {
        !showGradeBadge -> MaterialTheme.colorScheme.onPrimaryContainer
        earnedMarks > 0.0 && earnedMarks >= question.marks.toDouble() -> MaterialTheme.colorScheme.onSecondaryContainer
        earnedMarks > 0.0 -> MaterialTheme.colorScheme.onTertiaryContainer
        earnedMarks < 0.0 -> MaterialTheme.colorScheme.onErrorContainer
        selectedMcq == null && isMcqOnly -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onErrorContainer
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = if (isMcqOnly) "Q$number" else "Q$number • Sec ${question.sectionEnum().code}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeColor
                ) {
                    Text(
                        text = if (showGradeBadge) {
                            "${formatSignedMarks(earnedMarks)} / ${question.marks} ${chapterStrings.marksSuffix}"
                        } else if (isMcqOnly && scoringMode == ChapterTestScoringMode.COMPETITIVE) {
                            "+${question.marks} / -1"
                        } else {
                            "${question.marks} ${chapterStrings.marksSuffix}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = badgeTextColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = question.prompt,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            if (question.isMcq()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    question.options.forEachIndexed { idx, opt ->
                        val isCorrect = idx == question.correctOptionIndex
                        val isSelected = selectedMcq == idx
                        val bg = when {
                            isCorrect -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                            isSelected -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = bg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${'A' + idx}. $opt",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isCorrect) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = strings.correctBadge,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else if (isSelected) {
                                    Icon(
                                        Icons.Filled.Cancel,
                                        contentDescription = strings.incorrectBadge,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (showGradeBadge) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = chapterStrings.yourAnswerLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = submittedText.ifBlank { chapterStrings.noAnswerSubmitted },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (grade != null && grade.feedback.isNotBlank() && grade.feedback != question.modelAnswer) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = grade.feedback,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (grade.missingPoints.isNotEmpty()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = chapterStrings.missingPointsLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            grade.missingPoints.forEach { pt ->
                                Text(
                                    text = "• $pt",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Concept & Solution Breakdown
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.38f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = chapterStrings.modelAnswerLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = question.modelAnswer,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (question.markingPoints.isNotEmpty()) {
                        Text(
                            text = chapterStrings.markingPointsLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        question.markingPoints.forEach { pt ->
                            Text(
                                text = "✓ $pt",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            val speechContent = buildString {
                append(question.prompt).append(". ")
                append(question.modelAnswer)
                if (grade != null && grade.feedback.isNotBlank() && grade.feedback != question.modelAnswer) {
                    append(". ").append(grade.feedback)
                }
            }

            QuestionDoubtActionRow(
                speechId = "chapter_rev_${question.id}",
                voiceState = voiceState,
                strings = strings,
                onListenOrStop = {
                    onSpeakOrToggle(
                        "chapter_rev_${question.id}",
                        speechContent,
                        paperLanguage
                    )
                },
                onAskAiTutor = {
                    onOpenDoubtAssistant(
                        DoubtQuestionContext(
                            id = "chap_${question.id}",
                            question = question.prompt,
                            options = question.options,
                            correctIndex = question.correctOptionIndex,
                            selectedIndex = selectedMcq,
                            explanation = buildString {
                                append(question.modelAnswer)
                                if (grade != null && grade.feedback.isNotBlank() && grade.feedback != question.modelAnswer) {
                                    append("\n").append(grade.feedback)
                                }
                            },
                            sourceLanguage = paperLanguage,
                            examTrack = paperTitle
                        )
                    )
                },
                testTagPrefix = "chapter_${question.id}"
            )
        }
    }
}

private fun sectionTabTitle(sec: ChapterTestSection, chapterStrings: ChapterTestStrings): String = when (sec) {
    ChapterTestSection.A -> chapterStrings.sectionALabel
    ChapterTestSection.B -> chapterStrings.sectionBLabel
    ChapterTestSection.C -> chapterStrings.sectionCLabel
    ChapterTestSection.D -> chapterStrings.sectionDLabel
}

private fun formatMarks(value: Double): String {
    return if (value % 1.0 == 0.0) {
        value.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }
}

private fun formatSignedMarks(value: Double): String {
    val base = formatMarks(value)
    return if (value > 0.0) "+$base" else base
}
