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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.processing.ai.OcrEngine
import com.glassedit.app.processing.utility.PdfCompressLevel
import com.glassedit.app.processing.utility.PdfCropMargins
import com.glassedit.app.processing.utility.PdfPageScaleMode
import com.glassedit.app.processing.utility.PdfPageSizeSpec
import com.glassedit.app.processing.utility.PdfNumberPosition
import com.glassedit.app.processing.utility.PdfPageNumberConfig
import com.glassedit.app.processing.utility.PdfPageRef
import com.glassedit.app.processing.utility.PdfSuiteProcessor
import com.glassedit.app.processing.utility.PdfToolkitProcessor
import com.glassedit.app.processing.utility.PdfWatermarkConfig
import com.glassedit.app.ui.ScrollablePillRow
import com.glassedit.app.ui.glass.GlassCard
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.glass.GlassCircle
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.domain.usecase.OutputPathProvider
import com.glassedit.domain.usecase.SaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

val PDF_SUITE_TOOL_IDS: Set<String> = setOf(
    "pdf_merge",
    "pdf_split",
    "pdf_organize",
    "pdf_rotate",
    "pdf_extract_pages",
    "pdf_compress",
    "pdf_grayscale",
    "pdf_sign",
    "pdf_watermark",
    "pdf_page_numbers",
    "pdf_crop",
    "pdf_redact",
    "pdf_ocr",
    "pdf_viewer",
    "pdf_repair",
    "pdf_convert",
    "pdf_protect",
    "pdf_forms",
    "img_forms",
)

private enum class PdfPageScope(val label: String) {
    THIS_PAGE("This Page"),
    ALL_PAGES("All Pages"),
    CERTAIN_PAGES("Certain Pages"),
}

private data class SigStroke(
    val points: List<Offset>,
    val color: Int,
    val widthPx: Float,
)

private data class PdfUndoSnapshot(
    val pages: List<PdfPageRef>,
    val activeIndex: Int,
    val redactions: List<RectF>,
    val highlights: Map<Int, List<RectF>>,
    val sigCount: Int,
)

private const val PIN_PREFS = "croply_pdf_pins"

