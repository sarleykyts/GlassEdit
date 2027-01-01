package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Floating circular precision loupe magnifier shown in a top corner while dragging
 * handles, crop corners, erasers, or table column dividers.
 */
@Composable
fun PrecisionLoupeOverlay(
    bitmap: Bitmap?,
    focusXNorm: Float,
    focusYNorm: Float,
    visible: Boolean,
    magnification: Float = 2.6f,
    modifier: Modifier = Modifier,
) {
    if (!visible || bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
    val align = if (focusXNorm < 0.5f) Alignment.TopEnd else Alignment.TopStart

    Box(
        modifier = modifier
            .padding(12.dp),
        contentAlignment = align,
    ) {
        Box(
            modifier = Modifier
                .size(104.dp)
                .shadow(10.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.Black)
                .border(2.5.dp, Color.White, CircleShape),
        ) {
            val img = bitmap.asImageBitmap()
            Canvas(modifier = Modifier.matchParentSize()) {
                val srcSpan = (minOf(bitmap.width, bitmap.height) / (magnification.coerceIn(1.5f, 5f) * 2.2f)).roundToInt().coerceAtLeast(16)
                val cx = (focusXNorm.coerceIn(0f, 1f) * bitmap.width).roundToInt()
                val cy = (focusYNorm.coerceIn(0f, 1f) * bitmap.height).roundToInt()
                val sx = (cx - srcSpan / 2).coerceIn(0, (bitmap.width - srcSpan).coerceAtLeast(0))
                val sy = (cy - srcSpan / 2).coerceIn(0, (bitmap.height - srcSpan).coerceAtLeast(0))
                val sw = minOf(srcSpan, bitmap.width - sx)
                val sh = minOf(srcSpan, bitmap.height - sy)

                drawImage(
                    image = img,
                    srcOffset = IntOffset(sx, sy),
                    srcSize = IntSize(sw, sh),
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                )
                val midX = size.width * 0.5f
                val midY = size.height * 0.5f
                drawLine(Color(0xFF38BDF8), Offset(midX - 14f, midY), Offset(midX + 14f, midY), strokeWidth = 2f)
                drawLine(Color(0xFF38BDF8), Offset(midX, midY - 14f), Offset(midX, midY + 14f), strokeWidth = 2f)
            }
        }
    }
}
