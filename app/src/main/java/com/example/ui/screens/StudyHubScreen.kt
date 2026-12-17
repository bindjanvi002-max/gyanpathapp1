package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localization.AcademicSuiteStrings
import com.example.model.UserStudyStats
import com.example.util.AcademicSuiteLogic

enum class StudyHubToolId {
    PERSONAL_TUTOR,
    QUESTION_GENERATOR,
    PERFORMANCE_ANALYTICS,
    SMART_PLANNER,
    SMART_REVISION,
    MISTAKE_NOTEBOOK,
    MOCK_TEST_CENTRE,
    ANSWER_EVALUATOR,
    DAILY_CURRENT_AFFAIRS,
    LEADERBOARD_STREAKS
}

private data class StudyHubToolItem(
    val id: StudyHubToolId,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val badge: String?,
    val tag: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyHubScreen(
    strings: AcademicSuiteStrings,
    userStats: UserStudyStats?,
    dueFlashcardsCount: Int,
    unresolvedMistakesCount: Int,
    onSelectTool: (StudyHubToolId) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val tools = listOf(
        StudyHubToolItem(
            id = StudyHubToolId.PERSONAL_TUTOR,
            title = strings.tutorTitle,
            subtitle = strings.tutorSubtitle,
            icon = Icons.Filled.Psychology,
            badge = "EN • HI • MR",
            tag = "hub_tool_tutor"
        ),
        StudyHubToolItem(
            id = StudyHubToolId.QUESTION_GENERATOR,
            title = strings.qGenTitle,
            subtitle = strings.qGenSubtitle,
            icon = Icons.Filled.Quiz,
            badge = "UNLIMITED",
            tag = "hub_tool_qgen"
        ),
        StudyHubToolItem(
            id = StudyHubToolId.PERFORMANCE_ANALYTICS,
            title = strings.analyticsTitle,
            subtitle = strings.analyticsSubtitle,
            icon = Icons.Filled.Analytics,
            badge = null,
            tag = "hub_tool_analytics"
        ),
        StudyHubToolItem(
            id = StudyHubToolId.SMART_PLANNER,
            title = strings.plannerTitle,
            subtitle = strings.plannerSubtitle,
            icon = Icons.Filled.CalendarMonth,
            badge = "AI PLAN",
            tag = "hub_tool_planner"
        ),
        StudyHubToolItem(
            id = StudyHubToolId.SMART_REVISION,
            title = strings.revisionTitle,
            subtitle = strings.revisionSubtitle,
            icon = Icons.Filled.Style,
            badge = if (dueFlashcardsCount > 0) "$dueFlashcardsCount DUE" else null,
            tag = "hub_tool_revision"
        ),
        StudyHubToolItem(
            id = StudyHubToolId.MISTAKE_NOTEBOOK,
            title = strings.mistakeTitle,
            subtitle = strings.mistakeSubtitle,
            icon = Icons.Filled.ErrorOutline,
            badge = if (unresolvedMistakesCount > 0) "$unresolvedMistakesCount" else null,
            tag = "hub_tool_mistakes"
        ),
        StudyHubToolItem(
            id = StudyHubToolId.MOCK_TEST_CENTRE,
            title = strings.mockCentreTitle,
            subtitle = strings.mockCentreSubtitle,
            icon = Icons.Filled.Timer,
            badge = "TIMED",
            tag = "hub_tool_mock_centre"
        ),
        StudyHubToolItem(
            id = StudyHubToolId.ANSWER_EVALUATOR,
            title = strings.evaluatorTitle,
            subtitle = strings.evaluatorSubtitle,
            icon = Icons.Filled.EditNote,
            badge = "RUBRIC",
            tag = "hub_tool_evaluator"
        ),
        StudyHubToolItem(
            id = StudyHubToolId.DAILY_CURRENT_AFFAIRS,
            title = strings.caTitle,
            subtitle = strings.caSubtitle,
            icon = Icons.Filled.Newspaper,
            badge = "UPSC • SSC",
            tag = "hub_tool_current_affairs"
        ),
        StudyHubToolItem(
            id = StudyHubToolId.LEADERBOARD_STREAKS,
            title = strings.leaderboardTitle,
            subtitle = strings.leaderboardSubtitle,
            icon = Icons.Filled.EmojiEvents,
            badge = "${userStats?.currentStreak ?: 0}d",
            tag = "hub_tool_leaderboard"
        )
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(strings.studyHubTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("study_hub_back_btn")
                    ) {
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
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = strings.studyHubBadge,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = strings.studyHubSubtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.LocalFireDepartment,
                                        contentDescription = strings.streakDaysLabel,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "${userStats?.currentStreak ?: 0}d • ${userStats?.totalXp ?: 0} XP",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                items(tools, key = { it.id.name }) { tool ->
                    Card(
                        onClick = { onSelectTool(tool.id) },
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(tool.tag)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = tool.icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = tool.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (tool.badge != null) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = tool.badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = tool.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = tool.title,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