@Composable
internal fun ColumnScope.PdfSuiteWorkspace(
    toolId: String,
    outputProvider: OutputPathProvider,
    isBusy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onToast: (String) -> Unit,
    initialPdfUri: Uri? = null,
    onConsumeInitialPdfUri: () -> Unit = {},
) {
    val palette = LocalGlassPalette.current
    if (toolId == "pdf_convert") {
        PdfConvertToolScreen(outputProvider = outputProvider, isBusy = isBusy, onBusyChange = onBusyChange, onToast = onToast)
        return
    }
    if (toolId == "pdf_protect") {
        PdfProtectToolScreen(outputProvider = outputProvider, isBusy = isBusy, onBusyChange = onBusyChange, onToast = onToast)
        return
    }
    if (toolId == "img_forms") {
        ImageFormsToolScreen(outputProvider = outputProvider, isBusy = isBusy, onBusyChange = onBusyChange, onToast = onToast)
        return
    }
    if (toolId == "pdf_forms") {
        PdfFormsToolScreen(outputProvider = outputProvider, isBusy = isBusy, onBusyChange = onBusyChange, onToast = onToast)
        return
    }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pinPrefs = remember(ctx) { ctx.applicationContext.getSharedPreferences(PIN_PREFS, Context.MODE_PRIVATE) }

    val pages = remember(toolId) { mutableStateListOf<PdfPageRef>() }
    val tempFiles = remember(toolId) { mutableStateListOf<File>() }
    var activeIndex by remember(toolId) { mutableIntStateOf(0) }
    var previewBmp by remember(toolId) { mutableStateOf<Bitmap?>(null) }

    // Fast Undo stack
    val undoStack = remember(toolId) { mutableStateListOf<PdfUndoSnapshot>() }

    // Common UI state
    var exportName by remember(toolId) { mutableStateOf("") }
    var zoomScale by remember(toolId) { mutableFloatStateOf(1f) }
    var panOffset by remember(toolId) { mutableStateOf(Offset.Zero) }
    var pageScope by remember(toolId) { mutableStateOf(PdfPageScope.ALL_PAGES) }
    var rangeText by remember(toolId) { mutableStateOf("") }

    // Compress / Grayscale / Extract image states
    var compressLevel by remember(toolId) { mutableStateOf(PdfCompressLevel.BALANCED) }
    var grayscaleEnabled by remember(toolId) { mutableStateOf(toolId == "pdf_grayscale") }
    var invertColors by remember(toolId) { mutableStateOf(false) }
    var exportAsJpeg by remember(toolId) { mutableStateOf(true) }
    var imgExportEdge by remember(toolId) { mutableIntStateOf(1600) }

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

    // Crop margins state (expanded up to 47% per edge)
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
    var sigNormY by remember(toolId) { mutableFloatStateOf(0.82f) }
    var sigScale by remember(toolId) { mutableFloatStateOf(0.28f) }
    var sigPadWidth by remember(toolId) { mutableIntStateOf(600) }
    var sigPadHeight by remember(toolId) { mutableIntStateOf(220) }

    // Redaction & Reader highlight states
    val redactionBoxes = remember(toolId) { mutableStateListOf<RectF>() }
    val highlightBoxesByPage = remember(toolId) { mutableStateMapOf<Int, List<RectF>>() }
    var showFiveWayZoom by remember(toolId) { mutableStateOf(false) }
    var cropPageSize by remember(toolId) { mutableStateOf(PdfPageSizeSpec.ORIGINAL) }
    var cropScaleMode by remember(toolId) { mutableStateOf(PdfPageScaleMode.FIT) }
    var drawStart by remember(toolId) { mutableStateOf<Offset?>(null) }
    var drawEnd by remember(toolId) { mutableStateOf<Offset?>(null) }
    var readerHighlightMode by remember(toolId) { mutableStateOf(false) }

    // Reader menu, find text, and bookmark pin states
    var readerMenuOpen by remember(toolId) { mutableStateOf(false) }
    var findDialogOpen by remember(toolId) { mutableStateOf(false) }
    var findQuery by remember(toolId) { mutableStateOf("") }
    var findHits by remember(toolId) { mutableStateOf<List<Int>>(emptyList()) }
    var findRunning by remember(toolId) { mutableStateOf(false) }
    var resumePinPage by remember(toolId) { mutableStateOf<Int?>(null) }

    // OCR state
    var ocrText by remember(toolId) { mutableStateOf("") }
    var ocrRunning by remember(toolId) { mutableStateOf(false) }

    // Repair state
    var repairHighRes by remember(toolId) { mutableStateOf(true) }

    // Finger swipe tracking for flipping pages at 1x zoom
    var swipeAccumX by remember(toolId) { mutableFloatStateOf(0f) }

    fun pushUndo() {
        undoStack.add(
            PdfUndoSnapshot(
                pages = pages.toList(),
                activeIndex = activeIndex,
                redactions = redactionBoxes.toList(),
                highlights = highlightBoxesByPage.mapValues { it.value.toList() },
                sigCount = sigStrokes.size,
            )
        )
        if (undoStack.size > 20) undoStack.removeAt(0)
    }

    fun performUndo() {
        val snap = undoStack.removeLastOrNull() ?: run {
            onToast("Nothing to undo")
            return
        }
        pages.clear()
        pages.addAll(snap.pages)
        activeIndex = snap.activeIndex.coerceIn(0, (snap.pages.size - 1).coerceAtLeast(0))
        redactionBoxes.clear()
        redactionBoxes.addAll(snap.redactions)
        highlightBoxesByPage.clear()
        snap.highlights.forEach { (k, v) -> highlightBoxesByPage[k] = v.toList() }
        while (sigStrokes.size > snap.sigCount && sigStrokes.isNotEmpty()) {
            sigStrokes.removeAt(sigStrokes.lastIndex)
        }
        onToast("Undid last change")
    }

    fun resolvedScopePages(): List<PdfPageRef> {
        if (pages.isEmpty()) return emptyList()
        val safeIdx = activeIndex.coerceIn(0, pages.lastIndex)
        return when (pageScope) {
            PdfPageScope.THIS_PAGE -> listOf(pages[safeIdx])
            PdfPageScope.ALL_PAGES -> pages.toList()
            PdfPageScope.CERTAIN_PAGES -> PdfSuiteProcessor.parsePageRanges(rangeText, pages.size).mapNotNull { pages.getOrNull(it) }
        }
    }

    // Resume-from-pin check when a PDF is loaded in PDF Reader
    fun checkSavedPin(docName: String, count: Int) {
        if (toolId != "pdf_viewer") return
        val saved = pinPrefs.getInt("pin_$docName", -1)
        if (saved in 1 until count) {
            resumePinPage = saved
        }
    }

    // Auto-load PDF when launched via Android 'Open with Croply'
    LaunchedEffect(initialPdfUri, toolId) {
        val incoming = initialPdfUri ?: return@LaunchedEffect
        if (toolId != "pdf_viewer") return@LaunchedEffect
        onBusyChange(true)
        try {
            val name = queryPdfName(ctx, incoming)
            val imported = PdfSuiteProcessor.importPdf(ctx, incoming, name)
            if (imported.isNotEmpty()) {
                pages.clear()
                tempFiles.add(imported.first().tempFile)
                pages.addAll(imported)
                activeIndex = 0
                zoomScale = 1f
                panOffset = Offset.Zero
                checkSavedPin(name, imported.size)
                onToast("Opened $name (${imported.size} pages)")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            onToast("Could not open PDF: ${t.message ?: "unknown"}")
        } finally {
            onBusyChange(false)
            onConsumeInitialPdfUri()
        }
    }

    // Cleanup temp PDF files safely on dispose (let GC reclaim Compose-bound bitmaps)
    DisposableEffect(toolId) {
        onDispose {
            previewBmp = null
            pages.clear()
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
    ) {
        val ref = currentRef ?: run {
            previewBmp = null
            return@LaunchedEffect
        }
        delay(24)
        try {
            previewBmp = PdfSuiteProcessor.renderPage(
                ref = ref,
                maxEdge = 1100,
                grayscale = grayscaleEnabled,
                invertColors = invertColors,
                crop = null,
                forPrint = false,
            )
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
                for (i in 1 until st.points.size) lineTo(st.points[i].x, st.points[i].y)
            }
            c.drawPath(path, p)
        }
        return bmp
    }

    val liveSigBmp = remember(sigStrokes.size, sigPadWidth, sigPadHeight) {
        if (toolId == "pdf_sign" && sigStrokes.isNotEmpty()) renderSignatureBitmap() else null
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            onBusyChange(true)
            var added = 0
            try {
                var firstName = ""
                uris.forEach { uri ->
                    val name = queryPdfName(ctx, uri)
                    if (firstName.isEmpty()) firstName = name
                    val imported = PdfSuiteProcessor.importPdf(ctx, uri, name)
                    if (imported.isNotEmpty()) {
                        pushUndo()
                        tempFiles.add(imported.first().tempFile)
                        pages.addAll(imported)
                        added += imported.size
                    }
                }
                if (added > 0) {
                    onToast("Loaded $added page(s)")
                    if (activeIndex !in pages.indices) activeIndex = 0
                    if (firstName.isNotEmpty()) checkSavedPin(firstName, pages.size)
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

    // Resume-from-pin dialog in PDF Reader
    val pinTarget = resumePinPage
    if (pinTarget != null && toolId == "pdf_viewer") {
        AlertDialog(
            onDismissRequest = { resumePinPage = null },
            title = { Text("Resume reading?") },
            text = { Text("You pinned Page ${pinTarget + 1}. Would you like to resume where you stopped?") },
            confirmButton = {
                TextButton(onClick = {
                    activeIndex = pinTarget.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                    resumePinPage = null
                }) { Text("Resume") }
            },
            dismissButton = {
                TextButton(onClick = { resumePinPage = null }) { Text("Start at Page 1") }
            },
        )
    }

    // Offline Find Text dialog in PDF Reader
    if (findDialogOpen && toolId == "pdf_viewer") {
        AlertDialog(
            onDismissRequest = { findDialogOpen = false },
            title = { Text("Find Text in PDF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = findQuery,
                        onValueChange = { findQuery = it },
                        label = { Text("Keyword") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (findRunning) {
                        Text("Searching pages offline...", fontSize = 12.sp, color = palette.secondaryInk)
                    } else if (findHits.isNotEmpty()) {
                        Text("Found on ${findHits.size} page(s):", fontSize = 12.sp, color = palette.primaryInk)
                        ScrollablePillRow {
                            findHits.forEach { pg ->
                                GlassChip(label = "Page ${pg + 1}", selected = pg == safeActiveIndex, onClick = {
                                    activeIndex = pg
                                    findDialogOpen = false
                                })
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val q = findQuery.trim()
                    if (q.isEmpty() || pages.isEmpty() || findRunning) return@TextButton
                    scope.launch {
                        findRunning = true
                        val engine = OcrEngine()
                        val matches = mutableListOf<Int>()
                        try {
                            pages.forEachIndexed { idx, ref ->
                                coroutineContext.ensureActive()
                                val bmp = PdfSuiteProcessor.renderPage(ref, maxEdge = 1200, forPrint = false)
                                try {
                                    val res = engine.recognize(bmp)
                                    if (res.fullText.contains(q, ignoreCase = true)) matches.add(idx)
                                } finally {
                                    if (!bmp.isRecycled) bmp.recycle()
                                }
                            }
                            findHits = matches
                            if (matches.isEmpty()) onToast("No matches for \"$q\"")
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            onToast("Search failed: ${t.message ?: "Error"}")
                        } finally {
                            engine.close()
                            findRunning = false
                        }
                    }
                }) { Text(if (findRunning) "Searching..." else "Search") }
            },
            dismissButton = {
                TextButton(onClick = { findDialogOpen = false }) { Text("Close") }
            },
        )
    }

    // ─── PINNED LIVE PREVIEW (Full-screen default for PDF Reader) ───
    val pv = previewBmp
    val drawModeActive = (toolId == "pdf_redact") || (toolId == "pdf_viewer" && readerHighlightMode)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (toolId == "pdf_viewer") Modifier.weight(1f) else Modifier.height(250.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(palette.cardTint.copy(alpha = 0.5f))
            .border(1.dp, palette.edgeHighlight, RoundedCornerShape(16.dp))
            .pointerInput(toolId, pv, drawModeActive, zoomScale, pages.size, safeActiveIndex) {
                if (drawModeActive && pv != null) {
                    detectDragGestures(
                        onDragStart = { start -> drawStart = start; drawEnd = start },
                        onDrag = { change, _ -> change.consume(); drawEnd = change.position },
                        onDragEnd = {
                            val s = drawStart
                            val e = drawEnd
                            if (s != null && e != null && size.width > 0 && size.height > 0) {
                                val pad = 6.dp.toPx()
                                val availW = (size.width - pad * 2f).coerceAtLeast(1f)
                                val availH = (size.height - pad * 2f).coerceAtLeast(1f)
                                val sc = minOf(availW / pv.width.coerceAtLeast(1), availH / pv.height.coerceAtLeast(1))
                                val drawW = pv.width * sc
                                val drawH = pv.height * sc
                                val ox = (size.width - drawW) * 0.5f
                                val oy = (size.height - drawH) * 0.5f
                                val cx = size.width * 0.5f
                                val cy = size.height * 0.5f
                                fun toContent(pt: Offset): Offset {
                                    val ux = (pt.x - cx - panOffset.x) / zoomScale.coerceAtLeast(1f) + cx
                                    val uy = (pt.y - cy - panOffset.y) / zoomScale.coerceAtLeast(1f) + cy
                                    return Offset(ux, uy)
                                }
                                val cs = toContent(s)
                                val ce = toContent(e)
                                val l = ((minOf(cs.x, ce.x) - ox) / drawW).coerceIn(0f, 1f)
                                val t = ((minOf(cs.y, ce.y) - oy) / drawH).coerceIn(0f, 1f)
                                val r = ((maxOf(cs.x, ce.x) - ox) / drawW).coerceIn(0f, 1f)
                                val b = ((maxOf(cs.y, ce.y) - oy) / drawH).coerceIn(0f, 1f)
                                if (r - l > 0.02f && b - t > 0.015f) {
                                    pushUndo()
                                    if (toolId == "pdf_redact") {
                                        redactionBoxes.add(RectF(l, t, r, b))
                                    } else {
                                        val pageList = highlightBoxesByPage[safeActiveIndex]?.toMutableList() ?: mutableListOf()
                                        pageList.add(RectF(l, t, r, b))
                                        highlightBoxesByPage[safeActiveIndex] = pageList
                                    }
                                }
                            }
                            drawStart = null
                            drawEnd = null
                        },
                        onDragCancel = { drawStart = null; drawEnd = null },
                    )
                } else {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val next = (zoomScale * zoom).coerceIn(1f, 4f)
                        zoomScale = next
                        if (next <= 1.02f) {
                            panOffset = Offset.Zero
                            swipeAccumX += pan.x
                            if (swipeAccumX < -120f && safeActiveIndex < pages.lastIndex) {
                                activeIndex = safeActiveIndex + 1
                                swipeAccumX = 0f
                            } else if (swipeAccumX > 120f && safeActiveIndex > 0) {
                                activeIndex = safeActiveIndex - 1
                                swipeAccumX = 0f
                            }
                        } else {
                            swipeAccumX = 0f
                            panOffset = Offset(
                                (panOffset.x + pan.x).coerceIn(-450f * (next - 1f), 450f * (next - 1f)),
                                (panOffset.y + pan.y).coerceIn(-450f * (next - 1f), 450f * (next - 1f)),
                            )
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (pv != null && !pv.isRecycled) {
            val imgBmp = remember(pv) { pv.asImageBitmap() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                    },
            ) {
            Image(
                bitmap = imgBmp,
                contentDescription = "PDF page preview",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
                contentScale = ContentScale.Fit,
            )

            // Live overlays matched pixel-for-pixel to ContentScale.Fit rectangle AND zoom layer
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pad = 6.dp.toPx()
                val availW = (size.width - pad * 2f).coerceAtLeast(1f)
                val availH = (size.height - pad * 2f).coerceAtLeast(1f)
                val sc = minOf(availW / pv.width.coerceAtLeast(1), availH / pv.height.coerceAtLeast(1))
                val drawW = pv.width * sc
                val drawH = pv.height * sc
                val ox = (size.width - drawW) * 0.5f
                val oy = (size.height - drawH) * 0.5f

                // Redactions
                if (toolId == "pdf_redact") {
                    redactionBoxes.forEach { nr ->
                        drawRect(
                            color = Color.Black,
                            topLeft = Offset(ox + nr.left * drawW, oy + nr.top * drawH),
                            size = Size((nr.right - nr.left) * drawW, (nr.bottom - nr.top) * drawH),
                        )
                    }
                }
                // Reader highlights — strictly scoped to exact page index
                if (toolId == "pdf_viewer") {
                    val pageHighlights = highlightBoxesByPage[safeActiveIndex].orEmpty()
                    pageHighlights.forEach { nr ->
                        drawRect(
                            color = Color(0x66FFEB3B),
                            topLeft = Offset(ox + nr.left * drawW, oy + nr.top * drawH),
                            size = Size((nr.right - nr.left) * drawW, (nr.bottom - nr.top) * drawH),
                        )
                    }
                }
                // Live 120fps Crop PDF margin preview overlay
                if (toolId == "pdf_crop" && (cropLeft > 0.005f || cropTop > 0.005f || cropRight > 0.005f || cropBottom > 0.005f)) {
                    val cl = ox + cropLeft * drawW
                    val ct = oy + cropTop * drawH
                    val cr = ox + (1f - cropRight) * drawW
                    val cb = oy + (1f - cropBottom) * drawH
                    val shade = Color.Black.copy(alpha = 0.48f)
                    if (ct > oy) drawRect(shade, Offset(ox, oy), Size(drawW, ct - oy))
                    if (cb < oy + drawH) drawRect(shade, Offset(ox, cb), Size(drawW, oy + drawH - cb))
                    if (cl > ox) drawRect(shade, Offset(ox, ct), Size(cl - ox, (cb - ct).coerceAtLeast(0f)))
                    if (cr < ox + drawW) drawRect(shade, Offset(cr, ct), Size(ox + drawW - cr, (cb - ct).coerceAtLeast(0f)))
                    drawRect(
                        color = Color(0xFF38BDF8),
                        topLeft = Offset(cl, ct),
                        size = Size((cr - cl).coerceAtLeast(1f), (cb - ct).coerceAtLeast(1f)),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f),
                    )
                }
                // Active drag rect
                val s = drawStart
                val e = drawEnd
                if (s != null && e != null) {
                    drawRect(
                        color = if (toolId == "pdf_redact") Color.Red.copy(alpha = 0.45f) else Color(0x88FFEB3B),
                        topLeft = Offset(minOf(s.x, e.x), minOf(s.y, e.y)),
                        size = Size(kotlin.math.abs(e.x - s.x), kotlin.math.abs(e.y - s.y)),
                    )
                }
                // Live watermark preview
                if (toolId == "pdf_watermark" && wmText.isNotBlank()) {
                    val c = Color(wmColor).copy(alpha = wmAlpha.coerceIn(0.08f, 0.75f))
                    val stepY = drawH / 3f
                    val centers = if (wmTiled) {
                        listOf(
                            Offset(ox + drawW * 0.25f, oy + stepY * 0.5f),
                            Offset(ox + drawW * 0.75f, oy + stepY * 0.5f),
                            Offset(ox + drawW * 0.5f, oy + drawH * 0.5f),
                            Offset(ox + drawW * 0.25f, oy + drawH - stepY * 0.5f),
                            Offset(ox + drawW * 0.75f, oy + drawH - stepY * 0.5f),
                        )
                    } else listOf(Offset(ox + drawW * 0.5f, oy + drawH * 0.5f))
                    centers.forEach { pt ->
                        rotate(degrees = if (wmDiagonal) -34f else 0f, pivot = pt) {
                            val barW = drawW * (0.45f * wmScale.coerceIn(0.4f, 1.5f))
                            val barH = 14f * wmScale
                            drawRoundRect(
                                color = c,
                                topLeft = Offset(pt.x - barW * 0.5f, pt.y - barH * 0.5f),
                                size = Size(barW, barH),
                            )
                        }
                    }
                }
            }

            }

            // Live signature image overlay positioned accurately via X/Y/Size sliders
            if (toolId == "pdf_sign" && liveSigBmp != null && !liveSigBmp.isRecycled) {
                val sigImg = remember(liveSigBmp) { liveSigBmp.asImageBitmap() }
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        bitmap = sigImg,
                        contentDescription = "Live signature preview",
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .graphicsLayer {
                                val pad = 6.dp.toPx()
                                val availW = (size.width - pad * 2f).coerceAtLeast(1f)
                                val availH = (size.height - pad * 2f).coerceAtLeast(1f)
                                val sc = minOf(availW / pv.width.coerceAtLeast(1), availH / pv.height.coerceAtLeast(1))
                                val drawW = pv.width * sc
                                val drawH = pv.height * sc
                                val ox = (size.width - drawW) * 0.5f
                                val oy = (size.height - drawH) * 0.5f
                                translationX = ox + sigNormX * drawW - (size.width * sigScale * 0.5f)
                                translationY = oy + sigNormY * drawH - (size.height * sigScale * 0.25f)
                                scaleX = sigScale.coerceIn(0.12f, 0.7f) * 2.2f
                                scaleY = sigScale.coerceIn(0.12f, 0.7f) * 2.2f
                            },
                        contentScale = ContentScale.Fit,
                    )
                }
            }

            // Live page number & header/footer preview badge
            if (toolId == "pdf_page_numbers") {
                val label = numFormat.replace("{n}", "${safeActiveIndex + 1}").replace("{total}", "${pages.size}")
                val posAlign = when (numPosition) {
                    PdfNumberPosition.BOTTOM_CENTER -> Alignment.BottomCenter
                    PdfNumberPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
                    PdfNumberPosition.BOTTOM_LEFT -> Alignment.BottomStart
                    PdfNumberPosition.TOP_CENTER -> Alignment.TopCenter
                    PdfNumberPosition.TOP_RIGHT -> Alignment.TopEnd
                    PdfNumberPosition.TOP_LEFT -> Alignment.TopStart
                }
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier
                        .align(posAlign)
                        .padding(14.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }

            // Live watermark text chip
            if (toolId == "pdf_watermark" && wmText.isNotBlank()) {
                Text(
                    text = wmText,
                    fontSize = (16f * wmScale.coerceIn(0.6f, 1.5f)).sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(wmColor).copy(alpha = wmAlpha.coerceIn(0.12f, 0.85f)),
                    modifier = Modifier.graphicsLayer { rotationZ = if (wmDiagonal) -34f else 0f },
                )
            }
        } else {
            Text(
                text = if (isBusy) "Loading PDF..." else "Tap Add PDF to get started",
                fontSize = 13.sp,
                color = palette.secondaryInk,
            )
        }

        // PDF Reader Top-Right Three-Dot Overflow Menu
        if (toolId == "pdf_viewer") {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
            ) {
                GlassCircle(onClick = { readerMenuOpen = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Reader options",
                        tint = palette.primaryInk,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(expanded = readerMenuOpen, onDismissRequest = { readerMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Open PDF") },
                        onClick = { readerMenuOpen = false; pdfPicker.launch(arrayOf("application/pdf")) },
                    )
                    DropdownMenuItem(
                        text = { Text("Find Text") },
                        onClick = { readerMenuOpen = false; findDialogOpen = true },
                    )
                    DropdownMenuItem(
                        text = { Text(if (readerHighlightMode) "Stop Highlighting" else "Highlight Text") },
                        onClick = { readerMenuOpen = false; readerHighlightMode = !readerHighlightMode },
                    )
                    DropdownMenuItem(
                        text = { Text("Pin Current Page") },
                        onClick = {
                            readerMenuOpen = false
                            val ref = currentRef ?: return@DropdownMenuItem
                            pinPrefs.edit().putInt("pin_${ref.sourceName}", safeActiveIndex).apply()
                            onToast("Pinned Page ${safeActiveIndex + 1} of ${ref.sourceName}")
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (invertColors) "Normal Colors" else "Night Invert") },
                        onClick = { readerMenuOpen = false; invertColors = !invertColors },
                    )
                    DropdownMenuItem(
                        text = { Text(if (grayscaleEnabled) "Color Mode" else "Grayscale Mode") },
                        onClick = { readerMenuOpen = false; grayscaleEnabled = !grayscaleEnabled },
                    )
                }
            }
            if (pages.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Prev", color = Color.White, fontSize = 11.sp, modifier = Modifier.clickable { if (safeActiveIndex > 0) activeIndex = safeActiveIndex - 1 })
                    Text("${safeActiveIndex + 1} / ${pages.size}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Next", color = Color.White, fontSize = 11.sp, modifier = Modifier.clickable { if (safeActiveIndex < pages.lastIndex) activeIndex = safeActiveIndex + 1 })
                }
            }
        }

        if (isBusy) {
            CircularProgressIndicator(modifier = Modifier.size(32.dp), color = palette.accentSky)
        }
    }

    // Minimal bar when PDF Reader is open in full-screen mode
    if (toolId == "pdf_viewer") {
        Spacer(Modifier.height(6.dp))
        ScrollablePillRow {
            GlassChip(label = if (pages.isEmpty()) "Open PDF" else "Open Another", selected = true, onClick = { pdfPicker.launch(arrayOf("application/pdf")) })
            if (pages.isNotEmpty()) {
                GlassChip(label = "Undo", selected = undoStack.isNotEmpty(), onClick = { performUndo() })
                GlassChip(label = "Pin Page ${safeActiveIndex + 1}", selected = false, onClick = {
                    val ref = currentRef ?: return@GlassChip
                    pinPrefs.edit().putInt("pin_${ref.sourceName}", safeActiveIndex).apply()
                    onToast("Pinned Page ${safeActiveIndex + 1}")
                })
                GlassChip(label = if (readerHighlightMode) "Highlighting On" else "Highlight", selected = readerHighlightMode, onClick = { readerHighlightMode = !readerHighlightMode })
            }
        }
        return
    }

    Spacer(Modifier.height(8.dp))

    if (pv != null && !pv.isRecycled) {
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GlassChip(
                label = if (showFiveWayZoom) "Hide 5-Way Zoom" else "5-Way Zoom",
                selected = showFiveWayZoom || zoomScale > 1.05f,
                onClick = { showFiveWayZoom = !showFiveWayZoom },
            )
            if (zoomScale > 1.05f) {
                Text(
                    text = "${"%.1f".format(zoomScale)}×",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.accentSky,
                )
                GlassChip(label = "Reset 1×", selected = false, onClick = { zoomScale = 1f; panOffset = Offset.Zero })
            }
        }
        if (showFiveWayZoom) {
            val maxPanPx = (450f * (zoomScale - 1f)).coerceAtLeast(1f)
            FiveWayZoomPanel(
                zoom = zoomScale,
                panX = if (zoomScale <= 1.02f) 0f else (panOffset.x / maxPanPx).coerceIn(-1f, 1f),
                panY = if (zoomScale <= 1.02f) 0f else (panOffset.y / maxPanPx).coerceIn(-1f, 1f),
                minZoom = 1f,
                maxZoom = 4f,
                maxPan = 1f,
                label = "Zoom",
                onZoomChange = { z ->
                    zoomScale = z
                    if (z <= 1.02f) panOffset = Offset.Zero
                },
                onPanChange = { nx, ny ->
                    val mp = (450f * (zoomScale - 1f)).coerceAtLeast(1f)
                    panOffset = Offset(nx * mp, ny * mp)
                },
                onReset = { zoomScale = 1f; panOffset = Offset.Zero },
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
    }

    // ─── SCROLLABLE CONTROLS FOR EDITING PDF TOOLS ───
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (pages.isNotEmpty()) {
            // Navigation + Undo + Zoom
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassChip(label = "Prev", selected = false, onClick = { if (safeActiveIndex > 0) activeIndex = safeActiveIndex - 1 })
                Text("${safeActiveIndex + 1}/${pages.size}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                GlassChip(label = "Next", selected = false, onClick = { if (safeActiveIndex < pages.lastIndex) activeIndex = safeActiveIndex + 1 })
                GlassChip(label = "Undo (${undoStack.size})", selected = undoStack.isNotEmpty(), onClick = { performUndo() })
                if (toolId != "pdf_redact") {
                    Spacer(Modifier.weight(1f))
                    Text("${String.format("%.1f", zoomScale)}×", fontSize = 11.sp, color = palette.secondaryInk)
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
                        Text("${idx + 1}${if (ref.rotationDeg != 0) " · ${ref.rotationDeg}°" else ""}", fontSize = 10.sp, color = palette.primaryInk, maxLines = 1)
                        if (toolId == "pdf_organize" || toolId == "pdf_extract_pages") {
                            Text(
                                text = if (ref.selected) "Keep" else "Drop",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (ref.selected) palette.accentSky else Color(0xFFE53935),
                                modifier = Modifier.clickable {
                                    pushUndo()
                                    pages[idx] = ref.copy(selected = !ref.selected)
                                },
                            )
                        }
                    }
                }
            }
        }

        // Source Picker Row
        ScrollablePillRow {
            GlassChip(label = if (pages.isEmpty()) "Add PDF(s)" else "Add More PDFs", selected = true, onClick = { pdfPicker.launch(arrayOf("application/pdf")) })
            if (pages.isNotEmpty()) {
                GlassChip(label = "Clear All", selected = false, onClick = {
                    pushUndo()
                    pages.clear()
                    activeIndex = 0
                    redactionBoxes.clear()
                    ocrText = ""
                })
            }
        }

        // Universal Page Scope Selector (This / All / Certain Pages)
        if (pages.isNotEmpty() && toolId !in setOf("pdf_merge", "pdf_organize")) {
            ScrollablePillRow {
                PdfPageScope.entries.forEach { sc ->
                    GlassChip(label = sc.label, selected = pageScope == sc, onClick = { pageScope = sc })
                }
            }
            if (pageScope == PdfPageScope.CERTAIN_PAGES) {
                OutlinedTextField(
                    value = rangeText,
                    onValueChange = { rangeText = it },
                    label = { Text("Pages (e.g. 1-3, 5)", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        OutlinedTextField(
            value = exportName,
            onValueChange = { exportName = it },
            label = { Text("Rename export file (optional)", fontSize = 12.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        // ─── TOOL-SPECIFIC CONTROLS ───
        when (toolId) {
            "pdf_merge" -> {
                if (pages.size >= 2) {
                    ScrollablePillRow {
                        GlassChip(label = "Move Left", selected = false, onClick = {
                            if (safeActiveIndex > 0) {
                                pushUndo()
                                val item = pages.removeAt(safeActiveIndex)
                                pages.add(safeActiveIndex - 1, item)
                                activeIndex = safeActiveIndex - 1
                            }
                        })
                        GlassChip(label = "Move Right", selected = false, onClick = {
                            if (safeActiveIndex < pages.lastIndex) {
                                pushUndo()
                                val item = pages.removeAt(safeActiveIndex)
                                pages.add(safeActiveIndex + 1, item)
                                activeIndex = safeActiveIndex + 1
                            }
                        })
                    }
                }
                GlassChip(label = "Export Merged PDF (${pages.size} pages)", selected = pages.isNotEmpty(), onClick = {
                    if (isBusy || pages.isEmpty()) { if (pages.isEmpty()) onToast("Add a PDF first"); return@GlassChip }
                    scope.launch {
                        onBusyChange(true)
                        try {
                            val bytes = PdfSuiteProcessor.buildPdf(pages.toList())
                            saveResult(resolvedName("Croply_Merged", "pdf"), "application/pdf", bytes)
                        } catch (ce: CancellationException) { throw ce }
                        catch (t: Throwable) { onToast("Merge failed: ${t.message ?: "unknown"}") }
                        finally { onBusyChange(false) }
                    }
                })
            }

            "pdf_split" -> {
                ScrollablePillRow {
                    GlassChip(label = "Export Range PDF", selected = pages.isNotEmpty(), onClick = {
                        if (isBusy) return@GlassChip
                        val target = resolvedScopePages()
                        if (target.isEmpty()) { onToast("No valid pages selected"); return@GlassChip }
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(target)
                                saveResult(resolvedName("Croply_Split", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Split failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    })
                    GlassChip(label = "Split to ZIP", selected = false, onClick = {
                        if (isBusy) return@GlassChip
                        val target = resolvedScopePages()
                        if (target.isEmpty()) { onToast("No valid pages selected"); return@GlassChip }
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val zip = PdfSuiteProcessor.exportSplitAsZip(target)
                                saveResult(resolvedName("Croply_SplitPages", "zip"), "application/zip", zip)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("ZIP export failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    })
                }
            }

            "pdf_organize" -> {
                // Includes full Remove Pages functionality (Keep/Drop, Drop Even/Odd, Duplicate, Rotate, Delete)
                ScrollablePillRow {
                    GlassChip(label = "Move Left", selected = false, onClick = {
                        if (pages.size > 1 && safeActiveIndex > 0) {
                            pushUndo()
                            val item = pages.removeAt(safeActiveIndex)
                            pages.add(safeActiveIndex - 1, item)
                            activeIndex = safeActiveIndex - 1
                        }
                    })
                    GlassChip(label = "Move Right", selected = false, onClick = {
                        if (pages.size > 1 && safeActiveIndex < pages.lastIndex) {
                            pushUndo()
                            val item = pages.removeAt(safeActiveIndex)
                            pages.add(safeActiveIndex + 1, item)
                            activeIndex = safeActiveIndex + 1
                        }
                    })
                    GlassChip(label = "Duplicate", selected = false, onClick = {
                        val ref = pages.getOrNull(safeActiveIndex) ?: return@GlassChip
                        pushUndo()
                        val copyThumb = ref.thumb.copy(ref.thumb.config ?: Bitmap.Config.ARGB_8888, false)
                        pages.add(safeActiveIndex + 1, ref.copy(id = "${ref.id}_dup_${UUID.randomUUID().toString().take(4)}", thumb = copyThumb))
                        activeIndex = safeActiveIndex + 1
                    })
                    GlassChip(label = "Rotate 90°", selected = false, onClick = {
                        val ref = pages.getOrNull(safeActiveIndex) ?: return@GlassChip
                        pushUndo()
                        pages[safeActiveIndex] = ref.copy(rotationDeg = (ref.rotationDeg + 90) % 360)
                    })
                    GlassChip(label = "Delete Page", selected = false, onClick = {
                        if (pages.isEmpty()) return@GlassChip
                        pushUndo()
                        pages.removeAt(safeActiveIndex)
                        activeIndex = safeActiveIndex.coerceAtMost((pages.size - 1).coerceAtLeast(0))
                    })
                }
                ScrollablePillRow {
                    GlassChip(label = "Keep All", selected = false, onClick = {
                        pushUndo()
                        for (i in pages.indices) pages[i] = pages[i].copy(selected = true)
                    })
                    GlassChip(label = "Drop Even", selected = false, onClick = {
                        pushUndo()
                        for (i in pages.indices) pages[i] = pages[i].copy(selected = (i + 1) % 2 == 1)
                    })
                    GlassChip(label = "Drop Odd", selected = false, onClick = {
                        pushUndo()
                        for (i in pages.indices) pages[i] = pages[i].copy(selected = (i + 1) % 2 == 0)
                    })
                }
                GlassChip(label = "Export Organized PDF (${pages.count { it.selected }} kept)", selected = pages.any { it.selected }, onClick = {
                    if (isBusy) return@GlassChip
                    val kept = pages.filter { it.selected }
                    if (kept.isEmpty()) { onToast("Keep at least one page"); return@GlassChip }
                    scope.launch {
                        onBusyChange(true)
                        try {
                            val bytes = PdfSuiteProcessor.buildPdf(kept)
                            saveResult(resolvedName("Croply_Organized", "pdf"), "application/pdf", bytes)
                        } catch (ce: CancellationException) { throw ce }
                        catch (t: Throwable) { onToast("Export failed: ${t.message ?: "unknown"}") }
                        finally { onBusyChange(false) }
                    }
                })
            }

            "pdf_rotate" -> {
                ScrollablePillRow {
                    GlassChip(label = "This -90°", selected = false, onClick = {
                        val ref = pages.getOrNull(safeActiveIndex) ?: return@GlassChip
                        pushUndo()
                        pages[safeActiveIndex] = ref.copy(rotationDeg = (ref.rotationDeg + 270) % 360)
                    })
                    GlassChip(label = "This +90°", selected = false, onClick = {
                        val ref = pages.getOrNull(safeActiveIndex) ?: return@GlassChip
                        pushUndo()
                        pages[safeActiveIndex] = ref.copy(rotationDeg = (ref.rotationDeg + 90) % 360)
                    })
                    GlassChip(label = "This 180°", selected = false, onClick = {
                        val ref = pages.getOrNull(safeActiveIndex) ?: return@GlassChip
                        pushUndo()
                        pages[safeActiveIndex] = ref.copy(rotationDeg = (ref.rotationDeg + 180) % 360)
                    })
                    GlassChip(label = "All +90°", selected = false, onClick = {
                        pushUndo()
                        for (i in pages.indices) pages[i] = pages[i].copy(rotationDeg = (pages[i].rotationDeg + 90) % 360)
                    })
                }
                GlassChip(label = "Export Rotated PDF", selected = pages.isNotEmpty(), onClick = {
                    if (isBusy || pages.isEmpty()) return@GlassChip
                    scope.launch {
                        onBusyChange(true)
                        try {
                            val bytes = PdfSuiteProcessor.buildPdf(resolvedScopePages())
                            saveResult(resolvedName("Croply_Rotated", "pdf"), "application/pdf", bytes)
                        } catch (ce: CancellationException) { throw ce }
                        catch (t: Throwable) { onToast("Rotate failed: ${t.message ?: "unknown"}") }
                        finally { onBusyChange(false) }
                    }
                })
            }

            "pdf_extract_pages" -> {
                // Absorbs PDF to Images: save 1 page directly as PNG/JPEG, or multiple as ZIP
                ScrollablePillRow {
                    GlassChip(label = "JPEG", selected = exportAsJpeg, onClick = { exportAsJpeg = true })
                    GlassChip(label = "PNG", selected = !exportAsJpeg, onClick = { exportAsJpeg = false })
                    listOf(1200, 1600, 2200).forEach { edge ->
                        GlassChip(label = "${edge}px", selected = imgExportEdge == edge, onClick = { imgExportEdge = edge })
                    }
                }
                ScrollablePillRow {
                    GlassChip(label = "Export as PDF", selected = pages.isNotEmpty(), onClick = {
                        if (isBusy) return@GlassChip
                        val target = resolvedScopePages()
                        if (target.isEmpty()) { onToast("No pages selected"); return@GlassChip }
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(target)
                                saveResult(resolvedName("Croply_Extracted", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Extract failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    })
                    GlassChip(label = "Save as Image${if (exportAsJpeg) " (JPEG)" else " (PNG)"}", selected = false, onClick = {
                        if (isBusy) return@GlassChip
                        val target = resolvedScopePages()
                        if (target.isEmpty()) { onToast("No pages selected"); return@GlassChip }
                        scope.launch {
                            onBusyChange(true)
                            try {
                                if (target.size == 1) {
                                    val bmp = PdfSuiteProcessor.renderPage(target.first(), maxEdge = imgExportEdge, forPrint = true)
                                    try {
                                        val baos = ByteArrayOutputStream()
                                        val fmt = if (exportAsJpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
                                        bmp.compress(fmt, if (exportAsJpeg) 92 else 100, baos)
                                        val ext = if (exportAsJpeg) "jpg" else "png"
                                        val mime = if (exportAsJpeg) "image/jpeg" else "image/png"
                                        saveResult(resolvedName("Croply_PdfPage", ext), mime, baos.toByteArray())
                                    } finally {
                                        if (!bmp.isRecycled) bmp.recycle()
                                    }
                                } else {
                                    val zip = PdfSuiteProcessor.exportPagesAsImageZip(target, asJpeg = exportAsJpeg, maxEdge = imgExportEdge)
                                    saveResult(resolvedName("Croply_PdfImages", "zip"), "application/zip", zip)
                                }
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Image export failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    })
                }
            }

            "pdf_compress" -> {
                ScrollablePillRow {
                    PdfCompressLevel.entries.forEach { lvl ->
                        GlassChip(label = lvl.label, selected = compressLevel == lvl, onClick = { compressLevel = lvl })
                    }
                }
                GlassChip(label = "Export Compressed PDF", selected = pages.isNotEmpty(), onClick = {
                    if (isBusy) return@GlassChip
                    val target = resolvedScopePages()
                    if (target.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                    scope.launch {
                        onBusyChange(true)
                        try {
                            val bytes = PdfSuiteProcessor.buildPdf(target, maxEdge = compressLevel.maxEdge, jpegQuality = compressLevel.jpegQuality, forPrint = false)
                            saveResult(resolvedName("Croply_Compressed", "pdf"), "application/pdf", bytes)
                        } catch (ce: CancellationException) { throw ce }
                        catch (t: Throwable) { onToast("Compress failed: ${t.message ?: "unknown"}") }
                        finally { onBusyChange(false) }
                    }
                })
            }

            "pdf_grayscale" -> {
                ScrollablePillRow {
                    GlassChip(label = "Grayscale", selected = grayscaleEnabled, onClick = { grayscaleEnabled = !grayscaleEnabled })
                    GlassChip(label = "Invert Preview", selected = invertColors, onClick = { invertColors = !invertColors })
                }
                GlassChip(label = "Export Grayscale PDF", selected = pages.isNotEmpty(), onClick = {
                    if (isBusy) return@GlassChip
                    val target = resolvedScopePages()
                    if (target.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                    scope.launch {
                        onBusyChange(true)
                        try {
                            val bytes = PdfSuiteProcessor.buildPdf(target, grayscale = true)
                            saveResult(resolvedName("Croply_Grayscale", "pdf"), "application/pdf", bytes)
                        } catch (ce: CancellationException) { throw ce }
                        catch (t: Throwable) { onToast("Export failed: ${t.message ?: "unknown"}") }
                        finally { onBusyChange(false) }
                    }
                })
            }

            "pdf_sign" -> {
                Text("Draw your signature — live preview appears directly on the PDF page above.", fontSize = 11.sp, color = palette.secondaryInk)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(115.dp)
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
                                        pushUndo()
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
                                val path = Path().apply {
                                    moveTo(st.points.first().x, st.points.first().y)
                                    for (i in 1 until st.points.size) lineTo(st.points[i].x, st.points[i].y)
                                }
                                drawPath(path, Color(st.color), style = Stroke(width = st.widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                        if (sigActivePts.size >= 2) {
                            val path = Path().apply {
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
                    GlassChip(label = "Clear", selected = false, onClick = { pushUndo(); sigStrokes.clear() })
                }
                Text("X: ${(sigNormX * 100).toInt()}%  ·  Y: ${(sigNormY * 100).toInt()}%  ·  Size: ${(sigScale * 100).toInt()}%", fontSize = 11.sp, color = palette.secondaryInk)
                Slider(value = sigNormX, onValueChange = { sigNormX = it }, valueRange = 0.08f..0.92f)
                Slider(value = sigNormY, onValueChange = { sigNormY = it }, valueRange = 0.08f..0.92f)
                Slider(value = sigScale, onValueChange = { sigScale = it }, valueRange = 0.12f..0.65f)
                GlassChip(label = "Export Signed PDF", selected = pages.isNotEmpty() && sigStrokes.isNotEmpty(), onClick = {
                    if (isBusy) return@GlassChip
                    val target = resolvedScopePages()
                    val sigBmp = renderSignatureBitmap()
                    if (target.isEmpty() || sigBmp == null) { onToast("Add a PDF and draw a signature first"); return@GlassChip }
                    scope.launch {
                        onBusyChange(true)
                        try {
                            val bytes = PdfSuiteProcessor.buildPdf(
                                pages = target,
                                signatureBitmap = sigBmp,
                                signaturePageIndex = -1,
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
                })
            }

            "pdf_watermark" -> {
                OutlinedTextField(value = wmText, onValueChange = { wmText = it }, label = { Text("Watermark text", fontSize = 12.sp) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ScrollablePillRow {
                    GlassChip(label = "Diagonal", selected = wmDiagonal, onClick = { wmDiagonal = !wmDiagonal })
                    GlassChip(label = "Tiled", selected = wmTiled, onClick = { wmTiled = !wmTiled })
                    GlassChip(label = "Gray", selected = wmColor == AndroidColor.rgb(120, 120, 130), onClick = { wmColor = AndroidColor.rgb(120, 120, 130) })
                    GlassChip(label = "Red", selected = wmColor == AndroidColor.rgb(190, 40, 40), onClick = { wmColor = AndroidColor.rgb(190, 40, 40) })
                    GlassChip(label = "Blue", selected = wmColor == AndroidColor.rgb(30, 80, 180), onClick = { wmColor = AndroidColor.rgb(30, 80, 180) })
                    GlassChip(label = "Black", selected = wmColor == AndroidColor.BLACK, onClick = { wmColor = AndroidColor.BLACK })
                }
                Text("Opacity: ${(wmAlpha * 100).toInt()}%  ·  Scale: ${String.format("%.1f", wmScale)}×", fontSize = 11.sp, color = palette.secondaryInk)
                Slider(value = wmAlpha, onValueChange = { wmAlpha = it }, valueRange = 0.08f..0.75f)
                Slider(value = wmScale, onValueChange = { wmScale = it }, valueRange = 0.5f..1.9f)
                GlassChip(label = "Export Watermarked PDF", selected = pages.isNotEmpty() && wmText.isNotBlank(), onClick = {
                    if (isBusy) return@GlassChip
                    val target = resolvedScopePages()
                    if (target.isEmpty() || wmText.isBlank()) { onToast("Add a PDF and enter watermark text"); return@GlassChip }
                    scope.launch {
                        onBusyChange(true)
                        try {
                            val bytes = PdfSuiteProcessor.buildPdf(target, watermark = PdfWatermarkConfig(wmText, wmColor, wmAlpha, wmScale, wmTiled, wmDiagonal))
                            saveResult(resolvedName("Croply_Watermarked", "pdf"), "application/pdf", bytes)
                        } catch (ce: CancellationException) { throw ce }
                        catch (t: Throwable) { onToast("Watermark failed: ${t.message ?: "unknown"}") }
                        finally { onBusyChange(false) }
                    }
                })
            }

            "pdf_page_numbers" -> {
                OutlinedTextField(value = numFormat, onValueChange = { numFormat = it }, label = { Text("Format ({n} = page, {total} = count)", fontSize = 12.sp) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = headerText, onValueChange = { headerText = it }, label = { Text("Header text (optional)", fontSize = 12.sp) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = footerText, onValueChange = { footerText = it }, label = { Text("Footer text (optional)", fontSize = 12.sp) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ScrollablePillRow {
                    PdfNumberPosition.entries.forEach { pos ->
                        GlassChip(label = pos.label, selected = numPosition == pos, onClick = { numPosition = pos })
                    }
                }
                Text("Font size: ${numFontPt.toInt()} pt", fontSize = 11.sp, color = palette.secondaryInk)
                Slider(value = numFontPt, onValueChange = { numFontPt = it }, valueRange = 8f..22f)
                GlassChip(label = "Export Numbered PDF", selected = pages.isNotEmpty(), onClick = {
                    if (isBusy) return@GlassChip
                    val target = resolvedScopePages()
                    if (target.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                    scope.launch {
                        onBusyChange(true)
                        try {
                            val bytes = PdfSuiteProcessor.buildPdf(target, numbering = PdfPageNumberConfig(numFormat, headerText, footerText, numPosition, numFontPt))
                            saveResult(resolvedName("Croply_Numbered", "pdf"), "application/pdf", bytes)
                        } catch (ce: CancellationException) { throw ce }
                        catch (t: Throwable) { onToast("Export failed: ${t.message ?: "unknown"}") }
                        finally { onBusyChange(false) }
                    }
                })
            }

            "pdf_crop" -> {
                Text("Left: ${(cropLeft * 100).toInt()}%  ·  Top: ${(cropTop * 100).toInt()}%", fontSize = 11.sp, color = palette.secondaryInk)
                Slider(value = cropLeft, onValueChange = { cropLeft = it }, valueRange = 0f..0.47f)
                Slider(value = cropTop, onValueChange = { cropTop = it }, valueRange = 0f..0.47f)
                Text("Right: ${(cropRight * 100).toInt()}%  ·  Bottom: ${(cropBottom * 100).toInt()}%", fontSize = 11.sp, color = palette.secondaryInk)
                Slider(value = cropRight, onValueChange = { cropRight = it }, valueRange = 0f..0.47f)
                Slider(value = cropBottom, onValueChange = { cropBottom = it }, valueRange = 0f..0.47f)
                Spacer(Modifier.height(4.dp))
                Text("Change Page Size", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                ScrollablePillRow {
                    PdfPageSizeSpec.entries.forEach { sz ->
                        GlassChip(label = sz.label, selected = cropPageSize == sz, onClick = { cropPageSize = sz })
                    }
                }
                if (cropPageSize != PdfPageSizeSpec.ORIGINAL) {
                    ScrollablePillRow {
                        PdfPageScaleMode.entries.forEach { sm ->
                            GlassChip(label = sm.label, selected = cropScaleMode == sm, onClick = { cropScaleMode = sm })
                        }
                    }
                }
                ScrollablePillRow {
                    GlassChip(label = "Reset Crop", selected = false, onClick = { cropLeft = 0f; cropTop = 0f; cropRight = 0f; cropBottom = 0f; cropPageSize = PdfPageSizeSpec.ORIGINAL })
                    GlassChip(label = "Export Cropped PDF", selected = pages.isNotEmpty(), onClick = {
                        if (isBusy) return@GlassChip
                        val target = resolvedScopePages()
                        if (target.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfSuiteProcessor.buildPdf(
                                    pages = target,
                                    crop = PdfCropMargins(cropLeft, cropTop, cropRight, cropBottom),
                                    targetPageSize = cropPageSize,
                                    targetScaleMode = cropScaleMode,
                                )
                                saveResult(resolvedName("Croply_Cropped", "pdf"), "application/pdf", bytes)
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Crop failed: ${t.message ?: "unknown"}") }
                            finally { onBusyChange(false) }
                        }
                    })
                }
            }

            "pdf_redact" -> {
                Text("Drag directly across the PDF page above to burn permanent black redaction boxes (${redactionBoxes.size}).", fontSize = 12.sp, color = palette.secondaryInk)
                ScrollablePillRow {
                    GlassChip(label = "Undo Box", selected = false, onClick = {
                        if (redactionBoxes.isNotEmpty()) { pushUndo(); redactionBoxes.removeAt(redactionBoxes.lastIndex) }
                    })
                    GlassChip(label = "Clear Boxes", selected = false, onClick = { pushUndo(); redactionBoxes.clear() })
                }
                GlassChip(label = "Export Redacted PDF", selected = pages.isNotEmpty() && redactionBoxes.isNotEmpty(), onClick = {
                    if (isBusy) return@GlassChip
                    val target = resolvedScopePages()
                    if (target.isEmpty() || redactionBoxes.isEmpty()) { onToast("Add a PDF and draw a redaction box"); return@GlassChip }
                    scope.launch {
                        onBusyChange(true)
                        try {
                            val bytes = PdfSuiteProcessor.buildPdf(target, redactionRectsNorm = redactionBoxes.toList(), redactionPageIndex = -1)
                            saveResult(resolvedName("Croply_Redacted", "pdf"), "application/pdf", bytes)
                        } catch (ce: CancellationException) { throw ce }
                        catch (t: Throwable) { onToast("Redact failed: ${t.message ?: "unknown"}") }
                        finally { onBusyChange(false) }
                    }
                })
            }

            "pdf_ocr" -> {
                ScrollablePillRow {
                    GlassChip(label = if (ocrRunning) "Scanning..." else "OCR Scope Pages", selected = pages.isNotEmpty(), onClick = {
                        if (ocrRunning || isBusy) return@GlassChip
                        val target = resolvedScopePages()
                        if (target.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                        scope.launch {
                            ocrRunning = true
                            val engine = OcrEngine()
                            try {
                                val sb = StringBuilder()
                                target.forEachIndexed { idx, ref ->
                                    coroutineContext.ensureActive()
                                    val bmp = PdfSuiteProcessor.renderPage(ref, maxEdge = 1500, forPrint = true)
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
                            finally { engine.close(); ocrRunning = false }
                        }
                    })
                    if (ocrText.isNotBlank()) {
                        GlassChip(label = "Copy Text", selected = false, onClick = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("PDF OCR", ocrText))
                            onToast("Copied OCR text to clipboard")
                        })
                        GlassChip(label = "Save .txt", selected = false, onClick = {
                            if (isBusy) return@GlassChip
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    saveResult(resolvedName("Croply_PdfOcr", "txt"), "text/plain", ocrText.toByteArray(Charsets.UTF_8))
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Save failed: ${t.message ?: "unknown"}") }
                                finally { onBusyChange(false) }
                            }
                        })
                    }
                }
                if (ocrText.isNotBlank()) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(ocrText, fontSize = 12.sp, color = palette.primaryInk, maxLines = 18, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            "pdf_repair" -> {
                ScrollablePillRow {
                    GlassChip(label = "High DPI (1800px)", selected = repairHighRes, onClick = { repairHighRes = true })
                    GlassChip(label = "Balanced (1400px)", selected = !repairHighRes, onClick = { repairHighRes = false })
                }
                GlassChip(label = "Repair & Export PDF", selected = pages.isNotEmpty(), onClick = {
                    if (isBusy) return@GlassChip
                    val target = resolvedScopePages()
                    if (target.isEmpty()) { onToast("Add a PDF first"); return@GlassChip }
                    scope.launch {
                        onBusyChange(true)
                        try {
                            val bytes = PdfSuiteProcessor.buildPdf(target, maxEdge = if (repairHighRes) 1800 else 1400)
                            saveResult(resolvedName("Croply_Repaired", "pdf"), "application/pdf", bytes)
                        } catch (ce: CancellationException) { throw ce }
                        catch (t: Throwable) { onToast("Repair failed: ${t.message ?: "unknown"}") }
                        finally { onBusyChange(false) }
                    }
                })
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
