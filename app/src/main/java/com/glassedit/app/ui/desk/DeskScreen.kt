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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterFrames
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Crop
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
import com.glassedit.app.processing.utility.RecipeStore
import com.glassedit.app.processing.utility.SavedRecipePreset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Reorder
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FilterBAndW
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.TextFormat
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.GifBox
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
    activeToolkitTab: Int,
    onToolkitTabChange: (Int) -> Unit,
    onOpenTool: (ToolDescriptor) -> Unit,
    onOpenRecentFile: (ImageItem) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = LocalGlassPalette.current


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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val ctx = LocalContext.current
                    var recipesExpanded by remember { mutableStateOf(false) }
                    var showRecipeDialog by remember { mutableStateOf(false) }
                    var activeRecipe by remember { mutableStateOf<SavedRecipePreset?>(null) }
                    val recipes = remember(recipesExpanded, showRecipeDialog) { if (recipesExpanded) RecipeStore.loadAll(ctx.applicationContext) else emptyList() }
                    Box {
                        GlassCircle(onClick = { recipesExpanded = true }) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "Saved Recipes",
                                modifier = Modifier.size(21.dp),
                                tint = palette.primaryInk,
                            )
                        }
                        DropdownMenu(
                            expanded = recipesExpanded,
                            onDismissRequest = { recipesExpanded = false },
                        ) {
                            Text(
                                text = "Saved Recipes",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.secondaryInk,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            )
                            recipes.forEach { r ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(r.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                            val sub = buildString {
                                                append(r.photocopyMode)
                                                if (r.targetSizeKb > 0) append(" · ≤${r.targetSizeKb} KB")
                                                if (r.autoTrimBorders) append(" · Trim")
                                            }
                                            Text(sub, fontSize = 11.sp, color = palette.secondaryInk)
                                        }
                                    },
                                    onClick = {
                                        recipesExpanded = false
                                        activeRecipe = r
                                        showRecipeDialog = true
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text("+ New Custom Recipe", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.accentSky)
                                },
                                onClick = {
                                    recipesExpanded = false
                                    activeRecipe = null
                                    showRecipeDialog = true
                                },
                            )
                        }
                        if (showRecipeDialog) {
                            RecipeRunnerDialog(
                                initialRecipe = activeRecipe,
                                onDismiss = { showRecipeDialog = false },
                                onSavedToast = { /* toast handled inside dialog status */ },
                            )
                        }
                    }
                    GlassCircle(onClick = onOpenSettings) {
                    // Clean rounded 8-tooth geometric gear icon (Flaticon setting_8591547 style)
                    androidx.compose.foundation.Canvas(modifier = Modifier.size(22.dp)) {
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val toothW = size.minDimension * 0.21f
                        val toothH = size.minDimension * 0.16f
                        val ringR = size.minDimension * 0.32f
                        val holeR = size.minDimension * 0.145f
                        val color = palette.primaryInk
                        for (i in 0 until 8) {
                            val angle = i * 45f
                            val rad = Math.toRadians(angle.toDouble())
                            val tx = cx + (ringR * 0.92f) * kotlin.math.cos(rad).toFloat()
                            val ty = cy + (ringR * 0.92f) * kotlin.math.sin(rad).toFloat()
                            drawContext.canvas.save()
                            drawContext.canvas.translate(tx, ty)
                            drawContext.canvas.rotate(angle)
                            drawRoundRect(
                                color = color,
                                topLeft = androidx.compose.ui.geometry.Offset(-toothH * 0.5f, -toothW * 0.5f),
                                size = androidx.compose.ui.geometry.Size(toothH * 1.45f, toothW),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(toothW * 0.28f, toothW * 0.28f),
                            )
                            drawContext.canvas.restore()
                        }
                        drawCircle(color = color, radius = ringR)
                        drawCircle(color = palette.background, radius = holeR)
                    }
                }
                }
            }

            Spacer(Modifier.height(10.dp))

            // -1 = Five-card Hub, 0 = Image, 1 = PDF, 2 = Cross Features, 3 = Audio, 4 = Video
            if (activeToolkitTab == -1) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        ToolkitHubCard(
                            title = "Image Toolkit",
                            countLabel = "${ToolCatalog.all.size} tools",
                            sampleTools = "Compress, Adjust, Filters, Crop, Draw, Meme, OCR Handwriting, Forms & more…",
                            icon = Icons.Rounded.PhotoLibrary,
                            onClick = { onToolkitTabChange(0) },
                        )
                    }
                    item {
                        ToolkitHubCard(
                            title = "PDF Toolkit",
                            countLabel = "${ToolCatalog.pdfTools.size} tools",
                            sampleTools = "Convert Toolkit, Reader, Merge, Split, Crop & Resize, Sign, Redact, ZIP & more…",
                            icon = Icons.Rounded.PictureAsPdf,
                            onClick = { onToolkitTabChange(1) },
                        )
                    }
                    item {
                        ToolkitHubCard(
                            title = "Cross Features",
                            countLabel = "${ToolCatalog.crossTools.size} tools",
                            sampleTools = "ZIP Archive, AES-256 Encrypt, Storage Browser, Word Count, Markdown, JSON/XML/YAML/CSV",
                            icon = Icons.Rounded.Extension,
                            onClick = { onToolkitTabChange(2) },
                        )
                    }
                    item {
                        ToolkitHubCard(
                            title = "Audio Toolkit",
                            countLabel = "${ToolCatalog.audioTools.size} tools",
                            sampleTools = "Trim/Cut/Merge, Waveform, Normalize, Convert, Mono/Stereo, High-Pass, Speed, Tags, Fade",
                            icon = Icons.Rounded.Audiotrack,
                            onClick = { onToolkitTabChange(3) },
                        )
                    }
                    item(span = { GridItemSpan(2) }) {
                        ToolkitHubCard(
                            title = "Video Toolkit",
                            countLabel = "${ToolCatalog.videoTools.size} tools",
                            sampleTools = "Trim/Cut, Edit & Join, Extract Audio, GIF Clip, Scale Down (1080/720), Speed, Aspect Ratio, Strip Metadata, Save Frame, Titles, Blur Box, Fit MB & Slideshow",
                            icon = Icons.Rounded.VideoLibrary,
                            onClick = { onToolkitTabChange(4) },
                        )
                    }
                }
            } else {
                val activeTools = when (activeToolkitTab) {
                    0 -> ToolCatalog.all
                    1 -> ToolCatalog.pdfTools
                    2 -> ToolCatalog.crossTools
                    3 -> ToolCatalog.audioTools
                    else -> ToolCatalog.videoTools
                }
                val hubTitle = when (activeToolkitTab) {
                    0 -> "Image Toolkit"
                    1 -> "PDF Toolkit"
                    2 -> "Cross Features"
                    3 -> "Audio Toolkit"
                    else -> "Video Toolkit"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlassCircle(onClick = { onToolkitTabChange(-1) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to toolkits",
                            modifier = Modifier.size(20.dp),
                            tint = palette.primaryInk,
                        )
                    }
                    Text(
                        text = hubTitle,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryInk,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "${activeTools.size} tools",
                        fontSize = 12.sp,
                        color = palette.secondaryInk,
                    )
                }

                Spacer(Modifier.height(8.dp))

                val recentSet = remember(recentToolIds) { recentToolIds.take(5).toSet() }
                val gridState = rememberLazyGridState()
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 96.dp),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(
                        items = activeTools,
                        key = { it.id },
                        span = { tool ->
                            if (tool.id == "pdf_convert") GridItemSpan(maxLineSpan) else GridItemSpan(1)
                        },
                        contentType = { if (it.id == "pdf_convert") "convert_banner" else "tool_card" },
                    ) { tool ->
                        val isRecent = tool.id in recentSet
                        val openAction = remember(tool.id, onOpenTool) { { onOpenTool(tool) } }
                        if (tool.id == "pdf_convert") {
                            ConvertToolkitBannerCard(
                                tool = tool,
                                onClick = openAction,
                            )
                        } else {
                            ToolGridCell(
                                tool = tool,
                                showRecentDot = isRecent,
                                onClick = openAction,
                            )
                        }
                    }
                }
            }
        }


    }
}

