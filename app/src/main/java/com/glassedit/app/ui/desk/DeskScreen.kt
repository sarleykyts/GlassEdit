package com.glassedit.app.ui.desk

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CropRotate
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Approval
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FaceRetouchingNatural
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.ui.glass.GlassBar
import com.glassedit.app.ui.glass.GlassCard
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.glass.GlassCircle
import com.glassedit.app.ui.glass.GlassSheet
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.domain.model.ImageItem
import com.glassedit.domain.model.ToolCatalog
import com.glassedit.domain.model.ToolCategory
import com.glassedit.domain.model.ToolDescriptor

/**
 * Desk Home Page (Plan Section 3):
 * - Top bar: Left Text("GlassEdit") ONLY; Right GlassCircle(search) + GlassCircle(settings).
 *   NO theme button, NO sort button, NO inline search input on the home bar.
 * - Recent files strip (horizontal LazyRow of GlassCard thumbnails) above the grid.
 * - Grid view: LazyVerticalGrid(GridCells.Adaptive(96.dp)), each cell uses key = tool.id.
 *   Recent 5 tools show a Sky dot.
 * - Search icon opens full GlassSheet with input + category filter chips + live results grid.
 */
@Composable
fun DeskScreen(
    recentFiles: List<ImageItem>,
    recentToolIds: List<String>,
    onOpenTool: (ToolDescriptor) -> Unit,
    onOpenRecentFile: (ImageItem) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = LocalGlassPalette.current
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<ToolCategory?>(null) }

    val filteredTools = remember(searchQuery, selectedCategory) {
        ToolCatalog.all.filter { tool ->
            val catOk = selectedCategory == null || tool.category == selectedCategory
            val q = searchQuery.trim()
            val textOk = q.isEmpty() ||
                tool.name.contains(q, ignoreCase = true) ||
                tool.description.contains(q, ignoreCase = true)
            catOk && textOk
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            // 3.1 Top Bar — ONLY title on left, Search + Settings circles on right
            GlassBar {
                Text(
                    text = "Croply",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.primaryInk,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassCircle(onClick = { searchOpen = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search tools",
                            tint = palette.primaryInk,
                        )
                    }
                    GlassCircle(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = palette.primaryInk,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Adaptive tool grid — NO persistent category scroller, NO Pinned Workspace
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 96.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items = ToolCatalog.all, key = { it.id }) { tool ->
                    val isRecent = recentToolIds.take(5).contains(tool.id)
                    ToolGridCell(
                        tool = tool,
                        showRecentDot = isRecent,
                        onClick = { onOpenTool(tool) },
                    )
                }
            }
        }

        // Full search panel opened via GlassCircle(search)
        GlassSheet(
            visible = searchOpen,
            onDismiss = { searchOpen = false },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Search Tools",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.primaryInk,
                )
                GlassCircle(onClick = { searchOpen = false }, size = 48.dp) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close search", tint = palette.primaryInk)
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Find a tool (e.g. OCR, passport, collage)") },
                singleLine = true,
            )
            Spacer(Modifier.height(12.dp))
            // Categories exist as filters inside the search panel ONLY
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    GlassChip(
                        label = "All",
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                    )
                }
                items(ToolCategory.entries) { category ->
                    GlassChip(
                        label = category.label,
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 96.dp),
                modifier = Modifier.fillMaxWidth().height(320.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items = filteredTools, key = { it.id }) { tool ->
                    ToolGridCell(
                        tool = tool,
                        showRecentDot = recentToolIds.take(5).contains(tool.id),
                        onClick = {
                            searchOpen = false
                            onOpenTool(tool)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolGridCell(
    tool: ToolDescriptor,
    showRecentDot: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalGlassPalette.current
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Icon(
                imageVector = toolIconFor(tool.id),
                contentDescription = tool.name,
                modifier = Modifier.size(28.dp).align(Alignment.Center),
                tint = palette.primaryInk,
            )
            if (showRecentDot) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(palette.accentSky)
                        .align(Alignment.TopEnd),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = tool.name,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
            color = palette.primaryInk,
        )
    }
}

private fun toolIconFor(id: String): ImageVector = when (id) {
    "compress" -> Icons.Rounded.Compress
    "adjust" -> Icons.Rounded.Tune
    "crop_rotate" -> Icons.Rounded.CropRotate
    "fit_ratio" -> Icons.Rounded.FitScreen
    "passport" -> Icons.Rounded.PersonOutline
    "cut_merge" -> Icons.Rounded.ContentCut
    "collage" -> Icons.Rounded.GridView
    "batch_rename" -> Icons.Rounded.DriveFileRenameOutline
    "palette" -> Icons.Rounded.ColorLens
    "ocr" -> Icons.Rounded.DocumentScanner
    "text_eraser" -> Icons.Rounded.AutoFixHigh
    "text_blur" -> Icons.Rounded.BlurOn
    "text_highlight" -> Icons.Rounded.Highlight
    "layers" -> Icons.Rounded.Layers
    "draw" -> Icons.Rounded.Brush
    "a4_id_print" -> Icons.Rounded.Badge
    "retouch" -> Icons.Rounded.FaceRetouchingNatural
    "signature" -> Icons.Rounded.Draw
    "stamp_editor" -> Icons.Rounded.Approval
    "shadow_removal" -> Icons.Rounded.WbSunny
    "text_editor" -> Icons.Rounded.DriveFileRenameOutline
    "bg_removal" -> Icons.Rounded.Wallpaper
    "watermark" -> Icons.Rounded.TextFields
    "convert" -> Icons.Rounded.Transform
    else -> Icons.Rounded.Image
}
