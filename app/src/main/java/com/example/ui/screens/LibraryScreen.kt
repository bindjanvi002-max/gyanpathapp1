package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.localization.AppStrings
import com.example.localization.ExamStrings
import com.example.model.AsyncUiState
import com.example.model.StudyItem
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.StudyItemCard
import com.example.viewmodel.LibraryFilterState

@Composable
fun LibraryScreen(
    itemsState: AsyncUiState<List<StudyItem>>,
    filterState: LibraryFilterState,
    strings: AppStrings,
    examStrings: ExamStrings,
    onSearchChange: (String) -> Unit,
    onSubjectSelect: (String?) -> Unit,
    onBookmarkedOnlyChange: (Boolean) -> Unit,
    onExamOnlyChange: (Boolean) -> Unit,
    onOpenItem: (String) -> Unit,
    onToggleBookmark: (StudyItem) -> Unit,
    onDeleteItem: (StudyItem) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<StudyItem?>(null) }

    val allItems = (itemsState as? AsyncUiState.Success)?.data.orEmpty()
    val subjects = remember(allItems) {
        allItems.map { it.subject.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }
    val filteredItems = remember(allItems, filterState) {
        val q = filterState.query.trim().lowercase()
        allItems.filter { item ->
            val matchesBookmark = !filterState.bookmarkedOnly || item.bookmarked
            val matchesExam = !filterState.examOnly || item.isCompetitive()
            val matchesSubject = filterState.selectedSubject == null ||
                item.subject.equals(filterState.selectedSubject, ignoreCase = true)
            val matchesQuery = q.isEmpty() ||
                item.questionText.lowercase().contains(q) ||
                item.subject.lowercase().contains(q) ||
                item.finalAnswer.lowercase().contains(q) ||
                item.examTrack.orEmpty().lowercase().contains(q)
            matchesBookmark && matchesExam && matchesSubject && matchesQuery
        }
    }

    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(strings.deleteTitle, fontWeight = FontWeight.Bold) },
            text = { Text(strings.deleteBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = pendingDelete!!
                        pendingDelete = null
                        onDeleteItem(target)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_button")
                ) {
                    Text(strings.delete, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = strings.libraryTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                OutlinedTextField(
                    value = filterState.query,
                    onValueChange = onSearchChange,
                    placeholder = { Text(strings.searchPlaceholder) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (filterState.query.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("library_search_input")
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !filterState.bookmarkedOnly && !filterState.examOnly && filterState.selectedSubject == null,
                        onClick = {
                            onBookmarkedOnlyChange(false)
                            onExamOnlyChange(false)
                            onSubjectSelect(null)
                        },
                        label = { Text(strings.filterAll) },
                        modifier = Modifier.testTag("library_filter_all")
                    )
                    FilterChip(
                        selected = filterState.bookmarkedOnly,
                        onClick = { onBookmarkedOnlyChange(!filterState.bookmarkedOnly) },
                        leadingIcon = {
                            Icon(Icons.Filled.Bookmark, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(strings.filterBookmarked) },
                        modifier = Modifier.testTag("library_filter_saved")
                    )
                    FilterChip(
                        selected = filterState.examOnly,
                        onClick = { onExamOnlyChange(!filterState.examOnly) },
                        leadingIcon = {
                            Icon(Icons.Filled.EmojiEvents, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(examStrings.libraryExamFilter) },
                        modifier = Modifier.testTag("library_filter_exams")
                    )
                    subjects.forEach { subj ->
                        FilterChip(
                            selected = filterState.selectedSubject == subj,
                            onClick = {
                                onSubjectSelect(if (filterState.selectedSubject == subj) null else subj)
                            },
                            label = { Text(subj) }
                        )
                    }
                }
            }

            when (itemsState) {
                is AsyncUiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is AsyncUiState.Error -> {
                    item {
                        ErrorBannerCard(message = itemsState.message, retryLabel = strings.retry)
                    }
                }
                is AsyncUiState.Success -> {
                    if (allItems.isEmpty()) {
                        item {
                            Card(
                                shape = RoundedCornerShape(24.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_empty_library_1796694666085),
                                        contentDescription = "No saved questions illustration",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(160.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    Text(
                                        text = strings.emptyLibraryTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = strings.emptyLibraryBody,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    } else if (filteredItems.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = strings.emptySearchTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(filteredItems, key = { it.id }) { item ->
                            StudyItemCard(
                                item = item,
                                onClick = { onOpenItem(item.id) },
                                onToggleBookmark = { onToggleBookmark(item) },
                                onDeleteClick = { pendingDelete = item }
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}
