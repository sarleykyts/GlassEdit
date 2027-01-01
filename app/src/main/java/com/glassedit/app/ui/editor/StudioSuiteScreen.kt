package com.glassedit.app.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.PointF
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.data.imageio.ImageIO
import com.glassedit.app.data.imageio.OutputFormat
import com.glassedit.app.processing.utility.AnnotationKind
import com.glassedit.app.processing.utility.BlankPaperType
import com.glassedit.app.processing.utility.CalloutAnnotation
import com.glassedit.app.processing.utility.CloneStampOp
import com.glassedit.app.processing.utility.CreativeStudioProcessors
import com.glassedit.app.processing.utility.ExifField
import com.glassedit.app.processing.utility.ExifInspector
import com.glassedit.app.processing.utility.FrameStyle
import com.glassedit.app.processing.utility.PhotocopierScannerProcessor
import com.glassedit.app.processing.utility.PhotocopyMode
import com.glassedit.app.processing.utility.PrintAndUtilityProcessors
import com.glassedit.app.processing.utility.ReceiptStitcherProcessor
import com.glassedit.app.processing.utility.RecipeStore
import com.glassedit.app.processing.utility.SavedRecipePreset
import com.glassedit.app.processing.utility.SensitiveRedactor
import com.glassedit.app.processing.utility.TargetSizeCompressor
import com.glassedit.app.ui.ScrollablePillRow
import com.glassedit.app.ui.glass.GlassCard
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.glass.GlassPill
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.domain.usecase.OutputPathProvider
import com.glassedit.domain.usecase.SaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

val STUDIO_TOOL_IDS = setOf(
    "photocopier",
    "receipt_stitcher",
    "exif_inspector",
    "healing_clone",
    "curves_split",
    "auto_trim",
    "callout_markup",
    "frame_studio",
    "meme_maker",
    "barcode_qr",
    "blank_paper",
    "page_stamper",
    "dpi_calc",
    "before_after",
    "contact_sheet",
    "batch_zip",
    "saved_recipes",
    "target_compress",
)

