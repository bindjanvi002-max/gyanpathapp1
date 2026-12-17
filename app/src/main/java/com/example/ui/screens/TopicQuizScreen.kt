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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.localization.AppStrings
import com.example.model.AppLanguage
import com.example.model.DoubtQuestionContext
import com.example.model.QuizDifficulty
import com.example.ui.components.AiDepthTogglePill
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.QuestionDoubtActionRow
import com.example.ui.components.QuizDifficultySelector
import com.example.ui.components.ThinkingAnimationCard
import com.example.ui.components.VerifiedSourcesCard
import com.example.ui.components.WebSearchToggleRow
import com.example.viewmodel.TopicQuizUiState
import com.example.viewmodel.VoiceAssistantUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopicQuizScreen(
    quizState: TopicQuizUiState,
    voiceState: VoiceAssistantUiState,
    quizLanguage: AppLanguage,
    deepReasoning: Boolean,
    onToggleDeepReasoning: (Boolean) -> Unit,
    strings: AppStrings,
    onBack: () -> Unit,
    onGenerate: (
        topic: String,
        subject: String,
        difficulty: QuizDifficulty,
        count: Int,
        useWebSearch: Boolean
    ) -> Unit,
    onSelectOption: (questionIndex: Int, optionIndex: Int) -> Unit,
    onRetake: () -> Unit,
    onResetToSetup: () -> Unit,
    onSpeakOrToggle: (speechId: String, rawText: String, contentLanguage: AppLanguage) -> Unit,
    onOpenDoubtAssistant: (DoubtQuestionContext) -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = strings.topicQuizScreenTitle,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (quizState.mcqs.isNotEmpty() && quizState.topic.isNotBlank()) {
                            Text(
                                text = quizState.topic,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("topic_quiz_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (quizState.mcqs.isNotEmpty() && !quizState.isGenerating) {
                        FilledTonalButton(
                            onClick = onResetToSetup,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("topic_quiz_new_topic_btn")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.topicQuizNewTopicBtn, style = MaterialTheme.typography.labelMedium)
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
                quizState.isGenerating -> {
                    val activeTarget = quizState.targetCount.coerceAtLeast(1)
                    val subtitle = if (quizState.stage == "SEARCHING") {
                        strings.quizSearchingWebStage
                    } else {
                        "${strings.mcqBatchProgressPrefix} ${quizState.generatedCount} / $activeTarget"
                    }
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
                            ThinkingAnimationCard(
                                title = "${strings.mcqGeneratePrefix} $activeTarget ${strings.mcqGenerateSuffix}…",
                                subtitle = subtitle
                            )
                            if (quizState.stage != "SEARCHING") {
                                LinearProgressIndicator(
                                    progress = {
                                        (quizState.generatedCount.toFloat() / activeTarget.toFloat()).coerceIn(0f, 1f)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(50))
                                        .testTag("topic_quiz_progress_bar")
                                )
                            }
                        }
                    }
                }

                quizState.mcqs.isEmpty() -> {
                    TopicQuizSetupStage(
                        quizState = quizState,
                        deepReasoning = deepReasoning,
                        onToggleDeepReasoning = onToggleDeepReasoning,
                        strings = strings,
                        onGenerate = onGenerate
                    )
                }

                else -> {
                    TopicQuizPracticeStage(
                        quizState = quizState,
                        voiceState = voiceState,
                        quizLanguage = quizLanguage,
                        strings = strings,
                        onSelectOption = onSelectOption,
                        onRetake = onRetake,
                        onNewTopic = onResetToSetup,
                        onSpeakOrToggle = onSpeakOrToggle,
                        onOpenDoubtAssistant = onOpenDoubtAssistant
                    )
                }
            }
        }
    }
}

