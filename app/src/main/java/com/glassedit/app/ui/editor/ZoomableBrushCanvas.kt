package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glassedit.app.processing.ai.BrushStroke
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.util.GeometryMath
import kotlin.math.roundToInt

/**
 * Zoomable brush canvas shared by Text Eraser and Text Blur:
 * - Brush mode & Zoom/Pan pinch mode (keyed on panZoomMode + dims only, never zoom/pan).
 * - FiveWayZoomPanel (General, Up, Down, Left, Right sliders) synced live with pinch zoom.
 */
@Composable
fun ZoomableBrushCanvas(
    bitmap: Bitmap,
    strokes: MutableList<BrushStroke>,
    brushRadiusNorm: Float,
    strokeOverlayColor: Color,
    modifier: Modifier = Modifier,
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panXNorm by remember { mutableFloatStateOf(0f) }
    var panYNorm by remember { mutableFloatStateOf(0f) }
    var panZoomMode by remember { mutableStateOf(false) }
    val activeStrokePoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    val currentBrushRadius by rememberUpdatedState(brushRadiusNorm)
    val currentZoom by rememberUpdatedState(zoom)
    val currentPanX by rememberUpdatedState(panXNorm)
    val currentPanY by rememberUpdatedState(panYNorm)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassChip("Brush", selected = !panZoomMode, onClick = { panZoomMode = false })
            GlassChip("Zoom / Pan", selected = panZoomMode, onClick = { panZoomMode = true })
        }
        Spacer(Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.25f))
                .pointerInput(panZoomMode, bitmap.width, bitmap.height) {
                    if (panZoomMode) {
                        detectTransformGestures(panZoomLock = false) { centroid, pan, zDelta, _ ->
                            val prevZoom = currentZoom
                            val nextZoom = GeometryMath.applyIncrementalZoom(prevZoom, zDelta, minScale = 1f, maxScale = 4f)
                            zoom = nextZoom
                            if (nextZoom <= 1.01f) {
                                panXNorm = 0f
                                panYNorm = 0f
                            } else {
                                val sf = if (prevZoom > 0f) nextZoom / prevZoom else 1f
                                val w = size.width.coerceAtLeast(1).toFloat()
                                val h = size.height.coerceAtLeast(1).toFloat()
                                val cxOff = (centroid.x - w * 0.5f) / w
                                val cyOff = (centroid.y - h * 0.5f) / h
                                panXNorm = ((currentPanX - cxOff) * sf + cxOff + pan.x / w).coerceIn(-1f, 1f)
                                panYNorm = ((currentPanY - cyOff) * sf + cyOff + pan.y / h).coerceIn(-1f, 1f)
                            }
                        }
                    } else {
                        detectDragGestures(
                            onDragStart = { start ->
                                val norm = screenToNormalized(
                                    start,
                                    size.width.toFloat(),
                                    size.height.toFloat(),
                                    bitmap.width.toFloat(),
                                    bitmap.height.toFloat(),
                                    currentZoom,
                                    currentPanX * size.width,
                                    currentPanY * size.height,
                                )
                                activeStrokePoints.clear()
                                if (norm != null) activeStrokePoints.add(norm)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val norm = screenToNormalized(
                                    change.position,
                                    size.width.toFloat(),
                                    size.height.toFloat(),
                                    bitmap.width.toFloat(),
                                    bitmap.height.toFloat(),
                                    currentZoom,
                                    currentPanX * size.width,
                                    currentPanY * size.height,
                                )
                                if (norm != null) activeStrokePoints.add(norm)
                            },
                            onDragEnd = {
                                if (activeStrokePoints.isNotEmpty()) {
                                    strokes.add(
                                        BrushStroke(
                                            normalizedPoints = activeStrokePoints.toList(),
                                            normalizedRadius = currentBrushRadius,
                                        )
                                    )
                                    activeStrokePoints.clear()
                                }
                            },
                            onDragCancel = { activeStrokePoints.clear() },
                        )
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
                    val drawLeft = (size.width - drawW) * 0.5f + panXNorm * size.width
                    val drawTop = (size.height - drawH) * 0.5f + panYNorm * size.height

                    drawImage(
                        image = imageBitmap,
                        dstOffset = IntOffset(drawLeft.roundToInt(), drawTop.roundToInt()),
                        dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
                    )

                    val minDrawn = minOf(drawW, drawH)
                    for (stroke in strokes) {
                        drawNormalizedStroke(stroke.normalizedPoints, stroke.normalizedRadius * minDrawn, drawLeft, drawTop, drawW, drawH, strokeOverlayColor)
                    }
                    if (activeStrokePoints.isNotEmpty()) {
                        drawNormalizedStroke(activeStrokePoints, brushRadiusNorm * minDrawn, drawLeft, drawTop, drawW, drawH, strokeOverlayColor)
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        FiveWayZoomPanel(
            zoom = zoom,
            panX = panXNorm,
            panY = panYNorm,
            minZoom = 1f,
            maxZoom = 4f,
            maxPan = 1f,
            label = "Zoom",
            onZoomChange = { next ->
                zoom = next
                if (zoom <= 1.01f) { panXNorm = 0f; panYNorm = 0f }
            },
            onPanChange = { nx, ny -> panXNorm = nx; panYNorm = ny },
            onReset = { zoom = 1f; panXNorm = 0f; panYNorm = 0f },
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawNormalizedStroke(
    points: List<Pair<Float, Float>>,
    strokePxRadius: Float,
    drawLeft: Float,
    drawTop: Float,
    drawW: Float,
    drawH: Float,
    color: Color,
) {
    if (points.size == 1) {
        val (nx, ny) = points.first()
        drawCircle(color = color, radius = strokePxRadius, center = Offset(drawLeft + nx * drawW, drawTop + ny * drawH))
    } else {
        val path = Path()
        points.forEachIndexed { idx, (nx, ny) ->
            val sx = drawLeft + nx * drawW
            val sy = drawTop + ny * drawH
            if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = strokePxRadius * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

private fun screenToNormalized(
    pos: Offset,
    containerW: Float,
    containerH: Float,
    bmpW: Float,
    bmpH: Float,
    zoom: Float,
    panX: Float,
    panY: Float,
): Pair<Float, Float>? {
    val fit = GeometryMath.computeFitTransform(bmpW, bmpH, containerW, containerH)
    val drawW = fit.drawnWidth * zoom
    val drawH = fit.drawnHeight * zoom
    val drawLeft = (containerW - drawW) * 0.5f + panX
    val drawTop = (containerH - drawH) * 0.5f + panY
    val nx = (pos.x - drawLeft) / drawW
    val ny = (pos.y - drawTop) / drawH
    if (nx < 0f || nx > 1f || ny < 0f || ny > 1f) return null
    return nx to ny
}
