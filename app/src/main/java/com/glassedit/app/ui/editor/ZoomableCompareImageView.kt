package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.util.GeometryMath

/**
 * Smooth GPU-accelerated zoomable image preview (Compress, Convert, Text Editor, Shadow Removal).
 * - Silky pinch zoom & pan + double-tap 1x <-> 2.5x + hold-to-compare ORIGINAL.
 * - FiveWayZoomPanel (General, Up, Down, Left, Right sliders) synced live with pinch zoom.
 */
@Composable
fun ZoomableCompareImageView(
    editedBitmap: Bitmap,
    originalBitmap: Bitmap?,
    modifier: Modifier = Modifier,
    height: Dp = 250.dp,
    contentDescription: String = "Preview",
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var panXNorm by remember { mutableFloatStateOf(0f) }
    var panYNorm by remember { mutableFloatStateOf(0f) }
    var viewSize by remember { mutableStateOf(IntSize(1, 1)) }
    var showingOriginal by remember { mutableStateOf(false) }

    val activeBitmap = if (showingOriginal && originalBitmap != null) originalBitmap else editedBitmap
    val imageBitmap = remember(activeBitmap) { activeBitmap.asImageBitmap() }
    val currentOriginal by rememberUpdatedState(originalBitmap)

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.25f))
                .onSizeChanged { viewSize = it }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { tap ->
                            if (zoom > 1.2f) {
                                zoom = 1f; panXNorm = 0f; panYNorm = 0f
                            } else {
                                val nextZoom = 2.5f
                                val w = size.width.coerceAtLeast(1).toFloat()
                                val h = size.height.coerceAtLeast(1).toFloat()
                                zoom = nextZoom
                                panXNorm = (((w * 0.5f - tap.x) / w) * (nextZoom - 1f)).coerceIn(-1f, 1f)
                                panYNorm = (((h * 0.5f - tap.y) / h) * (nextZoom - 1f)).coerceIn(-1f, 1f)
                            }
                        },
                        onLongPress = {
                            if (currentOriginal != null) showingOriginal = true
                        },
                        onPress = {
                            tryAwaitRelease()
                            showingOriginal = false
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures(panZoomLock = false) { centroid, pan, zoomDelta, _ ->
                        if (zoomDelta != 1f) showingOriginal = false
                        val prevZoom = zoom
                        val nextZoom = GeometryMath.applyIncrementalZoom(prevZoom, zoomDelta, minScale = 1f, maxScale = 5f)
                        zoom = nextZoom
                        if (nextZoom <= 1.01f) {
                            panXNorm = 0f
                            panYNorm = 0f
                        } else {
                            val sf = if (prevZoom > 0f) nextZoom / prevZoom else 1f
                            val w = size.width.coerceAtLeast(1).toFloat()
                            val h = size.height.coerceAtLeast(1).toFloat()
                            val fx = (centroid.x - w * 0.5f) / w
                            val fy = (centroid.y - h * 0.5f) / h
                            panXNorm = ((panXNorm - fx) * sf + fx + pan.x / w).coerceIn(-1.2f, 1.2f)
                            panYNorm = ((panYNorm - fy) * sf + fy + pan.y / h).coerceIn(-1.2f, 1.2f)
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = imageBitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = panXNorm * viewSize.width
                        translationY = panYNorm * viewSize.height
                    },
            )
            if (originalBitmap != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = if (showingOriginal) 0.78f else 0.42f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (showingOriginal) "ORIGINAL" else "Hold to compare",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        FiveWayZoomPanel(
            zoom = zoom,
            panX = panXNorm,
            panY = panYNorm,
            minZoom = 1f,
            maxZoom = 5f,
            maxPan = 1.2f,
            label = "Zoom",
            onZoomChange = { z ->
                zoom = z.coerceIn(1f, 5f)
                if (zoom <= 1.01f) { panXNorm = 0f; panYNorm = 0f }
            },
            onPanChange = { nx, ny -> panXNorm = nx; panYNorm = ny },
            onReset = { zoom = 1f; panXNorm = 0f; panYNorm = 0f },
        )
    }
}
