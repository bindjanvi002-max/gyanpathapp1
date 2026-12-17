package com.example.ui.components

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.localization.AppStrings
import com.example.util.BitmapUtils
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

private const val MIN_CROP_FRACTION = 0.10f

private enum class CropHandle {
    NONE,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    LEFT,
    RIGHT,
    TOP,
    BOTTOM,
    MOVE
}

/**
 * Full-screen interactive crop & rotate editor showing the entire captured photo
 * with draggable corner/edge handles, drag-to-move box, 90° rotate, and 1-tap Full Photo mode.
 */
@Composable
fun ImageCropAdjustStage(
    originalBitmap: Bitmap,
    strings: AppStrings,
    defaultFullFrame: Boolean = false,
    onCancel: () -> Unit,
    onApply: (Bitmap) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onCancel() }

    var rotationDegrees by remember(originalBitmap) { mutableIntStateOf(0) }
    val workingBitmap = remember(originalBitmap, rotationDegrees) {
        if (rotationDegrees == 0) originalBitmap
        else BitmapUtils.rotateBitmap(originalBitmap, rotationDegrees)
    }
    val imageBitmap = remember(workingBitmap) { workingBitmap.asImageBitmap() }

    val initialLeft = if (defaultFullFrame) 0f else 0.06f
    val initialTop = if (defaultFullFrame) 0f else 0.20f
    val initialRight = if (defaultFullFrame) 1f else 0.94f
    val initialBottom = if (defaultFullFrame) 1f else 0.80f

    var cropLeft by remember(originalBitmap) { mutableFloatStateOf(initialLeft) }
    var cropTop by remember(originalBitmap) { mutableFloatStateOf(initialTop) }
    var cropRight by remember(originalBitmap) { mutableFloatStateOf(initialRight) }
    var cropBottom by remember(originalBitmap) { mutableFloatStateOf(initialBottom) }

    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val edgePaddingPx = with(density) { 20.dp.toPx() }
    val handleHitRadiusPx = with(density) { 36.dp.toPx() }
    val edgeHitSlopPx = with(density) { 26.dp.toPx() }

    fun computeImageRect(size: IntSize, bmpW: Int, bmpH: Int): Rect {
        if (size.width <= 0 || size.height <= 0 || bmpW <= 0 || bmpH <= 0) return Rect.Zero
        val availW = (size.width - edgePaddingPx * 2f).coerceAtLeast(1f)
        val availH = (size.height - edgePaddingPx * 2f).coerceAtLeast(1f)
        val scale = min(availW / bmpW.toFloat(), availH / bmpH.toFloat())
        val drawW = bmpW * scale
        val drawH = bmpH * scale
        val left = (size.width - drawW) / 2f
        val top = (size.height - drawH) / 2f
        return Rect(left, top, left + drawW, top + drawH)
    }

    val isFullPhotoSelected = cropLeft <= 0.005f && cropTop <= 0.005f &&
        cropRight >= 0.995f && cropBottom >= 0.995f

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B1020))
    ) {
        // Top toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onCancel,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("crop_cancel_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = strings.cancel,
                    tint = Color.White
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = strings.cropAdjustTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = strings.cropAdjustTip,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center
                )
            }

            TextButton(
                onClick = {
                    rotationDegrees = 0
                    cropLeft = initialLeft
                    cropTop = initialTop
                    cropRight = initialRight
                    cropBottom = initialBottom
                },
                modifier = Modifier.testTag("crop_reset_button")
            ) {
                Text(
                    text = strings.cropReset,
                    color = Color(0xFF5EEAD4),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Interactive crop canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .onSizeChanged { containerSize = it }
                .pointerInput(workingBitmap, containerSize) {
                    var activeHandle = CropHandle.NONE
                    detectDragGestures(
                        onDragStart = { start ->
                            val imgRect = computeImageRect(
                                containerSize,
                                workingBitmap.width,
                                workingBitmap.height
                            )
                            if (imgRect.isEmpty) {
                                activeHandle = CropHandle.NONE
                                return@detectDragGestures
                            }
                            val l = imgRect.left + cropLeft * imgRect.width
                            val t = imgRect.top + cropTop * imgRect.height
                            val r = imgRect.left + cropRight * imgRect.width
                            val b = imgRect.top + cropBottom * imgRect.height

                            val dTL = hypot(start.x - l, start.y - t)
                            val dTR = hypot(start.x - r, start.y - t)
                            val dBL = hypot(start.x - l, start.y - b)
                            val dBR = hypot(start.x - r, start.y - b)
                            val minCorner = minOf(dTL, dTR, dBL, dBR)

                            activeHandle = when {
                                minCorner <= handleHitRadiusPx -> when (minCorner) {
                                    dTL -> CropHandle.TOP_LEFT
                                    dTR -> CropHandle.TOP_RIGHT
                                    dBL -> CropHandle.BOTTOM_LEFT
                                    else -> CropHandle.BOTTOM_RIGHT
                                }
                                abs(start.x - l) <= edgeHitSlopPx && start.y in (t - edgeHitSlopPx)..(b + edgeHitSlopPx) ->
                                    CropHandle.LEFT
                                abs(start.x - r) <= edgeHitSlopPx && start.y in (t - edgeHitSlopPx)..(b + edgeHitSlopPx) ->
                                    CropHandle.RIGHT
                                abs(start.y - t) <= edgeHitSlopPx && start.x in (l - edgeHitSlopPx)..(r + edgeHitSlopPx) ->
                                    CropHandle.TOP
                                abs(start.y - b) <= edgeHitSlopPx && start.x in (l - edgeHitSlopPx)..(r + edgeHitSlopPx) ->
                                    CropHandle.BOTTOM
                                start.x in l..r && start.y in t..b ->
                                    CropHandle.MOVE
                                else -> CropHandle.NONE
                            }
                        },
                        onDragEnd = { activeHandle = CropHandle.NONE },
                        onDragCancel = { activeHandle = CropHandle.NONE },
                        onDrag = { change, dragAmount ->
                            if (activeHandle == CropHandle.NONE) return@detectDragGestures
                            change.consume()
                            val imgRect = computeImageRect(
                                containerSize,
                                workingBitmap.width,
                                workingBitmap.height
                            )
                            if (imgRect.width <= 0f || imgRect.height <= 0f) return@detectDragGestures

                            val dx = dragAmount.x / imgRect.width
                            val dy = dragAmount.y / imgRect.height

                            when (activeHandle) {
                                CropHandle.TOP_LEFT -> {
                                    cropLeft = (cropLeft + dx).coerceIn(0f, cropRight - MIN_CROP_FRACTION)
                                    cropTop = (cropTop + dy).coerceIn(0f, cropBottom - MIN_CROP_FRACTION)
                                }
                                CropHandle.TOP_RIGHT -> {
                                    cropRight = (cropRight + dx).coerceIn(cropLeft + MIN_CROP_FRACTION, 1f)
                                    cropTop = (cropTop + dy).coerceIn(0f, cropBottom - MIN_CROP_FRACTION)
                                }
                                CropHandle.BOTTOM_LEFT -> {
                                    cropLeft = (cropLeft + dx).coerceIn(0f, cropRight - MIN_CROP_FRACTION)
                                    cropBottom = (cropBottom + dy).coerceIn(cropTop + MIN_CROP_FRACTION, 1f)
                                }
                                CropHandle.BOTTOM_RIGHT -> {
                                    cropRight = (cropRight + dx).coerceIn(cropLeft + MIN_CROP_FRACTION, 1f)
                                    cropBottom = (cropBottom + dy).coerceIn(cropTop + MIN_CROP_FRACTION, 1f)
                                }
                                CropHandle.LEFT -> {
                                    cropLeft = (cropLeft + dx).coerceIn(0f, cropRight - MIN_CROP_FRACTION)
                                }
                                CropHandle.RIGHT -> {
                                    cropRight = (cropRight + dx).coerceIn(cropLeft + MIN_CROP_FRACTION, 1f)
                                }
                                CropHandle.TOP -> {
                                    cropTop = (cropTop + dy).coerceIn(0f, cropBottom - MIN_CROP_FRACTION)
                                }
                                CropHandle.BOTTOM -> {
                                    cropBottom = (cropBottom + dy).coerceIn(cropTop + MIN_CROP_FRACTION, 1f)
                                }
                                CropHandle.MOVE -> {
                                    val w = cropRight - cropLeft
                                    val h = cropBottom - cropTop
                                    val newL = (cropLeft + dx).coerceIn(0f, 1f - w)
                                    val newT = (cropTop + dy).coerceIn(0f, 1f - h)
                                    cropLeft = newL
                                    cropRight = newL + w
                                    cropTop = newT
                                    cropBottom = newT + h
                                }
                                CropHandle.NONE -> Unit
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = imageBitmap,
                contentDescription = "Full captured photo for cropping",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                val imgRect = computeImageRect(
                    IntSize(size.width.toInt(), size.height.toInt()),
                    workingBitmap.width,
                    workingBitmap.height
                )
                if (imgRect.isEmpty) return@Canvas

                val l = imgRect.left + cropLeft * imgRect.width
                val t = imgRect.top + cropTop * imgRect.height
                val r = imgRect.left + cropRight * imgRect.width
                val b = imgRect.top + cropBottom * imgRect.height
                val w = (r - l).coerceAtLeast(1f)
                val h = (b - t).coerceAtLeast(1f)

                val scrim = Color.Black.copy(alpha = 0.62f)
                // Top scrim
                drawRect(scrim, Offset(0f, 0f), Size(size.width, t.coerceAtLeast(0f)))
                // Bottom scrim
                drawRect(scrim, Offset(0f, b), Size(size.width, (size.height - b).coerceAtLeast(0f)))
                // Left scrim
                drawRect(scrim, Offset(0f, t), Size(l.coerceAtLeast(0f), h))
                // Right scrim
                drawRect(scrim, Offset(r, t), Size((size.width - r).coerceAtLeast(0f), h))

                // Rule-of-thirds grid inside crop area
                val gridColor = Color.White.copy(alpha = 0.30f)
                val gridStroke = 1.dp.toPx()
                drawLine(gridColor, Offset(l + w / 3f, t), Offset(l + w / 3f, b), gridStroke)
                drawLine(gridColor, Offset(l + 2f * w / 3f, t), Offset(l + 2f * w / 3f, b), gridStroke)
                drawLine(gridColor, Offset(l, t + h / 3f), Offset(r, t + h / 3f), gridStroke)
                drawLine(gridColor, Offset(l, t + 2f * h / 3f), Offset(r, t + 2f * h / 3f), gridStroke)

                // Crisp border around crop area
                drawRect(
                    color = Color.White.copy(alpha = 0.9f),
                    topLeft = Offset(l, t),
                    size = Size(w, h),
                    style = Stroke(width = 1.5.dp.toPx())
                )

                // Bright teal L-shaped corner handles
                val accent = Color(0xFF5EEAD4)
                val cornerLen = min(24.dp.toPx(), min(w, h) * 0.32f)
                val cornerStroke = 4.5.dp.toPx()

                // Top-left
                drawLine(accent, Offset(l, t + cornerLen), Offset(l, t), cornerStroke, StrokeCap.Round)
                drawLine(accent, Offset(l, t), Offset(l + cornerLen, t), cornerStroke, StrokeCap.Round)
                // Top-right
                drawLine(accent, Offset(r - cornerLen, t), Offset(r, t), cornerStroke, StrokeCap.Round)
                drawLine(accent, Offset(r, t), Offset(r, t + cornerLen), cornerStroke, StrokeCap.Round)
                // Bottom-left
                drawLine(accent, Offset(l, b - cornerLen), Offset(l, b), cornerStroke, StrokeCap.Round)
                drawLine(accent, Offset(l, b), Offset(l + cornerLen, b), cornerStroke, StrokeCap.Round)
                // Bottom-right
                drawLine(accent, Offset(r - cornerLen, b), Offset(r, b), cornerStroke, StrokeCap.Round)
                drawLine(accent, Offset(r, b - cornerLen), Offset(r, b), cornerStroke, StrokeCap.Round)

                // Mid-edge drag bar indicators
                val edgeBar = min(22.dp.toPx(), min(w, h) * 0.25f)
                val edgeStroke = 3.5.dp.toPx()
                val cx = (l + r) / 2f
                val cy = (t + b) / 2f
                drawLine(Color.White, Offset(cx - edgeBar / 2f, t), Offset(cx + edgeBar / 2f, t), edgeStroke, StrokeCap.Round)
                drawLine(Color.White, Offset(cx - edgeBar / 2f, b), Offset(cx + edgeBar / 2f, b), edgeStroke, StrokeCap.Round)
                drawLine(Color.White, Offset(l, cy - edgeBar / 2f), Offset(l, cy + edgeBar / 2f), edgeStroke, StrokeCap.Round)
                drawLine(Color.White, Offset(r, cy - edgeBar / 2f), Offset(r, cy + edgeBar / 2f), edgeStroke, StrokeCap.Round)
            }
        }

        // Bottom controls bar
        Surface(
            color = Color(0xFF111827),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Quick adjustment actions: Rotate 90° & Full Photo
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            rotationDegrees = (rotationDegrees + 90) % 360
                            // Reset crop box cleanly to fit rotated dimensions
                            cropLeft = 0f
                            cropTop = 0f
                            cropRight = 1f
                            cropBottom = 1f
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("crop_rotate_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.RotateRight,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(strings.cropRotate, fontWeight = FontWeight.Medium)
                    }

                    OutlinedButton(
                        onClick = {
                            cropLeft = 0f
                            cropTop = 0f
                            cropRight = 1f
                            cropBottom = 1f
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isFullPhotoSelected) Color(0xFF5EEAD4) else Color.White.copy(alpha = 0.28f)
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (isFullPhotoSelected) Color(0xFF5EEAD4) else Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("crop_full_photo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CropFree,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(strings.cropFullPhoto, fontWeight = FontWeight.Medium)
                    }
                }

                // Primary row: Retake / Cancel & Apply Crop
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("crop_retake_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.retakePhoto)
                    }

                    Button(
                        onClick = {
                            val result = BitmapUtils.cropBitmapNormalized(
                                bitmap = workingBitmap,
                                left = cropLeft,
                                top = cropTop,
                                right = cropRight,
                                bottom = cropBottom
                            )
                            onApply(result)
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF0D9488),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(52.dp)
                            .testTag("crop_apply_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isFullPhotoSelected) strings.cropFullPhoto else strings.cropApply,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
