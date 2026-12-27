package com.glassedit.app.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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

/**
 * Responsive horizontal zoom slider bar placed at the top and bottom of every zoomable tool
 * as a smooth alternative to two-finger pinch zoom.
 */
@Composable
fun ZoomSliderBar(
    zoom: Float,
    minZoom: Float = 1f,
    maxZoom: Float = 4f,
    label: String = "Zoom",
    onZoomChange: (Float) -> Unit,
    onReset: () -> Unit = { onZoomChange(1f) },
    modifier: Modifier = Modifier,
) {
    val palette = LocalGlassPalette.current
    Row(
        modifier = modifier.fillMaxWidth(),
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
            onValueChange = { onZoomChange(it.coerceIn(minZoom, maxZoom)) },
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
            selected = kotlin.math.abs(zoom - 1f) < 0.05f,
            onClick = onReset,
        )
    }
}
