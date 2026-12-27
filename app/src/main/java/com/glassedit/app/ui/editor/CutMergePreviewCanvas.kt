package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glassedit.app.processing.utility.CutDirection
import com.glassedit.app.processing.utility.CutMode
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.util.GeometryMath
import kotlin.math.roundToInt

/**
 * Cut & Merge live visual preview supporting single cuts, 3-way MULTI_CUT,
 * silky pinch-zoom & pan, AND FiveWayZoomPanel (General, Up, Down, Left, Right).
 */
@Composable
fun CutMergePreviewCanvas(
    bitmap: Bitmap,
    direction: CutDirection,
    mode: CutMode,
    cutStart: Float,
    cutEnd: Float,
    trimStart: Float,
    trimEnd: Float,
    isDraggingSlider: Boolean,
    activeCutFocus: Float,
    manualZoom: Float = 1f,
    manualPanX: Float = 0f,
    manualPanY: Float = 0f,
    onManualTransformChange: ((zoom: Float, panX: Float, panY: Float) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalGlassPalette.current
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val zoom = if (isDraggingSlider) maxOf(manualZoom, 2.2f) else manualZoom
    val currentManualZoom by rememberUpdatedState(manualZoom)
    val currentManualPanX by rememberUpdatedState(manualPanX)
    val currentManualPanY by rememberUpdatedState(manualPanY)
    val currentCb by rememberUpdatedState(onManualTransformChange)
    val dash = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.25f))
                .pointerInput(Unit) {
                    detectTransformGestures(panZoomLock = false) { _, pan, zoomDelta, _ ->
                        val cb = currentCb ?: return@detectTransformGestures
                        val nextZ = GeometryMath.applyIncrementalZoom(currentManualZoom, zoomDelta, minScale = 1f, maxScale = 4f)
                        val w = size.width.coerceAtLeast(1).toFloat()
                        val h = size.height.coerceAtLeast(1).toFloat()
                        val nextX = if (nextZ <= 1.01f) 0f else (currentManualPanX + pan.x / w).coerceIn(-1f, 1f)
                        val nextY = if (nextZ <= 1.01f) 0f else (currentManualPanY + pan.y / h).coerceIn(-1f, 1f)
                        cb(nextZ, nextX, nextY)
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                clipRect {
                    val fit = GeometryMath.computeFitTransform(
                        bitmap.width.toFloat(),
                        bitmap.height.toFloat(),
                        size.width,
                        size.height,
                    )
                    val drawW = fit.drawnWidth * zoom
                    val drawH = fit.drawnHeight * zoom
                    val baseLeft = (size.width - drawW) * 0.5f
                    val baseTop = (size.height - drawH) * 0.5f

                    val autoPanX = if (isDraggingSlider && direction == CutDirection.VERTICAL && zoom > 1f) {
                        val focusX = drawW * activeCutFocus
                        ((size.width * 0.5f) - (baseLeft + focusX)).coerceIn(size.width - (baseLeft + drawW) - 8f, -baseLeft + 8f)
                    } else 0f

                    val autoPanY = if (isDraggingSlider && direction == CutDirection.HORIZONTAL && zoom > 1f) {
                        val focusY = drawH * activeCutFocus
                        ((size.height * 0.5f) - (baseTop + focusY)).coerceIn(size.height - (baseTop + drawH) - 8f, -baseTop + 8f)
                    } else 0f

                    val drawLeft = baseLeft + autoPanX + manualPanX * size.width
                    val drawTop = baseTop + autoPanY + manualPanY * size.height

                    drawImage(
                        image = imageBitmap,
                        dstOffset = IntOffset(drawLeft.roundToInt(), drawTop.roundToInt()),
                        dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
                    )

                    val dimColor = Color(0x88E53935)
                    val lineColor = palette.accentSky

                    if (direction == CutDirection.HORIZONTAL) {
                        when (mode) {
                            CutMode.REMOVE_TOP_OR_LEFT -> {
                                val y1 = drawTop + drawH * cutStart
                                drawRect(dimColor, Offset(drawLeft, drawTop), Size(drawW, y1 - drawTop))
                                drawLine(lineColor, Offset(drawLeft, y1), Offset(drawLeft + drawW, y1), 4f, pathEffect = dash)
                            }
                            CutMode.REMOVE_BOTTOM_OR_RIGHT -> {
                                val y1 = drawTop + drawH * cutStart
                                drawRect(dimColor, Offset(drawLeft, y1), Size(drawW, (drawTop + drawH) - y1))
                                drawLine(lineColor, Offset(drawLeft, y1), Offset(drawLeft + drawW, y1), 4f, pathEffect = dash)
                            }
                            CutMode.REMOVE_MIDDLE -> {
                                val y1 = drawTop + drawH * cutStart
                                val y2 = drawTop + drawH * cutEnd
                                drawRect(dimColor, Offset(drawLeft, y1), Size(drawW, (y2 - y1).coerceAtLeast(1f)))
                                drawLine(lineColor, Offset(drawLeft, y1), Offset(drawLeft + drawW, y1), 4f, pathEffect = dash)
                                drawLine(lineColor, Offset(drawLeft, y2), Offset(drawLeft + drawW, y2), 4f, pathEffect = dash)
                            }
                            CutMode.MULTI_CUT -> {
                                val yT = drawTop + drawH * trimStart
                                val yM1 = drawTop + drawH * cutStart
                                val yM2 = drawTop + drawH * cutEnd
                                val yB = drawTop + drawH * (1f - trimEnd)
                                if (trimStart > 0f) {
                                    drawRect(dimColor, Offset(drawLeft, drawTop), Size(drawW, yT - drawTop))
                                    drawLine(lineColor, Offset(drawLeft, yT), Offset(drawLeft + drawW, yT), 4f, pathEffect = dash)
                                }
                                drawRect(dimColor, Offset(drawLeft, yM1), Size(drawW, (yM2 - yM1).coerceAtLeast(1f)))
                                drawLine(lineColor, Offset(drawLeft, yM1), Offset(drawLeft + drawW, yM1), 4f, pathEffect = dash)
                                drawLine(lineColor, Offset(drawLeft, yM2), Offset(drawLeft + drawW, yM2), 4f, pathEffect = dash)
                                if (trimEnd > 0f) {
                                    drawRect(dimColor, Offset(drawLeft, yB), Size(drawW, (drawTop + drawH) - yB))
                                    drawLine(lineColor, Offset(drawLeft, yB), Offset(drawLeft + drawW, yB), 4f, pathEffect = dash)
                                }
                            }
                        }
                    } else {
                        when (mode) {
                            CutMode.REMOVE_TOP_OR_LEFT -> {
                                val x1 = drawLeft + drawW * cutStart
                                drawRect(dimColor, Offset(drawLeft, drawTop), Size(x1 - drawLeft, drawH))
                                drawLine(lineColor, Offset(x1, drawTop), Offset(x1, drawTop + drawH), 4f, pathEffect = dash)
                            }
                            CutMode.REMOVE_BOTTOM_OR_RIGHT -> {
                                val x1 = drawLeft + drawW * cutStart
                                drawRect(dimColor, Offset(x1, drawTop), Size((drawLeft + drawW) - x1, drawH))
                                drawLine(lineColor, Offset(x1, drawTop), Offset(x1, drawTop + drawH), 4f, pathEffect = dash)
                            }
                            CutMode.REMOVE_MIDDLE -> {
                                val x1 = drawLeft + drawW * cutStart
                                val x2 = drawLeft + drawW * cutEnd
                                drawRect(dimColor, Offset(x1, drawTop), Size((x2 - x1).coerceAtLeast(1f), drawH))
                                drawLine(lineColor, Offset(x1, drawTop), Offset(x1, drawTop + drawH), 4f, pathEffect = dash)
                                drawLine(lineColor, Offset(x2, drawTop), Offset(x2, drawTop + drawH), 4f, pathEffect = dash)
                            }
                            CutMode.MULTI_CUT -> {
                                val xL = drawLeft + drawW * trimStart
                                val xM1 = drawLeft + drawW * cutStart
                                val xM2 = drawLeft + drawW * cutEnd
                                val xR = drawLeft + drawW * (1f - trimEnd)
                                if (trimStart > 0f) {
                                    drawRect(dimColor, Offset(drawLeft, drawTop), Size(xL - drawLeft, drawH))
                                    drawLine(lineColor, Offset(xL, drawTop), Offset(xL, drawTop + drawH), 4f, pathEffect = dash)
                                }
                                drawRect(dimColor, Offset(xM1, drawTop), Size((xM2 - xM1).coerceAtLeast(1f), drawH))
                                drawLine(lineColor, Offset(xM1, drawTop), Offset(xM1, drawTop + drawH), 4f, pathEffect = dash)
                                drawLine(lineColor, Offset(xM2, drawTop), Offset(xM2, drawTop + drawH), 4f, pathEffect = dash)
                                if (trimEnd > 0f) {
                                    drawRect(dimColor, Offset(xR, drawTop), Size((drawLeft + drawW) - xR, drawH))
                                    drawLine(lineColor, Offset(xR, drawTop), Offset(xR, drawTop + drawH), 4f, pathEffect = dash)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (onManualTransformChange != null) {
            Spacer(Modifier.height(6.dp))
            FiveWayZoomPanel(
                zoom = manualZoom,
                panX = manualPanX,
                panY = manualPanY,
                minZoom = 1f,
                maxZoom = 4f,
                maxPan = 1f,
                label = "Zoom",
                onZoomChange = { z -> onManualTransformChange(z, manualPanX, manualPanY) },
                onPanChange = { nx, ny -> onManualTransformChange(manualZoom, nx, ny) },
                onReset = { onManualTransformChange(1f, 0f, 0f) },
            )
        }
    }
}
