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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localization.AcademicSuiteStrings
import com.example.model.StudyPlan
import com.example.ui.components.ErrorBannerCard
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartStudyPlannerScreen(
    strings: AcademicSuiteStrings,
    defaultExamTrack: String,
    plans: List<StudyPlan>,
    isLoading: Boolean,
    errorMessage: String?,
    onGeneratePlan: (examTrack: String, examDateLabel: String, daysRemaining: Int, dailyHours: Int, weakAreasRaw: String) -> Unit,
    onToggleTask: (StudyPlan, String) -> Unit,
    onDeletePlan: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var examTrack by remember(defaultExamTrack) { mutableStateOf(defaultExamTrack) }
    var examDateLabel by remember { mutableStateOf("2026-05-24") }
    var daysRemaining by remember { mutableFloatStateOf(45f) }
    var dailyHours by remember { mutableFloatStateOf(4f) }
    var weakAreasRaw by remember { mutableStateOf("") }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(strings.plannerTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("planner_back_btn")) {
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
                            Text(strings.plannerSubtitle, style = MaterialTheme.typography.bodyMedium)
                            OutlinedTextField(
                                value = examTrack,
                                onValueChange = { examTrack = it },
                                label = { Text("Exam") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("planner_exam_input")
                            )
                            OutlinedTextField(
                                value = examDateLabel,
                                onValueChange = { examDateLabel = it },
                                label = { Text(strings.examDateLabel) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("planner_date_input")
                            )
                            Text("${strings.daysLeftLabel}: ${daysRemaining.roundToInt()}", style = MaterialTheme.typography.labelLarge)
                            Slider(
                                value = daysRemaining,
                                onValueChange = { daysRemaining = it },
                                valueRange = 7f..180f,
                                modifier = Modifier.testTag("planner_days_slider")
                            )
                            Text("${strings.dailyHoursLabel}: ${dailyHours.roundToInt()}h", style = MaterialTheme.typography.labelLarge)
                            Slider(
                                value = dailyHours,
                                onValueChange = { dailyHours = it },
                                valueRange = 1f..14f,
                                steps = 12,
                                modifier = Modifier.testTag("planner_hours_slider")
                            )
                            OutlinedTextField(
                                value = weakAreasRaw,
                                onValueChange = { weakAreasRaw = it },
                                label = { Text(strings.weakTopicsInputLabel) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("planner_weak_input")
                            )
                            Button(
                                onClick = {
                                    onGeneratePlan(
                                        examTrack,
                                        examDateLabel,
                                        daysRemaining.roundToInt(),
                                        dailyHours.roundToInt(),
                                        weakAreasRaw
                                    )
                                },
                                enabled = !isLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("planner_create_btn")
                            ) {
                                Text(strings.createPlanBtn, fontWeight = FontWeight.Bold)
                            }
                            if (isLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }

                if (errorMessage != null) {
                    item { ErrorBannerCard(message = errorMessage, retryLabel = "") }
                }

                if (plans.isNotEmpty()) {
                    item {
                        Text(strings.savedPlansLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    items(plans, key = { it.id }) { plan ->
                        Card(
                            shape = RoundedCornerShape(20.dp),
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(plan.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(
                                            "${plan.examTrack} • ${plan.daysRemaining}d left • ${plan.dailyHours}h/day",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeletePlan(plan.id) },
                                        modifier = Modifier.testTag("planner_delete_${plan.id}")
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = strings.deleteLabel)
                                    }
                                }
                                if (plan.strategyOverview.isNotBlank()) {
                                    Text(plan.strategyOverview, style = MaterialTheme.typography.bodySmall)
                                }
                                val pct = if (plan.tasks.isEmpty()) 0f else plan.completedTaskIds.size.toFloat() / plan.tasks.size.toFloat()
                                LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())

                                plan.tasks.forEach { slot ->
                                    val done = slot.id in plan.completedTaskIds
                                    Surface(
                                        onClick = { onToggleTask(plan, slot.id) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (done) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
                                        else MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("planner_task_${slot.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Checkbox(checked = done, onCheckedChange = { onToggleTask(plan, slot.id) })
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${slot.dayLabel} • ${slot.timeSlot} (${slot.durationMinutes}m)",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Text(
                                                    text = "${slot.subject}: ${slot.topic}",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
