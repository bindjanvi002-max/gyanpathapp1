package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localization.AcademicSuiteStrings
import com.example.model.DailyCurrentAffairsDigest
import com.example.ui.components.ErrorBannerCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyCurrentAffairsScreen(
    strings: AcademicSuiteStrings,
    digest: DailyCurrentAffairsDigest?,
    isLoading: Boolean,
    errorMessage: String?,
    onFetchDigest: (examFocus: String) -> Unit,
    onSubmitQuiz: (Map<Int, Int>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    var selectedExam by remember { mutableStateOf("UPSC & SSC") }
    var activeTab by remember { mutableIntStateOf(0) } // 0=Briefs, 1=Quiz
    val selectedQuizAnswers = remember(digest?.dateLabel, digest?.language) { mutableStateMapOf<Int, Int>() }
    var quizChecked by remember(digest?.dateLabel, digest?.language) { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if ((digest == null || digest.items.isEmpty()) && !isLoading && errorMessage == null) {
            onFetchDigest(selectedExam)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(strings.caTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("ca_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backLabel)
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onFetchDigest(selectedExam) },
                        enabled = !isLoading,
                        modifier = Modifier.testTag("ca_refresh_btn")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = strings.refreshDigestBtn)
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(strings.caSubtitle, style = MaterialTheme.typography.bodyMedium)
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("UPSC & SSC", "Banking / RBI", "State PSC").forEach { focus ->
                            FilterChip(
                                selected = selectedExam == focus,
                                onClick = {
                                    selectedExam = focus
                                    onFetchDigest(focus)
                                },
                                label = { Text(focus) }
                            )
                        }
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = activeTab == 0,
                            onClick = { activeTab = 0 },
                            label = { Text(strings.newsBriefsTab) },
                            modifier = Modifier.testTag("ca_tab_briefs")
                        )
                        FilterChip(
                            selected = activeTab == 1,
                            onClick = { activeTab = 1 },
                            label = { Text(strings.dailyQuizTab) },
                            modifier = Modifier.testTag("ca_tab_quiz")
                        )
                    }
                }

                if (isLoading) {
                    item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
                }
                if (errorMessage != null) {
                    item {
                        ErrorBannerCard(
                            message = errorMessage,
                            retryLabel = strings.retryLabel,
                            onRetry = if (!isLoading) {
                                { onFetchDigest(selectedExam) }
                            } else {
                                null
                            }
                        )
                    }
                }

                if ((digest == null || digest.items.isEmpty()) && !isLoading && errorMessage == null) {
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(strings.caEmptyMessage, style = MaterialTheme.typography.bodyMedium)
                                Button(
                                    onClick = { onFetchDigest(selectedExam) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("ca_fetch_empty_btn")
                                ) {
                                    Text(strings.refreshDigestBtn, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                if (digest != null && digest.items.isNotEmpty()) {
                    if (activeTab == 0) {
                        items(digest.items, key = { it.id }) { item ->
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = item.category,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                    Text(item.headline, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(item.summary, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = item.examRelevance,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    item.keyFacts.forEach { fact ->
                                        Text("• $fact", style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (item.sourceUrl.startsWith("https://") || item.sourceUrl.startsWith("http://")) {
                                        TextButton(
                                            onClick = {
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.sourceUrl)))
                                                }
                                            }
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = strings.openSourceLabel)
                                            Text(" ${item.sourceTitle} • ${strings.openSourceLabel}")
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        itemsIndexed(digest.quiz, key = { _, q -> q.id }) { idx, q ->
                            val chosen = selectedQuizAnswers[idx]
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Q${idx + 1}. ${q.question}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    q.options.forEachIndexed { optIdx, opt ->
                                        val isSel = chosen == optIdx
                                        val isRight = q.correctIndex == optIdx
                                        val bg = when {
                                            quizChecked && isRight -> MaterialTheme.colorScheme.secondaryContainer
                                            quizChecked && isSel && !isRight -> MaterialTheme.colorScheme.errorContainer
                                            isSel -> MaterialTheme.colorScheme.primaryContainer
                                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                                        }
                                        Surface(
                                            onClick = { if (!quizChecked) selectedQuizAnswers[idx] = optIdx },
                                            shape = RoundedCornerShape(12.dp),
                                            color = bg,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("${('A' + optIdx)}. $opt", modifier = Modifier.padding(12.dp))
                                        }
                                    }
                                    if (quizChecked && q.explanation.isNotBlank()) {
                                        Text(q.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        if (digest.quiz.isNotEmpty() && !quizChecked) {
                            item {
                                Button(
                                    onClick = {
                                        quizChecked = true
                                        onSubmitQuiz(selectedQuizAnswers.toMap())
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("ca_submit_quiz_btn")
                                ) {
                                    Text(strings.submitQuizBtn, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
