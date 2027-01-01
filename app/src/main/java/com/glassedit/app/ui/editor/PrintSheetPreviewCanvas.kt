package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.processing.utility.PrintCellTransform
import com.glassedit.app.processing.utility.PrintSheetRenderer
import com.glassedit.app.ui.theme.LocalGlassPalette
import kotlinx.coroutines.CancellationException

/**
 * Pinned live A4 Print Sheet preview with pinch-to-zoom & pan so users can inspect
 * exact layout, cut guides, binding margins, and page scaling before saving/printing.
 */
@Composable
internal fun PrintSheetPreviewCanvas(
    bitmaps: List<Bitmap>,
    pagesPerSheet: Int,
    wideLeftMargin: Boolean,
    leftMarginMm: Float,
    showCutGuides: Boolean,
    cellTransforms: List<PrintCellTransform>,
    modifier: Modifier = Modifier,
) {
    val palette = LocalGlassPalette.current
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    val safeSlice = remember(bitmaps.toList(), pagesPerSheet) {
        val per = if (pagesPerSheet >= 4) 4 else 2
        bitmaps.take(per)
    }

    LaunchedEffect(
        safeSlice,
        pagesPerSheet,
        wideLeftMargin,
        leftMarginMm,
        showCutGuides,
        cellTransforms.toList(),
    ) {
        if (safeSlice.isEmpty()) {
            val prev = previewBmp
            previewBmp = null
            if (prev != null && !prev.isRecycled) prev.recycle()
            return@LaunchedEffect
        }
        loading = true
        try {
            val rendered = PrintSheetRenderer.renderSheet(
                bitmaps = safeSlice,
                pagesPerSheet = pagesPerSheet,
                wideLeftMargin = wideLeftMargin,
                leftMarginMm = leftMarginMm,
                showCutGuides = showCutGuides,
                sheetWidth = 744,   // exact 210:297 A4 aspect ratio preview
                sheetHeight = 1052,
                cellTransforms = cellTransforms,
            )
            val prev = previewBmp
            previewBmp = rendered
            if (prev != null && prev !== rendered && !prev.isRecycled) prev.recycle()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Keep prior preview on transient render errors
        } finally {
            loading = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val prev = previewBmp
            previewBmp = null
            if (prev != null && !prev.isRecycled) prev.recycle()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(290.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF1A1D24))
            .border(1.dp, palette.edgeHighlight, RoundedCornerShape(20.dp))
            .pointerInput(Unit) {
                detectTransformGestures { _, panChange, zoomChange, _ ->
                    val nextZoom = (zoom * zoomChange).coerceIn(1f, 4.5f)
                    zoom = nextZoom
                    pan = if (nextZoom <= 1.01f) Offset.Zero else pan + panChange
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val bmp = previewBmp
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = remember(bmp) { bmp.asImageBitmap() },
                contentDescription = "A4 print sheet preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp)
                    .graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = pan.x
                        translationY = pan.y
                    },
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Select 2–20 pages below to preview your A4 sheet", color = Color(0xFFD1D5DB), fontSize = 12.sp)
                Text("Pinch with two fingers to zoom in accurately", color = Color(0xFF9CA3AF), fontSize = 11.sp)
            }
        }
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(26.dp), color = palette.accentSky)
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.6f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            val label = if (pagesPerSheet >= 4) "4-up A4 Sheet" else "2-up A4 Sheet"
            Text(
                if (wideLeftMargin) "$label • Margin ${leftMarginMm.toInt()}mm" else label,
                color = Color.White,
                fontSize = 11.sp,
            )
        }
        if (zoom > 1.05f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .clickable {
                        zoom = 1f
                        pan = Offset.Zero
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text("Reset ${String.format("%.1f", zoom)}×", color = Color.White, fontSize = 11.sp)
            }
        }
    }
}
