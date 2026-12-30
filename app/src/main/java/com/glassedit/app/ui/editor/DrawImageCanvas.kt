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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glassedit.app.processing.utility.FreehandDrawStroke
import com.glassedit.app.processing.utility.TextStickerSpec
import com.glassedit.app.ui.ScrollablePillRow
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.util.GeometryMath

/**
 * Freehand drawing canvas on top of an image with smooth quadratic Bézier curves,
 * Draw vs. Zoom/Pan mode toggle, optional Text Sticker drag/pinch/rotate overlay,
 * and a live FiveWayZoomPanel.
 */
@Composable
fun DrawImageCanvas(
    bitmap: Bitmap,
    strokes: SnapshotStateList<FreehandDrawStroke>,
    activeColorArgb: Int,
    activeWidthNorm: Float,
    activeAlpha: Float,
    activeIsEraser: Boolean = false,
    modifier: Modifier = Modifier,
    height: Dp = 260.dp,
    textSticker: TextStickerSpec? = null,
    textStickerMode: Boolean = false,
    onTextStickerChange: ((TextStickerSpec) -> Unit)? = null,
) {
    var drawMode by remember { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panXNorm by remember { mutableFloatStateOf(0f) }
    var panYNorm by remember { mutableFloatStateOf(0f) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val activeStrokePoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    val density = LocalDensity.current

    val latestZoom by rememberUpdatedState(zoom)
    val latestPanX by rememberUpdatedState(panXNorm)
    val latestPanY by rememberUpdatedState(panYNorm)
    val latestColor by rememberUpdatedState(activeColorArgb)
    val latestWidth by rememberUpdatedState(activeWidthNorm)
    val latestAlpha by rememberUpdatedState(activeAlpha)
    val latestIsEraser by rememberUpdatedState(activeIsEraser)
    val latestBoxSize by rememberUpdatedState(boxSize)
    val latestSticker by rememberUpdatedState(textSticker)
    val latestStickerCb by rememberUpdatedState(onTextStickerChange)

    val effectiveStickerMode = textStickerMode && textSticker != null && textSticker.text.isNotBlank()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!effectiveStickerMode) {
            ScrollablePillRow {
                GlassChip("Draw Mode", drawMode, { drawMode = true })
                GlassChip("Zoom & Pan", !drawMode, { drawMode = false })
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF101318))
                .onSizeChanged { boxSize = it }
                .pointerInput(effectiveStickerMode, drawMode, bitmap.width, bitmap.height) {
                    if (effectiveStickerMode) {
                        detectTransformGestures { _, pan, zoomChange, rotChange ->
                            val cur = latestSticker ?: return@detectTransformGestures
                            val cb = latestStickerCb ?: return@detectTransformGestures
                            val fit = GeometryMath.computeFitTransform(
                                bitmap.width.toFloat(),
                                bitmap.height.toFloat(),
                                latestBoxSize.width.toFloat(),
                                latestBoxSize.height.toFloat(),
                            )
                            val dw = fit.drawnWidth.coerceAtLeast(1f)
                            val dh = fit.drawnHeight.coerceAtLeast(1f)
                            cb(
                                cur.copy(
                                    posXNorm = (cur.posXNorm + pan.x / (dw * latestZoom.coerceAtLeast(1f))).coerceIn(0.05f, 0.95f),
                                    posYNorm = (cur.posYNorm + pan.y / (dh * latestZoom.coerceAtLeast(1f))).coerceIn(0.05f, 0.95f),
                                    scale = (cur.scale * zoomChange).coerceIn(0.35f, 4.5f),
                                    rotationDegrees = (cur.rotationDegrees + rotChange),
                                )
                            )
                        }
                    } else if (!drawMode) {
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
                                    if (last == null || (pt.first - last.first) * (pt.first - last.first) + (pt.second - last.second) * (pt.second - last.second) > 0.000010f) {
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
                                        isEraser = latestIsEraser,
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
                // Checkerboard backdrop visible wherever the Transparent Brush erases pixels
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val fit = GeometryMath.computeFitTransform(
                        bitmap.width.toFloat(),
                        bitmap.height.toFloat(),
                        size.width,
                        size.height,
                    )
                    val tile = 14f
                    val cols = ((fit.drawnWidth + tile - 1f) / tile).toInt().coerceAtLeast(1)
                    val rows = ((fit.drawnHeight + tile - 1f) / tile).toInt().coerceAtLeast(1)
                    val cLight = Color(0xFFD6DCE5)
                    val cDark = Color(0xFF9AA4B2)
                    for (r in 0 until rows) {
                        for (c in 0 until cols) {
                            val left = fit.offsetX + c * tile
                            val top = fit.offsetY + r * tile
                            val w = minOf(tile, fit.offsetX + fit.drawnWidth - left)
                            val h = minOf(tile, fit.offsetY + fit.drawnHeight - top)
                            if (w > 0f && h > 0f) {
                                drawRect(
                                    color = if ((r + c) % 2 == 0) cLight else cDark,
                                    topLeft = Offset(left, top),
                                    size = Size(w, h),
                                )
                            }
                        }
                    }
                }
                val drawImgBmp = remember(bitmap) { bitmap.asImageBitmap() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
                ) {
                    Image(
                        bitmap = drawImgBmp,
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
                        fun drawPts(
                            pts: List<Pair<Float, Float>>,
                            colorArgb: Int,
                            widthNorm: Float,
                            alpha: Float,
                            isEraser: Boolean,
                        ) {
                            if (pts.isEmpty()) return
                            val blendMode = if (isEraser) BlendMode.Clear else BlendMode.SrcOver
                            val drawColor = if (isEraser) Color.Transparent else Color(colorArgb).copy(alpha = alpha)
                            if (pts.size == 1) {
                                val x = fit.offsetX + pts[0].first * fit.drawnWidth
                                val y = fit.offsetY + pts[0].second * fit.drawnHeight
                                drawCircle(
                                    color = drawColor,
                                    radius = (widthNorm * minDim * 0.5f).coerceAtLeast(2f),
                                    center = Offset(x, y),
                                    blendMode = blendMode,
                                )
                            } else {
                                val path = Path()
                                val x0 = fit.offsetX + pts[0].first * fit.drawnWidth
                                val y0 = fit.offsetY + pts[0].second * fit.drawnHeight
                                path.moveTo(x0, y0)
                                if (pts.size == 2) {
                                    val x1 = fit.offsetX + pts[1].first * fit.drawnWidth
                                    val y1 = fit.offsetY + pts[1].second * fit.drawnHeight
                                    path.lineTo(x1, y1)
                                } else {
                                    for (i in 1 until pts.size) {
                                        val px = fit.offsetX + pts[i - 1].first * fit.drawnWidth
                                        val py = fit.offsetY + pts[i - 1].second * fit.drawnHeight
                                        val cx = fit.offsetX + pts[i].first * fit.drawnWidth
                                        val cy = fit.offsetY + pts[i].second * fit.drawnHeight
                                        path.quadraticTo(px, py, (px + cx) * 0.5f, (py + cy) * 0.5f)
                                    }
                                    val last = pts.last()
                                    path.lineTo(
                                        fit.offsetX + last.first * fit.drawnWidth,
                                        fit.offsetY + last.second * fit.drawnHeight,
                                    )
                                }
                                drawPath(
                                    path = path,
                                    color = drawColor,
                                    style = Stroke(
                                        width = (widthNorm * minDim).coerceAtLeast(2f),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round,
                                    ),
                                    blendMode = blendMode,
                                )
                            }
                        }

                        strokes.forEach { s ->
                            drawPts(s.points, s.colorArgb, s.widthNorm, s.alpha, s.isEraser)
                        }
                        if (activeStrokePoints.isNotEmpty()) {
                            drawPts(activeStrokePoints, activeColorArgb, activeWidthNorm, activeAlpha, activeIsEraser)
                        }
                    }
                }

                if (textSticker != null && textSticker.text.isNotBlank() && boxSize.width > 0 && boxSize.height > 0) {
                    val fit = GeometryMath.computeFitTransform(
                        bitmap.width.toFloat(),
                        bitmap.height.toFloat(),
                        boxSize.width.toFloat(),
                        boxSize.height.toFloat(),
                    )
                    val cx = fit.offsetX + textSticker.posXNorm * fit.drawnWidth
                    val cy = fit.offsetY + textSticker.posYNorm * fit.drawnHeight
                    val minDim = minOf(fit.drawnWidth, fit.drawnHeight)
                    val fontSp = with(density) { (textSticker.sizeNorm * minDim).coerceAtLeast(14f).toSp() }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .graphicsLayer {
                                translationX = cx - boxSize.width * 0.5f
                                translationY = cy - boxSize.height * 0.5f
                                scaleX = textSticker.scale
                                scaleY = textSticker.scale
                                rotationZ = textSticker.rotationDegrees
                            }
                            .fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = textSticker.text,
                            color = Color(textSticker.colorArgb),
                            fontSize = fontSp,
                            fontWeight = FontWeight.Bold,
                        )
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
