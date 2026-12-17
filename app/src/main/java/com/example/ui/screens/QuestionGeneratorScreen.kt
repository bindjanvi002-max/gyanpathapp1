package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localization.AcademicSuiteStrings
import com.example.model.PracticeBankQuestion
import com.example.model.QuizDifficulty
import com.example.ui.components.ErrorBannerCard
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuestionGeneratorScreen(
    strings: AcademicSuiteStrings,
    questions: List<PracticeBankQuestion>,
    isLoading: Boolean,
    errorMessage: String?,
    initialSubject: String,
    initialChapter: String,
    targetCount: Int = 0,
    streamedCount: Int = 0,
    onGenerate: (subject: String, chapter: String, difficulty: QuizDifficulty, count: Int, append: Boolean) -> Unit,
    onSubmitQuiz: (List<PracticeBankQuestion>, Map<Int, Int>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var subject by remember { mutableStateOf(initialSubject.ifBlank { "Physics" }) }
    var chapter by remember { mutableStateOf(initialChapter) }
    var difficulty by remember { mutableStateOf(QuizDifficulty.MEDIUM) }
    var count by remember { mutableIntStateOf(15) }
    var resetNonce by remember { mutableIntStateOf(0) }
    val selectedAnswers = remember(resetNonce) { mutableStateMapOf<Int, Int>() }
    val revealedHints = remember(resetNonce) { mutableStateMapOf<Int, Boolean>() }
    var checked by remember(resetNonce) { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(strings.qGenTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("qgen_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backLabel)
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(strings.qGenSubtitle, style = MaterialTheme.typography.bodyMedium)
                            OutlinedTextField(
                                value = subject,
                                onValueChange = { subject = it },
                                label = { Text(strings.subjectLabel) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("qgen_subject_input")
                            )
                            OutlinedTextField(
                                value = chapter,
                                onValueChange = { chapter = it },
                                label = { Text(strings.chapterLabel) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("qgen_chapter_input")
                            )
                            Text(strings.difficultyLabel, style = MaterialTheme.typography.labelLarge)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(QuizDifficulty.EASY, QuizDifficulty.MEDIUM, QuizDifficulty.HARD, QuizDifficulty.MIXED).forEach { diff ->
                                    FilterChip(
                                        selected = difficulty == diff,
                                        onClick = { difficulty = diff },
                                        label = { Text(diff.name) },
                                        modifier = Modifier.testTag("qgen_diff_${diff.name.lowercase()}")
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(strings.countLabel, style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = "$count / 150",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(10, 25, 50, 100, 150).forEach { c ->
                                    FilterChip(
                                        selected = count == c,
                                        onClick = { count = c },
                                        label = { Text("$c") },
                                        modifier = Modifier.testTag("qgen_count_$c")
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalIconButton(
                                    onClick = { count = (count - 5).coerceIn(5, 150) },
                                    enabled = count > 5,
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("qgen_count_minus_btn")
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "Decrease question count")
                                }
                                Slider(
                                    value = count.toFloat(),
                                    onValueChange = { value ->
                                        count = ((value / 5f).roundToInt() * 5).coerceIn(5, 150)
                                    },
                                    valueRange = 5f..150f,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("qgen_count_slider")
                                )
                                FilledTonalIconButton(
                                    onClick = { count = (count + 5).coerceIn(5, 150) },
                                    enabled = count < 150,
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("qgen_count_plus_btn")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Increase question count")
                                }
                            }
                            Button(
                                onClick = {
                                    checked = false
                                    selectedAnswers.clear()
                                    revealedHints.clear()
                                    resetNonce++
                                    onGenerate(subject, chapter, difficulty, count, false)
                                },
                                enabled = !isLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("qgen_generate_btn")
                            ) {
                                Text("${strings.generateLabel} ($count)", fontWeight = FontWeight.Bold)
                            }
                            if (isLoading) {
                                if (targetCount > 0) {
                                    val frac = (streamedCount.toFloat() / targetCount.toFloat()).coerceIn(0.04f, 1f)
                                    LinearProgressIndicator(
                                        progress = { frac },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = String.format(strings.qGenStreamingFormat, streamedCount, targetCount),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                }

                if (errorMessage != null) {
                    item {
                        ErrorBannerCard(
                            message = errorMessage,
                            retryLabel = strings.retryLabel,
                            onRetry = if (!isLoading) {
                                {
                                    checked = false
                                    selectedAnswers.clear()
                                    revealedHints.clear()
                                    resetNonce++
                                    onGenerate(subject, chapter, difficulty, count, false)
                                }
                            } else {
                                null
                            }
                        )
                    }
                }

                if (questions.isNotEmpty()) {
                    itemsIndexed(questions, key = { idx, q -> "${q.id}_$idx" }) { idx, q ->
                        val chosen = selectedAnswers[idx]
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Q${idx + 1}. ${q.question}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                q.options.forEachIndexed { optIdx, opt ->
                                    val isSelected = chosen == optIdx
                                    val isCorrect = q.correctIndex == optIdx
                                    val bg = when {
                                        checked && isCorrect -> MaterialTheme.colorScheme.secondaryContainer
                                        checked && isSelected && !isCorrect -> MaterialTheme.colorScheme.errorContainer
                                        isSelected -> MaterialTheme.colorScheme.primaryContainer
                                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                                    }
                                    Surface(
                                        onClick = { if (!checked) selectedAnswers[idx] = optIdx },
                                        shape = RoundedCornerShape(12.dp),
                                        color = bg,
                                        border = BorderStroke(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("qgen_q_${idx}_opt_$optIdx")
                                    ) {
                                        Text(
                                            text = "${('A' + optIdx)}. $opt",
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                                if (q.hint.isNotBlank() && !checked) {
                                    TextButton(onClick = { revealedHints[idx] = !(revealedHints[idx] ?: false) }) {
                                        Text(strings.showHintLabel)
                                    }
                                    if (revealedHints[idx] == true) {
                                        Text(
                                            text = q.hint,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                if (checked) {
                                    Text(
                                        text = q.explanation,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!checked) {
                                Button(
                                    onClick = {
                                        checked = true
                                        onSubmitQuiz(questions, selectedAnswers.toMap())
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("qgen_submit_quiz_btn")
                                ) {
                                    Text(strings.submitQuizBtn)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    checked = false
                                    onGenerate(subject, chapter, difficulty, count, true)
                                },
                                enabled = !isLoading,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("qgen_generate_more_btn")
                            ) {
                                Text(strings.generateMoreLabel)
                            }
                        }
                    }
                }
            }
        }
    }
}
