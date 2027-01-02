package com.glassedit.app.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.mutableStateMapOf
import java.io.ByteArrayOutputStream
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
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
import kotlinx.coroutines.delay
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
    val contactLabels = remember(toolId) { mutableStateMapOf<Int, String>() }
    DisposableEffect(toolId) {
        onDispose {
            multiBmps.clear()
            contactLabels.clear()
        }
    }

    // Loupe state for precise placement tools
    var loupeVisible by remember { mutableStateOf(false) }
    var loupeX by remember { mutableFloatStateOf(0.5f) }
    var loupeY by remember { mutableFloatStateOf(0.5f) }
    var exportBaseName by remember(toolId) { mutableStateOf("") }
    var compareHolding by remember(toolId) { mutableStateOf(false) }
    var dpiCustomW by remember(sourceBitmap) { mutableStateOf(sourceBitmap?.width?.toString() ?: "") }
    var dpiCustomH by remember(sourceBitmap) { mutableStateOf(sourceBitmap?.height?.toString() ?: "") }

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

    LaunchedEffect(toolId, sourceBitmap, photocopyMode, photocopyBias) {
        if (toolId == "photocopier" && sourceBitmap != null) {
            delay(50L)
            try {
                resultBmp = PhotocopierScannerProcessor.scanAndEnhance(
                    source = sourceBitmap,
                    cornersNorm = listOf(PointF(0f, 0f), PointF(1f, 0f), PointF(1f, 1f), PointF(0f, 1f)),
                    mode = photocopyMode,
                    thresholdBias = photocopyBias,
                )
            } catch (e: CancellationException) { throw e }
            catch (_: Throwable) { }
        }
    }

    LaunchedEffect(toolId, paperType, paperSpacingMm) {
        if (toolId == "blank_paper") {
            delay(60L)
            val next = PrintAndUtilityProcessors.renderBlankPaperPreview(paperType, paperSpacingMm)
            resultBmp = next
        }
    }

    LaunchedEffect(toolId, multiBmps.size, splitOverlay) {
        if (toolId == "before_after" && multiBmps.size >= 2) {
            try {
                resultBmp = PrintAndUtilityProcessors.renderBeforeAfter(multiBmps[0], multiBmps[1], splitOverlay)
            } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Compare failed: ${t.message ?: "Error"}") }
        }
    }

    fun resolvedFileName(defaultPrefix: String, ext: String): String {
        val cleaned = exportBaseName.trim().replace("..", "_").replace(Regex("[^A-Za-z0-9._-]"), "_")
        return if (cleaned.isNotEmpty()) "${cleaned}.${ext}" else "${defaultPrefix}_${System.currentTimeMillis()}.${ext}"
    }

    suspend fun saveBitmapPng(bmp: Bitmap, prefix: String) {
        val bytes = ImageIO.encodeClean(bmp, OutputFormat.PNG, quality = 100, cacheDir = context.applicationContext.cacheDir)
        val res = outputProvider.writeBytes(resolvedFileName(prefix, "png"), OutputFormat.PNG.mimeType, bytes)
        onToast(if (res is SaveResult.Success) "Saved ${res.finalFileName} to ${outputProvider.displayPath}" else "Save failed")
    }

    // Pinned preview area at top
    val needsPreview = toolId !in setOf("batch_zip")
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
                                        try { resultBmp = CreativeStudioProcessors.applyCloneStamp(base, cloneOps.toList()) }
                                        catch (e: CancellationException) { throw e }
                                        catch (t: Throwable) { onToast("Clone failed: ${t.message ?: "Error"}") }
                                    }
                                }
                            } else {
                                if (annKind == AnnotationKind.BADGE) {
                                    val n = annList.count { it.kind == AnnotationKind.BADGE } + 1
                                    annList.add(CalloutAnnotation(AnnotationKind.BADGE, nx, ny, nx, ny, annColor, badgeNumber = n))
                                    val base = sourceBitmap ?: return@detectTapGestures
                                    scope.launch { try { resultBmp = CreativeStudioProcessors.renderAnnotations(base, annList.toList()) } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Annotate failed: ${t.message ?: "Error"}") } }
                                } else {
                                    val s = annStart
                                    if (s == null) {
                                        annStart = nx to ny
                                        onToast("Start point set — tap end point")
                                    } else {
                                        annList.add(CalloutAnnotation(annKind, s.first, s.second, nx, ny, annColor))
                                        annStart = null
                                        val base = sourceBitmap ?: return@detectTapGestures
                                        scope.launch { try { resultBmp = CreativeStudioProcessors.renderAnnotations(base, annList.toList()) } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Annotate failed: ${t.message ?: "Error"}") } }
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
            val bmp = if (compareHolding && sourceBitmap != null) sourceBitmap else resultBmp
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = remember(bmp) { bmp.asImageBitmap() },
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
        if (toolId != "blank_paper" && resultBmp != null) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (sourceBitmap != null && resultBmp !== sourceBitmap) {
                    val holdSrc = remember { MutableInteractionSource() }
                    val isHeld by holdSrc.collectIsPressedAsState()
                    LaunchedEffect(isHeld) { compareHolding = isHeld }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (compareHolding) palette.accentSky else palette.surfaceTint)
                            .border(1.dp, palette.edgeHighlight, RoundedCornerShape(50))
                            .clickable(interactionSource = holdSrc, indication = null, onClick = {})
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = if (compareHolding) "Original" else "Hold Compare",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (compareHolding) Color.White else palette.primaryInk,
                        )
                    }
                }
                Text("Zoom ${String.format("%.1f", previewZoom)}×", fontSize = 11.sp, color = palette.secondaryInk)
                Slider(
                    value = previewZoom,
                    onValueChange = {
                        previewZoom = it
                        if (it <= 1.01f) previewPan = Offset.Zero
                    },
                    valueRange = 1f..4f,
                    modifier = Modifier.weight(1f),
                )
                if (previewZoom > 1.05f) {
                    GlassChip("Reset", false, { previewZoom = 1f; previewPan = Offset.Zero })
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    // Scrollable controls tailored to active tool
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = exportBaseName,
                onValueChange = { exportBaseName = it.take(64) },
                label = { Text("Rename export file (optional)") },
                placeholder = { Text("e.g. my_document_v1") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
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
                    if (multiBmps.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Selected Screenshots (${multiBmps.size}):", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = palette.secondaryInk)
                        Spacer(Modifier.height(4.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(multiBmps) { idx, thumb ->
                                if (!thumb.isRecycled) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp, 88.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF141820))
                                            .border(1.dp, palette.edgeHighlight, RoundedCornerShape(8.dp)),
                                    ) {
                                        Image(
                                            bitmap = remember(thumb) { thumb.asImageBitmap() },
                                            contentDescription = "Screenshot ${idx + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        Text(
                                            text = "${idx + 1}",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(3.dp)
                                                .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
                                                .padding(horizontal = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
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
                        ScrollablePillRow {
                            GlassPill("Save Clean Copy (Strip Metadata)", accented = true, enabled = sourceBitmap != null && !isBusy, onClick = {
                                val bmp = sourceBitmap ?: return@GlassPill
                                scope.launch { onBusyChange(true); try { saveBitmapPng(bmp, "Croply_CleanNoExif") } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") } finally { onBusyChange(false) } }
                            })
                            GlassPill("Save EXIF as PDF", accented = false, enabled = !isBusy, onClick = {
                                scope.launch {
                                    onBusyChange(true)
                                    try {
                                        val pdfBytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                            val pdf = PdfDocument()
                                            try {
                                                val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
                                                val c = page.canvas
                                                c.drawColor(AndroidColor.WHITE)
                                                val titleP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.BLACK; textSize = 18f; isFakeBoldText = true }
                                                val rowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.DKGRAY; textSize = 11f }
                                                val warnP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.rgb(210, 38, 38); textSize = 11f; isFakeBoldText = true }
                                                var y = 48f
                                                c.drawText("Croply — EXIF Metadata Report", 36f, y, titleP)
                                                y += 28f
                                                exifFields.take(40).forEach { f ->
                                                    if (y > 810f) return@forEach
                                                    c.drawText("${f.tag}: ${f.value}", 36f, y, if (f.isSensitive) warnP else rowP)
                                                    y += 18f
                                                }
                                                pdf.finishPage(page)
                                                val out = ByteArrayOutputStream()
                                                pdf.writeTo(out)
                                                out.toByteArray()
                                            } finally {
                                                pdf.close()
                                            }
                                        }
                                        val res = outputProvider.writeBytes(resolvedFileName("Croply_EXIF_Report", "pdf"), "application/pdf", pdfBytes)
                                        onToast(if (res is SaveResult.Success) "Saved ${res.finalFileName}" else "EXIF PDF export failed")
                                    } catch (e: CancellationException) { throw e }
                                    catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") }
                                    finally { onBusyChange(false) }
                                }
                            })
                        }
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
                            scope.launch { try { resultBmp = CreativeStudioProcessors.renderAnnotations(base, annList.toList()) } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Annotate failed: ${t.message ?: "Error"}") } }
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
                                val res = outputProvider.writeBytes(resolvedFileName("Croply_${paperType.name}_${paperSpacingMm.toInt()}mm", "pdf"), "application/pdf", bytes)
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
                        Spacer(Modifier.height(10.dp))
                        Text("Custom Pixel Size & Export", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = dpiCustomW,
                                onValueChange = { dpiCustomW = it.filter(Char::isDigit).take(5) },
                                label = { Text("Width px") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = dpiCustomH,
                                onValueChange = { dpiCustomH = it.filter(Char::isDigit).take(5) },
                                label = { Text("Height px") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        val cw = dpiCustomW.toIntOrNull()?.coerceIn(16, 8000)
                        val ch = dpiCustomH.toIntOrNull()?.coerceIn(16, 8000)
                        if (cw != null && ch != null) {
                            val cm = PrintAndUtilityProcessors.calculatePrintMetrics(cw, ch)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Custom Print @ 300 DPI: ${String.format("%.1f", cm.widthCmAt300)} × ${String.format("%.1f", cm.heightCmAt300)} cm",
                                fontSize = 11.sp,
                                color = palette.secondaryInk,
                            )
                            Spacer(Modifier.height(8.dp))
                            val targetRatio = (cw.toFloat() / ch.toFloat()).coerceIn(0.35f, 3.0f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black.copy(alpha = 0.25f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    bitmap = remember(bmp) { bmp.asImageBitmap() },
                                    contentDescription = "Custom pixel size preview",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .aspectRatio(targetRatio)
                                        .clip(RoundedCornerShape(6.dp))
                                        .border(1.5.dp, palette.accentSky, RoundedCornerShape(6.dp)),
                                )
                                Text(
                                    text = "${cw}×${ch} px",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(10.dp)
                                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        GlassPill(
                            text = "Export Custom Size PNG",
                            accented = true,
                            enabled = cw != null && ch != null && !isBusy,
                            onClick = {
                                val tw = cw ?: return@GlassPill
                                val th = ch ?: return@GlassPill
                                scope.launch {
                                    onBusyChange(true)
                                    try {
                                        val resized = Bitmap.createScaledBitmap(bmp, tw, th, true)
                                        try {
                                            resultBmp = resized
                                            saveBitmapPng(resized, "Croply_${tw}x${th}")
                                        } catch (e: CancellationException) { throw e }
                                    } catch (e: CancellationException) { throw e } catch (t: Throwable) {
                                        onToast("Resize failed: ${t.message ?: "Error"}")
                                    } finally {
                                        onBusyChange(false)
                                    }
                                }
                            },
                        )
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
                                try { resultBmp = PrintAndUtilityProcessors.renderBeforeAfter(multiBmps[0], multiBmps[1], splitOverlay) } catch (e: CancellationException) { throw e } catch (t: Throwable) { onToast("Error: ${t.message ?: "Failed"}") }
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
                    if (multiBmps.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                            itemsIndexed(multiBmps) { idx, thumb ->
                                if (!thumb.isRecycled) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Image(
                                            bitmap = remember(thumb) { thumb.asImageBitmap() },
                                            contentDescription = "Photo ${idx + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(64.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .border(1.dp, palette.edgeHighlight, RoundedCornerShape(8.dp)),
                                        )
                                        val defaultNm = multiUris.getOrNull(idx)?.let { resolveName(context, it).substringBeforeLast('.') } ?: "Image_${idx + 1}"
                                        OutlinedTextField(
                                            value = contactLabels[idx] ?: defaultNm,
                                            onValueChange = { contactLabels[idx] = it.take(28) },
                                            singleLine = true,
                                            modifier = Modifier.width(86.dp).padding(top = 3.dp),
                                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 10.sp, color = palette.primaryInk),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    ScrollablePillRow {
                        GlassPill("Pick Photos (${multiBmps.size})", accented = true, onClick = {
                            multiPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        })
                        GlassPill("Export Index PDF", enabled = multiBmps.isNotEmpty() && !isBusy, onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val pairs = multiBmps.mapIndexed { i, b ->
                                        val nm = (contactLabels[i]?.trim().takeIf { !it.isNullOrEmpty() }) ?: multiUris.getOrNull(i)?.let { resolveName(context, it) } ?: "Image_${i + 1}"
                                        nm to b
                                    }
                                    val pdf = PrintAndUtilityProcessors.generateContactSheetPdf(pairs, cols = 3)
                                    val res = outputProvider.writeBytes(resolvedFileName("Croply_ContactSheet", "pdf"), "application/pdf", pdf)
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
