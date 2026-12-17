package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Flag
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localization.AcademicSuiteStrings
import com.example.model.MarkingSchemePreset
import com.example.model.MockTestScorecard
import com.example.model.MockTestSession
import com.example.ui.components.ErrorBannerCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MockTestCentreScreen(
    strings: AcademicSuiteStrings,
    defaultExamTrack: String,
    activeSession: MockTestSession?,
    scorecard: MockTestScorecard?,
    isGenerating: Boolean,
    errorMessage: String?,
    onStartMock: (examTrack: String, subjectFocus: String, count: Int, durationMin: Int, scheme: MarkingSchemePreset) -> Unit,
    onSelectOption: (Int, Int) -> Unit,
    onToggleReviewFlag: (Int) -> Unit,
    onSubmitMock: () -> Unit,
    onResetMock: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var examTrack by remember(defaultExamTrack) { mutableStateOf(defaultExamTrack) }
    var subjectFocus by remember { mutableStateOf("") }
    var questionCount by remember { mutableIntStateOf(10) }
    var durationMinutes by remember { mutableIntStateOf(15) }
    var selectedScheme by remember { mutableStateOf(MarkingSchemePreset.PLUS4_MINUS1) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    if (activeSession != null && !activeSession.submitted) {
                        val mins = activeSession.remainingSeconds / 60
                        val secs = activeSession.remainingSeconds % 60
                        Text(
                            text = "${activeSession.examTrack} • %02d:%02d".format(mins, secs),
                            fontWeight = FontWeight.Bold,
                            color = if (activeSession.remainingSeconds < 60) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        Text(strings.mockCentreTitle, fontWeight = FontWeight.Bold)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("mock_centre_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backLabel)
                    }
                },
                actions = {
                    if (activeSession != null && !activeSession.submitted) {
                        TextButton(
                            onClick = onSubmitMock,
                            modifier = Modifier.testTag("mock_top_submit_btn")
                        ) {
                            Text(strings.submitTestBtn, fontWeight = FontWeight.Bold)
                        }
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
                if (errorMessage != null) {
                    item {
                        ErrorBannerCard(
                            message = errorMessage,
                            retryLabel = strings.retryLabel,
                            onRetry = if (!isGenerating) {
                                {
                                    onStartMock(
                                        examTrack,
                                        subjectFocus,
                                        questionCount,
                                        durationMinutes,
                                        selectedScheme
                                    )
                                }
                            } else {
                                null
                            }
                        )
                    }
                }

                if (activeSession == null) {
                    item {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(strings.mockCentreSubtitle, style = MaterialTheme.typography.bodyMedium)
                                OutlinedTextField(
                                    value = examTrack,
                                    onValueChange = { examTrack = it },
                                    label = { Text("Exam") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("mock_exam_input")
                                )
                                OutlinedTextField(
                                    value = subjectFocus,
                                    onValueChange = { subjectFocus = it },
                                    label = { Text("${strings.subjectLabel} / Syllabus (optional)") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("mock_subject_input")
                                )
                                Text(strings.markingSchemeLabel, style = MaterialTheme.typography.labelLarge)
                                MarkingSchemePreset.entries.chunked(2).forEach { pair ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        pair.forEach { preset ->
                                            FilterChip(
                                                selected = selectedScheme == preset,
                                                onClick = { selectedScheme = preset },
                                                label = { Text(preset.label, maxLines = 1) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                                Text(strings.countLabel, style = MaterialTheme.typography.labelLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(10, 15, 20, 30).forEach { c ->
                                        FilterChip(
                                            selected = questionCount == c,
                                            onClick = {
                                                questionCount = c
                                                durationMinutes = (c * 1.5).toInt().coerceAtLeast(10)
                                            },
                                            label = { Text("$c Qs") }
                                        )
                                    }
                                }
                                Button(
                                    onClick = {
                                        onStartMock(examTrack, subjectFocus, questionCount, durationMinutes, selectedScheme)
                                    },
                                    enabled = !isGenerating,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("mock_start_btn")
                                ) {
                                    Text(strings.startMockBtn, fontWeight = FontWeight.Bold)
                                }
                                if (isGenerating) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                } else {
                    if (scorecard != null) {
                        item {
                            Card(
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(strings.scorecardTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "${strings.scoreMarksLabel}: ${scorecard.scoredMarks} / ${scorecard.maxMarks}  (${scorecard.accuracyPercent}% ${strings.accuracyLabel})",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Correct: ${scorecard.correctCount} • Wrong: ${scorecard.wrongCount} • ${strings.skippedLabel}: ${scorecard.skippedCount} • ${scorecard.avgSecondsPerQuestion}s/q",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    OutlinedButton(
                                        onClick = onResetMock,
                                        modifier = Modifier.testTag("mock_new_test_btn")
                                    ) {
                                        Text(strings.startMockBtn)
                                    }
                                }
                            }
                        }
                    }

                    itemsIndexed(activeSession.questions, key = { _, q -> q.id }) { idx, q ->
                        val chosen = activeSession.selectedAnswers[idx]
                        val flagged = idx in activeSession.markedForReview
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                                        text = "Q${idx + 1} • ${q.subject}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (!activeSession.submitted) {
                                        TextButton(onClick = { onToggleReviewFlag(idx) }) {
                                            Icon(
                                                Icons.Filled.Flag,
                                                contentDescription = strings.markReviewBtn,
                                                tint = if (flagged) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(strings.markReviewBtn)
                                        }
                                    }
                                }
                                Text(q.question, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                q.options.forEachIndexed { optIdx, opt ->
                                    val isSel = chosen == optIdx
                                    val isRight = q.correctIndex == optIdx
                                    val bg = when {
                                        activeSession.submitted && isRight -> MaterialTheme.colorScheme.secondaryContainer
                                        activeSession.submitted && isSel && !isRight -> MaterialTheme.colorScheme.errorContainer
                                        isSel -> MaterialTheme.colorScheme.primaryContainer
                                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                                    }
                                    Surface(
                                        onClick = { onSelectOption(idx, optIdx) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = bg,
                                        border = BorderStroke(
                                            width = if (isSel) 1.5.dp else 1.dp,
                                            color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("mock_q_${idx}_opt_$optIdx")
                                    ) {
                                        Text(
                                            text = "${('A' + optIdx)}. $opt",
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                                if (activeSession.submitted) {
                                    Text(
                                        text = q.explanation,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (!activeSession.submitted) {
                        item {
                            Button(
                                onClick = onSubmitMock,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("mock_bottom_submit_btn")
                            ) {
                                Text(strings.submitTestBtn, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
