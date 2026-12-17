package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localization.AcademicSuiteStrings
import com.example.model.FlashcardItem
import com.example.model.SrsReviewGrade
import com.example.ui.components.ErrorBannerCard
import com.example.util.AcademicSuiteLogic

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartRevisionScreen(
    strings: AcademicSuiteStrings,
    cards: List<FlashcardItem>,
    isGenerating: Boolean,
    errorMessage: String?,
    bannerMessage: String?,
    onGenerateDeck: (subject: String, topic: String, count: Int) -> Unit,
    onReviewCard: (FlashcardItem, SrsReviewGrade) -> Unit,
    onDeleteCard: (String) -> Unit,
    onScheduleReminder: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var subject by remember { mutableStateOf("Physics") }
    var topic by remember { mutableStateOf("") }
    val nowMs = System.currentTimeMillis()
    val dueCards = remember(cards, nowMs) { cards.filter { AcademicSuiteLogic.isCardDue(it, nowMs) } }
    val activeCard = dueCards.firstOrNull()
    var flipped by remember(activeCard?.id) { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(strings.revisionTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("revision_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backLabel)
                    }
                },
                actions = {
                    IconButton(
                        onClick = onScheduleReminder,
                        modifier = Modifier.testTag("revision_reminder_btn")
                    ) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = strings.scheduleReminderBtn)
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("${dueCards.size}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                Text(strings.dueNowLabel, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("${cards.size}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                Text(strings.totalCardsLabel, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                if (bannerMessage != null) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(bannerMessage, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                if (errorMessage != null) {
                    item { ErrorBannerCard(message = errorMessage, retryLabel = "") }
                }

                if (activeCard != null) {
                    item {
                        Card(
                            onClick = { flipped = !flipped },
                            shape = RoundedCornerShape(24.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("revision_active_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "${activeCard.subject} • ${activeCard.topic}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = activeCard.front,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (!flipped) {
                                    Text(
                                        text = strings.tapToFlipLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                                    ) {
                                        Text(
                                            text = activeCard.back,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp)
                                        )
                                    }
                                    if (activeCard.hint.isNotBlank()) {
                                        Text(
                                            text = activeCard.hint,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(
                                            SrsReviewGrade.AGAIN to strings.gradeAgain,
                                            SrsReviewGrade.HARD to strings.gradeHard,
                                            SrsReviewGrade.GOOD to strings.gradeGood,
                                            SrsReviewGrade.EASY to strings.gradeEasy
                                        ).forEach { (grade, label) ->
                                            FilledTonalButton(
                                                onClick = {
                                                    flipped = false
                                                    onReviewCard(activeCard, grade)
                                                },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("revision_grade_${grade.name.lowercase()}")
                                            ) {
                                                Text(label, style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(strings.addFlashcardDeckBtn, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = subject,
                                onValueChange = { subject = it },
                                label = { Text(strings.subjectLabel) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("revision_subject_input")
                            )
                            OutlinedTextField(
                                value = topic,
                                onValueChange = { topic = it },
                                label = { Text(strings.chapterLabel) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("revision_topic_input")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { onGenerateDeck(subject, topic, 6) },
                                    enabled = !isGenerating,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("revision_generate_btn")
                                ) {
                                    Text(strings.generateLabel)
                                }
                                OutlinedButton(
                                    onClick = onScheduleReminder,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("revision_schedule_btn")
                                ) {
                                    Text(strings.scheduleReminderBtn)
                                }
                            }
                            if (isGenerating) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }

                items(cards.take(30), key = { it.id }) { card ->
                    Card(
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
                                Text(card.front, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${card.subject} • interval ${card.intervalDays}d • reps ${card.repetitions}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDeleteCard(card.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = strings.deleteLabel)
                            }
                        }
                    }
                }
            }
        }
    }
}
