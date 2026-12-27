package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.util.GeometryMath
import kotlin.math.roundToInt

/**
 * Crop & Rotate zoomable canvas with silky pinch-zoom (pointerInput keyed on Unit)
 * AND FiveWayZoomPanel (General, Up, Down, Left, Right sliders).
 */
@Composable
fun CropZoomCanvas(
    bitmap: Bitmap,
    targetAspectRatio: Float,
    fitMode: Boolean,
    zoom: Float,
    panXNorm: Float,
    panYNorm: Float,
    onTransformChange: (newZoom: Float, newPanX: Float, newPanY: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalGlassPalette.current
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }

    val currentZoom by rememberUpdatedState(zoom)
    val currentPanX by rememberUpdatedState(panXNorm)
    val currentPanY by rememberUpdatedState(panYNorm)
    val currentCallback by rememberUpdatedState(onTransformChange)

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (fitMode) Color.White else Color.Black.copy(alpha = 0.35f))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (currentZoom > 1.2f) {
                                currentCallback(1f, 0f, 0f)
                            } else {
                                currentCallback(2.5f, currentPanX, currentPanY)
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures(panZoomLock = false) { centroid, pan, zoomDelta, _ ->
                        val prevZoom = currentZoom
                        val nextZoom = GeometryMath.applyIncrementalZoom(prevZoom, zoomDelta, minScale = 0.8f, maxScale = 4.0f)
                        val scaleFactor = if (prevZoom > 0f) nextZoom / prevZoom else 1f
                        val w = size.width.coerceAtLeast(1).toFloat()
                        val h = size.height.coerceAtLeast(1).toFloat()
                        val cxOff = (centroid.x - w * 0.5f) / w
                        val cyOff = (centroid.y - h * 0.5f) / h
                        val nextX = ((currentPanX - cxOff) * scaleFactor + cxOff + pan.x / w).coerceIn(-1.2f, 1.2f)
                        val nextY = ((currentPanY - cyOff) * scaleFactor + cyOff + pan.y / h).coerceIn(-1.2f, 1.2f)
                        currentCallback(nextZoom, nextX, nextY)
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val frameFit = GeometryMath.computeFitTransform(targetAspectRatio, 1f, size.width, size.height)
                val fLeft = frameFit.offsetX
                val fTop = frameFit.offsetY
                val fW = frameFit.drawnWidth
                val fH = frameFit.drawnHeight

                clipRect(fLeft, fTop, fLeft + fW, fTop + fH) {
                    val baseScale = if (fitMode) {
                        minOf(fW / bitmap.width, fH / bitmap.height)
                    } else {
                        maxOf(fW / bitmap.width, fH / bitmap.height)
                    }
                    val drawW = bitmap.width * baseScale * zoom
                    val drawH = bitmap.height * baseScale * zoom
                    val drawLeft = fLeft + (fW - drawW) * 0.5f + panXNorm * fW
                    val drawTop = fTop + (fH - drawH) * 0.5f + panYNorm * fH
                    drawImage(
                        image = imageBitmap,
                        dstOffset = IntOffset(drawLeft.roundToInt(), drawTop.roundToInt()),
                        dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1)),
                    )
                }

                drawRect(
                    color = palette.accentSky,
                    topLeft = Offset(fLeft, fTop),
                    size = Size(fW, fH),
                    style = Stroke(width = 3f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        FiveWayZoomPanel(
            zoom = zoom,
            panX = panXNorm,
            panY = panYNorm,
            minZoom = 0.8f,
            maxZoom = 4.0f,
            maxPan = 1.2f,
            label = "Zoom",
            onZoomChange = { next -> onTransformChange(next, panXNorm, panYNorm) },
            onPanChange = { nx, ny -> onTransformChange(zoom, nx, ny) },
            onReset = { onTransformChange(1f, 0f, 0f) },
        )
    }
}
