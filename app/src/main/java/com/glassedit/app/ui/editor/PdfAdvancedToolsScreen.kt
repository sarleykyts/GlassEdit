package com.glassedit.app.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.processing.ai.OcrEngine
import com.glassedit.app.processing.utility.FormFieldType
import com.glassedit.app.processing.utility.PdfConvertEngine
import com.glassedit.app.processing.utility.PdfConvertMode
import com.glassedit.app.processing.utility.PdfFormField
import com.glassedit.app.processing.utility.PdfFormsEngine
import com.glassedit.app.processing.utility.PdfPageRef
import com.glassedit.app.processing.utility.PdfProtectConfig
import com.glassedit.app.processing.utility.PdfSecurityEngine
import com.glassedit.app.processing.utility.PdfSuiteProcessor
import com.glassedit.app.ui.ScrollablePillRow
import com.glassedit.app.ui.glass.GlassCard
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.domain.usecase.OutputPathProvider
import com.glassedit.domain.usecase.SaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

private fun queryDisplayName(context: Context, uri: Uri, fallback: String): String {
    return runCatching {
        context.applicationContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback
}

private fun cleanupTempFiles(pages: List<PdfPageRef>) {
    pages.map { it.tempFile }.distinct().forEach { f ->
        runCatching { if (f.exists()) f.delete() }
    }
}

private fun baseNameWithoutExt(name: String): String {
    return name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "document" }
}

// =============================================================================
// 1. CONVERT TOOLKIT (PDF<->Word, PDF<->PowerPoint, PDF->Markdown)
// =============================================================================

