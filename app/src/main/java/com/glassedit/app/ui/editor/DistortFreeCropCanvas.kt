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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.util.GeometryMath
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Interactive canvas for Crop & Rotate advanced modes:
 * - Distort mode: drag TL, TR, BR, BL corners independently for perspective/keystone straightening.
 * - Free Edit mode: drag any corner or edge of the crop box independently without aspect lock.
 */
@Composable
fun DistortFreeCropCanvas(
    bitmap: Bitmap,
    isDistortMode: Boolean,
    tl: Pair<Float, Float>,
    tr: Pair<Float, Float>,
    br: Pair<Float, Float>,
    bl: Pair<Float, Float>,
    onCornersChange: (
        tl: Pair<Float, Float>,
        tr: Pair<Float, Float>,
        br: Pair<Float, Float>,
        bl: Pair<Float, Float>,
    ) -> Unit,
    freeLeft: Float,
    freeTop: Float,
    freeRight: Float,
    freeBottom: Float,
    onFreeRectChange: (left: Float, top: Float, right: Float, bottom: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalGlassPalette.current
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    var activeHandle by remember { mutableIntStateOf(-1) }

    val curDistort by rememberUpdatedState(isDistortMode)
    val curTl by rememberUpdatedState(tl)
    val curTr by rememberUpdatedState(tr)
    val curBr by rememberUpdatedState(br)
    val curBl by rememberUpdatedState(bl)
    val curCornerCb by rememberUpdatedState(onCornersChange)

    val curL by rememberUpdatedState(freeLeft)
    val curT by rememberUpdatedState(freeTop)
    val curR by rememberUpdatedState(freeRight)
    val curB by rememberUpdatedState(freeBottom)
    val curRectCb by rememberUpdatedState(onFreeRectChange)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(290.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.35f))
            .pointerInput(bitmap.width, bitmap.height) {
                detectDragGestures(
                    onDragStart = { start ->
                        val fit = GeometryMath.computeFitTransform(
                            bitmap.width.toFloat(),
                            bitmap.height.toFloat(),
                            size.width.toFloat(),
                            size.height.toFloat(),
                        )
                        val ox = fit.offsetX; val oy = fit.offsetY
                        val dw = fit.drawnWidth; val dh = fit.drawnHeight
                        val threshold = 64f
                        if (curDistort) {
                            val pts = listOf(
                                Offset(ox + curTl.first * dw, oy + curTl.second * dh),
                                Offset(ox + curTr.first * dw, oy + curTr.second * dh),
                                Offset(ox + curBr.first * dw, oy + curBr.second * dh),
                                Offset(ox + curBl.first * dw, oy + curBl.second * dh),
                            )
                            activeHandle = pts.indexOfFirst { hypot(it.x - start.x, it.y - start.y) < threshold }
                        } else {
                            val lx = ox + curL * dw; val rx = ox + curR * dw
                            val ty = oy + curT * dh; val by = oy + curB * dh
                            val handles = listOf(
                                Offset(lx, ty), // 0 TL
                                Offset(rx, ty), // 1 TR
                                Offset(rx, by), // 2 BR
                                Offset(lx, by), // 3 BL
                                Offset((lx + rx) * 0.5f, ty), // 4 Top edge
                                Offset((lx + rx) * 0.5f, by), // 5 Bottom edge
                                Offset(lx, (ty + by) * 0.5f), // 6 Left edge
                                Offset(rx, (ty + by) * 0.5f), // 7 Right edge
                            )
                            activeHandle = handles.indexOfFirst { hypot(it.x - start.x, it.y - start.y) < threshold }
                        }
                    },
                    onDrag = { change, _ ->
                        if (activeHandle == -1) return@detectDragGestures
                        change.consume()
                        val fit = GeometryMath.computeFitTransform(
                            bitmap.width.toFloat(),
                            bitmap.height.toFloat(),
                            size.width.toFloat(),
                            size.height.toFloat(),
                        )
                        val nx = ((change.position.x - fit.offsetX) / fit.drawnWidth.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val ny = ((change.position.y - fit.offsetY) / fit.drawnHeight.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        if (curDistort) {
                            when (activeHandle) {
                                0 -> curCornerCb(nx to ny, curTr, curBr, curBl)
                                1 -> curCornerCb(curTl, nx to ny, curBr, curBl)
                                2 -> curCornerCb(curTl, curTr, nx to ny, curBl)
                                3 -> curCornerCb(curTl, curTr, curBr, nx to ny)
                            }
                        } else {
                            val minGap = 0.08f
                            when (activeHandle) {
                                0 -> curRectCb(nx.coerceAtMost(curR - minGap), ny.coerceAtMost(curB - minGap), curR, curB)
                                1 -> curRectCb(curL, ny.coerceAtMost(curB - minGap), nx.coerceAtLeast(curL + minGap), curB)
                                2 -> curRectCb(curL, curT, nx.coerceAtLeast(curL + minGap), ny.coerceAtLeast(curT + minGap))
                                3 -> curRectCb(nx.coerceAtMost(curR - minGap), curT, curR, ny.coerceAtLeast(curT + minGap))
                                4 -> curRectCb(curL, ny.coerceAtMost(curB - minGap), curR, curB)
                                5 -> curRectCb(curL, curT, curR, ny.coerceAtLeast(curT + minGap))
                                6 -> curRectCb(nx.coerceAtMost(curR - minGap), curT, curR, curB)
                                7 -> curRectCb(curL, curT, nx.coerceAtLeast(curL + minGap), curB)
                            }
                        }
                    },
                    onDragEnd = { activeHandle = -1 },
                    onDragCancel = { activeHandle = -1 },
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
            val ox = fit.offsetX; val oy = fit.offsetY
            val dw = fit.drawnWidth; val dh = fit.drawnHeight

            drawImage(
                image = imageBitmap,
                dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()),
                dstSize = IntSize(dw.roundToInt().coerceAtLeast(1), dh.roundToInt().coerceAtLeast(1)),
            )

            if (isDistortMode) {
                val p0 = Offset(ox + tl.first * dw, oy + tl.second * dh)
                val p1 = Offset(ox + tr.first * dw, oy + tr.second * dh)
                val p2 = Offset(ox + br.first * dw, oy + br.second * dh)
                val p3 = Offset(ox + bl.first * dw, oy + bl.second * dh)
                val quad = Path().apply {
                    moveTo(p0.x, p0.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close()
                }
                drawPath(quad, color = palette.accentSky.copy(alpha = 0.15f))
                drawPath(quad, color = palette.accentSky, style = Stroke(width = 3f))
                listOf(p0, p1, p2, p3).forEach { p ->
                    drawCircle(color = Color.White, radius = 13f, center = p)
                    drawCircle(color = palette.accentSky, radius = 13f, center = p, style = Stroke(width = 3f))
                }
            } else {
                val lx = ox + freeLeft * dw; val rx = ox + freeRight * dw
                val ty = oy + freeTop * dh; val by = oy + freeBottom * dh
                val rw = (rx - lx).coerceAtLeast(1f)
                val rh = (by - ty).coerceAtLeast(1f)
                drawRect(palette.accentSky.copy(alpha = 0.12f), Offset(lx, ty), Size(rw, rh))
                drawRect(palette.accentSky, Offset(lx, ty), Size(rw, rh), style = Stroke(width = 3f))
                // Rule-of-thirds guides
                drawLine(Color.White.copy(alpha = 0.45f), Offset(lx + rw / 3f, ty), Offset(lx + rw / 3f, by), 1f)
                drawLine(Color.White.copy(alpha = 0.45f), Offset(lx + rw * 2f / 3f, ty), Offset(lx + rw * 2f / 3f, by), 1f)
                drawLine(Color.White.copy(alpha = 0.45f), Offset(lx, ty + rh / 3f), Offset(rx, ty + rh / 3f), 1f)
                drawLine(Color.White.copy(alpha = 0.45f), Offset(lx, ty + rh * 2f / 3f), Offset(rx, ty + rh * 2f / 3f), 1f)

                // Corner & edge handles
                val handles = listOf(
                    Offset(lx, ty), Offset(rx, ty), Offset(rx, by), Offset(lx, by),
                    Offset((lx + rx) * 0.5f, ty), Offset((lx + rx) * 0.5f, by),
                    Offset(lx, (ty + by) * 0.5f), Offset(rx, (ty + by) * 0.5f),
                )
                handles.forEachIndexed { idx, p ->
                    val r = if (idx < 4) 12f else 9f
                    drawCircle(color = Color.White, radius = r, center = p)
                    drawCircle(color = palette.accentSky, radius = r, center = p, style = Stroke(width = 2.5f))
                }
            }
        }
    }
}
