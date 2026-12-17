package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localization.AppStrings
import com.example.localization.ExamStrings
import com.example.model.AppLanguage
import com.example.model.CompetitiveExam
import com.example.model.DoubtQuestionContext
import com.example.model.QuizDifficulty
import com.example.ui.components.AiDepthTogglePill
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.QuestionDoubtActionRow
import com.example.ui.components.QuizDifficultySelector
import com.example.ui.components.ThinkingAnimationCard
import com.example.ui.components.VerifiedSourcesCard
import com.example.ui.components.WebSearchToggleRow
import com.example.viewmodel.TimedMockUiState
import com.example.viewmodel.VoiceAssistantUiState
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimedMockQuizScreen(
    exam: CompetitiveExam,
    customExamName: String?,
    mockState: TimedMockUiState,
    voiceState: VoiceAssistantUiState,
    quizLanguage: AppLanguage,
    strings: AppStrings,
    examStrings: ExamStrings,
    onBack: () -> Unit,
    onStartMock: (topic: String, count: Int, difficulty: QuizDifficulty, useWebSearch: Boolean) -> Unit,
    onSelectOption: (qIdx: Int, optIdx: Int) -> Unit,
    onClearOption: (qIdx: Int) -> Unit,
    onSubmit: () -> Unit,
    onReset: () -> Unit,
    onSpeakOrToggle: (speechId: String, rawText: String, contentLanguage: AppLanguage) -> Unit,
    onOpenDoubtAssistant: (DoubtQuestionContext) -> Unit,
    deepReasoning: Boolean = false,
    onToggleDeepReasoning: (Boolean) -> Unit = {},
    initialTopic: String? = null,
) {
    val examLabel = exam.displayLabel(customExamName)
    var currentIndex by remember(mockState.questions) { mutableIntStateOf(0) }

    val isLiveQuiz = mockState.questions.isNotEmpty() && !mockState.submitted && !mockState.isGenerating

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(examStrings.mockScreenTitle, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${mockState.examLabel.ifBlank { examLabel }} • ${exam.markingLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("mock_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (isLiveQuiz) {
                        val timerColor = when {
                            mockState.remainingSeconds <= 30 -> MaterialTheme.colorScheme.error
                            mockState.totalSeconds > 0 && mockState.remainingSeconds <= mockState.totalSeconds / 4 ->
                                MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.primary
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = timerColor.copy(alpha = 0.14f),
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Filled.Timer, contentDescription = null, tint = timerColor, modifier = Modifier.size(16.dp))
                                Text(
                                    text = formatSeconds(mockState.remainingSeconds),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = timerColor
                                )
                            }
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
            when {
                mockState.isGenerating -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier.widthIn(max = 420.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val progressSubtitle = when {
                                mockState.stage == "SEARCHING" -> strings.quizSearchingWebStage
                                mockState.stage == "SWITCHING_BACKUP" -> examStrings.stageSwitchingBackup
                                mockState.targetCount > 0 ->
                                    "${examStrings.mockGeneratedProgress} ${mockState.generatedCount} / ${mockState.targetCount} • ${examStrings.generatingMockSubtitle}"
                                else -> examStrings.generatingMockSubtitle
                            }
                            ThinkingAnimationCard(
                                title = examStrings.generatingMockTitle,
                                subtitle = progressSubtitle
                            )
                            if (mockState.targetCount > 8 && mockState.stage != "SEARCHING") {
                                val fraction = (mockState.generatedCount.toFloat() / mockState.targetCount.toFloat())
                                    .coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(50))
                                        .testTag("mock_batch_progress_bar")
                                )
                            }
                        }
                    }
                }
                mockState.questions.isEmpty() -> {
                    MockSetupStage(
                        exam = exam,
                        error = mockState.error,
                        strings = strings,
                        examStrings = examStrings,
                        deepReasoning = deepReasoning,
                        onToggleDeepReasoning = onToggleDeepReasoning,
                        initialTopic = initialTopic,
                        onStart = onStartMock
                    )
                }
                mockState.submitted -> {
                    MockResultReviewStage(
                        mockState = mockState,
                        voiceState = voiceState,
                        quizLanguage = quizLanguage,
                        strings = strings,
                        examStrings = examStrings,
                        onNewTest = onReset,
                        onSpeakOrToggle = onSpeakOrToggle,
                        onOpenDoubtAssistant = onOpenDoubtAssistant
                    )
                }
                else -> {
                    LiveMockStage(
                        mockState = mockState,
                        currentIndex = currentIndex.coerceIn(0, mockState.questions.lastIndex),
                        examStrings = examStrings,
                        onIndexChange = { currentIndex = it },
                        onSelectOption = onSelectOption,
                        onClearOption = onClearOption,
                        onSubmit = onSubmit
                    )
                }
            }
        }
    }
}

