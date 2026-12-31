package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glassedit.app.processing.utility.CollageCellTransform
import com.glassedit.app.processing.utility.CollageOrientation
import com.glassedit.app.processing.utility.CollageShape
import com.glassedit.app.processing.utility.CollageTemplate
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.util.GeometryMath
import kotlin.math.roundToInt

/**
 * Exact 1-to-1 Collage preview matching CollageRenderer.render()
 * with FiveWayZoomPanel (General, Up, Down, Left, Right) for the active tile.
 */
@Composable
fun CollageEditorCanvas(
    template: CollageTemplate,
    bitmaps: List<Bitmap>,
    transforms: MutableList<CollageCellTransform>,
    gapPx: Float,
    shape: CollageShape,
    selectedCellIndex: Int,
    onSelectCell: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalGlassPalette.current
    val aspect = if (template.orientation == CollageOrientation.HORIZONTAL) 4f / 3f else 3f / 4f
    val outRefWidth = if (template.orientation == CollageOrientation.HORIZONTAL) 1600f else 1200f
    val activeTransform = transforms.getOrElse(selectedCellIndex) { CollageCellTransform() }

    val updateActive: (Float, Float, Float) -> Unit = { nextScale, nextX, nextY ->
        if (selectedCellIndex in 0 until template.slots.size) {
            val prev = transforms.getOrElse(selectedCellIndex) { CollageCellTransform() }
            while (transforms.size <= selectedCellIndex) transforms.add(CollageCellTransform())
            transforms[selectedCellIndex] = prev.copy(
                scale = nextScale.coerceIn(0.5f, 4.0f),
                offsetXNorm = nextX.coerceIn(-1.5f, 1.5f),
                offsetYNorm = nextY.coerceIn(-1.5f, 1.5f),
            )
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        val useWholeFrame = shape != CollageShape.RECTANGLE && shape != CollageShape.ROUNDED
        val outerClipShape = if (useWholeFrame) composeShapeFor(shape) else RoundedCornerShape(12.dp)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspect)
                .clip(outerClipShape)
                .background(Color.White),
        ) {
            val totalW = maxWidth
            val totalH = maxHeight
            val halfGapDp = totalW * ((gapPx * 0.5f) / outRefWidth)
            val cellShape = if (useWholeFrame) RectangleShape else composeShapeFor(shape)

            template.slots.forEachIndexed { idx, slot ->
                val cellX = totalW * slot.left + halfGapDp
                val cellY = totalH * slot.top + halfGapDp
                val cellW = (totalW * (slot.right - slot.left) - halfGapDp * 2f).coerceAtLeast(1.dp)
                val cellH = (totalH * (slot.bottom - slot.top) - halfGapDp * 2f).coerceAtLeast(1.dp)
                val bmp = bitmaps.getOrNull(idx)
                val t = transforms.getOrElse(idx) { CollageCellTransform() }
                val isSelected = idx == selectedCellIndex

                Box(
                    modifier = Modifier
                        .offset(x = cellX, y = cellY)
                        .size(width = cellW, height = cellH)
                        .clip(cellShape)
                        .background(Color(0xFFE7EDF3))
                        .border(
                            width = if (isSelected) 2.dp else 0.5.dp,
                            color = if (isSelected) palette.accentSky else Color.Transparent,
                            shape = cellShape,
                        )
                        .clickable { onSelectCell(idx) }
                        .pointerInput(template.id, idx, bmp) {
                            if (bmp == null) return@pointerInput
                            detectTransformGestures(panZoomLock = false) { _, pan, zoomDelta, rotationDelta ->
                                if (selectedCellIndex != idx) onSelectCell(idx)
                                val prev = transforms.getOrElse(idx) { CollageCellTransform() }
                                val newScale = GeometryMath.applyIncrementalZoom(
                                    currentScale = prev.scale,
                                    zoomDelta = zoomDelta,
                                    minScale = 0.5f,
                                    maxScale = 4.0f,
                                )
                                val newOffX = (prev.offsetXNorm + pan.x / size.width.coerceAtLeast(1)).coerceIn(-1.5f, 1.5f)
                                val newOffY = (prev.offsetYNorm + pan.y / size.height.coerceAtLeast(1)).coerceIn(-1.5f, 1.5f)
                                val newRot = (prev.rotationDegrees + rotationDelta) % 360f
                                while (transforms.size <= idx) {
                                    transforms.add(CollageCellTransform())
                                }
                                transforms[idx] = CollageCellTransform(newScale, newOffX, newOffY, newRot)
                            }
                        },
                ) {
                    if (bmp != null) {
                        val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            clipRect {
                                val cx = size.width * 0.5f + t.offsetXNorm * size.width
                                val cy = size.height * 0.5f + t.offsetYNorm * size.height
                                val baseScale = maxOf(size.width / bmp.width, size.height / bmp.height)
                                val drawW = bmp.width * baseScale * t.scale
                                val drawH = bmp.height * baseScale * t.scale
                                rotate(degrees = t.rotationDegrees, pivot = Offset(cx, cy)) {
                                    drawImage(
                                        image = imageBitmap,
                                        dstOffset = IntOffset((cx - drawW * 0.5f).roundToInt(), (cy - drawH * 0.5f).roundToInt()),
                                        dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        FiveWayZoomPanel(
            zoom = activeTransform.scale,
            panX = activeTransform.offsetXNorm,
            panY = activeTransform.offsetYNorm,
            minZoom = 0.5f,
            maxZoom = 4.0f,
            maxPan = 1.5f,
            label = "Tile ${selectedCellIndex + 1}",
            onZoomChange = { next -> updateActive(next, activeTransform.offsetXNorm, activeTransform.offsetYNorm) },
            onPanChange = { nx, ny -> updateActive(activeTransform.scale, nx, ny) },
            onReset = {
                while (transforms.size <= selectedCellIndex) transforms.add(CollageCellTransform())
                transforms[selectedCellIndex] = CollageCellTransform()
            },
        )
    }
}

private fun composeShapeFor(shape: CollageShape): Shape = when (shape) {
    CollageShape.RECTANGLE -> RectangleShape
    CollageShape.ROUNDED -> GenericShape { size, _ ->
        val r = minOf(size.width, size.height) * 0.14f
        addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, r, r))
    }
    CollageShape.HEART -> GenericShape { size, _ ->
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        moveTo(cx, h * 0.28f)
        cubicTo(cx - w * 0.08f, h * 0.02f, 0f, h * 0.06f, 0f, h * 0.34f)
        cubicTo(0f, h * 0.62f, cx - w * 0.25f, h * 0.80f, cx, h)
        cubicTo(cx + w * 0.25f, h * 0.80f, w, h * 0.62f, w, h * 0.34f)
        cubicTo(w, h * 0.06f, cx + w * 0.08f, h * 0.02f, cx, h * 0.28f)
        close()
    }
    CollageShape.FLOWER -> GenericShape { size, _ ->
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val maxR = minOf(size.width, size.height) * 0.49f
        val baseR = maxR * 0.72f
        val ampR = maxR * 0.27f
        val steps = 180
        for (i in 0..steps) {
            val a = (i.toDouble() / steps) * Math.PI * 2.0
            val rad = baseR + ampR * kotlin.math.cos(6.0 * a).toFloat()
            val x = cx + rad * kotlin.math.cos(a).toFloat()
            val y = cy + rad * kotlin.math.sin(a).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    CollageShape.CIRCLE -> GenericShape { size, _ ->
        val r = minOf(size.width, size.height) * 0.5f
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        addOval(Rect(cx - r, cy - r, cx + r, cy + r))
    }
    CollageShape.DIAMOND -> GenericShape { size, _ ->
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        moveTo(cx, 0f)
        lineTo(size.width, cy)
        lineTo(cx, size.height)
        lineTo(0f, cy)
        close()
    }
    CollageShape.HEXAGON -> GenericShape { size, _ ->
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val rx = size.width * 0.5f
        val ry = size.height * 0.5f
        moveTo(cx, 0f)
        lineTo(cx + rx, cy - ry * 0.45f)
        lineTo(cx + rx, cy + ry * 0.45f)
        lineTo(cx, size.height)
        lineTo(cx - rx, cy + ry * 0.45f)
        lineTo(cx - rx, cy - ry * 0.45f)
        close()
    }
}
