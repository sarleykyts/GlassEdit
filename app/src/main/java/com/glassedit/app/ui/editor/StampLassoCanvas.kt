package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.util.GeometryMath
import kotlin.math.roundToInt

/**
 * Interactive Stamp Outline canvas: draw a loop around any stamp on the image.
 * When lifted, emits the normalized outline points so Stamp Editor classifies
 * the shape (Circle / Square / Rectangle) and extracts a clean transparent PNG stamp.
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

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(250.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.28f))
            .pointerInput(bitmap.width, bitmap.height) {
                detectDragGestures(
                    onDragStart = { start ->
                        lassoPoints.clear()
                        val fit = GeometryMath.computeFitTransform(
                            bitmap.width.toFloat(),
                            bitmap.height.toFloat(),
                            size.width.toFloat(),
                            size.height.toFloat(),
                        )
                        val nx = ((start.x - fit.offsetX) / fit.drawnWidth.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val ny = ((start.y - fit.offsetY) / fit.drawnHeight.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        lassoPoints.add(nx to ny)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val fit = GeometryMath.computeFitTransform(
                            bitmap.width.toFloat(),
                            bitmap.height.toFloat(),
                            size.width.toFloat(),
                            size.height.toFloat(),
                        )
                        val nx = ((change.position.x - fit.offsetX) / fit.drawnWidth.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val ny = ((change.position.y - fit.offsetY) / fit.drawnHeight.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        lassoPoints.add(nx to ny)
                    },
                    onDragEnd = {
                        if (lassoPoints.size >= 4) {
                            currentCb(lassoPoints.toList())
                        }
                        lassoPoints.clear()
                    },
                    onDragCancel = { lassoPoints.clear() },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val fit = GeometryMath.computeFitTransform(
                bitmap.width.toFloat(),
                bitmap.height.toFloat(),
                size.width,
                size.height,
            )
            drawImage(
                image = imageBitmap,
                dstOffset = IntOffset(fit.offsetX.roundToInt(), fit.offsetY.roundToInt()),
                dstSize = IntSize(fit.drawnWidth.roundToInt().coerceAtLeast(1), fit.drawnHeight.roundToInt().coerceAtLeast(1)),
            )
            if (lassoPoints.size >= 2) {
                val path = Path()
                lassoPoints.forEachIndexed { idx, (nx, ny) ->
                    val sx = fit.offsetX + nx * fit.drawnWidth
                    val sy = fit.offsetY + ny * fit.drawnHeight
                    if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
                }
                path.close()
                drawPath(path, palette.accentSky.copy(alpha = 0.16f))
                drawPath(path, palette.accentSky, style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
            }
        }
    }
}
