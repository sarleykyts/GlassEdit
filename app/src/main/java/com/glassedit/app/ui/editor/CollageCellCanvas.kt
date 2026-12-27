package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.glassedit.util.GeometryMath
import kotlin.math.roundToInt

/**
 * Interactive Collage Cell with incremental pinch-to-zoom and clamped pan.
 * RED-LINE RULE #5: Always uses scale = (scale * zoom).coerceIn(min, max), NEVER scale = zoom.
 * Renders directly onto Canvas with clipRect for exact crop-matrix control.
 */
@Composable
fun CollageCellCanvas(
    bitmap: Bitmap,
    modifier: Modifier = Modifier,
    allowWhitespace: Boolean = false,
) {
    val minScale = if (allowWhitespace) 0.5f else 1.0f
    var scale by remember { mutableFloatStateOf(1.0f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }

    Box(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.08f))
            .pointerInput(Unit) {
                detectTransformGestures { _, pan: Offset, zoom: Float, _ ->
                    // Incremental zoom ONLY (never scale = zoom)
                    scale = GeometryMath.applyIncrementalZoom(
                        currentScale = scale,
                        zoomDelta = zoom,
                        minScale = minScale,
                        maxScale = 3.0f,
                    )
                    val scaledW = size.width * scale
                    val scaledH = size.height * scale
                    offsetX = GeometryMath.clampOffset(offsetX + pan.x, size.width.toFloat(), scaledW)
                    offsetY = GeometryMath.clampOffset(offsetY + pan.y, size.height.toFloat(), scaledH)
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            clipRect {
                val drawW = (size.width * scale).roundToInt().coerceAtLeast(1)
                val drawH = (size.height * scale).roundToInt().coerceAtLeast(1)
                val left = ((size.width - drawW) * 0.5f + offsetX).roundToInt()
                val top = ((size.height - drawH) * 0.5f + offsetY).roundToInt()
                drawImage(
                    image = imageBitmap,
                    dstOffset = IntOffset(left, top),
                    dstSize = IntSize(drawW, drawH),
                )
            }
        }
    }
}
