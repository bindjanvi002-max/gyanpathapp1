package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import kotlin.math.max
import kotlin.math.roundToInt

private const val MAX_IMAGE_DIMENSION = 1920
private const val MAX_OCR_PAYLOAD_BYTES = 12 * 1024 * 1024

object BitmapUtils {

    fun decodeDownscaledBitmap(context: Context, uri: Uri): Bitmap? {
        return try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOptions)
            }
            val srcW = boundsOptions.outWidth
            val srcH = boundsOptions.outHeight
            if (srcW <= 0 || srcH <= 0) return null

            var sampleSize = 1
            while (max(srcW / sampleSize, srcH / sampleSize) > MAX_IMAGE_DIMENSION * 2) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOptions)
            } ?: return null

            val rotationDegrees = readExifRotation(context, uri)
            val rotated = rotateIfNeeded(rawBitmap, rotationDegrees)
            scaleDownIfNeeded(rotated, MAX_IMAGE_DIMENSION)
        } catch (_: Exception) {
            null
        }
    }

    fun normalizeBitmap(bitmap: Bitmap, rotationDegrees: Int = 0): Bitmap {
        val rotated = rotateIfNeeded(bitmap, rotationDegrees)
        return scaleDownIfNeeded(rotated, MAX_IMAGE_DIMENSION)
    }

    /**
     * Returns a newly rotated copy of [bitmap] without recycling the source bitmap,
     * keeping the original full capture safe for Compose rendering and re-cropping.
     */
    fun rotateBitmap(bitmap: Bitmap, degrees: Int): Bitmap {
        val normalized = ((degrees % 360) + 360) % 360
        if (normalized == 0) return bitmap
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /**
     * Crops [bitmap] using normalized coordinates in [0f, 1f] without recycling [bitmap].
     */
    fun cropBitmapNormalized(
        bitmap: Bitmap,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): Bitmap {
        val srcW = bitmap.width
        val srcH = bitmap.height
        if (srcW <= 1 || srcH <= 1) return bitmap

        val clampedLeft = left.coerceIn(0f, 0.98f)
        val clampedTop = top.coerceIn(0f, 0.98f)
        val clampedRight = right.coerceIn((clampedLeft + 0.02f).coerceAtMost(1f), 1f)
        val clampedBottom = bottom.coerceIn((clampedTop + 0.02f).coerceAtMost(1f), 1f)

        val x = (clampedLeft * srcW).roundToInt().coerceIn(0, srcW - 1)
        val y = (clampedTop * srcH).roundToInt().coerceIn(0, srcH - 1)
        val maxW = srcW - x
        val maxH = srcH - y
        val w = ((clampedRight - clampedLeft) * srcW).roundToInt().coerceIn(1, maxW)
        val h = ((clampedBottom - clampedTop) * srcH).roundToInt().coerceIn(1, maxH)

        if (x == 0 && y == 0 && w == srcW && h == srcH) return bitmap
        return Bitmap.createBitmap(bitmap, x, y, w, h)
    }

    fun compressBitmapToJpeg(bitmap: Bitmap, maxDimension: Int = 1400, quality: Int = 78): ByteArray {
        val maxSide = max(bitmap.width, bitmap.height)
        val target = if (maxSide > maxDimension) {
            val ratio = maxDimension.toFloat() / maxSide.toFloat()
            val newW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
            val newH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, newW, newH, true)
        } else {
            bitmap
        }
        val baos = java.io.ByteArrayOutputStream()
        target.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(40, 95), baos)
        if (target !== bitmap) {
            target.recycle()
        }
        return baos.toByteArray()
    }

    /**
     * Prepares camera and gallery question photos for high-clarity math/science OCR:
     * keeps up to [maxDimension]px detail, applies gentle luminance contrast boost so fine
     * subscripts, integral limits, and chemical bonds stand out cleanly, and guarantees
     * the inline JPEG payload remains safely under the 20 MB Firebase AI limit.
     */
    fun prepareForOcrJpeg(
        bitmap: Bitmap,
        maxDimension: Int = 1920,
        quality: Int = 88,
        enhanceContrast: Boolean = true
    ): ByteArray {
        val maxSide = max(bitmap.width, bitmap.height)
        val scaled = if (maxSide > maxDimension) {
            val ratio = maxDimension.toFloat() / maxSide.toFloat()
            val newW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
            val newH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, newW, newH, true)
        } else {
            bitmap
        }

        val ocrReady = if (enhanceContrast) {
            applySubtleContrastBoost(scaled)
        } else {
            scaled
        }

        return try {
            var q = quality.coerceIn(50, 95)
            var bytes = compressToByteArray(ocrReady, q)
            while (bytes.size > MAX_OCR_PAYLOAD_BYTES && q > 65) {
                q -= 10
                bytes = compressToByteArray(ocrReady, q)
            }
            bytes
        } finally {
            if (ocrReady !== scaled && ocrReady !== bitmap) {
                ocrReady.recycle()
            }
            if (scaled !== bitmap) {
                scaled.recycle()
            }
        }
    }

    private fun compressToByteArray(bitmap: Bitmap, quality: Int): ByteArray {
        val baos = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        return baos.toByteArray()
    }

    private fun applySubtleContrastBoost(source: Bitmap): Bitmap {
        return try {
            val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val contrast = 1.14f
            val translate = (-0.5f * contrast + 0.5f) * 255f
            val matrix = ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, translate,
                    0f, contrast, 0f, 0f, translate,
                    0f, 0f, contrast, 0f, translate,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(matrix)
            }
            canvas.drawBitmap(source, 0f, 0f, paint)
            out
        } catch (_: OutOfMemoryError) {
            source
        }
    }

    private fun readExifRotation(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val exif = ExifInterface(input)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (_: Exception) {
            0
        }
    }

    private fun rotateIfNeeded(bitmap: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val newW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val newH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, newW, newH, true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }
}
