package com.glassedit.app.ui.editor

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
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.data.imageio.ImageIO
import com.glassedit.app.processing.ai.OcrEngine
import com.glassedit.app.processing.utility.FormFieldType
import com.glassedit.app.processing.utility.PdfFormField
import com.glassedit.app.processing.utility.PdfFormsEngine
import com.glassedit.app.ui.ScrollablePillRow
import com.glassedit.app.ui.glass.GlassCard
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.domain.usecase.OutputPathProvider
import com.glassedit.domain.usecase.SaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun todayFormatted(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun queryImgName(context: android.content.Context, uri: Uri, fallback: String): String {
    return runCatching {
        context.applicationContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback
}

private fun cleanBase(name: String): String =
    name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "image_form" }

/**
 * Full-featured Image Forms tool for Image Toolkit:
 * - Multi-image picker (fill single or multi-page image forms)
 * - Auto-detect fields (OCR + underline blanks + smart Date/Signature classification)
 * - Add Text, Checkbox, Multiple Choice, List, Date (1-tap Today), and Signature (inline draw pad)
 * - Reusable offline Form Templates (save / load / delete)
 * - Clear All Values
 * - Export: Interactive Fillable AcroForm PDF, Flattened Filled PDF, Filled PNG, Filled JPEG
 */
@Composable
internal fun ColumnScope.ImageFormsToolScreen(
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

    var loadedImages by remember { mutableStateOf<List<Pair<String, Bitmap>>>(emptyList()) }
    var activeIdx by remember { mutableIntStateOf(0) }
    val fields = remember { mutableStateListOf<PdfFormField>() }
    val signatures = remember { mutableStateMapOf<String, Bitmap>() }
    var selectedFieldId by remember { mutableStateOf<String?>(null) }
    var optionsDraft by remember { mutableStateOf("") }
    var statusMsg by remember { mutableStateOf("") }

    // Dialog states
    var signingFieldId by remember { mutableStateOf<String?>(null) }
    var templateDialogOpen by remember { mutableStateOf(false) }

    val activePair = loadedImages.getOrNull(activeIdx)
    val activeBmp = activePair?.second
    val activeName = activePair?.first ?: "image_form"

    val pageFields = fields.filter { it.pageIndex == activeIdx }
    val selectedField = fields.firstOrNull { it.id == selectedFieldId }

    LaunchedEffect(selectedFieldId) {
        optionsDraft = selectedField?.options?.joinToString(", ").orEmpty()
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            onBusyChange(true)
            statusMsg = ""
            try {
                val decoded = withContext(Dispatchers.IO) {
                    uris.take(20).mapNotNull { u ->
                        val bmp = runCatching { ImageIO.decodePreview(ctx.applicationContext.contentResolver, u, maxEdge = 1600) }.getOrNull()
                        if (bmp != null) queryImgName(ctx, u, "form.jpg") to bmp else null
                    }
                }
                if (decoded.isEmpty()) {
                    onToast("Could not decode selected images")
                } else {
                    loadedImages = decoded
                    activeIdx = 0
                    fields.clear()
                    signatures.clear()
                    selectedFieldId = null
                    statusMsg = "Loaded ${decoded.size} image(s). Tap Auto-Detect or add fields."
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                onToast("Failed to load image: ${t.message}")
            } finally {
                onBusyChange(false)
            }
        }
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

    if (templateDialogOpen) {
        FormTemplatesDialog(
            currentFields = fields.toList(),
            onDismiss = { templateDialogOpen = false },
            onLoadTemplate = { loaded ->
                fields.clear()
                fields.addAll(loaded)
                selectedFieldId = loaded.firstOrNull()?.id
                templateDialogOpen = false
                onToast("Loaded ${loaded.size} template fields")
            },
            onToast = onToast,
        )
    }

    fun addManualField(type: FormFieldType) {
        if (loadedImages.isEmpty()) {
            onToast("Select an image first")
            return
        }
        val off = (fields.count { it.pageIndex == activeIdx } % 6) * 0.055f
        val rect = when (type) {
            FormFieldType.CHECKBOX -> RectF(0.12f + off, 0.20f + off, 0.165f + off, 0.235f + off)
            FormFieldType.TEXT -> RectF(0.12f, 0.20f + off, 0.52f, 0.242f + off)
            FormFieldType.DATE -> RectF(0.12f, 0.22f + off, 0.42f, 0.262f + off)
            FormFieldType.SIGNATURE -> RectF(0.12f, 0.26f + off, 0.48f, 0.34f + off)
            FormFieldType.MULTIPLE_CHOICE -> RectF(0.12f, 0.24f + off, 0.44f, 0.285f + off)
            FormFieldType.LIST -> RectF(0.12f, 0.26f + off, 0.46f, 0.345f + off)
        }
        val opts = if (type == FormFieldType.MULTIPLE_CHOICE || type == FormFieldType.LIST) {
            listOf("Option 1", "Option 2", "Option 3")
        } else emptyList()
        val f = PdfFormField(
            pageIndex = activeIdx,
            type = type,
            label = "${type.shortLabel} ${fields.size + 1}",
            normRect = rect,
            value = if (type == FormFieldType.DATE) todayFormatted() else "",
            options = opts,
            selectedOption = opts.firstOrNull().orEmpty(),
        )
        fields.add(f)
        selectedFieldId = f.id
        optionsDraft = opts.joinToString(", ")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Top action card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ScrollablePillRow {
                    GlassChip(
                        selected = true,
                        onClick = { if (!isBusy) picker.launch(arrayOf("image/*")) },
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(15.dp), tint = palette.ink)
                        Spacer(Modifier.width(4.dp))
                        Text(if (loadedImages.isEmpty()) "Select Images" else "Change (${loadedImages.size})", fontSize = 12.sp, color = palette.ink)
                    }
                    GlassChip(
                        selected = activeBmp != null && !isBusy,
                        onClick = {
                            val bmp = activeBmp ?: run { onToast("Select an image first"); return@GlassChip }
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val found = PdfFormsEngine.detectFields(bmp, activeIdx, ocrEngine)
                                    fields.removeAll { it.pageIndex == activeIdx }
                                    fields.addAll(found)
                                    selectedFieldId = found.firstOrNull()?.id
                                    statusMsg = "Detected ${found.size} fields on image ${activeIdx + 1}"
                                    onToast(statusMsg)
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (t: Throwable) {
                                    onToast("Auto-detect failed: ${t.message}")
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
                    GlassChip(selected = false, onClick = { templateDialogOpen = true }) {
                        Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(15.dp), tint = palette.ink)
                        Spacer(Modifier.width(4.dp))
                        Text("Templates", fontSize = 12.sp, color = palette.ink)
                    }
                    if (fields.isNotEmpty()) {
                        GlassChip(
                            selected = false,
                            onClick = {
                                for (i in fields.indices) {
                                    fields[i] = fields[i].copy(value = "", checked = false, selectedOption = fields[i].options.firstOrNull().orEmpty())
                                }
                                signatures.clear()
                                onToast("Cleared all entered values")
                            },
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp), tint = palette.ink)
                            Spacer(Modifier.width(3.dp))
                            Text("Clear", fontSize = 12.sp, color = palette.ink)
                        }
                    }
                }

                // Add Field palette (Text, Checkbox, Choice, List, Date, Signature)
                ScrollablePillRow {
                    FormFieldType.entries.forEach { ft ->
                        GlassChip(selected = false, onClick = { addManualField(ft) }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(14.dp), tint = palette.ink)
                            Spacer(Modifier.width(3.dp))
                            Text(ft.shortLabel, fontSize = 11.sp, color = palette.ink)
                        }
                    }
                }

                if (loadedImages.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        GlassChip(selected = false, onClick = { if (activeIdx > 0) activeIdx-- }) {
                            Text("Prev", fontSize = 11.sp, color = palette.ink)
                        }
                        Text("Image ${activeIdx + 1} / ${loadedImages.size}", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.ink)
                        GlassChip(selected = false, onClick = { if (activeIdx < loadedImages.lastIndex) activeIdx++ }) {
                            Text("Next", fontSize = 11.sp, color = palette.ink)
                        }
                    }
                }
            }
        }

        // Interactive canvas with draggable form boxes
        if (activeBmp != null && !activeBmp.isRecycled) {
            val ratio = (activeBmp.width.toFloat() / activeBmp.height.coerceAtLeast(1)).coerceIn(0.55f, 1.8f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, palette.ink.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                    .background(Color.White),
            ) {
                Image(
                    bitmap = activeBmp.asImageBitmap(),
                    contentDescription = "Image form preview",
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
        }

        // Field inspector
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
                            IconButton(onClick = {
                                signatures.remove(selectedField.id)
                                fields.removeAt(idx)
                                selectedFieldId = null
                            }) {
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
                                fields[idx] = fields[idx].copy(normRect = RectF(r.left, r.top, (r.left + nw).coerceAtMost(0.98f), r.bottom))
                            },
                            valueRange = 0.03f..0.85f,
                        )
                        Text("Height", fontSize = 11.sp, color = palette.inkMuted)
                        Slider(
                            value = selectedField.normRect.height().coerceIn(0.02f, 0.30f),
                            onValueChange = { nh ->
                                val r = fields[idx].normRect
                                fields[idx] = fields[idx].copy(normRect = RectF(r.left, r.top, r.right, (r.top + nh).coerceAtMost(0.98f)))
                            },
                            valueRange = 0.02f..0.28f,
                        )
                    }
                }
            }
        }

        // Fill form fields inline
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
                                    label = { Text("${f.label} (Img ${f.pageIndex + 1})") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            FormFieldType.DATE -> {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedTextField(
                                        value = f.value,
                                        onValueChange = { fields[idx] = f.copy(value = it) },
                                        label = { Text("${f.label} (Img ${f.pageIndex + 1})") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    GlassChip(selected = false, onClick = { fields[idx] = f.copy(value = todayFormatted()) }) {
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
                                    Text(
                                        "${f.label}: ${if (signatures.containsKey(f.id)) "Signed ✓" else "Not signed"}",
                                        fontSize = 12.sp,
                                        color = palette.ink,
                                    )
                                    GlassChip(selected = !signatures.containsKey(f.id), onClick = { signingFieldId = f.id }) {
                                        Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(14.dp), tint = palette.ink)
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (signatures.containsKey(f.id)) "Re-sign" else "Draw Signature", fontSize = 11.sp, color = palette.ink)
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
                                    Text("${f.label} (Img ${f.pageIndex + 1})", fontSize = 13.sp, color = palette.ink)
                                }
                            }
                            FormFieldType.MULTIPLE_CHOICE, FormFieldType.LIST -> {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("${f.label} (Img ${f.pageIndex + 1})", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.ink)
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

        // Export Buttons: Save Fillable PDF | Save Flattened PDF | Save PNG | Save JPEG
        val canExport = !isBusy && loadedImages.isNotEmpty()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(
                    selected = canExport,
                    onClick = {
                        if (!canExport) { onToast("Select an image first"); return@GlassChip }
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfFormsEngine.exportFillablePdfFromBitmaps(loadedImages.map { it.second }, fields.toList())
                                val name = "${cleanBase(activeName)}_fillable.pdf"
                                when (val res = outputProvider.writeBytes(name, "application/pdf", bytes)) {
                                    is SaveResult.Success -> { statusMsg = "Saved fillable PDF: ${res.finalFileName}"; onToast(statusMsg) }
                                    is SaveResult.Failure -> onToast("Save failed: ${res.reason}")
                                }
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Export failed: ${t.message}") }
                            finally { onBusyChange(false) }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.CheckBox, contentDescription = null, modifier = Modifier.size(15.dp), tint = palette.ink)
                    Spacer(Modifier.width(4.dp))
                    Text("Fillable PDF", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.ink)
                }
                GlassChip(
                    selected = false,
                    onClick = {
                        if (!canExport) { onToast("Select an image first"); return@GlassChip }
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfFormsEngine.exportFlattenedPdfFromBitmaps(loadedImages.map { it.second }, fields.toList(), signatures.toMap())
                                val name = "${cleanBase(activeName)}_filled.pdf"
                                when (val res = outputProvider.writeBytes(name, "application/pdf", bytes)) {
                                    is SaveResult.Success -> { statusMsg = "Saved filled PDF: ${res.finalFileName}"; onToast(statusMsg) }
                                    is SaveResult.Failure -> onToast("Save failed: ${res.reason}")
                                }
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Export failed: ${t.message}") }
                            finally { onBusyChange(false) }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(15.dp), tint = palette.ink)
                    Spacer(Modifier.width(4.dp))
                    Text("Flattened PDF", fontSize = 12.sp, color = palette.ink)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip(
                    selected = false,
                    onClick = {
                        val bmp = activeBmp ?: run { onToast("Select an image first"); return@GlassChip }
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfFormsEngine.renderFilledImageBytes(bmp, pageFields, signatures.toMap(), asPng = true)
                                val name = "${cleanBase(activeName)}_filled.png"
                                when (val res = outputProvider.writeBytes(name, "image/png", bytes)) {
                                    is SaveResult.Success -> { statusMsg = "Saved PNG: ${res.finalFileName}"; onToast(statusMsg) }
                                    is SaveResult.Failure -> onToast("Save failed: ${res.reason}")
                                }
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Export failed: ${t.message}") }
                            finally { onBusyChange(false) }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(15.dp), tint = palette.ink)
                    Spacer(Modifier.width(4.dp))
                    Text("Save Filled PNG", fontSize = 12.sp, color = palette.ink)
                }
                GlassChip(
                    selected = false,
                    onClick = {
                        val bmp = activeBmp ?: run { onToast("Select an image first"); return@GlassChip }
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PdfFormsEngine.renderFilledImageBytes(bmp, pageFields, signatures.toMap(), asPng = false)
                                val name = "${cleanBase(activeName)}_filled.jpg"
                                when (val res = outputProvider.writeBytes(name, "image/jpeg", bytes)) {
                                    is SaveResult.Success -> { statusMsg = "Saved JPEG: ${res.finalFileName}"; onToast(statusMsg) }
                                    is SaveResult.Failure -> onToast("Save failed: ${res.reason}")
                                }
                            } catch (ce: CancellationException) { throw ce }
                            catch (t: Throwable) { onToast("Export failed: ${t.message}") }
                            finally { onBusyChange(false) }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(15.dp), tint = palette.ink)
                    Spacer(Modifier.width(4.dp))
                    Text("Save Filled JPEG", fontSize = 12.sp, color = palette.ink)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onSave: (Bitmap) -> Unit,
) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var padW by remember { mutableIntStateOf(400) }
    var padH by remember { mutableIntStateOf(160) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Draw Signature", fontWeight = FontWeight.SemiBold) },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .border(1.dp, Color.Gray.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { p -> activeStroke = listOf(p) },
                                onDrag = { change, _ ->
                                    change.consume()
                                    activeStroke = activeStroke + change.position
                                },
                                onDragEnd = {
                                    if (activeStroke.size > 1) strokes.add(activeStroke)
                                    activeStroke = emptyList()
                                },
                            )
                        },
                ) {
                    padW = size.width.toInt().coerceAtLeast(240)
                    padH = size.height.toInt().coerceAtLeast(100)
                    (strokes + listOf(activeStroke)).forEach { pts ->
                        if (pts.size < 2) return@forEach
                        val p = Path().apply {
                            moveTo(pts.first().x, pts.first().y)
                            for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                        }
                        drawPath(p, color = Color(0xFF0F172A), style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { strokes.clear(); activeStroke = emptyList() }) { Text("Clear") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val bmp = Bitmap.createBitmap(padW, padH, Bitmap.Config.ARGB_8888)
                    val c = AndroidCanvas(bmp)
                    c.drawColor(AndroidColor.TRANSPARENT)
                    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        color = AndroidColor.rgb(15, 23, 42)
                        style = AndroidPaint.Style.STROKE
                        strokeWidth = 5f
                        strokeCap = AndroidPaint.Cap.ROUND
                        strokeJoin = AndroidPaint.Join.ROUND
                    }
                    strokes.forEach { pts ->
                        if (pts.size < 2) return@forEach
                        val path = AndroidPath().apply {
                            moveTo(pts.first().x, pts.first().y)
                            for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                        }
                        c.drawPath(path, paint)
                    }
                    onSave(bmp)
                },
            ) { Text("Use Signature") }
        },
    )
}

