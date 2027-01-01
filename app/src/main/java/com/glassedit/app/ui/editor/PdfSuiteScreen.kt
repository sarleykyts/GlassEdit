package com.glassedit.app.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.data.imageio.ImageIO
import com.glassedit.app.processing.ai.OcrEngine
import com.glassedit.app.processing.utility.PdfCompressLevel
import com.glassedit.app.processing.utility.PdfCropMargins
import com.glassedit.app.processing.utility.PdfNumberPosition
import com.glassedit.app.processing.utility.PdfPageNumberConfig
import com.glassedit.app.processing.utility.PdfPageRef
import com.glassedit.app.processing.utility.PdfPageSizePreset
import com.glassedit.app.processing.utility.PdfSuiteProcessor
import com.glassedit.app.processing.utility.PdfToolkitProcessor
import com.glassedit.app.processing.utility.PdfWatermarkConfig
import com.glassedit.app.ui.ScrollablePillRow
import com.glassedit.app.ui.glass.GlassCard
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.domain.usecase.OutputPathProvider
import com.glassedit.domain.usecase.SaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

val PDF_SUITE_TOOL_IDS: Set<String> = setOf(
    "pdf_merge",
    "pdf_split",
    "pdf_organize",
    "pdf_rotate",
    "pdf_remove_pages",
    "pdf_extract_pages",
    "pdf_compress",
    "pdf_grayscale",
    "pdf_to_images",
    "img_to_pdf",
    "pdf_sign",
    "pdf_watermark",
    "pdf_page_numbers",
    "pdf_crop",
    "pdf_redact",
    "pdf_ocr",
    "pdf_viewer",
    "pdf_repair",
)

private data class SigStroke(
    val points: List<Offset>,
    val color: Int,
    val widthPx: Float,
)

