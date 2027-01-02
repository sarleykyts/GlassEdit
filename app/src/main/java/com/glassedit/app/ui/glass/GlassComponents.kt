package com.glassedit.app.ui.glass

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.app.ui.theme.adaptiveInkFor
import kotlinx.coroutines.delay

/**
 * Base glass container. Blur is NEVER applied over text or icons.
 */
private val GlassCardShape = RoundedCornerShape(18.dp)
private val GlassPillShape = RoundedCornerShape(percent = 50)

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    tint: Color = LocalGlassPalette.current.surfaceTint,
    borderColor: Color = LocalGlassPalette.current.edgeHighlight,
    borderWidth: Dp = 1.dp,
    @Suppress("UNUSED_PARAMETER") blurRadius: Dp = 0.dp,
    @Suppress("UNUSED_PARAMETER") applyOverlayBlur: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = LocalGlassPalette.current
    val contentInk = remember(tint, palette.background) {
        adaptiveInkFor(tint.compositeOver(palette.background))
    }

    Box(
        modifier = modifier
            .background(tint, shape)
            .border(borderWidth, borderColor, shape),
    ) {
        CompositionLocalProvider(LocalContentColor provides contentInk) {
            content()
        }
    }
}

/** Minimum 44dp circular glass icon button. */
@Composable
fun GlassCircle(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 44.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = LocalGlassPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.92f else 1f, tween(80), label = "circle_scale")

    GlassSurface(
        modifier = modifier
            .sizeIn(minWidth = 42.dp, minHeight = 42.dp)
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick),
        shape = CircleShape,
        tint = if (enabled) palette.surfaceTint else palette.cardTint.copy(alpha = 0.35f),
        borderColor = if (enabled) palette.edgeHighlight else palette.divider,
        content = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = content)
        },
    )
}

/**
 * Primary / text pill button.
 * FIX: Uses flexible minHeight + balanced padding + wrap-friendly sizing so label text
 * always fits comfortably inside the pill on every screen width.
 */
@Composable
fun GlassPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accented: Boolean = false,
) {
    val palette = LocalGlassPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.95f else 1f, tween(80), label = "pill_scale")
    val tint = when {
        !enabled -> palette.cardTint.copy(alpha = 0.35f)
        accented -> palette.accentSky
        else -> palette.surfaceTint
    }
    val border = if (accented) palette.accentSky else palette.edgeHighlight
    val labelColor = when {
        !enabled -> palette.secondaryInk
        accented -> Color.White
        else -> palette.primaryInk
    }

    GlassSurface(
        modifier = modifier
            .heightIn(min = 40.dp)
            .widthIn(min = 56.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick),
        shape = RoundedCornerShape(percent = 50),
        tint = tint,
        borderColor = border,
        borderWidth = if (accented) 1.5.dp else 1.dp,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = labelColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Filter / preset / category chip with Sky border when selected. */
@Composable
fun GlassChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalGlassPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, tween(70), label = "chip_scale")
    GlassSurface(
        modifier = modifier
            .heightIn(min = 34.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = GlassPillShape,
        tint = if (selected) palette.accentSky.copy(alpha = 0.24f) else palette.cardTint,
        borderColor = if (selected) palette.accentSky else palette.edgeHighlight,
        borderWidth = if (selected) 1.5.dp else 1.dp,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = palette.primaryInk,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Top / bottom crisp glass bar container — NEVER blurs its title or buttons. */
@Composable
fun GlassBar(
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") showBottomDivider: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val palette = LocalGlassPalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(50),
            tint = palette.overlayTint.copy(alpha = 0.94f),
            borderColor = palette.edgeHighlight,
            borderWidth = 1.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                content = content,
            )
        }
    }
}

/** Grid tool / thumbnail card (crisp edge highlight, zero blur). */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalGlassPalette.current
    val clickMod = if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(70), label = "card_scale")
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    } else {
        Modifier
    }

    GlassSurface(
        modifier = modifier.then(clickMod),
        shape = GlassCardShape,
        tint = palette.cardTint,
        borderColor = palette.edgeHighlight,
        borderWidth = 1.dp,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            content = content,
        )
    }
}

@Composable
fun GlassMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalGlassPalette.current
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier
            .background(palette.overlayTint, RoundedCornerShape(16.dp))
            .border(BorderStroke(1.dp, palette.edgeHighlight), RoundedCornerShape(16.dp)),
        content = content,
    )
}

@Composable
fun GlassSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalGlassPalette.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 6 },
        exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { it / 6 },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.48f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                tint = palette.overlayTint.copy(alpha = 0.98f),
                borderColor = palette.edgeHighlight,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
fun GlassDialog(
    title: String,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalGlassPalette.current
    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            tint = palette.overlayTint.copy(alpha = 0.98f),
            borderColor = palette.edgeHighlight,
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.primaryInk,
                )
                Spacer(Modifier.height(12.dp))
                content()
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    content = actions,
                )
            }
        }
    }
}

@Composable
fun GlassToast(
    message: String?,
    onDismissed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(message) {
        if (!message.isNullOrEmpty()) {
            delay(2000L)
            onDismissed()
        }
    }
    AnimatedVisibility(
        visible = !message.isNullOrEmpty(),
        enter = fadeIn(tween(150)) + slideInVertically { it / 2 },
        exit = fadeOut(tween(150)) + slideOutVertically { it / 2 },
        modifier = modifier,
    ) {
        val palette = LocalGlassPalette.current
        GlassSurface(
            shape = RoundedCornerShape(percent = 50),
            tint = palette.overlayTint.copy(alpha = 0.98f),
            borderColor = palette.accentSky,
            borderWidth = 1.25.dp,
        ) {
            Text(
                text = message.orEmpty(),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.primaryInk,
            )
        }
    }
}
