package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhotoLibrary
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localization.AcademicSuiteStrings
import com.example.model.AnswerEvaluation
import com.example.ui.components.ErrorBannerCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnswerEvaluatorScreen(
    strings: AcademicSuiteStrings,
    defaultExamTrack: String,
    activeEvaluation: AnswerEvaluation?,
    history: List<AnswerEvaluation>,
    isLoading: Boolean,
    errorMessage: String?,
    onEvaluate: (examTrack: String, subject: String, prompt: String, typedAnswer: String, maxMarks: Double, photoUris: List<Uri>) -> Unit,
    onSelectEvaluation: (AnswerEvaluation) -> Unit,
    onDeleteEvaluation: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var examTrack by remember(defaultExamTrack) { mutableStateOf(defaultExamTrack) }
    var subject by remember { mutableStateOf("GS / Descriptive") }
    var questionPrompt by remember { mutableStateOf("") }
    var typedAnswer by remember { mutableStateOf("") }
    var maxMarks by remember { mutableDoubleStateOf(10.0) }
    val selectedPhotos = remember { mutableStateListOf<Uri>() }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(3)
    ) { uris ->
        selectedPhotos.clear()
        selectedPhotos.addAll(uris.take(3))
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(strings.evaluatorTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("evaluator_back_btn")) {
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
                            Text(strings.evaluatorSubtitle, style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = examTrack,
                                    onValueChange = { examTrack = it },
                                    label = { Text("Exam") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = subject,
                                    onValueChange = { subject = it },
                                    label = { Text(strings.subjectLabel) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedTextField(
                                value = questionPrompt,
                                onValueChange = { questionPrompt = it },
                                label = { Text(strings.questionPromptLabel) },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("evaluator_prompt_input")
                            )
                            Text(strings.maxMarksLabel, style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(5.0, 10.0, 15.0, 20.0).forEach { m ->
                                    FilterChip(
                                        selected = maxMarks == m,
                                        onClick = { maxMarks = m },
                                        label = { Text("${m.toInt()}M") }
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("evaluator_upload_photo_btn")
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                                Text(" ${strings.attachSheetPhotoBtn} (${selectedPhotos.size}/3)")
                            }
                            OutlinedTextField(
                                value = typedAnswer,
                                onValueChange = { typedAnswer = it },
                                label = { Text(strings.typedAnswerLabel) },
                                minLines = 3,
                                maxLines = 8,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("evaluator_answer_input")
                            )
                            Button(
                                onClick = {
                                    onEvaluate(examTrack, subject, questionPrompt, typedAnswer, maxMarks, selectedPhotos.toList())
                                },
                                enabled = !isLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("evaluator_submit_btn")
                            ) {
                                Text(strings.evaluateAnswerBtn, fontWeight = FontWeight.Bold)
                            }
                            if (isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }

                if (errorMessage != null) {
                    item { ErrorBannerCard(message = errorMessage, retryLabel = "") }
                }

                if (activeEvaluation != null) {
                    item {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${activeEvaluation.examTrack} • ${activeEvaluation.subject}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "${activeEvaluation.awardedMarks} / ${activeEvaluation.maxMarks}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Text(activeEvaluation.overallFeedback, style = MaterialTheme.typography.bodyMedium)

                                if (activeEvaluation.criteriaBreakdown.isNotEmpty()) {
                                    Text(strings.criteriaBreakdownLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    activeEvaluation.criteriaBreakdown.forEach { c ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(10.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(c.criterion, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                                    Text("${c.score}/${c.maxScore}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                                }
                                                if (c.remark.isNotBlank()) {
                                                    Text(c.remark, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }
                                if (activeEvaluation.strengths.isNotEmpty()) {
                                    Text(strings.strengthsLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    activeEvaluation.strengths.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                                }
                                if (activeEvaluation.improvements.isNotEmpty()) {
                                    Text(strings.improvementsLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    activeEvaluation.improvements.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                                }
                                if (activeEvaluation.modelRewrite.isNotBlank()) {
                                    Text(strings.modelRewriteLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                                    ) {
                                        Text(
                                            text = activeEvaluation.modelRewrite,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (history.isNotEmpty()) {
                    items(history.take(10), key = { it.id }) { ev ->
                        Card(
                            onClick = { onSelectEvaluation(ev) },
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ev.questionPrompt, style = MaterialTheme.typography.titleSmall, maxLines = 1, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.height(2.dp))
                                    Text("${ev.subject} • ${ev.awardedMarks}/${ev.maxMarks}", style = MaterialTheme.typography.labelMedium)
                                }
                                IconButton(onClick = { onDeleteEvaluation(ev.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = strings.deleteLabel)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
