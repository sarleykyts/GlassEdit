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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glassedit.app.ui.ScrollablePillRow
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.util.GeometryMath

/**
 * Interactive Stamp Outline canvas with slider + pinch Zoom & Pan support.
 * Switch between "Outline" mode (draw a smooth loop around any stamp while zoomed in)
 * and "Zoom & Pan" mode (reposition/zoom freely before outlining).
 */
@Composable
fun StampLassoCanvas(
    bitmap: Bitmap,
    onLassoCompleted: (List<Pair<Float, Float>>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalGlassPalette.current
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val lassoPoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    val currentCb by rememberUpdatedState(onLassoCompleted)
    val dash = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) }

    var outlineMode by remember { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panXNorm by remember { mutableFloatStateOf(0f) }
    var panYNorm by remember { mutableFloatStateOf(0f) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var loupeVisible by remember { mutableStateOf(false) }
    var loupeX by remember { mutableFloatStateOf(0.5f) }
    var loupeY by remember { mutableFloatStateOf(0.5f) }

    val latestZoom by rememberUpdatedState(zoom)
    val latestPanX by rememberUpdatedState(panXNorm)
    val latestPanY by rememberUpdatedState(panYNorm)
    val latestBoxSize by rememberUpdatedState(boxSize)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ScrollablePillRow {
            GlassChip("Outline", outlineMode, { outlineMode = true })
            GlassChip("Zoom & Pan", !outlineMode, { outlineMode = false })
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(270.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.28f))
                .onSizeChanged { boxSize = it }
                .pointerInput(outlineMode, bitmap.width, bitmap.height) {
                    if (!outlineMode) {
                        detectTransformGestures { _, pan, zoomChange, _ ->
                            val nextZoom = (latestZoom * zoomChange).coerceIn(1f, 5f)
                            val maxPan = ((nextZoom - 1f) * 0.5f).coerceAtLeast(0f)
                            val w = latestBoxSize.width.toFloat().coerceAtLeast(1f)
                            val h = latestBoxSize.height.toFloat().coerceAtLeast(1f)
                            zoom = nextZoom
                            panXNorm = if (nextZoom <= 1.01f) 0f else (latestPanX + pan.x / w).coerceIn(-maxPan, maxPan)
                            panYNorm = if (nextZoom <= 1.01f) 0f else (latestPanY + pan.y / h).coerceIn(-maxPan, maxPan)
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
                            fun toNorm(pos: Offset): Pair<Float, Float> {
                                val cx = latestBoxSize.width * 0.5f
                                val cy = latestBoxSize.height * 0.5f
                                val tx = latestPanX * latestBoxSize.width
                                val ty = latestPanY * latestBoxSize.height
                                val ux = (pos.x - cx - tx) / latestZoom.coerceAtLeast(0.5f) + cx
                                val uy = (pos.y - cy - ty) / latestZoom.coerceAtLeast(0.5f) + cy
                                val nx = ((ux - fit.offsetX) / fit.drawnWidth.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                val ny = ((uy - fit.offsetY) / fit.drawnHeight.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                return nx to ny
                            }

                            lassoPoints.clear()
                            val startPt = toNorm(down.position)
                            lassoPoints.add(startPt)
                            loupeX = startPt.first; loupeY = startPt.second; loupeVisible = true
                            var event = awaitPointerEvent()
                            while (event.changes.any { it.pressed }) {
                                val change = event.changes.firstOrNull() ?: break
                                val pt = toNorm(change.position)
                                loupeX = pt.first; loupeY = pt.second
                                val last = lassoPoints.lastOrNull()
                                if (last == null || (pt.first - last.first) * (pt.first - last.first) + (pt.second - last.second) * (pt.second - last.second) > 0.000012f) {
                                    lassoPoints.add(pt)
                                }
                                change.consume()
                                event = awaitPointerEvent()
                            }
                            loupeVisible = false
                            if (lassoPoints.size >= 4) {
                                currentCb(lassoPoints.toList())
                            }
                            lassoPoints.clear()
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
                    bitmap = imageBitmap,
                    contentDescription = "Stamp source",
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
                    if (lassoPoints.size >= 2) {
                        val path = Path()
                        val first = lassoPoints[0]
                        val sx0 = fit.offsetX + first.first * fit.drawnWidth
                        val sy0 = fit.offsetY + first.second * fit.drawnHeight
                        path.moveTo(sx0, sy0)
                        for (i in 1 until lassoPoints.size) {
                            val prev = lassoPoints[i - 1]
                            val cur = lassoPoints[i]
                            val px = fit.offsetX + prev.first * fit.drawnWidth
                            val py = fit.offsetY + prev.second * fit.drawnHeight
                            val cx = fit.offsetX + cur.first * fit.drawnWidth
                            val cy = fit.offsetY + cur.second * fit.drawnHeight
                            path.quadraticTo(px, py, (px + cx) * 0.5f, (py + cy) * 0.5f)
                        }
                        path.close()
                        drawPath(path, palette.accentSky.copy(alpha = 0.16f))
                        drawPath(
                            path,
                            palette.accentSky,
                            style = Stroke(
                                width = (4f / zoom.coerceAtLeast(1f)).coerceAtLeast(1.5f),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = dash,
                            ),
                        )
                    }
                }
            }
            PrecisionLoupeOverlay(
                bitmap = bitmap,
                focusXNorm = loupeX,
                focusYNorm = loupeY,
                visible = loupeVisible && outlineMode,
                magnification = 3.0f,
                overlayPointsNorm = lassoPoints.toList(),
                modifier = Modifier.fillMaxSize(),
            )
        }

        Spacer(Modifier.height(2.dp))
        FiveWayZoomPanel(
            zoom = zoom,
            panX = panXNorm,
            panY = panYNorm,
            maxPan = ((zoom - 1f) * 0.5f).coerceAtLeast(0.01f),
            onZoomChange = { nextZoom ->
                zoom = nextZoom.coerceIn(1f, 5f)
                val maxP = ((zoom - 1f) * 0.5f).coerceAtLeast(0f)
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
