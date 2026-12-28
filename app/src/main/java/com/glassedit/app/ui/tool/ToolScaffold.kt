package com.glassedit.app.ui.tool

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.ui.glass.GlassBar
import com.glassedit.app.ui.glass.GlassCircle
import com.glassedit.app.ui.glass.GlassPill
import com.glassedit.app.ui.glass.GlassToast
import com.glassedit.app.ui.theme.LocalGlassPalette

/**
 * Reusable ToolScaffold with Back, Title, Undo button, Save pill, and GlassToast overlay.
 */
@Composable
fun ToolScaffold(
    title: String,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    primaryEnabled: Boolean = true,
    canUndo: Boolean = false,
    onUndo: (() -> Unit)? = null,
    toastMessage: String? = null,
    onDismissToast: () -> Unit = {},
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalGlassPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            GlassBar {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    GlassCircle(onClick = onBack, size = 42.dp) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = palette.primaryInk)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = title,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (onUndo != null) {
                        GlassCircle(onClick = onUndo, enabled = canUndo, size = 42.dp) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = "Undo",
                                tint = if (canUndo) palette.primaryInk else palette.secondaryInk.copy(alpha = 0.45f),
                            )
                        }
                    }
                    GlassPill(
                        text = primaryActionLabel,
                        onClick = onPrimaryAction,
                        enabled = primaryEnabled,
                        accented = true,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }

        GlassToast(
            message = toastMessage,
            onDismissed = onDismissToast,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
        )
    }
}
