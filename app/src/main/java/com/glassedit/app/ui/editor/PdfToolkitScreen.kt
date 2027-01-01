package com.glassedit.app.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.data.imageio.ImageIO
import com.glassedit.app.processing.utility.PdfOverlayItem
import com.glassedit.app.processing.utility.PdfPageRef
import com.glassedit.app.processing.utility.PdfToolkitProcessor
import com.glassedit.app.ui.glass.GlassCard
import com.glassedit.app.ui.ScrollablePillRow
import com.glassedit.app.ui.glass.GlassPill
import com.glassedit.app.ui.theme.LocalGlassPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val stampColorOptions = listOf(
    0xFF1E3A8A.toInt() to "Ink Blue",
    0xFFB91C1C.toInt() to "Red",
    0xFF111827.toInt() to "Black",
    0xFF047857.toInt() to "Green",
    0xFF6D28D9.toInt() to "Purple",
)

@Composable
internal fun androidx.compose.foundation.layout.ColumnScope.PdfToolkitWorkspace(
    pages: MutableList<PdfPageRef>,
    overlaysByPageId: MutableMap<String, List<PdfOverlayItem>>,
    isBusy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onToast: (String) -> Unit,
    onExportMerged: () -> Unit,
    onExportSplit: () -> Unit,
    onExportPngs: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalGlassPalette.current

    var activeIndex by remember { mutableIntStateOf(0) }
    var activePageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewLoading by remember { mutableStateOf(false) }
    var stampText by remember { mutableStateOf("SIGNED") }
    var stampColor by remember { mutableIntStateOf(0xFF1E3A8A.toInt()) }
    var overlayVersion by remember { mutableIntStateOf(0) }

    // Zoom & pan for inspecting the active PDF page accurately
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    // Safe index clamping whenever pages change
    LaunchedEffect(pages.size) {
        if (pages.isEmpty()) {
            activeIndex = 0
            activePageBitmap = null
        } else if (activeIndex >= pages.size) {
            activeIndex = pages.lastIndex
        }
    }

    val activePage = pages.getOrNull(activeIndex)
    val activeOverlays = activePage?.let { overlaysByPageId[it.id].orEmpty() }.orEmpty()
    val selectedOverlay = activeOverlays.lastOrNull()

    // Re-render preview whenever active page, its rotation, or its overlays change
    LaunchedEffect(activePage?.id, activePage?.rotationDeg, overlayVersion) {
        val page = activePage ?: run {
            activePageBitmap = null
            return@LaunchedEffect
        }
        previewLoading = true
        try {
            val rendered = PdfToolkitProcessor.renderPageBitmap(
                ref = page,
                maxEdge = 1100,
                overlays = overlaysByPageId[page.id].orEmpty(),
                forPrint = false,
            )
            val prev = activePageBitmap
            activePageBitmap = rendered
            if (prev != null && prev !== rendered && !prev.isRecycled) {
                prev.recycle()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            onToast("Could not render page: ${t.message ?: "Error"}")
        } finally {
            previewLoading = false
        }
    }

    // Recycle temporary preview bitmap when leaving screen
    DisposableEffect(Unit) {
        onDispose {
            val prev = activePageBitmap
            activePageBitmap = null
            if (prev != null && !prev.isRecycled) prev.recycle()
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            onBusyChange(true)
            var addedCount = 0
            try {
                uris.forEach { uri ->
                    val name = queryFileName(context, uri)
                    val imported = PdfToolkitProcessor.importPdf(context, uri, name)
                    pages.addAll(imported)
                    addedCount += imported.size
                }
                if (addedCount > 0) {
                    onToast("Added $addedCount page(s) from ${uris.size} PDF(s)")
                } else {
                    onToast("No pages found in selected PDF")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                onToast("PDF import failed: ${t.message ?: "Unknown error"}")
            } finally {
                onBusyChange(false)
            }
        }
    }

    val stampImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val page = activePage ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            onBusyChange(true)
            try {
                val bmp = ImageIO.decodePreview(context.applicationContext.contentResolver, uri, maxEdge = 900)
                val list = overlaysByPageId[page.id].orEmpty().toMutableList()
                list.add(PdfOverlayItem(isImage = true, bitmap = bmp, normX = 0.5f, normY = 0.80f, scale = 0.30f, opacity = 1f))
                overlaysByPageId[page.id] = list
                overlayVersion++
                onToast("Added image stamp/signature — drag to position")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                onToast("Could not load stamp image: ${t.message ?: "Error"}")
            } finally {
                onBusyChange(false)
            }
        }
    }

    // Pinned page preview at top so it stays visible while scrolling tools below
    var previewBoxSize by remember { mutableStateOf(IntSize.Zero) }
    val pageAspect = remember(activePage?.widthPt, activePage?.heightPt, activePage?.rotationDeg) {
        if (activePage == null) 210f / 297f
        else {
            val rot = ((activePage.rotationDeg % 360) + 360) % 360
            val w = if (rot == 90 || rot == 270) activePage.heightPt else activePage.widthPt
            val h = if (rot == 90 || rot == 270) activePage.widthPt else activePage.heightPt
            (w.coerceAtLeast(1).toFloat() / h.coerceAtLeast(1).toFloat()).coerceIn(0.45f, 2.2f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(290.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF1A1D24))
            .border(1.dp, palette.edgeHighlight, RoundedCornerShape(20.dp))
            .onSizeChanged { previewBoxSize = it }
            .pointerInput(activePage?.id, activeOverlays.size) {
                if (activeOverlays.isNotEmpty()) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val page = activePage ?: return@detectDragGestures
                        val bw = previewBoxSize.width.coerceAtLeast(1).toFloat()
                        val bh = previewBoxSize.height.coerceAtLeast(1).toFloat()
                        val list = overlaysByPageId[page.id].orEmpty().toMutableList()
                        val last = list.lastOrNull() ?: return@detectDragGestures
                        list[list.lastIndex] = last.copy(
                            normX = (last.normX + dragAmount.x / (bw * zoomScale)).coerceIn(0.04f, 0.96f),
                            normY = (last.normY + dragAmount.y / (bh * zoomScale)).coerceIn(0.04f, 0.96f),
                        )
                        overlaysByPageId[page.id] = list
                        overlayVersion++
                    }
                } else {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextZoom = (zoomScale * zoom).coerceIn(1f, 4f)
                        zoomScale = nextZoom
                        panOffset = if (nextZoom <= 1.01f) Offset.Zero else panOffset + pan
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (activePage == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(20.dp),
            ) {
                Text(
                    "Import one or more PDFs to merge, reorder, rotate, split, export PNGs, or sign & stamp offline.",
                    color = Color(0xFFE5E7EB),
                    fontSize = 13.sp,
                )
                GlassPill(
                    text = "Import PDF(s)",
                    accented = true,
                    onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                )
            }
        } else {
            val bmp = activePageBitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = remember(bmp) { bmp.asImageBitmap() },
                    contentDescription = "PDF page preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        },
                )
            }
            if (previewLoading) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), color = palette.accentSky)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.58f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    "Page ${activeIndex + 1}/${pages.size} • ${activePage.widthPt}×${activePage.heightPt}pt",
                    color = Color.White,
                    fontSize = 11.sp,
                )
            }
            if (zoomScale > 1.05f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .clickable {
                            zoomScale = 1f
                            panOffset = Offset.Zero
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("Reset ${String.format("%.1f", zoomScale)}×", color = Color.White, fontSize = 11.sp)
                }
            }
        }
    }

    Spacer(Modifier.height(10.dp))

    // Scrollable controls below the pinned preview
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("PDF Pages (${pages.count { it.selected }}/${pages.size} selected)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                ScrollablePillRow {
                    GlassPill(
                        text = "+ Add PDF(s)",
                        accented = true,
                        onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                    )
                    GlassPill(
                        text = "Select All",
                        accented = false,
                        enabled = pages.isNotEmpty(),
                        onClick = {
                            for (i in pages.indices) pages[i] = pages[i].copy(selected = true)
                        },
                    )
                    GlassPill(
                        text = "Invert",
                        accented = false,
                        enabled = pages.isNotEmpty(),
                        onClick = {
                            for (i in pages.indices) pages[i] = pages[i].copy(selected = !pages[i].selected)
                        },
                    )
                    GlassPill(
                        text = "Clear All",
                        accented = false,
                        enabled = pages.isNotEmpty(),
                        onClick = {
                            val files = pages.map { it.tempFile }.toSet()
                            pages.forEach { if (!it.thumb.isRecycled) it.thumb.recycle() }
                            pages.clear()
                            overlaysByPageId.clear()
                            PdfToolkitProcessor.cleanupTempFiles(files)
                            activeIndex = 0
                            overlayVersion++
                            onToast("Cleared all PDF pages")
                        },
                    )
                }

                if (pages.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pages.forEachIndexed { idx, p ->
                            val isActive = idx == activeIndex
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(74.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isActive) palette.accentSky.copy(alpha = 0.2f) else Color.Transparent)
                                    .border(
                                        width = if (isActive) 2.dp else 1.dp,
                                        color = if (isActive) palette.accentSky else palette.edgeHighlight,
                                        shape = RoundedCornerShape(12.dp),
                                    )
                                    .clickable { activeIndex = idx }
                                    .padding(4.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.74f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.White),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (!p.thumb.isRecycled) {
                                        Image(
                                            bitmap = remember(p.thumb) { p.thumb.asImageBitmap() },
                                            contentDescription = "Page ${idx + 1}",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer { rotationZ = p.rotationDeg.toFloat() },
                                        )
                                    }
                                    Checkbox(
                                        checked = p.selected,
                                        onCheckedChange = { checked ->
                                            pages[idx] = p.copy(selected = checked)
                                        },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(22.dp),
                                    )
                                }
                                Text(
                                    "P${idx + 1}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.primaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    ScrollablePillRow {
                        GlassPill(
                            text = "← Move Left",
                            accented = false,
                            enabled = activeIndex > 0,
                            onClick = {
                                val item = pages.removeAt(activeIndex)
                                pages.add(activeIndex - 1, item)
                                activeIndex--
                            },
                        )
                        GlassPill(
                            text = "Move Right →",
                            accented = false,
                            enabled = activeIndex < pages.lastIndex,
                            onClick = {
                                val item = pages.removeAt(activeIndex)
                                pages.add(activeIndex + 1, item)
                                activeIndex++
                            },
                        )
                        GlassPill(
                            text = "Rotate 90°",
                            accented = false,
                            enabled = activePage != null,
                            onClick = {
                                val p = activePage ?: return@GlassPill
                                pages[activeIndex] = p.copy(rotationDeg = (p.rotationDeg + 90) % 360)
                            },
                        )
                        GlassPill(
                            text = "Delete Page",
                            accented = false,
                            enabled = activePage != null,
                            onClick = {
                                val removed = pages.removeAt(activeIndex)
                                overlaysByPageId.remove(removed.id)
                                val stillUsed = pages.any { it.tempFile == removed.tempFile }
                                if (!stillUsed) PdfToolkitProcessor.cleanupTempFiles(listOf(removed.tempFile))
                                if (!removed.thumb.isRecycled) removed.thumb.recycle()
                                if (activeIndex >= pages.size) activeIndex = (pages.size - 1).coerceAtLeast(0)
                            },
                        )
                    }
                }
            }
        }

        if (activePage != null) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sign & Stamp Overlay (Active Page)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    Text("Drag directly on the preview above to reposition the latest stamp or signature.", fontSize = 11.sp, color = palette.secondaryInk)
                    ScrollablePillRow {
                        GlassPill(
                            text = "+ Image Sig/Stamp",
                            accented = false,
                            onClick = { stampImagePicker.launch("image/*") },
                        )
                        listOf("SIGNED", "APPROVED", "COPY", "PAID").forEach { preset ->
                            GlassPill(
                                text = preset,
                                accented = stampText == preset,
                                onClick = { stampText = preset },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = stampText,
                        onValueChange = { stampText = it.take(32) },
                        label = { Text("Stamp text") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        stampColorOptions.forEach { (argb, _) ->
                            val selected = stampColor == argb
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else palette.edgeHighlight, CircleShape)
                                    .clickable { stampColor = argb },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        GlassPill(
                            text = "+ Add Text Stamp",
                            accented = true,
                            enabled = stampText.isNotBlank(),
                            onClick = {
                                val page = activePage
                                val list = overlaysByPageId[page.id].orEmpty().toMutableList()
                                list.add(
                                    PdfOverlayItem(
                                        isImage = false,
                                        text = stampText.trim(),
                                        colorArgb = stampColor,
                                        normX = 0.5f,
                                        normY = 0.80f,
                                        scale = 0.34f,
                                        opacity = 0.92f,
                                    )
                                )
                                overlaysByPageId[page.id] = list
                                overlayVersion++
                                onToast("Added stamp — drag on preview to place")
                            },
                        )
                    }

                    if (selectedOverlay != null) {
                        Text("Overlay Size (${(selectedOverlay.scale * 100).toInt()}%)", fontSize = 11.sp, color = palette.secondaryInk)
                        Slider(
                            value = selectedOverlay.scale,
                            onValueChange = { v ->
                                val list = overlaysByPageId[activePage.id].orEmpty().toMutableList()
                                if (list.isNotEmpty()) {
                                    list[list.lastIndex] = list.last().copy(scale = v)
                                    overlaysByPageId[activePage.id] = list
                                    overlayVersion++
                                }
                            },
                            valueRange = 0.08f..0.85f,
                        )
                        Text("Overlay Opacity (${(selectedOverlay.opacity * 100).toInt()}%)", fontSize = 11.sp, color = palette.secondaryInk)
                        Slider(
                            value = selectedOverlay.opacity,
                            onValueChange = { v ->
                                val list = overlaysByPageId[activePage.id].orEmpty().toMutableList()
                                if (list.isNotEmpty()) {
                                    list[list.lastIndex] = list.last().copy(opacity = v)
                                    overlaysByPageId[activePage.id] = list
                                    overlayVersion++
                                }
                            },
                            valueRange = 0.15f..1.0f,
                        )
                        GlassPill(
                            text = "Remove Last Overlay",
                            accented = false,
                            onClick = {
                                val list = overlaysByPageId[activePage.id].orEmpty().toMutableList()
                                if (list.isNotEmpty()) {
                                    list.removeAt(list.lastIndex)
                                    overlaysByPageId[activePage.id] = list
                                    overlayVersion++
                                }
                            },
                        )
                    }
                }
            }

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Export Selected Pages", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    ScrollablePillRow {
                        GlassPill(
                            text = "Save Merged PDF",
                            accented = true,
                            enabled = !isBusy && pages.any { it.selected },
                            onClick = onExportMerged,
                        )
                        GlassPill(
                            text = "Split to Separate PDFs",
                            accented = false,
                            enabled = !isBusy && pages.any { it.selected },
                            onClick = onExportSplit,
                        )
                        GlassPill(
                            text = "Export Pages as PNG",
                            accented = false,
                            enabled = !isBusy && pages.any { it.selected },
                            onClick = onExportPngs,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

private fun queryFileName(context: Context, uri: Uri): String {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: "document.pdf"
    } catch (_: Throwable) {
        "document.pdf"
    }
}