@Composable
internal fun FormTemplatesDialog(
    currentFields: List<PdfFormField>,
    onDismiss: () -> Unit,
    onLoadTemplate: (List<PdfFormField>) -> Unit,
    onToast: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var nameDraft by remember { mutableStateOf("") }
    var templates by remember { mutableStateOf(PdfFormsEngine.listTemplates(ctx)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Form Templates", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text("Save current layout as...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = {
                        if (nameDraft.isBlank()) {
                            onToast("Enter a template name")
                        } else if (currentFields.isEmpty()) {
                            onToast("Add at least one field first")
                        } else {
                            PdfFormsEngine.saveTemplate(ctx, nameDraft, currentFields)
                            templates = PdfFormsEngine.listTemplates(ctx)
                            nameDraft = ""
                            onToast("Template saved offline")
                        }
                    },
                ) { Text("Save Template (${currentFields.size} fields)") }

                if (templates.isEmpty()) {
                    Text("No saved templates yet.", fontSize = 12.sp, color = Color.Gray)
                } else {
                    templates.forEach { tpl ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                tpl,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        val loaded = PdfFormsEngine.loadTemplate(ctx, tpl)
                                        onLoadTemplate(loaded)
                                    }
                                    .padding(vertical = 6.dp),
                            )
                            IconButton(
                                onClick = {
                                    PdfFormsEngine.deleteTemplate(ctx, tpl)
                                    templates = PdfFormsEngine.listTemplates(ctx)
                                },
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete template", tint = Color(0xFFDC2626))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
