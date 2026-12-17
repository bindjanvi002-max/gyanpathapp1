package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.localization.AppStrings
import com.example.localization.ChapterTestStrings
import com.example.model.AsyncUiState
import com.example.model.CHAPTER_TEST_TOTAL_MARKS
import com.example.model.ChapterTestPaper
import com.example.model.ChapterTestProgress
import com.example.model.ChapterTestScoringMode
import com.example.model.ChapterTestStage
import com.example.model.MAX_PAPER_BATCH_BYTES
import com.example.model.QuizDifficulty
import com.example.ui.components.AiDepthTogglePill
import com.example.ui.components.ErrorBannerCard
import com.example.ui.theme.HeroGradientEnd
import com.example.ui.theme.HeroGradientStart
import com.example.viewmodel.ChapterTestDraftState
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChapterTestSetupScreen(
    draftState: ChapterTestDraftState,
    testsState: AsyncUiState<List<ChapterTestPaper>>,
    strings: AppStrings,
    chapterStrings: ChapterTestStrings,
    deepReasoning: Boolean,
    onToggleDeepReasoning: (Boolean) -> Unit,
    onBack: () -> Unit,
    onChapterTitleChange: (String) -> Unit,
    onSubjectChange: (String) -> Unit,
    onClassOrExamChange: (String) -> Unit,
    onSelectScoringMode: (ChapterTestScoringMode) -> Unit,
    onSelectDifficulty: (QuizDifficulty) -> Unit,
    onImportPdfs: (List<Uri>) -> Unit,
    onImportPhotos: (List<Uri>) -> Unit,
    onRemovePdf: (String) -> Unit,
    onRemovePhoto: (String) -> Unit,
    onPastedTextChange: (String) -> Unit,
    onClearDraft: () -> Unit,
    onGenerateClick: () -> Unit,
    onOpenTest: (ChapterTestPaper) -> Unit,
    onDeleteTest: (String) -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<ChapterTestPaper?>(null) }

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onImportPdfs(uris)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        if (uris.isNotEmpty()) onImportPhotos(uris)
    }

    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(chapterStrings.deleteTestTitle, fontWeight = FontWeight.Bold) },
            text = { Text(chapterStrings.deleteTestBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = pendingDelete!!
                        pendingDelete = null
                        onDeleteTest(target.id)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_chapter_test_btn")
                ) {
                    Text(strings.delete, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(strings.cancel) }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(chapterStrings.screenTitle, fontWeight = FontWeight.Bold)
                        Text(
                            text = chapterStrings.screenSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chapter_test_setup_back")) {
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
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (draftState.isGenerating) {
                    item {
                        ChapterTestStageProgressCard(
                            progress = draftState.progress,
                            chapterStrings = chapterStrings
                        )
                    }
                } else {
                    item {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Assignment,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = chapterStrings.uploadTitle,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.tertiaryContainer
                                    ) {
                                        Text(
                                            text = chapterStrings.badge40Marks,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = chapterStrings.uploadSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                OutlinedTextField(
                                    value = draftState.chapterTitleHint,
                                    onValueChange = onChapterTitleChange,
                                    label = { Text(chapterStrings.chapterTitleLabel) },
                                    placeholder = { Text(chapterStrings.chapterTitlePlaceholder) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("chapter_title_input")
                                )

                                OutlinedTextField(
                                    value = draftState.subjectHint,
                                    onValueChange = onSubjectChange,
                                    label = { Text(chapterStrings.subjectHintLabel) },
                                    placeholder = { Text(chapterStrings.subjectHintPlaceholder) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("chapter_subject_input")
                                )

                                OutlinedTextField(
                                    value = draftState.classOrExamHint,
                                    onValueChange = onClassOrExamChange,
                                    label = { Text(chapterStrings.classOrExamLabel) },
                                    placeholder = { Text(chapterStrings.classOrExamPlaceholder) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("chapter_class_exam_input")
                                )

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    chapterStrings.classOrExamQuickChips.forEach { chip ->
                                        FilterChip(
                                            selected = draftState.classOrExamHint.equals(chip, ignoreCase = true),
                                            onClick = {
                                                val next = if (draftState.classOrExamHint.equals(chip, ignoreCase = true)) "" else chip
                                                onClassOrExamChange(next)
                                            },
                                            label = { Text(chip) },
                                            modifier = Modifier.testTag("chapter_class_chip_${chip.lowercase().replace(" ", "_")}")
                                        )
                                    }
                                }

                                if (draftState.isTopicOnlyMode) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("chapter_topic_only_hint")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Public,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = chapterStrings.topicOnlyHint,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                }

                                // Competitive +4/-1 vs Standard MCQ Scoring Pattern Toggle
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = chapterStrings.scoringModeLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        ScoringModeCard(
                                            selected = draftState.scoringMode == ChapterTestScoringMode.COMPETITIVE,
                                            title = chapterStrings.competitiveModeTitle,
                                            subtitle = chapterStrings.competitiveModeSubtitle,
                                            badge = chapterStrings.competitiveModeBadge,
                                            icon = Icons.Filled.Bolt,
                                            accentColor = MaterialTheme.colorScheme.tertiary,
                                            onClick = { onSelectScoringMode(ChapterTestScoringMode.COMPETITIVE) },
                                            testTag = "chapter_mode_competitive",
                                            modifier = Modifier.weight(1f)
                                        )
                                        ScoringModeCard(
                                            selected = draftState.scoringMode == ChapterTestScoringMode.STANDARD,
                                            title = chapterStrings.standardModeTitle,
                                            subtitle = chapterStrings.standardModeSubtitle,
                                            badge = chapterStrings.standardModeBadge,
                                            icon = Icons.Filled.Quiz,
                                            accentColor = MaterialTheme.colorScheme.primary,
                                            onClick = { onSelectScoringMode(ChapterTestScoringMode.STANDARD) },
                                            testTag = "chapter_mode_standard",
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }

                                // Difficulty chips
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = chapterStrings.difficultyLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        listOf(
                                            QuizDifficulty.EASY to strings.difficultyEasy,
                                            QuizDifficulty.MEDIUM to strings.difficultyMedium,
                                            QuizDifficulty.HARD to strings.difficultyHard,
                                            QuizDifficulty.MIXED to chapterStrings.diffBalanced
                                        ).forEach { (diff, label) ->
                                            FilterChip(
                                                selected = draftState.difficulty == diff,
                                                onClick = { onSelectDifficulty(diff) },
                                                label = { Text(label) },
                                                modifier = Modifier.testTag("chapter_diff_${diff.code.lowercase()}")
                                            )
                                        }
                                    }
                                }

                                // Speed vs Depth Toggle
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

                                // Upload PDF & Photo buttons
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                                        enabled = !draftState.isImportingFiles,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("chapter_add_pdf_button")
                                    ) {
                                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(chapterStrings.addPdfs, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        enabled = !draftState.isImportingFiles,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("chapter_add_photo_button")
                                    ) {
                                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(chapterStrings.addPhotos, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }

                                if (draftState.isImportingFiles) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }

                                val usedMb = draftState.totalAttachedBytes.toFloat() / (1024f * 1024f)
                                val maxMb = (MAX_PAPER_BATCH_BYTES / (1024L * 1024L)).toInt()
                                val ratio = (draftState.totalAttachedBytes.toFloat() / MAX_PAPER_BATCH_BYTES.toFloat()).coerceIn(0f, 1f)
                                if (draftState.pdfs.isNotEmpty() || draftState.photos.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${chapterStrings.uploadSizeLabel}: ${String.format(Locale.US, "%.1f", usedMb)} MB / $maxMb MB",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            TextButton(
                                                onClick = onClearDraft,
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Text(chapterStrings.clearOptionLabel, style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                        LinearProgressIndicator(
                                            progress = { ratio },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                        )
                                    }
                                }

                                // Attached PDF chips
                                if (draftState.pdfs.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        draftState.pdfs.forEach { pdf ->
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Filled.PictureAsPdf,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = pdf.displayName,
                                                            style = MaterialTheme.typography.labelLarge,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = "${String.format(Locale.US, "%.2f", pdf.sizeBytes / (1024f * 1024f))} MB",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = { onRemovePdf(pdf.id) },
                                                        modifier = Modifier.size(32.dp)
                                                    ) {
                                                        Icon(Icons.Filled.Close, contentDescription = "Remove PDF", modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Attached photo thumbnails
                                if (draftState.photos.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        draftState.photos.forEach { photo ->
                                            Box(modifier = Modifier.size(72.dp)) {
                                                Image(
                                                    bitmap = photo.bitmap.asImageBitmap(),
                                                    contentDescription = photo.displayName,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .clip(RoundedCornerShape(12.dp))
                                                )
                                                Surface(
                                                    onClick = { onRemovePhoto(photo.id) },
                                                    shape = CircleShape,
                                                    color = Color.Black.copy(alpha = 0.65f),
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(4.dp)
                                                        .size(22.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            Icons.Filled.Close,
                                                            contentDescription = "Remove photo",
                                                            tint = Color.White,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = draftState.pastedText,
                                    onValueChange = onPastedTextChange,
                                    label = { Text(chapterStrings.pastedTextLabel) },
                                    placeholder = { Text(chapterStrings.pastedTextPlaceholder) },
                                    minLines = 3,
                                    maxLines = 6,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("chapter_pasted_text_input")
                                )

                                // Dynamic MCQ-Only 40-Mark Blueprint Card
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = chapterStrings.blueprintSummaryTitle,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = if (draftState.scoringMode == ChapterTestScoringMode.COMPETITIVE) {
                                                chapterStrings.competitiveBlueprintLine
                                            } else {
                                                chapterStrings.standardBlueprintLine
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            listOf(
                                                chapterStrings.blueprintSecA,
                                                chapterStrings.blueprintSecB,
                                                chapterStrings.blueprintSecC,
                                                chapterStrings.blueprintSecD
                                            ).forEach { badge ->
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = MaterialTheme.colorScheme.surface
                                                ) {
                                                    Text(
                                                        text = badge,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (draftState.error != null) {
                                    ErrorBannerCard(
                                        message = draftState.error,
                                        retryLabel = strings.retry,
                                        onRetry = onGenerateClick
                                    )
                                }

                                Button(
                                    onClick = onGenerateClick,
                                    enabled = draftState.hasAnyInput && !draftState.isImportingFiles,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .testTag("generate_chapter_test_button")
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = chapterStrings.generateCta,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // Saved 40-Mark Papers History
                item {
                    Text(
                        text = chapterStrings.savedTestsTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                when (testsState) {
                    is AsyncUiState.Loading -> {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                    is AsyncUiState.Error -> {
                        item {
                            ErrorBannerCard(
                                message = testsState.message,
                                retryLabel = strings.retry
                            )
                        }
                    }
                    is AsyncUiState.Success -> {
                        if (testsState.data.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = chapterStrings.noSavedTests,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(18.dp)
                                    )
                                }
                            }
                        } else {
                            items(testsState.data, key = { it.id }) { paper ->
                                SavedChapterTestCard(
                                    paper = paper,
                                    chapterStrings = chapterStrings,
                                    onOpen = { onOpenTest(paper) },
                                    onDelete = { pendingDelete = paper }
                                )
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun ScoringModeCard(
    selected: Boolean,
    title: String,
    subtitle: String,
    badge: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) accentColor.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) accentColor else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier.testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (selected) accentColor else MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun ChapterTestStageProgressCard(
    progress: ChapterTestProgress,
    chapterStrings: ChapterTestStrings,
) {
    val animatedFraction by animateFloatAsState(
        targetValue = progress.fraction.coerceIn(0.05f, 1f),
        label = "chapterTestProgress"
    )
    val stageTitle = when (progress.stage) {
        ChapterTestStage.PREPARING_FILES -> chapterStrings.stagePreparing
        ChapterTestStage.COMPRESSING_PDF -> chapterStrings.stageCompressingPdf
        ChapterTestStage.EXTRACTING_CHAPTER ->
            if (progress.totalSteps > 1) {
                "${chapterStrings.stageExtractingPrefix} ${progress.currentStep}/${progress.totalSteps}…"
            } else {
                chapterStrings.stageGeneratingPaper
            }
        ChapterTestStage.SEARCHING_SYLLABUS -> chapterStrings.stageSearchingSyllabus
        ChapterTestStage.GENERATING_PAPER ->
            if (progress.totalSteps >= 10 && progress.currentStep > 0) {
                "${chapterStrings.stageGeneratingPaper} (${progress.currentStep}/${progress.totalSteps})"
            } else {
                chapterStrings.stageGeneratingPaper
            }
        ChapterTestStage.SAVING_PAPER -> chapterStrings.stageSavingPaper
        ChapterTestStage.GRADING_ANSWERS -> chapterStrings.stageGradingAnswers
        ChapterTestStage.IDLE -> chapterStrings.stagePreparing
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(HeroGradientStart, HeroGradientEnd)))
                    .padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stageTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        if (progress.detailHint.isNotBlank()) {
                            Text(
                                text = progress.detailHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            LinearProgressIndicator(
                progress = { animatedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(6.dp))
            )
        }
    }
}

@Composable
private fun SavedChapterTestCard(
    paper: ChapterTestPaper,
    chapterStrings: ChapterTestStrings,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val dateLabel = remember(paper.createdAt) {
        paper.createdAt?.toDate()?.let {
            SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(it)
        }.orEmpty()
    }
    val modeBadge = if (paper.isMcqOnlyPaper()) {
        if (paper.scoringModeEnum() == ChapterTestScoringMode.COMPETITIVE) {
            chapterStrings.competitiveModeBadge
        } else {
            chapterStrings.standardModeBadge
        }
    } else null

    val scoreText = if (paper.graded) {
        val formatted = if (paper.totalAwardedMarks % 1.0 == 0.0) {
            paper.totalAwardedMarks.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", paper.totalAwardedMarks)
        }
        "${chapterStrings.scoreBadgePrefix}: $formatted / ${paper.totalMarks}"
    } else {
        chapterStrings.notAttemptedBadge
    }

    Card(
        onClick = onOpen,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("saved_chapter_test_${paper.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (paper.graded) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.primaryContainer
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (paper.graded) Icons.Filled.CheckCircle else Icons.Filled.Assignment,
                    contentDescription = null,
                    tint = if (paper.graded) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = paper.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(
                        paper.subject.takeIf { it.isNotBlank() },
                        "${paper.questions.size} MCQs · ${paper.totalMarks} ${chapterStrings.marksSuffix}",
                        dateLabel.takeIf { it.isNotBlank() }
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (paper.graded) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = scoreText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (paper.graded) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                    if (modeBadge != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = modeBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_chapter_test_${paper.id}")
            ) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = "Delete paper",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
