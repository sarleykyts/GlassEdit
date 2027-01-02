package com.glassedit.app.ui.desk

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PointF
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.data.imageio.ImageIO
import com.glassedit.app.data.repository.AndroidOutputPathProvider
import com.glassedit.app.processing.utility.PdfCompressLevel
import com.glassedit.app.processing.utility.PdfPageNumberConfig
import com.glassedit.app.processing.utility.PdfPageRef
import com.glassedit.app.processing.utility.PdfSuiteProcessor
import com.glassedit.app.processing.utility.PdfToolkitProcessor
import com.glassedit.app.processing.utility.PdfWatermarkConfig
import com.glassedit.app.processing.utility.PhotocopierScannerProcessor
import com.glassedit.app.processing.utility.PhotocopyMode
import com.glassedit.app.processing.utility.RecipeStore
import com.glassedit.app.processing.utility.SavedRecipePreset
import com.glassedit.app.ui.ScrollablePillRow
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.domain.usecase.SaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID

private data class RecipeLogStep(
    val id: String,
    val label: String,
    val detail: String,
    val enabled: Boolean = true,
)

@Composable
internal fun RecipeRunnerDialog(
    initialRecipe: SavedRecipePreset?,
    onDismiss: () -> Unit,
    onSavedToast: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val palette = LocalGlassPalette.current
    val scope = rememberCoroutineScope()
    val outputProvider = remember(ctx) { AndroidOutputPathProvider(ctx.applicationContext) }

    var createMode by remember(initialRecipe) { mutableStateOf(initialRecipe == null) }
    var isPdfMode by remember(initialRecipe) {
        mutableStateOf(initialRecipe?.id?.startsWith("pdf_") == true)
    }
    var newName by remember { mutableStateOf("") }
    var newGrayscale by remember { mutableStateOf(false) }
    var newBwScan by remember { mutableStateOf(false) }
    var newMagicColor by remember { mutableStateOf(false) }
    var newWatermark by remember { mutableStateOf("") }
    var newTargetKb by remember { mutableStateOf("") }
    var newPageNumbers by remember { mutableStateOf(false) }

    var activeRecipe by remember(initialRecipe) { mutableStateOf(initialRecipe) }
    val steps = remember { mutableStateListOf<RecipeLogStep>() }
    var sourceBmp by remember { mutableStateOf<Bitmap?>(null) }
    var resultBmp by remember { mutableStateOf<Bitmap?>(null) }
    var pdfPages by remember { mutableStateOf<List<PdfPageRef>>(emptyList()) }
    var pdfResultBytes by remember { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf("") }

    fun buildStepsFromRecipe(r: SavedRecipePreset): List<RecipeLogStep> {
        val list = mutableListOf<RecipeLogStep>()
        if (r.photocopyMode == "BW_PHOTOCOPY") list.add(RecipeLogStep("bw", "B&W Photocopy", "Adaptive black & white document threshold"))
        if (r.photocopyMode == "MAGIC_COLOR") list.add(RecipeLogStep("magic", "Magic Color", "Brightens paper & boosts ink clarity"))
        if (r.photocopyMode == "GRAYSCALE") list.add(RecipeLogStep("gray", "Grayscale", "Removes color channels for crisp printing"))
        if (r.watermarkText.isNotBlank()) list.add(RecipeLogStep("wm", "Watermark", "Diagonal overlay: \"${r.watermarkText}\""))
        if (r.autoTrimBorders) list.add(RecipeLogStep("num", if (isPdfMode) "Page Numbers" else "Auto-Contrast", if (isPdfMode) "Adds Page X of Y footer" else "Balances exposure"))
        if (r.targetSizeKb > 0) list.add(RecipeLogStep("comp", "Compress", "Target ≤ ${r.targetSizeKb} KB"))
        if (list.isEmpty()) list.add(RecipeLogStep("gray", "Grayscale", "Clean monochrome pass"))
        return list
    }

    LaunchedEffect(activeRecipe) {
        val r = activeRecipe ?: return@LaunchedEffect
        steps.clear()
        steps.addAll(buildStepsFromRecipe(r))
    }

    suspend fun recomputeImage() {
        val base = sourceBmp ?: return
        busy = true
        try {
            val out = withContext(Dispatchers.Default) {
                var work = base.copy(Bitmap.Config.ARGB_8888, true)
                steps.filter { it.enabled }.forEach { st ->
                    when (st.id) {
                        "bw" -> work = PhotocopierScannerProcessor.scanAndEnhance(work, listOf(PointF(0f, 0f), PointF(1f, 0f), PointF(1f, 1f), PointF(0f, 1f)), PhotocopyMode.BW_PHOTOCOPY, 0f)
                        "magic" -> work = PhotocopierScannerProcessor.scanAndEnhance(work, listOf(PointF(0f, 0f), PointF(1f, 0f), PointF(1f, 1f), PointF(0f, 1f)), PhotocopyMode.MAGIC_COLOR, 0f)
                        "gray" -> {
                            val g = Bitmap.createBitmap(work.width, work.height, Bitmap.Config.ARGB_8888)
                            val c = AndroidCanvas(g)
                            val cm = ColorMatrix().apply { setSaturation(0f) }
                            c.drawBitmap(work, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(cm) })
                            work = g
                        }
                        "wm" -> {
                            val w = Bitmap.createBitmap(work.width, work.height, Bitmap.Config.ARGB_8888)
                            val c = AndroidCanvas(w)
                            c.drawBitmap(work, 0f, 0f, null)
                            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = AndroidColor.argb(90, 120, 120, 130)
                                textSize = (minOf(w.width, w.height) * 0.08f).coerceAtLeast(22f)
                                textAlign = Paint.Align.CENTER
                                isFakeBoldText = true
                            }
                            c.save(); c.rotate(-32f, w.width * 0.5f, w.height * 0.5f)
                            c.drawText(activeRecipe?.watermarkText.orEmpty().ifBlank { "CROPLY" }, w.width * 0.5f, w.height * 0.5f, p)
                            c.restore()
                            work = w
                        }
                    }
                }
                work
            }
            resultBmp = out
            statusMsg = "Ready (${steps.count { it.enabled }}/${steps.size} steps) — review & tap Save Final File"
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            statusMsg = "Error: ${t.message ?: "Failed"}"
        } finally {
            busy = false
        }
    }

    suspend fun recomputePdf() {
        if (pdfPages.isEmpty()) return
        busy = true
        try {
            val activeIds = steps.filter { it.enabled }.map { it.id }.toSet()
            val gray = "gray" in activeIds || "bw" in activeIds
            val wm = if ("wm" in activeIds) PdfWatermarkConfig(activeRecipe?.watermarkText.orEmpty().ifBlank { "CONFIDENTIAL" }) else null
            val num = if ("num" in activeIds) PdfPageNumberConfig() else null
            val edge = if ("comp" in activeIds) PdfCompressLevel.HIGH.maxEdge else 1550
            val qual = if ("comp" in activeIds) PdfCompressLevel.HIGH.jpegQuality else 100
            pdfResultBytes = PdfSuiteProcessor.buildPdf(pdfPages, maxEdge = edge, jpegQuality = qual, grayscale = gray, watermark = wm, numbering = num)
            statusMsg = "PDF ready (${steps.count { it.enabled }}/${steps.size} steps) — review & tap Save Final File"
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            statusMsg = "PDF error: ${t.message ?: "Failed"}"
        } finally {
            busy = false
        }
    }

    val imgPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            try {
                sourceBmp = ImageIO.decodePreview(ctx.contentResolver, uri, maxEdge = 1200)
                recomputeImage()
            } catch (ce: CancellationException) { throw ce }
            catch (t: Throwable) { statusMsg = "Load failed: ${t.message ?: "Error"}" }
            finally { busy = false }
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            try {
                val nm = runCatching {
                    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }.getOrNull() ?: "document.pdf"
                val imported = PdfSuiteProcessor.importPdf(ctx, uri, nm)
                if (pdfPages.isNotEmpty()) PdfToolkitProcessor.cleanupTempFiles(pdfPages.map { it.tempFile }.toSet())
                pdfPages = imported
                recomputePdf()
            } catch (ce: CancellationException) { throw ce }
            catch (t: Throwable) { statusMsg = "PDF load failed: ${t.message ?: "Error"}" }
            finally { busy = false }
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (pdfPages.isNotEmpty()) PdfToolkitProcessor.cleanupTempFiles(pdfPages.map { it.tempFile }.toSet())
            onDismiss()
        },
        title = { Text(if (createMode) "New Custom Recipe" else (activeRecipe?.name ?: "Run Recipe"), fontSize = 17.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (createMode) {
                    ScrollablePillRow {
                        GlassChip(label = "Image Recipe", selected = !isPdfMode, onClick = { isPdfMode = false })
                        GlassChip(label = "PDF Recipe", selected = isPdfMode, onClick = { isPdfMode = true })
                    }
                    OutlinedTextField(value = newName, onValueChange = { newName = it.take(40) }, label = { Text("Recipe name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ScrollablePillRow {
                        GlassChip(label = "Grayscale", selected = newGrayscale, onClick = { newGrayscale = !newGrayscale })
                        GlassChip(label = "B&W Scan", selected = newBwScan, onClick = { newBwScan = !newBwScan })
                        GlassChip(label = "Magic Color", selected = newMagicColor, onClick = { newMagicColor = !newMagicColor })
                        if (isPdfMode) GlassChip(label = "Page Numbers", selected = newPageNumbers, onClick = { newPageNumbers = !newPageNumbers })
                    }
                    OutlinedTextField(value = newWatermark, onValueChange = { newWatermark = it.take(40) }, label = { Text("Watermark text (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = newTargetKb, onValueChange = { newTargetKb = it.filter(Char::isDigit).take(5) }, label = { Text("Target KB compress (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                } else {
                    val rb = resultBmp
                    if (!isPdfMode && rb != null && !rb.isRecycled) {
                        val ib = remember(rb) { rb.asImageBitmap() }
                        Image(bitmap = ib, contentDescription = "Recipe preview", modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Fit)
                    }
                    ScrollablePillRow {
                        GlassChip(
                            label = if (isPdfMode) "Pick PDF" else "Pick Image",
                            selected = true,
                            onClick = {
                                if (isPdfMode) pdfPicker.launch(arrayOf("application/pdf"))
                                else imgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                        )
                    }
                    if (busy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = palette.accentSky)
                            Text("Running steps...", fontSize = 12.sp, color = palette.secondaryInk)
                        }
                    } else if (statusMsg.isNotEmpty()) {
                        Text(statusMsg, fontSize = 11.sp, color = palette.accentSky, fontWeight = FontWeight.SemiBold)
                    }
                    Text("Execution Log (Undo any single step)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    steps.forEachIndexed { idx, st ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, palette.edgeHighlight, RoundedCornerShape(8.dp))
                                .background(if (st.enabled) palette.cardTint.copy(alpha = 0.7f) else Color.Black.copy(alpha = 0.18f))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${idx + 1}. ${st.label}${if (!st.enabled) " (undone)" else ""}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (st.enabled) palette.primaryInk else palette.secondaryInk)
                                Text(st.detail, fontSize = 10.sp, color = palette.secondaryInk)
                            }
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    if (busy) return@TextButton
                                    steps[idx] = st.copy(enabled = !st.enabled)
                                    scope.launch { if (isPdfMode) recomputePdf() else recomputeImage() }
                                },
                            ) {
                                Text(if (st.enabled) "Undo" else "Restore", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (createMode) {
                TextButton(onClick = {
                    val mode = when {
                        newBwScan -> "BW_PHOTOCOPY"
                        newMagicColor -> "MAGIC_COLOR"
                        newGrayscale -> "GRAYSCALE"
                        else -> "ORIGINAL"
                    }
                    val prefix = if (isPdfMode) "pdf_" else "img_"
                    val created = SavedRecipePreset(
                        id = "${prefix}${UUID.randomUUID().toString().take(8)}",
                        name = newName.trim().ifBlank { if (isPdfMode) "Custom PDF Recipe" else "Custom Image Recipe" },
                        photocopyMode = mode,
                        targetSizeKb = newTargetKb.toIntOrNull() ?: 0,
                        watermarkText = newWatermark.trim(),
                        autoTrimBorders = newPageNumbers,
                    )
                    val existing = RecipeStore.loadAll(ctx.applicationContext).toMutableList()
                    existing.add(0, created)
                    RecipeStore.saveAll(ctx.applicationContext, existing)
                    activeRecipe = created
                    createMode = false
                    statusMsg = "Saved recipe \"${created.name}\" — pick a file to run it"
                    onSavedToast(statusMsg)
                }) { Text("Save Recipe") }
            } else {
                TextButton(
                    enabled = !busy && ((isPdfMode && pdfResultBytes != null) || (!isPdfMode && resultBmp != null)),
                    onClick = {
                        if (busy) return@TextButton
                        scope.launch {
                            busy = true
                            try {
                                val ts = System.currentTimeMillis()
                                val res = if (isPdfMode) {
                                    val bytes = pdfResultBytes ?: return@launch
                                    outputProvider.writeBytes("Croply_Recipe_$ts.pdf", "application/pdf", bytes)
                                } else {
                                    val bmp = resultBmp ?: return@launch
                                    val baos = ByteArrayOutputStream()
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 90, baos)
                                    outputProvider.writeBytes("Croply_Recipe_$ts.jpg", "image/jpeg", baos.toByteArray())
                                }
                                val msg = if (res is SaveResult.Success) "Saved ${res.finalFileName} to ${outputProvider.displayPath}" else "Export failed: ${(res as SaveResult.Failure).reason}"
                                statusMsg = msg
                                onSavedToast(msg)
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (t: Throwable) {
                                val msg = "Export error: ${t.message ?: "Failed"}"
                                statusMsg = msg
                                onSavedToast(msg)
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("Save Final File") }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                if (pdfPages.isNotEmpty()) PdfToolkitProcessor.cleanupTempFiles(pdfPages.map { it.tempFile }.toSet())
                onDismiss()
            }) { Text("Close") }
        },
    )
}
