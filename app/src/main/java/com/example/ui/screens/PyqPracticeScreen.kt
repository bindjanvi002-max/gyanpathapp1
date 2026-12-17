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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableStateMapOf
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
import com.example.model.DifficultyLevel
import com.example.model.DoubtQuestionContext
import com.example.model.PyqPracticeQuestion
import com.example.ui.components.AiDepthTogglePill
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.QuestionDoubtActionRow
import com.example.ui.components.ThinkingAnimationCard
import com.example.ui.components.VerifiedSourcesCard
import com.example.ui.components.WebSearchToggleRow
import com.example.viewmodel.PyqUiState
import com.example.viewmodel.VoiceAssistantUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PyqPracticeScreen(
    exam: CompetitiveExam,
    customExamName: String?,
    pyqState: PyqUiState,
    voiceState: VoiceAssistantUiState,
    quizLanguage: AppLanguage,
    strings: AppStrings,
    examStrings: ExamStrings,
    onBack: () -> Unit,
    onGenerate: (topic: String, difficulty: String, count: Int, useWebSearch: Boolean) -> Unit,
    onSelectOption: (questionIndex: Int, optionIndex: Int) -> Unit,
    onClearOption: (questionIndex: Int) -> Unit,
    onResetAnswers: () -> Unit,
    onSaveQuestion: (PyqPracticeQuestion, String) -> Unit,
    onSpeakOrToggle: (speechId: String, rawText: String, contentLanguage: AppLanguage) -> Unit,
    onOpenDoubtAssistant: (DoubtQuestionContext) -> Unit,
    deepReasoning: Boolean = false,
    onToggleDeepReasoning: (Boolean) -> Unit = {},
    initialTopic: String? = null,
) {
    val examLabel = exam.displayLabel(customExamName)
    var topicInput by remember(pyqState.topic, initialTopic) {
        mutableStateOf(initialTopic?.takeIf { it.isNotBlank() } ?: pyqState.topic)
    }
    var difficultyKey by remember { mutableStateOf("Mixed") }
    var count by remember(pyqState.questionCount) { mutableIntStateOf(pyqState.questionCount.coerceIn(5, 50)) }
    var useWebSearch by remember(pyqState.useWebSearch) { mutableStateOf(pyqState.useWebSearch) }

    val revealedHints = remember(pyqState.questions) { mutableStateMapOf<String, Boolean>() }
    val revealedSolutions = remember(pyqState.questions) { mutableStateMapOf<String, Boolean>() }

    val answeredCount = pyqState.selectedAnswers.size
    val correctCount = pyqState.questions.indices.count { idx ->
        val chosen = pyqState.selectedAnswers[idx]
        chosen != null && chosen == pyqState.questions[idx].correctIndex
    }
    val wrongCount = (answeredCount - correctCount).coerceAtLeast(0)
    val letters = listOf("A", "B", "C", "D")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(examStrings.pyqScreenTitle, fontWeight = FontWeight.Bold)
                        Text(
                            text = examLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("pyq_back_button")) {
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
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = topicInput,
                                onValueChange = { if (it.length <= 120) topicInput = it },
                                label = { Text(examStrings.topicInputLabel) },
                                placeholder = { Text(examStrings.topicInputPlaceholder) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pyq_topic_input")
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                exam.suggestedTopics.forEachIndexed { idx, chip ->
                                    FilterChip(
                                        selected = topicInput.equals(chip, ignoreCase = true),
                                        onClick = { topicInput = chip },
                                        label = { Text(chip) },
                                        modifier = Modifier.testTag("pyq_topic_chip_$idx")
                                    )
                                }
                            }

                            // 5–50 Question Count Selector
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = examStrings.questionCountLabel,
                                            style = MaterialTheme.typography.labelLarge,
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
                                        text = examStrings.maxFiftyHint,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                            modifier = Modifier.testTag("pyq_count_$n")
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
                                        .testTag("pyq_count_slider")
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = examStrings.difficultyLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val diffs = listOf(
                                    "Mixed" to examStrings.diffMixed,
                                    "Moderate" to examStrings.diffModerate,
                                    "Hard" to examStrings.diffHard
                                )
                                diffs.forEach { (key, label) ->
                                    FilterChip(
                                        selected = difficultyKey == key,
                                        onClick = { difficultyKey = key },
                                        label = { Text(label) },
                                        modifier = Modifier.testTag("pyq_diff_${key.lowercase()}")
                                    )
                                }
                            }

                            WebSearchToggleRow(
                                enabled = useWebSearch,
                                onToggle = { useWebSearch = it },
                                strings = strings,
                                testTag = "pyq_web_search_toggle"
                            )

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

                            Button(
                                onClick = { onGenerate(topicInput.trim(), difficultyKey, count, useWebSearch) },
                                enabled = topicInput.isNotBlank() && !pyqState.isGenerating,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("generate_pyq_button")
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("${examStrings.generatePyqCta} ($count)", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (pyqState.isGenerating) {
                    item {
                        val stageSub = when {
                            pyqState.pyqStage == "SEARCHING" -> strings.quizSearchingWebStage
                            pyqState.pyqStage == "VERIFYING_STEPS" -> examStrings.stageDerivingVerify
                            pyqState.pyqStage == "SWITCHING_BACKUP" -> examStrings.stageSwitchingBackup
                            pyqState.targetCount > 0 ->
                                "${examStrings.mockGeneratedProgress} ${pyqState.generatedCount} / ${pyqState.targetCount} • ${examStrings.generatingPyqSubtitle}"
                            else -> examStrings.generatingPyqSubtitle
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ThinkingAnimationCard(
                                title = examStrings.generatingPyqTitle,
                                subtitle = stageSub
                            )
                            if (pyqState.targetCount > 8 && pyqState.pyqStage != "SEARCHING") {
                                val fraction = (pyqState.generatedCount.toFloat() / pyqState.targetCount.toFloat())
                                    .coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(50))
                                        .testTag("pyq_batch_progress_bar")
                                )
                            }
                        }
                    }
                }

                if (pyqState.error != null) {
                    item {
                        ErrorBannerCard(
                            message = pyqState.error,
                            retryLabel = strings.retry,
                            onRetry = {
                                if (topicInput.isNotBlank()) {
                                    onGenerate(topicInput.trim(), difficultyKey, count, useWebSearch)
                                }
                            }
                        )
                    }
                }

                if (pyqState.questions.isNotEmpty() && !pyqState.isGenerating) {
                    item {
                        PyqScoreSummaryBar(
                            total = pyqState.questions.size,
                            answered = answeredCount,
                            correct = correctCount,
                            wrong = wrongCount,
                            examStrings = examStrings,
                            onReset = onResetAnswers
                        )
                    }
                }

                if (pyqState.sources.isNotEmpty() && !pyqState.isGenerating) {
                    item {
                        VerifiedSourcesCard(sources = pyqState.sources, strings = strings)
                    }
                }

                itemsIndexed(pyqState.questions, key = { _, q -> q.id }) { index, q ->
                    val chosen = pyqState.selectedAnswers[index]
                    val isAnswered = chosen != null
                    val hintOpen = revealedHints[q.id] == true
                    val solOpen = revealedSolutions[q.id] == true
                    val diffText = when (q.difficulty) {
                        DifficultyLevel.EASY -> strings.difficultyEasy
                        DifficultyLevel.MEDIUM -> strings.difficultyMedium
                        DifficultyLevel.HARD -> strings.difficultyHard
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
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "Q${index + 1} • ${q.yearTag}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.tertiaryContainer
                                    ) {
                                        Text(
                                            text = diffText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                TextButton(
                                    onClick = { onSaveQuestion(q, pyqState.examLabel.ifBlank { examLabel }) },
                                    enabled = !q.savedToLibrary,
                                    modifier = Modifier.testTag("save_pyq_$index")
                                ) {
                                    Icon(
                                        imageVector = if (q.savedToLibrary) Icons.Filled.BookmarkAdded else Icons.Outlined.BookmarkAdd,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (q.savedToLibrary) examStrings.savedBadge else examStrings.saveToLibrary)
                                }
                            }

                            Text(
                                text = q.questionText,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )

                            // Interactive A-D MCQ Options
                            if (q.options.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    q.options.forEachIndexed { oIdx, optText ->
                                        val isChosen = chosen == oIdx
                                        val isCorrectOption = oIdx == q.correctIndex
                                        val revealChoiceFeedback = isAnswered || solOpen

                                        val bgColor = when {
                                            revealChoiceFeedback && isCorrectOption ->
                                                MaterialTheme.colorScheme.secondaryContainer
                                            revealChoiceFeedback && isChosen && !isCorrectOption ->
                                                MaterialTheme.colorScheme.errorContainer
                                            isChosen -> MaterialTheme.colorScheme.primaryContainer
                                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                                        }
                                        val borderColor = when {
                                            revealChoiceFeedback && isCorrectOption -> MaterialTheme.colorScheme.secondary
                                            revealChoiceFeedback && isChosen && !isCorrectOption -> MaterialTheme.colorScheme.error
                                            isChosen -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.outlineVariant
                                        }

                                        Surface(
                                            onClick = {
                                                if (!isAnswered) {
                                                    onSelectOption(index, oIdx)
                                                    revealedSolutions[q.id] = true
                                                }
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            color = bgColor,
                                            border = BorderStroke(if (isChosen || (revealChoiceFeedback && isCorrectOption)) 1.5.dp else 1.dp, borderColor),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("pyq_opt_${index}_$oIdx")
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
                                                            when {
                                                                revealChoiceFeedback && isCorrectOption -> MaterialTheme.colorScheme.secondary
                                                                revealChoiceFeedback && isChosen && !isCorrectOption -> MaterialTheme.colorScheme.error
                                                                isChosen -> MaterialTheme.colorScheme.primary
                                                                else -> MaterialTheme.colorScheme.surface
                                                            }
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = letters.getOrElse(oIdx) { "${oIdx + 1}" },
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if ((revealChoiceFeedback && (isCorrectOption || isChosen)) || isChosen) {
                                                            Color.White
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        }
                                                    )
                                                }
                                                Text(
                                                    text = optText,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (revealChoiceFeedback && isCorrectOption) {
                                                    Icon(
                                                        Icons.Filled.CheckCircle,
                                                        contentDescription = "Correct option",
                                                        tint = MaterialTheme.colorScheme.secondary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                } else if (revealChoiceFeedback && isChosen) {
                                                    Icon(
                                                        Icons.Filled.Cancel,
                                                        contentDescription = "Wrong option",
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (q.hint.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { revealedHints[q.id] = !hintOpen },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Filled.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (hintOpen) examStrings.hideHint else examStrings.showHint)
                                    }
                                }
                                OutlinedButton(
                                    onClick = { revealedSolutions[q.id] = !solOpen },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("toggle_pyq_solution_$index")
                                ) {
                                    Icon(
                                        imageVector = if (solOpen) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (solOpen) examStrings.hideSolution else examStrings.showSolution)
                                }
                                if (isAnswered) {
                                    TextButton(
                                        onClick = {
                                            onClearOption(index)
                                            revealedSolutions[q.id] = false
                                        },
                                        modifier = Modifier.testTag("clear_pyq_opt_$index")
                                    ) {
                                        Text(examStrings.clearChoice)
                                    }
                                }
                            }

                            AnimatedVisibility(visible = hintOpen && q.hint.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = q.hint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }

                            AnimatedVisibility(visible = solOpen) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "${strings.finalAnswerLabel}: ${q.finalAnswer}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }

                                    if (q.explanation.isNotBlank()) {
                                        Text(
                                            text = q.explanation,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        q.steps.forEachIndexed { sIdx, step ->
                                            Text(
                                                text = "${sIdx + 1}. ${step.title}: ${step.explanation}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    if (q.shortcutMethod.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    Icons.Filled.Bolt,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = q.shortcutMethod,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                                )
                                            }
                                        }
                                    }

                                    if (q.commonTrap.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    Icons.Filled.WarningAmber,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = "${examStrings.commonTrapSingle} ${q.commonTrap}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onErrorContainer
                                                )
                                            }
                                        }
                                    }

                                    if (q.verificationNote.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("pyq_verification_note_$index")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    Icons.Filled.Verified,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.tertiary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(
                                                        text = examStrings.verifiedCheckTitle,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                                    )
                                                    Text(
                                                        text = q.verificationNote,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    val spokenText = buildString {
                                        if (q.explanation.isNotBlank()) append(q.explanation)
                                        else append(q.finalAnswer)
                                        if (q.shortcutMethod.isNotBlank()) append(". ${q.shortcutMethod}")
                                    }
                                    QuestionDoubtActionRow(
                                        speechId = "pyq_mcq_${q.id}",
                                        voiceState = voiceState,
                                        strings = strings,
                                        onListenOrStop = {
                                            onSpeakOrToggle("pyq_mcq_${q.id}", spokenText, quizLanguage)
                                        },
                                        onAskAiTutor = {
                                            onOpenDoubtAssistant(
                                                DoubtQuestionContext(
                                                    id = "pyq_doubt_${q.id}",
                                                    question = q.questionText,
                                                    options = q.options,
                                                    correctIndex = q.correctIndex,
                                                    selectedIndex = chosen,
                                                    explanation = buildString {
                                                        append(q.explanation.ifBlank { q.finalAnswer })
                                                        if (q.shortcutMethod.isNotBlank()) append("\nShortcut: ${q.shortcutMethod}")
                                                        if (q.commonTrap.isNotBlank()) append("\nWatch out: ${q.commonTrap}")
                                                    }.trim(),
                                                    sourceLanguage = quizLanguage,
                                                    examTrack = pyqState.examLabel.ifBlank { examLabel }
                                                )
                                            )
                                        },
                                        testTagPrefix = "pyq_doubt_$index"
                                    )
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun PyqScoreSummaryBar(
    total: Int,
    answered: Int,
    correct: Int,
    wrong: Int,
    examStrings: ExamStrings,
    onReset: () -> Unit
) {
    val accuracy = if (answered == 0) 0 else ((correct * 100f) / answered).roundToInt()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pyq_score_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "$answered / $total • ${examStrings.accuracy}: $accuracy%",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${examStrings.correctCount}: $correct  •  ${examStrings.wrongCount}: $wrong",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (answered > 0) {
                TextButton(
                    onClick = onReset,
                    modifier = Modifier.testTag("pyq_reset_answers")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(examStrings.clearChoice)
                }
            }
        }
    }
}