@Composable
internal fun ColumnScope.StudioSuiteWorkspace(
    toolId: String,
    sourceUri: Uri?,
    sourceBitmap: Bitmap?,
    outputProvider: OutputPathProvider,
    isBusy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onToast: (String) -> Unit,
    onPickSingleImage: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalGlassPalette.current

    var resultBmp by remember(toolId, sourceBitmap) { mutableStateOf<Bitmap?>(sourceBitmap) }
    var previewZoom by remember(toolId) { mutableFloatStateOf(1f) }
    var previewPan by remember(toolId) { mutableStateOf(Offset.Zero) }
    val multiUris = remember(toolId) { mutableStateListOf<Uri>() }
    val multiBmps = remember(toolId) { mutableStateListOf<Bitmap>() }

    // Loupe state for precise placement tools
    var loupeVisible by remember { mutableStateOf(false) }
    var loupeX by remember { mutableFloatStateOf(0.5f) }
    var loupeY by remember { mutableFloatStateOf(0.5f) }

    val multiPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(20)
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            onBusyChange(true)
            try {
                multiUris.clear()
                multiBmps.clear()
                val res = context.applicationContext.contentResolver
                uris.forEach { u ->
                    val b = ImageIO.decodePreview(res, u, maxEdge = 900)
                    multiUris.add(u)
                    multiBmps.add(b)
                }
                onToast("Loaded ${multiBmps.size} image(s)")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                onToast("Could not load images: ${t.message ?: "Error"}")
            } finally {
                onBusyChange(false)
            }
        }
    }

    // Tool-specific state
    var photocopyMode by remember(toolId) { mutableStateOf(PhotocopyMode.MAGIC_COLOR) }
    var photocopyBias by remember(toolId) { mutableFloatStateOf(0f) }

    var stitchOverlap by remember(toolId) { mutableFloatStateOf(0f) }
    var stitchDivider by remember(toolId) { mutableFloatStateOf(2f) }

    var exifFields by remember(toolId, sourceUri) { mutableStateOf<List<ExifField>>(emptyList()) }

    var cloneSrc by remember(toolId) { mutableStateOf<Pair<Float, Float>?>(null) }
    val cloneOps = remember(toolId) { mutableStateListOf<CloneStampOp>() }
    var cloneRadius by remember(toolId) { mutableFloatStateOf(0.06f) }

    var redGain by remember(toolId) { mutableFloatStateOf(1f) }
    var greenGain by remember(toolId) { mutableFloatStateOf(1f) }
    var blueGain by remember(toolId) { mutableFloatStateOf(1f) }
    var midGamma by remember(toolId) { mutableFloatStateOf(1f) }
    var shadowStrength by remember(toolId) { mutableFloatStateOf(0f) }
    var highlightStrength by remember(toolId) { mutableFloatStateOf(0f) }

    var trimTolerance by remember(toolId) { mutableFloatStateOf(28f) }

    var annKind by remember(toolId) { mutableStateOf(AnnotationKind.ARROW) }
    var annStart by remember(toolId) { mutableStateOf<Pair<Float, Float>?>(null) }
    val annList = remember(toolId) { mutableStateListOf<CalloutAnnotation>() }
    var annColor by remember(toolId) { mutableIntStateOf(AndroidColor.rgb(220, 38, 38)) }

    var frameStyle by remember(toolId) { mutableStateOf(FrameStyle.POLAROID) }
    var frameBorder by remember(toolId) { mutableFloatStateOf(0.07f) }
    var frameCaption by remember(toolId) { mutableStateOf("") }

    var memeTop by remember(toolId) { mutableStateOf("") }
    var memeBottom by remember(toolId) { mutableStateOf("") }
    var memeBarMode by remember(toolId) { mutableStateOf(true) }

    var barcodeText by remember(toolId) { mutableStateOf("CROPLY-2027") }

    var paperType by remember(toolId) { mutableStateOf(BlankPaperType.RULED) }
    var paperSpacingMm by remember(toolId) { mutableFloatStateOf(8f) }

    var headerText by remember(toolId) { mutableStateOf("") }
    var footerText by remember(toolId) { mutableStateOf("Printed with Croply") }
    var pageNumText by remember(toolId) { mutableStateOf("Page 1 of 1") }

    var splitOverlay by remember(toolId) { mutableStateOf(false) }

    var targetKb by remember(toolId) { mutableFloatStateOf(200f) }

    val recipes = remember(toolId) { mutableStateListOf<SavedRecipePreset>().apply { addAll(RecipeStore.loadAll(context)) } }
    var newRecipeName by remember(toolId) { mutableStateOf("") }

    // Load EXIF automatically for exif_inspector
    LaunchedEffect(toolId, sourceUri) {
        if (toolId == "exif_inspector" && sourceUri != null) {
            exifFields = ExifInspector.inspect(context.applicationContext.contentResolver, sourceUri)
        }
    }

    // Live barcode preview
    LaunchedEffect(toolId, barcodeText) {
        if (toolId == "barcode_qr") {
            resultBmp = PrintAndUtilityProcessors.generateCode39Barcode(barcodeText)
        }
    }

    suspend fun saveBitmapPng(bmp: Bitmap, prefix: String) {
        val bytes = ImageIO.encodeClean(bmp, OutputFormat.PNG, quality = 100, cacheDir = context.applicationContext.cacheDir)
        val res = outputProvider.writeBytes("${prefix}_${System.currentTimeMillis()}.png", OutputFormat.PNG.mimeType, bytes)
        onToast(if (res is SaveResult.Success) "Saved ${res.finalFileName} to ${outputProvider.displayPath}" else "Save failed")
    }

    // Pinned preview area at top
    val needsPreview = toolId !in setOf("blank_paper", "batch_zip", "saved_recipes")
    if (needsPreview) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(275.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF141820))
                .border(1.dp, palette.edgeHighlight, RoundedCornerShape(20.dp))
                .pointerInput(toolId, cloneSrc, annKind, annStart) {
                    if (toolId == "healing_clone" || toolId == "callout_markup") {
                        detectTapGestures { offset ->
                            val nx = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val ny = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            loupeX = nx; loupeY = ny; loupeVisible = true
                            if (toolId == "healing_clone") {
                                val src = cloneSrc
                                if (src == null) {
                                    cloneSrc = nx to ny
                                    onToast("Source sampled — now tap blemish to heal/clone")
                                } else {
                                    cloneOps.add(CloneStampOp(src.first, src.second, nx, ny, radiusNorm = cloneRadius))
                                    val base = sourceBitmap ?: return@detectTapGestures
                                    scope.launch {
                                        resultBmp = CreativeStudioProcessors.applyCloneStamp(base, cloneOps.toList())
                                    }
                                }
                            } else {
                                if (annKind == AnnotationKind.BADGE) {
                                    val n = annList.count { it.kind == AnnotationKind.BADGE } + 1
                                    annList.add(CalloutAnnotation(AnnotationKind.BADGE, nx, ny, nx, ny, annColor, badgeNumber = n))
                                    val base = sourceBitmap ?: return@detectTapGestures
                                    scope.launch { resultBmp = CreativeStudioProcessors.renderAnnotations(base, annList.toList()) }
                                } else {
                                    val s = annStart
                                    if (s == null) {
                                        annStart = nx to ny
                                        onToast("Start point set — tap end point")
                                    } else {
                                        annList.add(CalloutAnnotation(annKind, s.first, s.second, nx, ny, annColor))
                                        annStart = null
                                        val base = sourceBitmap ?: return@detectTapGestures
                                        scope.launch { resultBmp = CreativeStudioProcessors.renderAnnotations(base, annList.toList()) }
                                    }
                                }
                            }
                        }
                    } else {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nz = (previewZoom * zoom).coerceIn(1f, 4f)
                            previewZoom = nz
                            previewPan = if (nz <= 1.01f) Offset.Zero else previewPan + pan
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val bmp = resultBmp
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "$toolId preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                        .graphicsLayer {
                            scaleX = previewZoom
                            scaleY = previewZoom
                            translationX = previewPan.x
                            translationY = previewPan.y
                        },
                )
            } else {
                Text("Select an image below to begin", color = Color(0xFFD1D5DB), fontSize = 13.sp)
            }
            PrecisionLoupeOverlay(
                bitmap = resultBmp,
                focusXNorm = loupeX,
                focusYNorm = loupeY,
                visible = loupeVisible && (toolId == "healing_clone" || toolId == "callout_markup"),
                modifier = Modifier.fillMaxSize(),
            )
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), color = palette.accentSky)
            }
            if (previewZoom > 1.05f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .clickable { previewZoom = 1f; previewPan = Offset.Zero }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("Reset ${String.format("%.1f", previewZoom)}×", color = Color.White, fontSize = 11.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }

    // Scrollable controls tailored to active tool
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (toolId) {
            "photocopier" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Photocopier & Perspective Scanner", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    Spacer(Modifier.height(6.dp))
                    ScrollablePillRow {
                        GlassPill("Pick Photo", accented = sourceBitmap == null, onClick = onPickSingleImage)
                        PhotocopyMode.entries.forEach { m ->
                            GlassChip(m.label, photocopyMode == m, { photocopyMode = m })
                        }
                    }
                    Text("Contrast / Threshold Bias: ${(photocopyBias * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                    Slider(value = photocopyBias, onValueChange = { photocopyBias = it }, valueRange = -0.35f..0.35f)
                    ScrollablePillRow {
                        GlassPill("Apply Filter", accented = true, enabled = sourceBitmap != null && !isBusy, onClick = {
                            val src = sourceBitmap ?: return@GlassPill
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    resultBmp = PhotocopierScannerProcessor.scanAndEnhance(
                                        source = src,
                                        cornersNorm = listOf(PointF(0f, 0f), PointF(1f, 0f), PointF(1f, 1f), PointF(0f, 1f)),
                                        mode = photocopyMode,
                                        thresholdBias = photocopyBias,
                                    )
                                } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) }
                            }
                        })
                        GlassPill("Save PNG", enabled = resultBmp != null && !isBusy, onClick = {
                            val bmp = resultBmp ?: return@GlassPill
                            scope.launch { onBusyChange(true); try { saveBitmapPng(bmp, "Croply_Scan") } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) } }
                        })
                    }
                }
            }

            "receipt_stitcher" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Long Receipt / Chat Stitcher", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    Spacer(Modifier.height(6.dp))
                    ScrollablePillRow {
                        GlassPill("Pick Screenshots (${multiBmps.size})", accented = true, onClick = {
                            multiPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        })
                    }
                    Text("Trim top overlap per image: ${stitchOverlap.toInt()} px", fontSize = 11.sp, color = palette.primaryInk)
                    Slider(value = stitchOverlap, onValueChange = { stitchOverlap = it }, valueRange = 0f..320f)
                    Text("Divider line thickness: ${stitchDivider.toInt()} px", fontSize = 11.sp, color = palette.primaryInk)
                    Slider(value = stitchDivider, onValueChange = { stitchDivider = it }, valueRange = 0f..16f)
                    ScrollablePillRow {
                        GlassPill("Stitch Preview", accented = true, enabled = multiBmps.isNotEmpty() && !isBusy, onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    resultBmp = ReceiptStitcherProcessor.stitchVertical(multiBmps.toList(), stitchOverlap.toInt(), stitchDivider.toInt())
                                    onToast("Stitched ${multiBmps.size} images!")
                                } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) }
                            }
                        })
                        GlassPill("Save Long PNG", enabled = resultBmp != null && !isBusy, onClick = {
                            val bmp = resultBmp ?: return@GlassPill
                            scope.launch { onBusyChange(true); try { saveBitmapPng(bmp, "Croply_Stitched") } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) } }
                        })
                    }
                }
            }

            "exif_inspector" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("EXIF / Metadata Inspector", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    Spacer(Modifier.height(4.dp))
                    Text("Croply strips GPS & camera EXIF automatically when saving.", fontSize = 11.sp, color = palette.secondaryInk)
                    Spacer(Modifier.height(8.dp))
                    GlassPill("Pick Image", accented = sourceUri == null, onClick = onPickSingleImage)
                    Spacer(Modifier.height(8.dp))
                    if (exifFields.isEmpty()) {
                        Text("No EXIF metadata detected (or pick a camera photo).", fontSize = 12.sp, color = palette.secondaryInk)
                    } else {
                        exifFields.forEach { f ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(f.tag, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = if (f.isSensitive) Color(0xFFDC2626) else palette.primaryInk)
                                Text(f.value, fontSize = 12.sp, color = palette.secondaryInk)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        GlassPill("Save Clean Copy (Strip All Metadata)", accented = true, enabled = sourceBitmap != null && !isBusy, onClick = {
                            val bmp = sourceBitmap ?: return@GlassPill
                            scope.launch { onBusyChange(true); try { saveBitmapPng(bmp, "Croply_CleanNoExif") } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) } }
                        })
                    }
                }
            }

            "healing_clone" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Healing Brush & Clone Stamp", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    Text("1. Tap a clean area to sample. 2. Tap blemishes to clone over them.", fontSize = 11.sp, color = palette.secondaryInk)
                    Text("Brush radius: ${(cloneRadius * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                    Slider(value = cloneRadius, onValueChange = { cloneRadius = it }, valueRange = 0.02f..0.18f)
                    ScrollablePillRow {
                        GlassPill("Pick Photo", accented = sourceBitmap == null, onClick = onPickSingleImage)
                        GlassPill("Re-sample Source", onClick = { cloneSrc = null; onToast("Tap clean area to sample") })
                        GlassPill("Undo Patch", enabled = cloneOps.isNotEmpty(), onClick = {
                            cloneOps.removeAt(cloneOps.lastIndex)
                            val base = sourceBitmap ?: return@GlassPill
                            scope.launch { resultBmp = CreativeStudioProcessors.applyCloneStamp(base, cloneOps.toList()) }
                        })
                        GlassPill("Save PNG", accented = true, enabled = resultBmp != null && !isBusy, onClick = {
                            val bmp = resultBmp ?: return@GlassPill
                            scope.launch { onBusyChange(true); try { saveBitmapPng(bmp, "Croply_Healed") } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) } }
                        })
                    }
                }
            }

            "curves_split" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("RGB Curves & Split-Tone Editor", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    Text("Red Gain: ${String.format("%.2f", redGain)}", fontSize = 11.sp, color = palette.primaryInk)
                    Slider(value = redGain, onValueChange = { redGain = it }, valueRange = 0.5f..1.6f)
                    Text("Green Gain: ${String.format("%.2f", greenGain)}", fontSize = 11.sp, color = palette.primaryInk)
                    Slider(value = greenGain, onValueChange = { greenGain = it }, valueRange = 0.5f..1.6f)
                    Text("Blue Gain: ${String.format("%.2f", blueGain)}", fontSize = 11.sp, color = palette.primaryInk)
                    Slider(value = blueGain, onValueChange = { blueGain = it }, valueRange = 0.5f..1.6f)
                    Text("Midtone Gamma: ${String.format("%.2f", midGamma)}", fontSize = 11.sp, color = palette.primaryInk)
                    Slider(value = midGamma, onValueChange = { midGamma = it }, valueRange = 0.45f..2.2f)
                    Text("Cool Shadow Split-Tone: ${(shadowStrength * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                    Slider(value = shadowStrength, onValueChange = { shadowStrength = it }, valueRange = 0f..0.6f)
                    Text("Warm Highlight Split-Tone: ${(highlightStrength * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                    Slider(value = highlightStrength, onValueChange = { highlightStrength = it }, valueRange = 0f..0.6f)
                    ScrollablePillRow {
                        GlassPill("Pick Photo", accented = sourceBitmap == null, onClick = onPickSingleImage)
                        GlassPill("Apply Grade", accented = true, enabled = sourceBitmap != null && !isBusy, onClick = {
                            val src = sourceBitmap ?: return@GlassPill
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    resultBmp = CreativeStudioProcessors.applyRgbCurvesAndSplitTone(
                                        src, redGain, greenGain, blueGain, midGamma,
                                        AndroidColor.rgb(24, 58, 128), shadowStrength,
                                        AndroidColor.rgb(245, 180, 90), highlightStrength,
                                    )
                                } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) }
                            }
                        })
                        GlassPill("Save PNG", enabled = resultBmp != null && !isBusy, onClick = {
                            val bmp = resultBmp ?: return@GlassPill
                            scope.launch { onBusyChange(true); try { saveBitmapPng(bmp, "Croply_Graded") } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) } }
                        })
                    }
                }
            }

            "auto_trim" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Auto-Trim Solid Borders", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    Text("Color match tolerance: ${trimTolerance.toInt()}", fontSize = 11.sp, color = palette.primaryInk)
                    Slider(value = trimTolerance, onValueChange = { trimTolerance = it }, valueRange = 6f..85f)
                    ScrollablePillRow {
                        GlassPill("Pick Photo", accented = sourceBitmap == null, onClick = onPickSingleImage)
                        GlassPill("Auto-Trim Now", accented = true, enabled = sourceBitmap != null && !isBusy, onClick = {
                            val src = sourceBitmap ?: return@GlassPill
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    resultBmp = CreativeStudioProcessors.autoTrimSolidBorders(src, trimTolerance.toInt())
                                    onToast("Trimmed borders → ${resultBmp?.width}×${resultBmp?.height}px")
                                } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) }
                            }
                        })
                        GlassPill("Save PNG", enabled = resultBmp != null && !isBusy, onClick = {
                            val bmp = resultBmp ?: return@GlassPill
                            scope.launch { onBusyChange(true); try { saveBitmapPng(bmp, "Croply_Trimmed") } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) } }
                        })
                    }
                }
            }

            "callout_markup" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Callout & Markup Annotator", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    Text("Tap start & end on preview for arrows/shapes, or tap once for numbered step badges.", fontSize = 11.sp, color = palette.secondaryInk)
                    ScrollablePillRow {
                        GlassPill("Pick Photo", accented = sourceBitmap == null, onClick = onPickSingleImage)
                        AnnotationKind.entries.forEach { k ->
                            GlassChip(k.label, annKind == k, { annKind = k; annStart = null })
                        }
                    }
                    ScrollablePillRow {
                        GlassPill("Undo Markup", enabled = annList.isNotEmpty(), onClick = {
                            annList.removeAt(annList.lastIndex)
                            val base = sourceBitmap ?: return@GlassPill
                            scope.launch { resultBmp = CreativeStudioProcessors.renderAnnotations(base, annList.toList()) }
                        })
                        GlassPill("Save PNG", accented = true, enabled = resultBmp != null && !isBusy, onClick = {
                            val bmp = resultBmp ?: return@GlassPill
                            scope.launch { onBusyChange(true); try { saveBitmapPng(bmp, "Croply_Annotated") } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) } }
                        })
                    }
                }
            }

            "frame_studio" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Frame & Polaroid Studio", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    ScrollablePillRow {
                        GlassPill("Pick Photo", accented = sourceBitmap == null, onClick = onPickSingleImage)
                        FrameStyle.entries.forEach { fs ->
                            GlassChip(fs.label, frameStyle == fs, { frameStyle = fs })
                        }
                    }
                    Text("Border thickness: ${(frameBorder * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                    Slider(value = frameBorder, onValueChange = { frameBorder = it }, valueRange = 0.02f..0.20f)
                    OutlinedTextField(value = frameCaption, onValueChange = { frameCaption = it.take(40) }, label = { Text("Caption (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ScrollablePillRow {
                        GlassPill("Render Frame", accented = true, enabled = sourceBitmap != null && !isBusy, onClick = {
                            val src = sourceBitmap ?: return@GlassPill
                            scope.launch {
                                onBusyChange(true)
                                try { resultBmp = CreativeStudioProcessors.applyFrameOrPolaroid(src, frameStyle, frameBorder, frameCaption) }
                                finally { onBusyChange(false) }
                            }
                        })
                        GlassPill("Save PNG", enabled = resultBmp != null && !isBusy, onClick = {
                            val bmp = resultBmp ?: return@GlassPill
                            scope.launch { onBusyChange(true); try { saveBitmapPng(bmp, "Croply_Framed") } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) } }
                        })
                    }
                }
            }

            "meme_maker" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Meme & Caption Bar Maker", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    OutlinedTextField(value = memeTop, onValueChange = { memeTop = it.take(80) }, label = { Text("Top caption") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = memeBottom, onValueChange = { memeBottom = it.take(80) }, label = { Text("Bottom caption") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ScrollablePillRow {
                        GlassPill("Pick Photo", accented = sourceBitmap == null, onClick = onPickSingleImage)
                        GlassChip("White Bar Mode", memeBarMode, { memeBarMode = true })
                        GlassChip("Classic Overlay", !memeBarMode, { memeBarMode = false })
                        GlassPill("Render", accented = true, enabled = sourceBitmap != null && !isBusy, onClick = {
                            val src = sourceBitmap ?: return@GlassPill
                            scope.launch {
                                onBusyChange(true)
                                try { resultBmp = CreativeStudioProcessors.applyMemeCaption(src, memeTop, memeBottom, memeBarMode) }
                                finally { onBusyChange(false) }
                            }
                        })
                        GlassPill("Save PNG", enabled = resultBmp != null && !isBusy, onClick = {
                            val bmp = resultBmp ?: return@GlassPill
                            scope.launch { onBusyChange(true); try { saveBitmapPng(bmp, "Croply_Caption") } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) } }
                        })
                    }
                }
            }

            "barcode_qr" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Offline Barcode Generator (Code-39)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    OutlinedTextField(value = barcodeText, onValueChange = { barcodeText = it.take(28) }, label = { Text("Code text (A–Z, 0–9, - . / + %)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    GlassPill("Save Barcode PNG", accented = true, enabled = resultBmp != null && !isBusy, onClick = {
                        val bmp = resultBmp ?: return@GlassPill
                        scope.launch { onBusyChange(true); try { saveBitmapPng(bmp, "Croply_Barcode") } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) } }
                    })
                }
            }

            "blank_paper" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Printable Blank A4 Paper Generator", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    Text("Exports an exact ISO A4 (210 × 297 mm) PDF ready to print at 100% scale.", fontSize = 11.sp, color = palette.secondaryInk)
                    Spacer(Modifier.height(8.dp))
                    ScrollablePillRow {
                        BlankPaperType.entries.forEach { t ->
                            GlassChip(t.label, paperType == t, { paperType = t })
                        }
                    }
                    Text("Line / Grid spacing: ${paperSpacingMm.toInt()} mm", fontSize = 11.sp, color = palette.primaryInk)
                    Slider(value = paperSpacingMm, onValueChange = { paperSpacingMm = it }, valueRange = 4f..16f)
                    GlassPill("Export A4 PDF", accented = true, enabled = !isBusy, onClick = {
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val bytes = PrintAndUtilityProcessors.generateBlankPaperA4Pdf(paperType, paperSpacingMm)
                                val res = outputProvider.writeBytes("Croply_${paperType.name}_${paperSpacingMm.toInt()}mm.pdf", "application/pdf", bytes)
                                onToast(if (res is SaveResult.Success) "Saved ${res.finalFileName}" else "Export failed")
                            } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) }
                        }
                    })
                }
            }

            "page_stamper" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Page Numbering & Header / Footer Stamper", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    OutlinedTextField(value = headerText, onValueChange = { headerText = it.take(60) }, label = { Text("Header text") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = footerText, onValueChange = { footerText = it.take(60) }, label = { Text("Footer text") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pageNumText, onValueChange = { pageNumText = it.take(24) }, label = { Text("Page label (e.g. Page 1 of 4)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ScrollablePillRow {
                        GlassPill("Pick Page", accented = sourceBitmap == null, onClick = onPickSingleImage)
                        GlassPill("Stamp Preview", accented = true, enabled = sourceBitmap != null && !isBusy, onClick = {
                            val src = sourceBitmap ?: return@GlassPill
                            scope.launch {
                                onBusyChange(true)
                                try { resultBmp = PrintAndUtilityProcessors.stampHeaderFooter(src, headerText, footerText, pageNumText) }
                                finally { onBusyChange(false) }
                            }
                        })
                        GlassPill("Save PNG", enabled = resultBmp != null && !isBusy, onClick = {
                            val bmp = resultBmp ?: return@GlassPill
                            scope.launch { onBusyChange(true); try { saveBitmapPng(bmp, "Croply_Stamped") } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) } }
                        })
                    }
                }
            }

            "dpi_calc" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Print-Size & DPI Calculator", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    Spacer(Modifier.height(6.dp))
                    GlassPill("Pick Image to Measure", accented = sourceBitmap == null, onClick = onPickSingleImage)
                    Spacer(Modifier.height(8.dp))
                    val bmp = sourceBitmap
                    if (bmp != null) {
                        val m = PrintAndUtilityProcessors.calculatePrintMetrics(bmp.width, bmp.height)
                        Text("Pixels: ${bmp.width} × ${bmp.height} (${String.format("%.1f", m.megapixels)} MP)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                        Text("At 300 DPI (Sharp Glossy): ${String.format("%.1f", m.widthCmAt300)} × ${String.format("%.1f", m.heightCmAt300)} cm", fontSize = 12.sp, color = palette.primaryInk)
                        Text("At 150 DPI (Standard Print): ${String.format("%.1f", m.widthCmAt150)} × ${String.format("%.1f", m.heightCmAt150)} cm", fontSize = 12.sp, color = palette.primaryInk)
                        Spacer(Modifier.height(4.dp))
                        Text(m.recommendation, fontSize = 12.sp, color = palette.accentSky)
                    }
                }
            }

            "before_after" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Before / After Comparison Exporter", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    ScrollablePillRow {
                        GlassPill("Pick 2 Photos (${multiBmps.size})", accented = true, onClick = {
                            multiPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        })
                        GlassChip("Side-by-Side", !splitOverlay, { splitOverlay = false })
                        GlassChip("Split Line", splitOverlay, { splitOverlay = true })
                    }
                    ScrollablePillRow {
                        GlassPill("Render Comparison", accented = true, enabled = multiBmps.size >= 2 && !isBusy, onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try { resultBmp = PrintAndUtilityProcessors.renderBeforeAfter(multiBmps[0], multiBmps[1], splitOverlay) }
                                finally { onBusyChange(false) }
                            }
                        })
                        GlassPill("Save PNG", enabled = resultBmp != null && !isBusy, onClick = {
                            val bmp = resultBmp ?: return@GlassPill
                            scope.launch { onBusyChange(true); try { saveBitmapPng(bmp, "Croply_Compare") } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) } }
                        })
                    }
                }
            }

            "contact_sheet" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Contact Sheet / Index PDF", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    Text("Pick multiple photos to build a labeled A4 thumbnail index PDF.", fontSize = 11.sp, color = palette.secondaryInk)
                    Spacer(Modifier.height(6.dp))
                    ScrollablePillRow {
                        GlassPill("Pick Photos (${multiBmps.size})", accented = true, onClick = {
                            multiPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        })
                        GlassPill("Export Index PDF", enabled = multiBmps.isNotEmpty() && !isBusy, onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val pairs = multiBmps.mapIndexed { i, b ->
                                        val nm = multiUris.getOrNull(i)?.let { resolveName(context, it) } ?: "Image_${i + 1}"
                                        nm to b
                                    }
                                    val pdf = PrintAndUtilityProcessors.generateContactSheetPdf(pairs, cols = 3)
                                    val res = outputProvider.writeBytes("Croply_ContactSheet_${System.currentTimeMillis()}.pdf", "application/pdf", pdf)
                                    onToast(if (res is SaveResult.Success) "Saved ${res.finalFileName}" else "Export failed")
                                } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) }
                            }
                        })
                    }
                }
            }

            "batch_zip" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Batch ZIP Exporter", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    Text("Bundle multiple selected photos into one clean metadata-stripped ZIP archive.", fontSize = 11.sp, color = palette.secondaryInk)
                    Spacer(Modifier.height(8.dp))
                    ScrollablePillRow {
                        GlassPill("Pick Photos (${multiBmps.size})", accented = true, onClick = {
                            multiPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        })
                        GlassPill("Export ZIP", enabled = multiBmps.isNotEmpty() && !isBusy, onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val entries = multiBmps.mapIndexed { i, b ->
                                        val nm = (multiUris.getOrNull(i)?.let { resolveName(context, it) } ?: "photo_${i + 1}").substringBeforeLast('.') + ".jpg"
                                        val bytes = ImageIO.encodeClean(b, OutputFormat.JPEG, quality = 90, cacheDir = context.applicationContext.cacheDir)
                                        nm to bytes
                                    }
                                    val zipBytes = PrintAndUtilityProcessors.createZip(entries)
                                    val res = outputProvider.writeBytes("Croply_Batch_${System.currentTimeMillis()}.zip", "application/zip", zipBytes)
                                    onToast(if (res is SaveResult.Success) "Saved ${res.finalFileName} (${entries.size} files)" else "ZIP export failed")
                                } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) }
                            }
                        })
                    }
                }
            }

            "target_compress" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Target File-Size Compress (Fit under KB)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    ScrollablePillRow {
                        GlassPill("Pick Photo", accented = sourceBitmap == null, onClick = onPickSingleImage)
                        listOf(100, 200, 500, 1024, 2048).forEach { kb ->
                            GlassChip(if (kb >= 1024) "${kb / 1024} MB" else "$kb KB", targetKb.toInt() == kb, { targetKb = kb.toFloat() })
                        }
                    }
                    Text("Max limit: ${targetKb.toInt()} KB", fontSize = 11.sp, color = palette.primaryInk)
                    Slider(value = targetKb, onValueChange = { targetKb = it }, valueRange = 40f..4096f)
                    GlassPill("Compress & Save JPEG", accented = true, enabled = sourceBitmap != null && !isBusy, onClick = {
                        val src = sourceBitmap ?: return@GlassPill
                        scope.launch {
                            onBusyChange(true)
                            try {
                                val r = TargetSizeCompressor.compressToTargetBytes(src, targetKb.toLong() * 1024L, useWebp = false)
                                val res = outputProvider.writeBytes("Croply_Under${targetKb.toInt()}KB_${System.currentTimeMillis()}.jpg", "image/jpeg", r.bytes)
                                val kbOut = r.bytes.size / 1024
                                onToast(if (res is SaveResult.Success) "Saved ${kbOut} KB (Q${r.finalQuality}, ${r.finalWidth}×${r.finalHeight})" else "Save failed")
                            } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) }
                        }
                    })
                }
            }

            "saved_recipes" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("One-Tap Saved Recipes", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    OutlinedTextField(value = newRecipeName, onValueChange = { newRecipeName = it.take(32) }, label = { Text("New recipe name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    GlassPill("Save Current Recipe", accented = true, enabled = newRecipeName.isNotBlank(), onClick = {
                        val r = SavedRecipePreset("r_${System.currentTimeMillis()}", newRecipeName.trim(), "MAGIC_COLOR", 300, "", true)
                        recipes.add(r)
                        RecipeStore.saveAll(context, recipes.toList())
                        newRecipeName = ""
                        onToast("Saved recipe '${r.name}'")
                    })
                    Spacer(Modifier.height(8.dp))
                    recipes.forEach { r ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(r.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                Text("${r.photocopyMode} • ${if (r.targetSizeKb > 0) "${r.targetSizeKb}KB" else "Full"}${if (r.autoTrimBorders) " • Auto-Trim" else ""}", fontSize = 11.sp, color = palette.secondaryInk)
                            }
                            GlassPill("Run", onClick = {
                                val src = sourceBitmap
                                if (src == null) { onPickSingleImage(); return@GlassPill }
                                scope.launch {
                                    onBusyChange(true)
                                    try {
                                        var work = if (r.autoTrimBorders) CreativeStudioProcessors.autoTrimSolidBorders(src) else src
                                        if (r.photocopyMode != "ORIGINAL") {
                                            val mode = PhotocopyMode.entries.firstOrNull { it.name == r.photocopyMode } ?: PhotocopyMode.MAGIC_COLOR
                                            work = PhotocopierScannerProcessor.scanAndEnhance(work, emptyList(), mode)
                                        }
                                        val outBytes = if (r.targetSizeKb > 0) {
                                            TargetSizeCompressor.compressToTargetBytes(work, r.targetSizeKb * 1024L).bytes
                                        } else {
                                            ImageIO.encodeClean(work, OutputFormat.JPEG, 92, cacheDir = context.applicationContext.cacheDir)
                                        }
                                        val res = outputProvider.writeBytes("Croply_Recipe_${System.currentTimeMillis()}.jpg", "image/jpeg", outBytes)
                                        onToast(if (res is SaveResult.Success) "Applied '${r.name}' (${outBytes.size / 1024} KB)" else "Failed")
                                    } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) }
                                }
                            })
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

private fun resolveName(context: Context, uri: Uri): String {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: "image"
    } catch (_: Throwable) {
        "image"
    }
}