@Composable
internal fun ColumnScope.PdfConvertToolScreen(
    outputProvider: OutputPathProvider,
    isBusy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalGlassPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val ocrEngine = remember { OcrEngine() }
    DisposableEffect(Unit) { onDispose { runCatching { ocrEngine.close() } } }

    var mode by remember { mutableStateOf(PdfConvertMode.PDF_TO_WORD) }
    var pdfPages by remember { mutableStateOf<List<PdfPageRef>>(emptyList()) }
    var sourceUri by remember { mutableStateOf<Uri?>(null) }
    var sourceName by remember { mutableStateOf("") }

    // Options
    var legacyWordDoc by remember { mutableStateOf(false) } // false = .docx, true = .doc
    var legacyPpt by remember { mutableStateOf(false) }     // false = .pptx, true = .ppt
    var includePageImages by remember { mutableStateOf(true) }
    var addPptTextBoxes by remember { mutableStateOf(true) }
    var mdPageHeaders by remember { mutableStateOf(true) }
    var renderMaxEdge by remember { mutableIntStateOf(1350) }

    // Status & outputs
    var progressText by remember { mutableStateOf("") }
    var progressFraction by remember { mutableStateOf(0f) }
    var markdownPreview by remember { mutableStateOf("") }
    var statusMsg by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose { cleanupTempFiles(pdfPages) }
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            onBusyChange(true)
            statusMsg = ""
            markdownPreview = ""
            try {
                val name = queryDisplayName(ctx, uri, "document.pdf")
                val old = pdfPages
                val imported = PdfSuiteProcessor.importPdf(ctx, uri, name)
                cleanupTempFiles(old)
                pdfPages = imported
                sourceUri = uri
                sourceName = name
                statusMsg = "Loaded $name (${imported.size} pages)"
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                onToast("Failed to load PDF: ${t.message}")
            } finally {
                onBusyChange(false)
            }
        }
    }

    val officePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val fallback = if (mode == PdfConvertMode.WORD_TO_PDF) "document.docx" else "slides.pptx"
        sourceUri = uri
        sourceName = queryDisplayName(ctx, uri, fallback)
        statusMsg = "Selected $sourceName"
        markdownPreview = ""
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScrollablePillRow {
            PdfConvertMode.entries.forEach { m ->
                GlassChip(
                    selected = mode == m,
                    onClick = {
                        if (mode != m) {
                            mode = m
                            statusMsg = ""
                            markdownPreview = ""
                        }
                    },
                ) {
                    Text(
                        m.shortLabel,
                        fontSize = 12.sp,
                        fontWeight = if (mode == m) FontWeight.SemiBold else FontWeight.Normal,
                        color = palette.ink,
                    )
                }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = palette.accent)
                    Text(mode.label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.ink)
                }
                Text(mode.description, fontSize = 12.sp, color = palette.inkMuted)

                val isPdfInput = mode == PdfConvertMode.PDF_TO_WORD || mode == PdfConvertMode.PDF_TO_PPT || mode == PdfConvertMode.PDF_TO_MARKDOWN
                GlassChip(
                    selected = true,
                    onClick = {
                        if (isBusy) return@GlassChip
                        if (isPdfInput) {
                            pdfPicker.launch(arrayOf("application/pdf"))
                        } else if (mode == PdfConvertMode.WORD_TO_PDF) {
                            officePicker.launch(
                                arrayOf(
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    "application/msword",
                                    "*/*",
                                )
                            )
                        } else {
                            officePicker.launch(
                                arrayOf(
                                    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                    "application/vnd.ms-powerpoint",
                                    "*/*",
                                )
                            )
                        }
                    },
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.ink)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            sourceName.isNotBlank() && isPdfInput -> "Change PDF ($sourceName)"
                            sourceName.isNotBlank() -> "Change File ($sourceName)"
                            isPdfInput -> "Select PDF File"
                            mode == PdfConvertMode.WORD_TO_PDF -> "Select DOC / DOCX File"
                            else -> "Select PPT / PPTX File"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Mode-specific options
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Conversion Options", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.ink)
                if (mode == PdfConvertMode.PDF_TO_WORD || mode == PdfConvertMode.PDF_TO_PPT || mode == PdfConvertMode.PDF_TO_MARKDOWN) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1000 to "Fast", 1350 to "Balanced", 1700 to "High Quality").forEach { (edge, label) ->
                            GlassChip(selected = renderMaxEdge == edge, onClick = { renderMaxEdge = edge }) {
                                Text(label, fontSize = 11.sp, color = palette.ink)
                            }
                        }
                    }
                }
                when (mode) {
                    PdfConvertMode.PDF_TO_WORD -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassChip(selected = !legacyWordDoc, onClick = { legacyWordDoc = false }) {
                                Text("DOCX (Recommended)", fontSize = 12.sp, color = palette.ink)
                            }
                            GlassChip(selected = legacyWordDoc, onClick = { legacyWordDoc = true }) {
                                Text("DOC (Legacy)", fontSize = 12.sp, color = palette.ink)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Embed page visuals for layout fidelity", fontSize = 12.sp, color = palette.ink)
                            Switch(checked = includePageImages, onCheckedChange = { includePageImages = it })
                        }
                        Text(
                            "Note: Runs 100% offline via bundled OCR. Complex multi-column designs may need light tweaks in Word.",
                            fontSize = 11.sp,
                            color = palette.inkMuted,
                        )
                    }
                    PdfConvertMode.PDF_TO_PPT -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassChip(selected = !legacyPpt, onClick = { legacyPpt = false }) {
                                Text("PPTX (Recommended)", fontSize = 12.sp, color = palette.ink)
                            }
                            GlassChip(selected = legacyPpt, onClick = { legacyPpt = true }) {
                                Text("PPT (Legacy ext)", fontSize = 12.sp, color = palette.ink)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Add editable OCR text boxes on slides", fontSize = 12.sp, color = palette.ink)
                            Switch(checked = addPptTextBoxes, onCheckedChange = { addPptTextBoxes = it })
                        }
                    }
                    PdfConvertMode.PDF_TO_MARKDOWN -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Include '## Page N' headers", fontSize = 12.sp, color = palette.ink)
                            Switch(checked = mdPageHeaders, onCheckedChange = { mdPageHeaders = it })
                        }
                        Text(
                            "Automatically detects headings, bullet/numbered lists, tables, URLs & email links.",
                            fontSize = 11.sp,
                            color = palette.inkMuted,
                        )
                    }
                    PdfConvertMode.WORD_TO_PDF -> {
                        Text(
                            "DOCX files preserve headings, bold text, lists & tables cleanly on A4 pages. Legacy binary .doc extracts readable text runs.",
                            fontSize = 12.sp,
                            color = palette.inkMuted,
                        )
                    }
                    PdfConvertMode.PPT_TO_PDF -> {
                        Text(
                            "PPTX slides render as crisp 16:9 landscape PDF pages with titles, bullets & embedded slide images.",
                            fontSize = 12.sp,
                            color = palette.inkMuted,
                        )
                    }
                }
            }
        }

        if (isBusy || progressText.isNotBlank()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isBusy) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accent)
                        Text(progressText.ifBlank { "Working..." }, fontSize = 12.sp, color = palette.ink)
                    }
                    if (progressFraction > 0f && progressFraction < 1f) {
                        LinearProgressIndicator(progress = { progressFraction }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        if (statusMsg.isNotBlank()) {
            Text(statusMsg, fontSize = 12.sp, color = palette.accent, modifier = Modifier.padding(horizontal = 4.dp))
        }

        // Convert & Save Action Button
        val canRun = !isBusy && when (mode) {
            PdfConvertMode.PDF_TO_WORD, PdfConvertMode.PDF_TO_PPT, PdfConvertMode.PDF_TO_MARKDOWN -> pdfPages.isNotEmpty()
            PdfConvertMode.WORD_TO_PDF, PdfConvertMode.PPT_TO_PDF -> sourceUri != null
        }
        GlassChip(
            selected = canRun,
            onClick = {
                if (!canRun) {
                    onToast("Please select a file first")
                    return@GlassChip
                }
                scope.launch {
                    onBusyChange(true)
                    progressFraction = 0.05f
                    progressText = "Starting conversion..."
                    statusMsg = ""
                    try {
                        val base = baseNameWithoutExt(sourceName)
                        when (mode) {
                            PdfConvertMode.PDF_TO_WORD -> {
                                val bytes = PdfConvertEngine.pdfToWord(
                                    pages = pdfPages,
                                    ocrEngine = ocrEngine,
                                    legacyDoc = legacyWordDoc,
                                    includePageImages = includePageImages,
                                    renderMaxEdge = renderMaxEdge,
                                ) { cur, total, msg ->
                                    progressFraction = cur.toFloat() / total.coerceAtLeast(1)
                                    progressText = msg
                                }
                                val ext = if (legacyWordDoc) "doc" else "docx"
                                val mime = if (legacyWordDoc) "application/msword"
                                else "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                val fileName = "${base}_converted.$ext"
                                when (val res = outputProvider.writeBytes(fileName, mime, bytes)) {
                                    is SaveResult.Success -> {
                                        statusMsg = "Saved ${res.finalFileName} to ${outputProvider.displayPath}"
                                        onToast(statusMsg)
                                    }
                                    is SaveResult.Failure -> onToast("Save failed: ${res.reason}")
                                }
                            }
                            PdfConvertMode.PDF_TO_PPT -> {
                                val bytes = PdfConvertEngine.pdfToPptx(
                                    pages = pdfPages,
                                    ocrEngine = ocrEngine,
                                    addEditableTextBoxes = addPptTextBoxes,
                                    renderMaxEdge = renderMaxEdge,
                                ) { cur, total, msg ->
                                    progressFraction = cur.toFloat() / total.coerceAtLeast(1)
                                    progressText = msg
                                }
                                val ext = if (legacyPpt) "ppt" else "pptx"
                                val mime = if (legacyPpt) "application/vnd.ms-powerpoint"
                                else "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                                val fileName = "${base}_slides.$ext"
                                when (val res = outputProvider.writeBytes(fileName, mime, bytes)) {
                                    is SaveResult.Success -> {
                                        statusMsg = "Saved ${res.finalFileName} to ${outputProvider.displayPath}"
                                        onToast(statusMsg)
                                    }
                                    is SaveResult.Failure -> onToast("Save failed: ${res.reason}")
                                }
                            }
                            PdfConvertMode.PDF_TO_MARKDOWN -> {
                                val md = PdfConvertEngine.pdfToMarkdown(
                                    pages = pdfPages,
                                    ocrEngine = ocrEngine,
                                    includePageHeaders = mdPageHeaders,
                                    renderMaxEdge = renderMaxEdge,
                                ) { cur, total, msg ->
                                    progressFraction = cur.toFloat() / total.coerceAtLeast(1)
                                    progressText = msg
                                }
                                markdownPreview = md
                                val fileName = "$base.md"
                                when (val res = outputProvider.writeBytes(fileName, "text/markdown", md.toByteArray(Charsets.UTF_8))) {
                                    is SaveResult.Success -> {
                                        statusMsg = "Saved ${res.finalFileName} to ${outputProvider.displayPath}"
                                        onToast(statusMsg)
                                    }
                                    is SaveResult.Failure -> onToast("Save failed: ${res.reason}")
                                }
                            }
                            PdfConvertMode.WORD_TO_PDF -> {
                                val uri = sourceUri ?: return@launch
                                progressText = "Parsing Word document..."
                                val bytes = PdfConvertEngine.wordToPdf(ctx, uri, sourceName)
                                val fileName = "${base}.pdf"
                                when (val res = outputProvider.writeBytes(fileName, "application/pdf", bytes)) {
                                    is SaveResult.Success -> {
                                        statusMsg = "Saved ${res.finalFileName} to ${outputProvider.displayPath}"
                                        onToast(statusMsg)
                                    }
                                    is SaveResult.Failure -> onToast("Save failed: ${res.reason}")
                                }
                            }
                            PdfConvertMode.PPT_TO_PDF -> {
                                val uri = sourceUri ?: return@launch
                                progressText = "Parsing PowerPoint deck..."
                                val bytes = PdfConvertEngine.pptToPdf(ctx, uri, sourceName)
                                val fileName = "${base}.pdf"
                                when (val res = outputProvider.writeBytes(fileName, "application/pdf", bytes)) {
                                    is SaveResult.Success -> {
                                        statusMsg = "Saved ${res.finalFileName} to ${outputProvider.displayPath}"
                                        onToast(statusMsg)
                                    }
                                    is SaveResult.Failure -> onToast("Save failed: ${res.reason}")
                                }
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        statusMsg = "Conversion failed: ${t.message}"
                        onToast(statusMsg)
                    } finally {
                        progressText = ""
                        progressFraction = 0f
                        onBusyChange(false)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp), tint = palette.ink)
            Spacer(Modifier.width(8.dp))
            Text(
                if (isBusy) "Converting..." else "Convert & Save",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
            )
        }

        if (markdownPreview.isNotBlank()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Markdown Preview", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.ink)
                        GlassChip(
                            selected = false,
                            onClick = {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Markdown", markdownPreview))
                                onToast("Markdown copied to clipboard")
                            },
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp), tint = palette.ink)
                            Spacer(Modifier.width(4.dp))
                            Text("Copy", fontSize = 11.sp, color = palette.ink)
                        }
                    }
                    Text(
                        markdownPreview.take(4000),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = palette.ink,
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

// =============================================================================
// 2. PROTECT PDF (Password Encryption — RC4-128)
// =============================================================================

@Composable
internal fun ColumnScope.PdfProtectToolScreen(
    outputProvider: OutputPathProvider,
    isBusy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalGlassPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var pdfPages by remember { mutableStateOf<List<PdfPageRef>>(emptyList()) }
    var sourceName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var allowPrinting by remember { mutableStateOf(true) }
    var allowCopying by remember { mutableStateOf(false) }
    var allowModifying by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf("") }
    var progressText by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose { cleanupTempFiles(pdfPages) }
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            onBusyChange(true)
            statusMsg = ""
            try {
                val name = queryDisplayName(ctx, uri, "document.pdf")
                val old = pdfPages
                val imported = PdfSuiteProcessor.importPdf(ctx, uri, name)
                cleanupTempFiles(old)
                pdfPages = imported
                sourceName = name
                statusMsg = "Loaded $name (${imported.size} pages)"
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                onToast("Failed to open PDF: ${t.message}")
            } finally {
                onBusyChange(false)
            }
        }
    }

    val strength = when {
        password.isEmpty() -> 0f to ""
        password.length < 6 -> 0.3f to "Weak"
        password.length >= 10 && password.any { it.isDigit() } && password.any { !it.isLetterOrDigit() } -> 1f to "Strong"
        else -> 0.65f to "Fair"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = palette.accent)
                    Text("Protect & Encrypt PDF", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.ink)
                }
                Text(
                    "Locks your PDF with standard 128-bit RC4 encryption (/Filter /Standard /V 2 /R 3). Completely offline.",
                    fontSize = 12.sp,
                    color = palette.inkMuted,
                )
                GlassChip(
                    selected = true,
                    onClick = { if (!isBusy) pdfPicker.launch(arrayOf("application/pdf")) },
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.ink)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (sourceName.isBlank()) "Select PDF to Protect" else "Change PDF ($sourceName)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Set Password", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.ink)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Open Password") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle password visibility",
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (strength.second.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinearProgressIndicator(
                            progress = { strength.first },
                            modifier = Modifier.weight(1f),
                            color = when (strength.second) {
                                "Strong" -> Color(0xFF16A34A)
                                "Fair" -> Color(0xFFF59E0B)
                                else -> Color(0xFFDC2626)
                            },
                        )
                        Text(strength.second, fontSize = 11.sp, color = palette.inkMuted)
                    }
                }
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text("Confirm Password") },
                    singleLine = true,
                    isError = confirmPassword.isNotEmpty() && confirmPassword != password,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (confirmPassword.isNotEmpty() && confirmPassword != password) {
                    Text("Passwords do not match", fontSize = 11.sp, color = Color(0xFFDC2626))
                }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Permissions", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.ink)
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Allow printing", fontSize = 12.sp, color = palette.ink)
                    Switch(checked = allowPrinting, onCheckedChange = { allowPrinting = it })
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Allow copying text & images", fontSize = 12.sp, color = palette.ink)
                    Switch(checked = allowCopying, onCheckedChange = { allowCopying = it })
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Allow modifying & annotations", fontSize = 12.sp, color = palette.ink)
                    Switch(checked = allowModifying, onCheckedChange = { allowModifying = it })
                }
            }
        }

        if (progressText.isNotBlank()) {
            Text(progressText, fontSize = 12.sp, color = palette.inkMuted)
        }
        if (statusMsg.isNotBlank()) {
            Text(statusMsg, fontSize = 12.sp, color = palette.accent)
        }

        val ready = !isBusy && pdfPages.isNotEmpty() && password.isNotEmpty() && password == confirmPassword
        GlassChip(
            selected = ready,
            onClick = {
                if (!ready) {
                    when {
                        pdfPages.isEmpty() -> onToast("Select a PDF first")
                        password.isEmpty() -> onToast("Enter a password")
                        password != confirmPassword -> onToast("Passwords do not match")
                    }
                    return@GlassChip
                }
                scope.launch {
                    onBusyChange(true)
                    progressText = "Encrypting pages..."
                    try {
                        val bytes = PdfSecurityEngine.protectPdf(
                            pages = pdfPages,
                            config = PdfProtectConfig(
                                userPassword = password,
                                allowPrinting = allowPrinting,
                                allowCopying = allowCopying,
                                allowModifying = allowModifying,
                            ),
                        ) { cur, total ->
                            progressText = "Encrypting page $cur of $total..."
                        }
                        val outName = "${baseNameWithoutExt(sourceName)}_protected.pdf"
                        when (val res = outputProvider.writeBytes(outName, "application/pdf", bytes)) {
                            is SaveResult.Success -> {
                                statusMsg = "Encrypted & saved ${res.finalFileName} to ${outputProvider.displayPath}"
                                onToast(statusMsg)
                            }
                            is SaveResult.Failure -> onToast("Save failed: ${res.reason}")
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        statusMsg = "Encryption failed: ${t.message}"
                        onToast(statusMsg)
                    } finally {
                        progressText = ""
                        onBusyChange(false)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.ink)
            Spacer(Modifier.width(8.dp))
            Text(
                if (isBusy) "Encrypting..." else "Encrypt & Save Protected PDF",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

// =============================================================================
// 3. PDF FORMS (Auto-Detect, Add Text/Checkbox/Choice/List & Fill PDF)
// =============================================================================

@Composable
internal fun ColumnScope.PdfFormsToolScreen(
    outputProvider: OutputPathProvider,
    isBusy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalGlassPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val ocrEngine = remember { OcrEngine() }
    DisposableEffect(Unit) { onDispose { runCatching { ocrEngine.close() } } }

    var pdfPages by remember { mutableStateOf<List<PdfPageRef>>(emptyList()) }
    var sourceName by remember { mutableStateOf("") }
    var activePageIdx by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val fields = remember { mutableStateListOf<PdfFormField>() }
    val signatures = remember { mutableStateMapOf<String, Bitmap>() }
    var signingFieldId by remember { mutableStateOf<String?>(null) }
    var selectedFieldId by remember { mutableStateOf<String?>(null) }
    var optionsDraft by remember { mutableStateOf("") }
    var statusMsg by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose { cleanupTempFiles(pdfPages) }
    }

    LaunchedEffect(pdfPages, activePageIdx) {
        val ref = pdfPages.getOrNull(activePageIdx)
        pageBitmap = if (ref != null) {
            runCatching { PdfSuiteProcessor.renderPage(ref, maxEdge = 1200) }.getOrNull()
        } else null
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            onBusyChange(true)
            statusMsg = ""
            try {
                val name = queryDisplayName(ctx, uri, "form.pdf")
                val old = pdfPages
                val imported = PdfSuiteProcessor.importPdf(ctx, uri, name)
                cleanupTempFiles(old)
                pdfPages = imported
                sourceName = name
                activePageIdx = 0
                fields.clear()
                selectedFieldId = null
                statusMsg = "Loaded $name (${imported.size} pages). Tap Auto-Detect or add fields."
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                onToast("Failed to load PDF: ${t.message}")
            } finally {
                onBusyChange(false)
            }
        }
    }

    fun addManualField(type: FormFieldType) {
        if (pdfPages.isEmpty()) {
            onToast("Load a PDF first")
            return
        }
        val offset = (fields.count { it.pageIndex == activePageIdx } % 6) * 0.06f
        val rect = when (type) {
            FormFieldType.CHECKBOX -> RectF(0.12f + offset, 0.20f + offset, 0.165f + offset, 0.235f + offset)
            FormFieldType.TEXT -> RectF(0.12f, 0.20f + offset, 0.52f, 0.242f + offset)
            FormFieldType.MULTIPLE_CHOICE -> RectF(0.12f, 0.24f + offset, 0.44f, 0.285f + offset)
            FormFieldType.LIST -> RectF(0.12f, 0.26f + offset, 0.46f, 0.345f + offset)
            FormFieldType.DATE -> RectF(0.12f, 0.22f + offset, 0.42f, 0.262f + offset)
            FormFieldType.SIGNATURE -> RectF(0.12f, 0.26f + offset, 0.48f, 0.34f + offset)
        }
        val opts = if (type == FormFieldType.MULTIPLE_CHOICE || type == FormFieldType.LIST) {
            listOf("Option 1", "Option 2", "Option 3")
        } else emptyList()
        val f = PdfFormField(
            pageIndex = activePageIdx,
            type = type,
            label = "${type.shortLabel} ${fields.size + 1}",
            normRect = rect,
            options = opts,
            selectedOption = opts.firstOrNull().orEmpty(),
        )
        fields.add(f)
        selectedFieldId = f.id
        optionsDraft = opts.joinToString(", ")
    }

    if (signingFieldId != null) {
        val fid = signingFieldId
        SignaturePadDialog(
            onDismiss = { signingFieldId = null },
            onSave = { sigBmp ->
                if (fid != null) {
                    signatures[fid] = sigBmp
                    val idx = fields.indexOfFirst { it.id == fid }
                    if (idx >= 0) fields[idx] = fields[idx].copy(value = "Signed")
                }
                signingFieldId = null
                onToast("Signature attached")
            },
        )
    }

    val pageFields = fields.filter { it.pageIndex == activePageIdx }
    val selectedField = fields.firstOrNull { it.id == selectedFieldId }

    LaunchedEffect(selectedFieldId) {
        optionsDraft = selectedField?.options?.joinToString(", ").orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Top loader + auto-detect bar
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassChip(
                        selected = true,
                        onClick = { if (!isBusy) pdfPicker.launch(arrayOf("application/pdf")) },
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.ink)
                        Spacer(Modifier.width(4.dp))
                        Text(if (sourceName.isBlank()) "Open PDF" else "Change", fontSize = 12.sp, color = palette.ink)
                    }
                    GlassChip(
                        selected = pdfPages.isNotEmpty() && !isBusy,
                        onClick = {
                            val bmp = pageBitmap
                            if (bmp == null) {
                                onToast("Load a PDF first")
                                return@GlassChip
                            }
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val found = PdfFormsEngine.detectFields(bmp, activePageIdx, ocrEngine)
                                    fields.removeAll { it.pageIndex == activePageIdx }
                                    fields.addAll(found)
                                    selectedFieldId = found.firstOrNull()?.id
                                    statusMsg = "Detected ${found.size} form fields on page ${activePageIdx + 1}"
                                    onToast(statusMsg)
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    onToast("Detection failed: ${t.message}")
                                } finally {
                                    onBusyChange(false)
                                }
                            }
                        },
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp), tint = palette.ink)
                        Spacer(Modifier.width(4.dp))
                        Text("Auto-Detect", fontSize = 12.sp, color = palette.ink)
                    }
                }

                // Add field palette
                ScrollablePillRow {
                    FormFieldType.entries.forEach { ft ->
                        GlassChip(selected = false, onClick = { addManualField(ft) }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(14.dp), tint = palette.ink)
                            Spacer(Modifier.width(3.dp))
                            Text(ft.shortLabel, fontSize = 11.sp, color = palette.ink)
                        }
                    }
                }

                if (pdfPages.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        GlassChip(selected = false, onClick = { if (activePageIdx > 0) activePageIdx-- }) {
                            Text("Prev", fontSize = 11.sp, color = palette.ink)
                        }
                        Text("Page ${activePageIdx + 1} / ${pdfPages.size}", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.ink)
                        GlassChip(selected = false, onClick = { if (activePageIdx < pdfPages.lastIndex) activePageIdx++ }) {
                            Text("Next", fontSize = 11.sp, color = palette.ink)
                        }
                    }
                }
            }
        }

        // Interactive Page Canvas with draggable form field overlays
        val bmp = pageBitmap
        if (bmp != null && !bmp.isRecycled) {
            val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.55f, 1.8f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, palette.ink.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                    .background(Color.White),
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Form page",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize(),
                )
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(pageFields.map { it.id to it.normRect }) {
                            detectTapGestures { offset ->
                                val nx = offset.x / size.width.coerceAtLeast(1)
                                val ny = offset.y / size.height.coerceAtLeast(1)
                                val hit = pageFields.lastOrNull {
                                    nx in it.normRect.left..it.normRect.right && ny in it.normRect.top..it.normRect.bottom
                                }
                                selectedFieldId = hit?.id
                            }
                        }
                        .pointerInput(selectedFieldId) {
                            detectDragGestures { change, dragAmount ->
                                val sid = selectedFieldId ?: return@detectDragGestures
                                val idx = fields.indexOfFirst { it.id == sid }
                                if (idx < 0) return@detectDragGestures
                                change.consume()
                                val f = fields[idx]
                                val dx = dragAmount.x / size.width.coerceAtLeast(1)
                                val dy = dragAmount.y / size.height.coerceAtLeast(1)
                                val fw = f.normRect.width()
                                val fh = f.normRect.height()
                                val nl = (f.normRect.left + dx).coerceIn(0f, 1f - fw)
                                val nt = (f.normRect.top + dy).coerceIn(0f, 1f - fh)
                                fields[idx] = f.copy(normRect = RectF(nl, nt, nl + fw, nt + fh))
                            }
                        },
                ) {
                    pageFields.forEach { f ->
                        val isSel = f.id == selectedFieldId
                        val strokeColor = when (f.type) {
                            FormFieldType.TEXT -> Color(0xFF2563EB)
                            FormFieldType.CHECKBOX -> Color(0xFF16A34A)
                            FormFieldType.MULTIPLE_CHOICE -> Color(0xFF9333EA)
                            FormFieldType.LIST -> Color(0xFFD97706)
                            FormFieldType.DATE -> Color(0xFF0891B2)
                            FormFieldType.SIGNATURE -> Color(0xFFEA580C)
                        }
                        val left = f.normRect.left * size.width
                        val top = f.normRect.top * size.height
                        val w = f.normRect.width() * size.width
                        val h = f.normRect.height() * size.height
                        drawRect(
                            color = strokeColor.copy(alpha = if (isSel) 0.28f else 0.14f),
                            topLeft = Offset(left, top),
                            size = Size(w, h),
                        )
                        drawRect(
                            color = strokeColor,
                            topLeft = Offset(left, top),
                            size = Size(w, h),
                            style = Stroke(width = if (isSel) 4f else 2f),
                        )
                    }
                }
            }
            Text(
                "Tap any field box to select, drag to reposition. Fill values below.",
                fontSize = 11.sp,
                color = palette.inkMuted,
            )
        }

        // Selected field inspector
        if (selectedField != null) {
            val idx = fields.indexOfFirst { it.id == selectedField.id }
            if (idx >= 0) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Edit: ${selectedField.type.label}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.ink)
                            IconButton(
                                onClick = {
                                    fields.removeAt(idx)
                                    selectedFieldId = null
                                },
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete field", tint = Color(0xFFDC2626))
                            }
                        }
                        OutlinedTextField(
                            value = selectedField.label,
                            onValueChange = { fields[idx] = fields[idx].copy(label = it) },
                            label = { Text("Field Label") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (selectedField.type == FormFieldType.MULTIPLE_CHOICE || selectedField.type == FormFieldType.LIST) {
                            OutlinedTextField(
                                value = optionsDraft,
                                onValueChange = {
                                    optionsDraft = it
                                    val opts = it.split(',').map { s -> s.trim() }.filter { s -> s.isNotEmpty() }
                                    fields[idx] = fields[idx].copy(
                                        options = opts,
                                        selectedOption = if (fields[idx].selectedOption in opts) fields[idx].selectedOption else opts.firstOrNull().orEmpty(),
                                    )
                                },
                                label = { Text("Options (comma-separated)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Text("Width", fontSize = 11.sp, color = palette.inkMuted)
                        Slider(
                            value = selectedField.normRect.width().coerceIn(0.03f, 0.90f),
                            onValueChange = { nw ->
                                val r = fields[idx].normRect
                                val right = (r.left + nw).coerceAtMost(0.98f)
                                fields[idx] = fields[idx].copy(normRect = RectF(r.left, r.top, right, r.bottom))
                            },
                            valueRange = 0.03f..0.85f,
                        )
                        Text("Height", fontSize = 11.sp, color = palette.inkMuted)
                        Slider(
                            value = selectedField.normRect.height().coerceIn(0.02f, 0.30f),
                            onValueChange = { nh ->
                                val r = fields[idx].normRect
                                val bot = (r.top + nh).coerceAtMost(0.98f)
                                fields[idx] = fields[idx].copy(normRect = RectF(r.left, r.top, r.right, bot))
                            },
                            valueRange = 0.02f..0.28f,
                        )
                    }
                }
            }
        }

        // Fill Form Section
        if (fields.isNotEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Fill Form Fields (${fields.size})", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.ink)
                    fields.forEachIndexed { idx, f ->
                        when (f.type) {
                            FormFieldType.TEXT -> {
                                OutlinedTextField(
                                    value = f.value,
                                    onValueChange = { fields[idx] = f.copy(value = it) },
                                    label = { Text("${f.label} (P${f.pageIndex + 1})") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            FormFieldType.DATE -> {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(
                                        value = f.value,
                                        onValueChange = { fields[idx] = f.copy(value = it) },
                                        label = { Text("${f.label} (P${f.pageIndex + 1})") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    GlassChip(selected = false, onClick = {
                                        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                                        fields[idx] = f.copy(value = today)
                                    }) {
                                        Icon(Icons.Rounded.Today, contentDescription = null, modifier = Modifier.size(14.dp), tint = palette.ink)
                                        Spacer(Modifier.width(3.dp))
                                        Text("Today", fontSize = 11.sp, color = palette.ink)
                                    }
                                }
                            }
                            FormFieldType.SIGNATURE -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("${f.label}: ${if (signatures.containsKey(f.id)) "Signed ✓" else "Not signed"}", fontSize = 12.sp, color = palette.ink)
                                    GlassChip(selected = !signatures.containsKey(f.id), onClick = { signingFieldId = f.id }) {
                                        Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(14.dp), tint = palette.ink)
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (signatures.containsKey(f.id)) "Re-sign" else "Draw", fontSize = 11.sp, color = palette.ink)
                                    }
                                }
                            }
                            FormFieldType.CHECKBOX -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { fields[idx] = f.copy(checked = !f.checked) },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = f.checked, onCheckedChange = { fields[idx] = f.copy(checked = it) })
                                    Text("${f.label} (P${f.pageIndex + 1})", fontSize = 13.sp, color = palette.ink)
                                }
                            }
                            FormFieldType.MULTIPLE_CHOICE, FormFieldType.LIST -> {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("${f.label} (P${f.pageIndex + 1})", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.ink)
                                    ScrollablePillRow {
                                        val opts = if (f.options.isNotEmpty()) f.options else listOf("Option 1", "Option 2")
                                        opts.forEach { opt ->
                                            GlassChip(
                                                selected = f.selectedOption == opt,
                                                onClick = { fields[idx] = f.copy(selectedOption = opt) },
                                            ) {
                                                Text(opt, fontSize = 11.sp, color = palette.ink)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (statusMsg.isNotBlank()) {
            Text(statusMsg, fontSize = 12.sp, color = palette.accent)
        }

        // Export Buttons
        val canExport = !isBusy && pdfPages.isNotEmpty()
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChip(
                selected = canExport,
                onClick = {
                    if (!canExport) {
                        onToast("Load a PDF first")
                        return@GlassChip
                    }
                    scope.launch {
                        onBusyChange(true)
                        try {
                            val bytes = PdfFormsEngine.exportFillablePdf(pdfPages, fields.toList())
                            val name = "${baseNameWithoutExt(sourceName)}_fillable.pdf"
                            when (val res = outputProvider.writeBytes(name, "application/pdf", bytes)) {
                                is SaveResult.Success -> {
                                    statusMsg = "Saved fillable PDF: ${res.finalFileName}"
                                    onToast(statusMsg)
                                }
                                is SaveResult.Failure -> onToast("Save failed: ${res.reason}")
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            onToast("Export failed: ${t.message}")
                        } finally {
                            onBusyChange(false)
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.CheckBox, contentDescription = null, modifier = Modifier.size(15.dp), tint = palette.ink)
                Spacer(Modifier.width(4.dp))
                Text("Save Fillable", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.ink)
            }
            GlassChip(
                selected = false,
                onClick = {
                    if (!canExport) {
                        onToast("Load a PDF first")
                        return@GlassChip
                    }
                    scope.launch {
                        onBusyChange(true)
                        try {
                            val bytes = PdfFormsEngine.exportFlattenedPdf(pdfPages, fields.toList(), signatures.toMap())
                            val name = "${baseNameWithoutExt(sourceName)}_filled.pdf"
                            when (val res = outputProvider.writeBytes(name, "application/pdf", bytes)) {
                                is SaveResult.Success -> {
                                    statusMsg = "Saved filled PDF: ${res.finalFileName}"
                                    onToast(statusMsg)
                                }
                                is SaveResult.Failure -> onToast("Save failed: ${res.reason}")
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            onToast("Export failed: ${t.message}")
                        } finally {
                            onBusyChange(false)
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(15.dp), tint = palette.ink)
                Spacer(Modifier.width(4.dp))
                Text("Save Flattened", fontSize = 12.sp, color = palette.ink)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
