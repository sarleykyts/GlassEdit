package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Path
import android.graphics.RectF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class CollageShape(val label: String) {
    RECTANGLE("Default"),
    ROUNDED("Rounded"),
    HEART("Heart"),
    FLOWER("Flower"),
    DIAMOND("Diamond"),
    HEXAGON("Hexagon"),
    CIRCLE("Circle"),
}

enum class CollageOrientation(val label: String) {
    HORIZONTAL("Horizontal"),
    VERTICAL("Vertical"),
}

data class CollageSlot(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

data class CollageTemplate(
    val id: String,
    val name: String,
    val count: Int,
    val orientation: CollageOrientation,
    val slots: List<CollageSlot>,
)

data class CollageCellTransform(
    val scale: Float = 1f,
    val offsetXNorm: Float = 0f,
    val offsetYNorm: Float = 0f,
    val rotationDegrees: Float = 0f,
)

object CollageTemplates {

    fun forCountAndOrientation(count: Int, orientation: CollageOrientation): List<CollageTemplate> {
        val c = count.coerceIn(2, 5)
        val horiz = orientation == CollageOrientation.HORIZONTAL
        return when (c) {
            2 -> if (horiz) {
                listOf(
                    CollageTemplate("2h_even", "Even Split", 2, orientation, listOf(CollageSlot(0f, 0f, 0.5f, 1f), CollageSlot(0.5f, 0f, 1f, 1f))),
                    CollageTemplate("2h_lead", "Hero Left", 2, orientation, listOf(CollageSlot(0f, 0f, 0.65f, 1f), CollageSlot(0.65f, 0f, 1f, 1f))),
                    CollageTemplate("2h_trail", "Hero Right", 2, orientation, listOf(CollageSlot(0f, 0f, 0.35f, 1f), CollageSlot(0.35f, 0f, 1f, 1f))),
                )
            } else {
                listOf(
                    CollageTemplate("2v_even", "Even Stack", 2, orientation, listOf(CollageSlot(0f, 0f, 1f, 0.5f), CollageSlot(0f, 0.5f, 1f, 1f))),
                    CollageTemplate("2v_top", "Hero Top", 2, orientation, listOf(CollageSlot(0f, 0f, 1f, 0.65f), CollageSlot(0f, 0.65f, 1f, 1f))),
                    CollageTemplate("2v_bot", "Hero Bottom", 2, orientation, listOf(CollageSlot(0f, 0f, 1f, 0.35f), CollageSlot(0f, 0.35f, 1f, 1f))),
                )
            }
            3 -> if (horiz) {
                listOf(
                    CollageTemplate("3h_hero", "Left + 2", 3, orientation, listOf(CollageSlot(0f, 0f, 0.55f, 1f), CollageSlot(0.55f, 0f, 1f, 0.5f), CollageSlot(0.55f, 0.5f, 1f, 1f))),
                    CollageTemplate("3h_strip", "3 Columns", 3, orientation, listOf(CollageSlot(0f, 0f, 1f / 3f, 1f), CollageSlot(1f / 3f, 0f, 2f / 3f, 1f), CollageSlot(2f / 3f, 0f, 1f, 1f))),
                    CollageTemplate("3h_right", "2 + Right", 3, orientation, listOf(CollageSlot(0f, 0f, 0.45f, 0.5f), CollageSlot(0f, 0.5f, 0.45f, 1f), CollageSlot(0.45f, 0f, 1f, 1f))),
                )
            } else {
                listOf(
                    CollageTemplate("3v_hero", "Top + 2", 3, orientation, listOf(CollageSlot(0f, 0f, 1f, 0.55f), CollageSlot(0f, 0.55f, 0.5f, 1f), CollageSlot(0.5f, 0.55f, 1f, 1f))),
                    CollageTemplate("3v_strip", "3 Rows", 3, orientation, listOf(CollageSlot(0f, 0f, 1f, 1f / 3f), CollageSlot(0f, 1f / 3f, 1f, 2f / 3f), CollageSlot(0f, 2f / 3f, 1f, 1f))),
                    CollageTemplate("3v_bot", "2 + Bottom", 3, orientation, listOf(CollageSlot(0f, 0f, 0.5f, 0.45f), CollageSlot(0.5f, 0f, 1f, 0.45f), CollageSlot(0f, 0.45f, 1f, 1f))),
                )
            }
            4 -> if (horiz) {
                listOf(
                    CollageTemplate("4h_grid", "2×2 Grid", 4, orientation, listOf(CollageSlot(0f, 0f, 0.5f, 0.5f), CollageSlot(0.5f, 0f, 1f, 0.5f), CollageSlot(0f, 0.5f, 0.5f, 1f), CollageSlot(0.5f, 0.5f, 1f, 1f))),
                    CollageTemplate("4h_lead", "Left + 3", 4, orientation, listOf(CollageSlot(0f, 0f, 0.58f, 1f), CollageSlot(0.58f, 0f, 1f, 1f / 3f), CollageSlot(0.58f, 1f / 3f, 1f, 2f / 3f), CollageSlot(0.58f, 2f / 3f, 1f, 1f))),
                    CollageTemplate("4h_strip", "4 Columns", 4, orientation, listOf(CollageSlot(0f, 0f, 0.25f, 1f), CollageSlot(0.25f, 0f, 0.5f, 1f), CollageSlot(0.5f, 0f, 0.75f, 1f), CollageSlot(0.75f, 0f, 1f, 1f))),
                )
            } else {
                listOf(
                    CollageTemplate("4v_grid", "2×2 Grid", 4, orientation, listOf(CollageSlot(0f, 0f, 0.5f, 0.5f), CollageSlot(0.5f, 0f, 1f, 0.5f), CollageSlot(0f, 0.5f, 0.5f, 1f), CollageSlot(0.5f, 0.5f, 1f, 1f))),
                    CollageTemplate("4v_top", "Top + 3", 4, orientation, listOf(CollageSlot(0f, 0f, 1f, 0.58f), CollageSlot(0f, 0.58f, 1f / 3f, 1f), CollageSlot(1f / 3f, 0.58f, 2f / 3f, 1f), CollageSlot(2f / 3f, 0.58f, 1f, 1f))),
                    CollageTemplate("4v_strip", "4 Rows", 4, orientation, listOf(CollageSlot(0f, 0f, 1f, 0.25f), CollageSlot(0f, 0.25f, 1f, 0.5f), CollageSlot(0f, 0.5f, 1f, 0.75f), CollageSlot(0f, 0.75f, 1f, 1f))),
                )
            }
            else -> if (horiz) {
                listOf(
                    CollageTemplate("5h_mosaic", "2 + 3", 5, orientation, listOf(CollageSlot(0f, 0f, 0.5f, 0.5f), CollageSlot(0f, 0.5f, 0.5f, 1f), CollageSlot(0.5f, 0f, 1f, 1f / 3f), CollageSlot(0.5f, 1f / 3f, 1f, 2f / 3f), CollageSlot(0.5f, 2f / 3f, 1f, 1f))),
                    CollageTemplate("5h_hero", "Hero + 4", 5, orientation, listOf(CollageSlot(0f, 0f, 0.52f, 1f), CollageSlot(0.52f, 0f, 0.76f, 0.5f), CollageSlot(0.76f, 0f, 1f, 0.5f), CollageSlot(0.52f, 0.5f, 0.76f, 1f), CollageSlot(0.76f, 0.5f, 1f, 1f))),
                )
            } else {
                listOf(
                    CollageTemplate("5v_mosaic", "2 + 3", 5, orientation, listOf(CollageSlot(0f, 0f, 0.5f, 0.5f), CollageSlot(0.5f, 0f, 1f, 0.5f), CollageSlot(0f, 0.5f, 1f / 3f, 1f), CollageSlot(1f / 3f, 0.5f, 2f / 3f, 1f), CollageSlot(2f / 3f, 0.5f, 1f, 1f))),
                    CollageTemplate("5v_hero", "Hero + 4", 5, orientation, listOf(CollageSlot(0f, 0f, 1f, 0.52f), CollageSlot(0f, 0.52f, 0.5f, 0.76f), CollageSlot(0.5f, 0.52f, 1f, 0.76f), CollageSlot(0f, 0.76f, 0.5f, 1f), CollageSlot(0.5f, 0.76f, 1f, 1f))),
                )
            }
        }
    }
}

object CollageRenderer {

    suspend fun render(
        template: CollageTemplate,
        bitmaps: List<Bitmap>,
        transforms: List<CollageCellTransform>,
        outputWidth: Int = if (template.orientation == CollageOrientation.HORIZONTAL) 1600 else 1200,
        outputHeight: Int = if (template.orientation == CollageOrientation.HORIZONTAL) 1200 else 1600,
        gapPx: Int = 10,
        shape: CollageShape = CollageShape.RECTANGLE,
        backgroundColor: Int = Color.WHITE,
        frameWholeCollage: Boolean = true,
    ): Bitmap = withContext(Dispatchers.Default) {
        val safeOutW = outputWidth.coerceAtLeast(1)
        val safeOutH = outputHeight.coerceAtLeast(1)
        val out = Bitmap.createBitmap(safeOutW, safeOutH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val halfGap = gapPx * 0.5f
        val useWholeFrame = frameWholeCollage && shape != CollageShape.RECTANGLE && shape != CollageShape.ROUNDED

        if (useWholeFrame) {
            // Transparent outside the outer collage shape, photos arranged inside one unified frame
            canvas.drawColor(Color.TRANSPARENT)
            canvas.save()
            val pad = minOf(safeOutW, safeOutH) * 0.03f
            val outerRect = RectF(pad, pad, safeOutW - pad, safeOutH - pad)
            val framePath = buildShapePath(outerRect, shape)
            canvas.clipPath(framePath)
            canvas.drawColor(backgroundColor)
        } else {
            canvas.drawColor(backgroundColor)
        }

        template.slots.forEachIndexed { idx, slot ->
            val bmp = bitmaps.getOrNull(idx) ?: return@forEachIndexed
            if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return@forEachIndexed
            val t = transforms.getOrElse(idx) { CollageCellTransform() }
            val cellLeft = slot.left * safeOutW + halfGap
            val cellTop = slot.top * safeOutH + halfGap
            val cellRight = slot.right * safeOutW - halfGap
            val cellBottom = slot.bottom * safeOutH - halfGap
            val cellW = (cellRight - cellLeft).coerceAtLeast(1f)
            val cellH = (cellBottom - cellTop).coerceAtLeast(1f)

            canvas.save()
            val clipShape = if (useWholeFrame) CollageShape.RECTANGLE else shape
            canvas.clipPath(buildShapePath(RectF(cellLeft, cellTop, cellRight, cellBottom), clipShape))
            val cx = cellLeft + cellW * 0.5f + t.offsetXNorm * cellW
            val cy = cellTop + cellH * 0.5f + t.offsetYNorm * cellH
            canvas.rotate(t.rotationDegrees, cx, cy)

            val baseScale = maxOf(cellW / bmp.width, cellH / bmp.height)
            val drawW = bmp.width * baseScale * t.scale
            val drawH = bmp.height * baseScale * t.scale
            val drawLeft = cx - drawW * 0.5f
            val drawTop = cy - drawH * 0.5f
            canvas.drawBitmap(
                bmp,
                Rect(0, 0, bmp.width, bmp.height),
                RectF(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH),
                paint,
            )
            canvas.restore()
        }
        if (useWholeFrame) {
            canvas.restore()
        }
        out
    }

    private fun buildShapePath(rect: RectF, shape: CollageShape): Path {
        val path = Path()
        val w = rect.width()
        val h = rect.height()
        val cx = rect.centerX()
        val cy = rect.centerY()
        when (shape) {
            CollageShape.RECTANGLE -> path.addRect(rect, Path.Direction.CW)
            CollageShape.ROUNDED -> {
                val r = minOf(w, h) * 0.14f
                path.addRoundRect(rect, r, r, Path.Direction.CW)
            }
            CollageShape.HEART -> {
                path.moveTo(cx, rect.top + h * 0.28f)
                path.cubicTo(cx - w * 0.08f, rect.top + h * 0.02f, rect.left, rect.top + h * 0.06f, rect.left, rect.top + h * 0.34f)
                path.cubicTo(rect.left, rect.top + h * 0.62f, cx - w * 0.25f, rect.top + h * 0.80f, cx, rect.bottom)
                path.cubicTo(cx + w * 0.25f, rect.top + h * 0.80f, rect.right, rect.top + h * 0.62f, rect.right, rect.top + h * 0.34f)
                path.cubicTo(rect.right, rect.top + h * 0.06f, cx + w * 0.08f, rect.top + h * 0.02f, cx, rect.top + h * 0.28f)
                path.close()
            }
            CollageShape.FLOWER -> {
                // Smooth 6-petal flower contour
                val steps = 180
                val maxR = minOf(w, h) * 0.49f
                val baseR = maxR * 0.72f
                val ampR = maxR * 0.27f
                for (i in 0..steps) {
                    val a = (i.toDouble() / steps) * Math.PI * 2.0
                    val rad = baseR + ampR * kotlin.math.cos(6.0 * a).toFloat()
                    val x = cx + rad * kotlin.math.cos(a).toFloat()
                    val y = cy + rad * kotlin.math.sin(a).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
            CollageShape.CIRCLE -> {
                val r = minOf(w, h) * 0.5f
                path.addCircle(cx, cy, r, Path.Direction.CW)
            }
            CollageShape.DIAMOND -> {
                path.moveTo(cx, rect.top)
                path.lineTo(rect.right, cy)
                path.lineTo(cx, rect.bottom)
                path.lineTo(rect.left, cy)
                path.close()
            }
            CollageShape.HEXAGON -> {
                val rx = w * 0.5f
                val ry = h * 0.5f
                path.moveTo(cx, rect.top)
                path.lineTo(cx + rx, cy - ry * 0.45f)
                path.lineTo(cx + rx, cy + ry * 0.45f)
                path.lineTo(cx, rect.bottom)
                path.lineTo(cx - rx, cy + ry * 0.45f)
                path.lineTo(cx - rx, cy - ry * 0.45f)
                path.close()
            }
        }
        return path
    }
}
