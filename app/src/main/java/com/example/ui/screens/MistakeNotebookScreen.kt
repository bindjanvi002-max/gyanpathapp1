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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.localization.AcademicSuiteStrings
import com.example.model.MistakeEntry
import com.example.ui.components.ErrorBannerCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MistakeNotebookScreen(
    strings: AcademicSuiteStrings,
    mistakes: List<MistakeEntry>,
    explainingId: String?,
    errorMessage: String?,
    onExplainDeeply: (MistakeEntry) -> Unit,
    onToggleResolved: (MistakeEntry) -> Unit,
    onSaveToFlashcard: (MistakeEntry) -> Unit,
    onDeleteMistake: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var filterTab by remember { mutableIntStateOf(0) } // 0=All, 1=ToFix, 2=Fixed
    val filtered = remember(mistakes, filterTab) {
        when (filterTab) {
            1 -> mistakes.filter { !it.resolved }
            2 -> mistakes.filter { it.resolved }
            else -> mistakes
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(strings.mistakeTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("mistakes_back_btn")) {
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(strings.mistakeSubtitle, style = MaterialTheme.typography.bodyMedium)
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            0 to "${strings.allMistakesTab} (${mistakes.size})",
                            1 to "${strings.unresolvedTab} (${mistakes.count { !it.resolved }})",
                            2 to "${strings.masteredTab} (${mistakes.count { it.resolved }})"
                        ).forEach { (idx, label) ->
                            FilterChip(
                                selected = filterTab == idx,
                                onClick = { filterTab = idx },
                                label = { Text(label) },
                                modifier = Modifier.testTag("mistakes_tab_$idx")
                            )
                        }
                    }
                }

                if (errorMessage != null) {
                    item { ErrorBannerCard(message = errorMessage, retryLabel = "") }
                }

                if (filtered.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(strings.emptyLabel, modifier = Modifier.padding(18.dp))
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { item ->
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (item.resolved) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.28f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                            ),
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
                                        text = "${item.subject} • ${item.topic} • ${item.sourceFeature}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { onDeleteMistake(item.id) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = strings.deleteLabel)
                                    }
                                }
                                Text(item.questionText, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                                ) {
                                    Text(
                                        text = "${strings.yourAnswerLabel}: ${item.selectedAnswer}",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp)
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                                ) {
                                    Text(
                                        text = "${strings.rightAnswerLabel}: ${item.correctAnswer}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp)
                                    )
                                }
                                if (item.wrongReason.isNotBlank()) {
                                    Text(
                                        text = "${strings.whyWrongLabel}: ${item.wrongReason}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                if (item.conceptFix.isNotBlank()) {
                                    Text(
                                        text = "${strings.conceptFixLabel}: ${item.conceptFix}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (explainingId == item.id) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = { onExplainDeeply(item) },
                                        enabled = explainingId == null,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                                        Text(" ${strings.recheckWithAiBtn}", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = { onSaveToFlashcard(item) },
                                        modifier = Modifier.testTag("mistake_to_card_${item.id}")
                                    ) {
                                        Icon(Icons.Filled.Style, contentDescription = strings.revisionTitle)
                                    }
                                    OutlinedButton(
                                        onClick = { onToggleResolved(item) },
                                        modifier = Modifier.testTag("mistake_resolve_${item.id}")
                                    ) {
                                        Icon(
                                            Icons.Filled.CheckCircle,
                                            contentDescription = strings.markResolvedBtn,
                                            tint = if (item.resolved) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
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