@Composable
private fun ToolkitHubCard(
    title: String,
    countLabel: String,
    sampleTools: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalGlassPalette.current
    GlassCard(
        modifier = modifier.height(175.dp),
        onClick = onClick,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            modifier = Modifier.size(34.dp),
            tint = palette.accentSky,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = palette.primaryInk,
            maxLines = 2,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = countLabel,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.accentSky,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = sampleTools,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = palette.secondaryInk,
            overflow = TextOverflow.Ellipsis,
        )
    }
}


@Composable
private fun ConvertToolkitBannerCard(
    tool: ToolDescriptor,
    onClick: () -> Unit,
) {
    val palette = LocalGlassPalette.current
    GlassCard(
        modifier = Modifier.fillMaxWidth().height(104.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SwapHoriz,
                contentDescription = tool.name,
                modifier = Modifier.size(30.dp),
                tint = palette.accentSky,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = tool.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.primaryInk,
                    maxLines = 1,
                )
                Text(
                    text = "PDF → Word (DOC/DOCX)  ·  Word → PDF  ·  PDF → PPT (PPT/PPTX)  ·  PPT → PDF  ·  PDF → Markdown  ·  Text (.txt / Paste) → PDF",
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    color = palette.secondaryInk,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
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
    val icon = remember(tool.id) { toolIconFor(tool.id) }
    GlassCard(
        modifier = Modifier.fillMaxWidth().height(104.dp),
        onClick = onClick,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Icon(
                imageVector = icon,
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
    "print_sheet" -> Icons.Rounded.ViewModule
    "pdf_toolkit" -> Icons.Rounded.PictureAsPdf
    "photocopier" -> Icons.Rounded.DocumentScanner
    "receipt_stitcher" -> Icons.Rounded.ViewStream
    "exif_inspector" -> Icons.Rounded.Info
    "target_compress" -> Icons.Rounded.Compress
    "saved_recipes" -> Icons.Rounded.AutoAwesome
    "healing_clone" -> Icons.Rounded.Healing
    "curves_split" -> Icons.Rounded.Tune
    "auto_trim" -> Icons.Rounded.Crop
    "callout_markup" -> Icons.Rounded.Edit
    "frame_studio" -> Icons.Rounded.FilterFrames
    "meme_maker" -> Icons.Rounded.TextSnippet
    "barcode_qr" -> Icons.Rounded.QrCode2
    "blank_paper" -> Icons.Rounded.NoteAdd
    "page_stamper" -> Icons.Rounded.FormatListNumbered
    "dpi_calc" -> Icons.Rounded.Straighten
    "before_after" -> Icons.Rounded.Compare
    "contact_sheet" -> Icons.Rounded.Apps
    "batch_zip" -> Icons.Rounded.FolderZip
    "book_mode" -> Icons.Rounded.MenuBook
    "retouch" -> Icons.Rounded.FaceRetouchingNatural
    "signature" -> Icons.Rounded.Draw
    "stamp_editor" -> Icons.Rounded.Approval
    "shadow_removal" -> Icons.Rounded.WbSunny
    "text_editor" -> Icons.Rounded.DriveFileRenameOutline
    "bg_removal" -> Icons.Rounded.Wallpaper
    "watermark" -> Icons.Rounded.TextFields
    "convert" -> Icons.Rounded.SwapHoriz
    "pdf_merge" -> Icons.Rounded.CallMerge
    "pdf_split" -> Icons.Rounded.CallSplit
    "pdf_organize" -> Icons.Rounded.Reorder
    "pdf_rotate" -> Icons.Rounded.RotateRight
    "pdf_remove_pages" -> Icons.Rounded.DeleteSweep
    "pdf_extract_pages" -> Icons.Rounded.FileCopy
    "pdf_compress" -> Icons.Rounded.Compress
    "pdf_grayscale" -> Icons.Rounded.FilterBAndW
    "pdf_to_images" -> Icons.Rounded.Collections
    "img_to_pdf" -> Icons.Rounded.PictureAsPdf
    "pdf_sign" -> Icons.Rounded.Draw
    "pdf_watermark" -> Icons.Rounded.TextFields
    "pdf_page_numbers" -> Icons.Rounded.FormatListNumbered
    "pdf_crop" -> Icons.Rounded.Crop
    "pdf_redact" -> Icons.Rounded.VisibilityOff
    "pdf_ocr" -> Icons.Rounded.DocumentScanner
    "pdf_viewer" -> Icons.Rounded.Visibility
    "pdf_repair" -> Icons.Rounded.Build
    "pdf_convert" -> Icons.Rounded.SwapHoriz
    "pdf_protect" -> Icons.Rounded.Lock
    "pdf_forms" -> Icons.Rounded.Assignment
    "img_forms" -> Icons.Rounded.Assignment
    "pdf_zip" -> Icons.Rounded.FolderZip
    "cross_zip" -> Icons.Rounded.FolderZip
    "cross_encrypt" -> Icons.Rounded.EnhancedEncryption
    "cross_storage" -> Icons.Rounded.FolderOpen
    "cross_word_count" -> Icons.Rounded.TextFormat
    "cross_markdown" -> Icons.Rounded.Description
    "cross_data_tools" -> Icons.Rounded.Code
    "audio_trim_merge" -> Icons.Rounded.ContentCut
    "audio_normalize" -> Icons.Rounded.VolumeUp
    "audio_convert" -> Icons.Rounded.SwapHoriz
    "audio_channels" -> Icons.Rounded.GraphicEq
    "audio_highpass" -> Icons.Rounded.Tune
    "audio_speed" -> Icons.Rounded.Speed
    "audio_compress" -> Icons.Rounded.Compress
    "audio_tags" -> Icons.Rounded.Album
    "audio_fade" -> Icons.Rounded.GraphicEq
    "video_trim_cut" -> Icons.Rounded.ContentCut
    "video_edit_join" -> Icons.Rounded.MovieFilter
    "video_extract_audio" -> Icons.Rounded.Audiotrack
    "video_gif_webp" -> Icons.Rounded.GifBox
    "video_scale_down" -> Icons.Rounded.FitScreen
    "video_speed" -> Icons.Rounded.Speed
    "video_aspect" -> Icons.Rounded.AspectRatio
    "video_strip_meta" -> Icons.Rounded.VisibilityOff
    "video_save_frame" -> Icons.Rounded.Image
    "video_titles" -> Icons.Rounded.Subtitles
    "video_blur_box" -> Icons.Rounded.BlurOn
    "video_compress" -> Icons.Rounded.Compress
    "video_slideshow" -> Icons.Rounded.Slideshow
    else -> Icons.Rounded.Image
}
