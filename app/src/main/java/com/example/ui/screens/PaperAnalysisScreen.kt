package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import com.example.localization.AppStrings
import com.example.localization.PageExtractorStrings
import com.example.localization.PaperAnalysisStrings
import com.example.model.AsyncUiState
import com.example.model.MAX_PAPER_BATCH_BYTES
import com.example.model.PaperAnalysisExamTrack
import com.example.model.PaperAnalysisProgress
import com.example.model.PaperAnalysisReport
import com.example.model.PaperAnalysisStage
import com.example.model.YearSpanPreset
import com.example.ui.components.AiDepthTogglePill
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.PageCameraCaptureStage
import com.example.ui.theme.HeroGradientEnd
import com.example.ui.theme.HeroGradientStart
import com.example.viewmodel.PaperAnalysisDraftState
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaperAnalysisScreen(
    draftState: PaperAnalysisDraftState,
    reportsState: AsyncUiState<List<PaperAnalysisReport>>,
    strings: AppStrings,
    paperStrings: PaperAnalysisStrings,
    pageStrings: PageExtractorStrings,
    onBack: () -> Unit,
    onSelectExamTrack: (PaperAnalysisExamTrack) -> Unit,
    onCustomExamNameChange: (String) -> Unit,
    onSubjectFocusChange: (String) -> Unit,
    onSelectYearSpan: (YearSpanPreset) -> Unit,
    onCustomYearSpanChange: (String) -> Unit,
    onOpenCamera: () -> Unit,
    onCloseCamera: () -> Unit,
    onCameraCaptured: (android.graphics.Bitmap) -> Unit,
    onImportPdfs: (List<Uri>) -> Unit,
    onImportPhotos: (List<Uri>) -> Unit,
    onRemovePdf: (String) -> Unit,
    onRemovePhoto: (String) -> Unit,
    onPastedTextChange: (String) -> Unit,
    onClearDraft: () -> Unit,
    onPlanDaysChange: (Int) -> Unit,
    onDailyHoursChange: (Int) -> Unit,
    onAnalyzeClick: (resolvedYearSpan: String) -> Unit,
    onOpenReport: (String) -> Unit,
    onDeleteReport: (String) -> Unit,
    deepReasoning: Boolean = false,
    onToggleDeepReasoning: (Boolean) -> Unit = {},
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

    val examLabel = draftState.selectedExamTrack.displayLabel(draftState.customExamName)
    var pendingDelete by remember { mutableStateOf<PaperAnalysisReport?>(null) }

    // Zero-permission Android document picker for PDFs
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onImportPdfs(uris)
    }

    // Zero-permission Android Photo Picker for photographed paper pages
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        if (uris.isNotEmpty()) onImportPhotos(uris)
    }

    val resolvedYearSpan = when (draftState.yearSpanPreset) {
        YearSpanPreset.TWO_YEARS -> paperStrings.span2Years
        YearSpanPreset.FIVE_YEARS -> paperStrings.span5Years
        YearSpanPreset.TEN_YEARS -> paperStrings.span10Years
        YearSpanPreset.CUSTOM -> draftState.customYearSpan.trim().ifBlank { paperStrings.spanCustom }
    }

    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(paperStrings.deleteReportTitle, fontWeight = FontWeight.Bold) },
            text = { Text(paperStrings.deleteReportBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = pendingDelete!!
                        pendingDelete = null
                        onDeleteReport(target.id)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_report_button")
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
                        Text(paperStrings.screenTitle, fontWeight = FontWeight.Bold)
                        Text(
                            text = examLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("paper_analysis_back")) {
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
                if (draftState.isAnalyzing) {
                    item {
                        PaperAnalysisStageProgressCard(
                            progress = draftState.progress,
                            paperStrings = paperStrings
                        )
                    }
                } else {
                    // Upload Past Papers Card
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
                                            imageVector = Icons.Filled.Analytics,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = paperStrings.uploadSectionTitle,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (draftState.hasAnyInput) {
                                        TextButton(onClick = onClearDraft) {
                                            Text(paperStrings.clearAll)
                                        }
                                    }
                                }

                                Text(
                                    text = paperStrings.uploadSectionSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                // Competitive Exam Selector (JEE Main, JEE Adv, NEET, UPSC, GATE, CET, SSC, Custom)
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = paperStrings.selectExamLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        PaperAnalysisExamTrack.entries.forEach { track ->
                                            FilterChip(
                                                selected = draftState.selectedExamTrack == track,
                                                onClick = { onSelectExamTrack(track) },
                                                label = {
                                                    Text(
                                                        text = track.chipLabel(draftState.customExamName),
                                                        fontWeight = if (draftState.selectedExamTrack == track) FontWeight.Bold else FontWeight.Medium
                                                    )
                                                },
                                                modifier = Modifier.testTag("exam_chip_${track.name.lowercase()}")
                                            )
                                        }
                                    }
                                    if (draftState.selectedExamTrack == PaperAnalysisExamTrack.CUSTOM) {
                                        OutlinedTextField(
                                            value = draftState.customExamName,
                                            onValueChange = onCustomExamNameChange,
                                            placeholder = { Text(paperStrings.customExamPlaceholder) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("custom_exam_input")
                                        )
                                    }
                                }

                                // Optional Subject / Topic Focus input (also powers Exam + Topic Search without PDFs)
                                OutlinedTextField(
                                    value = draftState.subjectFocus,
                                    onValueChange = onSubjectFocusChange,
                                    label = { Text(paperStrings.subjectFocusLabel) },
                                    placeholder = { Text(draftState.selectedExamTrack.suggestedFocus) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("subject_focus_input")
                                )

                                // Year Span chips
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = paperStrings.yearSpanLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val presets = listOf(
                                            YearSpanPreset.TWO_YEARS to paperStrings.span2Years,
                                            YearSpanPreset.FIVE_YEARS to paperStrings.span5Years,
                                            YearSpanPreset.TEN_YEARS to paperStrings.span10Years,
                                            YearSpanPreset.CUSTOM to paperStrings.spanCustom,
                                        )
                                        presets.forEach { (preset, label) ->
                                            FilterChip(
                                                selected = draftState.yearSpanPreset == preset,
                                                onClick = { onSelectYearSpan(preset) },
                                                label = { Text(label) },
                                                modifier = Modifier.testTag("span_chip_${preset.name.lowercase()}")
                                            )
                                        }
                                    }
                                    if (draftState.yearSpanPreset == YearSpanPreset.CUSTOM) {
                                        OutlinedTextField(
                                            value = draftState.customYearSpan,
                                            onValueChange = onCustomYearSpanChange,
                                            placeholder = { Text(paperStrings.customSpanPlaceholder) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("custom_span_input")
                                        )
                                    }
                                }

                                // Picker action buttons: PDFs + Camera + Gallery
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                                        enabled = !draftState.isImportingFiles,
                                        shape = RoundedCornerShape(14.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("add_pdfs_button")
                                    ) {
                                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(paperStrings.addPdfs, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                    }
                                    FilledTonalButton(
                                        onClick = onOpenCamera,
                                        enabled = !draftState.isImportingFiles,
                                        shape = RoundedCornerShape(14.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("scan_camera_button")
                                    ) {
                                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(paperStrings.scanCamera, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        enabled = !draftState.isImportingFiles,
                                        shape = RoundedCornerShape(14.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("add_photos_button")
                                    ) {
                                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text(paperStrings.addPhotos, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                    }
                                }

                                if (draftState.isImportingFiles) {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(50))
                                    )
                                }

                                // Attached PDF chips
                                if (draftState.pdfs.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        draftState.pdfs.forEach { pdf ->
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        modifier = Modifier.weight(1f)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.PictureAsPdf,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Text(
                                                            text = pdf.displayName,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Text(
                                                            text = "${formatMb(pdf.sizeBytes)}${if (pdf.pageCount > 0) " · ${pdf.pageCount}p" else ""}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = { onRemovePdf(pdf.id) },
                                                        modifier = Modifier.size(32.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Close,
                                                            contentDescription = "Remove PDF",
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Attached photo thumbnails
                                if (draftState.photos.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        draftState.photos.forEach { photo ->
                                            val bmp = remember(photo.id) { photo.bitmap.asImageBitmap() }
                                            Box(modifier = Modifier.size(78.dp)) {
                                                Image(
                                                    bitmap = bmp,
                                                    contentDescription = photo.displayName,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .clip(RoundedCornerShape(12.dp))
                                                )
                                                Surface(
                                                    onClick = { onRemovePhoto(photo.id) },
                                                    shape = CircleShape,
                                                    color = Color.Black.copy(alpha = 0.68f),
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(3.dp)
                                                        .size(22.dp)
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Close,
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

                                // Payload size meter when files are attached
                                if (draftState.totalAttachedBytes > 0L) {
                                    val fraction = (draftState.totalAttachedBytes.toFloat() / MAX_PAPER_BATCH_BYTES.toFloat())
                                        .coerceIn(0f, 1f)
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = paperStrings.payloadLimitLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = "${formatMb(draftState.totalAttachedBytes)} / 30.0 MB",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (fraction > 0.85f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { fraction },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(5.dp)
                                                .clip(RoundedCornerShape(50)),
                                            color = if (fraction > 0.85f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                                        )
                                        Text(
                                            text = paperStrings.autoSplitHint,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                // Pasted text input
                                OutlinedTextField(
                                    value = draftState.pastedText,
                                    onValueChange = onPastedTextChange,
                                    label = { Text(paperStrings.pastedTextLabel) },
                                    placeholder = { Text(paperStrings.pastedTextPlaceholder) },
                                    minLines = 3,
                                    maxLines = 6,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("paper_pasted_text_input")
                                )

                                if (!draftState.hasMediaOrText) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.TravelExplore,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = paperStrings.topicSearchHint,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Study Plan Customization Card
                    item {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = paperStrings.planConfigTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )

                                // Target Duration quick chips + stepper
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = paperStrings.durationDaysLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FilledTonalIconButton(
                                            onClick = { onPlanDaysChange(draftState.planDays - 5) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(Icons.Filled.Remove, contentDescription = "Decrease days", modifier = Modifier.size(16.dp))
                                        }
                                        Text(
                                            text = "${draftState.planDays} ${paperStrings.daysSuffix}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        FilledTonalIconButton(
                                            onClick = { onPlanDaysChange(draftState.planDays + 5) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(Icons.Filled.Add, contentDescription = "Increase days", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(14, 30, 60, 90).forEach { presetDays ->
                                        FilterChip(
                                            selected = draftState.planDays == presetDays,
                                            onClick = { onPlanDaysChange(presetDays) },
                                            label = { Text("${presetDays}d") },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("plan_days_$presetDays")
                                        )
                                    }
                                }

                                // Daily study hours slider
                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = paperStrings.dailyHoursLabel,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${draftState.dailyHours} ${paperStrings.hrsPerDaySuffix} · ${draftState.planDays * draftState.dailyHours} ${paperStrings.estHoursSuffix}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                    Slider(
                                        value = draftState.dailyHours.toFloat(),
                                        onValueChange = { onDailyHoursChange(it.roundToInt()) },
                                        valueRange = 1f..12f,
                                        steps = 10,
                                        modifier = Modifier.testTag("daily_hours_slider")
                                    )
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
                            }
                        }
                    }

                    if (draftState.error != null) {
                        item {
                            ErrorBannerCard(
                                message = draftState.error,
                                retryLabel = strings.retry,
                                onRetry = { onAnalyzeClick(resolvedYearSpan) }
                            )
                        }
                    }

                    item {
                        Button(
                            onClick = { onAnalyzeClick(resolvedYearSpan) },
                            enabled = draftState.canRunAnalysis,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("analyze_papers_button")
                        ) {
                            Icon(
                                imageVector = if (draftState.hasMediaOrText) Icons.Filled.AutoAwesome else Icons.Filled.TravelExplore,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (draftState.hasMediaOrText) paperStrings.analyzeCta else paperStrings.analyzeTopicSearchCta,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Saved Reports History Section
                item {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = paperStrings.savedReportsTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                when (reportsState) {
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
                            ErrorBannerCard(message = reportsState.message, retryLabel = strings.retry)
                        }
                    }
                    is AsyncUiState.Success -> {
                        val reports = reportsState.data
                        if (reports.isEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = paperStrings.noSavedReports,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(18.dp)
                                    )
                                }
                            }
                        } else {
                            items(reports, key = { it.id }) { report ->
                                SavedReportCard(
                                    report = report,
                                    paperStrings = paperStrings,
                                    onClick = { onOpenReport(report.id) },
                                    onDeleteClick = { pendingDelete = report }
                                )
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

@Composable
private fun SavedReportCard(
    report: PaperAnalysisReport,
    paperStrings: PaperAnalysisStrings,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val dateText = remember(report.createdAt) {
        report.createdAt?.toDate()?.let {
            SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(it)
        }.orEmpty()
    }
    val done = report.completedCount()
    val total = report.studyPlanTasks.size
    val progress = report.completionFraction()

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("saved_report_card_${report.id}")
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = report.examTrack,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = report.yearSpanLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    if (report.isPendingLocalSync()) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = paperStrings.pendingSyncBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    } else if (dateText.isNotEmpty()) {
                        Text(
                            text = dateText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("delete_report_${report.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = "Delete report",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = report.executiveSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "${report.sourceSummary} · ${report.planDays} ${paperStrings.daysSuffix} · ${report.dailyHours} ${paperStrings.hrsPerDaySuffix}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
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
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.secondaryContainer
                )
                Text(
                    text = "$done/$total ${paperStrings.tasksCompletedLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

private fun formatMb(bytes: Long): String {
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}

@Composable
private fun PaperAnalysisStageProgressCard(
    progress: PaperAnalysisProgress,
    paperStrings: PaperAnalysisStrings,
) {
    val transition = rememberInfiniteTransition(label = "paperStagePulse")
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(850, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val animatedFraction by animateFloatAsState(
        targetValue = progress.fraction.coerceIn(0.05f, 1f),
        animationSpec = tween(durationMillis = 350),
        label = "stageFraction"
    )

    val stageIcon = when (progress.stage) {
        PaperAnalysisStage.PREPARING_FILES, PaperAnalysisStage.IDLE -> Icons.Filled.FolderOpen
        PaperAnalysisStage.COMPRESSING_PDF -> Icons.Filled.Compress
        PaperAnalysisStage.SEARCHING_TRENDS -> Icons.Filled.TravelExplore
        PaperAnalysisStage.ANALYZING_BATCH -> Icons.Filled.Analytics
        PaperAnalysisStage.SYNTHESIZING_PLAN -> Icons.Filled.AutoAwesome
        PaperAnalysisStage.SAVING_REPORT -> Icons.Filled.CloudDone
    }

    val stageTitle = when (progress.stage) {
        PaperAnalysisStage.PREPARING_FILES, PaperAnalysisStage.IDLE -> paperStrings.stagePreparing
        PaperAnalysisStage.COMPRESSING_PDF -> paperStrings.stageCompressingPdf
        PaperAnalysisStage.SEARCHING_TRENDS -> paperStrings.stageSearchingTrends
        PaperAnalysisStage.ANALYZING_BATCH -> {
            if (progress.totalSteps > 1) {
                "${paperStrings.stageAnalyzingBatchPrefix} ${progress.currentStep} ${paperStrings.stageBatchOf} ${progress.totalSteps}…"
            } else {
                paperStrings.analyzingTitle
            }
        }
        PaperAnalysisStage.SYNTHESIZING_PLAN -> paperStrings.stageBuildingPlan
        PaperAnalysisStage.SAVING_REPORT -> paperStrings.stageSavingReport
    }

    val stageOrder = listOf(
        PaperAnalysisStage.PREPARING_FILES,
        PaperAnalysisStage.COMPRESSING_PDF,
        PaperAnalysisStage.SEARCHING_TRENDS,
        PaperAnalysisStage.ANALYZING_BATCH,
        PaperAnalysisStage.SYNTHESIZING_PLAN,
        PaperAnalysisStage.SAVING_REPORT
    )
    val activeIdx = stageOrder.indexOf(progress.stage).coerceAtLeast(0)
    val pct = (animatedFraction * 100f).roundToInt().coerceIn(5, 100)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("paper_analysis_stage_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .scale(pulse)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(HeroGradientStart, HeroGradientEnd))),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = stageIcon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stageTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = progress.detailHint.ifBlank { paperStrings.analyzingSubtitle },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        stageOrder.forEachIndexed { idx, _ ->
                            val reached = idx <= activeIdx
                            Box(
                                modifier = Modifier
                                    .size(if (idx == activeIdx) 10.dp else 8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (reached) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    )
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "$pct%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                LinearProgressIndicator(
                    progress = { animatedFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer
                )
            }
        }
    }
}
