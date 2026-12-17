package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Biotech
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Engineering
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.localization.AcademicSuiteStrings
import com.example.localization.AppStrings
import com.example.localization.ChapterTestStrings
import com.example.localization.ExamStrings
import com.example.localization.MindMapStrings
import com.example.localization.PageExtractorStrings
import com.example.localization.PaperAnalysisStrings
import com.example.localization.PrepareNotesStrings
import com.example.model.AsyncUiState
import com.example.model.CompetitiveExam
import com.example.model.StudyItem
import com.example.ui.components.AiDepthTogglePill
import com.example.ui.components.StudyItemCard
import com.example.ui.theme.HeroGradientStart
import com.example.ui.theme.SaffronHighlight

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamsCornerScreen(
    targetExam: CompetitiveExam?,
    customExamName: String?,
    itemsState: AsyncUiState<List<StudyItem>>,
    strings: AppStrings,
    examStrings: ExamStrings,
    paperStrings: PaperAnalysisStrings,
    chapterStrings: ChapterTestStrings,
    mindMapStrings: MindMapStrings,
    notesStrings: PrepareNotesStrings,
    pageStrings: PageExtractorStrings,
    suiteStrings: AcademicSuiteStrings,
    deepReasoning: Boolean,
    onToggleDeepReasoning: (Boolean) -> Unit,
    onSaveTargetExam: (CompetitiveExam, String?) -> Unit,
    onScanDoubt: (examLabel: String, examDesc: String) -> Unit,
    onGalleryDoubt: (examLabel: String, examDesc: String) -> Unit,
    onTypeDoubt: (examLabel: String, examDesc: String) -> Unit,
    onOpenPyq: () -> Unit,
    onOpenTimedMock: () -> Unit,
    onOpenMockCentre: () -> Unit,
    onOpenAnswerEvaluator: () -> Unit,
    onOpenCurrentAffairs: () -> Unit,
    onOpenTopicQuiz: () -> Unit,
    onOpenChapterTest: () -> Unit,
    onOpenMindMaps: () -> Unit,
    onOpenPrepareNotes: () -> Unit,
    onOpenPageExtractor: () -> Unit,
    onOpenPaperAnalysis: () -> Unit,
    onOpenItem: (String) -> Unit,
    onToggleBookmark: (StudyItem) -> Unit,
    modifier: Modifier = Modifier
) {
    var showSwitchSheet by remember { mutableStateOf(false) }

    if (targetExam == null) {
        ExamOnboardingPicker(
            initialExam = null,
            initialCustomName = customExamName.orEmpty(),
            examStrings = examStrings,
            onConfirm = onSaveTargetExam,
            modifier = modifier
        )
        return
    }

    val examLabel = targetExam.displayLabel(customExamName)
    val examDesc = targetExam.promptDescription(customExamName)
    val allItems = (itemsState as? AsyncUiState.Success)?.data.orEmpty()
    val examItems = remember(allItems) { allItems.filter { it.isCompetitive() } }

    if (showSwitchSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSwitchSheet = false },
            sheetState = sheetState
        ) {
            ExamSelectorContent(
                initialExam = targetExam,
                initialCustomName = customExamName.orEmpty(),
                examStrings = examStrings,
                onConfirm = { chosen, custom ->
                    showSwitchSheet = false
                    onSaveTargetExam(chosen, custom)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            )
            Spacer(Modifier.height(24.dp))
        }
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = examStrings.cornerTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    FilledTonalButton(
                        onClick = { showSwitchSheet = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("switch_exam_button")
                    ) {
                        Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(examStrings.switchExam, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // High-focus active exam hero banner (Deep Cobalt -> Warm Saffron accent)
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF0F2C7A),
                                    HeroGradientStart,
                                    Color(0xFFB45309)
                                )
                            )
                        )
                        .padding(22.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = 0.18f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Bolt,
                                        contentDescription = null,
                                        tint = SaffronHighlight,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = examStrings.cornerBadge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color.White.copy(alpha = 0.22f)
                            ) {
                                Text(
                                    text = "${examStrings.markingLabelPrefix}: ${targetExam.markingLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = examIcon(targetExam),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = examLabel,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (targetExam == CompetitiveExam.CUSTOM) examStrings.deepSolverTitle else targetExam.fullName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.88f)
                                )
                            }
                        }
                    }
                }
            }

            // Advanced Competitive Doubt Solver Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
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
                                Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = examStrings.deepSolverTitle,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = examStrings.deepSolverSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.aiSpeedLabel,
                                    style = MaterialTheme.typography.labelLarge,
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
                        Button(
                            onClick = { onScanDoubt(examLabel, examDesc) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("exam_scan_doubt_button")
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(examStrings.scanDoubt, fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { onGalleryDoubt(examLabel, examDesc) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("exam_gallery_doubt_button")
                            ) {
                                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(examStrings.galleryDoubt)
                            }
                            OutlinedButton(
                                onClick = { onTypeDoubt(examLabel, examDesc) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("exam_type_doubt_button")
                            ) {
                                Icon(Icons.Filled.Keyboard, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(examStrings.typeDoubt)
                            }
                        }
                    }
                }
            }

            // Rank Booster Practice Drills
            item {
                Text(
                    text = examStrings.toolsSectionTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PracticeModeCard(
                        title = examStrings.pyqCardTitle,
                        subtitle = examStrings.pyqCardSubtitle,
                        icon = Icons.Filled.LibraryBooks,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.secondary,
                        onClick = onOpenPyq,
                        tag = "open_pyq_practice_card"
                    )
                    PracticeModeCard(
                        title = examStrings.mockCardTitle,
                        subtitle = examStrings.mockCardSubtitle,
                        icon = Icons.Filled.Timer,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        iconTint = MaterialTheme.colorScheme.tertiary,
                        badge = targetExam.markingLabel,
                        onClick = onOpenTimedMock,
                        tag = "open_timed_mock_card"
                    )
                    PracticeModeCard(
                        title = strings.topicQuizTileTitle,
                        subtitle = strings.topicQuizTileSubtitle,
                        icon = Icons.Filled.Public,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.primary,
                        badge = "WEB",
                        onClick = onOpenTopicQuiz,
                        tag = "open_topic_quiz_from_exams"
                    )
                    PracticeModeCard(
                        title = paperStrings.cardTitle,
                        subtitle = paperStrings.cardSubtitle,
                        icon = Icons.Filled.Analytics,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.primary,
                        badge = paperStrings.cardBadge,
                        onClick = onOpenPaperAnalysis,
                        tag = "open_paper_analysis_card"
                    )
                    PracticeModeCard(
                        title = chapterStrings.homeCardTitle,
                        subtitle = chapterStrings.homeCardSubtitle,
                        icon = Icons.Filled.Assignment,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        iconTint = MaterialTheme.colorScheme.tertiary,
                        badge = chapterStrings.badge40Marks,
                        onClick = onOpenChapterTest,
                        tag = "open_chapter_test_from_exams"
                    )
                    PracticeModeCard(
                        title = mindMapStrings.homeCardTitle,
                        subtitle = mindMapStrings.homeCardSubtitle,
                        icon = Icons.Filled.AccountTree,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.secondary,
                        badge = mindMapStrings.cardBadge,
                        onClick = onOpenMindMaps,
                        tag = "open_mind_map_from_exams"
                    )
                    PracticeModeCard(
                        title = notesStrings.homeCardTitle,
                        subtitle = notesStrings.homeCardSubtitle,
                        icon = Icons.Filled.MenuBook,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.primary,
                        badge = notesStrings.badgeNew,
                        onClick = onOpenPrepareNotes,
                        tag = "open_prepare_notes_from_exams"
                    )
                    PracticeModeCard(
                        title = pageStrings.cardTitle,
                        subtitle = pageStrings.cardSubtitle,
                        icon = Icons.Filled.FindInPage,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.secondary,
                        badge = pageStrings.badgeEveryLine,
                        onClick = onOpenPageExtractor,
                        tag = "open_page_extractor_card"
                    )
                    PracticeModeCard(
                        title = suiteStrings.mockCentreTitle,
                        subtitle = suiteStrings.mockCentreSubtitle,
                        icon = Icons.Filled.Timer,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        iconTint = MaterialTheme.colorScheme.tertiary,
                        badge = "TIMED",
                        onClick = onOpenMockCentre,
                        tag = "open_mock_centre_from_exams"
                    )
                    PracticeModeCard(
                        title = suiteStrings.evaluatorTitle,
                        subtitle = suiteStrings.evaluatorSubtitle,
                        icon = Icons.Filled.EditNote,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.primary,
                        badge = "RUBRIC",
                        onClick = onOpenAnswerEvaluator,
                        tag = "open_evaluator_from_exams"
                    )
                    PracticeModeCard(
                        title = suiteStrings.caTitle,
                        subtitle = suiteStrings.caSubtitle,
                        icon = Icons.Filled.Public,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.secondary,
                        badge = "UPSC • SSC",
                        onClick = onOpenCurrentAffairs,
                        tag = "open_current_affairs_from_exams"
                    )
                }
            }

            // Recent Competitive Doubts
            item {
                Text(
                    text = examStrings.recentExamDoubts,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            if (examItems.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = examStrings.noExamDoubtsYet,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                items(examItems.take(6), key = { it.id }) { item ->
                    StudyItemCard(
                        item = item,
                        onClick = { onOpenItem(item.id) },
                        onToggleBookmark = { onToggleBookmark(item) }
                    )
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ExamOnboardingPicker(
    initialExam: CompetitiveExam?,
    initialCustomName: String,
    examStrings: ExamStrings,
    onConfirm: (CompetitiveExam, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        ExamSelectorContent(
            initialExam = initialExam,
            initialCustomName = initialCustomName,
            examStrings = examStrings,
            onConfirm = onConfirm,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp)
        )
    }
}

@Composable
fun ExamSelectorContent(
    initialExam: CompetitiveExam?,
    initialCustomName: String,
    examStrings: ExamStrings,
    onConfirm: (CompetitiveExam, String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var selected by remember(initialExam) { mutableStateOf(initialExam ?: CompetitiveExam.JEE) }
    var customName by remember(initialCustomName) { mutableStateOf(initialCustomName) }

    val canSave = selected != CompetitiveExam.CUSTOM || customName.trim().isNotEmpty()

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.EmojiEvents,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = examStrings.pickerTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        Text(
            text = examStrings.pickerSubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val rows = CompetitiveExam.entries.chunked(2)
        rows.forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { exam ->
                    val isSelected = selected == exam
                    Card(
                        onClick = { selected = exam },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        ),
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("exam_tile_${exam.name.lowercase()}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = examIcon(exam),
                                    contentDescription = null,
                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                                if (isSelected) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                text = exam.shortName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = exam.markingLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        if (selected == CompetitiveExam.CUSTOM) {
            OutlinedTextField(
                value = customName,
                onValueChange = { if (it.length <= 60) customName = it },
                label = { Text(examStrings.customExamLabel) },
                placeholder = { Text(examStrings.customExamPlaceholder) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_exam_name_input")
            )
        }

        Spacer(Modifier.height(4.dp))

        Button(
            onClick = {
                onConfirm(
                    selected,
                    if (selected == CompetitiveExam.CUSTOM) customName.trim() else null
                )
            },
            enabled = canSave,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("save_target_exam_button")
        ) {
            Text(
                text = examStrings.saveAndContinue,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun PracticeModeCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: Color,
    iconTint: Color,
    badge: String? = null,
    onClick: () -> Unit,
    tag: String
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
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
                    .size(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(containerColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(26.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (badge != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = containerColor
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = iconTint,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun examIcon(exam: CompetitiveExam): ImageVector = when (exam) {
    CompetitiveExam.JEE -> Icons.Filled.Engineering
    CompetitiveExam.NEET -> Icons.Filled.Biotech
    CompetitiveExam.UPSC -> Icons.Filled.AccountBalance
    CompetitiveExam.MHT_CET -> Icons.Filled.School
    CompetitiveExam.SSC -> Icons.Filled.EditNote
    CompetitiveExam.GATE -> Icons.Filled.Memory
    CompetitiveExam.CUSTOM -> Icons.Filled.EmojiEvents
}