@Composable
private fun TopicQuizSetupStage(
    quizState: TopicQuizUiState,
    deepReasoning: Boolean,
    onToggleDeepReasoning: (Boolean) -> Unit,
    strings: AppStrings,
    onGenerate: (
        topic: String,
        subject: String,
        difficulty: QuizDifficulty,
        count: Int,
        useWebSearch: Boolean
    ) -> Unit
) {
    var topic by remember(quizState.topic) { mutableStateOf(quizState.topic) }
    var subject by remember(quizState.subject) { mutableStateOf(quizState.subject) }
    var difficulty by remember(quizState.difficulty) { mutableStateOf(quizState.difficulty) }
    var count by remember { mutableIntStateOf(10) }
    var useWebSearch by remember(quizState.useWebSearch) { mutableStateOf(quizState.useWebSearch) }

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.aiSpeedLabel,
                            style = MaterialTheme.typography.labelLarge,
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

                OutlinedTextField(
                    value = topic,
                    onValueChange = { if (it.length <= 160) topic = it },
                    label = { Text(strings.topicQuizTopicLabel) },
                    placeholder = { Text(strings.topicQuizTopicPlaceholder) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("topic_quiz_topic_input")
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = strings.subjectLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        strings.subjects.forEachIndexed { idx, subj ->
                            FilterChip(
                                selected = subject.equals(subj, ignoreCase = true),
                                onClick = { subject = subj },
                                label = { Text(subj) },
                                modifier = Modifier.testTag("topic_quiz_subject_$idx")
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = strings.topicQuizSuggestionsLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        strings.topicQuizSuggestions.forEachIndexed { idx, chip ->
                            FilterChip(
                                selected = topic.equals(chip, ignoreCase = true),
                                onClick = { topic = chip },
                                label = { Text(chip) },
                                modifier = Modifier.testTag("topic_quiz_suggestion_$idx")
                            )
                        }
                    }
                }

                QuizDifficultySelector(
                    selected = difficulty,
                    onSelect = { difficulty = it },
                    strings = strings,
                    testTagPrefix = "topic_quiz_diff"
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.mcqCountPickerLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "$count ${strings.mcqGenerateSuffix}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(5, 10, 20, 30, 50).forEach { preset ->
                            FilterChip(
                                selected = count == preset,
                                onClick = { count = preset },
                                label = { Text("$preset") },
                                modifier = Modifier.testTag("topic_quiz_count_$preset")
                            )
                        }
                    }

                    Slider(
                        value = count.toFloat(),
                        onValueChange = { count = it.roundToInt().coerceIn(1, 50) },
                        valueRange = 1f..50f,
                        steps = 48,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("topic_quiz_count_slider")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("1", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(strings.mcqCountMaxHint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("50", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                WebSearchToggleRow(
                    enabled = useWebSearch,
                    onToggle = { useWebSearch = it },
                    strings = strings,
                    testTag = "topic_quiz_web_search_toggle"
                )

                if (quizState.error != null) {
                    ErrorBannerCard(
                        message = quizState.error,
                        retryLabel = strings.retry,
                        onRetry = {
                            if (topic.isNotBlank()) {
                                onGenerate(topic.trim(), subject, difficulty, count, useWebSearch)
                            }
                        }
                    )
                }

                Button(
                    onClick = { onGenerate(topic.trim(), subject, difficulty, count, useWebSearch) },
                    enabled = topic.isNotBlank(),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("topic_quiz_generate_button")
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${strings.mcqGeneratePrefix} $count ${strings.mcqGenerateSuffix}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun TopicQuizPracticeStage(
    quizState: TopicQuizUiState,
    voiceState: VoiceAssistantUiState,
    quizLanguage: AppLanguage,
    strings: AppStrings,
    onSelectOption: (questionIndex: Int, optionIndex: Int) -> Unit,
    onRetake: () -> Unit,
    onNewTopic: () -> Unit,
    onSpeakOrToggle: (speechId: String, rawText: String, contentLanguage: AppLanguage) -> Unit,
    onOpenDoubtAssistant: (DoubtQuestionContext) -> Unit,
) {
    val total = quizState.mcqs.size
    val answeredCount = quizState.selectedAnswers.size
    val correctCount = quizState.mcqs.mapIndexed { idx, q ->
        if (quizState.selectedAnswers[idx] == q.correctIndex) 1 else 0
    }.sum()
    val optionLetters = listOf("A", "B", "C", "D")

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${strings.questionProgress} $answeredCount / $total",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    val diffLabel = when (quizState.difficulty) {
                        QuizDifficulty.EASY -> strings.difficultyEasy
                        QuizDifficulty.MEDIUM -> strings.difficultyMedium
                        QuizDifficulty.HARD -> strings.difficultyHard
                        QuizDifficulty.MIXED -> strings.quizDifficultyMixed
                    }
                    TopicBadgePill(
                        label = diffLabel,
                        container = MaterialTheme.colorScheme.secondaryContainer,
                        content = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                LinearProgressIndicator(
                    progress = { if (total > 0) answeredCount.toFloat() / total.toFloat() else 0f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.secondaryContainer
                )
            }
        }

        if (quizState.sources.isNotEmpty()) {
            item {
                VerifiedSourcesCard(sources = quizState.sources, strings = strings)
            }
        }

        if (answeredCount == total && total > 0) {
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.EmojiEvents,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(34.dp)
                            )
                            Column {
                                Text(
                                    text = strings.quizCompleteTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = "${strings.scoreSummaryPrefix}: $correctCount / $total",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onRetake,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("topic_quiz_retake_btn")
                            ) {
                                Text(strings.retakeQuiz, fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = onNewTopic,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("topic_quiz_new_after_btn")
                            ) {
                                Text(strings.topicQuizNewTopicBtn, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        itemsIndexed(quizState.mcqs) { qIdx, mcq ->
            val chosen = quizState.selectedAnswers[qIdx]
            val isAnswered = chosen != null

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
                        TopicBadgePill(
                            label = "Q${qIdx + 1}",
                            container = MaterialTheme.colorScheme.primaryContainer,
                            content = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (isAnswered) {
                            val right = chosen == mcq.correctIndex
                            TopicBadgePill(
                                label = if (right) strings.correctBadge else strings.incorrectBadge,
                                container = if (right) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                                content = if (right) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    Text(
                        text = mcq.question,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    mcq.options.forEachIndexed { oIdx, optionText ->
                        val isChosen = chosen == oIdx
                        val isCorrectOpt = oIdx == mcq.correctIndex

                        val bgColor = when {
                            !isAnswered -> MaterialTheme.colorScheme.surfaceContainerLow
                            isCorrectOpt -> MaterialTheme.colorScheme.secondaryContainer
                            isChosen -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f)
                        }
                        val borderColor = when {
                            !isAnswered -> MaterialTheme.colorScheme.outlineVariant
                            isCorrectOpt -> MaterialTheme.colorScheme.secondary
                            isChosen -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }

                        Surface(
                            onClick = {
                                if (!isAnswered) {
                                    onSelectOption(qIdx, oIdx)
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = bgColor,
                            border = BorderStroke(
                                if (isAnswered && (isCorrectOpt || isChosen)) 1.5.dp else 1.dp,
                                borderColor
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("topic_mcq_${qIdx}_opt_$oIdx")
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
                                        .background(MaterialTheme.colorScheme.surface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = optionLetters.getOrElse(oIdx) { "${oIdx + 1}" },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = optionText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isAnswered && isCorrectOpt) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = "Correct option",
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                } else if (isAnswered && isChosen) {
                                    Icon(
                                        Icons.Filled.Cancel,
                                        contentDescription = "Incorrect option",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = isAnswered && mcq.explanation.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "${strings.explanationLabel} ${mcq.explanation}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    AnimatedVisibility(visible = isAnswered) {
                        val correctOption = mcq.options.getOrNull(mcq.correctIndex).orEmpty()
                        val spokenContent = mcq.explanation.ifBlank {
                            "${mcq.question}. ${strings.correctAnswerShortLabel}: $correctOption"
                        }
                        QuestionDoubtActionRow(
                            speechId = "topic_mcq_${quizState.topic.hashCode()}_$qIdx",
                            voiceState = voiceState,
                            strings = strings,
                            onListenOrStop = {
                                onSpeakOrToggle(
                                    "topic_mcq_${quizState.topic.hashCode()}_$qIdx",
                                    spokenContent,
                                    quizLanguage
                                )
                            },
                            onAskAiTutor = {
                                onOpenDoubtAssistant(
                                    DoubtQuestionContext(
                                        id = "topic_${quizState.topic.hashCode()}_$qIdx",
                                        question = mcq.question,
                                        options = mcq.options,
                                        correctIndex = mcq.correctIndex,
                                        selectedIndex = chosen,
                                        explanation = mcq.explanation,
                                        sourceLanguage = quizLanguage,
                                        examTrack = quizState.topic
                                    )
                                )
                            },
                            testTagPrefix = "topic_mcq_$qIdx"
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun TopicBadgePill(label: String, container: Color, content: Color) {
    Surface(shape = RoundedCornerShape(50), color = container) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
