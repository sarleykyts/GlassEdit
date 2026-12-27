package com.glassedit.app.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.theme.LocalGlassPalette
import kotlin.math.abs

/**
 * Five-way zoom & pan control panel shared by every zoomable tool:
 * - Zoom (general pinch equivalent)
 * - Up (pan upward / reveal upper area)
 * - Down (pan downward / reveal lower area)
 * - Left (pan left / reveal left area)
 * - Right (pan right / reveal right area)
 * All values are normalized: panX, panY in [-maxPan..maxPan].
 */
@Composable
fun FiveWayZoomPanel(
    zoom: Float,
    panX: Float,
    panY: Float,
    minZoom: Float = 1f,
    maxZoom: Float = 4f,
    maxPan: Float = 1f,
    label: String = "Zoom",
    onZoomChange: (Float) -> Unit,
    onPanChange: (newPanX: Float, newPanY: Float) -> Unit,
    onReset: () -> Unit = {
        onZoomChange(1f)
        onPanChange(0f, 0f)
    },
    modifier: Modifier = Modifier,
) {
    val palette = LocalGlassPalette.current
    val upVal = (panY / maxPan).coerceIn(0f, 1f)
    val downVal = (-panY / maxPan).coerceIn(0f, 1f)
    val leftVal = (panX / maxPan).coerceIn(0f, 1f)
    val rightVal = (-panX / maxPan).coerceIn(0f, 1f)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // 1) General Zoom Slider + 1× reset
        Row(
            modifier = Modifier.fillMaxWidth().height(34.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = palette.secondaryInk,
            )
            Slider(
                value = zoom.coerceIn(minZoom, maxZoom),
                onValueChange = { next ->
                    onZoomChange(next.coerceIn(minZoom, maxZoom))
                },
                valueRange = minZoom..maxZoom,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${"%.1f".format(zoom)}×",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.primaryInk,
            )
            GlassChip(
                label = "1×",
                selected = abs(zoom - 1f) < 0.05f && abs(panX) < 0.02f && abs(panY) < 0.02f,
                onClick = onReset,
            )
        }

        // 2–3) Up & Down Sliders
        Row(
            modifier = Modifier.fillMaxWidth().height(30.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DirectionalMiniSlider(
                label = "Up",
                value = upVal,
                onValueChange = { v -> onPanChange(panX, (v * maxPan).coerceIn(-maxPan, maxPan)) },
                modifier = Modifier.weight(1f),
            )
            DirectionalMiniSlider(
                label = "Down",
                value = downVal,
                onValueChange = { v -> onPanChange(panX, (-v * maxPan).coerceIn(-maxPan, maxPan)) },
                modifier = Modifier.weight(1f),
            )
        }

        // 4–5) Left & Right Sliders
        Row(
            modifier = Modifier.fillMaxWidth().height(30.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DirectionalMiniSlider(
                label = "Left",
                value = leftVal,
                onValueChange = { v -> onPanChange((v * maxPan).coerceIn(-maxPan, maxPan), panY) },
                modifier = Modifier.weight(1f),
            )
            DirectionalMiniSlider(
                label = "Right",
                value = rightVal,
                onValueChange = { v -> onPanChange((-v * maxPan).coerceIn(-maxPan, maxPan), panY) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DirectionalMiniSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalGlassPalette.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = palette.secondaryInk,
        )
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f),
        )
    }
}
