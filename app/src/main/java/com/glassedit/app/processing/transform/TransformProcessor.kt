package com.glassedit.app.processing.transform

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.glassedit.domain.model.PassportPreset
import com.glassedit.util.GeometryMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.roundToInt

object TransformProcessor {

    suspend fun rotate(bitmap: Bitmap, degrees: Float): Bitmap = withContext(Dispatchers.Default) {
        if (degrees % 360f == 0f) return@withContext bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    suspend fun fitToRatio(
        bitmap: Bitmap,
        targetWidth: Int,
        targetHeight: Int,
        rotationDegrees: Float = 0f,
        zoom: Float = 1f,
        panXNorm: Float = 0f,
        panYNorm: Float = 0f,
        backgroundColor: Int = android.graphics.Color.WHITE,
    ): Bitmap = withContext(Dispatchers.Default) {
        val src = if (rotationDegrees % 360f != 0f) rotate(bitmap, rotationDegrees) else bitmap
        val output = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(backgroundColor)

        val placement = GeometryMath.computeFitTransform(
            srcWidth = src.width.toFloat(),
            srcHeight = src.height.toFloat(),
            targetWidth = targetWidth.toFloat(),
            targetHeight = targetHeight.toFloat(),
        )
        val drawnW = placement.drawnWidth * zoom
        val drawnH = placement.drawnHeight * zoom
        val left = (targetWidth - drawnW) * 0.5f + panXNorm * targetWidth
        val top = (targetHeight - drawnH) * 0.5f + panYNorm * targetHeight
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(src, Rect(0, 0, src.width, src.height), RectF(left, top, left + drawnW, top + drawnH), paint)
        if (src !== bitmap && !src.isRecycled) src.recycle()
        output
    }

    suspend fun cropWithTransform(
        bitmap: Bitmap,
        targetWidth: Int,
        targetHeight: Int,
        zoom: Float = 1f,
        panXNorm: Float = 0f,
        panYNorm: Float = 0f,
        backgroundColor: Int = android.graphics.Color.BLACK,
    ): Bitmap = withContext(Dispatchers.Default) {
        val output = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(backgroundColor)
        val baseScale = maxOf(targetWidth.toFloat() / bitmap.width, targetHeight.toFloat() / bitmap.height)
        val drawW = bitmap.width * baseScale * zoom
        val drawH = bitmap.height * baseScale * zoom
        val left = (targetWidth - drawW) * 0.5f + panXNorm * targetWidth
        val top = (targetHeight - drawH) * 0.5f + panYNorm * targetHeight
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bitmap, Rect(0, 0, bitmap.width, bitmap.height), RectF(left, top, left + drawW, top + drawH), paint)
        output
    }

    suspend fun cropToExact(
        bitmap: Bitmap,
        targetWidth: Int,
        targetHeight: Int,
        centerXNorm: Float = 0.5f,
        centerYNorm: Float = 0.5f,
    ): Bitmap = withContext(Dispatchers.Default) {
        val targetRatio = targetWidth.toFloat() / targetHeight.toFloat()
        val srcRatio = bitmap.width.toFloat() / bitmap.height.toFloat()
        val cropW: Int
        val cropH: Int
        if (srcRatio > targetRatio) {
            cropH = bitmap.height
            cropW = (cropH * targetRatio).roundToInt().coerceAtMost(bitmap.width)
        } else {
            cropW = bitmap.width
            cropH = (cropW / targetRatio).roundToInt().coerceAtMost(bitmap.height)
        }
        val left = ((bitmap.width - cropW) * centerXNorm).roundToInt().coerceIn(0, bitmap.width - cropW)
        val top = ((bitmap.height - cropH) * centerYNorm).roundToInt().coerceIn(0, bitmap.height - cropH)
        val cropped = Bitmap.createBitmap(bitmap, left, top, cropW, cropH)
        val scaled = Bitmap.createScaledBitmap(cropped, targetWidth, targetHeight, true)
        if (cropped !== scaled && cropped !== bitmap && !cropped.isRecycled) cropped.recycle()
        scaled
    }

    /**
     * 4-corner perspective distort / keystone correction using Matrix.setPolyToPoly.
     * Corners are normalized [0f..1f] in order: TL, TR, BR, BL.
     */
    suspend fun applyPerspectiveDistort(
        bitmap: Bitmap,
        tl: Pair<Float, Float>,
        tr: Pair<Float, Float>,
        br: Pair<Float, Float>,
        bl: Pair<Float, Float>,
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val sx0 = tl.first * w; val sy0 = tl.second * h
        val sx1 = tr.first * w; val sy1 = tr.second * h
        val sx2 = br.first * w; val sy2 = br.second * h
        val sx3 = bl.first * w; val sy3 = bl.second * h

        val topW = hypot(sx1 - sx0, sy1 - sy0)
        val botW = hypot(sx2 - sx3, sy2 - sy3)
        val leftH = hypot(sx3 - sx0, sy3 - sy0)
        val rightH = hypot(sx2 - sx1, sy2 - sy1)

        val outW = maxOf(topW, botW).roundToInt().coerceIn(64, 4096)
        val outH = maxOf(leftH, rightH).roundToInt().coerceIn(64, 4096)

        val srcPts = floatArrayOf(sx0, sy0, sx1, sy1, sx2, sy2, sx3, sy3)
        val dstPts = floatArrayOf(0f, 0f, outW.toFloat(), 0f, outW.toFloat(), outH.toFloat(), 0f, outH.toFloat())
        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)
        if (!ok) return@withContext bitmap

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bitmap, matrix, paint)
        output
    }

    /**
     * Free-edge crop using independent normalized bounds [0f..1f].
     */
    suspend fun cropFreeRect(
        bitmap: Bitmap,
        leftNorm: Float,
        topNorm: Float,
        rightNorm: Float,
        bottomNorm: Float,
    ): Bitmap = withContext(Dispatchers.Default) {
        val safeL = leftNorm.coerceIn(0f, 0.98f)
        val safeT = topNorm.coerceIn(0f, 0.98f)
        val l = (safeL * bitmap.width).roundToInt().coerceIn(0, (bitmap.width - 1).coerceAtLeast(0))
        val t = (safeT * bitmap.height).roundToInt().coerceIn(0, (bitmap.height - 1).coerceAtLeast(0))
        val r = (rightNorm.coerceIn(safeL + 0.02f, 1f) * bitmap.width).roundToInt().coerceIn((l + 1).coerceAtMost(bitmap.width), bitmap.width)
        val b = (bottomNorm.coerceIn(safeT + 0.02f, 1f) * bitmap.height).roundToInt().coerceIn((t + 1).coerceAtMost(bitmap.height), bitmap.height)
        Bitmap.createBitmap(bitmap, l, t, r - l, b - t)
    }

    suspend fun passportOutput(
        bitmap: Bitmap,
        preset: PassportPreset,
        fitWithoutCrop: Boolean = false,
        zoom: Float = 1f,
        panXNorm: Float = 0f,
        panYNorm: Float = 0f,
        backgroundColor: Int = android.graphics.Color.WHITE,
    ): Bitmap = if (fitWithoutCrop) {
        fitToRatio(bitmap, preset.widthPx300Dpi, preset.heightPx300Dpi, zoom = zoom, panXNorm = panXNorm, panYNorm = panYNorm, backgroundColor = backgroundColor)
    } else {
        cropWithTransform(bitmap, preset.widthPx300Dpi, preset.heightPx300Dpi, zoom = zoom, panXNorm = panXNorm, panYNorm = panYNorm, backgroundColor = backgroundColor)
    }
}
