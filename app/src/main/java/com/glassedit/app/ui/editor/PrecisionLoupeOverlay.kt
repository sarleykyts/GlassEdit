package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * High-speed floating circular precision loupe magnifier.
 * Uses remember(bitmap), hardware graphicsLayer, and FilterQuality.Low during drags
 * so sampling, cropping, erasing, and stamp placement stay silky-smooth at 60-120Hz.
 */
@Composable
fun PrecisionLoupeOverlay(
    bitmap: Bitmap?,
    focusXNorm: Float,
    focusYNorm: Float,
    visible: Boolean,
    magnification: Float = 2.8f,
    overlayPointsNorm: List<Pair<Float, Float>> = emptyList(),
    modifier: Modifier = Modifier,
) {
    if (!visible || bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
    val img = remember(bitmap) { bitmap.asImageBitmap() }
    val align = if (focusXNorm < 0.5f) Alignment.TopEnd else Alignment.TopStart
    val safeMag = magnification.coerceIn(1.5f, 5.5f)

    Box(
        modifier = modifier.padding(10.dp),
        contentAlignment = align,
    ) {
        Box(
            modifier = Modifier
                .size(110.dp)
                .graphicsLayer { shadowElevation = 12f; shape = CircleShape; clip = true }
                .background(Color(0xFF0F172A))
                .border(2.5.dp, Color.White, CircleShape),
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val srcSpan = (minOf(img.width, img.height) / (safeMag * 2.2f)).roundToInt().coerceAtLeast(16)
                val cx = (focusXNorm.coerceIn(0f, 1f) * img.width).roundToInt()
                val cy = (focusYNorm.coerceIn(0f, 1f) * img.height).roundToInt()
                val sx = (cx - srcSpan / 2).coerceIn(0, (img.width - srcSpan).coerceAtLeast(0))
                val sy = (cy - srcSpan / 2).coerceIn(0, (img.height - srcSpan).coerceAtLeast(0))
                val sw = minOf(srcSpan, img.width - sx).coerceAtLeast(1)
                val sh = minOf(srcSpan, img.height - sy).coerceAtLeast(1)

                drawImage(
                    image = img,
                    srcOffset = IntOffset(sx, sy),
                    srcSize = IntSize(sw, sh),
                    dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.Low,
                )
                if (overlayPointsNorm.size >= 2) {
                    val path = Path()
                    val dw = size.width / sw.toFloat().coerceAtLeast(1f)
                    val dh = size.height / sh.toFloat().coerceAtLeast(1f)
                    overlayPointsNorm.forEachIndexed { i, (nx, ny) ->
                        val px = (nx * img.width - sx) * dw
                        val py = (ny * img.height - sy) * dh
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    drawPath(
                        path = path,
                        color = Color(0xFF38BDF8),
                        style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
                val midX = size.width * 0.5f
                val midY = size.height * 0.5f
                drawCircle(Color.Black.copy(alpha = 0.45f), radius = 16f, center = Offset(midX, midY), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f))
                drawLine(Color(0xFF38BDF8), Offset(midX - 18f, midY), Offset(midX - 5f, midY), strokeWidth = 2.2f)
                drawLine(Color(0xFF38BDF8), Offset(midX + 5f, midY), Offset(midX + 18f, midY), strokeWidth = 2.2f)
                drawLine(Color(0xFF38BDF8), Offset(midX, midY - 18f), Offset(midX, midY - 5f), strokeWidth = 2.2f)
                drawLine(Color(0xFF38BDF8), Offset(midX, midY + 5f), Offset(midX, midY + 18f), strokeWidth = 2.2f)
                drawCircle(Color.White, radius = 2.2f, center = Offset(midX, midY))
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                Text(
                    text = "${String.format("%.1f", safeMag)}x",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF38BDF8),
                )
            }
        }
    }
}
