package com.glassedit.app.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.glassedit.app.processing.utility.SignatureStroke

/**
 * Transparent-background finger/stylus signature pad with smooth quadratic Bezier curves
 * and live opacity preview (new/bold vs. aged/faded look).
 */
@Composable
fun SignatureCanvas(
    strokes: MutableList<SignatureStroke>,
    inkColorArgb: Int,
    strokeWidthPx: Float,
    opacity: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val activePoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    val curColor by rememberUpdatedState(inkColorArgb)
    val curWidth by rememberUpdatedState(strokeWidthPx)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(240.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start ->
                        activePoints.clear()
                        val nx = (start.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val ny = (start.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        activePoints.add(nx to ny)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val nx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val ny = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        val last = activePoints.lastOrNull()
                        if (last == null || (nx - last.first) * (nx - last.first) + (ny - last.second) * (ny - last.second) > 0.000008f) {
                            activePoints.add(nx to ny)
                        }
                    },
                    onDragEnd = {
                        if (activePoints.isNotEmpty()) {
                            strokes.add(SignatureStroke(activePoints.toList(), curColor, curWidth))
                            activePoints.clear()
                        }
                    },
                    onDragCancel = { activePoints.clear() },
                )
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cell = 24f
            val cols = (size.width / cell).toInt() + 1
            val rows = (size.height / cell).toInt() + 1
            val tint = Color(0xFFF0F2F5)
            for (r in 0..rows) {
                for (c in 0..cols) {
                    if ((r + c) % 2 == 0) {
                        drawRect(tint, Offset(c * cell, r * cell), Size(cell, cell))
                    }
                }
            }

            val baseY = size.height * 0.78f
            drawLine(Color(0xFFCCCCCC), Offset(size.width * 0.08f, baseY), Offset(size.width * 0.92f, baseY), 2f)

            val op = opacity.coerceIn(0.15f, 1f)
            fun drawSigStroke(pts: List<Pair<Float, Float>>, colorArgb: Int, widthPx: Float) {
                val c = Color(colorArgb).copy(alpha = op)
                if (pts.size == 1) {
                    val (nx, ny) = pts.first()
                    drawCircle(c, radius = widthPx * 0.5f, center = Offset(nx * size.width, ny * size.height))
                } else {
                    val path = Path()
                    var prevX = pts[0].first * size.width
                    var prevY = pts[0].second * size.height
                    path.moveTo(prevX, prevY)
                    for (i in 1 until pts.size) {
                        val cx = pts[i].first * size.width
                        val cy = pts[i].second * size.height
                        val midX = (prevX + cx) * 0.5f
                        val midY = (prevY + cy) * 0.5f
                        path.quadraticTo(prevX, prevY, midX, midY)
                        prevX = cx
                        prevY = cy
                    }
                    path.lineTo(prevX, prevY)
                    drawPath(path, c, style = Stroke(width = widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }

            for (s in strokes) {
                drawSigStroke(s.points, s.colorArgb, s.widthPx)
            }
            if (activePoints.isNotEmpty()) {
                drawSigStroke(activePoints, curColor, curWidth)
            }
        }
    }
}
