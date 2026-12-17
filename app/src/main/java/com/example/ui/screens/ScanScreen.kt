package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.localization.AppStrings
import com.example.localization.ExamStrings
import com.example.model.AppLanguage
import com.example.model.InputSource
import com.example.ui.components.AiDepthTogglePill
import com.example.ui.components.ErrorBannerCard
import com.example.ui.components.ImageCropAdjustStage
import com.example.ui.components.LanguageTogglePill
import com.example.ui.components.ThinkingAnimationCard
import com.example.ui.components.WebSearchToggleRow
import com.example.util.BitmapUtils
import com.example.viewmodel.SolverUiState

private const val TAG = "ScanScreen"

@Composable
fun ScanScreen(
    solverState: SolverUiState,
    defaultLanguage: AppLanguage,
    strings: AppStrings,
    examStrings: ExamStrings,
    onCapturedBitmap: (Bitmap, InputSource) -> Unit,
    onApplyAdjustedBitmap: (Bitmap) -> Unit,
    onOpenCropAdjust: () -> Unit,
    onCancelCropAdjust: () -> Unit,
    onClearPending: () -> Unit,
    onClearExamMode: () -> Unit,
    onPickFromGallery: () -> Unit,
    onOpenTypeScreen: () -> Unit,
    onSolvePending: (hint: String, language: AppLanguage) -> Unit,
    deepReasoning: Boolean = false,
    onToggleDeepReasoning: (Boolean) -> Unit = {},
    onToggleVerifyWithSearch: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var fullPageFrame by remember { mutableStateOf(false) }
    val activeExamLabel = solverState.pendingExamLabel?.takeIf { it.isNotBlank() }

    val originalForCrop = solverState.originalPendingBitmap ?: solverState.pendingBitmap
    if (solverState.isAdjustingCrop && originalForCrop != null) {
        ImageCropAdjustStage(
            originalBitmap = originalForCrop,
            strings = strings,
            defaultFullFrame = fullPageFrame || solverState.pendingSource == InputSource.GALLERY,
            onCancel = onCancelCropAdjust,
            onApply = onApplyAdjustedBitmap,
            modifier = modifier
        )
        return
    }

    val pendingBitmap = solverState.pendingBitmap
    if (pendingBitmap != null) {
        ImagePreviewSolveStage(
            bitmap = pendingBitmap,
            isSolving = solverState.isSolving,
            solveStage = solverState.solveStage,
            errorMessage = solverState.solveError,
            defaultLanguage = defaultLanguage,
            strings = strings,
            examStrings = examStrings,
            activeExamLabel = activeExamLabel,
            onClearExamMode = onClearExamMode,
            onAdjustCrop = onOpenCropAdjust,
            onRetake = onClearPending,
            onSolve = onSolvePending,
            deepReasoning = deepReasoning,
            onToggleDeepReasoning = onToggleDeepReasoning,
            verifyWithSearch = solverState.verifyWithSearch,
            onToggleVerifyWithSearch = onToggleVerifyWithSearch,
            modifier = modifier
        )
        return
    }

    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    if (!hasCameraPermission) {
        CameraPermissionGate(
            strings = strings,
            examStrings = examStrings,
            activeExamLabel = activeExamLabel,
            onClearExamMode = onClearExamMode,
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onPickFromGallery = onPickFromGallery,
            onOpenTypeScreen = onOpenTypeScreen,
            modifier = modifier
        )
    } else {
        LiveCameraScanner(
            strings = strings,
            examStrings = examStrings,
            activeExamLabel = activeExamLabel,
            fullPageFrame = fullPageFrame,
            onToggleFullPageFrame = { fullPageFrame = it },
            onClearExamMode = onClearExamMode,
            onCaptured = { bmp -> onCapturedBitmap(bmp, InputSource.CAMERA) },
            onPickFromGallery = onPickFromGallery,
            onOpenTypeScreen = onOpenTypeScreen,
            modifier = modifier
        )
    }
}

