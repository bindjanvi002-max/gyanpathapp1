package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.localization.AppStrings
import com.example.localization.PaperAnalysisStrings
import com.example.model.AnalyzedTopic
import com.example.model.PaperAnalysisReport
import com.example.model.PredictedQuestion
import com.example.model.StudyPlanTask
import com.example.model.TopicPriority
import com.example.model.TopicTrend
import com.example.ui.theme.HeroGradientEnd
import com.example.ui.theme.HeroGradientStart

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaperAnalysisReportScreen(
    report: PaperAnalysisReport?,
    completedIdsOverride: List<String>?,
    strings: AppStrings,
    paperStrings: PaperAnalysisStrings,
    onBack: () -> Unit,
    onToggleTask: (PaperAnalysisReport, String) -> Unit,
    onPracticePyq: (topic: String) -> Unit,
    onPracticeMock: (topic: String) -> Unit,
    isSyncingCloud: Boolean = false,
    isGeneratingPredicted: Boolean = false,
    onRetryCloudSync: (PaperAnalysisReport) -> Unit = {},
    onGenerateMorePredicted: (PaperAnalysisReport) -> Unit = {},
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(paperStrings.reportTitle, fontWeight = FontWeight.Bold)
                        if (report != null) {
                            Text(
                                text = "${report.examTrack} · ${report.yearSpanLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("report_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (report != null) {
                        IconButton(
                            onClick = {
                                val text = buildShareText(report, strings, paperStrings)
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    putExtra(Intent.EXTRA_TEXT, text)
                                    type = "text/plain"
                                }
                                context.startActivity(Intent.createChooser(intent, paperStrings.shareReport))
                            },
                            modifier = Modifier.testTag("report_share_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = paperStrings.shareReport)
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (report == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val activeCompleted = (completedIdsOverride ?: report.completedTaskIds).toSet()
        val totalTasks = report.studyPlanTasks.size
        val doneTasks = report.studyPlanTasks.count { it.id in activeCompleted }
        val progress = if (totalTasks > 0) doneTasks.toFloat() / totalTasks.toFloat() else 0f

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (report.isPendingLocalSync()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("pending_cloud_sync_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudUpload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = paperStrings.pendingSyncBannerTitle,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = paperStrings.pendingSyncBannerBody,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        FilledTonalButton(
                            onClick = { onRetryCloudSync(report) },
                            enabled = !isSyncingCloud,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("retry_cloud_sync_button")
                        ) {
                            if (isSyncingCloud) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(paperStrings.syncingCloud, fontWeight = FontWeight.Bold)
                            } else {
                                Text(paperStrings.retryCloudSync, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            val tabs = listOf(
                paperStrings.tabTopics,
                paperStrings.tabStudyPlan,
                paperStrings.tabTrends,
                paperStrings.tabPredicted
            )
            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTab,
                edgePadding = 16.dp,
                modifier = Modifier.widthIn(max = 720.dp)
            ) {
                tabs.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = {
                            Text(
                                text = title,
                                fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier.testTag("report_tab_$idx")
                    )
                }
            }

            when (selectedTab) {
                0 -> TopicsTab(
                    report = report,
                    doneTasks = doneTasks,
                    totalTasks = totalTasks,
                    progress = progress,
                    paperStrings = paperStrings,
                    onPracticePyq = onPracticePyq,
                    onPracticeMock = onPracticeMock
                )
                1 -> StudyPlanTab(
                    report = report,
                    completedIds = activeCompleted,
                    doneTasks = doneTasks,
                    totalTasks = totalTasks,
                    progress = progress,
                    paperStrings = paperStrings,
                    onToggleTask = { taskId -> onToggleTask(report, taskId) },
                    onPracticePyq = onPracticePyq
                )
                2 -> TrendsTab(
                    report = report,
                    strings = strings,
                    paperStrings = paperStrings
                )
                3 -> PredictedQuestionsTab(
                    report = report,
                    paperStrings = paperStrings,
                    isGeneratingMore = isGeneratingPredicted,
                    onGenerateMore = { onGenerateMorePredicted(report) },
                    onPracticePyq = onPracticePyq
                )
            }
        }
    }
}

@Composable
private fun SummaryHeroBanner(
    report: PaperAnalysisReport,
    doneTasks: Int,
    totalTasks: Int,
    progress: Float,
    paperStrings: PaperAnalysisStrings
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(HeroGradientStart, HeroGradientEnd)))
            .padding(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.2f)) {
                    Text(
                        text = "${report.planDays} ${paperStrings.daysSuffix} · ${report.dailyHours} ${paperStrings.hrsPerDaySuffix}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.2f)) {
                    Text(
                        text = report.sourceSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            if (report.subjectFocus.isNotBlank()) {
                Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.16f)) {
                    Text(
                        text = report.subjectFocus,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = report.executiveSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    color = Color(0xFF5EEAD4),
                    trackColor = Color.White.copy(alpha = 0.25f)
                )
                Text(
                    text = "$doneTasks/$totalTasks ${paperStrings.tasksCompletedLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun TopicsTab(
    report: PaperAnalysisReport,
    doneTasks: Int,
    totalTasks: Int,
    progress: Float,
    paperStrings: PaperAnalysisStrings,
    onPracticePyq: (String) -> Unit,
    onPracticeMock: (String) -> Unit,
) {
    val maxWeight = remember(report.topics) {
        report.topics.maxOfOrNull { it.weightagePercent }?.coerceAtLeast(1) ?: 100
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SummaryHeroBanner(report, doneTasks, totalTasks, progress, paperStrings)
        }

        itemsIndexed(report.topics) { idx, topic ->
            TopicWeightageCard(
                rank = idx + 1,
                topic = topic,
                maxWeight = maxWeight,
                paperStrings = paperStrings,
                onPracticePyq = { onPracticePyq(topic.name) },
                onPracticeMock = { onPracticeMock(topic.name) }
            )
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun TopicWeightageCard(
    rank: Int,
    topic: AnalyzedTopic,
    maxWeight: Int,
    paperStrings: PaperAnalysisStrings,
    onPracticePyq: () -> Unit,
    onPracticeMock: () -> Unit,
) {
    val (priorityLabel, priorityBg, priorityFg) = when (topic.priorityEnum()) {
        TopicPriority.MUST_DO -> Triple(
            paperStrings.priorityMustDo,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        TopicPriority.HIGH -> Triple(
            paperStrings.priorityHigh,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        TopicPriority.MEDIUM -> Triple(
            paperStrings.priorityMedium,
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    val (trendLabel, trendIcon) = when (topic.trendEnum()) {
        TopicTrend.RISING -> paperStrings.trendRising to Icons.AutoMirrored.Filled.TrendingUp
        TopicTrend.REPEATED -> paperStrings.trendRepeated to Icons.Filled.Repeat
        TopicTrend.CONSISTENT -> paperStrings.trendConsistent to Icons.Filled.Bolt
    }

    val barColor = when (topic.priorityEnum()) {
        TopicPriority.MUST_DO -> MaterialTheme.colorScheme.secondary
        TopicPriority.HIGH -> MaterialTheme.colorScheme.primary
        TopicPriority.MEDIUM -> MaterialTheme.colorScheme.tertiary
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("topic_card_$rank")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(shape = RoundedCornerShape(50), color = priorityBg) {
                            Text(
                                text = priorityLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = priorityFg,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = trendIcon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = trendLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Text(
                        text = "$rank. ${topic.name}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (topic.subject.isNotBlank()) {
                        Text(
                            text = topic.subject,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${topic.weightagePercent}%",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = barColor
                    )
                    Text(
                        text = paperStrings.weightageLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Proportional visual weightage bar
            LinearProgressIndicator(
                progress = { (topic.weightagePercent.toFloat() / maxWeight.toFloat()).coerceIn(0.08f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50)),
                color = barColor,
                trackColor = barColor.copy(alpha = 0.16f)
            )

            if (topic.expectedReason.isNotBlank()) {
                Text(
                    text = topic.expectedReason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // One-tap deep links into existing PYQ & Timed Mock drills
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = onPracticePyq,
                    leadingIcon = {
                        Icon(Icons.Filled.LibraryBooks, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text(paperStrings.practicePyq, fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.testTag("topic_pyq_btn_$rank")
                )
                AssistChip(
                    onClick = onPracticeMock,
                    leadingIcon = {
                        Icon(Icons.Filled.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text(paperStrings.practiceMock, fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.testTag("topic_mock_btn_$rank")
                )
            }
        }
    }
}

@Composable
private fun StudyPlanTab(
    report: PaperAnalysisReport,
    completedIds: Set<String>,
    doneTasks: Int,
    totalTasks: Int,
    progress: Float,
    paperStrings: PaperAnalysisStrings,
    onToggleTask: (String) -> Unit,
    onPracticePyq: (String) -> Unit,
) {
    val grouped = remember(report.studyPlanTasks) {
        report.studyPlanTasks.groupBy { it.phaseTitle.ifBlank { "Study Plan" } }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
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
                            text = "${report.planDays} ${paperStrings.daysSuffix} · ${report.dailyHours} ${paperStrings.hrsPerDaySuffix}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = "$doneTasks / $totalTasks ${paperStrings.tasksCompletedLabel}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.surface
                    )
                }
            }
        }

        grouped.forEach { (phase, tasks) ->
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = phase,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            items(tasks, key = { it.id }) { task ->
                StudyTaskCheckCard(
                    task = task,
                    checked = task.id in completedIds,
                    paperStrings = paperStrings,
                    onToggle = { onToggleTask(task.id) },
                    onPracticePyq = { onPracticePyq(task.topic) }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun StudyTaskCheckCard(
    task: StudyPlanTask,
    checked: Boolean,
    paperStrings: PaperAnalysisStrings,
    onToggle: () -> Unit,
    onPracticePyq: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (checked) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            1.dp,
            if (checked) MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = { onToggle() },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("plan_task_checkbox_${task.id}")
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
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
                            text = task.dayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${task.estimatedHours} ${paperStrings.estHoursSuffix}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = task.topic,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None,
                    color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = task.focusSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!checked) {
                    AssistChip(
                        onClick = onPracticePyq,
                        leadingIcon = {
                            Icon(Icons.Filled.LibraryBooks, contentDescription = null, modifier = Modifier.size(14.dp))
                        },
                        label = { Text(paperStrings.practicePyq, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TrendsTab(
    report: PaperAnalysisReport,
    strings: AppStrings,
    paperStrings: PaperAnalysisStrings,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Difficulty Mix Stacked Bar
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = paperStrings.difficultyMixTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    val easy = report.difficultyEasyPct.coerceAtLeast(0)
                    val med = report.difficultyMediumPct.coerceAtLeast(0)
                    val hard = report.difficultyHardPct.coerceAtLeast(0)
                    val total = (easy + med + hard).coerceAtLeast(1)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(16.dp)
                            .clip(RoundedCornerShape(50))
                    ) {
                        if (easy > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(easy.toFloat() / total)
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.secondary)
                            )
                        }
                        if (med > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(med.toFloat() / total)
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.tertiary)
                            )
                        }
                        if (hard > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(hard.toFloat() / total)
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.error)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        DifficultyLegendItem(strings.difficultyEasy, easy, MaterialTheme.colorScheme.secondary)
                        DifficultyLegendItem(strings.difficultyMedium, med, MaterialTheme.colorScheme.tertiary)
                        DifficultyLegendItem(strings.difficultyHard, hard, MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        // Question-Type Distribution & Format
        if (report.questionTypes.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("question_types_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Category,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = paperStrings.questionTypesTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        val maxQtShare = report.questionTypes.maxOfOrNull { it.sharePercent }?.coerceAtLeast(1) ?: 100
                        report.questionTypes.forEach { qt ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = qt.questionType,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "${qt.sharePercent}%",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { (qt.sharePercent.toFloat() / maxQtShare.toFloat()).coerceIn(0.08f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50)),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                )
                                if (qt.markingNote.isNotBlank()) {
                                    Text(
                                        text = qt.markingNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Examiner Traps & Negative-Marking Alerts
        if (report.commonTraps.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("common_traps_card")
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = paperStrings.commonTrapsTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        report.commonTraps.forEach { trap ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 7.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.error)
                                )
                                Text(
                                    text = trap,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Expected High-Probability Hot Topics
        if (report.expectedHotTopics.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = paperStrings.expectedHotTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        report.expectedHotTopics.forEach { hot ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 7.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.tertiary)
                                )
                                Text(
                                    text = hot,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Strategy Tips
        if (report.strategyTips.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lightbulb,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = paperStrings.strategyTipsTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        report.strategyTips.forEachIndexed { idx, tip ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = tip,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun PredictedQuestionsTab(
    report: PaperAnalysisReport,
    paperStrings: PaperAnalysisStrings,
    isGeneratingMore: Boolean,
    onGenerateMore: () -> Unit,
    onPracticePyq: (String) -> Unit,
) {
    val selectedOptionByQId = remember(report.id) { mutableStateMapOf<String, String>() }
    val expandedSolutionIds = remember(report.id) { mutableStateMapOf<String, Boolean>() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Psychology,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = paperStrings.predictedTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = paperStrings.predictedSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (report.predictedQuestions.size < 12) {
                        Button(
                            onClick = onGenerateMore,
                            enabled = !isGeneratingMore,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("generate_more_predicted_button")
                        ) {
                            if (isGeneratingMore) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(paperStrings.generatingMorePredicted, fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${paperStrings.generateMorePredicted} (${report.predictedQuestions.size}/12)",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        if (report.predictedQuestions.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = paperStrings.noPredictedQuestions,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            itemsIndexed(
                items = report.predictedQuestions,
                key = { idx, item -> "${item.id}_$idx" }
            ) { idx, q ->
                val qKey = "${q.id}_$idx"
                PredictedQuestionCard(
                    index = idx + 1,
                    question = q,
                    selectedOption = selectedOptionByQId[qKey],
                    solutionExpanded = expandedSolutionIds[qKey] == true,
                    paperStrings = paperStrings,
                    onSelectOption = { chosen -> selectedOptionByQId[qKey] = chosen },
                    onToggleSolution = {
                        expandedSolutionIds[qKey] = !(expandedSolutionIds[qKey] ?: false)
                    },
                    onPracticePyq = { onPracticePyq(q.topic) }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun PredictedQuestionCard(
    index: Int,
    question: PredictedQuestion,
    selectedOption: String?,
    solutionExpanded: Boolean,
    paperStrings: PaperAnalysisStrings,
    onSelectOption: (String) -> Unit,
    onToggleSolution: () -> Unit,
    onPracticePyq: () -> Unit,
) {
    val diffColors = when (question.difficulty.uppercase()) {
        "HARD" -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        "EASY" -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    }
    val hasAnswered = selectedOption != null

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("predicted_q_card_$index")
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            text = "Q$index · ${question.topic}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Surface(shape = RoundedCornerShape(50), color = diffColors.first) {
                        Text(
                            text = question.difficulty,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = diffColors.second,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (question.questionType.isNotBlank()) {
                Text(
                    text = question.questionType,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Text(
                text = question.questionText,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (question.options.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val labels = listOf("A", "B", "C", "D")
                    question.options.forEachIndexed { oIdx, opt ->
                        val isChosen = selectedOption == opt
                        val isCorrect = opt.equals(question.correctAnswer, ignoreCase = true) ||
                            (question.correctAnswer.trim().length == 1 && question.correctAnswer.trim().equals(labels.getOrNull(oIdx), ignoreCase = true))
                        val bgColor = when {
                            hasAnswered && isCorrect -> MaterialTheme.colorScheme.secondaryContainer
                            hasAnswered && isChosen && !isCorrect -> MaterialTheme.colorScheme.errorContainer
                            isChosen -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                        }
                        val borderColor = when {
                            hasAnswered && isCorrect -> MaterialTheme.colorScheme.secondary
                            hasAnswered && isChosen && !isCorrect -> MaterialTheme.colorScheme.error
                            isChosen -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = bgColor,
                            border = BorderStroke(1.dp, borderColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectOption(opt) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = labels.getOrElse(oIdx) { "${oIdx + 1}" },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Text(
                                    text = opt,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            } else {
                // Numerical / subjective predicted item
                if (!hasAnswered) {
                    FilledTonalButton(
                        onClick = { onSelectOption(question.correctAnswer) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(paperStrings.revealAnswer, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${paperStrings.verifiedAnswerPrefix}: ${question.correctAnswer}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onToggleSolution,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("predicted_solution_btn_$index")
                ) {
                    Text(
                        text = if (solutionExpanded) paperStrings.hideSolution else paperStrings.showSolution,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = if (solutionExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AssistChip(
                    onClick = onPracticePyq,
                    leadingIcon = {
                        Icon(Icons.Filled.LibraryBooks, contentDescription = null, modifier = Modifier.size(15.dp))
                    },
                    label = { Text(paperStrings.practicePyq, fontWeight = FontWeight.SemiBold) }
                )
            }

            AnimatedVisibility(visible = solutionExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${paperStrings.verifiedAnswerPrefix}: ${question.correctAnswer}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = question.stepByStepSolution,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    if (question.trapWarning.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${paperStrings.trapAlertPrefix}: ${question.trapWarning}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DifficultyLegendItem(label: String, pct: Int, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = "$label $pct%",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private fun buildShareText(
    report: PaperAnalysisReport,
    strings: AppStrings,
    paperStrings: PaperAnalysisStrings
): String = buildString {
    appendLine("📊 ${strings.appName} — ${report.examTrack} (${report.yearSpanLabel})")
    if (report.subjectFocus.isNotBlank()) {
        appendLine("Focus: ${report.subjectFocus}")
    }
    appendLine("${report.planDays} ${paperStrings.daysSuffix} · ${report.dailyHours} ${paperStrings.hrsPerDaySuffix}")
    appendLine()
    appendLine(report.executiveSummary)
    appendLine()
    appendLine("🔥 ${paperStrings.tabTopics}:")
    report.topics.take(8).forEachIndexed { idx, t ->
        appendLine("${idx + 1}. ${t.name} (${t.weightagePercent}%)")
    }
    if (report.questionTypes.isNotEmpty()) {
        appendLine()
        appendLine("🧩 ${paperStrings.questionTypesTitle}:")
        report.questionTypes.forEach { qt ->
            appendLine("• ${qt.questionType}: ${qt.sharePercent}%")
        }
    }
    if (report.commonTraps.isNotEmpty()) {
        appendLine()
        appendLine("⚠️ ${paperStrings.commonTrapsTitle}:")
        report.commonTraps.forEach { appendLine("• $it") }
    }
    if (report.predictedQuestions.isNotEmpty()) {
        appendLine()
        appendLine("🧠 ${paperStrings.predictedTitle}:")
        report.predictedQuestions.take(5).forEachIndexed { idx, q ->
            appendLine("${idx + 1}. [${q.topic}] ${q.questionText}")
            appendLine("   Ans: ${q.correctAnswer}")
        }
    }
    if (report.expectedHotTopics.isNotEmpty()) {
        appendLine()
        appendLine("🎯 ${paperStrings.expectedHotTitle}:")
        report.expectedHotTopics.forEach { appendLine("• $it") }
    }
    appendLine()
    appendLine("📅 ${paperStrings.tabStudyPlan}:")
    report.studyPlanTasks.take(12).forEach { task ->
        appendLine("• [${task.dayLabel}] ${task.topic} (${task.estimatedHours}h) — ${task.focusSummary}")
    }
}
