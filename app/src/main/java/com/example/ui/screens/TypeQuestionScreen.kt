package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localization.AppStrings
import com.example.localization.ExamStrings
import com.example.model.AppLanguage
import com.example.ui.components.AiDepthTogglePill
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.LanguageTogglePill
import com.example.ui.components.ThinkingAnimationCard
import com.example.ui.components.WebSearchToggleRow
import com.example.viewmodel.SolverUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TypeQuestionScreen(
    solverState: SolverUiState,
    defaultLanguage: AppLanguage,
    strings: AppStrings,
    onBack: () -> Unit,
    onSolve: (question: String, subject: String?, language: AppLanguage) -> Unit,
    examLabel: String? = null,
    examStrings: ExamStrings? = null,
    onClearExamMode: (() -> Unit)? = null,
    deepReasoning: Boolean = false,
    onToggleDeepReasoning: (Boolean) -> Unit = {},
    onToggleVerifyWithSearch: (Boolean) -> Unit = {},
) {
    var questionText by remember { mutableStateOf("") }
    var selectedSubjectIndex by remember { mutableStateOf(0) }
    var targetLanguage by remember(defaultLanguage) { mutableStateOf(defaultLanguage) }

    val subjectValue = strings.subjects.getOrNull(selectedSubjectIndex)?.takeIf { selectedSubjectIndex > 0 }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.typeScreenTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("type_back_button")) {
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                val activeExam = examLabel?.takeIf { it.isNotBlank() }
                if (activeExam != null && examStrings != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("type_exam_mode_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${examStrings.activeExamModeBanner}: $activeExam",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                            if (onClearExamMode != null && !solverState.isSolving) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Exit exam mode",
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .clickable { onClearExamMode() }
                                        .testTag("type_clear_exam_mode")
                                )
                            }
                        }
                    }
                }

                if (solverState.isSolving) {
                    val stageSubtitle = when (solverState.solveStage) {
                        "VERIFYING_STEPS" -> examStrings?.stageDerivingVerify ?: strings.solvingSubtitle
                        "VERIFYING_MATH" -> strings.stageVerifyingMath
                        "SEARCHING_WEB" -> strings.stageSearchingWeb
                        "SWITCHING_BACKUP" -> examStrings?.stageSwitchingBackup ?: strings.solvingSubtitle
                        else -> if (activeExam != null && examStrings != null) examStrings.solvingDeepSubtitle else strings.solvingSubtitle
                    }
                    ThinkingAnimationCard(
                        title = if (activeExam != null && examStrings != null) examStrings.solvingDeepTitle else strings.solvingTitle,
                        subtitle = stageSubtitle
                    )
                } else {
                    OutlinedTextField(
                        value = questionText,
                        onValueChange = { if (it.length <= 3500) questionText = it },
                        label = { Text(strings.typeInputLabel) },
                        placeholder = { Text(strings.typeInputPlaceholder) },
                        minLines = 4,
                        maxLines = 8,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("type_question_input")
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                    selected = selectedSubjectIndex == idx,
                                    onClick = { selectedSubjectIndex = idx },
                                    label = { Text(subj) },
                                    modifier = Modifier.testTag("subject_chip_$idx")
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.outputLanguageLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        LanguageTogglePill(
                            selected = targetLanguage,
                            onSelect = { targetLanguage = it },
                            compact = false
                        )
                    }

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

                    WebSearchToggleRow(
                        enabled = solverState.verifyWithSearch,
                        onToggle = onToggleVerifyWithSearch,
                        strings = strings,
                        title = strings.verifyWithSearchLabel,
                        onSubtitle = strings.verifyWithSearchOnSubtitle,
                        offSubtitle = strings.verifyWithSearchOffSubtitle,
                        testTag = "type_verify_search_toggle"
                    )

                    if (solverState.solveError != null) {
                        ErrorBannerCard(
                            message = solverState.solveError,
                            retryLabel = strings.retry,
                            onRetry = {
                                if (questionText.isNotBlank()) {
                                    onSolve(questionText, subjectValue, targetLanguage)
                                }
                            }
                        )
                    }

                    Button(
                        onClick = { onSolve(questionText, subjectValue, targetLanguage) },
                        enabled = questionText.isNotBlank(),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("type_solve_button")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.solveNow, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }

                    Spacer(Modifier.height(4.dp))

                    Text(
                        text = strings.tryExampleLabel,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    strings.sampleQuestions.forEachIndexed { idx, (tag, prompt) ->
                        Card(
                            onClick = {
                                questionText = prompt
                                val foundIdx = strings.subjects.indexOfFirst { it.equals(tag, ignoreCase = true) }
                                if (foundIdx >= 0) selectedSubjectIndex = foundIdx
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sample_question_$idx")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lightbulb,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = tag,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = prompt,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}
