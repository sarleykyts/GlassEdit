package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.processing.utility.A4IdPrintRenderer
import com.glassedit.app.processing.utility.IdCardPlacement
import com.glassedit.app.ui.ScrollablePillRow
import com.glassedit.app.ui.glass.GlassChip
import kotlin.math.abs

/**
 * Interactive blank white ISO A4 page preview with:
 * - Pinch-to-zoom & pan (1x–5x)
 * - Direct finger drag / pinch / twist placement for Front and Back ID cards
 * - Magnetic horizontal level snapping with live alignment guide line
 * - Live preview of duplicate pairs (1–3) and optional scissor-cut border
 */
@Composable
fun A4IdPrintCanvas(
    frontBitmap: Bitmap?,
    frontPlacement: IdCardPlacement,
    onFrontPlacementChange: (IdCardPlacement) -> Unit,
    backBitmap: Bitmap?,
    backPlacement: IdCardPlacement,
    onBackPlacementChange: (IdCardPlacement) -> Unit,
    activeMode: String, // "zoom" | "front" | "back"
    onActiveModeChange: (String) -> Unit,
    pairs: Int = 1,
    drawCutBorder: Boolean = false,
    modifier: Modifier = Modifier,
    height: Dp = 365.dp,
) {
    var pageZoom by remember { mutableFloatStateOf(1f) }
    var pagePanX by remember { mutableFloatStateOf(0f) }
    var pagePanY by remember { mutableFloatStateOf(0f) }
    var pageSize by remember { mutableStateOf(IntSize.Zero) }
    var showSnapLineY by remember { mutableStateOf<Float?>(null) }

    val latestZoom by rememberUpdatedState(pageZoom)
    val latestPanX by rememberUpdatedState(pagePanX)
    val latestPanY by rememberUpdatedState(pagePanY)
    val latestPageSize by rememberUpdatedState(pageSize)
    val latestMode by rememberUpdatedState(activeMode)
    val latestFront by rememberUpdatedState(frontPlacement)
    val latestBack by rememberUpdatedState(backPlacement)
    val latestFrontCb by rememberUpdatedState(onFrontPlacementChange)
    val latestBackCb by rememberUpdatedState(onBackPlacementChange)

    val frontImg = remember(frontBitmap) { frontBitmap?.asImageBitmap() }
    val backImg = remember(backBitmap) { backBitmap?.asImageBitmap() }
    val density = LocalDensity.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ScrollablePillRow {
            GlassChip("Zoom A4 (${String.format("%.1f", pageZoom)}×)", activeMode == "zoom", {
                showSnapLineY = null
                onActiveModeChange("zoom")
            })
            GlassChip("Move Front ID", activeMode == "front", { onActiveModeChange("front") })
            GlassChip("Move Back ID", activeMode == "back", { onActiveModeChange("back") })
            if (pageZoom > 1.02f) {
                GlassChip("Reset Zoom", false, {
                    pageZoom = 1f
                    pagePanX = 0f
                    pagePanY = 0f
                })
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF1A2029))
                .pointerInput(activeMode) {
                    detectTransformGestures { _, pan, zoomChange, rotChange ->
                        when (latestMode) {
                            "zoom" -> {
                                showSnapLineY = null
                                val nextZoom = (latestZoom * zoomChange).coerceIn(1f, 5f)
                                val maxPanX = ((nextZoom - 1f) * latestPageSize.width * 0.55f).coerceAtLeast(0f)
                                val maxPanY = ((nextZoom - 1f) * latestPageSize.height * 0.55f).coerceAtLeast(0f)
                                pageZoom = nextZoom
                                pagePanX = if (nextZoom <= 1.01f) 0f else (latestPanX + pan.x).coerceIn(-maxPanX, maxPanX)
                                pagePanY = if (nextZoom <= 1.01f) 0f else (latestPanY + pan.y).coerceIn(-maxPanY, maxPanY)
                            }
                            "front" -> {
                                val pw = latestPageSize.width.toFloat().coerceAtLeast(1f)
                                val ph = latestPageSize.height.toFloat().coerceAtLeast(1f)
                                val z = latestZoom.coerceAtLeast(1f)
                                val cur = latestFront
                                val rawY = (cur.yNorm + pan.y / (ph * z)).coerceIn(0.04f, 0.96f)
                                // Magnetic snap when horizontally aligned with Back ID
                                val snappedY = if (abs(rawY - latestBack.yNorm) < 0.008f) {
                                    showSnapLineY = latestBack.yNorm
                                    latestBack.yNorm
                                } else {
                                    showSnapLineY = null
                                    rawY
                                }
                                latestFrontCb(
                                    cur.copy(
                                        xNorm = (cur.xNorm + pan.x / (pw * z)).coerceIn(0.05f, 0.95f),
                                        yNorm = snappedY,
                                        widthNorm = (cur.widthNorm * zoomChange).coerceIn(0.14f, 0.92f),
                                        rotationDegrees = cur.rotationDegrees + rotChange,
                                    )
                                )
                            }
                            "back" -> {
                                val pw = latestPageSize.width.toFloat().coerceAtLeast(1f)
                                val ph = latestPageSize.height.toFloat().coerceAtLeast(1f)
                                val z = latestZoom.coerceAtLeast(1f)
                                val cur = latestBack
                                val rawY = (cur.yNorm + pan.y / (ph * z)).coerceIn(0.04f, 0.96f)
                                val snappedY = if (abs(rawY - latestFront.yNorm) < 0.008f) {
                                    showSnapLineY = latestFront.yNorm
                                    latestFront.yNorm
                                } else {
                                    showSnapLineY = null
                                    rawY
                                }
                                latestBackCb(
                                    cur.copy(
                                        xNorm = (cur.xNorm + pan.x / (pw * z)).coerceIn(0.05f, 0.95f),
                                        yNorm = snappedY,
                                        widthNorm = (cur.widthNorm * zoomChange).coerceIn(0.14f, 0.92f),
                                        rotationDegrees = cur.rotationDegrees + rotChange,
                                    )
                                )
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            // Blank white ISO A4 page
            Box(
                modifier = Modifier
                    .fillMaxHeight(0.94f)
                    .aspectRatio(A4IdPrintRenderer.A4_ASPECT_RATIO)
                    .onSizeChanged { pageSize = it }
                    .graphicsLayer {
                        scaleX = pageZoom
                        scaleY = pageZoom
                        translationX = pagePanX
                        translationY = pagePanY
                    }
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White)
                    .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(3.dp)),
            ) {
                val safeCount = pairs.coerceIn(1, 3)
                val step = A4IdPrintRenderer.pairStepNorm(frontPlacement, backPlacement)

                // Non-printing guides & live alignment snap line
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                    val guideColor = Color(0xFF94A3B8)
                    val activeColor = Color(0xFF0284C7)

                    val slotW = size.width * frontPlacement.widthNorm
                    val slotH = slotW * (53.98f / 85.6f)
                    if (frontBitmap == null) {
                        val fx = size.width * frontPlacement.xNorm - slotW * 0.5f
                        val fy = size.height * frontPlacement.yNorm - slotH * 0.5f
                        drawRoundRect(
                            color = if (activeMode == "front") activeColor else guideColor,
                            topLeft = Offset(fx, fy),
                            size = Size(slotW, slotH),
                            cornerRadius = CornerRadius(6f, 6f),
                            style = Stroke(width = 1.6f, pathEffect = dash),
                        )
                    }
                    val bSlotW = size.width * backPlacement.widthNorm
                    val bSlotH = bSlotW * (53.98f / 85.6f)
                    if (backBitmap == null) {
                        val bx = size.width * backPlacement.xNorm - bSlotW * 0.5f
                        val by = size.height * backPlacement.yNorm - bSlotH * 0.5f
                        drawRoundRect(
                            color = if (activeMode == "back") activeColor else guideColor,
                            topLeft = Offset(bx, by),
                            size = Size(bSlotW, bSlotH),
                            cornerRadius = CornerRadius(6f, 6f),
                            style = Stroke(width = 1.6f, pathEffect = dash),
                        )
                    }

                    // Show sky-blue horizontal level guide while snapped
                    showSnapLineY?.let { sy ->
                        val yPx = sy * size.height
                        drawLine(
                            color = Color(0xFF0EA5E9),
                            start = Offset(0f, yPx),
                            end = Offset(size.width, yPx),
                            strokeWidth = 1.4f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f),
                        )
                    }
                }

                // Centered placeholder labels when images are not yet loaded
                if (pageSize.width > 0 && pageSize.height > 0) {
                    if (frontBitmap == null) {
                        val sw = with(density) { (pageSize.width * frontPlacement.widthNorm).toDp() }
                        val sh = with(density) { (pageSize.width * frontPlacement.widthNorm * (53.98f / 85.6f)).toDp() }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .graphicsLayer {
                                    translationX = pageSize.width * (frontPlacement.xNorm - frontPlacement.widthNorm * 0.5f)
                                    translationY = pageSize.height * frontPlacement.yNorm - (pageSize.width * frontPlacement.widthNorm * (53.98f / 85.6f)) * 0.5f
                                }
                                .width(sw)
                                .height(sh),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("FRONT ID", fontSize = 8.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF64748B), textAlign = TextAlign.Center)
                        }
                    }
                    if (backBitmap == null) {
                        val sw = with(density) { (pageSize.width * backPlacement.widthNorm).toDp() }
                        val sh = with(density) { (pageSize.width * backPlacement.widthNorm * (53.98f / 85.6f)).toDp() }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .graphicsLayer {
                                    translationX = pageSize.width * (backPlacement.xNorm - backPlacement.widthNorm * 0.5f)
                                    translationY = pageSize.height * backPlacement.yNorm - (pageSize.width * backPlacement.widthNorm * (53.98f / 85.6f)) * 0.5f
                                }
                                .width(sw)
                                .height(sh),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("BACK ID", fontSize = 8.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF64748B), textAlign = TextAlign.Center)
                        }
                    }

                    // Render 1–3 pairs so preview matches Save accurately
                    for (pairIdx in 0 until safeCount) {
                        val dy = pairIdx * step
                        val isPrimary = pairIdx == 0

                        if (frontBitmap != null && frontImg != null && (frontPlacement.yNorm + dy) <= 0.96f) {
                            val drawW = pageSize.width * frontPlacement.widthNorm
                            val aspect = frontBitmap.height.toFloat() / frontBitmap.width.toFloat().coerceAtLeast(1f)
                            val drawH = drawW * aspect
                            val cx = pageSize.width * frontPlacement.xNorm
                            val cy = pageSize.height * (frontPlacement.yNorm + dy)
                            val wDp = with(density) { drawW.toDp() }
                            val hDp = with(density) { drawH.toDp() }
                            Image(
                                bitmap = frontImg,
                                contentDescription = "Front ID",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .graphicsLayer {
                                        translationX = cx - drawW * 0.5f
                                        translationY = cy - drawH * 0.5f
                                        rotationZ = frontPlacement.rotationDegrees
                                        transformOrigin = TransformOrigin.Center
                                    }
                                    .width(wDp)
                                    .height(hDp)
                                    .border(
                                        width = when {
                                            isPrimary && activeMode == "front" -> 2.dp
                                            drawCutBorder -> 0.75.dp
                                            else -> 0.dp
                                        },
                                        color = when {
                                            isPrimary && activeMode == "front" -> Color(0xFF0284C7)
                                            drawCutBorder -> Color(0xFFA0AAB8)
                                            else -> Color.Transparent
                                        },
                                    ),
                            )
                        }

                        if (backBitmap != null && backImg != null && (backPlacement.yNorm + dy) <= 0.96f) {
                            val drawW = pageSize.width * backPlacement.widthNorm
                            val aspect = backBitmap.height.toFloat() / backBitmap.width.toFloat().coerceAtLeast(1f)
                            val drawH = drawW * aspect
                            val cx = pageSize.width * backPlacement.xNorm
                            val cy = pageSize.height * (backPlacement.yNorm + dy)
                            val wDp = with(density) { drawW.toDp() }
                            val hDp = with(density) { drawH.toDp() }
                            Image(
                                bitmap = backImg,
                                contentDescription = "Back ID",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .graphicsLayer {
                                        translationX = cx - drawW * 0.5f
                                        translationY = cy - drawH * 0.5f
                                        rotationZ = backPlacement.rotationDegrees
                                        transformOrigin = TransformOrigin.Center
                                    }
                                    .width(wDp)
                                    .height(hDp)
                                    .border(
                                        width = when {
                                            isPrimary && activeMode == "back" -> 2.dp
                                            drawCutBorder -> 0.75.dp
                                            else -> 0.dp
                                        },
                                        color = when {
                                            isPrimary && activeMode == "back" -> Color(0xFF0284C7)
                                            drawCutBorder -> Color(0xFFA0AAB8)
                                            else -> Color.Transparent
                                        },
                                    ),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        FiveWayZoomPanel(
            zoom = pageZoom,
            panX = if (pageSize.width > 0) pagePanX / pageSize.width else 0f,
            panY = if (pageSize.height > 0) pagePanY / pageSize.height else 0f,
            maxPan = ((pageZoom - 1f) * 0.55f).coerceAtLeast(0.01f),
            onZoomChange = { nextZoom ->
                pageZoom = nextZoom.coerceIn(1f, 5f)
                val maxPX = ((pageZoom - 1f) * pageSize.width * 0.55f).coerceAtLeast(0f)
                val maxPY = ((pageZoom - 1f) * pageSize.height * 0.55f).coerceAtLeast(0f)
                pagePanX = if (pageZoom <= 1.01f) 0f else pagePanX.coerceIn(-maxPX, maxPX)
                pagePanY = if (pageZoom <= 1.01f) 0f else pagePanY.coerceIn(-maxPY, maxPY)
            },
            onPanChange = { px, py ->
                val maxPX = ((pageZoom - 1f) * pageSize.width * 0.55f).coerceAtLeast(0f)
                val maxPY = ((pageZoom - 1f) * pageSize.height * 0.55f).coerceAtLeast(0f)
                pagePanX = (px * pageSize.width).coerceIn(-maxPX, maxPX)
                pagePanY = (py * pageSize.height).coerceIn(-maxPY, maxPY)
            },
        )
    }
}
