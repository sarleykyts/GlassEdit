package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

enum class CutDirection { HORIZONTAL, VERTICAL }
enum class CutMode {
    REMOVE_TOP_OR_LEFT,
    REMOVE_MIDDLE,
    REMOVE_BOTTOM_OR_RIGHT,
    MULTI_CUT, // Cut Top, Middle, AND Bottom in one single pass!
}

object CutAndMerge {

    suspend fun apply(
        source: Bitmap,
        direction: CutDirection,
        mode: CutMode,
        cutPos1: Float,
        cutPos2: Float = 0.7f,
        trimStart: Float = 0.0f,
        trimEnd: Float = 0.0f,
    ): Bitmap = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height
        if (w < 8 || h < 8) return@withContext source

        if (mode == CutMode.MULTI_CUT) {
            val t1 = trimStart.coerceIn(0f, 0.35f)
            val t2 = trimEnd.coerceIn(0f, 0.35f)
            val m1 = cutPos1.coerceIn(t1 + 0.03f, 0.90f - t2)
            val m2 = cutPos2.coerceIn(m1 + 0.02f, 0.96f - t2)

            return@withContext if (direction == CutDirection.HORIZONTAL) {
                val yTop = (h * t1).roundToInt().coerceIn(0, (h - 4).coerceAtLeast(0))
                val yM1 = (h * m1).roundToInt().coerceIn(yTop + 1, (h - 3).coerceAtLeast(yTop + 1))
                val yM2 = (h * m2).roundToInt().coerceIn(yM1 + 1, (h - 2).coerceAtLeast(yM1 + 1))
                val yBot = (h * (1f - t2)).roundToInt().coerceIn(yM2 + 1, h)
                val partA = Bitmap.createBitmap(source, 0, yTop, w, (yM1 - yTop).coerceAtLeast(1))
                val partB = Bitmap.createBitmap(source, 0, yM2, w, (yBot - yM2).coerceAtLeast(1))
                val alignedW = min(partA.width, partB.width)
                val out = Bitmap.createBitmap(alignedW, partA.height + partB.height, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                c.drawBitmap(partA, Rect(0, 0, alignedW, partA.height), Rect(0, 0, alignedW, partA.height), null)
                c.drawBitmap(partB, Rect(0, 0, alignedW, partB.height), Rect(0, partA.height, alignedW, out.height), null)
                if (partA !== source) partA.recycle()
                if (partB !== source) partB.recycle()
                out
            } else {
                val xL = (w * t1).roundToInt().coerceIn(0, (w - 4).coerceAtLeast(0))
                val xM1 = (w * m1).roundToInt().coerceIn(xL + 1, (w - 3).coerceAtLeast(xL + 1))
                val xM2 = (w * m2).roundToInt().coerceIn(xM1 + 1, (w - 2).coerceAtLeast(xM1 + 1))
                val xR = (w * (1f - t2)).roundToInt().coerceIn(xM2 + 1, w)
                val partA = Bitmap.createBitmap(source, xL, 0, (xM1 - xL).coerceAtLeast(1), h)
                val partB = Bitmap.createBitmap(source, xM2, 0, (xR - xM2).coerceAtLeast(1), h)
                val alignedH = min(partA.height, partB.height)
                val out = Bitmap.createBitmap(partA.width + partB.width, alignedH, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                c.drawBitmap(partA, Rect(0, 0, partA.width, alignedH), Rect(0, 0, partA.width, alignedH), null)
                c.drawBitmap(partB, Rect(0, 0, partB.width, alignedH), Rect(partA.width, 0, out.width, alignedH), null)
                if (partA !== source) partA.recycle()
                if (partB !== source) partB.recycle()
                out
            }
        }

        if (w < 3 || h < 3) return@withContext source
        val c1 = cutPos1.coerceIn(0.05f, 0.95f)
        val c2 = cutPos2.coerceIn(c1 + 0.02f, 0.98f)
        when (direction) {
            CutDirection.HORIZONTAL -> {
                val y1 = (h * c1).roundToInt().coerceIn(1, h - 2)
                val y2 = (h * c2).roundToInt().coerceIn(y1 + 1, h - 1)
                when (mode) {
                    CutMode.REMOVE_TOP_OR_LEFT -> Bitmap.createBitmap(source, 0, y1, w, h - y1)
                    CutMode.REMOVE_BOTTOM_OR_RIGHT -> Bitmap.createBitmap(source, 0, 0, w, y1)
                    CutMode.REMOVE_MIDDLE -> {
                        val topPart = Bitmap.createBitmap(source, 0, 0, w, y1)
                        val bottomPart = Bitmap.createBitmap(source, 0, y2, w, (h - y2).coerceAtLeast(1))
                        val alignedW = min(topPart.width, bottomPart.width)
                        val out = Bitmap.createBitmap(alignedW, topPart.height + bottomPart.height, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(out)
                        canvas.drawBitmap(topPart, Rect(0, 0, alignedW, topPart.height), Rect(0, 0, alignedW, topPart.height), null)
                        canvas.drawBitmap(bottomPart, Rect(0, 0, alignedW, bottomPart.height), Rect(0, topPart.height, alignedW, out.height), null)
                        if (topPart !== source && !topPart.isRecycled) topPart.recycle()
                        if (bottomPart !== source && !bottomPart.isRecycled) bottomPart.recycle()
                        out
                    }
                    CutMode.MULTI_CUT -> source
                }
            }
            CutDirection.VERTICAL -> {
                val x1 = (w * c1).roundToInt().coerceIn(1, w - 2)
                val x2 = (w * c2).roundToInt().coerceIn(x1 + 1, w - 1)
                when (mode) {
                    CutMode.REMOVE_TOP_OR_LEFT -> Bitmap.createBitmap(source, x1, 0, w - x1, h)
                    CutMode.REMOVE_BOTTOM_OR_RIGHT -> Bitmap.createBitmap(source, 0, 0, x1, h)
                    CutMode.REMOVE_MIDDLE -> {
                        val leftPart = Bitmap.createBitmap(source, 0, 0, x1, h)
                        val rightPart = Bitmap.createBitmap(source, x2, 0, (w - x2).coerceAtLeast(1), h)
                        val alignedH = min(leftPart.height, rightPart.height)
                        val out = Bitmap.createBitmap(leftPart.width + rightPart.width, alignedH, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(out)
                        canvas.drawBitmap(leftPart, Rect(0, 0, leftPart.width, alignedH), Rect(0, 0, leftPart.width, alignedH), null)
                        canvas.drawBitmap(rightPart, Rect(0, 0, rightPart.width, alignedH), Rect(leftPart.width, 0, out.width, alignedH), null)
                        if (leftPart !== source && !leftPart.isRecycled) leftPart.recycle()
                        if (rightPart !== source && !rightPart.isRecycled) rightPart.recycle()
                        out
                    }
                    CutMode.MULTI_CUT -> source
                }
            }
        }
    }
}