@Composable
internal fun ColumnScope.PdfSuiteWorkspace(
    toolId: String,
    outputProvider: OutputPathProvider,
    isBusy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalGlassPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val pages = remember(toolId) { mutableStateListOf<PdfPageRef>() }
    val tempFiles = remember(toolId) { mutableStateListOf<File>() }
    var activeIndex by remember(toolId) { mutableIntStateOf(0) }
    var previewBmp by remember(toolId) { mutableStateOf<Bitmap?>(null) }

    // Common UI state
    var exportName by remember(toolId) { mutableStateOf("") }
    var zoomScale by remember(toolId) { mutableFloatStateOf(1f) }
    var panOffset by remember(toolId) { mutableStateOf(Offset.Zero) }

    // Tool-specific states
    var rangeText by remember(toolId) { mutableStateOf("") }
    var compressLevel by remember(toolId) { mutableStateOf(PdfCompressLevel.BALANCED) }
    var grayscaleEnabled by remember(toolId) { mutableStateOf(toolId == "pdf_grayscale") }
    var invertColors by remember(toolId) { mutableStateOf(false) }
    var exportAsJpeg by remember(toolId) { mutableStateOf(true) }
    var imgExportEdge by remember(toolId) { mutableIntStateOf(1600) }

    // Image to PDF state
    val pickedImages = remember(toolId) { mutableStateListOf<Bitmap>() }
    var pagePreset by remember(toolId) { mutableStateOf(PdfPageSizePreset.A4) }
    var marginMm by remember(toolId) { mutableFloatStateOf(8f) }

    // Watermark state
    var wmText by remember(toolId) { mutableStateOf("CONFIDENTIAL") }
    var wmAlpha by remember(toolId) { mutableFloatStateOf(0.28f) }
    var wmScale by remember(toolId) { mutableFloatStateOf(1.0f) }
    var wmDiagonal by remember(toolId) { mutableStateOf(true) }
    var wmTiled by remember(toolId) { mutableStateOf(false) }
    var wmColor by remember(toolId) { mutableIntStateOf(AndroidColor.rgb(120, 120, 130)) }

    // Page numbers state
    var numFormat by remember(toolId) { mutableStateOf("Page {n} of {total}") }
    var headerText by remember(toolId) { mutableStateOf("") }
    var footerText by remember(toolId) { mutableStateOf("") }
    var numPosition by remember(toolId) { mutableStateOf(PdfNumberPosition.BOTTOM_CENTER) }
    var numFontPt by remember(toolId) { mutableFloatStateOf(11f) }

    // Crop margins state
    var cropLeft by remember(toolId) { mutableFloatStateOf(0f) }
    var cropTop by remember(toolId) { mutableFloatStateOf(0f) }
    var cropRight by remember(toolId) { mutableFloatStateOf(0f) }
    var cropBottom by remember(toolId) { mutableFloatStateOf(0f) }

    // Signature state
    val sigStrokes = remember(toolId) { mutableStateListOf<SigStroke>() }
    val sigActivePts = remember(toolId) { mutableStateListOf<Offset>() }
    var sigColor by remember(toolId) { mutableIntStateOf(AndroidColor.rgb(20, 40, 120)) }
    var sigThickness by remember(toolId) { mutableFloatStateOf(6f) }
    var sigNormX by remember(toolId) { mutableFloatStateOf(0.72f) }
    var sigNormY by remember(toolId) { mutableFloatStateOf(0.84f) }
    var sigScale by remember(toolId) { mutableFloatStateOf(0.26f) }
    var sigAllPages by remember(toolId) { mutableStateOf(false) }
    var sigPadWidth by remember(toolId) { mutableIntStateOf(600) }
    var sigPadHeight by remember(toolId) { mutableIntStateOf(220) }

    // Redaction state
    val redactionBoxes = remember(toolId) { mutableStateListOf<RectF>() }
    var redactStart by remember(toolId) { mutableStateOf<Offset?>(null) }
    var redactEnd by remember(toolId) { mutableStateOf<Offset?>(null) }
    var redactAllPages by remember(toolId) { mutableStateOf(false) }

    // OCR state
    var ocrText by remember(toolId) { mutableStateOf("") }
    var ocrRunning by remember(toolId) { mutableStateOf(false) }

    // Repair state
    var repairHighRes by remember(toolId) { mutableStateOf(true) }

    // Strict lifecycle cleanup of temp files and bitmaps
    DisposableEffect(toolId) {
        onDispose {
            previewBmp = null
            pages.clear()
            pickedImages.clear()
            PdfToolkitProcessor.cleanupTempFiles(tempFiles.toList())
        }
    }

    val safeActiveIndex = if (pages.isEmpty()) 0 else activeIndex.coerceIn(0, pages.lastIndex)
    val currentRef = pages.getOrNull(safeActiveIndex)

    // Render live page preview debounced for zero-lag slider interaction
    LaunchedEffect(
        currentRef?.id,
        currentRef?.rotationDeg,
        grayscaleEnabled,
        invertColors,
        cropLeft,
        cropTop,
        cropRight,
        cropBottom,
    ) {
        val ref = currentRef ?: run {
            previewBmp = null
            return@LaunchedEffect
        }
        delay(50)
        try {
            val cropCfg = if (toolId == "pdf_crop") {
                PdfCropMargins(cropLeft, cropTop, cropRight, cropBottom)
            } else null
            val rendered = PdfSuiteProcessor.renderPage(
                ref = ref,
                maxEdge = 1100,
                grayscale = grayscaleEnabled,
                invertColors = invertColors,
                crop = cropCfg,
                forPrint = false,
            )
            previewBmp = rendered
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            onToast("Preview failed: ${t.message ?: "unknown"}")
        }
    }

    fun resolvedName(defaultPrefix: String, ext: String): String {
        val raw = exportName.trim()
            .replace("..", "_")
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .trimStart('.')
        return if (raw.isNotEmpty()) {
            if (raw.endsWith(".$ext", ignoreCase = true)) raw else "$raw.$ext"
        } else {
            "${defaultPrefix}_${System.currentTimeMillis()}.$ext"
        }
    }

    suspend fun saveResult(fileName: String, mime: String, bytes: ByteArray) {
        when (val res = outputProvider.writeBytes(fileName, mime, bytes)) {
            is SaveResult.Success -> onToast("Saved ${res.finalFileName} to ${outputProvider.displayPath}")
            is SaveResult.Failure -> onToast("Save failed: ${res.reason}")
        }
    }

    fun renderSignatureBitmap(): Bitmap? {
        if (sigStrokes.isEmpty()) return null
        val w = sigPadWidth.coerceAtLeast(240)
        val h = sigPadHeight.coerceAtLeast(100)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = AndroidCanvas(bmp)
        c.drawColor(AndroidColor.TRANSPARENT)
        sigStrokes.forEach { st ->
            if (st.points.size < 2) return@forEach
            val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                color = st.color
                style = AndroidPaint.Style.STROKE
                strokeWidth = st.widthPx
                strokeCap = AndroidPaint.Cap.ROUND
                strokeJoin = AndroidPaint.Join.ROUND
            }
            val path = AndroidPath().apply {
                moveTo(st.points.first().x, st.points.first().y)
                for (i in 1 until st.points.size) {
                    lineTo(st.points[i].x, st.points[i].y)
                }
            }
            c.drawPath(path, p)
        }
        return bmp
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            onBusyChange(true)
            var added = 0
            try {
                uris.forEach { uri ->
                    val name = queryPdfName(ctx, uri)
                    val imported = PdfSuiteProcessor.importPdf(ctx, uri, name)
                    if (imported.isNotEmpty()) {
                        tempFiles.add(imported.first().tempFile)
                        pages.addAll(imported)
                        added += imported.size
                    }
                }
                if (added > 0) {
                    onToast("Loaded $added page(s)")
                    if (activeIndex !in pages.indices) activeIndex = 0
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                onToast("Could not open PDF: ${t.message ?: "unknown"}")
            } finally {
                onBusyChange(false)
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            onBusyChange(true)
            var loaded = 0
            try {
                uris.forEach { uri ->
                    val bmp = ImageIO.decodePreview(ctx.contentResolver, uri, maxEdge = 1600)
                    pickedImages.add(bmp)
                    loaded++
                }
                if (loaded > 0) onToast("Added $loaded image(s)")
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                onToast("Image load failed: ${t.message ?: "unknown"}")
            } finally {
                onBusyChange(false)
            }
        }
    }

    // ─── PINNED NON-SCROLLING LIVE PREVIEW ───
    if (toolId == "img_to_pdf") {
        val activeImg = pickedImages.firstOrNull()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.cardTint.copy(alpha = 0.5f))
                .border(1.dp, palette.edgeHighlight, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (activeImg != null && !activeImg.isRecycled) {
                val imgBmp = remember(activeImg) { activeImg.asImageBitmap() }
                Image(
                    bitmap = imgBmp,
                    contentDescription = "First page preview",
                    modifier = Modifier.fillMaxSize().padding(10.dp),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Text("Tap Pick Images below to build your PDF", fontSize = 13.sp, color = palette.secondaryInk)
            }
        }
    } else {
        val pv = previewBmp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (toolId == "pdf_viewer") 360.dp else 230.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.cardTint.copy(alpha = 0.5f))
                .border(1.dp, palette.edgeHighlight, RoundedCornerShape(16.dp))
                .pointerInput(toolId, pv) {
                    if (toolId == "pdf_redact" && pv != null) {
                        detectDragGestures(
                            onDragStart = { start ->
                                redactStart = start
                                redactEnd = start
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                redactEnd = change.position
                            },
                            onDragEnd = {
                                val s = redactStart
                                val e = redactEnd
                                if (s != null && e != null && size.width > 0 && size.height > 0) {
                                    val pad = 6.dp.toPx()
                                    val availW = (size.width - pad * 2f).coerceAtLeast(1f)
                                    val availH = (size.height - pad * 2f).coerceAtLeast(1f)
                                    val sc = minOf(availW / pv.width.coerceAtLeast(1), availH / pv.height.coerceAtLeast(1))
                                    val drawW = pv.width * sc
                                    val drawH = pv.height * sc
                                    val ox = (size.width - drawW) * 0.5f
                                    val oy = (size.height - drawH) * 0.5f
                                    val l = ((minOf(s.x, e.x) - ox) / drawW).coerceIn(0f, 1f)
                                    val t = ((minOf(s.y, e.y) - oy) / drawH).coerceIn(0f, 1f)
                                    val r = ((maxOf(s.x, e.x) - ox) / drawW).coerceIn(0f, 1f)
                                    val b = ((maxOf(s.y, e.y) - oy) / drawH).coerceIn(0f, 1f)
                                    if (r - l > 0.02f && b - t > 0.02f) {
                                        redactionBoxes.add(RectF(l, t, r, b))
                                    }
                                }
                                redactStart = null
                                redactEnd = null
                            },
                            onDragCancel = {
                                redactStart = null
                                redactEnd = null
                            },
                        )
                    } else {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val next = (zoomScale * zoom).coerceIn(1f, 4f)
                            zoomScale = next
                            panOffset = if (next > 1.02f) {
                                Offset(
                                    (panOffset.x + pan.x).coerceIn(-450f * (next - 1f), 450f * (next - 1f)),
                                    (panOffset.y + pan.y).coerceIn(-450f * (next - 1f), 450f * (next - 1f)),
                                )
                            } else Offset.Zero
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (pv != null && !pv.isRecycled) {
                val imgBmp = remember(pv) { pv.asImageBitmap() }
                Image(
                    bitmap = imgBmp,
                    contentDescription = "PDF page preview",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp)
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        },
                    contentScale = ContentScale.Fit,
                )
                if (toolId == "pdf_redact") {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val pad = 6.dp.toPx()
                        val availW = (size.width - pad * 2f).coerceAtLeast(1f)
                        val availH = (size.height - pad * 2f).coerceAtLeast(1f)
                        val sc = minOf(availW / pv.width.coerceAtLeast(1), availH / pv.height.coerceAtLeast(1))
                        val drawW = pv.width * sc
                        val drawH = pv.height * sc
                        val ox = (size.width - drawW) * 0.5f
                        val oy = (size.height - drawH) * 0.5f
                        redactionBoxes.forEach { nr ->
                            drawRect(
                                color = Color.Black,
                                topLeft = Offset(ox + nr.left * drawW, oy + nr.top * drawH),
                                size = Size((nr.right - nr.left) * drawW, (nr.bottom - nr.top) * drawH),
                            )
                        }
                        val s = redactStart
                        val e = redactEnd
                        if (s != null && e != null) {
                            drawRect(
                                color = Color.Red.copy(alpha = 0.45f),
                                topLeft = Offset(minOf(s.x, e.x), minOf(s.y, e.y)),
                                size = Size(kotlin.math.abs(e.x - s.x), kotlin.math.abs(e.y - s.y)),
                            )
                        }
                    }
                }
                if (toolId == "pdf_sign" && sigStrokes.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "Signature positioned (${(sigNormX * 100).toInt()}%, ${(sigNormY * 100).toInt()}%)",
                            color = Color.White,
                            fontSize = 10.sp,
                        )
                    }
                }
            } else {
                Text(
                    text = if (isBusy) "Loading PDF..." else "Tap Add PDF below to get started",
                    fontSize = 13.sp,
                    color = palette.secondaryInk,
                )
            }
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(32.dp), color = palette.accentSky)
            }
        }
    }

    Spacer(Modifier.height(8.dp))

    // ─── SCROLLABLE CONTROLS BELOW PINNED PREVIEW ───
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (toolId != "img_to_pdf" && pages.isNotEmpty()) {
            // Zoom & Page Navigation Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassChip(label = "Prev", selected = false, onClick = { if (safeActiveIndex > 0) activeIndex = safeActiveIndex - 1 })
                Text(
                    text = "Page ${safeActiveIndex + 1}/${pages.size}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.primaryInk,
                )
                GlassChip(label = "Next", selected = false, onClick = { if (safeActiveIndex < pages.lastIndex) activeIndex = safeActiveIndex + 1 })
                if (toolId != "pdf_redact") {
                    Spacer(Modifier.weight(1f))
                    Text("${String.format("%.1f", zoomScale)}×", fontSize = 11.sp, color = palette.secondaryInk)
                    GlassChip(label = "1×", selected = zoomScale <= 1.05f, onClick = { zoomScale = 1f; panOffset = Offset.Zero })
                }
            }
            if (toolId != "pdf_redact") {
                Slider(
                    value = zoomScale,
                    onValueChange = {
                        zoomScale = it
                        if (it <= 1.02f) panOffset = Offset.Zero
                    },
                    valueRange = 1f..4f,
                )
            }

            // Thumbnail Strip
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(pages, key = { _, item -> item.id }) { idx, ref ->
                    val isSelected = idx == safeActiveIndex
                    val thumbImg = remember(ref.thumb) { ref.thumb.asImageBitmap() }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(74.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) palette.accentSky else if (!ref.selected) Color(0xFFE53935) else palette.edgeHighlight,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .background(if (ref.selected) palette.cardTint.copy(alpha = 0.6f) else Color(0x33E53935))
                            .clickable { activeIndex = idx }
                            .padding(4.dp),
                    ) {
                        Image(
                            bitmap = thumbImg,
                            contentDescription = "Page ${idx + 1}",
                            modifier = Modifier
                                .size(width = 58.dp, height = 74.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .graphicsLayer { rotationZ = ref.rotationDeg.toFloat() },
                            contentScale = ContentScale.Fit,
                        )
                        Text(
                            text = "${idx + 1}${if (ref.rotationDeg != 0) " · ${ref.rotationDeg}°" else ""}",
                            fontSize = 10.sp,
                            color = palette.primaryInk,
                            maxLines = 1,
                        )
                        if (toolId == "pdf_remove_pages" || toolId == "pdf_extract_pages" || toolId == "pdf_organize") {
                            Text(
                                text = if (ref.selected) "Keep" else "Drop",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (ref.selected) palette.accentSky else Color(0xFFE53935),
                                modifier = Modifier.clickable {
                                    pages[idx] = ref.copy(selected = !ref.selected)
                                },
                            )
                        }
                    }
                }
            }
        }

        // Source Picker Row
        if (toolId != "img_to_pdf") {
            ScrollablePillRow {
                GlassChip(
                    label = if (pages.isEmpty()) "Add PDF(s)" else "Add More PDFs",
                    selected = true,
                    onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                )
                if (pages.isNotEmpty()) {
                    GlassChip(
                        label = "Clear All",
                        selected = false,
                        onClick = {
                            pages.clear()
                            activeIndex = 0
                            redactionBoxes.clear()
                            ocrText = ""
                        },
                    )
                }
            }
        }

        // Optional Rename Output File
        if (toolId != "pdf_viewer") {
            OutlinedTextField(
                value = exportName,
                onValueChange = { exportName = it },
                label = { Text("Rename export file (optional)", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // ─── TOOL-SPECIFIC CONTROLS ───
        when (toolId) {
            "pdf_merge" -> {
                Text(
                    "Add 2 or more PDFs above, reorder with Move Left/Right if needed, then export one merged PDF.",
                    fontSize = 12.sp,
                    color = palette.secondaryInk,
                )
                if (pages.size >= 2) {
                    ScrollablePillRow {
                        GlassChip(
                            label = "Move Left",
                            selected = false,
                            onClick = {
                                if (safeActiveIndex > 0) {
                                    val item = pages.removeAt(safeActiveIndex)
                                    pages.add(safeActiveIndex - 1, item)
                                    activeIndex = safeActiveIndex - 1
                                }
                            },
                        )
                        GlassChip(
                            label = "Move Right",
                            selected = false,
                            onClick = {
                                if (safeActiveIndex < pages.lastIndex) {
                                    val item = pages.removeAt(safeActiveIndex)
                                    pages.add(safeActiveIndex + 1, item)
                                    activeIndex = safeActiveIndex + 1
                                }
                            },
                        )
                    }
                }
                GlassChip(
                    label = "Export Merged PDF (${pages.size} pages)",
                    selected = pages.isNotEmpty(),
                    onClick = {
                        if (pages.isEmpty()) { onToast("Add at least one PDF first"); return@GlassChip }
                        if (isBusy) return@GlassChip
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(pages.toList())
                                saveResult(resolvedName("Croply_Merged", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Merge failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    },
                )
            }

            "pdf_split" -> {
                OutlinedTextField(
                    value = rangeText,
                    onValueChange = { rangeText = it },
                    label = { Text("Page range (e.g. 1-3, 5) — blank = all", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ScrollablePillRow {
                    GlassChip(
                        label = "Export Range PDF",
                        selected = pages.isNotEmpty(),
                        onClick = {
                            if (pages.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                            val idxs = PdfSuiteProcessor.parsePageRanges(rangeText, pages.size)
                            if (idxs.isEmpty()) { onToast("No valid pages in range"); return@GlassChip }
                            if (isBusy) return@GlassChip
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val bytes = PdfSuiteProcessor.buildPdf(idxs.map { pages[it] })
                                    saveResult(resolvedName("Croply_Split", "pdf"), "application/pdf", bytes)
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Split failed: ${t.message ?: "unknown"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                    GlassChip(
                        label = "Split All to ZIP",
                        selected = false,
                        onClick = {
                            if (pages.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                            val idxs = PdfSuiteProcessor.parsePageRanges(rangeText, pages.size)
                            if (idxs.isEmpty()) { onToast("No valid pages in range"); return@GlassChip }
                            if (isBusy) return@GlassChip
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val zip = PdfSuiteProcessor.exportSplitAsZip(idxs.map { pages[it] })
                                    saveResult(resolvedName("Croply_SplitPages", "zip"), "application/zip", zip)
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("ZIP export failed: ${t.message ?: "unknown"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "pdf_organize" -> {
                ScrollablePillRow {
                    GlassChip(label = "Move Left", selected = false, onClick = {
                        if (pages.size > 1 && safeActiveIndex > 0) {
                            val item = pages.removeAt(safeActiveIndex)
                            pages.add(safeActiveIndex - 1, item)
                            activeIndex = safeActiveIndex - 1
                        }
                    })
                    GlassChip(label = "Move Right", selected = false, onClick = {
                        if (pages.size > 1 && safeActiveIndex < pages.lastIndex) {
                            val item = pages.removeAt(safeActiveIndex)
                            pages.add(safeActiveIndex + 1, item)
                            activeIndex = safeActiveIndex + 1
                        }
                    })
                    GlassChip(label = "Duplicate", selected = false, onClick = {
                        val ref = pages.getOrNull(safeActiveIndex) ?: return@GlassChip
                        val copyThumb = ref.thumb.copy(ref.thumb.config ?: Bitmap.Config.ARGB_8888, false)
                        pages.add(safeActiveIndex + 1, ref.copy(id = "${ref.id}_dup_${UUID.randomUUID().toString().take(4)}", thumb = copyThumb))
                        activeIndex = safeActiveIndex + 1
                    })
                    GlassChip(label = "Rotate 90°", selected = false, onClick = {
                        val ref = pages.getOrNull(safeActiveIndex) ?: return@GlassChip
                        pages[safeActiveIndex] = ref.copy(rotationDeg = (ref.rotationDeg + 90) % 360)
                    })
                    GlassChip(label = "Delete Page", selected = false, onClick = {
                        val ref = pages.getOrNull(safeActiveIndex) ?: return@GlassChip
                        pages.removeAt(safeActiveIndex)
                        // Let GC collect unreferenced thumb safely after frame completes
                        activeIndex = safeActiveIndex.coerceAtMost((pages.size - 1).coerceAtLeast(0))
                    })
                }
                GlassChip(
                    label = "Export Organized PDF (${pages.count { it.selected }} kept)",
                    selected = pages.any { it.selected },
                    onClick = {
                        val kept = pages.filter { it.selected }
                        if (kept.isEmpty()) { onToast("Keep at least one page"); return@GlassChip }
                        if (isBusy) return@GlassChip
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(kept)
                                saveResult(resolvedName("Croply_Organized", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Export failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    },
                )
            }

            "pdf_rotate" -> {
                ScrollablePillRow {
                    GlassChip(label = "This -90°", selected = false, onClick = {
                        val ref = pages.getOrNull(safeActiveIndex) ?: return@GlassChip
                        pages[safeActiveIndex] = ref.copy(rotationDeg = (ref.rotationDeg + 270) % 360)
                    })
                    GlassChip(label = "This +90°", selected = false, onClick = {
                        val ref = pages.getOrNull(safeActiveIndex) ?: return@GlassChip
                        pages[safeActiveIndex] = ref.copy(rotationDeg = (ref.rotationDeg + 90) % 360)
                    })
                    GlassChip(label = "This 180°", selected = false, onClick = {
                        val ref = pages.getOrNull(safeActiveIndex) ?: return@GlassChip
                        pages[safeActiveIndex] = ref.copy(rotationDeg = (ref.rotationDeg + 180) % 360)
                    })
                    GlassChip(label = "All +90°", selected = false, onClick = {
                        for (i in pages.indices) pages[i] = pages[i].copy(rotationDeg = (pages[i].rotationDeg + 90) % 360)
                    })
                }
                GlassChip(
                    label = "Export Rotated PDF",
                    selected = pages.isNotEmpty(),
                    onClick = {
                        if (pages.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                        if (isBusy) return@GlassChip
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(pages.toList())
                                saveResult(resolvedName("Croply_Rotated", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Rotate failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    },
                )
            }

            "pdf_remove_pages" -> {
                ScrollablePillRow {
                    GlassChip(label = "Keep All", selected = false, onClick = {
                        for (i in pages.indices) pages[i] = pages[i].copy(selected = true)
                    })
                    GlassChip(label = "Drop Current", selected = false, onClick = {
                        val ref = pages.getOrNull(safeActiveIndex) ?: return@GlassChip
                        pages[safeActiveIndex] = ref.copy(selected = !ref.selected)
                    })
                    GlassChip(label = "Drop Even", selected = false, onClick = {
                        for (i in pages.indices) pages[i] = pages[i].copy(selected = (i + 1) % 2 == 1)
                    })
                    GlassChip(label = "Drop Odd", selected = false, onClick = {
                        for (i in pages.indices) pages[i] = pages[i].copy(selected = (i + 1) % 2 == 0)
                    })
                }
                Text("Tap Keep/Drop under any thumbnail above.", fontSize = 11.sp, color = palette.secondaryInk)
                GlassChip(
                    label = "Export Without Removed (${pages.count { it.selected }} left)",
                    selected = pages.any { it.selected },
                    onClick = {
                        val kept = pages.filter { it.selected }
                        if (kept.isEmpty()) { onToast("At least one page must remain"); return@GlassChip }
                        if (isBusy) return@GlassChip
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(kept)
                                saveResult(resolvedName("Croply_Trimmed", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Export failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    },
                )
            }

            "pdf_extract_pages" -> {
                OutlinedTextField(
                    value = rangeText,
                    onValueChange = { rangeText = it },
                    label = { Text("Pages to extract (e.g. 2, 4-6)", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassChip(
                    label = "Export Extracted PDF",
                    selected = pages.isNotEmpty(),
                    onClick = {
                        if (pages.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                        val toExtract = if (rangeText.isNotBlank()) {
                            PdfSuiteProcessor.parsePageRanges(rangeText, pages.size).map { pages[it] }
                        } else {
                            pages.filter { it.selected }
                        }
                        if (toExtract.isEmpty()) { onToast("No pages selected to extract"); return@GlassChip }
                        if (isBusy) return@GlassChip
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(toExtract)
                                saveResult(resolvedName("Croply_Extracted", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Extract failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    },
                )
            }

            "pdf_compress" -> {
                Text("Compression preset", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                ScrollablePillRow {
                    PdfCompressLevel.entries.forEach { lvl ->
                        GlassChip(label = lvl.label, selected = compressLevel == lvl, onClick = { compressLevel = lvl })
                    }
                }
                Text("Max edge: ${compressLevel.maxEdge}px · Offline raster rebuild", fontSize = 11.sp, color = palette.secondaryInk)
                GlassChip(
                    label = "Export Compressed PDF",
                    selected = pages.isNotEmpty(),
                    onClick = {
                        if (pages.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                        if (isBusy) return@GlassChip
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(pages.toList(), maxEdge = compressLevel.maxEdge, jpegQuality = compressLevel.jpegQuality, forPrint = false)
                                saveResult(resolvedName("Croply_Compressed", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Compress failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    },
                )
            }

            "pdf_grayscale" -> {
                ScrollablePillRow {
                    GlassChip(label = "Grayscale", selected = grayscaleEnabled, onClick = { grayscaleEnabled = !grayscaleEnabled })
                    GlassChip(label = "Invert Preview", selected = invertColors, onClick = { invertColors = !invertColors })
                }
                GlassChip(
                    label = "Export Grayscale PDF",
                    selected = pages.isNotEmpty(),
                    onClick = {
                        if (pages.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                        if (isBusy) return@GlassChip
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(pages.toList(), grayscale = true)
                                saveResult(resolvedName("Croply_Grayscale", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Export failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    },
                )
            }

            "pdf_to_images" -> {
                ScrollablePillRow {
                    GlassChip(label = "JPEG (Compact)", selected = exportAsJpeg, onClick = { exportAsJpeg = true })
                    GlassChip(label = "PNG (Lossless)", selected = !exportAsJpeg, onClick = { exportAsJpeg = false })
                }
                ScrollablePillRow {
                    listOf(1200, 1600, 2200).forEach { edge ->
                        GlassChip(label = "${edge}px", selected = imgExportEdge == edge, onClick = { imgExportEdge = edge })
                    }
                }
                GlassChip(
                    label = "Export Images ZIP (${pages.size} pages)",
                    selected = pages.isNotEmpty(),
                    onClick = {
                        if (pages.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                        if (isBusy) return@GlassChip
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val zip = PdfSuiteProcessor.exportPagesAsImageZip(pages.toList(), asJpeg = exportAsJpeg, maxEdge = imgExportEdge)
                                saveResult(resolvedName("Croply_PdfImages", "zip"), "application/zip", zip)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Export failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    },
                )
            }

            "img_to_pdf" -> {
                ScrollablePillRow {
                    GlassChip(
                        label = "Pick Images (${pickedImages.size})",
                        selected = true,
                        onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    )
                    if (pickedImages.isNotEmpty()) {
                        GlassChip(
                            label = "Clear",
                            selected = false,
                            onClick = {
                                pickedImages.clear()
                            },
                        )
                    }
                }
                if (pickedImages.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(pickedImages) { idx, bmp ->
                            val imgThumb = remember(bmp) { bmp.asImageBitmap() }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Image(
                                    bitmap = imgThumb,
                                    contentDescription = "Photo ${idx + 1}",
                                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)),
                                    contentScale = ContentScale.Crop,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("‹", fontSize = 14.sp, color = palette.primaryInk, modifier = Modifier.clickable {
                                        if (idx > 0) {
                                            val item = pickedImages.removeAt(idx)
                                            pickedImages.add(idx - 1, item)
                                        }
                                    })
                                    Text("×", fontSize = 14.sp, color = Color(0xFFE53935), modifier = Modifier.clickable {
                                        pickedImages.removeAt(idx)
                                    })
                                    Text("›", fontSize = 14.sp, color = palette.primaryInk, modifier = Modifier.clickable {
                                        if (idx < pickedImages.lastIndex) {
                                            val item = pickedImages.removeAt(idx)
                                            pickedImages.add(idx + 1, item)
                                        }
                                    })
                                }
                            }
                        }
                    }
                }
                ScrollablePillRow {
                    PdfPageSizePreset.entries.forEach { preset ->
                        GlassChip(label = preset.label, selected = pagePreset == preset, onClick = { pagePreset = preset })
                    }
                }
                Text("Margin: ${marginMm.toInt()} mm", fontSize = 12.sp, color = palette.primaryInk)
                Slider(value = marginMm, onValueChange = { marginMm = it }, valueRange = 0f..24f)
                GlassChip(
                    label = "Export Images as PDF (${pickedImages.size})",
                    selected = pickedImages.isNotEmpty(),
                    onClick = {
                        if (pickedImages.isEmpty()) { onToast("Pick at least one image first"); return@GlassChip }
                        if (isBusy) return@GlassChip
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.imagesToPdf(pickedImages.toList(), pagePreset, marginMm)
                                saveResult(resolvedName("Croply_ImagesToPdf", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Export failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    },
                )
            }

            "pdf_sign" -> {
                Text("Draw your signature below", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .border(1.dp, palette.edgeHighlight, RoundedCornerShape(12.dp))
                        .pointerInput(sigColor, sigThickness) {
                            sigPadWidth = size.width
                            sigPadHeight = size.height
                            detectDragGestures(
                                onDragStart = { p -> sigActivePts.clear(); sigActivePts.add(p) },
                                onDrag = { change, _ -> change.consume(); sigActivePts.add(change.position) },
                                onDragEnd = {
                                    if (sigActivePts.size >= 2) {
                                        sigStrokes.add(SigStroke(sigActivePts.toList(), sigColor, sigThickness))
                                    }
                                    sigActivePts.clear()
                                },
                                onDragCancel = { sigActivePts.clear() },
                            )
                        },
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        sigStrokes.forEach { st ->
                            if (st.points.size >= 2) {
                                val path = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(st.points.first().x, st.points.first().y)
                                    for (i in 1 until st.points.size) lineTo(st.points[i].x, st.points[i].y)
                                }
                                drawPath(path, Color(st.color), style = Stroke(width = st.widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                        if (sigActivePts.size >= 2) {
                            val path = androidx.compose.ui.graphics.Path().apply {
                                moveTo(sigActivePts.first().x, sigActivePts.first().y)
                                for (i in 1 until sigActivePts.size) lineTo(sigActivePts[i].x, sigActivePts[i].y)
                            }
                            drawPath(path, Color(sigColor), style = Stroke(width = sigThickness, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                    }
                }
                ScrollablePillRow {
                    GlassChip(label = "Navy", selected = sigColor == AndroidColor.rgb(20, 40, 120), onClick = { sigColor = AndroidColor.rgb(20, 40, 120) })
                    GlassChip(label = "Black", selected = sigColor == AndroidColor.BLACK, onClick = { sigColor = AndroidColor.BLACK })
                    GlassChip(label = "Red", selected = sigColor == AndroidColor.rgb(180, 30, 30), onClick = { sigColor = AndroidColor.rgb(180, 30, 30) })
                    GlassChip(label = "Clear", selected = false, onClick = { sigStrokes.clear() })
                    GlassChip(label = if (sigAllPages) "All Pages" else "This Page", selected = sigAllPages, onClick = { sigAllPages = !sigAllPages })
                }
                Text("X: ${(sigNormX * 100).toInt()}%  ·  Y: ${(sigNormY * 100).toInt()}%  ·  Size: ${(sigScale * 100).toInt()}%", fontSize = 11.sp, color = palette.secondaryInk)
                Slider(value = sigNormX, onValueChange = { sigNormX = it }, valueRange = 0.1f..0.9f)
                Slider(value = sigNormY, onValueChange = { sigNormY = it }, valueRange = 0.1f..0.9f)
                Slider(value = sigScale, onValueChange = { sigScale = it }, valueRange = 0.12f..0.6f)
                GlassChip(
                    label = "Export Signed PDF",
                    selected = pages.isNotEmpty() && sigStrokes.isNotEmpty(),
                    onClick = {
                        if (pages.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                        val sigBmp = renderSignatureBitmap()
                        if (sigBmp == null) { onToast("Draw a signature first"); return@GlassChip }
                        if (isBusy) return@GlassChip
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(
                                    pages = pages.toList(),
                                    signatureBitmap = sigBmp,
                                    signaturePageIndex = if (sigAllPages) -1 else safeActiveIndex,
                                    signatureNormX = sigNormX,
                                    signatureNormY = sigNormY,
                                    signatureScale = sigScale,
                                )
                                saveResult(resolvedName("Croply_Signed", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Sign failed: ${t.message ?: "unknown"}") }
                            finally {
                                if (!sigBmp.isRecycled) sigBmp.recycle()
                                onBusyChange(false)
                            }
                        }
                    },
                )
            }

            "pdf_watermark" -> {
                OutlinedTextField(
                    value = wmText,
                    onValueChange = { wmText = it },
                    label = { Text("Watermark text", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ScrollablePillRow {
                    GlassChip(label = "Diagonal", selected = wmDiagonal, onClick = { wmDiagonal = !wmDiagonal })
                    GlassChip(label = "Tiled", selected = wmTiled, onClick = { wmTiled = !wmTiled })
                    GlassChip(label = "Gray", selected = wmColor == AndroidColor.rgb(120, 120, 130), onClick = { wmColor = AndroidColor.rgb(120, 120, 130) })
                    GlassChip(label = "Red", selected = wmColor == AndroidColor.rgb(190, 40, 40), onClick = { wmColor = AndroidColor.rgb(190, 40, 40) })
                    GlassChip(label = "Blue", selected = wmColor == AndroidColor.rgb(30, 80, 180), onClick = { wmColor = AndroidColor.rgb(30, 80, 180) })
                }
                Text("Opacity: ${(wmAlpha * 100).toInt()}%", fontSize = 11.sp, color = palette.secondaryInk)
                Slider(value = wmAlpha, onValueChange = { wmAlpha = it }, valueRange = 0.08f..0.75f)
                Text("Size: ${String.format("%.1f", wmScale)}×", fontSize = 11.sp, color = palette.secondaryInk)
                Slider(value = wmScale, onValueChange = { wmScale = it }, valueRange = 0.5f..1.9f)
                GlassChip(
                    label = "Export Watermarked PDF",
                    selected = pages.isNotEmpty() && wmText.isNotBlank(),
                    onClick = {
                        if (pages.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                        if (wmText.isBlank()) { onToast("Enter watermark text"); return@GlassChip }
                        if (isBusy) return@GlassChip
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(
                                    pages = pages.toList(),
                                    watermark = PdfWatermarkConfig(wmText, wmColor, wmAlpha, wmScale, wmTiled, wmDiagonal),
                                )
                                saveResult(resolvedName("Croply_Watermarked", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Watermark failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    },
                )
            }

            "pdf_page_numbers" -> {
                OutlinedTextField(
                    value = numFormat,
                    onValueChange = { numFormat = it },
                    label = { Text("Format ({n} = page, {total} = count)", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = headerText,
                    onValueChange = { headerText = it },
                    label = { Text("Header text (optional)", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = footerText,
                    onValueChange = { footerText = it },
                    label = { Text("Footer text (optional)", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ScrollablePillRow {
                    PdfNumberPosition.entries.forEach { pos ->
                        GlassChip(label = pos.label, selected = numPosition == pos, onClick = { numPosition = pos })
                    }
                }
                Text("Font size: ${numFontPt.toInt()} pt", fontSize = 11.sp, color = palette.secondaryInk)
                Slider(value = numFontPt, onValueChange = { numFontPt = it }, valueRange = 8f..20f)
                GlassChip(
                    label = "Export Numbered PDF",
                    selected = pages.isNotEmpty(),
                    onClick = {
                        if (pages.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                        if (isBusy) return@GlassChip
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(
                                    pages = pages.toList(),
                                    numbering = PdfPageNumberConfig(numFormat, headerText, footerText, numPosition, numFontPt),
                                )
                                saveResult(resolvedName("Croply_Numbered", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Export failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    },
                )
            }

            "pdf_crop" -> {
                Text("Left: ${(cropLeft * 100).toInt()}%  ·  Top: ${(cropTop * 100).toInt()}%", fontSize = 11.sp, color = palette.secondaryInk)
                Slider(value = cropLeft, onValueChange = { cropLeft = it }, valueRange = 0f..0.4f)
                Slider(value = cropTop, onValueChange = { cropTop = it }, valueRange = 0f..0.4f)
                Text("Right: ${(cropRight * 100).toInt()}%  ·  Bottom: ${(cropBottom * 100).toInt()}%", fontSize = 11.sp, color = palette.secondaryInk)
                Slider(value = cropRight, onValueChange = { cropRight = it }, valueRange = 0f..0.4f)
                Slider(value = cropBottom, onValueChange = { cropBottom = it }, valueRange = 0f..0.4f)
                ScrollablePillRow {
                    GlassChip(label = "Reset Crop", selected = false, onClick = {
                        cropLeft = 0f; cropTop = 0f; cropRight = 0f; cropBottom = 0f
                    })
                    GlassChip(
                        label = "Export Cropped PDF",
                        selected = pages.isNotEmpty(),
                        onClick = {
                            if (pages.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                            if (isBusy) return@GlassChip
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val bytes = PdfSuiteProcessor.buildPdf(
                                        pages = pages.toList(),
                                        crop = PdfCropMargins(cropLeft, cropTop, cropRight, cropBottom),
                                    )
                                    saveResult(resolvedName("Croply_Cropped", "pdf"), "application/pdf", bytes)
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Crop failed: ${t.message ?: "unknown"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "pdf_redact" -> {
                Text(
                    "Drag directly across the PDF page preview above to draw permanent black redaction boxes (${redactionBoxes.size} box(es)).",
                    fontSize = 12.sp,
                    color = palette.secondaryInk,
                )
                ScrollablePillRow {
                    GlassChip(label = "Undo Box", selected = false, onClick = {
                        if (redactionBoxes.isNotEmpty()) redactionBoxes.removeAt(redactionBoxes.lastIndex)
                    })
                    GlassChip(label = "Clear Boxes", selected = false, onClick = { redactionBoxes.clear() })
                    GlassChip(label = if (redactAllPages) "All Pages" else "This Page", selected = redactAllPages, onClick = { redactAllPages = !redactAllPages })
                }
                GlassChip(
                    label = "Export Redacted PDF",
                    selected = pages.isNotEmpty() && redactionBoxes.isNotEmpty(),
                    onClick = {
                        if (pages.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                        if (redactionBoxes.isEmpty()) { onToast("Draw at least one redaction box"); return@GlassChip }
                        if (isBusy) return@GlassChip
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(
                                    pages = pages.toList(),
                                    redactionRectsNorm = redactionBoxes.toList(),
                                    redactionPageIndex = if (redactAllPages) -1 else safeActiveIndex,
                                )
                                saveResult(resolvedName("Croply_Redacted", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Redact failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    },
                )
            }

            "pdf_ocr" -> {
                ScrollablePillRow {
                    GlassChip(
                        label = if (ocrRunning) "Scanning..." else "OCR This Page",
                        selected = pages.isNotEmpty(),
                        onClick = {
                            val ref = currentRef ?: run { onToast("Add a PDF first"); return@GlassChip }
                            if (ocrRunning || isBusy) return@GlassChip
                            scope.launch {
                                ocrRunning = true
                                val engine = OcrEngine()
                                try {
                                    val bmp = PdfSuiteProcessor.renderPage(ref, maxEdge = 1600, forPrint = true)
                                    try {
                                        val res = engine.recognize(bmp)
                                        ocrText = res.fullText.ifBlank { "(No text detected on this page)" }
                                    } finally {
                                        if (!bmp.isRecycled) bmp.recycle()
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("OCR failed: ${t.message ?: "unknown"}") }
                                finally {
                                    engine.close()
                                    ocrRunning = false
                                }
                            }
                        },
                    )
                    GlassChip(
                        label = "OCR All Pages",
                        selected = false,
                        onClick = {
                            if (pages.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                            if (ocrRunning || isBusy) return@GlassChip
                            scope.launch {
                                ocrRunning = true
                                val engine = OcrEngine()
                                try {
                                    val sb = StringBuilder()
                                    pages.forEachIndexed { idx, ref ->
                                        coroutineContext.ensureActive()
                                        val bmp = PdfSuiteProcessor.renderPage(ref, maxEdge = 1400, forPrint = true)
                                        try {
                                            val res = engine.recognize(bmp)
                                            if (idx > 0) sb.append("\n\n")
                                            sb.append("--- Page ${idx + 1} ---\n")
                                            sb.append(res.fullText.ifBlank { "(No text detected)" })
                                        } finally {
                                            if (!bmp.isRecycled) bmp.recycle()
                                        }
                                    }
                                    ocrText = sb.toString()
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("OCR failed: ${t.message ?: "unknown"}") }
                                finally {
                                    engine.close()
                                    ocrRunning = false
                                }
                            }
                        },
                    )
                    if (ocrText.isNotBlank()) {
                        GlassChip(
                            label = "Copy Text",
                            selected = false,
                            onClick = {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("PDF OCR", ocrText))
                                onToast("Copied OCR text to clipboard")
                            },
                        )
                        GlassChip(
                            label = "Save .txt",
                            selected = false,
                            onClick = {
                                scope.launch {
                                    onBusyChange(true)
                                    try {
                                        val bytes = ocrText.toByteArray(Charsets.UTF_8)
                                        saveResult(resolvedName("Croply_PdfOcr", "txt"), "text/plain", bytes)
                                    } catch (ce: CancellationException) { throw ce }
                                    catch (t: Throwable) { onToast("Save failed: ${t.message ?: "unknown"}") }
                                    finally { onBusyChange(false) }
                                }
                            },
                        )
                    }
                }
                if (ocrText.isNotBlank()) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(ocrText, fontSize = 12.sp, color = palette.primaryInk, maxLines = 18, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            "pdf_viewer" -> {
                ScrollablePillRow {
                    GlassChip(label = "Night Invert", selected = invertColors, onClick = { invertColors = !invertColors })
                    GlassChip(label = "Grayscale", selected = grayscaleEnabled, onClick = { grayscaleEnabled = !grayscaleEnabled })
                }
                Text(
                    "Pinch with two fingers or drag the slider above to zoom up to 4×. Completely offline.",
                    fontSize = 12.sp,
                    color = palette.secondaryInk,
                )
            }

            "pdf_repair" -> {
                Text(
                    "Rebuilds and re-normalizes damaged, malformed, or bloated PDFs cleanly into a fresh standard PDF offline.",
                    fontSize = 12.sp,
                    color = palette.secondaryInk,
                )
                ScrollablePillRow {
                    GlassChip(label = "High DPI (1800px)", selected = repairHighRes, onClick = { repairHighRes = true })
                    GlassChip(label = "Balanced (1400px)", selected = !repairHighRes, onClick = { repairHighRes = false })
                }
                GlassChip(
                    label = "Repair & Export PDF",
                    selected = pages.isNotEmpty(),
                    onClick = {
                        if (pages.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                        if (isBusy) return@GlassChip
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(pages.toList(), maxEdge = if (repairHighRes) 1800 else 1400)
                                saveResult(resolvedName("Croply_Repaired", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Repair failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    },
                )
            }
        }
    }
}

private fun queryPdfName(context: Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: "document.pdf"
}