@Composable
private fun MockSetupStage(
    exam: CompetitiveExam,
    error: String?,
    strings: AppStrings,
    examStrings: ExamStrings,
    deepReasoning: Boolean,
    onToggleDeepReasoning: (Boolean) -> Unit,
    initialTopic: String?,
    onStart: (topic: String, count: Int, difficulty: QuizDifficulty, useWebSearch: Boolean) -> Unit
) {
    var topic by remember(initialTopic) { mutableStateOf(initialTopic.orEmpty()) }
    var count by remember { mutableIntStateOf(5) }
    var difficulty by remember { mutableStateOf(QuizDifficulty.MIXED) }
    var useWebSearch by remember { mutableStateOf(true) }
    val estimatedMins = ((count * exam.secondsPerQuestion) / 60.0).roundToInt().coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 640.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OutlinedTextField(
                    value = topic,
                    onValueChange = { if (it.length <= 120) topic = it },
                    label = { Text(examStrings.topicInputLabel) },
                    placeholder = { Text(examStrings.topicInputPlaceholder) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mock_topic_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    exam.suggestedTopics.forEachIndexed { idx, chip ->
                        FilterChip(
                            selected = topic.equals(chip, ignoreCase = true),
                            onClick = { topic = chip },
                            label = { Text(chip) },
                            modifier = Modifier.testTag("mock_topic_chip_$idx")
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = examStrings.questionCountLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "$count Qs",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(
                            text = "~$estimatedMins ${examStrings.estTimeSuffix}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(5, 10, 20, 30, 50).forEach { n ->
                            FilterChip(
                                selected = count == n,
                                onClick = { count = n },
                                label = { Text("$n") },
                                modifier = Modifier.testTag("mock_count_$n")
                            )
                        }
                    }

                    Slider(
                        value = count.toFloat(),
                        onValueChange = { count = it.roundToInt().coerceIn(5, 50) },
                        valueRange = 5f..50f,
                        steps = 44,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mock_count_slider")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("5", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(examStrings.maxFiftyHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("50", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                QuizDifficultySelector(
                    selected = difficulty,
                    onSelect = { difficulty = it },
                    strings = strings,
                    testTagPrefix = "mock_diff"
                )

                WebSearchToggleRow(
                    enabled = useWebSearch,
                    onToggle = { useWebSearch = it },
                    strings = strings,
                    testTag = "mock_web_search_toggle"
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.aiSpeedLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (deepReasoning) strings.aiDeepSubtitle else strings.aiFastSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    AiDepthTogglePill(
                        deepReasoning = deepReasoning,
                        onToggle = onToggleDeepReasoning,
                        strings = strings
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${examStrings.markingLabelPrefix}: ${exam.markingLabel}. ${examStrings.negativeMarkingNote}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }

                if (error != null) {
                    ErrorBannerCard(
                        message = error,
                        retryLabel = strings.retry,
                        onRetry = {
                            if (topic.isNotBlank()) onStart(topic.trim(), count, difficulty, useWebSearch)
                        }
                    )
                }

                Button(
                    onClick = { onStart(topic.trim(), count, difficulty, useWebSearch) },
                    enabled = topic.isNotBlank(),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("start_timed_mock_button")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${examStrings.startMockCta} ($count Qs)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveMockStage(
    mockState: TimedMockUiState,
    currentIndex: Int,
    examStrings: ExamStrings,
    onIndexChange: (Int) -> Unit,
    onSelectOption: (Int, Int) -> Unit,
    onClearOption: (Int) -> Unit,
    onSubmit: () -> Unit
) {
    val question = mockState.questions[currentIndex]
    val chosen = mockState.selectedAnswers[currentIndex]
    val letters = listOf("A", "B", "C", "D")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Question navigator pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            mockState.questions.indices.forEach { idx ->
                val answered = mockState.selectedAnswers.containsKey(idx)
                val isCurrent = idx == currentIndex
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isCurrent -> MaterialTheme.colorScheme.primary
                                answered -> MaterialTheme.colorScheme.secondaryContainer
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                        )
                        .clickable { onIndexChange(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${idx + 1}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isCurrent -> MaterialTheme.colorScheme.onPrimary
                            answered -> MaterialTheme.colorScheme.onSecondaryContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Q${currentIndex + 1} / ${mockState.questions.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        if (chosen != null) {
                            TextButton(onClick = { onClearOption(currentIndex) }) {
                                Text(examStrings.clearChoice)
                            }
                        }
                    }

                    Text(
                        text = question.question,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    question.options.forEachIndexed { oIdx, optText ->
                        val selected = chosen == oIdx
                        Surface(
                            onClick = { onSelectOption(currentIndex, oIdx) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                if (selected) 2.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("live_mock_opt_$oIdx")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = letters.getOrElse(oIdx) { "${oIdx + 1}" },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = optText,
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom navigation bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { if (currentIndex > 0) onIndexChange(currentIndex - 1) },
                enabled = currentIndex > 0,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(50.dp)
            ) {
                Text(examStrings.previous)
            }
            if (currentIndex < mockState.questions.lastIndex) {
                FilledTonalButton(
                    onClick = { onIndexChange(currentIndex + 1) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Text(if (chosen == null) examStrings.skipQuestion else examStrings.next)
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            Button(
                onClick = onSubmit,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .height(50.dp)
                    .testTag("submit_mock_button")
            ) {
                Text(examStrings.submitTest, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun MockResultReviewStage(
    mockState: TimedMockUiState,
    voiceState: VoiceAssistantUiState,
    quizLanguage: AppLanguage,
    strings: AppStrings,
    examStrings: ExamStrings,
    onNewTest: () -> Unit,
    onSpeakOrToggle: (speechId: String, rawText: String, contentLanguage: AppLanguage) -> Unit,
    onOpenDoubtAssistant: (DoubtQuestionContext) -> Unit,
) {
    val total = mockState.questions.size
    var correct = 0
    var wrong = 0
    var skipped = 0
    mockState.questions.forEachIndexed { idx, q ->
        val ans = mockState.selectedAnswers[idx]
        when {
            ans == null -> skipped++
            ans == q.correctIndex -> correct++
            else -> wrong++
        }
    }
    val maxMarks = total * mockState.exam.positiveMarks
    val netMarks = (correct * mockState.exam.positiveMarks) - (wrong * mockState.exam.negativeMarks)
    val attempted = correct + wrong
    val accuracyPct = if (attempted == 0) 0 else ((correct.toDouble() / attempted) * 100.0).roundToInt()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (mockState.timedOut) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = examStrings.timeUpBanner,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        // Scorecard
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        Icons.Filled.EmojiEvents,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = "${formatMarks(netMarks)} / ${formatMarks(maxMarks)}",
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        color = if (netMarks >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "${examStrings.netScore} (${mockState.exam.markingLabel}) • ${examStrings.accuracy}: $accuracyPct%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ScorePill("${examStrings.correctCount}: $correct", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                        ScorePill("${examStrings.wrongCount}: $wrong", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.error, Modifier.weight(1f))
                        ScorePill("${examStrings.skippedCount}: $skipped", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.weight(1f))
                    }
                    FilledTonalButton(
                        onClick = onNewTest,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("new_mock_test_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(examStrings.newMockTest, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (mockState.sources.isNotEmpty()) {
            item {
                VerifiedSourcesCard(sources = mockState.sources, strings = strings)
            }
        }

        item {
            Text(
                text = examStrings.reviewSolutions,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        itemsIndexed(mockState.questions) { idx, q ->
            val chosen = mockState.selectedAnswers[idx]
            val deltaLabel = when {
                chosen == null -> "0"
                chosen == q.correctIndex -> "+${formatMarks(mockState.exam.positiveMarks)}"
                mockState.exam.negativeMarks > 0 -> "-${formatMarks(mockState.exam.negativeMarks)}"
                else -> "0"
            }
            val deltaColor = when {
                chosen == null -> MaterialTheme.colorScheme.onSurfaceVariant
                chosen == q.correctIndex -> MaterialTheme.colorScheme.secondary
                else -> MaterialTheme.colorScheme.error
            }

            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Q${idx + 1}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = deltaLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = deltaColor
                        )
                    }
                    Text(
                        text = q.question,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    q.options.forEachIndexed { oIdx, text ->
                        val isRight = oIdx == q.correctIndex
                        val isPicked = oIdx == chosen
                        if (isRight || isPicked) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isRight) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
                                    contentDescription = null,
                                    tint = if (isRight) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isRight) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isRight) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                    if (q.explanation.isNotBlank()) {
                        Text(
                            text = q.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (q.shortcutTip.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                                Text(q.shortcutTip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }
                    }
                    if (q.eliminationTip.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.FilterAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Text(q.eliminationTip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                    }

                    val correctOpt = q.options.getOrNull(q.correctIndex).orEmpty()
                    val spokenContent = buildString {
                        if (q.explanation.isNotBlank()) append(q.explanation)
                        else append("${q.question}. ${strings.correctAnswerShortLabel}: $correctOpt")
                        if (q.shortcutTip.isNotBlank()) append(". ${q.shortcutTip}")
                    }
                    QuestionDoubtActionRow(
                        speechId = "mock_mcq_${mockState.topic.hashCode()}_$idx",
                        voiceState = voiceState,
                        strings = strings,
                        onListenOrStop = {
                            onSpeakOrToggle(
                                "mock_mcq_${mockState.topic.hashCode()}_$idx",
                                spokenContent,
                                quizLanguage
                            )
                        },
                        onAskAiTutor = {
                            onOpenDoubtAssistant(
                                DoubtQuestionContext(
                                    id = "mock_${mockState.topic.hashCode()}_$idx",
                                    question = q.question,
                                    options = q.options,
                                    correctIndex = q.correctIndex,
                                    selectedIndex = chosen,
                                    explanation = buildString {
                                        append(q.explanation)
                                        if (q.shortcutTip.isNotBlank()) append("\nShortcut: ${q.shortcutTip}")
                                        if (q.eliminationTip.isNotBlank()) append("\nElimination: ${q.eliminationTip}")
                                    }.trim(),
                                    sourceLanguage = quizLanguage,
                                    examTrack = mockState.examLabel
                                )
                            )
                        },
                        testTagPrefix = "mock_review_$idx"
                    )
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun ScorePill(label: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(12.dp), color = bg, modifier = modifier) {
        Box(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
        }
    }
}

private fun formatSeconds(sec: Int): String {
    val m = sec / 60
    val s = sec % 60
    return String.format(Locale.US, "%02d:%02d", m, s)
}

private fun formatMarks(value: Double): String {
    return if (value % 1.0 == 0.0) value.roundToInt().toString()
    else String.format(Locale.US, "%.2f", value)
}
