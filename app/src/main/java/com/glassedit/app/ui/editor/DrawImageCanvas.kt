package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glassedit.app.processing.utility.FreehandDrawStroke
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.glass.ScrollablePillRow
import com.glassedit.util.GeometryMath

/**
 * Freehand drawing canvas on top of an image with Draw vs. Zoom/Pan mode toggle
 * and a live FiveWayZoomPanel. Keeps pointerInput keys free of zoom/pan state.
 */
@Composable
fun DrawImageCanvas(
    bitmap: Bitmap,
    strokes: SnapshotStateList<FreehandDrawStroke>,
    activeColorArgb: Int,
    activeWidthNorm: Float,
    activeAlpha: Float,
    modifier: Modifier = Modifier,
    height: Dp = 260.dp,
) {
    var drawMode by remember { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panXNorm by remember { mutableFloatStateOf(0f) }
    var panYNorm by remember { mutableFloatStateOf(0f) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val activeStrokePoints = remember { mutableStateListOf<Pair<Float, Float>>() }

    val latestZoom by rememberUpdatedState(zoom)
    val latestPanX by rememberUpdatedState(panXNorm)
    val latestPanY by rememberUpdatedState(panYNorm)
    val latestColor by rememberUpdatedState(activeColorArgb)
    val latestWidth by rememberUpdatedState(activeWidthNorm)
    val latestAlpha by rememberUpdatedState(activeAlpha)
    val latestBoxSize by rememberUpdatedState(boxSize)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ScrollablePillRow {
            GlassChip("Draw Mode", drawMode, { drawMode = true })
            GlassChip("Zoom & Pan", !drawMode, { drawMode = false })
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF101318))
                .onSizeChanged { boxSize = it }
                .pointerInput(drawMode, bitmap.width, bitmap.height) {
                    if (!drawMode) {
                        detectTransformGestures { _, pan, zoomChange, _ ->
                            val nextZoom = (latestZoom * zoomChange).coerceIn(1f, 4f)
                            val maxPan = ((nextZoom - 1f) * 0.5f).coerceAtLeast(0f)
                            val w = latestBoxSize.width.toFloat().coerceAtLeast(1f)
                            val h = latestBoxSize.height.toFloat().coerceAtLeast(1f)
                            val nextPanX = if (nextZoom <= 1.01f) 0f else (latestPanX + pan.x / w).coerceIn(-maxPan, maxPan)
                            val nextPanY = if (nextZoom <= 1.01f) 0f else (latestPanY + pan.y / h).coerceIn(-maxPan, maxPan)
                            zoom = nextZoom
                            panXNorm = nextPanX
                            panYNorm = nextPanY
                        }
                    } else {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val fit = GeometryMath.computeFitTransform(
                                bitmap.width.toFloat(),
                                bitmap.height.toFloat(),
                                latestBoxSize.width.toFloat(),
                                latestBoxSize.height.toFloat(),
                            )
                            fun toNorm(pos: Offset): Pair<Float, Float>? {
                                val cx = latestBoxSize.width / 2f
                                val cy = latestBoxSize.height / 2f
                                val tx = latestPanX * latestBoxSize.width
                                val ty = latestPanY * latestBoxSize.height
                                val unscaledX = (pos.x - cx - tx) / latestZoom + cx
                                val unscaledY = (pos.y - cy - ty) / latestZoom + cy
                                val nx = (unscaledX - fit.offsetX) / fit.drawnWidth.coerceAtLeast(1f)
                                val ny = (unscaledY - fit.offsetY) / fit.drawnHeight.coerceAtLeast(1f)
                                return if (nx in 0f..1f && ny in 0f..1f) nx to ny else null
                            }

                            activeStrokePoints.clear()
                            toNorm(down.position)?.let { activeStrokePoints.add(it) }
                            var event = awaitPointerEvent()
                            while (event.changes.any { it.pressed }) {
                                val change = event.changes.firstOrNull() ?: break
                                toNorm(change.position)?.let { pt ->
                                    val last = activeStrokePoints.lastOrNull()
                                    if (last == null || (pt.first - last.first) * (pt.first - last.first) + (pt.second - last.second) * (pt.second - last.second) > 0.000015f) {
                                        activeStrokePoints.add(pt)
                                    }
                                }
                                change.consume()
                                event = awaitPointerEvent()
                            }
                            if (activeStrokePoints.isNotEmpty()) {
                                strokes.add(
                                    FreehandDrawStroke(
                                        points = activeStrokePoints.toList(),
                                        colorArgb = latestColor,
                                        widthNorm = latestWidth,
                                        alpha = latestAlpha,
                                    )
                                )
                                activeStrokePoints.clear()
                            }
                        }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = panXNorm * size.width
                        translationY = panYNorm * size.height
                    },
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Draw canvas",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val fit = GeometryMath.computeFitTransform(
                        bitmap.width.toFloat(),
                        bitmap.height.toFloat(),
                        size.width,
                        size.height,
                    )
                    val minDim = minOf(fit.drawnWidth, fit.drawnHeight)
                    fun drawPts(pts: List<Pair<Float, Float>>, colorArgb: Int, widthNorm: Float, alpha: Float) {
                        if (pts.isEmpty()) return
                        val path = Path()
                        pts.forEachIndexed { i, (nx, ny) ->
                            val x = fit.offsetX + nx * fit.drawnWidth
                            val y = fit.offsetY + ny * fit.drawnHeight
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        if (pts.size == 1) {
                            val x = fit.offsetX + pts[0].first * fit.drawnWidth
                            val y = fit.offsetY + pts[0].second * fit.drawnHeight
                            drawCircle(
                                color = Color(colorArgb).copy(alpha = alpha),
                                radius = (widthNorm * minDim * 0.5f).coerceAtLeast(2f),
                                center = Offset(x, y),
                            )
                        } else {
                            drawPath(
                                path = path,
                                color = Color(colorArgb).copy(alpha = alpha),
                                style = Stroke(
                                    width = (widthNorm * minDim).coerceAtLeast(2f),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                        }
                    }

                    strokes.forEach { s ->
                        drawPts(s.points, s.colorArgb, s.widthNorm, s.alpha)
                    }
                    if (activeStrokePoints.isNotEmpty()) {
                        drawPts(activeStrokePoints, activeColorArgb, activeWidthNorm, activeAlpha)
                    }
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        FiveWayZoomPanel(
            zoom = zoom,
            panX = panXNorm,
            panY = panYNorm,
            maxPan = ((zoom - 1f) * 0.5f).coerceAtLeast(0.01f),
            onZoomChange = { nextZoom ->
                zoom = nextZoom
                val maxP = ((nextZoom - 1f) * 0.5f).coerceAtLeast(0f)
                panXNorm = panXNorm.coerceIn(-maxP, maxP)
                panYNorm = panYNorm.coerceIn(-maxP, maxP)
            },
            onPanChange = { px, py ->
                val maxP = ((zoom - 1f) * 0.5f).coerceAtLeast(0f)
                panXNorm = px.coerceIn(-maxP, maxP)
                panYNorm = py.coerceIn(-maxP, maxP)
            },
        )
    }
}
