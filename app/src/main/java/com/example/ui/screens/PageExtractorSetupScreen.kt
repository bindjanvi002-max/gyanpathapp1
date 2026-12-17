package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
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
import androidx.compose.material3.OutlinedButton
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
import com.example.localization.PageExtractorStrings
import com.example.model.AsyncUiState
import com.example.model.CompetitiveExam
import com.example.model.PageExtractorStage
import com.example.model.PageSourceType
import com.example.model.TextbookPageAnalysis
import com.example.ui.components.AiDepthTogglePill
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.ImageCropAdjustStage
import com.example.ui.components.PageCameraCaptureStage
import com.example.ui.components.ThinkingAnimationCard
import com.example.ui.theme.HeroGradientEnd
import com.example.ui.theme.HeroGradientStart
import com.example.viewmodel.PageExtractorDraftState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PageExtractorSetupScreen(
    draftState: PageExtractorDraftState,
    analysesState: AsyncUiState<List<TextbookPageAnalysis>>,
    strings: AppStrings,
    pageStrings: PageExtractorStrings,
    deepReasoning: Boolean,
    onToggleDeepReasoning: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSelectExam: (String) -> Unit,
    onTitleChange: (String) -> Unit,
    onSubjectChange: (String) -> Unit,
    onOpenCamera: () -> Unit,
    onCloseCamera: () -> Unit,
    onCameraCaptured: (android.graphics.Bitmap) -> Unit,
    onOpenCropAdjust: () -> Unit,
    onCancelCropAdjust: () -> Unit,
    onApplyCropAdjust: (android.graphics.Bitmap) -> Unit,
    onPickPhotoUri: (Uri) -> Unit,
    onPickPdfUri: (Uri) -> Unit,
    onSelectPdfPage: (Int) -> Unit,
    onClearPage: () -> Unit,
    onExtractClick: () -> Unit,
    onOpenAnalysis: (TextbookPageAnalysis) -> Unit,
    onDeleteAnalysis: (String) -> Unit,
) {
    if (draftState.isCameraOpen) {
        PageCameraCaptureStage(
            strings = strings,
            pageStrings = pageStrings,
            onCaptured = onCameraCaptured,
            onClose = onCloseCamera
        )
        return
    }

    val cropTarget = draftState.originalBitmap ?: draftState.previewBitmap
    if (draftState.isAdjustingCrop && cropTarget != null) {
        ImageCropAdjustStage(
            originalBitmap = cropTarget,
            strings = strings,
            defaultFullFrame = true,
            onCancel = onCancelCropAdjust,
            onApply = onApplyCropAdjust
        )
        return
    }

    var pendingDelete by remember { mutableStateOf<TextbookPageAnalysis?>(null) }

    val photoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickPhotoUri(uri)
    }

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickPdfUri(uri)
    }

    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(pageStrings.deleteTitle, fontWeight = FontWeight.Bold) },
            text = { Text(pageStrings.deleteBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = pendingDelete!!
                        pendingDelete = null
                        onDeleteAnalysis(target.id)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_page_btn")
                ) { Text(strings.delete, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(strings.cancel) }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(pageStrings.screenTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("page_extractor_back_btn")) {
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
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(Brush.linearGradient(listOf(HeroGradientStart, HeroGradientEnd)))
                            .padding(20.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.FindInPage, contentDescription = null, tint = Color.White)
                                Text(
                                    text = pageStrings.heroTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = pageStrings.heroSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.92f)
                            )
                        }
                    }
                }

                if (draftState.isExtracting) {
                    item {
                        val stageSub = when (draftState.progress.stage) {
                            PageExtractorStage.PREPARING_PAGE -> pageStrings.stagePreparing
                            PageExtractorStage.SCANNING_LINES -> pageStrings.stageScanning
                            PageExtractorStage.SAVING_BANK, PageExtractorStage.DONE -> pageStrings.stageSaving
                        }
                        ThinkingAnimationCard(
                            title = pageStrings.extractingTitle,
                            subtitle = stageSub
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
                                Text(
                                    text = pageStrings.examLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    CompetitiveExam.entries.forEach { exam ->
                                        val label = exam.shortName
                                        val selected = draftState.examTrack.equals(label, ignoreCase = true)
                                        FilterChip(
                                            selected = selected,
                                            onClick = { onSelectExam(label) },
                                            label = { Text(label) },
                                            modifier = Modifier.testTag("page_exam_chip_${exam.name.lowercase()}")
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = draftState.titleHint,
                                    onValueChange = onTitleChange,
                                    label = { Text(pageStrings.titleLabel) },
                                    placeholder = { Text(pageStrings.titlePlaceholder) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("page_title_input")
                                )

                                OutlinedTextField(
                                    value = draftState.subjectHint,
                                    onValueChange = onSubjectChange,
                                    label = { Text(pageStrings.subjectLabel) },
                                    placeholder = { Text(pageStrings.subjectPlaceholder) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("page_subject_input")
                                )

                                Text(
                                    text = pageStrings.uploadSectionTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = onOpenCamera,
                                        enabled = !draftState.isLoadingFile,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(50.dp)
                                            .testTag("page_upload_camera_btn")
                                    ) {
                                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(pageStrings.scanCameraBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            photoLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        enabled = !draftState.isLoadingFile,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(50.dp)
                                            .testTag("page_upload_gallery_btn")
                                    ) {
                                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(pageStrings.pickGalleryBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    FilledTonalButton(
                                        onClick = { pdfLauncher.launch(arrayOf("application/pdf")) },
                                        enabled = !draftState.isLoadingFile,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(50.dp)
                                            .testTag("page_upload_pdf_btn")
                                    ) {
                                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(pageStrings.pickPdfBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }

                                if (draftState.isLoadingFile) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }

                                val previewBmp = draftState.previewBitmap
                                if (previewBmp != null) {
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = draftState.sourceLabel,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                TextButton(
                                                    onClick = onClearPage,
                                                    modifier = Modifier.testTag("page_clear_source_btn")
                                                ) {
                                                    Text(pageStrings.clearPageBtn)
                                                }
                                            }

                                            Image(
                                                bitmap = previewBmp.asImageBitmap(),
                                                contentDescription = "Selected textbook page preview",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(240.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                            )

                                            if (draftState.sourceType == PageSourceType.PDF_PAGE && draftState.pdfTotalPages > 1) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    OutlinedButton(
                                                        onClick = { onSelectPdfPage(draftState.pdfPageNumber - 1) },
                                                        enabled = draftState.pdfPageNumber > 1 && !draftState.isLoadingFile,
                                                        modifier = Modifier
                                                            .height(48.dp)
                                                            .testTag("pdf_prev_page_btn")
                                                    ) {
                                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null)
                                                        Text(pageStrings.prevPage)
                                                    }
                                                    Text(
                                                        text = "${pageStrings.pdfPageBadgePrefix} ${draftState.pdfPageNumber} / ${draftState.pdfTotalPages}",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    OutlinedButton(
                                                        onClick = { onSelectPdfPage(draftState.pdfPageNumber + 1) },
                                                        enabled = draftState.pdfPageNumber < draftState.pdfTotalPages && !draftState.isLoadingFile,
                                                        modifier = Modifier
                                                            .height(48.dp)
                                                            .testTag("pdf_next_page_btn")
                                                    ) {
                                                        Text(pageStrings.nextPage)
                                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                                                    }
                                                }
                                            } else {
                                                OutlinedButton(
                                                    onClick = onOpenCropAdjust,
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(48.dp)
                                                        .testTag("page_crop_adjust_btn")
                                                ) {
                                                    Icon(Icons.Filled.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(pageStrings.adjustCropBtn)
                                                }
                                            }
                                        }
                                    }
                                }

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

                                if (draftState.error != null) {
                                    ErrorBannerCard(
                                        message = draftState.error,
                                        retryLabel = strings.retry,
                                        onRetry = onExtractClick
                                    )
                                }

                                Button(
                                    onClick = onExtractClick,
                                    enabled = draftState.hasPageReady && !draftState.isLoadingFile,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .testTag("extract_page_questions_btn")
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = pageStrings.extractCta,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = pageStrings.savedHistoryTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                when (analysesState) {
                    is AsyncUiState.Loading -> {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp),
                                contentAlignment = Alignment.Center
                            ) { CircularProgressIndicator() }
                        }
                    }
                    is AsyncUiState.Error -> {
                        item { ErrorBannerCard(message = analysesState.message, retryLabel = strings.retry) }
                    }
                    is AsyncUiState.Success -> {
                        if (analysesState.data.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = pageStrings.savedHistoryEmpty,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(18.dp)
                                    )
                                }
                            }
                        } else {
                            items(analysesState.data, key = { it.id }) { doc ->
                                SavedPageAnalysisCard(
                                    doc = doc,
                                    pageStrings = pageStrings,
                                    onOpen = { onOpenAnalysis(doc) },
                                    onDelete = { pendingDelete = doc }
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
private fun SavedPageAnalysisCard(
    doc: TextbookPageAnalysis,
    pageStrings: PageExtractorStrings,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        onClick = onOpen,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("saved_page_card_${doc.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = doc.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${doc.examTrack} • ${doc.subject} • ${doc.questions.size} ${pageStrings.questionsCountSuffix}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = doc.sourceLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("delete_page_btn_${doc.id}")
            ) {
                Icon(Icons.Outlined.Delete, contentDescription = "Delete page bank")
            }
        }
    }
}
