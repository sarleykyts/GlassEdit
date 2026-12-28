package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.hypot

/**
 * Reusable before/after image viewer.
 * Long-press (press & hold) displays the original image with an "ORIGINAL" badge;
 * releasing immediately snaps back to the edited image.
 * Supports instant GPU ColorFilter, radial Vignette overlay, and live overlay content (e.g. Watermark).
 */
@Composable
fun CompareImageView(
    editedBitmap: Bitmap,
    originalBitmap: Bitmap?,
    modifier: Modifier = Modifier,
    height: Dp = 260.dp,
    liveColorFilter: ColorFilter? = null,
    vignetteStrength: Float = 0f,
    contentDescription: String = "Preview",
    overlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    var showingOriginal by remember { mutableStateOf(false) }
    val activeBitmap = if (showingOriginal && originalBitmap != null) originalBitmap else editedBitmap
    val imageBitmap = remember(activeBitmap) { activeBitmap.asImageBitmap() }
    val activeFilter = if (showingOriginal) null else liveColorFilter

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.22f))
            .pointerInput(originalBitmap) {
                detectTapGestures(
                    onPress = {
                        if (originalBitmap != null) {
                            showingOriginal = true
                            tryAwaitRelease()
                            showingOriginal = false
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = imageBitmap,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            colorFilter = activeFilter,
        )

        if (!showingOriginal && vignetteStrength > 0f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = hypot(size.width * 0.5f, size.height * 0.5f).coerceAtLeast(1f)
                val s = vignetteStrength.coerceIn(0f, 1f)
                drawRect(
                    brush = Brush.radialGradient(
                        0.0f to Color.Transparent,
                        0.35f to Color.Black.copy(alpha = (0.35f * 0.35f * 0.35f * 0.35f * s * 0.78f).coerceIn(0f, 0.78f)),
                        0.70f to Color.Black.copy(alpha = (0.70f * 0.70f * 0.70f * 0.70f * s * 0.78f).coerceIn(0f, 0.78f)),
                        1.0f to Color.Black.copy(alpha = (s * 0.78f).coerceIn(0f, 0.78f)),
                        center = Offset(size.width * 0.5f, size.height * 0.5f),
                        radius = radius,
                    ),
                )
            }
        }

        if (!showingOriginal && overlay != null) {
            overlay()
        }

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
}