@Composable
private fun CameraPermissionGate(
    strings: AppStrings,
    examStrings: ExamStrings,
    activeExamLabel: String?,
    onClearExamMode: () -> Unit,
    onRequestPermission: () -> Unit,
    onPickFromGallery: () -> Unit,
    onOpenTypeScreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (activeExamLabel != null) {
                    ActiveExamModePill(
                        label = "${examStrings.activeExamModeBanner}: $activeExamLabel",
                        onClear = onClearExamMode
                    )
                    Spacer(Modifier.height(14.dp))
                }
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.CameraAlt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = strings.cameraPermissionTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = strings.cameraPermissionBody,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(22.dp))
                Button(
                    onClick = onRequestPermission,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("grant_camera_button")
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(strings.grantCameraPermission)
                }
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = onPickFromGallery,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("camera_gate_gallery_button")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(strings.useGalleryInstead)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenTypeScreen,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("camera_gate_type_button")
                ) {
                    Icon(Icons.Filled.Keyboard, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(strings.typeQuestion)
                }
            }
        }
    }
}

@Composable
private fun LiveCameraScanner(
    strings: AppStrings,
    examStrings: ExamStrings,
    activeExamLabel: String?,
    fullPageFrame: Boolean,
    onToggleFullPageFrame: (Boolean) -> Unit,
    onClearExamMode: () -> Unit,
    onCaptured: (Bitmap) -> Unit,
    onPickFromGallery: () -> Unit,
    onOpenTypeScreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

    var flashEnabled by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
    }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        cameraProviderFuture.addListener({
            try {
                provider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                provider?.unbindAll()
                val camera = provider?.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture
                )
                boundCamera = camera
                cameraError = null
            } catch (e: Exception) {
                Log.e(TAG, "Camera initialization failed", e)
                cameraError = e.localizedMessage ?: "Camera unavailable on this device. Use Gallery or Type."
            }
        }, mainExecutor)

        onDispose {
            try {
                provider?.unbindAll()
            } catch (_: Exception) {
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (cameraError == null) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Scanning reticle overlay (switches between focused question box & full-page frame)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val frameW = if (fullPageFrame) size.width * 0.92f else size.width * 0.86f
            val frameH = if (fullPageFrame) {
                (size.height * 0.62f).coerceAtLeast(240.dp.toPx())
            } else {
                (size.height * 0.34f).coerceAtLeast(180.dp.toPx())
            }
            val left = (size.width - frameW) / 2f
            val top = if (fullPageFrame) {
                (size.height - frameH) / 2.4f
            } else {
                (size.height - frameH) / 2.2f
            }
            val corner = 24.dp.toPx()

            drawRoundRect(
                color = Color.White.copy(alpha = 0.28f),
                topLeft = Offset(left, top),
                size = Size(frameW, frameH),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = 2.dp.toPx())
            )

            // Corner accent brackets
            val len = 28.dp.toPx()
            val stroke = 4.5.dp.toPx()
            val accent = Color(0xFF5EEAD4)
            // Top-left
            drawLine(accent, Offset(left, top + len), Offset(left, top), stroke, StrokeCap.Round)
            drawLine(accent, Offset(left, top), Offset(left + len, top), stroke, StrokeCap.Round)
            // Top-right
            drawLine(accent, Offset(left + frameW - len, top), Offset(left + frameW, top), stroke, StrokeCap.Round)
            drawLine(accent, Offset(left + frameW, top), Offset(left + frameW, top + len), stroke, StrokeCap.Round)
            // Bottom-left
            drawLine(accent, Offset(left, top + frameH - len), Offset(left, top + frameH), stroke, StrokeCap.Round)
            drawLine(accent, Offset(left, top + frameH), Offset(left + len, top + frameH), stroke, StrokeCap.Round)
            // Bottom-right
            drawLine(accent, Offset(left + frameW - len, top + frameH), Offset(left + frameW, top + frameH), stroke, StrokeCap.Round)
            drawLine(accent, Offset(left + frameW, top + frameH - len), Offset(left + frameW, top + frameH), stroke, StrokeCap.Round)
        }

        // Top overlay bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = strings.scanTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }

                if (boundCamera?.cameraInfo?.hasFlashUnit() == true) {
                    FilledTonalIconButton(
                        onClick = {
                            flashEnabled = !flashEnabled
                            boundCamera?.cameraControl?.enableTorch(flashEnabled)
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.55f),
                            contentColor = if (flashEnabled) Color(0xFFFCD34D) else Color.White
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("camera_flash_toggle")
                    ) {
                        Icon(
                            imageVector = if (flashEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                            contentDescription = if (flashEnabled) "Turn flash off" else "Turn flash on"
                        )
                    }
                }
            }

            if (activeExamLabel != null) {
                ActiveExamModePill(
                    label = "${examStrings.activeExamModeBanner}: $activeExamLabel",
                    onClear = onClearExamMode,
                    darkOverlay = true
                )
            }
        }

        // Bottom controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.62f))
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (cameraError != null) {
                Text(
                    text = cameraError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFCA5A5),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            } else {
                Text(
                    text = strings.cameraGuideTip,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.9f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
            }

            // Quick frame mode selector (Question box vs Full Page)
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.White.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                modifier = Modifier.padding(bottom = 14.dp)
            ) {
                Row(
                    modifier = Modifier.padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val modes = listOf(
                        Triple(false, strings.frameSingle, Icons.Filled.Crop),
                        Triple(true, strings.frameFull, Icons.Filled.CropFree)
                    )
                    modes.forEach { (isFull, label, icon) ->
                        val selected = fullPageFrame == isFull
                        Surface(
                            onClick = { onToggleFullPageFrame(isFull) },
                            shape = RoundedCornerShape(50),
                            color = if (selected) Color(0xFF5EEAD4) else Color.Transparent,
                            modifier = Modifier.testTag(if (isFull) "camera_frame_full" else "camera_frame_single")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (selected) Color(0xFF0B1020) else Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) Color(0xFF0B1020) else Color.White
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery button
                FilledTonalIconButton(
                    onClick = onPickFromGallery,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.White.copy(alpha = 0.18f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .size(54.dp)
                        .testTag("camera_gallery_button")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = strings.galleryUpload)
                }

                // Shutter button
                Surface(
                    onClick = {
                        if (isCapturing || cameraError != null) return@Surface
                        isCapturing = true
                        imageCapture.takePicture(
                            mainExecutor,
                            object : ImageCapture.OnImageCapturedCallback() {
                                override fun onCaptureSuccess(image: ImageProxy) {
                                    try {
                                        val rotation = image.imageInfo.rotationDegrees
                                        val raw = image.toBitmap()
                                        val normalized = BitmapUtils.normalizeBitmap(raw, rotation)
                                        onCaptured(normalized)
                                    } catch (e: Exception) {
                                        Log.e(TAG, "Failed to process captured image", e)
                                        cameraError = e.localizedMessage ?: "Failed to process photo."
                                    } finally {
                                        image.close()
                                        isCapturing = false
                                    }
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    Log.e(TAG, "Image capture failed", exception)
                                    cameraError = exception.localizedMessage ?: "Capture failed."
                                    isCapturing = false
                                }
                            }
                        )
                    },
                    shape = CircleShape,
                    color = Color.White,
                    border = BorderStroke(4.dp, Color(0xFF5EEAD4)),
                    modifier = Modifier
                        .size(76.dp)
                        .testTag("camera_shutter_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = "Capture homework question",
                            tint = Color(0xFF1D4ED8),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Type question shortcut
                FilledTonalIconButton(
                    onClick = onOpenTypeScreen,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.White.copy(alpha = 0.18f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .size(54.dp)
                        .testTag("camera_type_button")
                ) {
                    Icon(Icons.Filled.Keyboard, contentDescription = strings.typeQuestion)
                }
            }
        }
    }
}

@Composable
private fun ImagePreviewSolveStage(
    bitmap: Bitmap,
    isSolving: Boolean,
    solveStage: String,
    errorMessage: String?,
    defaultLanguage: AppLanguage,
    strings: AppStrings,
    examStrings: ExamStrings,
    activeExamLabel: String?,
    onClearExamMode: () -> Unit,
    onAdjustCrop: () -> Unit,
    onRetake: () -> Unit,
    onSolve: (hint: String, language: AppLanguage) -> Unit,
    deepReasoning: Boolean,
    onToggleDeepReasoning: (Boolean) -> Unit,
    verifyWithSearch: Boolean,
    onToggleVerifyWithSearch: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var hint by remember { mutableStateOf("") }
    var targetLanguage by remember(defaultLanguage) { mutableStateOf(defaultLanguage) }
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.previewTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                if (!isSolving) {
                    FilledTonalButton(
                        onClick = onAdjustCrop,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("preview_adjust_crop_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Crop,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(strings.adjustCropButton, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (activeExamLabel != null) {
                ActiveExamModePill(
                    label = "${examStrings.activeExamModeBanner}: $activeExamLabel",
                    onClear = if (isSolving) null else onClearExamMode
                )
            }

            Surface(
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = "Captured homework question preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                )
            }

            if (isSolving) {
                val stageSubtitle = when (solveStage) {
                    "READING_IMAGE" -> examStrings.stageReadingImage
                    "VERIFYING_STEPS" -> examStrings.stageDerivingVerify
                    "VERIFYING_MATH" -> strings.stageVerifyingMath
                    "SEARCHING_WEB" -> strings.stageSearchingWeb
                    "SWITCHING_BACKUP" -> examStrings.stageSwitchingBackup
                    else -> if (activeExamLabel != null) examStrings.solvingDeepSubtitle else strings.solvingSubtitle
                }
                ThinkingAnimationCard(
                    title = if (activeExamLabel != null) examStrings.solvingDeepTitle else strings.solvingTitle,
                    subtitle = stageSubtitle
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.outputLanguageLabel,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    LanguageTogglePill(
                        selected = targetLanguage,
                        onSelect = { targetLanguage = it },
                        compact = false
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
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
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

                WebSearchToggleRow(
                    enabled = verifyWithSearch,
                    onToggle = onToggleVerifyWithSearch,
                    strings = strings,
                    title = strings.verifyWithSearchLabel,
                    onSubtitle = strings.verifyWithSearchOnSubtitle,
                    offSubtitle = strings.verifyWithSearchOffSubtitle,
                    testTag = "scan_verify_search_toggle"
                )

                OutlinedTextField(
                    value = hint,
                    onValueChange = { if (it.length <= 200) hint = it },
                    label = { Text(strings.optionalHintLabel) },
                    placeholder = { Text(strings.optionalHintPlaceholder) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("preview_hint_input")
                )

                if (errorMessage != null) {
                    ErrorBannerCard(
                        message = errorMessage,
                        retryLabel = strings.retry,
                        onRetry = { onSolve(hint, targetLanguage) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onRetake,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("preview_retake_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.retakePhoto)
                    }

                    Button(
                        onClick = { onSolve(hint, targetLanguage) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(52.dp)
                            .testTag("preview_solve_button")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.solveNow, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ActiveExamModePill(
    label: String,
    onClear: (() -> Unit)?,
    darkOverlay: Boolean = false
) {
    val bg = if (darkOverlay) Color.Black.copy(alpha = 0.68f) else MaterialTheme.colorScheme.secondaryContainer
    val fg = if (darkOverlay) Color(0xFF5EEAD4) else MaterialTheme.colorScheme.onSecondaryContainer
    val border = if (darkOverlay) Color(0xFF5EEAD4).copy(alpha = 0.7f) else MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)

    Surface(
        shape = RoundedCornerShape(50),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = Modifier.testTag("scan_exam_mode_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Bolt,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (darkOverlay) Color.White else fg,
                fontWeight = FontWeight.Bold
            )
            if (onClear != null) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Exit exam mode",
                    tint = if (darkOverlay) Color.White.copy(alpha = 0.85f) else fg,
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .clickable { onClear() }
                        .testTag("scan_clear_exam_mode")
                )
            }
        }
    }
}
