package com.glassedit.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.geometry.Offset
import com.glassedit.app.data.imageio.ImageIO
import com.glassedit.app.data.imageio.OutputFormat
import com.glassedit.app.data.repository.AndroidOutputPathProvider
import com.glassedit.app.processing.ai.BackgroundRemovalEngine
import com.glassedit.app.processing.ai.BrushStroke
import com.glassedit.app.processing.ai.OcrBlockResult
import com.glassedit.app.processing.ai.OcrEngine
import com.glassedit.app.processing.ai.TextPrivacyProcessor
import com.glassedit.app.processing.edit.AdjustmentsProcessor
import com.glassedit.app.processing.optimize.ImageOptimizer
import com.glassedit.app.processing.transform.TransformProcessor
import com.glassedit.app.processing.utility.CollageCellTransform
import com.glassedit.app.processing.utility.CollageOrientation
import com.glassedit.app.processing.utility.CollageShape
import com.glassedit.app.processing.utility.CollageRenderer
import com.glassedit.app.processing.utility.CollageTemplates
import com.glassedit.app.processing.utility.CutAndMerge
import com.glassedit.app.processing.utility.CutDirection
import com.glassedit.app.processing.utility.CutMode
import com.glassedit.app.processing.utility.LayerObject
import com.glassedit.app.processing.utility.ExtractedStamp
import com.glassedit.app.processing.utility.LayersRenderer
import com.glassedit.app.processing.utility.StampShape
import com.glassedit.app.processing.utility.PaletteExtractor
import com.glassedit.app.processing.utility.ShadowRemovalProcessor
import com.glassedit.app.processing.utility.SignatureRenderer
import com.glassedit.app.processing.utility.SignatureStroke
import com.glassedit.app.processing.utility.A4IdPrintRenderer
import com.glassedit.app.processing.utility.BookModeProcessor
import com.glassedit.app.processing.utility.PrintSheetRenderer
import com.glassedit.app.processing.utility.FreehandDrawStroke
import com.glassedit.app.processing.utility.IdCardPlacement
import com.glassedit.app.processing.utility.RetouchProcessor
import com.glassedit.app.processing.utility.TableAndDrawRenderer
import com.glassedit.app.processing.utility.TargetSizeCompressor
import com.glassedit.app.processing.utility.CreativeStudioProcessors
import com.glassedit.app.processing.utility.TableSpec
import com.glassedit.app.processing.utility.TextStickerSpec
import com.glassedit.app.processing.utility.PdfExporter
import com.glassedit.app.processing.utility.PdfOverlayItem
import com.glassedit.app.processing.utility.PdfPageRef
import com.glassedit.app.processing.utility.PdfToolkitProcessor
import com.glassedit.app.processing.utility.WatermarkPosition
import com.glassedit.app.processing.utility.WatermarkProcessor
import com.glassedit.app.ui.desk.DeskScreen
import com.glassedit.app.ui.editor.CollageEditorCanvas
import com.glassedit.app.ui.editor.CompareImageView
import com.glassedit.app.ui.editor.CropZoomCanvas
import com.glassedit.app.ui.editor.CutMergePreviewCanvas
import com.glassedit.app.ui.editor.A4IdPrintCanvas
import com.glassedit.app.ui.editor.PDF_SUITE_TOOL_IDS
import com.glassedit.app.processing.utility.HandwritingFontStyle
import com.glassedit.app.processing.utility.OcrHandwritingPdfExporter
import com.glassedit.app.processing.utility.PasteIntoPdfMode
import com.glassedit.app.ui.editor.AudioToolkitScreen
import com.glassedit.app.ui.editor.CrossFeatureToolkitScreen
import com.glassedit.app.ui.editor.PdfSuiteWorkspace
import com.glassedit.app.ui.editor.VideoToolkitScreen
import com.glassedit.app.ui.editor.PdfToolkitWorkspace
import com.glassedit.app.ui.editor.PrintSheetPreviewCanvas
import com.glassedit.app.ui.editor.STUDIO_TOOL_IDS
import com.glassedit.app.ui.editor.StudioSuiteWorkspace
import com.glassedit.app.processing.utility.PrintCellTransform
import com.glassedit.app.processing.utility.FontStyleDetector
import com.glassedit.app.processing.utility.SensitiveRedactor
import com.glassedit.app.ui.editor.DrawImageCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.draw.rotate
import com.glassedit.app.ui.editor.ZoomableBrushCanvas
import com.glassedit.app.ui.editor.ZoomableCompareImageView
import com.glassedit.app.ui.editor.DistortFreeCropCanvas
import com.glassedit.app.ui.editor.FiveWayZoomPanel
import com.glassedit.app.ui.editor.SignatureCanvas
import com.glassedit.app.ui.editor.StampLassoCanvas
import com.glassedit.app.ui.editor.ZoomSliderBar
import com.glassedit.app.ui.glass.GlassCard
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.glass.GlassPill
import com.glassedit.app.ui.glass.GlassToast
import com.glassedit.app.ui.settings.SettingsScreen
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.app.ui.tool.ToolScaffold
import com.glassedit.domain.model.AdjustmentParams
import com.glassedit.domain.model.FilterPreset
import com.glassedit.domain.model.GlassThemeMode
import com.glassedit.domain.model.PaletteColor
import com.glassedit.domain.model.ToolCatalog
import com.glassedit.domain.model.ToolDescriptor
import com.glassedit.domain.usecase.BatchRenameConfig
import com.glassedit.domain.usecase.BatchRenamePlanner
import com.glassedit.domain.usecase.CaseMode
import com.glassedit.domain.usecase.ConflictPolicy
import com.glassedit.domain.usecase.FilterLibrary
import com.glassedit.domain.usecase.RenamePatternMode
import com.glassedit.domain.usecase.SaveResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.pow
import kotlin.math.roundToInt

private sealed interface AppRoute {
    data object Desk : AppRoute
    data object Settings : AppRoute
    data class Tool(val descriptor: ToolDescriptor, val preloadedBgColor: Int? = null) : AppRoute
}

private data class AdjustSnapshot(
    val exposure: Float,
    val contrast: Float,
    val highlights: Float,
    val shadows: Float,
    val saturation: Float,
    val vibrance: Float,
    val temperature: Float,
    val tint: Float,
    val sharpness: Float,
    val clarity: Float,
    val vignette: Float,
    val filter: FilterPreset,
)

private data class CropSnapshot(
    val rotationBase: Float,
    val rotationFine: Float,
    val zoom: Float,
    val panX: Float,
    val panY: Float,
    val fitMode: Boolean,
    val passportMode: Boolean,
    val cropSubMode: String,
    val distTl: Pair<Float, Float>,
    val distTr: Pair<Float, Float>,
    val distBr: Pair<Float, Float>,
    val distBl: Pair<Float, Float>,
    val freeLeft: Float,
    val freeTop: Float,
    val freeRight: Float,
    val freeBottom: Float,
)

@OptIn(FlowPreview::class)
@Composable
fun GlassEditAppRoot(
    themeMode: GlassThemeMode,
    onThemeChange: (GlassThemeMode) -> Unit,
    initialToolId: String? = null,
    sharedImageUris: List<Uri> = emptyList(),
    sharedPdfUri: Uri? = null,
    onConsumeLaunchIntent: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val outputProvider = remember(context) { AndroidOutputPathProvider(context.applicationContext) }

    var route by remember { mutableStateOf<AppRoute>(AppRoute.Desk) }
    val recentToolIds = remember { mutableStateListOf("compress", "adjust", "crop_rotate", "collage", "ocr") }

    // Double-back-to-exit state on Desk Home Screen
    var lastBackPressMs by remember { mutableLongStateOf(0L) }
    var activeToolkitTab by rememberSaveable { mutableIntStateOf(-1) }
    var homeToast by remember { mutableStateOf<String?>(null) }

    var activeSharedPdfUri by remember { mutableStateOf<Uri?>(null) }
    var pendingAudioHandoffUri by remember { mutableStateOf<Uri?>(null) }

    // Handle Home Screen shortcuts, Open-With PDFs & Share-to-Croply intents
    LaunchedEffect(initialToolId, sharedImageUris, sharedPdfUri) {
        if (sharedPdfUri != null) {
            val found = (ToolCatalog.all + ToolCatalog.pdfTools + ToolCatalog.crossTools + ToolCatalog.audioTools + ToolCatalog.videoTools).firstOrNull { it.id == "pdf_viewer" }
            if (found != null) {
                activeSharedPdfUri = sharedPdfUri
                route = AppRoute.Tool(found)
            }
            onConsumeLaunchIntent()
        } else if (!initialToolId.isNullOrBlank()) {
            val found = (ToolCatalog.all + ToolCatalog.pdfTools + ToolCatalog.crossTools + ToolCatalog.audioTools + ToolCatalog.videoTools).firstOrNull { it.id == initialToolId }
            if (found != null) {
                route = AppRoute.Tool(found)
            }
            onConsumeLaunchIntent()
        } else if (sharedImageUris.isNotEmpty()) {
            val targetId = if (sharedImageUris.size > 1) "print_sheet" else "a4_id_print"
            val found = ToolCatalog.all.firstOrNull { it.id == targetId }
            if (found != null) {
                route = AppRoute.Tool(found)
                homeToast = if (sharedImageUris.size > 1) {
                    "Shared ${sharedImageUris.size} images — opened Print Sheet"
                } else {
                    "Image received — choose a tool or place on A4"
                }
            }
            onConsumeLaunchIntent()
        }
    }

    // Stable top-level callbacks so ActivityResultLaunchers are registered ONCE for the
    // entire app lifecycle (fixes crashes when opening/switching tools rapidly).
    var activePickerToolId by remember { mutableStateOf<String?>(null) }
    var onSingleUriPicked by remember { mutableStateOf<(String?, Uri) -> Unit>({ _, _ -> }) }
    var onCollageUrisPicked by remember { mutableStateOf<(String?, List<Uri>) -> Unit>({ _, _ -> }) }
    var onBatchUrisPicked by remember { mutableStateOf<(String?, List<Uri>) -> Unit>({ _, _ -> }) }
    var onLayerUriPicked by remember { mutableStateOf<(String?, Uri) -> Unit>({ _, _ -> }) }

    val singlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val owner = activePickerToolId
        val active = (route as? AppRoute.Tool)?.descriptor?.id
        if (uri != null && (owner == null || owner == active)) onSingleUriPicked(owner, uri)
    }

    val collagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5),
    ) { uris ->
        val owner = activePickerToolId
        val active = (route as? AppRoute.Tool)?.descriptor?.id
        if (uris.isNotEmpty() && (owner == null || owner == active)) onCollageUrisPicked(owner, uris)
    }

    val batchPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20),
    ) { uris ->
        val owner = activePickerToolId
        val active = (route as? AppRoute.Tool)?.descriptor?.id
        if (uris.isNotEmpty() && (owner == null || owner == active)) onBatchUrisPicked(owner, uris)
    }

    val layerPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val owner = activePickerToolId
        val active = (route as? AppRoute.Tool)?.descriptor?.id
        if (uri != null && (owner == null || owner == active)) onLayerUriPicked(owner, uri)
    }

    val rootPalette = LocalGlassPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(rootPalette.background),
    ) {
    AnimatedContent(
        targetState = route,
        transitionSpec = {
            val goingForward = targetState !is AppRoute.Desk
            if (goingForward) {
                slideInHorizontally(tween(220)) { it } togetherWith
                    slideOutHorizontally(tween(220)) { -it / 3 }
            } else {
                slideInHorizontally(tween(220)) { -it / 3 } togetherWith
                    slideOutHorizontally(tween(220)) { it }
            }
        },
        label = "route_transition",
    ) { current ->
        when (current) {
            AppRoute.Desk -> {
                BackHandler(enabled = true) {
                    if (activeToolkitTab != -1) {
                        activeToolkitTab = -1
                    } else {
                        val now = System.currentTimeMillis()
                        if (now - lastBackPressMs < 2000L) {
                            (context as? Activity)?.finish()
                        } else {
                            lastBackPressMs = now
                            homeToast = "Swipe back again to exit"
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    DeskScreen(
                        recentFiles = emptyList(),
                        recentToolIds = recentToolIds,
                        activeToolkitTab = activeToolkitTab,
                        onToolkitTabChange = { activeToolkitTab = it },
                        onOpenTool = { tool ->
                            recentToolIds.remove(tool.id)
                            recentToolIds.add(0, tool.id)
                            activeToolkitTab = when {
                                tool.id.startsWith("pdf_") -> 1
                                tool.id.startsWith("cross_") -> 2
                                tool.id.startsWith("audio_") -> 3
                                tool.id.startsWith("video_") -> 4
                                else -> 0
                            }
                            route = AppRoute.Tool(tool)
                        },
                        onOpenRecentFile = { _ -> },
                        onOpenSettings = { route = AppRoute.Settings },
                    )
                    GlassToast(
                        message = homeToast,
                        onDismissed = { homeToast = null },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
                    )
                }
            }

            AppRoute.Settings -> {
                BackHandler(enabled = true) { route = AppRoute.Desk }
                SettingsScreen(
                    currentTheme = themeMode,
                    outputProvider = outputProvider,
                    onSelectTheme = onThemeChange,
                    onBack = { route = AppRoute.Desk },
                )
            }

            is AppRoute.Tool -> {
                // Swipe/press back inside ANY tool returns cleanly to Desk Home Screen
                BackHandler(enabled = true) { route = AppRoute.Desk }

                val tool = current.descriptor
                val palette = LocalGlassPalette.current
                var toast by remember(tool.id) { mutableStateOf<String?>(null) }
                var selectedUri by remember(tool.id) { mutableStateOf<Uri?>(null) }
                var previewBitmap by remember(tool.id) { mutableStateOf<Bitmap?>(null) }
                var workingBitmap by remember(tool.id) { mutableStateOf<Bitmap?>(null) }
                var isBusy by remember(tool.id) { mutableStateOf(false) }

                // Per-tool bitmap undo stack (capped at 10 steps for memory safety)
                val bitmapUndoStack = remember(tool.id) { mutableStateListOf<Bitmap>() }
                fun pushBitmapUndo(bmp: Bitmap?) {
                    if (bmp == null) return
                    if (bitmapUndoStack.size >= 10) {
                        val dropped = bitmapUndoStack.removeAt(0)
                        if (dropped !== previewBitmap && dropped !== workingBitmap && !bitmapUndoStack.contains(dropped) && !dropped.isRecycled) {
                            dropped.recycle()
                        }
                    }
                    bitmapUndoStack.add(bmp)
                }

                // Multi-image batch selection (Compress, Convert, Batch Rename)
                val batchUris = remember(tool.id) { mutableStateListOf<Pair<Uri, String>>() }
                var batchProgress by remember(tool.id) { mutableFloatStateOf(0f) }
                var batchStatus by remember(tool.id) { mutableStateOf("") }

                // Compress / Convert (+ live estimated output size)
                var quality by remember(tool.id) { mutableFloatStateOf(82f) }
                var selectedFormat by remember(tool.id) { mutableStateOf(OutputFormat.JPEG) }
                var exportAsPdf by remember(tool.id) { mutableStateOf(false) }
                var sourceSizeBytes by remember(tool.id) { mutableLongStateOf(0L) }
                var estimatedSizeBytes by remember(tool.id) { mutableLongStateOf(0L) }

                // Adjust & Filters (+ parameter undo stack)
                var exposure by remember(tool.id) { mutableFloatStateOf(0f) }
                var contrast by remember(tool.id) { mutableFloatStateOf(0f) }
                var highlights by remember(tool.id) { mutableFloatStateOf(0f) }
                var shadows by remember(tool.id) { mutableFloatStateOf(0f) }
                var saturation by remember(tool.id) { mutableFloatStateOf(0f) }
                var vibrance by remember(tool.id) { mutableFloatStateOf(0f) }
                var temperature by remember(tool.id) { mutableFloatStateOf(0f) }
                var tint by remember(tool.id) { mutableFloatStateOf(0f) }
                var sharpness by remember(tool.id) { mutableFloatStateOf(0f) }
                var clarity by remember(tool.id) { mutableFloatStateOf(0f) }
                var vignette by remember(tool.id) { mutableFloatStateOf(0f) }
                var selectedFilter by remember(tool.id) { mutableStateOf(FilterLibrary.presets.first()) }
                val adjustUndoStack = remember(tool.id) { mutableStateListOf<AdjustSnapshot>() }
                fun pushAdjustUndo() {
                    val snap = AdjustSnapshot(
                        exposure, contrast, highlights, shadows,
                        saturation, vibrance, temperature, tint,
                        sharpness, clarity, vignette, selectedFilter,
                    )
                    if (adjustUndoStack.lastOrNull() != snap) {
                        if (adjustUndoStack.size >= 20) adjustUndoStack.removeAt(0)
                        adjustUndoStack.add(snap)
                    }
                }

                // Crop & Rotate (+ zoom, pan, Fit-to-Ratio, Passport Size, undo stack)
                var rotationBase by remember(tool.id) { mutableFloatStateOf(0f) }
                var rotationFine by remember(tool.id) { mutableFloatStateOf(0f) }
                var cropZoom by remember(tool.id) { mutableFloatStateOf(1f) }
                var cropPanX by remember(tool.id) { mutableFloatStateOf(0f) }
                var cropPanY by remember(tool.id) { mutableFloatStateOf(0f) }
                var fitToRatioMode by remember(tool.id) { mutableStateOf(false) }
                var passportMode by remember(tool.id) { mutableStateOf(false) }
                var cropSubMode by remember(tool.id) { mutableStateOf("standard") }
                var distTl by remember(tool.id) { mutableStateOf(0.08f to 0.08f) }
                var distTr by remember(tool.id) { mutableStateOf(0.92f to 0.08f) }
                var distBr by remember(tool.id) { mutableStateOf(0.92f to 0.92f) }
                var distBl by remember(tool.id) { mutableStateOf(0.08f to 0.92f) }
                var freeLeft by remember(tool.id) { mutableFloatStateOf(0.05f) }
                var freeTop by remember(tool.id) { mutableFloatStateOf(0.05f) }
                var freeRight by remember(tool.id) { mutableFloatStateOf(0.95f) }
                var freeBottom by remember(tool.id) { mutableFloatStateOf(0.95f) }
                var selectedRatio by remember(tool.id) { mutableStateOf(ToolCatalog.aspectRatios.first()) }
                var selectedPassport by remember(tool.id) { mutableStateOf(ToolCatalog.passportPresets.first()) }
                var rotatedCropSource by remember(tool.id) { mutableStateOf<Bitmap?>(null) }
                val cropUndoStack = remember(tool.id) { mutableStateListOf<CropSnapshot>() }
                fun pushCropUndo() {
                    val snap = CropSnapshot(
                        rotationBase = rotationBase,
                        rotationFine = rotationFine,
                        zoom = cropZoom,
                        panX = cropPanX,
                        panY = cropPanY,
                        fitMode = fitToRatioMode,
                        passportMode = passportMode,
                        cropSubMode = cropSubMode,
                        distTl = distTl,
                        distTr = distTr,
                        distBr = distBr,
                        distBl = distBl,
                        freeLeft = freeLeft,
                        freeTop = freeTop,
                        freeRight = freeRight,
                        freeBottom = freeBottom,
                    )
                    if (cropUndoStack.lastOrNull() != snap) {
                        if (cropUndoStack.size >= 20) cropUndoStack.removeAt(0)
                        cropUndoStack.add(snap)
                    }
                }

                // Cut & Merge (+ 3-way MULTI_CUT)
                var cutDirection by remember(tool.id) { mutableStateOf(CutDirection.HORIZONTAL) }
                var cutMode by remember(tool.id) { mutableStateOf(CutMode.REMOVE_MIDDLE) }
                var cutStart by remember(tool.id) { mutableFloatStateOf(0.32f) }
                var cutEnd by remember(tool.id) { mutableFloatStateOf(0.62f) }
                var trimStart by remember(tool.id) { mutableFloatStateOf(0.10f) }
                var trimEnd by remember(tool.id) { mutableFloatStateOf(0.10f) }
                var isDraggingCut by remember(tool.id) { mutableStateOf(false) }
                var activeCutFocus by remember(tool.id) { mutableFloatStateOf(0.32f) }
                var cutManualZoom by remember(tool.id) { mutableFloatStateOf(1f) }
                var cutManualPanX by remember(tool.id) { mutableFloatStateOf(0f) }
                var cutManualPanY by remember(tool.id) { mutableFloatStateOf(0f) }
                var showMergedCutPreview by remember(tool.id) { mutableStateOf(false) }

                // Collage (2–5 images, orientation, templates, freehand rotation + zoom + pan)
                var collageCount by remember(tool.id) { mutableIntStateOf(2) }
                var collageOrientation by remember(tool.id) { mutableStateOf(CollageOrientation.HORIZONTAL) }
                val availableTemplates = remember(collageCount, collageOrientation) {
                    CollageTemplates.forCountAndOrientation(collageCount, collageOrientation)
                }
                var selectedTemplate by remember(availableTemplates) { mutableStateOf(availableTemplates.first()) }
                val collageBitmaps = remember(tool.id) { mutableStateListOf<Bitmap>() }
                val collageUris = remember(tool.id) { mutableStateListOf<Uri?>() }
                val collageTransforms = remember(tool.id) { mutableStateListOf<CollageCellTransform>() }
                var collageGap by remember(tool.id) { mutableFloatStateOf(10f) }
                var collageShape by remember(tool.id) { mutableStateOf(CollageShape.RECTANGLE) }
                var selectedCollageCell by remember(tool.id) { mutableIntStateOf(0) }

                // Batch Rename
                var renameMode by remember(tool.id) { mutableStateOf(RenamePatternMode.PREFIX_SEQUENCE) }
                var renamePrefix by remember(tool.id) { mutableStateOf("Croply") }
                var renameSuffix by remember(tool.id) { mutableStateOf("_edited") }
                var renameDate by remember(tool.id) { mutableStateOf("20261226") }
                var renameRegex by remember(tool.id) { mutableStateOf("") }
                var renameReplacement by remember(tool.id) { mutableStateOf("") }
                var renameCase by remember(tool.id) { mutableStateOf(CaseMode.UNCHANGED) }
                var renameConflict by remember(tool.id) { mutableStateOf(ConflictPolicy.AUTO_RENAME) }

                // OCR, Text Eraser, Text Blur, Text Highlight
                var ocrText by remember(tool.id) { mutableStateOf("") }
                var autoDetectText by remember(tool.id) { mutableStateOf(true) }
                var brushRadiusNorm by remember(tool.id) { mutableFloatStateOf(0.035f) }
                val manualStrokes = remember(tool.id) { mutableStateListOf<BrushStroke>() }
                var highlightKeyword by remember(tool.id) { mutableStateOf("") }
                var eraseKeyword by remember(tool.id) { mutableStateOf("") }
                var highlightColorName by remember(tool.id) { mutableStateOf("Lemon") }

                // Text Editor (detect, edit/replace, remove, or add text)
                var editorBlocks by remember(tool.id) { mutableStateOf<List<OcrBlockResult>>(emptyList()) }
                var selectedBlockIdx by remember(tool.id) { mutableIntStateOf(-1) }
                var editorTextInput by remember(tool.id) { mutableStateOf("") }
                var editorFindKeyword by remember(tool.id) { mutableStateOf("") }
                var editorTextSize by remember(tool.id) { mutableFloatStateOf(42f) }
                var editorColorName by remember(tool.id) { mutableStateOf("Black") }
                var editorPosX by remember(tool.id) { mutableFloatStateOf(0.5f) }
                var editorPosY by remember(tool.id) { mutableFloatStateOf(0.5f) }

                // Text Blur keyword
                var blurKeyword by remember(tool.id) { mutableStateOf("") }

                // Text Editor v9 formatting & table creator state
                var editorSubTab by remember(tool.id) { mutableStateOf("text") }
                var editorFontStyle by remember(tool.id) { mutableStateOf("Auto") }
                var editorDetectedFont by remember(tool.id) { mutableStateOf("Sans") }
                var editorAlignment by remember(tool.id) { mutableStateOf("Left") }
                var editorMargin by remember(tool.id) { mutableFloatStateOf(24f) }
                var editorLineSpacing by remember(tool.id) { mutableFloatStateOf(1.2f) }
                var editorPageLayout by remember(tool.id) { mutableStateOf("Original") }
                var tableRows by remember(tool.id) { mutableIntStateOf(3) }
                var tableCols by remember(tool.id) { mutableIntStateOf(3) }
                var tableCellsCsv by remember(tool.id) { mutableStateOf("Item, Qty, Price, Pen, 2, 1.50, Book, 1, 8.00") }
                var tablePosX by remember(tool.id) { mutableFloatStateOf(0.5f) }
                var tablePosY by remember(tool.id) { mutableFloatStateOf(0.5f) }
                var tableWidth by remember(tool.id) { mutableFloatStateOf(0.82f) }
                var tableRowHeight by remember(tool.id) { mutableFloatStateOf(0.085f) }
                var tableTransparent by remember(tool.id) { mutableStateOf(true) }
                val tableColDividers = remember(tool.id) { mutableStateListOf<Float>() }
                var tableBorderWidth by remember(tool.id) { mutableFloatStateOf(2.5f) }
                var tableFontFamily by remember(tool.id) { mutableStateOf("Sans") }
                var tableFontBold by remember(tool.id) { mutableStateOf(false) }
                var tableFontItalic by remember(tool.id) { mutableStateOf(false) }
                var tableFontScale by remember(tool.id) { mutableFloatStateOf(1.0f) }
                var detectedFontSummary by remember(tool.id) { mutableStateOf<String?>(null) }
                val printCellTransforms = remember(tool.id) { mutableStateListOf<PrintCellTransform>() }
                var printActiveSlot by remember(tool.id) { mutableIntStateOf(0) }
                var tableZoomTarget by remember(tool.id) { mutableStateOf("image") }

                // Watermark
                var watermarkText by remember(tool.id) { mutableStateOf("Croply") }
                var watermarkAlpha by remember(tool.id) { mutableFloatStateOf(165f) }
                var watermarkSize by remember(tool.id) { mutableFloatStateOf(0.055f) }
                var watermarkPosition by remember(tool.id) { mutableStateOf(WatermarkPosition.BOTTOM_RIGHT) }
                var watermarkColorName by remember(tool.id) { mutableStateOf("White") }
                var wmZoom by remember(tool.id) { mutableFloatStateOf(1f) }
                var wmPanX by remember(tool.id) { mutableFloatStateOf(0f) }
                var wmPanY by remember(tool.id) { mutableFloatStateOf(0f) }
                var wmBoxSize by remember(tool.id) { mutableStateOf(IntSize.Zero) }
                var wmZoomTarget by remember(tool.id) { mutableStateOf("image") }
                var wmTextScale by remember(tool.id) { mutableFloatStateOf(1f) }
                var wmTextOffsetX by remember(tool.id) { mutableFloatStateOf(0f) }
                var wmTextOffsetY by remember(tool.id) { mutableFloatStateOf(0f) }

                // Freehand Draw tool
                val drawStrokes = remember(tool.id) { mutableStateListOf<FreehandDrawStroke>() }
                var drawColorName by remember(tool.id) { mutableStateOf("Red") }
                var drawWidth by remember(tool.id) { mutableFloatStateOf(0.015f) }
                var drawAlpha by remember(tool.id) { mutableFloatStateOf(1f) }
                var drawSubTab by remember(tool.id) { mutableStateOf("freehand") }
                var drawStickerText by remember(tool.id) { mutableStateOf("") }
                var drawStickerColorName by remember(tool.id) { mutableStateOf("White") }
                var drawSticker by remember(tool.id) { mutableStateOf(TextStickerSpec(text = "")) }

                // Blank A4 ID Card Print tool (Front & Back at top of A4)
                var idFrontUri by remember(tool.id) { mutableStateOf<Uri?>(null) }
                var idFrontBmp by remember(tool.id) { mutableStateOf<Bitmap?>(null) }
                var idBackUri by remember(tool.id) { mutableStateOf<Uri?>(null) }
                var idBackBmp by remember(tool.id) { mutableStateOf<Bitmap?>(null) }
                var idFrontPlacement by remember(tool.id) { mutableStateOf(IdCardPlacement.DEFAULT_FRONT) }
                var idBackPlacement by remember(tool.id) { mutableStateOf(IdCardPlacement.DEFAULT_BACK) }
                var a4Mode by remember(tool.id) { mutableStateOf("zoom") }
                var a4ExportFormat by remember(tool.id) { mutableStateOf("PDF") }
                var a4PickingSide by remember(tool.id) { mutableStateOf("front") }
                var a4Copies by remember(tool.id) { mutableIntStateOf(1) }
                var a4CutBorder by remember(tool.id) { mutableStateOf(false) }

                // Photo Retouch tool
                var retouchSmooth by remember(tool.id) { mutableFloatStateOf(0f) }
                var retouchWhiten by remember(tool.id) { mutableFloatStateOf(0f) }
                var retouchRedEye by remember(tool.id) { mutableStateOf(false) }
                var retouchBoost by remember(tool.id) { mutableFloatStateOf(0f) }
                var retouchBlemish by remember(tool.id) { mutableFloatStateOf(0f) }
                var retouchShadows by remember(tool.id) { mutableFloatStateOf(0f) }
                var retouchGlare by remember(tool.id) { mutableFloatStateOf(0f) }
                var retouchFingers by remember(tool.id) { mutableFloatStateOf(0f) }
                var retouchGreyPaper by remember(tool.id) { mutableFloatStateOf(0f) }

                // Book Mode page flattening
                var bookCurve by remember(tool.id) { mutableFloatStateOf(0.55f) }
                var bookSpine by remember(tool.id) { mutableFloatStateOf(0.45f) }
                var bookEnhance by remember(tool.id) { mutableFloatStateOf(0.25f) }
                var bookKeystone by remember(tool.id) { mutableFloatStateOf(0f) }

                // Print Sheet (2-up / 4-up A4 imposition with binding margin)
                val printSheetUris = remember(tool.id) { mutableStateListOf<Uri>() }
                val printSheetBmps = remember(tool.id) { mutableStateListOf<Bitmap>() }
                val pdfPages = remember(tool.id) { mutableStateListOf<PdfPageRef>() }
                val pdfOverlays = remember(tool.id) { mutableStateMapOf<String, List<PdfOverlayItem>>() }
                DisposableEffect(tool.id) {
                    onDispose {
                        if (tool.id == "pdf_toolkit" && pdfPages.isNotEmpty()) {
                            val tempFiles = pdfPages.map { it.tempFile }.toSet()
                            pdfPages.clear()
                            pdfOverlays.clear()
                            PdfToolkitProcessor.cleanupTempFiles(tempFiles)
                        }
                    }
                }
                var printPagesPerSheet by remember(tool.id) { mutableIntStateOf(2) }
                var printWideLeftMargin by remember(tool.id) { mutableStateOf(true) }
                var printLeftMarginMm by remember(tool.id) { mutableFloatStateOf(22f) }
                var printCutGuides by remember(tool.id) { mutableStateOf(true) }
                var printExportFormat by remember(tool.id) { mutableStateOf("PDF") }

                // Palette & Background Removal
                var extractedPalette by remember(tool.id) { mutableStateOf<List<PaletteColor>>(emptyList()) }
                var bgReplacementColor by remember(tool.id, current.preloadedBgColor) { mutableStateOf<Int?>(current.preloadedBgColor) }
                var bgStatusLabel by remember(tool.id) { mutableStateOf("") }

                // Shadow Removal
                var shadowStrength by remember(tool.id) { mutableFloatStateOf(0.78f) }

                // Layers & Object Editing
                val layerObjects = remember(tool.id) { mutableStateListOf<LayerObject>() }
                val layerUris = remember(tool.id) { mutableMapOf<String, Uri>() }
                var selectedLayerIdx by remember(tool.id) { mutableIntStateOf(-1) }

                // Signature Creator
                val sigStrokes = remember(tool.id) { mutableStateListOf<SignatureStroke>() }
                var sigColorName by remember(tool.id) { mutableStateOf("Black") }
                var sigWidth by remember(tool.id) { mutableFloatStateOf(6f) }
                var sigAlpha by remember(tool.id) { mutableFloatStateOf(1f) }

                // Stamp Editor
                var stampThreshold by remember(tool.id) { mutableFloatStateOf(205f) }
                var stampOverlay by remember(tool.id) { mutableStateOf<LayerObject?>(null) }
                var stampOverlayUri by remember(tool.id) { mutableStateOf<Uri?>(null) }
                var extractedStamp by remember(tool.id) { mutableStateOf<ExtractedStamp?>(null) }
                var stampPasteMode by remember(tool.id) { mutableStateOf(false) }
                var sigPlaceMode by remember(tool.id) { mutableStateOf(false) }
                var sigLayer by remember(tool.id) { mutableStateOf<LayerObject?>(null) }
                var sigLayerUri by remember(tool.id) { mutableStateOf<Uri?>(null) }
                var sigPreviewBmp by remember(tool.id) { mutableStateOf<Bitmap?>(null) }

                // Bind top-level picker callbacks to the active tool safely
                LaunchedEffect(tool.id, collageCount) {
                    activePickerToolId = tool.id
                    onSingleUriPicked = singlePick@{ owner, uri ->
                        if (owner != null && owner != tool.id) return@singlePick
                        selectedUri = uri
                        manualStrokes.clear()
                        bitmapUndoStack.clear()
                        adjustUndoStack.clear()
                        cropUndoStack.clear()
                        showMergedCutPreview = false
                        rotationBase = 0f
                        rotationFine = 0f
                        cropZoom = 1f
                        cropPanX = 0f
                        cropPanY = 0f
                        editorBlocks = emptyList()
                        selectedBlockIdx = -1
                        editorTextInput = ""
                        scope.launch {
                            try {
                                val bmp = ImageIO.decodePreview(context.applicationContext.contentResolver, uri, maxEdge = 1024)
                                val sizeBytes = withContext(Dispatchers.IO) { resolveFileSize(context, uri) }
                                sourceSizeBytes = sizeBytes
                                estimatedSizeBytes = sizeBytes
                                previewBitmap = bmp
                                workingBitmap = bmp
                                rotatedCropSource = bmp
                            } catch (e: Throwable) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                toast = "Could not open image: ${e.message ?: "Unknown error"}"
                            }
                        }
                    }
                    onCollageUrisPicked = collagePick@{ owner, uris ->
                        if (owner != null && owner != tool.id) return@collagePick
                        scope.launch {
                            try {
                                val appResolver = context.applicationContext.contentResolver
                                collageBitmaps.clear()
                                collageUris.clear()
                                collageTransforms.clear()
                                uris.take(collageCount).forEach { u ->
                                    val bmp = ImageIO.decodePreview(appResolver, u, maxEdge = 1024)
                                    collageBitmaps.add(bmp)
                                    collageUris.add(u)
                                    collageTransforms.add(CollageCellTransform())
                                }
                                toast = "Loaded ${collageBitmaps.size}/$collageCount images"
                            } catch (e: Throwable) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                toast = "Could not load images: ${e.message ?: "Unknown error"}"
                            }
                        }
                    }
                    onBatchUrisPicked = batchPick@{ owner, uris ->
                        if (owner != null && owner != tool.id) return@batchPick
                        if (tool.id == "print_sheet") {
                            scope.launch {
                                try {
                                    printSheetUris.clear()
                                    printSheetBmps.clear()
                                    val appRes = context.applicationContext.contentResolver
                                    uris.forEach { u ->
                                        val b = ImageIO.decodePreview(appRes, u, maxEdge = 640)
                                        printSheetUris.add(u)
                                        printSheetBmps.add(b)
                                    }
                                    toast = "Loaded ${printSheetBmps.size} pages — reorder or Save as A4"
                                } catch (e: Throwable) {
                                    if (e is kotlinx.coroutines.CancellationException) throw e
                                    toast = "Could not load pages: ${e.message ?: "Unknown error"}"
                                }
                            }
                        } else {
                            batchUris.clear()
                            uris.forEach { u -> batchUris.add(u to resolveDisplayName(context, u)) }
                            toast = "Selected ${batchUris.size} images"
                        }
                    }
                    onLayerUriPicked = layerPick@{ owner, uri ->
                        if (owner != null && owner != tool.id) return@layerPick
                        scope.launch {
                            try {
                                val bmp = ImageIO.decodePreview(context.applicationContext.contentResolver, uri, maxEdge = 1024)
                                if (tool.id == "signature") {
                                    sigLayer = LayerObject(
                                        id = "sig_${System.currentTimeMillis()}",
                                        name = "Signature",
                                        bitmap = bmp,
                                        scale = 0.48f,
                                    )
                                    sigLayerUri = uri
                                    sigPlaceMode = true
                                    toast = "Imported transparent signature"
                                } else if (tool.id == "a4_id_print") {
                                    if (a4PickingSide == "back") {
                                        idBackUri = uri
                                        idBackBmp = bmp
                                        a4Mode = "back"
                                        toast = "Loaded Back ID — zoom A4 or drag to position"
                                    } else {
                                        idFrontUri = uri
                                        idFrontBmp = bmp
                                        a4Mode = "front"
                                        toast = "Loaded Front ID — zoom A4 or drag to position"
                                    }
                                } else if (tool.id == "stamp_editor") {
                                    stampOverlay = LayerObject(
                                        id = "stamp_${System.currentTimeMillis()}",
                                        name = resolveDisplayName(context, uri).take(14),
                                        bitmap = bmp,
                                        scale = 0.42f,
                                    )
                                    stampOverlayUri = uri
                                    stampPasteMode = true
                                    toast = "Imported stamp — adjust X/Y/Rotate & Save"
                                } else {
                                    val obj = LayerObject(
                                        id = "layer_${System.currentTimeMillis()}",
                                        name = "Layer ${layerObjects.size + 1}",
                                        bitmap = bmp,
                                        scale = 0.55f,
                                    )
                                    layerObjects.add(obj)
                                    layerUris[obj.id] = uri
                                    selectedLayerIdx = layerObjects.lastIndex
                                    toast = "Added ${obj.name}"
                                }
                            } catch (e: Throwable) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                toast = "Could not load layer: ${e.message ?: "Error"}"
                            }
                        }
                    }
                }

                // Instant GPU ColorFilter for Adjust & Filters (0ms lag on sliders & filter chips)
                val liveAdjustColorFilter = remember(exposure, contrast, saturation, temperature, tint, selectedFilter) {
                    buildLiveColorFilter(exposure, contrast, saturation, temperature, tint, selectedFilter)
                }

                // Debounced CPU pass ONLY for spatial/tonal adjustments
                if (tool.id == "adjust" && previewBitmap != null) {
                    LaunchedEffect(previewBitmap) {
                        snapshotFlow {
                            Pair(
                                AdjustmentParams(
                                    exposure = 0f,
                                    contrast = 0f,
                                    highlights = highlights,
                                    shadows = shadows,
                                    saturation = 0f,
                                    vibrance = vibrance,
                                    temperature = 0f,
                                    tint = 0f,
                                    sharpness = sharpness,
                                    clarity = clarity,
                                ),
                                previewBitmap,
                            )
                        }.debounce(32L).collect { (params, src) ->
                            if (src != null) {
                                val hasHeavy = params.highlights != 0f || params.shadows != 0f ||
                                    params.vibrance != 0f || params.sharpness != 0f || params.clarity != 0f
                                workingBitmap = if (hasHeavy) {
                                    runCatching {
                                        AdjustmentsProcessor.apply(
                                            source = src,
                                            params = params,
                                            filterChain = emptyList(),
                                            isPreview = true,
                                        )
                                    }.getOrDefault(src)
                                } else {
                                    src
                                }
                            }
                        }
                    }
                }

                // Live estimated output file size for Compress & Convert
                if ((tool.id == "compress" || tool.id == "convert") && previewBitmap != null) {
                    LaunchedEffect(previewBitmap) {
                        snapshotFlow { Triple(previewBitmap, quality.toInt(), selectedFormat) }
                            .debounce(120L)
                            .collect { (src, q, fmt) ->
                                if (src != null) {
                                    estimatedSizeBytes = withContext(Dispatchers.Default) {
                                        runCatching {
                                            ImageOptimizer.compress(src, q, fmt, cacheDir = context.cacheDir).size.toLong()
                                        }.getOrDefault(0L)
                                    }
                                }
                            }
                    }
                }

                // Keep rotated bitmap updated for interactive CropZoomCanvas
                if (tool.id == "crop_rotate" && previewBitmap != null) {
                    LaunchedEffect(previewBitmap, rotationBase, rotationFine) {
                        val src = previewBitmap ?: return@LaunchedEffect
                        val totalAngle = rotationBase + rotationFine
                        rotatedCropSource = runCatching {
                            if (totalAngle % 360f != 0f) TransformProcessor.rotate(src, totalAngle) else src
                        }.getOrDefault(src)
                    }
                }

                // Live auto-preview for Layers (every X, Y, Rotate, Size, Opacity slider updates immediately)
                if (tool.id == "layers" && (previewBitmap != null || layerObjects.isNotEmpty())) {
                    val layersSnap = layerObjects.toList()
                    LaunchedEffect(previewBitmap, layersSnap) {
                        kotlinx.coroutines.delay(24)
                        val nextBmp = runCatching {
                            LayersRenderer.composite(previewBitmap, layersSnap)
                        }.getOrNull()
                        if (nextBmp != null) workingBitmap = nextBmp
                    }
                }

                // Live auto-preview for Text Editor (text placement/font/formatting & Table Creator)
                if (tool.id == "text_editor" && previewBitmap != null) {
                    LaunchedEffect(
                        previewBitmap, editorSubTab, editorTextInput, editorTextSize, editorColorName,
                        editorPosX, editorPosY, editorFontStyle, editorDetectedFont, editorAlignment,
                        editorMargin, editorLineSpacing, editorPageLayout, selectedBlockIdx,
                        tableRows, tableCols, tableCellsCsv, tablePosX, tablePosY, tableWidth, tableRowHeight, tableTransparent, tableColDividers.toList(), tableBorderWidth, tableFontFamily, tableFontBold, tableFontItalic, tableFontScale,
                    ) {
                        val src = previewBitmap ?: return@LaunchedEffect
                        kotlinx.coroutines.delay(32)
                        if (editorSubTab == "table") {
                            val cells = tableCellsCsv.split(",").map { it.trim() }
                            val nextBmp = runCatching {
                                TableAndDrawRenderer.renderTable(
                                    src,
                                    TableSpec(
                                        rows = tableRows,
                                        cols = tableCols,
                                        cellData = cells,
                                        posXNorm = tablePosX,
                                        posYNorm = tablePosY,
                                        widthNorm = tableWidth,
                                        rowHeightNorm = tableRowHeight,
                                        transparentBg = tableTransparent,
                                        colDividers = tableColDividers.toList(),
                                        borderWidthPx = tableBorderWidth,
                                        fontFamily = tableFontFamily,
                                        fontBold = tableFontBold,
                                        fontItalic = tableFontItalic,
                                        fontScale = tableFontScale,
                                    ),
                                )
                            }.getOrNull()
                            if (nextBmp != null) workingBitmap = nextBmp
                        } else if (editorTextInput.isNotBlank() || editorPageLayout != "Original") {
                            val colorInt = when (editorColorName) {
                                "White" -> AndroidColor.WHITE
                                "Red" -> AndroidColor.rgb(220, 48, 48)
                                "Blue" -> AndroidColor.rgb(25, 118, 210)
                                else -> AndroidColor.BLACK
                            }
                            val resolvedFont = if (editorFontStyle == "Auto") editorDetectedFont else editorFontStyle
                            val targetRect = editorBlocks.getOrNull(selectedBlockIdx)?.boundingBox
                            workingBitmap = runCatching {
                                TextPrivacyProcessor.replaceOrAddFormattedText(
                                    source = src,
                                    eraseRect = targetRect,
                                    newText = editorTextInput,
                                    textColor = colorInt,
                                    textSizePx = editorTextSize,
                                    posXNorm = editorPosX,
                                    posYNorm = editorPosY,
                                    fontStyleName = resolvedFont,
                                    alignment = editorAlignment,
                                    marginPx = editorMargin,
                                    lineSpacing = editorLineSpacing,
                                    pageLayout = editorPageLayout,
                                )
                            }.getOrDefault(src)
                        } else {
                            workingBitmap = src
                        }
                    }
                }

                // Live debounced auto-preview for Photo Retouch
                if (tool.id == "book_mode" && previewBitmap != null) {
                    LaunchedEffect(previewBitmap, bookCurve, bookSpine, bookEnhance, bookKeystone) {
                        val src = previewBitmap ?: return@LaunchedEffect
                        kotlinx.coroutines.delay(45)
                        if (bookCurve == 0f && bookSpine == 0f && bookEnhance == 0f && bookKeystone == 0f) {
                            workingBitmap = src
                        } else {
                            val nextBmp = runCatching {
                                BookModeProcessor.flatten(
                                    source = src,
                                    curveStrength = bookCurve,
                                    spineBrighten = bookSpine,
                                    pageEnhance = bookEnhance,
                                    horizontalKeystone = bookKeystone,
                                )
                            }.getOrNull()
                            if (nextBmp != null) workingBitmap = nextBmp
                        }
                    }
                }

                if (tool.id == "retouch" && previewBitmap != null) {
                    LaunchedEffect(previewBitmap, retouchSmooth, retouchWhiten, retouchRedEye, retouchBoost, retouchBlemish, retouchShadows, retouchGlare, retouchFingers, retouchGreyPaper) {
                        val src = previewBitmap ?: return@LaunchedEffect
                        kotlinx.coroutines.delay(45)
                        if (retouchSmooth == 0f && retouchWhiten == 0f && !retouchRedEye && retouchBoost == 0f && retouchBlemish == 0f && retouchShadows == 0f && retouchGlare == 0f && retouchFingers == 0f && retouchGreyPaper == 0f) {
                            workingBitmap = src
                        } else {
                            val nextBmp = runCatching {
                                RetouchProcessor.apply(
                                    source = src,
                                    smoothSkin = retouchSmooth,
                                    whitenTeeth = retouchWhiten,
                                    reduceRedEye = retouchRedEye,
                                    portraitBoost = retouchBoost,
                                    removeBlemishes = retouchBlemish,
                                    removeShadows = retouchShadows,
                                    removeGlare = retouchGlare,
                                    removeFingers = retouchFingers,
                                    removeGreyPaper = retouchGreyPaper,
                                )
                            }.getOrNull()
                            if (nextBmp != null) workingBitmap = nextBmp
                        }
                    }
                }

                // Live auto-preview for Stamp Paste mode
                if (tool.id == "stamp_editor" && stampPasteMode && previewBitmap != null && stampOverlay != null) {
                    LaunchedEffect(previewBitmap, stampOverlay) {
                        val bg = previewBitmap ?: return@LaunchedEffect
                        val st = stampOverlay ?: return@LaunchedEffect
                        workingBitmap = runCatching { LayersRenderer.composite(bg, listOf(st)) }.getOrDefault(bg)
                    }
                }

                // Live auto-preview for Signature Place mode
                if (tool.id == "signature" && sigPlaceMode && previewBitmap != null && sigLayer != null) {
                    LaunchedEffect(previewBitmap, sigLayer) {
                        val bg = previewBitmap ?: return@LaunchedEffect
                        val sg = sigLayer ?: return@LaunchedEffect
                        sigPreviewBmp = runCatching { LayersRenderer.composite(bg, listOf(sg)) }.getOrDefault(bg)
                    }
                }

                // Watermark uses instant zero-flicker Compose overlay during editing;
                // baked onto the Bitmap on Save.

                LaunchedEffect(tool.id) {
                    if (tool.usesAiModel) {
                        toast = "Ready (offline model loads on demand)"
                    }
                }

                val canUndo = when (tool.id) {
                    "adjust" -> adjustUndoStack.isNotEmpty()
                    "crop_rotate" -> cropUndoStack.isNotEmpty()
                    "text_eraser", "text_blur", "text_highlight" -> manualStrokes.isNotEmpty() || bitmapUndoStack.isNotEmpty()
                    "collage" -> collageTransforms.any { it.scale != 1f || it.offsetXNorm != 0f || it.offsetYNorm != 0f || it.rotationDegrees != 0f }
                    "compress", "convert" -> quality != 82f || selectedFormat != OutputFormat.JPEG
                    "watermark" -> watermarkText != "Croply" || watermarkAlpha != 165f || wmZoom > 1.02f
                    "draw" -> drawStrokes.isNotEmpty() || bitmapUndoStack.isNotEmpty()
                    "a4_id_print" -> idFrontPlacement != IdCardPlacement.DEFAULT_FRONT || idBackPlacement != IdCardPlacement.DEFAULT_BACK
                    else -> bitmapUndoStack.isNotEmpty()
                }

                val handleUndo: () -> Unit = {
                    when (tool.id) {
                        "adjust" -> {
                            if (adjustUndoStack.isNotEmpty()) {
                                val prev = adjustUndoStack.removeAt(adjustUndoStack.lastIndex)
                                exposure = prev.exposure
                                contrast = prev.contrast
                                highlights = prev.highlights
                                shadows = prev.shadows
                                saturation = prev.saturation
                                vibrance = prev.vibrance
                                temperature = prev.temperature
                                tint = prev.tint
                                sharpness = prev.sharpness
                                clarity = prev.clarity
                                vignette = prev.vignette
                                selectedFilter = prev.filter
                                toast = "Undid adjustment"
                            }
                        }
                        "crop_rotate" -> {
                            if (cropUndoStack.isNotEmpty()) {
                                val prev = cropUndoStack.removeAt(cropUndoStack.lastIndex)
                                rotationBase = prev.rotationBase
                                rotationFine = prev.rotationFine
                                cropZoom = prev.zoom
                                cropPanX = prev.panX
                                cropPanY = prev.panY
                                fitToRatioMode = prev.fitMode
                                passportMode = prev.passportMode
                                cropSubMode = prev.cropSubMode
                                distTl = prev.distTl
                                distTr = prev.distTr
                                distBr = prev.distBr
                                distBl = prev.distBl
                                freeLeft = prev.freeLeft
                                freeTop = prev.freeTop
                                freeRight = prev.freeRight
                                freeBottom = prev.freeBottom
                                toast = "Undid crop/rotate change"
                            }
                        }
                        "text_eraser", "text_blur", "text_highlight" -> {
                            if (manualStrokes.isNotEmpty()) {
                                manualStrokes.removeAt(manualStrokes.lastIndex)
                                toast = "Undid last stroke"
                            } else if (bitmapUndoStack.isNotEmpty()) {
                                workingBitmap = bitmapUndoStack.removeAt(bitmapUndoStack.lastIndex)
                                toast = "Undid last edit"
                            }
                        }
                        "collage" -> {
                            for (i in collageTransforms.indices) {
                                collageTransforms[i] = CollageCellTransform()
                            }
                            toast = "Reset collage tiles"
                        }
                        "compress", "convert" -> {
                            quality = 82f
                            selectedFormat = OutputFormat.JPEG
                            toast = "Reset compression settings"
                        }
                        "watermark" -> {
                            watermarkText = "Croply"
                            watermarkAlpha = 165f
                            wmZoom = 1f
                            wmPanX = 0f
                            wmPanY = 0f
                            wmTextScale = 1f
                            wmTextOffsetX = 0f
                            wmTextOffsetY = 0f
                            toast = "Reset watermark"
                        }
                        "draw" -> {
                            if (drawStrokes.isNotEmpty()) {
                                drawStrokes.removeAt(drawStrokes.lastIndex)
                                toast = "Undid stroke"
                            } else if (bitmapUndoStack.isNotEmpty()) {
                                workingBitmap = bitmapUndoStack.removeAt(bitmapUndoStack.lastIndex)
                                toast = "Undid last edit"
                            }
                        }
                        "a4_id_print" -> {
                            idFrontPlacement = IdCardPlacement.DEFAULT_FRONT
                            idBackPlacement = IdCardPlacement.DEFAULT_BACK
                            toast = "Reset ID card positions to top of A4"
                        }
                        else -> {
                            if (bitmapUndoStack.isNotEmpty()) {
                                workingBitmap = bitmapUndoStack.removeAt(bitmapUndoStack.lastIndex)
                                if (tool.id == "cut_merge") showMergedCutPreview = false
                                toast = "Undid last edit"
                            }
                        }
                    }
                }

                val canSave = when (tool.id) {
                    "collage" -> collageBitmaps.isNotEmpty()
                    "batch_rename" -> batchUris.isNotEmpty()
                    "compress", "convert" -> workingBitmap != null || batchUris.isNotEmpty()
                    "crop_rotate" -> previewBitmap != null
                    "signature" -> sigStrokes.isNotEmpty() || (sigPlaceMode && previewBitmap != null && sigLayer != null)
                    "layers" -> previewBitmap != null || layerObjects.isNotEmpty()
                    "draw" -> previewBitmap != null
                    "a4_id_print" -> idFrontBmp != null || idBackBmp != null
                    "print_sheet" -> printSheetBmps.isNotEmpty()
                    "pdf_toolkit" -> pdfPages.any { it.selected }
                    "book_mode" -> previewBitmap != null
                    "retouch" -> workingBitmap != null || previewBitmap != null
                    "stamp_editor" -> workingBitmap != null || stampOverlay != null
                    else -> workingBitmap != null
                }

                ToolScaffold(
                    title = tool.name,
                    primaryActionLabel = "Save",
                    primaryEnabled = canSave && !isBusy,
                    canUndo = canUndo && !isBusy,
                    onUndo = handleUndo,
                    toastMessage = toast,
                    onDismissToast = { toast = null },
                    onBack = { route = AppRoute.Desk },
                    onPrimaryAction = {
                        scope.launch {
                            isBusy = true
                            try {
                                when (tool.id) {
                                    "batch_rename" -> {
                                        val cfg = BatchRenameConfig(
                                            mode = renameMode,
                                            prefix = renamePrefix,
                                            suffix = renameSuffix,
                                            dateStamp = renameDate,
                                            regexPattern = renameRegex,
                                            regexReplacement = renameReplacement,
                                            caseMode = renameCase,
                                            conflictPolicy = renameConflict,
                                        )
                                        val existingNames = withContext(Dispatchers.IO) { outputProvider.listExistingNames() }
                                        val plan = withContext(Dispatchers.Default) {
                                            BatchRenamePlanner.plan(
                                                originalNames = batchUris.map { it.second },
                                                existingNames = existingNames,
                                                config = cfg,
                                            )
                                        }
                                        var savedCount = 0
                                        batchUris.forEachIndexed { idx, (uri, _) ->
                                            val entry = plan[idx]
                                            if (!entry.skipped) {
                                                val bytes = withContext(Dispatchers.IO) {
                                                    runCatching {
                                                        context.applicationContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                                    }.getOrNull()
                                                }
                                                if (bytes != null && bytes.isNotEmpty()) {
                                                    val mime = context.applicationContext.contentResolver.getType(uri) ?: "image/jpeg"
                                                    val res = outputProvider.writeBytes(entry.resolvedName, mime, bytes, overwrite = renameConflict == ConflictPolicy.OVERWRITE)
                                                    if (res is SaveResult.Success) savedCount++
                                                }
                                            }
                                            batchProgress = (idx + 1).toFloat() / batchUris.size.coerceAtLeast(1)
                                        }
                                        batchStatus = "Saved $savedCount renamed files to ${outputProvider.displayPath}"
                                        toast = "Renamed $savedCount files"
                                    }

                                    "compress", "convert" -> {
                                        if (exportAsPdf) {
                                            val appResolver = context.applicationContext.contentResolver
                                            val pageCount = if (batchUris.isNotEmpty()) batchUris.size else 1
                                            val pdfBytes = if (batchUris.isNotEmpty()) {
                                                PdfExporter.exportStreamingToPdf(
                                                    count = batchUris.size,
                                                    bitmapProvider = { idx ->
                                                        batchProgress = (idx + 1).toFloat() / batchUris.size.coerceAtLeast(1)
                                                        ImageIO.decodeFull(appResolver, batchUris[idx].first)
                                                    },
                                                    shouldRecycle = true,
                                                )
                                            } else {
                                                PdfExporter.exportToPdf(listOf(workingBitmap ?: return@launch))
                                            }
                                            val name = "Croply_${System.currentTimeMillis()}.pdf"
                                            val res = outputProvider.writeBytes(name, "application/pdf", pdfBytes)
                                            batchStatus = "Saved PDF ($pageCount page${if (pageCount == 1) "" else "s"})"
                                            toast = saveToastMessage(res, outputProvider.displayPath)
                                        } else if (batchUris.isNotEmpty()) {
                                            var savedCount = 0
                                            val appResolver = context.applicationContext.contentResolver
                                            val appCacheDir = context.applicationContext.cacheDir
                                            batchUris.forEachIndexed { idx, (uri, origName) ->
                                                val bmp = ImageIO.decodeFull(appResolver, uri)
                                                try {
                                                    val bytes = ImageOptimizer.compress(bmp, quality.toInt(), selectedFormat, cacheDir = appCacheDir)
                                                    val base = origName.substringBeforeLast('.')
                                                    val res = outputProvider.writeBytes("${base}_ge.${selectedFormat.extension}", selectedFormat.mimeType, bytes)
                                                    if (res is SaveResult.Success) savedCount++
                                                } finally {
                                                    if (!bmp.isRecycled) bmp.recycle()
                                                }
                                                batchProgress = (idx + 1).toFloat() / batchUris.size.coerceAtLeast(1)
                                            }
                                            batchStatus = "Saved $savedCount/${batchUris.size} to ${outputProvider.displayPath}"
                                            toast = "Batch saved ($savedCount files)"
                                        } else {
                                            val appResolver = context.applicationContext.contentResolver
                                            val fullBmp = selectedUri?.let { ImageIO.decodeFull(appResolver, it) }
                                            val bmp = fullBmp ?: workingBitmap ?: return@launch
                                            try {
                                                val bytes = ImageOptimizer.compress(bmp, quality.toInt(), selectedFormat, cacheDir = context.applicationContext.cacheDir)
                                                val name = "Croply_${tool.id}_${System.currentTimeMillis()}.${selectedFormat.extension}"
                                                val res = outputProvider.writeBytes(name, selectedFormat.mimeType, bytes)
                                                toast = saveToastMessage(res, outputProvider.displayPath)
                                            } finally {
                                                if (fullBmp != null && fullBmp !== workingBitmap && fullBmp !== previewBitmap && !fullBmp.isRecycled) fullBmp.recycle()
                                            }
                                        }
                                    }

                                    "collage" -> {
                                        val appResolver = context.applicationContext.contentResolver
                                        val fullCells = mutableListOf<Bitmap>()
                                        val ownedCells = mutableListOf<Bitmap>()
                                        try {
                                            collageBitmaps.forEachIndexed { idx, fallback ->
                                                val u = collageUris.getOrNull(idx)
                                                if (u != null) {
                                                    val decoded = runCatching { ImageIO.decodeFull(appResolver, u) }.getOrNull()
                                                    if (decoded != null) {
                                                        fullCells.add(decoded)
                                                        ownedCells.add(decoded)
                                                    } else {
                                                        fullCells.add(fallback)
                                                    }
                                                } else {
                                                    fullCells.add(fallback)
                                                }
                                            }
                                            val rendered = CollageRenderer.render(
                                                template = selectedTemplate,
                                                bitmaps = fullCells,
                                                transforms = collageTransforms,
                                                gapPx = collageGap.toInt(),
                                                shape = collageShape,
                                            )
                                            try {
                                                val bytes = ImageIO.encodeClean(rendered, OutputFormat.PNG, quality = 100, cacheDir = context.applicationContext.cacheDir)
                                                val name = "Croply_collage_${System.currentTimeMillis()}.png"
                                                val res = outputProvider.writeBytes(name, OutputFormat.PNG.mimeType, bytes)
                                                toast = saveToastMessage(res, outputProvider.displayPath)
                                            } finally {
                                                if (!rendered.isRecycled) rendered.recycle()
                                            }
                                        } finally {
                                            ownedCells.forEach { if (!it.isRecycled) it.recycle() }
                                        }
                                    }

                                    "crop_rotate" -> {
                                        val src = selectedUri?.let { ImageIO.decodeFull(context.contentResolver, it) } ?: previewBitmap ?: return@launch
                                        val totalAngle = rotationBase + rotationFine
                                        val rotated = if (totalAngle % 360f != 0f) TransformProcessor.rotate(src, totalAngle) else src
                                        val outBmp = when {
                                            cropSubMode == "distort" -> TransformProcessor.applyPerspectiveDistort(
                                                bitmap = rotated,
                                                tl = distTl,
                                                tr = distTr,
                                                br = distBr,
                                                bl = distBl,
                                            )
                                            cropSubMode == "free" -> TransformProcessor.cropFreeRect(
                                                bitmap = rotated,
                                                leftNorm = freeLeft,
                                                topNorm = freeTop,
                                                rightNorm = freeRight,
                                                bottomNorm = freeBottom,
                                            )
                                            passportMode -> TransformProcessor.passportOutput(
                                                bitmap = rotated,
                                                preset = selectedPassport,
                                                fitWithoutCrop = fitToRatioMode,
                                                zoom = cropZoom,
                                                panXNorm = cropPanX,
                                                panYNorm = cropPanY,
                                            )
                                            fitToRatioMode -> {
                                                val ratio = selectedRatio.second.coerceAtLeast(0.1f)
                                                val srcRatio = rotated.width.toFloat() / rotated.height.toFloat().coerceAtLeast(1f)
                                                val w = if (srcRatio >= ratio) rotated.width else (rotated.height * ratio).toInt().coerceAtLeast(1)
                                                val h = (w / ratio).toInt().coerceAtLeast(1)
                                                TransformProcessor.fitToRatio(
                                                    bitmap = rotated,
                                                    targetWidth = w,
                                                    targetHeight = h,
                                                    zoom = cropZoom,
                                                    panXNorm = cropPanX,
                                                    panYNorm = cropPanY,
                                                )
                                            }
                                            else -> {
                                                val ratio = selectedRatio.second.coerceAtLeast(0.1f)
                                                val srcRatio = rotated.width.toFloat() / rotated.height.toFloat().coerceAtLeast(1f)
                                                val w = if (srcRatio <= ratio) rotated.width else (rotated.height * ratio).toInt().coerceAtLeast(1)
                                                val h = (w / ratio).toInt().coerceAtLeast(1)
                                                TransformProcessor.cropWithTransform(
                                                    bitmap = rotated,
                                                    targetWidth = w,
                                                    targetHeight = h,
                                                    zoom = cropZoom,
                                                    panXNorm = cropPanX,
                                                    panYNorm = cropPanY,
                                                )
                                            }
                                        }
                                        val bytes = ImageIO.encodeClean(outBmp, OutputFormat.JPEG, quality = if (passportMode) 95 else 92, dpi300 = passportMode, cacheDir = context.cacheDir)
                                        val name = "Croply_${if (passportMode) "passport" else "crop"}_${System.currentTimeMillis()}.jpg"
                                        val res = outputProvider.writeBytes(name, OutputFormat.JPEG.mimeType, bytes)
                                        toast = saveToastMessage(res, outputProvider.displayPath)
                                    }

                                    "cut_merge" -> {
                                        val appResolver = context.applicationContext.contentResolver
                                        val fullSrc = selectedUri?.let { ImageIO.decodeFull(appResolver, it) }
                                        val saveSrc = fullSrc ?: previewBitmap ?: return@launch
                                        try {
                                            val saveOut = CutAndMerge.apply(
                                                source = saveSrc,
                                                direction = cutDirection,
                                                mode = cutMode,
                                                cutPos1 = cutStart,
                                                cutPos2 = cutEnd,
                                                trimStart = trimStart,
                                                trimEnd = trimEnd,
                                            )
                                            try {
                                                val bytes = ImageIO.encodeClean(saveOut, OutputFormat.PNG, quality = 100, cacheDir = context.applicationContext.cacheDir)
                                                val name = "Croply_cutmerge_${System.currentTimeMillis()}.png"
                                                val res = outputProvider.writeBytes(name, OutputFormat.PNG.mimeType, bytes)
                                                toast = saveToastMessage(res, outputProvider.displayPath)
                                            } finally {
                                                if (saveOut !== saveSrc && !saveOut.isRecycled) saveOut.recycle()
                                            }
                                        } finally {
                                            if (fullSrc != null && fullSrc !== previewBitmap && fullSrc !== workingBitmap && !fullSrc.isRecycled) fullSrc.recycle()
                                        }
                                        previewBitmap?.let { pSrc ->
                                            pushBitmapUndo(workingBitmap)
                                            workingBitmap = CutAndMerge.apply(pSrc, cutDirection, cutMode, cutStart, cutEnd, trimStart, trimEnd)
                                            showMergedCutPreview = true
                                        }
                                    }

                                    "adjust" -> {
                                        val src = selectedUri?.let { ImageIO.decodeFull(context.contentResolver, it) } ?: previewBitmap ?: return@launch
                                        val edited = AdjustmentsProcessor.apply(
                                            src,
                                            AdjustmentParams(
                                                exposure = exposure,
                                                contrast = contrast,
                                                highlights = highlights,
                                                shadows = shadows,
                                                saturation = saturation,
                                                vibrance = vibrance,
                                                temperature = temperature,
                                                tint = tint,
                                                sharpness = sharpness,
                                                clarity = clarity,
                                                vignette = vignette,
                                            ),
                                            filterChain = if (selectedFilter.id == "original") emptyList() else listOf(selectedFilter),
                                            isPreview = false,
                                        )
                                        val bytes = ImageIO.encodeClean(edited, selectedFormat, quality.toInt(), cacheDir = context.cacheDir)
                                        val name = "Croply_adjust_${System.currentTimeMillis()}.${selectedFormat.extension}"
                                        val res = outputProvider.writeBytes(name, selectedFormat.mimeType, bytes)
                                        toast = saveToastMessage(res, outputProvider.displayPath)
                                    }

                                    "watermark" -> {
                                        val appResolver = context.applicationContext.contentResolver
                                        val fullSrc = selectedUri?.let { ImageIO.decodeFull(appResolver, it) }
                                        val src = fullSrc ?: previewBitmap ?: workingBitmap ?: return@launch
                                        val wmColInt = when (watermarkColorName) {
                                            "Black" -> AndroidColor.BLACK
                                            "Navy" -> AndroidColor.rgb(22, 38, 63)
                                            "Red" -> AndroidColor.rgb(220, 38, 38)
                                            "Blue" -> AndroidColor.rgb(37, 99, 235)
                                            "Green" -> AndroidColor.rgb(22, 163, 74)
                                            "Gold" -> AndroidColor.rgb(217, 119, 6)
                                            "Purple" -> AndroidColor.rgb(124, 58, 237)
                                            "Orange" -> AndroidColor.rgb(234, 88, 12)
                                            "Gray" -> AndroidColor.rgb(100, 116, 139)
                                            else -> AndroidColor.WHITE
                                        }
                                        try {
                                            val baked = WatermarkProcessor.applyTextWatermark(
                                                source = src,
                                                text = watermarkText,
                                                alpha = watermarkAlpha.toInt(),
                                                textSizeRatio = watermarkSize,
                                                position = watermarkPosition,
                                                colorArgb = wmColInt,
                                                offsetXNorm = wmTextOffsetX,
                                                offsetYNorm = wmTextOffsetY,
                                                scaleMultiplier = wmTextScale,
                                            )
                                            try {
                                                val bytes = ImageIO.encodeClean(baked, OutputFormat.PNG, quality = 100, cacheDir = context.applicationContext.cacheDir)
                                                val name = "Croply_watermark_${System.currentTimeMillis()}.png"
                                                val res = outputProvider.writeBytes(name, OutputFormat.PNG.mimeType, bytes)
                                                toast = saveToastMessage(res, outputProvider.displayPath)
                                            } finally {
                                                if (baked !== src && !baked.isRecycled) baked.recycle()
                                            }
                                        } finally {
                                            if (fullSrc != null && fullSrc !== previewBitmap && fullSrc !== workingBitmap && !fullSrc.isRecycled) fullSrc.recycle()
                                        }
                                    }

                                    "signature" -> {
                                        val appResolver = context.applicationContext.contentResolver
                                        val sg = sigLayer
                                        val fullBg = if (sigPlaceMode) selectedUri?.let { ImageIO.decodeFull(appResolver, it) } else null
                                        val fullSigBmp = if (sigPlaceMode && sg != null) sigLayerUri?.let { runCatching { ImageIO.decodeFull(appResolver, it) }.getOrNull() } else null
                                        try {
                                            val outBmp = if (sigPlaceMode && (fullBg != null || previewBitmap != null) && sg != null) {
                                                val layerToDraw = if (fullSigBmp != null) sg.copy(bitmap = fullSigBmp) else sg
                                                LayersRenderer.composite(fullBg ?: previewBitmap, listOf(layerToDraw))
                                            } else {
                                                SignatureRenderer.renderTransparent(sigStrokes.toList(), opacity = sigAlpha)
                                            }
                                            try {
                                                val bytes = ImageIO.encodeClean(outBmp, OutputFormat.PNG, quality = 100, cacheDir = context.applicationContext.cacheDir)
                                                val name = "Croply_${if (sigPlaceMode) "signed" else "signature"}_${System.currentTimeMillis()}.png"
                                                val res = outputProvider.writeBytes(name, OutputFormat.PNG.mimeType, bytes)
                                                toast = saveToastMessage(res, outputProvider.displayPath)
                                            } finally {
                                                if (outBmp !== fullBg && outBmp !== previewBitmap && !outBmp.isRecycled) outBmp.recycle()
                                            }
                                        } finally {
                                            if (fullSigBmp != null && !fullSigBmp.isRecycled) fullSigBmp.recycle()
                                            if (fullBg != null && fullBg !== previewBitmap && !fullBg.isRecycled) fullBg.recycle()
                                        }
                                    }

                                    "layers" -> {
                                        val appResolver = context.applicationContext.contentResolver
                                        val fullBg = selectedUri?.let { ImageIO.decodeFull(appResolver, it) }
                                        val ownedLayerBmps = mutableListOf<Bitmap>()
                                        try {
                                            val fullLayers = layerObjects.map { lo ->
                                                val u = layerUris[lo.id]
                                                val decoded = u?.let { runCatching { ImageIO.decodeFull(appResolver, it) }.getOrNull() }
                                                if (decoded != null) {
                                                    ownedLayerBmps.add(decoded)
                                                    lo.copy(bitmap = decoded)
                                                } else lo
                                            }
                                            val comp = LayersRenderer.composite(
                                                background = fullBg ?: previewBitmap,
                                                layers = fullLayers,
                                            )
                                            try {
                                                val bytes = ImageIO.encodeClean(comp, OutputFormat.PNG, quality = 100, cacheDir = context.applicationContext.cacheDir)
                                                val name = "Croply_layers_${System.currentTimeMillis()}.png"
                                                val res = outputProvider.writeBytes(name, OutputFormat.PNG.mimeType, bytes)
                                                toast = saveToastMessage(res, outputProvider.displayPath)
                                            } finally {
                                                if (comp !== fullBg && comp !== previewBitmap && !comp.isRecycled) comp.recycle()
                                            }
                                        } finally {
                                            ownedLayerBmps.forEach { if (!it.isRecycled) it.recycle() }
                                            if (fullBg != null && fullBg !== previewBitmap && !fullBg.isRecycled) fullBg.recycle()
                                        }
                                    }

                                    "draw" -> {
                                        val appResolver = context.applicationContext.contentResolver
                                        val fullSrc = selectedUri?.let { ImageIO.decodeFull(appResolver, it) }
                                        val src = fullSrc ?: workingBitmap ?: previewBitmap ?: return@launch
                                        try {
                                            val withStrokes = TableAndDrawRenderer.renderStrokes(src, drawStrokes.toList())
                                            val rendered = if (drawSticker.text.isNotBlank()) {
                                                TableAndDrawRenderer.renderTextSticker(withStrokes, drawSticker)
                                            } else {
                                                withStrokes
                                            }
                                            try {
                                                // Keep workingBitmap unbaked so strokes stay editable/undoable without double-rendering
                                                val bytes = ImageIO.encodeClean(rendered, OutputFormat.PNG, quality = 100, cacheDir = context.applicationContext.cacheDir)
                                                val name = "Croply_draw_${System.currentTimeMillis()}.png"
                                                val res = outputProvider.writeBytes(name, OutputFormat.PNG.mimeType, bytes)
                                                toast = saveToastMessage(res, outputProvider.displayPath)
                                            } finally {
                                                if (rendered !== withStrokes && rendered !== src && !rendered.isRecycled) rendered.recycle()
                                                if (withStrokes !== src && !withStrokes.isRecycled) withStrokes.recycle()
                                            }
                                        } finally {
                                            if (fullSrc != null && fullSrc !== workingBitmap && fullSrc !== previewBitmap && !fullSrc.isRecycled) fullSrc.recycle()
                                        }
                                    }

                                    "a4_id_print" -> {
                                        val appResolver = context.applicationContext.contentResolver
                                        val fullFront = idFrontUri?.let { ImageIO.decodeFull(appResolver, it) }
                                        val fullBack = idBackUri?.let { ImageIO.decodeFull(appResolver, it) }
                                        try {
                                            val pageBmp = A4IdPrintRenderer.render(
                                                frontBitmap = fullFront ?: idFrontBmp,
                                                frontPlacement = idFrontPlacement,
                                                backBitmap = fullBack ?: idBackBmp,
                                                backPlacement = idBackPlacement,
                                                pairs = a4Copies,
                                                drawCutBorder = a4CutBorder,
                                            )
                                            try {
                                                val ts = System.currentTimeMillis()
                                                when (a4ExportFormat) {
                                                    "PDF" -> {
                                                        val pdfBytes = PdfExporter.exportExactA4Pdf(pageBmp)
                                                        val res = outputProvider.writeBytes("Croply_A4_ID_${ts}.pdf", "application/pdf", pdfBytes)
                                                        toast = saveToastMessage(res, outputProvider.displayPath)
                                                    }
                                                    "JPEG" -> {
                                                        val jpgBytes = ImageIO.encodeClean(pageBmp, OutputFormat.JPEG, quality = 95, cacheDir = context.applicationContext.cacheDir)
                                                        val res = outputProvider.writeBytes("Croply_A4_ID_${ts}.jpg", OutputFormat.JPEG.mimeType, jpgBytes)
                                                        toast = saveToastMessage(res, outputProvider.displayPath)
                                                    }
                                                    else -> {
                                                        val pngBytes = ImageIO.encodeClean(pageBmp, OutputFormat.PNG, quality = 100, cacheDir = context.applicationContext.cacheDir)
                                                        val res = outputProvider.writeBytes("Croply_A4_ID_${ts}.png", OutputFormat.PNG.mimeType, pngBytes)
                                                        toast = saveToastMessage(res, outputProvider.displayPath)
                                                    }
                                                }
                                            } finally {
                                                if (!pageBmp.isRecycled) pageBmp.recycle()
                                            }
                                        } finally {
                                            if (fullFront != null && fullFront !== idFrontBmp && !fullFront.isRecycled) fullFront.recycle()
                                            if (fullBack != null && fullBack !== idBackBmp && !fullBack.isRecycled) fullBack.recycle()
                                        }
                                    }

                                    "book_mode" -> {
                                        val appResolver = context.applicationContext.contentResolver
                                        val fullSrc = selectedUri?.let { ImageIO.decodeFull(appResolver, it) }
                                        val src = fullSrc ?: previewBitmap ?: workingBitmap ?: return@launch
                                        try {
                                            val rendered = BookModeProcessor.flatten(
                                                source = src,
                                                curveStrength = bookCurve,
                                                spineBrighten = bookSpine,
                                                pageEnhance = bookEnhance,
                                                horizontalKeystone = bookKeystone,
                                            )
                                            try {
                                                val bytes = ImageIO.encodeClean(rendered, OutputFormat.PNG, quality = 100, cacheDir = context.applicationContext.cacheDir)
                                                val name = "Croply_book_${System.currentTimeMillis()}.png"
                                                val res = outputProvider.writeBytes(name, OutputFormat.PNG.mimeType, bytes)
                                                toast = saveToastMessage(res, outputProvider.displayPath)
                                            } finally {
                                                if (rendered !== src && !rendered.isRecycled) rendered.recycle()
                                            }
                                        } finally {
                                            if (fullSrc != null && fullSrc !== previewBitmap && fullSrc !== workingBitmap && !fullSrc.isRecycled) fullSrc.recycle()
                                        }
                                    }

                                    "pdf_toolkit" -> {
                                        val selected = pdfPages.filter { it.selected }
                                        if (selected.isEmpty()) {
                                            toast = "Select at least one PDF page to export"
                                        } else {
                                            val bytes = PdfToolkitProcessor.exportMergedPdf(selected, pdfOverlays)
                                            val ts = System.currentTimeMillis()
                                            val res = outputProvider.writeBytes("Croply_PDF_${ts}.pdf", "application/pdf", bytes)
                                            toast = saveToastMessage(res, outputProvider.displayPath)
                                        }
                                    }

                                    "print_sheet" -> {
                                        val appResolver = context.applicationContext.contentResolver
                                        val perSheet = if (printPagesPerSheet >= 4) 4 else 2
                                        val totalPages = if (printSheetUris.isNotEmpty()) printSheetUris.size else printSheetBmps.size
                                        val sheetBmps = mutableListOf<Bitmap>()
                                        try {
                                            var start = 0
                                            while (start < totalPages) {
                                                val end = minOf(start + perSheet, totalPages)
                                                val chunkOwned = mutableListOf<Bitmap>()
                                                val chunkBmps = if (printSheetUris.isNotEmpty()) {
                                                    for (idx in start until end) {
                                                        chunkOwned.add(ImageIO.decodeFull(appResolver, printSheetUris[idx]))
                                                    }
                                                    chunkOwned
                                                } else {
                                                    printSheetBmps.subList(start, end).toList()
                                                }
                                                try {
                                                    sheetBmps.add(
                                                        PrintSheetRenderer.renderSheet(
                                                            bitmaps = chunkBmps,
                                                            pagesPerSheet = perSheet,
                                                            wideLeftMargin = printWideLeftMargin,
                                                            leftMarginMm = printLeftMarginMm,
                                                            showCutGuides = printCutGuides,
                                                            cellTransforms = if (start == 0) printCellTransforms.toList() else emptyList(),
                                                        )
                                                    )
                                                } finally {
                                                    // Free full-resolution chunk immediately so peak RAM stays bounded to <= 4 photos
                                                    chunkOwned.forEach { if (!it.isRecycled) it.recycle() }
                                                }
                                                start = end
                                            }
                                            val ts = System.currentTimeMillis()
                                            if (printExportFormat == "PDF") {
                                                val pdfBytes = if (sheetBmps.size == 1) {
                                                    PdfExporter.exportExactA4Pdf(sheetBmps[0])
                                                } else {
                                                    PdfExporter.exportToPdf(sheetBmps)
                                                }
                                                val res = outputProvider.writeBytes("Croply_PrintSheet_${perSheet}up_${ts}.pdf", "application/pdf", pdfBytes)
                                                toast = saveToastMessage(res, outputProvider.displayPath)
                                            } else {
                                                val fmt = if (printExportFormat == "JPEG") OutputFormat.JPEG else OutputFormat.PNG
                                                val q = if (fmt == OutputFormat.JPEG) 95 else 100
                                                sheetBmps.forEachIndexed { i, sb ->
                                                    val bytes = ImageIO.encodeClean(sb, fmt, quality = q, cacheDir = context.applicationContext.cacheDir)
                                                    val res = outputProvider.writeBytes("Croply_PrintSheet_${perSheet}up_p${i + 1}_${ts}.${fmt.extension}", fmt.mimeType, bytes)
                                                    if (i == sheetBmps.lastIndex) toast = saveToastMessage(res, outputProvider.displayPath)
                                                }
                                            }
                                        } finally {
                                            sheetBmps.forEach { if (!it.isRecycled) it.recycle() }
                                        }
                                    }

                                    "retouch" -> {
                                        val appResolver = context.applicationContext.contentResolver
                                        val fullSrc = selectedUri?.let { ImageIO.decodeFull(appResolver, it) }
                                        val src = fullSrc ?: previewBitmap ?: workingBitmap ?: return@launch
                                        try {
                                            val rendered = RetouchProcessor.apply(
                                                source = src,
                                                smoothSkin = retouchSmooth,
                                                whitenTeeth = retouchWhiten,
                                                reduceRedEye = retouchRedEye,
                                                portraitBoost = retouchBoost,
                                                removeBlemishes = retouchBlemish,
                                                removeShadows = retouchShadows,
                                                removeGlare = retouchGlare,
                                                removeFingers = retouchFingers,
                                                removeGreyPaper = retouchGreyPaper,
                                            )
                                            try {
                                                val bytes = ImageIO.encodeClean(rendered, OutputFormat.PNG, quality = 100, cacheDir = context.applicationContext.cacheDir)
                                                val name = "Croply_retouch_${System.currentTimeMillis()}.png"
                                                val res = outputProvider.writeBytes(name, OutputFormat.PNG.mimeType, bytes)
                                                toast = saveToastMessage(res, outputProvider.displayPath)
                                            } finally {
                                                if (rendered !== src && !rendered.isRecycled) rendered.recycle()
                                            }
                                        } finally {
                                            if (fullSrc != null && fullSrc !== previewBitmap && fullSrc !== workingBitmap && !fullSrc.isRecycled) fullSrc.recycle()
                                        }
                                    }

                                    "stamp_editor" -> {
                                        val appResolver = context.applicationContext.contentResolver
                                        val st = stampOverlay
                                        val fullBg = if (stampPasteMode) selectedUri?.let { ImageIO.decodeFull(appResolver, it) } else null
                                        val fullStampBmp = if (stampPasteMode && st != null) stampOverlayUri?.let { runCatching { ImageIO.decodeFull(appResolver, it) }.getOrNull() } else null
                                        try {
                                            val outBmp = if (stampPasteMode && (fullBg != null || previewBitmap != null) && st != null) {
                                                val layerToDraw = if (fullStampBmp != null) st.copy(bitmap = fullStampBmp) else st
                                                LayersRenderer.composite(fullBg ?: previewBitmap, listOf(layerToDraw))
                                            } else {
                                                extractedStamp?.bitmap ?: workingBitmap ?: previewBitmap ?: return@launch
                                            }
                                            try {
                                                val bytes = ImageIO.encodeClean(outBmp, OutputFormat.PNG, quality = 100, cacheDir = context.applicationContext.cacheDir)
                                                val name = "Croply_stamp_${System.currentTimeMillis()}.png"
                                                val res = outputProvider.writeBytes(name, OutputFormat.PNG.mimeType, bytes)
                                                toast = saveToastMessage(res, outputProvider.displayPath)
                                            } finally {
                                                if (outBmp !== fullBg && outBmp !== previewBitmap && outBmp !== workingBitmap && outBmp !== extractedStamp?.bitmap && !outBmp.isRecycled) outBmp.recycle()
                                            }
                                        } finally {
                                            if (fullStampBmp != null && !fullStampBmp.isRecycled) fullStampBmp.recycle()
                                            if (fullBg != null && fullBg !== previewBitmap && !fullBg.isRecycled) fullBg.recycle()
                                        }
                                    }

                                    else -> {
                                        val appResolver = context.applicationContext.contentResolver
                                        var ownedSaveBmp: Bitmap? = null
                                        try {
                                            val bmp = when {
                                                tool.id == "shadow_removal" && selectedUri != null -> {
                                                    val full = ImageIO.decodeFull(appResolver, selectedUri ?: return@launch)
                                                    try {
                                                        val processed = ShadowRemovalProcessor.removeShadows(full, strength = shadowStrength)
                                                        ownedSaveBmp = processed
                                                        processed
                                                    } finally {
                                                        if (full !== ownedSaveBmp && full !== previewBitmap && full !== workingBitmap && !full.isRecycled) full.recycle()
                                                    }
                                                }
                                                tool.id == "bg_remove" && selectedUri != null -> {
                                                    val full = ImageIO.decodeFull(appResolver, selectedUri ?: return@launch)
                                                    try {
                                                        val cutout = BackgroundRemovalEngine(context.applicationContext).removeBackground(full)
                                                        ownedSaveBmp = cutout.bitmap
                                                        cutout.bitmap
                                                    } finally {
                                                        if (full !== ownedSaveBmp && full !== previewBitmap && full !== workingBitmap && !full.isRecycled) full.recycle()
                                                    }
                                                }
                                                (tool.id == "text_eraser" || tool.id == "text_blur" || tool.id == "text_highlight") && manualStrokes.isNotEmpty() && selectedUri != null && workingBitmap === previewBitmap -> {
                                                    val full = ImageIO.decodeFull(appResolver, selectedUri ?: return@launch)
                                                    try {
                                                        val hlColor = when (highlightColorName) {
                                                            "Mint" -> AndroidColor.argb(120, 129, 236, 176)
                                                            "Sky" -> AndroidColor.argb(120, 125, 211, 252)
                                                            "Coral" -> AndroidColor.argb(120, 253, 164, 175)
                                                            "Lavender" -> AndroidColor.argb(120, 196, 181, 253)
                                                            else -> AndroidColor.argb(125, 255, 241, 118)
                                                        }
                                                        val processed = when (tool.id) {
                                                            "text_eraser" -> TextPrivacyProcessor.eraseBrushStrokes(full, manualStrokes.toList())
                                                            "text_blur" -> TextPrivacyProcessor.blurBrushStrokes(full, manualStrokes.toList())
                                                            else -> TextPrivacyProcessor.highlightBrushStrokes(full, manualStrokes.toList(), hlColor)
                                                        }
                                                        ownedSaveBmp = processed
                                                        processed
                                                    } finally {
                                                        if (full !== ownedSaveBmp && full !== previewBitmap && full !== workingBitmap && !full.isRecycled) full.recycle()
                                                    }
                                                }
                                                else -> workingBitmap ?: return@launch
                                            }
                                            val fmt = OutputFormat.PNG
                                            val bytes = ImageIO.encodeClean(bmp, fmt, quality = 100, cacheDir = context.applicationContext.cacheDir)
                                            val name = "Croply_${tool.id}_${System.currentTimeMillis()}.${fmt.extension}"
                                            val res = outputProvider.writeBytes(name, fmt.mimeType, bytes)
                                            toast = saveToastMessage(res, outputProvider.displayPath)
                                        } finally {
                                            if (ownedSaveBmp != null && ownedSaveBmp !== workingBitmap && ownedSaveBmp !== previewBitmap && !ownedSaveBmp.isRecycled) ownedSaveBmp.recycle()
                                        }
                                    }
                                }
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (e: Throwable) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                toast = "Error: ${e.message ?: "Failed"}"
                            } finally {
                                isBusy = false
                            }
                        }
                    },
                ) {
                    if (isBusy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.accentSky)
                    }

                    // === PINNED LAYOUT FOR TEXT EDITOR (image stays STILL while scrolling controls) ===
                    if (tool.id == "text_editor") {
                        val editorColors = remember {
                            listOf(
                                "Black" to AndroidColor.BLACK,
                                "White" to AndroidColor.WHITE,
                                "Red" to AndroidColor.rgb(220, 48, 48),
                                "Blue" to AndroidColor.rgb(25, 118, 210),
                            )
                        }
                        val selectedColorInt = editorColors.firstOrNull { it.first == editorColorName }?.second ?: AndroidColor.BLACK
                        GlassPill(
                            text = if (selectedUri == null) "Pick Image" else "Change Image",
                            onClick = { singlePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        )
                        (workingBitmap ?: previewBitmap)?.let { bmp ->
                            val zoomFocusTable = editorSubTab == "table" && tableZoomTarget == "table"
                            val displayBmp = remember(bmp, zoomFocusTable, tablePosX, tablePosY, tableWidth, tableRows, tableRowHeight) {
                                if (!zoomFocusTable) bmp else runCatching {
                                    val tw = (bmp.width * (tableWidth + 0.14f)).toInt().coerceIn(80, bmp.width)
                                    val th = (bmp.height * (tableRows * tableRowHeight + 0.16f)).toInt().coerceIn(80, bmp.height)
                                    val cx = (tablePosX * bmp.width).toInt()
                                    val cy = (tablePosY * bmp.height).toInt()
                                    val l = (cx - tw / 2).coerceIn(0, bmp.width - tw)
                                    val t = (cy - th / 2).coerceIn(0, bmp.height - th)
                                    Bitmap.createBitmap(bmp, l, t, tw, th)
                                }.getOrDefault(bmp)
                            }
                            ZoomableCompareImageView(
                                editedBitmap = displayBmp,
                                originalBitmap = if (zoomFocusTable) null else previewBitmap,
                                height = 220.dp,
                                contentDescription = "Text Editor preview",
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ScrollablePillRow {
                                GlassChip("Text & Formatting", editorSubTab == "text", { editorSubTab = "text" })
                                GlassChip("Table Creator", editorSubTab == "table", { editorSubTab = "table" })
                            }
                            if (editorSubTab == "table") {
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text("Rows: $tableRows  •  Columns: $tableCols", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                    Text("Rows", fontSize = 11.sp, color = palette.secondaryInk)
                                    Slider(value = tableRows.toFloat(), onValueChange = { tableRows = it.toInt().coerceIn(1, 8) }, valueRange = 1f..8f)
                                    Text("Columns", fontSize = 11.sp, color = palette.secondaryInk)
                                    Slider(
                                        value = tableCols.toFloat(),
                                        onValueChange = {
                                            val next = it.toInt().coerceIn(1, 8)
                                            if (next != tableCols) {
                                                tableCols = next
                                                tableColDividers.clear()
                                                for (d in 1 until next) {
                                                    tableColDividers.add(d.toFloat() / next)
                                                }
                                            }
                                        },
                                        valueRange = 1f..8f,
                                    )
                                    if (tableCols >= 2) {
                                        val needed = tableCols - 1
                                        LaunchedEffect(tableCols) {
                                            if (tableColDividers.size != needed) {
                                                tableColDividers.clear()
                                                for (d in 1..needed) tableColDividers.add(d.toFloat() / tableCols)
                                            }
                                        }
                                        if (tableColDividers.size == needed) {
                                            Text("Column Divider Lines", fontSize = 11.sp, color = palette.secondaryInk)
                                            for (dIdx in 0 until needed) {
                                                val minB = if (dIdx == 0) 0.05f else tableColDividers[dIdx - 1] + 0.05f
                                                val maxB = if (dIdx == needed - 1) 0.95f else tableColDividers[dIdx + 1] - 0.05f
                                                val curVal = tableColDividers[dIdx].coerceIn(minB, maxB.coerceAtLeast(minB))
                                                Text("Divider ${dIdx + 1}: ${(curVal * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(
                                                    value = curVal,
                                                    onValueChange = { v -> tableColDividers[dIdx] = v.coerceIn(minB, maxB.coerceAtLeast(minB)) },
                                                    valueRange = 0.05f..0.95f,
                                                )
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = tableCellsCsv,
                                        onValueChange = { tableCellsCsv = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { Text("Table cells (comma-separated, row by row)") },
                                        minLines = 2,
                                        maxLines = 4,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    ScrollablePillRow {
                                        GlassChip("Transparent BG", tableTransparent, { tableTransparent = !tableTransparent })
                                        GlassChip("Zoom Whole Image", tableZoomTarget == "image", { tableZoomTarget = "image" })
                                        GlassChip("Zoom Table Only", tableZoomTarget == "table", { tableZoomTarget = "table" })
                                        GlassChip("Zoom Font Only", tableZoomTarget == "font", { tableZoomTarget = "font" })
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text("Table line thickness: ${String.format("%.1f", tableBorderWidth)} px", fontSize = 11.sp, color = palette.primaryInk)
                                    Slider(value = tableBorderWidth, onValueChange = { tableBorderWidth = it }, valueRange = 0.8f..16f)
                                    Text("Font size scale: ${(tableFontScale * 100).toInt()}% (or select Zoom Font Only & pinch)", fontSize = 11.sp, color = palette.primaryInk)
                                    Slider(value = tableFontScale, onValueChange = { tableFontScale = it }, valueRange = 0.45f..3.0f)
                                    ScrollablePillRow {
                                        listOf("Sans", "Serif", "Mono").forEach { fam ->
                                            GlassChip(fam, tableFontFamily == fam, { tableFontFamily = fam })
                                        }
                                        GlassChip("Bold", tableFontBold, { tableFontBold = !tableFontBold })
                                        GlassChip("Italic", tableFontItalic, { tableFontItalic = !tableFontItalic })
                                        GlassPill(
                                            text = "Auto-Detect Font",
                                            accented = true,
                                            enabled = previewBitmap != null && !isBusy,
                                            onClick = {
                                                val src = previewBitmap ?: return@GlassPill
                                                scope.launch {
                                                    try {
                                                        val det = FontStyleDetector.detect(src)
                                                        tableFontFamily = det.family
                                                        tableFontBold = det.isBold
                                                        tableFontItalic = det.isItalic
                                                        detectedFontSummary = "Detected: ${det.summary} (${(det.confidence * 100).toInt()}%)"
                                                        toast = "Applied detected font: ${det.summary}"
                                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                                        throw e
                                                    } catch (t: Throwable) {
                                                        toast = "Font detect failed: ${t.message ?: "Error"}"
                                                    }
                                                }
                                            },
                                        )
                                    }
                                    if (detectedFontSummary != null) {
                                        Text(detectedFontSummary.orEmpty(), fontSize = 11.sp, color = palette.accentSky)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text("Column width: ${(tableWidth * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                    Slider(value = tableWidth, onValueChange = { tableWidth = it }, valueRange = 0.10f..0.99f)
                                    Text("Row height: ${(tableRowHeight * 1000).toInt()}", fontSize = 11.sp, color = palette.primaryInk)
                                    Slider(value = tableRowHeight, onValueChange = { tableRowHeight = it }, valueRange = 0.02f..0.35f)
                                    Text("Horizontal X: ${(tablePosX * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                    Slider(value = tablePosX, onValueChange = { tablePosX = it }, valueRange = 0.02f..0.98f)
                                    Text("Vertical Y: ${(tablePosY * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                    Slider(value = tablePosY, onValueChange = { tablePosY = it }, valueRange = 0.02f..0.98f)
                                    Spacer(Modifier.height(6.dp))
                                    GlassPill("Apply Table to Base", accented = true, onClick = {
                                        val src = workingBitmap ?: previewBitmap ?: return@GlassPill
                                        pushBitmapUndo(previewBitmap)
                                        previewBitmap = src
                                        editorSubTab = "text"
                                        editorTextInput = ""
                                        editorPageLayout = "Original"
                                        toast = "Table baked into image"
                                    })
                                }
                            } else {
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    ScrollablePillRow {
                                        GlassPill("Detect Text", accented = true, onClick = {
                                            val src = previewBitmap ?: return@GlassPill
                                            scope.launch {
                                                isBusy = true
                                                val ocr = OcrEngine()
                                                try {
                                                    val res = ocr.recognize(src)
                                                    editorBlocks = res.blocks.filter { it.boundingBox != null }
                                                    selectedBlockIdx = if (editorBlocks.isNotEmpty()) 0 else -1
                                                    val first = editorBlocks.firstOrNull()
                                                    editorTextInput = first?.text ?: ""
                                                    first?.boundingBox?.let { rect ->
                                                        editorDetectedFont = TextPrivacyProcessor.detectFontStyle(src, rect)
                                                        editorPosX = (rect.centerX().toFloat() / src.width.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
                                                        editorPosY = (rect.centerY().toFloat() / src.height.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
                                                        editorTextSize = (rect.height().toFloat() * 0.72f).coerceIn(16f, 140f)
                                                    }
                                                    toast = if (editorBlocks.isEmpty()) "No text found — type below to add new text" else "Found ${editorBlocks.size} blocks (font: $editorDetectedFont)"
                                                } catch (e: Throwable) {
                                                    if (e is kotlinx.coroutines.CancellationException) throw e
                                                    toast = "OCR error: ${e.message ?: "Failed"}"
                                                } finally {
                                                    ocr.close()
                                                    isBusy = false
                                                }
                                            }
                                        })
                                        GlassPill("Add New Text Mode", onClick = {
                                            selectedBlockIdx = -1
                                            editorTextInput = ""
                                            toast = "Type text and adjust X/Y sliders below"
                                        })
                                    }
                                    if (editorBlocks.isNotEmpty()) {
                                        Spacer(Modifier.height(8.dp))
                                        Text("Tap detected text (auto-detects font style):", fontSize = 11.sp, color = palette.secondaryInk)
                                        Spacer(Modifier.height(4.dp))
                                        ScrollablePillRow {
                                            editorBlocks.forEachIndexed { idx, blk ->
                                                GlassChip(
                                                    label = blk.text.replace("\n", " ").take(18),
                                                    selected = selectedBlockIdx == idx,
                                                    onClick = {
                                                        selectedBlockIdx = idx
                                                        editorTextInput = blk.text.replace("\n", " ")
                                                        val src = previewBitmap
                                                        val rect = blk.boundingBox
                                                        if (src != null && rect != null) {
                                                            scope.launch {
                                                                editorDetectedFont = TextPrivacyProcessor.detectFontStyle(src, rect)
                                                            }
                                                            editorPosX = (rect.centerX().toFloat() / src.width.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
                                                            editorPosY = (rect.centerY().toFloat() / src.height.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
                                                            editorTextSize = (rect.height().toFloat() * 0.72f).coerceIn(16f, 140f)
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedTextField(
                                        value = editorFindKeyword,
                                        onValueChange = { editorFindKeyword = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { Text("Find text (comma-separated for multiple)") },
                                        singleLine = true,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    OutlinedTextField(
                                        value = editorTextInput,
                                        onValueChange = { editorTextInput = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        label = { Text(if (selectedBlockIdx >= 0 || editorFindKeyword.isNotBlank()) "Replacement text" else "New text to add") },
                                        singleLine = false,
                                        maxLines = 3,
                                    )
                                    if (editorFindKeyword.isNotBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        ScrollablePillRow {
                                            GlassPill("Find & Remove", onClick = {
                                                val src = previewBitmap ?: return@GlassPill
                                                scope.launch {
                                                    isBusy = true
                                                    val ocr = OcrEngine()
                                                    try {
                                                        val blks = ocr.recognize(src).blocks
                                                        val rects = TextPrivacyProcessor.findKeywordRects(blks, editorFindKeyword)
                                                        if (rects.isEmpty()) {
                                                            toast = "No match found for '$editorFindKeyword'"
                                                        } else {
                                                            pushBitmapUndo(src)
                                                            val erased = TextPrivacyProcessor.eraseRegions(src, rects)
                                                            previewBitmap = erased
                                                            workingBitmap = erased
                                                            editorBlocks = emptyList()
                                                            selectedBlockIdx = -1
                                                            toast = "Removed ${rects.size} match(es)"
                                                        }
                                                    } catch (e: Throwable) {
                                                        if (e is kotlinx.coroutines.CancellationException) throw e
                                                        toast = "Error: ${e.message ?: "Failed"}"
                                                    } finally {
                                                        ocr.close()
                                                        isBusy = false
                                                    }
                                                }
                                            })
                                            GlassPill("Find & Replace", accented = true, onClick = {
                                                val src = previewBitmap ?: return@GlassPill
                                                scope.launch {
                                                    isBusy = true
                                                    val ocr = OcrEngine()
                                                    try {
                                                        val blks = ocr.recognize(src).blocks
                                                        val rects = TextPrivacyProcessor.findKeywordRects(blks, editorFindKeyword)
                                                        if (rects.isEmpty()) {
                                                            toast = "No match found for '$editorFindKeyword'"
                                                        } else {
                                                            pushBitmapUndo(src)
                                                            val replaced = TextPrivacyProcessor.replaceByKeyword(src, blks, editorFindKeyword, editorTextInput, selectedColorInt, editorTextSize)
                                                            previewBitmap = replaced
                                                            workingBitmap = replaced
                                                            editorBlocks = emptyList()
                                                            selectedBlockIdx = -1
                                                            toast = "Replaced ${rects.size} match(es)"
                                                        }
                                                    } catch (e: Throwable) {
                                                        if (e is kotlinx.coroutines.CancellationException) throw e
                                                        toast = "Error: ${e.message ?: "Failed"}"
                                                    } finally {
                                                        ocr.close()
                                                        isBusy = false
                                                    }
                                                }
                                            })
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text("Font style (detected: $editorDetectedFont):", fontSize = 11.sp, color = palette.secondaryInk)
                                    ScrollablePillRow {
                                        listOf("Auto", "Sans", "Serif", "Mono", "Bold", "Cursive").forEach { fs ->
                                            GlassChip(fs, editorFontStyle == fs, { editorFontStyle = fs })
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    ScrollablePillRow {
                                        editorColors.forEach { (name, _) ->
                                            GlassChip(name, editorColorName == name, { editorColorName = name })
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text("Font size: ${editorTextSize.toInt()} px", fontSize = 12.sp, color = palette.primaryInk)
                                    Slider(value = editorTextSize, onValueChange = { editorTextSize = it }, valueRange = 8f..260f)
                                    Text("Horizontal position (X): ${(editorPosX * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                    Slider(value = editorPosX, onValueChange = { editorPosX = it }, valueRange = 0.05f..0.95f)
                                    Text("Vertical position (Y): ${(editorPosY * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                    Slider(value = editorPosY, onValueChange = { editorPosY = it }, valueRange = 0.05f..0.95f)
                                    Spacer(Modifier.height(8.dp))
                                    Text("Image Formatting", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                    Text("Alignment", fontSize = 11.sp, color = palette.secondaryInk)
                                    ScrollablePillRow {
                                        listOf("Left", "Center", "Right").forEach { al ->
                                            GlassChip(al, editorAlignment == al, { editorAlignment = al })
                                        }
                                    }
                                    Text("Page layout", fontSize = 11.sp, color = palette.secondaryInk)
                                    ScrollablePillRow {
                                        listOf("Original", "Portrait", "Landscape", "Square").forEach { pl ->
                                            GlassChip(pl, editorPageLayout == pl, { editorPageLayout = pl })
                                        }
                                    }
                                    Text("Margins: ${editorMargin.toInt()} px", fontSize = 11.sp, color = palette.primaryInk)
                                    Slider(value = editorMargin, onValueChange = { editorMargin = it }, valueRange = 0f..260f)
                                    Text("Line spacing: ${"%.1f".format(editorLineSpacing)}×", fontSize = 11.sp, color = palette.primaryInk)
                                    Slider(value = editorLineSpacing, onValueChange = { editorLineSpacing = it }, valueRange = 0.6f..4.0f)
                                    Spacer(Modifier.height(8.dp))
                                    ScrollablePillRow {
                                        GlassPill("Commit Edit", accented = true, onClick = {
                                            val cur = workingBitmap ?: return@GlassPill
                                            pushBitmapUndo(previewBitmap)
                                            previewBitmap = cur
                                            editorTextInput = ""
                                            selectedBlockIdx = -1
                                            editorPageLayout = "Original"
                                            toast = "Committed text edit"
                                        })
                                        if (selectedBlockIdx >= 0) {
                                            GlassPill("Remove Block", onClick = {
                                                val src = previewBitmap ?: return@GlassPill
                                                val targetRect = editorBlocks.getOrNull(selectedBlockIdx)?.boundingBox ?: return@GlassPill
                                                scope.launch {
                                                    isBusy = true
                                                    try {
                                                        pushBitmapUndo(src)
                                                        val erased = TextPrivacyProcessor.eraseRegions(src, listOf(targetRect), paddingPx = 5)
                                                        previewBitmap = erased
                                                        workingBitmap = erased
                                                        toast = "Removed text block"
                                                    } catch (e: Throwable) {
                                                        if (e is kotlinx.coroutines.CancellationException) throw e
                                                        toast = "Error: ${e.message ?: "Failed"}"
                                                    } finally {
                                                        isBusy = false
                                                    }
                                                }
                                            })
                                        }
                                    }
                                }
                            }
                        }
                    } else if (tool.id == "retouch") {
                        GlassPill(
                            text = if (selectedUri == null) "Pick Portrait" else "Change Portrait",
                            onClick = { singlePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        )
                        (workingBitmap ?: previewBitmap)?.let { bmp ->
                            ZoomableCompareImageView(
                                editedBitmap = bmp,
                                originalBitmap = previewBitmap,
                                height = 240.dp,
                                contentDescription = "Photo retouch preview",
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Remove blemishes: ${(retouchBlemish * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                Slider(value = retouchBlemish, onValueChange = { retouchBlemish = it }, valueRange = 0f..1.5f)
                                Text("Smooth skin: ${(retouchSmooth * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                Slider(value = retouchSmooth, onValueChange = { retouchSmooth = it }, valueRange = 0f..1.5f)
                                Text("Whiten teeth: ${(retouchWhiten * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                Slider(value = retouchWhiten, onValueChange = { retouchWhiten = it }, valueRange = 0f..1.5f)
                                Text("Portrait boost: ${(retouchBoost * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                Slider(value = retouchBoost, onValueChange = { retouchBoost = it }, valueRange = 0f..1.5f)
                                Spacer(Modifier.height(6.dp))
                                Text("Document & Page Removers", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                Text("Shadow remover: ${(retouchShadows * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                Slider(value = retouchShadows, onValueChange = { retouchShadows = it }, valueRange = 0f..1.5f)
                                Text("Glare remover: ${(retouchGlare * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                Slider(value = retouchGlare, onValueChange = { retouchGlare = it }, valueRange = 0f..1.5f)
                                Text("Finger remover (page edges): ${(retouchFingers * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                Slider(value = retouchFingers, onValueChange = { retouchFingers = it }, valueRange = 0f..1.5f)
                                Text("Grey paper remover: ${(retouchGreyPaper * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                Slider(value = retouchGreyPaper, onValueChange = { retouchGreyPaper = it }, valueRange = 0f..1.5f)
                                Spacer(Modifier.height(6.dp))
                                ScrollablePillRow {
                                    GlassChip("Reduce Red-Eye", retouchRedEye, { retouchRedEye = !retouchRedEye })
                                    GlassPill("Reset", onClick = {
                                        retouchSmooth = 0f
                                        retouchWhiten = 0f
                                        retouchRedEye = false
                                        retouchBoost = 0f
                                        retouchBlemish = 0f
                                        retouchShadows = 0f
                                        retouchGlare = 0f
                                        retouchFingers = 0f
                                        retouchGreyPaper = 0f
                                    })
                                }
                                Spacer(Modifier.height(6.dp))
                                Text("Hold the preview to compare original vs. retouched.", fontSize = 11.sp, color = palette.secondaryInk)
                            }
                        }
                    } else if (tool.id in STUDIO_TOOL_IDS) {
                        StudioSuiteWorkspace(
                            toolId = tool.id,
                            sourceUri = selectedUri,
                            sourceBitmap = previewBitmap ?: workingBitmap,
                            outputProvider = outputProvider,
                            isBusy = isBusy,
                            onBusyChange = { isBusy = it },
                            onToast = { toast = it },
                            onPickSingleImage = {
                                singlePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                        )
                    } else if (tool.id == "pdf_zip" || tool.id.startsWith("cross_")) {
                        CrossFeatureToolkitScreen(
                            toolId = tool.id,
                            outputProvider = outputProvider,
                            isBusy = isBusy,
                            onBusyChange = { isBusy = it },
                            onToast = { toast = it },
                        )
                    } else if (tool.id.startsWith("audio_")) {
                        AudioToolkitScreen(
                            toolId = tool.id,
                            initialAudioUri = pendingAudioHandoffUri,
                            onConsumeInitialAudioUri = { pendingAudioHandoffUri = null },
                            outputProvider = outputProvider,
                            isBusy = isBusy,
                            onBusyChange = { isBusy = it },
                            onToast = { toast = it },
                        )
                    } else if (tool.id.startsWith("video_")) {
                        VideoToolkitScreen(
                            toolId = tool.id,
                            outputProvider = outputProvider,
                            isBusy = isBusy,
                            onBusyChange = { isBusy = it },
                            onToast = { toast = it },
                            onOpenAudioWithUri = { audioUri ->
                                pendingAudioHandoffUri = audioUri
                                val target = ToolCatalog.audioTools.firstOrNull { it.id == "audio_trim_merge" }
                                if (target != null) {
                                    activeToolkitTab = 3
                                    route = AppRoute.Tool(target)
                                }
                            },
                        )
                    } else if (tool.id in PDF_SUITE_TOOL_IDS) {
                        PdfSuiteWorkspace(
                            toolId = tool.id,
                            outputProvider = outputProvider,
                            isBusy = isBusy,
                            onBusyChange = { isBusy = it },
                            onToast = { toast = it },
                            initialPdfUri = activeSharedPdfUri,
                            onConsumeInitialPdfUri = { activeSharedPdfUri = null },
                        )
                    } else if (tool.id == "pdf_toolkit") {
                        PdfToolkitWorkspace(
                            pages = pdfPages,
                            overlaysByPageId = pdfOverlays,
                            isBusy = isBusy,
                            onBusyChange = { isBusy = it },
                            onToast = { toast = it },
                            onExportMerged = {
                                scope.launch {
                                    isBusy = true
                                    try {
                                        val selected = pdfPages.filter { it.selected }
                                        if (selected.isEmpty()) {
                                            toast = "Select at least one page first"
                                        } else {
                                            val bytes = PdfToolkitProcessor.exportMergedPdf(selected, pdfOverlays)
                                            val ts = System.currentTimeMillis()
                                            val res = outputProvider.writeBytes("Croply_PDF_Merged_${ts}.pdf", "application/pdf", bytes)
                                            toast = saveToastMessage(res, outputProvider.displayPath)
                                        }
                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                        throw e
                                    } catch (t: Throwable) {
                                        toast = "Merge failed: ${t.message ?: "Error"}"
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            },
                            onExportSplit = {
                                scope.launch {
                                    isBusy = true
                                    try {
                                        val selected = pdfPages.filter { it.selected }
                                        if (selected.isEmpty()) {
                                            toast = "Select at least one page first"
                                        } else {
                                            val parts = PdfToolkitProcessor.exportSplitPdfs(selected, pdfOverlays)
                                            var saved = 0
                                            parts.forEach { (name, bytes) ->
                                                val res = outputProvider.writeBytes(name, "application/pdf", bytes)
                                                if (res is SaveResult.Success) saved++
                                            }
                                            toast = "Saved $saved split PDF(s) to ${outputProvider.displayPath}"
                                        }
                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                        throw e
                                    } catch (t: Throwable) {
                                        toast = "Split failed: ${t.message ?: "Error"}"
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            },
                            onExportPngs = {
                                scope.launch {
                                    isBusy = true
                                    try {
                                        val selected = pdfPages.filter { it.selected }
                                        if (selected.isEmpty()) {
                                            toast = "Select at least one page first"
                                        } else {
                                            val ts = System.currentTimeMillis()
                                            var saved = 0
                                            selected.forEachIndexed { idx, page ->
                                                val bmp = PdfToolkitProcessor.renderPageBitmap(
                                                    ref = page,
                                                    maxEdge = 2000,
                                                    overlays = pdfOverlays[page.id].orEmpty(),
                                                    forPrint = true,
                                                )
                                                try {
                                                    val bytes = ImageIO.encodeClean(bmp, OutputFormat.PNG, quality = 100, cacheDir = context.applicationContext.cacheDir)
                                                    val res = outputProvider.writeBytes("Croply_PDF_p${idx + 1}_${ts}.png", "image/png", bytes)
                                                    if (res is SaveResult.Success) saved++
                                                } finally {
                                                    if (!bmp.isRecycled) bmp.recycle()
                                                }
                                            }
                                            toast = "Exported $saved PNG page(s) to ${outputProvider.displayPath}"
                                        }
                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                        throw e
                                    } catch (t: Throwable) {
                                        toast = "PNG export failed: ${t.message ?: "Error"}"
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            },
                        )
                    } else if (tool.id == "a4_id_print") {
                        // PINNED A4 ID Print layout — page stays STILL while controls scroll below
                        A4IdPrintCanvas(
                            frontBitmap = idFrontBmp,
                            frontPlacement = idFrontPlacement,
                            onFrontPlacementChange = { idFrontPlacement = it },
                            backBitmap = idBackBmp,
                            backPlacement = idBackPlacement,
                            onBackPlacementChange = { idBackPlacement = it },
                            activeMode = a4Mode,
                            onActiveModeChange = { a4Mode = it },
                            pairs = a4Copies,
                            drawCutBorder = a4CutBorder,
                            height = 310.dp,
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    "Blank A4 page (210 × 297 mm). Add Front & Back IDs, pinch to zoom up to 5×, and drag or nudge for millimeter-accurate cyber printing.",
                                    fontSize = 11.sp,
                                    color = palette.secondaryInk,
                                )
                                Spacer(Modifier.height(8.dp))
                                ScrollablePillRow {
                                    GlassPill(
                                        text = if (idFrontBmp == null) "Add Front ID" else "Change Front ID",
                                        onClick = {
                                            a4PickingSide = "front"
                                            layerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        },
                                    )
                                    GlassPill(
                                        text = if (idBackBmp == null) "Add Back ID" else "Change Back ID",
                                        onClick = {
                                            a4PickingSide = "back"
                                            layerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        },
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Text("Save Format", fontSize = 11.sp, color = palette.secondaryInk)
                                Spacer(Modifier.height(4.dp))
                                ScrollablePillRow {
                                    GlassChip("PDF (Exact A4)", a4ExportFormat == "PDF", { a4ExportFormat = "PDF" })
                                    GlassChip("PNG (300 DPI)", a4ExportFormat == "PNG", { a4ExportFormat = "PNG" })
                                    GlassChip("JPEG (300 DPI)", a4ExportFormat == "JPEG", { a4ExportFormat = "JPEG" })
                                }
                                Spacer(Modifier.height(8.dp))
                                Text("Layout & Copies", fontSize = 11.sp, color = palette.secondaryInk)
                                Spacer(Modifier.height(4.dp))
                                ScrollablePillRow {
                                    GlassPill("Top Side-by-Side", onClick = {
                                        idFrontPlacement = IdCardPlacement.DEFAULT_FRONT
                                        idBackPlacement = IdCardPlacement.DEFAULT_BACK
                                    })
                                    GlassPill("Top Stacked", onClick = {
                                        idFrontPlacement = IdCardPlacement.STACKED_FRONT
                                        idBackPlacement = IdCardPlacement.STACKED_BACK
                                    })
                                    GlassChip("1 Pair", a4Copies == 1, { a4Copies = 1 })
                                    GlassChip("2 Pairs", a4Copies == 2, { a4Copies = 2 })
                                    GlassChip("3 Pairs", a4Copies == 3, { a4Copies = 3 })
                                    GlassChip("Cut Border", a4CutBorder, { a4CutBorder = !a4CutBorder })
                                }
                                Spacer(Modifier.height(8.dp))
                                Text("Card Size Presets", fontSize = 11.sp, color = palette.secondaryInk)
                                Spacer(Modifier.height(4.dp))
                                ScrollablePillRow {
                                    GlassPill("Standard (86 mm)", onClick = {
                                        idFrontPlacement = idFrontPlacement.copy(widthNorm = 0.408f)
                                        idBackPlacement = idBackPlacement.copy(widthNorm = 0.408f)
                                    })
                                    GlassPill("1.25× (107 mm)", onClick = {
                                        idFrontPlacement = idFrontPlacement.copy(widthNorm = 0.510f)
                                        idBackPlacement = idBackPlacement.copy(widthNorm = 0.510f)
                                    })
                                    GlassPill("1.5× (128 mm)", onClick = {
                                        idFrontPlacement = idFrontPlacement.copy(widthNorm = 0.610f)
                                        idBackPlacement = idBackPlacement.copy(widthNorm = 0.610f)
                                    })
                                }
                                val activeIsFront = a4Mode == "front"
                                val activeIsBack = a4Mode == "back"
                                if ((activeIsFront && idFrontBmp != null) || (activeIsBack && idBackBmp != null)) {
                                    val cur = if (activeIsFront) idFrontPlacement else idBackPlacement
                                    val updateCur: (IdCardPlacement) -> Unit = { next ->
                                        if (activeIsFront) idFrontPlacement = next else idBackPlacement = next
                                    }
                                    val dxMm = 1f / A4IdPrintRenderer.A4_WIDTH_MM
                                    val dyMm = 1f / A4IdPrintRenderer.A4_HEIGHT_MM
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "${if (activeIsFront) "Front" else "Back"} ID · X: ${(cur.xNorm * 210f).toInt()} mm · Y: ${(cur.yNorm * 297f).toInt()} mm · W: ${(cur.widthNorm * 210f).toInt()} mm · ${cur.rotationDegrees.toInt()}°",
                                        fontSize = 11.sp,
                                        color = palette.primaryInk,
                                    )
                                    Slider(
                                        value = cur.widthNorm,
                                        onValueChange = { updateCur(cur.copy(widthNorm = it)) },
                                        valueRange = 0.10f..0.95f,
                                    )
                                    ScrollablePillRow {
                                        GlassPill("← 1mm", onClick = { updateCur(cur.copy(xNorm = (cur.xNorm - dxMm).coerceIn(0.02f, 0.98f))) })
                                        GlassPill("→ 1mm", onClick = { updateCur(cur.copy(xNorm = (cur.xNorm + dxMm).coerceIn(0.02f, 0.98f))) })
                                        GlassPill("↑ 1mm", onClick = { updateCur(cur.copy(yNorm = (cur.yNorm - dyMm).coerceIn(0.02f, 0.98f))) })
                                        GlassPill("↓ 1mm", onClick = { updateCur(cur.copy(yNorm = (cur.yNorm + dyMm).coerceIn(0.02f, 0.98f))) })
                                        GlassPill("Rotate 90°", onClick = { updateCur(cur.copy(rotationDegrees = (cur.rotationDegrees + 90f) % 360f)) })
                                        GlassPill("Match Size", onClick = {
                                            idFrontPlacement = idFrontPlacement.copy(widthNorm = cur.widthNorm)
                                            idBackPlacement = idBackPlacement.copy(widthNorm = cur.widthNorm)
                                        })
                                        GlassPill("Level Y", onClick = {
                                            idFrontPlacement = idFrontPlacement.copy(yNorm = cur.yNorm)
                                            idBackPlacement = idBackPlacement.copy(yNorm = cur.yNorm)
                                        })
                                    }
                                }
                            }
                        }
                    } else if (tool.id == "layers") {
                        ScrollablePillRow {
                            GlassPill(
                                text = if (selectedUri == null) "Pick Base" else "Change Base",
                                onClick = { singlePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            )
                            GlassPill("Add Layer", accented = true, onClick = {
                                layerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            })
                        }
                        (workingBitmap ?: previewBitmap)?.let { bmp ->
                            ZoomableCompareImageView(
                                editedBitmap = bmp,
                                originalBitmap = previewBitmap,
                                height = 220.dp,
                                contentDescription = "Layers preview",
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                if (layerObjects.isEmpty()) {
                                    Text("Tap 'Add Layer' to place images on top of your canvas.", fontSize = 12.sp, color = palette.secondaryInk)
                                } else {
                                    ScrollablePillRow {
                                        layerObjects.forEachIndexed { idx, obj ->
                                            GlassChip(
                                                label = "${if (obj.visible) "" else "🙈 "}${if (obj.locked) "🔒 " else ""}${obj.name}",
                                                selected = selectedLayerIdx == idx,
                                                onClick = { selectedLayerIdx = idx },
                                            )
                                        }
                                    }
                                    val activeLayer = layerObjects.getOrNull(selectedLayerIdx)
                                    if (activeLayer != null) {
                                        Spacer(Modifier.height(8.dp))
                                        ScrollablePillRow {
                                            GlassChip(if (activeLayer.visible) "Hide" else "Show", !activeLayer.visible, {
                                                layerObjects[selectedLayerIdx] = activeLayer.copy(visible = !activeLayer.visible)
                                            })
                                            GlassChip(if (activeLayer.locked) "Unlock" else "Lock", activeLayer.locked, {
                                                layerObjects[selectedLayerIdx] = activeLayer.copy(locked = !activeLayer.locked)
                                            })
                                            GlassChip("Forward", false, {
                                                if (selectedLayerIdx < layerObjects.lastIndex) {
                                                    val tmp = layerObjects[selectedLayerIdx]
                                                    layerObjects[selectedLayerIdx] = layerObjects[selectedLayerIdx + 1]
                                                    layerObjects[selectedLayerIdx + 1] = tmp
                                                    selectedLayerIdx++
                                                }
                                            })
                                            GlassChip("Back", false, {
                                                if (selectedLayerIdx > 0) {
                                                    val tmp = layerObjects[selectedLayerIdx]
                                                    layerObjects[selectedLayerIdx] = layerObjects[selectedLayerIdx - 1]
                                                    layerObjects[selectedLayerIdx - 1] = tmp
                                                    selectedLayerIdx--
                                                }
                                            })
                                            GlassChip("Duplicate", false, {
                                                val copy = activeLayer.copy(id = "layer_${System.currentTimeMillis()}", name = "${activeLayer.name}*", xNorm = (activeLayer.xNorm + 0.08f).coerceAtMost(0.95f))
                                                layerObjects.add(copy)
                                                selectedLayerIdx = layerObjects.lastIndex
                                            })
                                            GlassChip("Delete", false, {
                                                layerObjects.removeAt(selectedLayerIdx)
                                                selectedLayerIdx = (selectedLayerIdx - 1).coerceAtLeast(if (layerObjects.isEmpty()) -1 else 0)
                                            })
                                        }
                                        if (!activeLayer.locked) {
                                            Text("Opacity: ${(activeLayer.alpha * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                            Slider(value = activeLayer.alpha, onValueChange = { layerObjects[selectedLayerIdx] = activeLayer.copy(alpha = it) }, valueRange = 0.05f..1f)
                                            Text("Size: ${(activeLayer.scale * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                            Slider(value = activeLayer.scale, onValueChange = { layerObjects[selectedLayerIdx] = activeLayer.copy(scale = it) }, valueRange = 0.1f..1.8f)
                                            Text("Rotate: ${activeLayer.rotationDegrees.toInt()}°", fontSize = 11.sp, color = palette.primaryInk)
                                            Slider(value = activeLayer.rotationDegrees, onValueChange = { layerObjects[selectedLayerIdx] = activeLayer.copy(rotationDegrees = it) }, valueRange = -180f..180f)
                                            Text("Horizontal X: ${(activeLayer.xNorm * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                            Slider(value = activeLayer.xNorm, onValueChange = { layerObjects[selectedLayerIdx] = activeLayer.copy(xNorm = it) }, valueRange = 0.05f..0.95f)
                                            Text("Vertical Y: ${(activeLayer.yNorm * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                            Slider(value = activeLayer.yNorm, onValueChange = { layerObjects[selectedLayerIdx] = activeLayer.copy(yNorm = it) }, valueRange = 0.05f..0.95f)
                                        }
                                    }
                                }
                            }
                        }
                    } else if (tool.id == "adjust") {
                        var curveR by remember { mutableFloatStateOf(1f) }
                        var curveG by remember { mutableFloatStateOf(1f) }
                        var curveB by remember { mutableFloatStateOf(1f) }
                        GlassPill(
                            text = if (selectedUri == null) "Pick Image" else "Change Image",
                            onClick = { singlePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        )
                        (workingBitmap ?: previewBitmap)?.let { curveSrc ->
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Text("RGB Curves & Tone", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                Text("Red ${String.format("%.2f", curveR)} · Green ${String.format("%.2f", curveG)} · Blue ${String.format("%.2f", curveB)}", fontSize = 11.sp, color = palette.secondaryInk)
                                Slider(value = curveR, onValueChange = { curveR = it }, valueRange = 0.5f..1.8f)
                                Slider(value = curveG, onValueChange = { curveG = it }, valueRange = 0.5f..1.8f)
                                Slider(value = curveB, onValueChange = { curveB = it }, valueRange = 0.5f..1.8f)
                                GlassPill(
                                    text = "Apply RGB Curves",
                                    accented = true,
                                    enabled = !isBusy,
                                    onClick = {
                                        scope.launch {
                                            isBusy = true
                                            try {
                                                val graded = CreativeStudioProcessors.applyRgbCurvesAndSplitTone(curveSrc, redGain = curveR, greenGain = curveG, blueGain = curveB, midGamma = 1.0f)
                                                workingBitmap = graded
                                                previewBitmap = graded
                                                toast = "RGB curves applied!"
                                            } catch (e: Throwable) {
                                                if (e is kotlinx.coroutines.CancellationException) throw e
                                                toast = "Error: ${e.message ?: "Failed"}"
                                            } finally {
                                                isBusy = false
                                            }
                                        }
                                    },
                                )
                            }
                        }
                        (workingBitmap ?: previewBitmap)?.let { bmp ->
                            CompareImageView(
                                editedBitmap = bmp,
                                originalBitmap = previewBitmap,
                                height = 240.dp,
                                liveColorFilter = liveAdjustColorFilter,
                                vignetteStrength = vignette,
                                contentDescription = "Adjust preview",
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Filters", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                Spacer(Modifier.height(6.dp))
                                ScrollablePillRow {
                                    FilterLibrary.presets.forEach { preset ->
                                        GlassChip(
                                            label = preset.name,
                                            selected = selectedFilter.id == preset.id,
                                            onClick = {
                                                pushAdjustUndo()
                                                selectedFilter = preset
                                            },
                                        )
                                    }
                                }
                            }
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                AdjustSlider("Exposure", exposure, -1f..1f, onStart = { pushAdjustUndo() }) { exposure = it }
                                AdjustSlider("Contrast", contrast, -1f..1f, onStart = { pushAdjustUndo() }) { contrast = it }
                                AdjustSlider("Highlights", highlights, -1f..1f, onStart = { pushAdjustUndo() }) { highlights = it }
                                AdjustSlider("Shadows", shadows, -1f..1f, onStart = { pushAdjustUndo() }) { shadows = it }
                                AdjustSlider("Saturation", saturation, -1f..1f, onStart = { pushAdjustUndo() }) { saturation = it }
                                AdjustSlider("Vibrance", vibrance, -1f..1f, onStart = { pushAdjustUndo() }) { vibrance = it }
                                AdjustSlider("Temperature", temperature, -1f..1f, onStart = { pushAdjustUndo() }) { temperature = it }
                                AdjustSlider("Tint", tint, -1f..1f, onStart = { pushAdjustUndo() }) { tint = it }
                                AdjustSlider("Sharpness", sharpness, 0f..1f, onStart = { pushAdjustUndo() }) { sharpness = it }
                                AdjustSlider("Clarity", clarity, 0f..1f, onStart = { pushAdjustUndo() }) { clarity = it }
                                AdjustSlider("Vignette", vignette, 0f..1f, onStart = { pushAdjustUndo() }) { vignette = it }
                                Spacer(Modifier.height(6.dp))
                                GlassPill("Reset All", onClick = {
                                    pushAdjustUndo()
                                    exposure = 0f; contrast = 0f; highlights = 0f; shadows = 0f
                                    saturation = 0f; vibrance = 0f; temperature = 0f; tint = 0f
                                    sharpness = 0f; clarity = 0f; vignette = 0f
                                    selectedFilter = FilterLibrary.presets.first()
                                })
                            }
                        }
                    } else {
                        // === ALL OTHER TOOLS (zero FlowRow for rock-solid Compose stability) ===
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            when (tool.id) {
                                "collage" -> {
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        Text("1. Choose number of images", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                        Spacer(Modifier.height(8.dp))
                                        ScrollablePillRow {
                                            listOf(2, 3, 4, 5).forEach { count ->
                                                GlassChip("$count", selected = collageCount == count, onClick = {
                                                    collageCount = count
                                                    while (collageBitmaps.size > count) {
                                                        val dropped = collageBitmaps.removeAt(collageBitmaps.lastIndex)
                                                        if (collageUris.size > collageBitmaps.size) collageUris.removeAt(collageUris.lastIndex)
                                                        if (!collageBitmaps.contains(dropped) && !dropped.isRecycled) dropped.recycle()
                                                    }
                                                    while (collageTransforms.size > count) {
                                                        collageTransforms.removeAt(collageTransforms.lastIndex)
                                                    }
                                                    if (selectedCollageCell >= count) selectedCollageCell = (count - 1).coerceAtLeast(0)
                                                })
                                            }
                                            GlassChip("Horizontal", selected = collageOrientation == CollageOrientation.HORIZONTAL, onClick = {
                                                collageOrientation = CollageOrientation.HORIZONTAL
                                            })
                                            GlassChip("Vertical", selected = collageOrientation == CollageOrientation.VERTICAL, onClick = {
                                                collageOrientation = CollageOrientation.VERTICAL
                                            })
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        ScrollablePillRow {
                                            GlassPill(
                                                text = "Select up to $collageCount Images",
                                                onClick = { collagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                                accented = true,
                                            )
                                            if (collageBitmaps.isNotEmpty()) {
                                                GlassPill("Reset Tiles", onClick = {
                                                    for (i in collageTransforms.indices) collageTransforms[i] = CollageCellTransform()
                                                    toast = "Reset tile zoom, pan & rotation"
                                                })
                                            }
                                            if (collageBitmaps.size >= 2) {
                                                GlassPill("Move Left", onClick = {
                                                    val idx = selectedCollageCell.coerceIn(0, collageBitmaps.lastIndex)
                                                    if (idx > 0) {
                                                        val b = collageBitmaps[idx]; collageBitmaps[idx] = collageBitmaps[idx - 1]; collageBitmaps[idx - 1] = b
                                                                    if (collageUris.size > idx) { val u = collageUris[idx]; collageUris[idx] = collageUris[idx - 1]; collageUris[idx - 1] = u }
                                                        if (idx < collageTransforms.size) {
                                                            val tr = collageTransforms[idx]; collageTransforms[idx] = collageTransforms[idx - 1]; collageTransforms[idx - 1] = tr
                                                        }
                                                        selectedCollageCell = idx - 1
                                                    }
                                                })
                                                GlassPill("Move Right", onClick = {
                                                    val idx = selectedCollageCell.coerceIn(0, collageBitmaps.lastIndex)
                                                    if (idx < collageBitmaps.lastIndex) {
                                                        val b = collageBitmaps[idx]; collageBitmaps[idx] = collageBitmaps[idx + 1]; collageBitmaps[idx + 1] = b
                                                                    if (collageUris.size > idx + 1) { val u = collageUris[idx]; collageUris[idx] = collageUris[idx + 1]; collageUris[idx + 1] = u }
                                                        if (idx + 1 < collageTransforms.size) {
                                                            val tr = collageTransforms[idx]; collageTransforms[idx] = collageTransforms[idx + 1]; collageTransforms[idx + 1] = tr
                                                        }
                                                        selectedCollageCell = idx + 1
                                                    }
                                                })
                                            }
                                        }
                                    }
                                }

                                "batch_rename" -> {
                                    GlassPill(
                                        text = if (batchUris.isEmpty()) "Select Images to Rename" else "Change Selection (${batchUris.size})",
                                        onClick = { batchPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                        accented = true,
                                    )
                                }

                                "signature" -> {
                                    Text(
                                        "Draw your signature below — exports as a crisp transparent PNG.",
                                        fontSize = 12.sp,
                                        color = palette.secondaryInk,
                                    )
                                }

                                "compress", "convert" -> {
                                    ScrollablePillRow {
                                        GlassPill("Pick Image", onClick = {
                                            batchUris.clear()
                                            singlePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        })
                                        GlassPill("Pick Batch", onClick = {
                                            batchPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        })
                                    }
                                }

                                "print_sheet" -> {
                                    GlassPill(
                                        text = if (printSheetBmps.isEmpty()) "Select Pages (2–20)" else "Replace Pages (${printSheetBmps.size})",
                                        accented = printSheetBmps.isEmpty(),
                                        onClick = { batchPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                    )
                                }

                                else -> {
                                    GlassPill(
                                        text = if (selectedUri == null) "Pick Image" else "Change Image",
                                        onClick = { singlePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                    )
                                }
                            }

                            when (tool.id) {
                                "collage" -> {
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        Text("Templates", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                        Spacer(Modifier.height(6.dp))
                                        ScrollablePillRow {
                                            availableTemplates.forEach { tpl ->
                                                GlassChip(tpl.name, selected = selectedTemplate.id == tpl.id, onClick = { selectedTemplate = tpl })
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Spacer(Modifier.height(6.dp))
                                        Text("Shape", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                        Spacer(Modifier.height(4.dp))
                                        ScrollablePillRow {
                                            CollageShape.entries.forEach { sh ->
                                                GlassChip(sh.label, selected = collageShape == sh, onClick = { collageShape = sh })
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text("Border gap: ${collageGap.toInt()} px", fontSize = 12.sp, color = palette.secondaryInk)
                                        Slider(value = collageGap, onValueChange = { collageGap = it }, valueRange = 0f..120f)
                                    }
                                    CollageEditorCanvas(
                                        template = selectedTemplate,
                                        bitmaps = collageBitmaps,
                                        transforms = collageTransforms,
                                        gapPx = collageGap,
                                        shape = collageShape,
                                        selectedCellIndex = selectedCollageCell.coerceIn(0, (selectedTemplate.slots.size - 1).coerceAtLeast(0)),
                                        onSelectCell = { selectedCollageCell = it },
                                    )
                                    Text(
                                        "Pinch to zoom (0.5×–4×), drag to pan, and twist with two fingers to freely rotate any tile.",
                                        fontSize = 11.sp,
                                        color = palette.secondaryInk,
                                    )
                                }

                                "cut_merge" -> {
                                    val src = previewBitmap
                                    val shown = if (showMergedCutPreview) workingBitmap else src
                                    if (shown != null) {
                                        if (showMergedCutPreview) {
                                            CompareImageView(
                                                editedBitmap = shown,
                                                originalBitmap = previewBitmap,
                                                height = 260.dp,
                                                contentDescription = "Merged result",
                                            )
                                        } else {
                                            CutMergePreviewCanvas(
                                                bitmap = shown,
                                                direction = cutDirection,
                                                mode = cutMode,
                                                cutStart = cutStart,
                                                cutEnd = cutEnd,
                                                trimStart = trimStart,
                                                trimEnd = trimEnd,
                                                isDraggingSlider = isDraggingCut,
                                                activeCutFocus = activeCutFocus,
                                                manualZoom = cutManualZoom,
                                                manualPanX = cutManualPanX,
                                                manualPanY = cutManualPanY,
                                                onManualTransformChange = { z, px, py ->
                                                    cutManualZoom = z
                                                    cutManualPanX = if (z <= 1.01f) 0f else px
                                                    cutManualPanY = if (z <= 1.01f) 0f else py
                                                },
                                            )
                                        }
                                    }
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        ScrollablePillRow {
                                            GlassChip("Horizontal", cutDirection == CutDirection.HORIZONTAL, { cutDirection = CutDirection.HORIZONTAL; showMergedCutPreview = false })
                                            GlassChip("Vertical", cutDirection == CutDirection.VERTICAL, { cutDirection = CutDirection.VERTICAL; showMergedCutPreview = false })
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        ScrollablePillRow {
                                            GlassChip("Top/Left", cutMode == CutMode.REMOVE_TOP_OR_LEFT, { cutMode = CutMode.REMOVE_TOP_OR_LEFT; showMergedCutPreview = false })
                                            GlassChip("Middle", cutMode == CutMode.REMOVE_MIDDLE, { cutMode = CutMode.REMOVE_MIDDLE; showMergedCutPreview = false })
                                            GlassChip("Bottom/Right", cutMode == CutMode.REMOVE_BOTTOM_OR_RIGHT, { cutMode = CutMode.REMOVE_BOTTOM_OR_RIGHT; showMergedCutPreview = false })
                                            GlassChip("Top+Mid+Bot", cutMode == CutMode.MULTI_CUT, { cutMode = CutMode.MULTI_CUT; showMergedCutPreview = false })
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text("Detail Zoom:", fontSize = 12.sp, color = palette.secondaryInk)
                                            listOf(1f, 2f, 3f).forEach { z ->
                                                GlassChip("${z.toInt()}×", selected = cutManualZoom == z, onClick = { cutManualZoom = z })
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))

                                        if (cutMode == CutMode.MULTI_CUT) {
                                            Text("Cut Top/Left: ${(trimStart * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                            Slider(
                                                value = trimStart,
                                                onValueChange = {
                                                    isDraggingCut = true
                                                    activeCutFocus = it
                                                    trimStart = it.coerceAtMost(cutStart - 0.04f)
                                                    showMergedCutPreview = false
                                                },
                                                onValueChangeFinished = { isDraggingCut = false },
                                                valueRange = 0f..0.35f,
                                            )
                                        }

                                        Text(
                                            when (cutMode) {
                                                CutMode.REMOVE_MIDDLE, CutMode.MULTI_CUT -> "Middle start: ${(cutStart * 100).toInt()}%"
                                                CutMode.REMOVE_TOP_OR_LEFT -> "Cut start (Top/Left): ${(cutStart * 100).toInt()}%"
                                                CutMode.REMOVE_BOTTOM_OR_RIGHT -> "Cut start (Bottom/Right): ${(cutStart * 100).toInt()}%"
                                            },
                                            fontSize = 12.sp,
                                            color = palette.primaryInk,
                                        )
                                        Slider(
                                            value = cutStart,
                                            onValueChange = {
                                                isDraggingCut = true
                                                activeCutFocus = it
                                                val minStart = if (cutMode == CutMode.MULTI_CUT) trimStart + 0.04f else 0.05f
                                                cutStart = it.coerceIn(minStart, cutEnd - 0.04f)
                                                showMergedCutPreview = false
                                            },
                                            onValueChangeFinished = { isDraggingCut = false },
                                            valueRange = 0.05f..0.90f,
                                        )
                                        if (true) {
                                            Text("Middle end: ${(cutEnd * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                            Slider(
                                                value = cutEnd,
                                                onValueChange = {
                                                    isDraggingCut = true
                                                    activeCutFocus = it
                                                    val maxEnd = if (cutMode == CutMode.MULTI_CUT) (1f - trimEnd - 0.04f) else 0.96f
                                                    cutEnd = it.coerceIn(cutStart + 0.04f, maxEnd.coerceAtLeast(cutStart + 0.05f))
                                                    showMergedCutPreview = false
                                                },
                                                onValueChangeFinished = { isDraggingCut = false },
                                                valueRange = 0.10f..0.96f,
                                            )
                                        }

                                        if (cutMode == CutMode.MULTI_CUT) {
                                            Text("Cut Bottom/Right: ${(trimEnd * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                            Slider(
                                                value = trimEnd,
                                                onValueChange = {
                                                    isDraggingCut = true
                                                    activeCutFocus = 1f - it
                                                    trimEnd = it.coerceAtMost(1f - cutEnd - 0.04f)
                                                    showMergedCutPreview = false
                                                },
                                                onValueChangeFinished = { isDraggingCut = false },
                                                valueRange = 0f..0.35f,
                                            )
                                        }

                                        Spacer(Modifier.height(6.dp))
                                        ScrollablePillRow {
                                            GlassPill("Preview Merge", onClick = {
                                                val s = previewBitmap ?: return@GlassPill
                                                scope.launch {
                                                    try {
                                                        pushBitmapUndo(workingBitmap)
                                                        workingBitmap = CutAndMerge.apply(
                                                            source = s,
                                                            direction = cutDirection,
                                                            mode = cutMode,
                                                            cutPos1 = cutStart,
                                                            cutPos2 = cutEnd,
                                                            trimStart = trimStart,
                                                            trimEnd = trimEnd,
                                                        )
                                                        showMergedCutPreview = true
                                                    } catch (e: Throwable) {
                                                        if (e is kotlinx.coroutines.CancellationException) throw e
                                                        toast = "Error: ${e.message ?: "Failed"}"
                                                    }
                                                }
                                            }, accented = true)
                                            if (showMergedCutPreview) {
                                                GlassPill("Edit Lines", onClick = { showMergedCutPreview = false })
                                            }
                                            GlassPill("Landscape", onClick = {
                                                val bmp = workingBitmap ?: previewBitmap ?: return@GlassPill
                                                scope.launch {
                                                    try {
                                                        if (bmp.height > bmp.width) {
                                                            pushBitmapUndo(bmp)
                                                            val rot = TransformProcessor.rotate(bmp, 90f)
                                                            workingBitmap = rot
                                                            previewBitmap = rot
                                                            toast = "Rotated to Landscape"
                                                        } else {
                                                            toast = "Already Landscape"
                                                        }
                                                    } catch (e: Throwable) {
                                                        if (e is kotlinx.coroutines.CancellationException) throw e
                                                        toast = "Error: ${e.message ?: "Rotate failed"}"
                                                    }
                                                }
                                            })
                                            GlassPill("Portrait", onClick = {
                                                val bmp = workingBitmap ?: previewBitmap ?: return@GlassPill
                                                scope.launch {
                                                    try {
                                                        if (bmp.width > bmp.height) {
                                                            pushBitmapUndo(bmp)
                                                            val rot = TransformProcessor.rotate(bmp, 90f)
                                                            workingBitmap = rot
                                                            previewBitmap = rot
                                                            toast = "Rotated to Portrait"
                                                        } else {
                                                            toast = "Already Portrait"
                                                        }
                                                    } catch (e: Throwable) {
                                                        if (e is kotlinx.coroutines.CancellationException) throw e
                                                        toast = "Error: ${e.message ?: "Rotate failed"}"
                                                    }
                                                }
                                            })
                                        }
                                    }
                                }

                                "text_eraser", "text_blur", "text_highlight" -> {
                                    val isEraser = tool.id == "text_eraser"
                                    val isHighlight = tool.id == "text_highlight"
                                    val highlightColors = remember {
                                        listOf(
                                            "Lemon" to AndroidColor.argb(125, 255, 241, 118),
                                            "Sky" to AndroidColor.argb(120, 79, 195, 247),
                                            "Mint" to AndroidColor.argb(120, 129, 199, 132),
                                            "Pink" to AndroidColor.argb(120, 244, 143, 177),
                                        )
                                    }
                                    val selectedHighlightInt = highlightColors.firstOrNull { it.first == highlightColorName }?.second ?: AndroidColor.argb(125, 255, 241, 118)
                                    val baseBmp = workingBitmap ?: previewBitmap
                                    if (baseBmp != null) {
                                        if (!autoDetectText) {
                                            ZoomableBrushCanvas(
                                                bitmap = baseBmp,
                                                strokes = manualStrokes,
                                                brushRadiusNorm = brushRadiusNorm,
                                                strokeOverlayColor = when {
                                                    isEraser -> Color(0x88FF5252)
                                                    isHighlight -> Color(selectedHighlightInt)
                                                    else -> Color(0x8840C4FF)
                                                },
                                            )
                                        } else {
                                            ZoomableCompareImageView(
                                                editedBitmap = baseBmp,
                                                originalBitmap = previewBitmap,
                                                height = 260.dp,
                                                contentDescription = tool.name,
                                            )
                                        }
                                    }
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        ScrollablePillRow {
                                            GlassChip("Auto OCR", autoDetectText, { autoDetectText = true })
                                            GlassChip("Manual Brush + Zoom", !autoDetectText, { autoDetectText = false })
                                        }
                                        if (isEraser && autoDetectText) {
                                            Spacer(Modifier.height(8.dp))
                                            OutlinedTextField(
                                                value = eraseKeyword,
                                                onValueChange = { eraseKeyword = it },
                                                modifier = Modifier.fillMaxWidth(),
                                                label = { Text("Erase specific text (optional)") },
                                                placeholder = { Text("Type word to erase only that text") },
                                                singleLine = true,
                                            )
                                        }
                                        if (!isEraser && !isHighlight && autoDetectText) {
                                            Spacer(Modifier.height(8.dp))
                                            OutlinedTextField(
                                                value = blurKeyword,
                                                onValueChange = { blurKeyword = it },
                                                modifier = Modifier.fillMaxWidth(),
                                                label = { Text("Blur specific keyword(s) (optional)") },
                                                placeholder = { Text("e.g. password, phone, email") },
                                                singleLine = true,
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            GlassPill(
                                                text = "Auto-Redact Sensitive (Phone/Email/ID)",
                                                accented = true,
                                                enabled = (workingBitmap ?: previewBitmap) != null && !isBusy,
                                                onClick = {
                                                    val src = workingBitmap ?: previewBitmap ?: return@GlassPill
                                                    scope.launch {
                                                        isBusy = true
                                                        val ocr = OcrEngine()
                                                        try {
                                                            val res = ocr.recognize(src)
                                                            val tokens = SensitiveRedactor.findSensitiveTokens(
                                                                text = res.fullText,
                                                                redactPhones = true,
                                                                redactEmails = true,
                                                                redactIdsAndCards = true,
                                                                redactMpesaRefs = true,
                                                                customKeywords = blurKeyword,
                                                            )
                                                            if (tokens.isEmpty()) {
                                                                toast = "No sensitive phone, email, ID, or ref tokens detected"
                                                            } else {
                                                                pushBitmapUndo(src)
                                                                var current = src
                                                                var hits = 0
                                                                for (tok in tokens) {
                                                                    if (TextPrivacyProcessor.findKeywordRects(res.blocks, tok).isNotEmpty()) {
                                                                        val next = TextPrivacyProcessor.blurByKeyword(current, res.blocks, tok)
                                                                        if (current !== src && current !== next && !current.isRecycled) current.recycle()
                                                                        current = next
                                                                        hits++
                                                                    }
                                                                }
                                                                workingBitmap = current
                                                                toast = "Redacted $hits sensitive token(s)"
                                                            }
                                                        } catch (e: kotlinx.coroutines.CancellationException) {
                                                            throw e
                                                        } catch (t: Throwable) {
                                                            toast = "Auto-redact failed: ${t.message ?: "Error"}"
                                                        } finally {
                                                            runCatching { ocr.close() }
                                                            isBusy = false
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                        if (isHighlight) {
                                            Spacer(Modifier.height(8.dp))
                                            if (autoDetectText) {
                                                OutlinedTextField(
                                                    highlightKeyword,
                                                    { highlightKeyword = it },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    label = { Text("Keyword filter (optional)") },
                                                    singleLine = true,
                                                )
                                                Spacer(Modifier.height(8.dp))
                                            }
                                            ScrollablePillRow {
                                                highlightColors.forEach { (name, _) ->
                                                    GlassChip(name, highlightColorName == name, { highlightColorName = name })
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        if (!autoDetectText) {
                                            Text("Brush size", fontSize = 12.sp, color = palette.primaryInk)
                                            Slider(value = brushRadiusNorm, onValueChange = { brushRadiusNorm = it }, valueRange = 0.012f..0.09f)
                                            ScrollablePillRow {
                                                GlassPill("Clear", onClick = { manualStrokes.clear() })
                                                GlassPill(
                                                    text = when {
                                                        isEraser -> "Apply Erase"
                                                        isHighlight -> "Apply Highlight"
                                                        else -> "Apply Blur"
                                                    },
                                                    accented = true,
                                                    onClick = {
                                                        val src = workingBitmap ?: previewBitmap ?: return@GlassPill
                                                        if (manualStrokes.isEmpty()) {
                                                            toast = "Paint over the area first"
                                                            return@GlassPill
                                                        }
                                                        scope.launch {
                                                            isBusy = true
                                                            try {
                                                                pushBitmapUndo(src)
                                                                workingBitmap = when {
                                                                    isEraser -> TextPrivacyProcessor.eraseBrushStrokes(src, manualStrokes.toList())
                                                                    isHighlight -> TextPrivacyProcessor.highlightBrushStrokes(src, manualStrokes.toList(), selectedHighlightInt)
                                                                    else -> TextPrivacyProcessor.blurBrushStrokes(src, manualStrokes.toList())
                                                                }
                                                                manualStrokes.clear()
                                                                toast = when {
                                                                    isEraser -> "Erased painted region"
                                                                    isHighlight -> "Highlighted painted region"
                                                                    else -> "Blurred painted region"
                                                                }
                                                            } catch (e: Throwable) {
                                                                if (e is kotlinx.coroutines.CancellationException) throw e
                                                                toast = "Error: ${e.message ?: "Failed"}"
                                                            } finally {
                                                                isBusy = false
                                                            }
                                                        }
                                                    },
                                                )
                                            }
                                        } else {
                                            GlassPill(
                                                text = when {
                                                    isEraser -> "Auto-Detect & Erase"
                                                    isHighlight -> "Auto-Detect & Highlight"
                                                    else -> "Auto-Detect & Blur"
                                                },
                                                accented = true,
                                                onClick = {
                                                    val src = workingBitmap ?: previewBitmap ?: return@GlassPill
                                                    scope.launch {
                                                        isBusy = true
                                                        val ocr = OcrEngine()
                                                        try {
                                                            val res = ocr.recognize(src)
                                                            val rects = res.blocks.mapNotNull { it.boundingBox }
                                                            if (rects.isEmpty()) {
                                                                toast = "No text detected — try Manual Brush"
                                                            } else {
                                                                val activeKw = when {
                                                                    isEraser -> eraseKeyword.trim()
                                                                    isHighlight -> highlightKeyword.trim()
                                                                    else -> blurKeyword.trim()
                                                                }
                                                                val kwMatched = activeKw.isEmpty() || TextPrivacyProcessor.findKeywordRects(res.blocks, activeKw).isNotEmpty()
                                                                if (!kwMatched) {
                                                                    toast = "No match found for '$activeKw'"
                                                                } else {
                                                                    pushBitmapUndo(src)
                                                                    workingBitmap = when {
                                                                        isEraser -> if (activeKw.isNotEmpty()) {
                                                                            TextPrivacyProcessor.eraseByKeyword(src, res.blocks, activeKw)
                                                                        } else {
                                                                            TextPrivacyProcessor.eraseRegions(src, rects)
                                                                        }
                                                                        isHighlight -> TextPrivacyProcessor.highlightRegions(src, res.blocks, activeKw, selectedHighlightInt)
                                                                        else -> if (activeKw.isNotEmpty()) {
                                                                            TextPrivacyProcessor.blurByKeyword(src, res.blocks, activeKw)
                                                                        } else {
                                                                            TextPrivacyProcessor.blurRegions(src, rects)
                                                                        }
                                                                    }
                                                                    toast = if (activeKw.isNotEmpty()) {
                                                                        "${when { isEraser -> "Erased"; isHighlight -> "Highlighted"; else -> "Blurred" }} '$activeKw'"
                                                                    } else {
                                                                        "${when { isEraser -> "Erased"; isHighlight -> "Highlighted"; else -> "Blurred" }} ${rects.size} text blocks"
                                                                    }
                                                                }
                                                            }
                                                        } catch (e: Throwable) {
                                                            if (e is kotlinx.coroutines.CancellationException) throw e
                                                            toast = "OCR error: ${e.message ?: "Try Manual Brush"}"
                                                        } finally {
                                                            ocr.close()
                                                            isBusy = false
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                        if (workingBitmap !== previewBitmap && previewBitmap != null) {
                                            Spacer(Modifier.height(8.dp))
                                            GlassPill("Reset Original", onClick = {
                                                pushBitmapUndo(workingBitmap)
                                                workingBitmap = previewBitmap
                                                manualStrokes.clear()
                                            })
                                        }
                                    }
                                }

                                "crop_rotate" -> {
                                    previewBitmap?.let { trimSrc ->
                                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                                            Text("Auto-Trim Solid Borders", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                            Spacer(Modifier.height(4.dp))
                                            GlassPill(
                                                text = "Auto-Trim White/Black Margins",
                                                accented = false,
                                                enabled = !isBusy,
                                                onClick = {
                                                    scope.launch {
                                                        isBusy = true
                                                        try {
                                                            val trimmed = CreativeStudioProcessors.autoTrimSolidBorders(trimSrc)
                                                            workingBitmap = trimmed
                                                            previewBitmap = trimmed
                                                            rotatedCropSource = trimmed
                                                            toast = "Borders trimmed (${trimmed.width}×${trimmed.height})"
                                                        } catch (e: Throwable) {
                                                            if (e is kotlinx.coroutines.CancellationException) throw e
                                                            toast = "Trim failed: ${e.message ?: "Error"}"
                                                        } finally {
                                                            isBusy = false
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                    }
                                    val targetRatio = if (passportMode) {
                                        selectedPassport.widthPx300Dpi.toFloat() / selectedPassport.heightPx300Dpi.coerceAtLeast(1)
                                    } else {
                                        selectedRatio.second
                                    }
                                    (rotatedCropSource ?: previewBitmap)?.let { bmp ->
                                        if (cropSubMode == "distort" || cropSubMode == "free") {
                                            DistortFreeCropCanvas(
                                                bitmap = bmp,
                                                isDistortMode = cropSubMode == "distort",
                                                tl = distTl,
                                                tr = distTr,
                                                br = distBr,
                                                bl = distBl,
                                                onCornersChange = { a, b, c, d -> distTl = a; distTr = b; distBr = c; distBl = d },
                                                freeLeft = freeLeft,
                                                freeTop = freeTop,
                                                freeRight = freeRight,
                                                freeBottom = freeBottom,
                                                onFreeRectChange = { l, t, r, b -> freeLeft = l; freeTop = t; freeRight = r; freeBottom = b },
                                            )
                                        } else {
                                            CropZoomCanvas(
                                                bitmap = bmp,
                                                targetAspectRatio = targetRatio,
                                                fitMode = fitToRatioMode,
                                                zoom = cropZoom,
                                                panXNorm = cropPanX,
                                                panYNorm = cropPanY,
                                                onTransformChange = { z, px, py ->
                                                    cropZoom = z
                                                    cropPanX = px
                                                    cropPanY = py
                                                },
                                            )
                                        }
                                    }
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        ScrollablePillRow {
                                            GlassChip("Standard", cropSubMode == "standard", { cropSubMode = "standard" })
                                            GlassChip("Distort (4-Corner)", cropSubMode == "distort", { cropSubMode = "distort"; passportMode = false })
                                            GlassChip("Free Edit", cropSubMode == "free", { cropSubMode = "free"; passportMode = false })
                                            GlassChip("Fit to ratio", fitToRatioMode, {
                                                pushCropUndo()
                                                cropSubMode = "standard"
                                                fitToRatioMode = !fitToRatioMode
                                            })
                                            GlassChip("Passport Size", passportMode, {
                                                pushCropUndo()
                                                cropSubMode = "standard"
                                                passportMode = !passportMode
                                            })
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        ScrollablePillRow {
                                            GlassPill("Rotate 90°", onClick = {
                                                pushCropUndo()
                                                rotationBase = (rotationBase + 90f) % 360f
                                            })
                                            GlassPill("Reset", onClick = {
                                                pushCropUndo()
                                                rotationBase = 0f
                                                rotationFine = 0f
                                                cropZoom = 1f
                                                cropPanX = 0f
                                                cropPanY = 0f
                                            })
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text("Straighten angle: ${"%.1f".format(rotationFine)}°", fontSize = 12.sp, color = palette.primaryInk)
                                        Slider(
                                            value = rotationFine,
                                            onValueChange = { rotationFine = it },
                                            onValueChangeFinished = { pushCropUndo() },
                                            valueRange = -90f..90f,
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        if (passportMode) {
                                            Text("Preset: ${selectedPassport.widthPx300Dpi}×${selectedPassport.heightPx300Dpi} px (300 DPI)", fontSize = 12.sp, color = palette.accentSky)
                                            Spacer(Modifier.height(6.dp))
                                            ScrollablePillRow {
                                                ToolCatalog.passportPresets.forEach { p ->
                                                    GlassChip(p.label, selectedPassport.id == p.id, { selectedPassport = p })
                                                }
                                            }
                                        } else {
                                            Text("Aspect ratio:", fontSize = 12.sp, color = palette.primaryInk)
                                            Spacer(Modifier.height(6.dp))
                                            ScrollablePillRow {
                                                ToolCatalog.aspectRatios.forEach { r ->
                                                    GlassChip(r.first, selectedRatio.first == r.first, { selectedRatio = r })
                                                }
                                            }
                                        }
                                    }
                                }

                                "batch_rename" -> {
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        ScrollablePillRow {
                                            GlassChip("Prefix+Seq", renameMode == RenamePatternMode.PREFIX_SEQUENCE, { renameMode = RenamePatternMode.PREFIX_SEQUENCE })
                                            GlassChip("Orig+Suffix", renameMode == RenamePatternMode.ORIGINAL_SUFFIX, { renameMode = RenamePatternMode.ORIGINAL_SUFFIX })
                                            GlassChip("Date+Seq", renameMode == RenamePatternMode.DATE_SEQUENCE, { renameMode = RenamePatternMode.DATE_SEQUENCE })
                                            GlassChip("Regex", renameMode == RenamePatternMode.REGEX_REPLACE, { renameMode = RenamePatternMode.REGEX_REPLACE })
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        when (renameMode) {
                                            RenamePatternMode.PREFIX_SEQUENCE -> OutlinedTextField(renamePrefix, { renamePrefix = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Prefix") }, singleLine = true)
                                            RenamePatternMode.ORIGINAL_SUFFIX -> OutlinedTextField(renameSuffix, { renameSuffix = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Suffix") }, singleLine = true)
                                            RenamePatternMode.DATE_SEQUENCE -> OutlinedTextField(renameDate, { renameDate = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Date stamp") }, singleLine = true)
                                            RenamePatternMode.REGEX_REPLACE -> {
                                                OutlinedTextField(renameRegex, { renameRegex = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Find regex") }, singleLine = true)
                                                Spacer(Modifier.height(6.dp))
                                                OutlinedTextField(renameReplacement, { renameReplacement = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Replace with") }, singleLine = true)
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        ScrollablePillRow {
                                            CaseMode.entries.forEach { c -> GlassChip(c.name, renameCase == c, { renameCase = c }) }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        ScrollablePillRow {
                                            ConflictPolicy.entries.forEach { p -> GlassChip(p.name, renameConflict == p, { renameConflict = p }) }
                                        }
                                        if (batchUris.isNotEmpty()) {
                                            Spacer(Modifier.height(10.dp))
                                            val plan = BatchRenamePlanner.plan(
                                                originalNames = batchUris.map { it.second },
                                                existingNames = emptySet(),
                                                config = BatchRenameConfig(
                                                    mode = renameMode,
                                                    prefix = renamePrefix,
                                                    suffix = renameSuffix,
                                                    dateStamp = renameDate,
                                                    regexPattern = renameRegex,
                                                    regexReplacement = renameReplacement,
                                                    caseMode = renameCase,
                                                    conflictPolicy = renameConflict,
                                                ),
                                            )
                                            plan.take(10).forEach { e ->
                                                Text("${e.originalName} → ${e.resolvedName}", fontSize = 12.sp, color = palette.primaryInk)
                                            }
                                        }
                                        if (batchStatus.isNotEmpty()) {
                                            Spacer(Modifier.height(6.dp))
                                            Text(batchStatus, fontSize = 12.sp, color = palette.accentSky)
                                        }
                                    }
                                }

                                "shadow_removal" -> {
                                    (workingBitmap ?: previewBitmap)?.let { bmp ->
                                        ZoomableCompareImageView(
                                            editedBitmap = bmp,
                                            originalBitmap = previewBitmap,
                                            height = 250.dp,
                                            contentDescription = "Shadow removal preview",
                                        )
                                    }
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        Text("Shadow removal strength: ${(shadowStrength * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                        Slider(value = shadowStrength, onValueChange = { shadowStrength = it }, valueRange = 0.0f..1.5f)
                                        Spacer(Modifier.height(6.dp))
                                        ScrollablePillRow {
                                            GlassPill("Remove Shadows", accented = true, onClick = {
                                                val src = previewBitmap ?: return@GlassPill
                                                scope.launch {
                                                    isBusy = true
                                                    try {
                                                        pushBitmapUndo(workingBitmap)
                                                        workingBitmap = ShadowRemovalProcessor.removeShadows(src, strength = shadowStrength)
                                                        toast = "Shadows removed — hold preview to compare"
                                                    } catch (e: Throwable) {
                                                        if (e is kotlinx.coroutines.CancellationException) throw e
                                                        toast = "Error: ${e.message ?: "Failed"}"
                                                    } finally {
                                                        isBusy = false
                                                    }
                                                }
                                            })
                                            if (workingBitmap !== previewBitmap && previewBitmap != null) {
                                                GlassPill("Reset", onClick = { workingBitmap = previewBitmap })
                                            }
                                        }
                                    }
                                }

                                "signature" -> {
                                    val sigColors = remember {
                                        listOf(
                                            "Black" to AndroidColor.BLACK,
                                            "Blue" to AndroidColor.rgb(21, 76, 178),
                                            "Red" to AndroidColor.rgb(198, 40, 40),
                                        )
                                    }
                                    val activeInk = sigColors.firstOrNull { it.first == sigColorName }?.second ?: AndroidColor.BLACK
                                    ScrollablePillRow {
                                        GlassChip("Draw Signature", !sigPlaceMode, { sigPlaceMode = false })
                                        GlassChip("Place on Image", sigPlaceMode, { sigPlaceMode = true })
                                    }
                                    if (!sigPlaceMode) {
                                        SignatureCanvas(
                                            strokes = sigStrokes,
                                            inkColorArgb = activeInk,
                                            strokeWidthPx = sigWidth,
                                            opacity = sigAlpha,
                                        )
                                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                                            ScrollablePillRow {
                                                sigColors.forEach { (name, _) ->
                                                    GlassChip(name, sigColorName == name, { sigColorName = name })
                                                }
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text("Stroke width: ${sigWidth.toInt()} px", fontSize = 12.sp, color = palette.primaryInk)
                                            Slider(value = sigWidth, onValueChange = { sigWidth = it }, valueRange = 1f..42f)
                                            Text("Signature opacity: ${(sigAlpha * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                            Slider(value = sigAlpha, onValueChange = { sigAlpha = it }, valueRange = 0.25f..1f)
                                            ScrollablePillRow {
                                                GlassPill("Undo Stroke", onClick = {
                                                    if (sigStrokes.isNotEmpty()) sigStrokes.removeAt(sigStrokes.lastIndex)
                                                })
                                                GlassPill("Clear", onClick = { sigStrokes.clear() })
                                                if (sigStrokes.isNotEmpty()) {
                                                    GlassPill("Use on Image", accented = true, onClick = {
                                                        scope.launch {
                                                            val rendered = SignatureRenderer.renderTransparent(sigStrokes.toList(), opacity = sigAlpha)
                                                            sigLayer = LayerObject("sig_${System.currentTimeMillis()}", "Signature", rendered, scale = 0.45f)
                                                            sigPlaceMode = true
                                                            toast = "Pick an image to place your signature"
                                                        }
                                                    })
                                                }
                                            }
                                        }
                                    } else {
                                        (sigPreviewBmp ?: previewBitmap)?.let { bmp ->
                                            ZoomableCompareImageView(
                                                editedBitmap = bmp,
                                                originalBitmap = previewBitmap,
                                                height = 240.dp,
                                                contentDescription = "Signed image preview",
                                            )
                                        }
                                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                                            ScrollablePillRow {
                                                GlassPill(if (previewBitmap == null) "Pick Target Image" else "Change Target", onClick = {
                                                    singlePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                                })
                                                GlassPill("Import Signature PNG", accented = true, onClick = {
                                                    layerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                                })
                                            }
                                            val sg = sigLayer
                                            if (sg != null) {
                                                Spacer(Modifier.height(8.dp))
                                                Text("Size: ${(sg.scale * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = sg.scale, onValueChange = { sigLayer = sg.copy(scale = it) }, valueRange = 0.1f..1.4f)
                                                Text("Rotate: ${sg.rotationDegrees.toInt()}°", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = sg.rotationDegrees, onValueChange = { sigLayer = sg.copy(rotationDegrees = it) }, valueRange = -180f..180f)
                                                Text("Opacity: ${(sg.alpha * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = sg.alpha, onValueChange = { sigLayer = sg.copy(alpha = it) }, valueRange = 0.1f..1f)
                                                Text("Horizontal X: ${(sg.xNorm * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = sg.xNorm, onValueChange = { sigLayer = sg.copy(xNorm = it) }, valueRange = 0.05f..0.95f)
                                                Text("Vertical Y: ${(sg.yNorm * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = sg.yNorm, onValueChange = { sigLayer = sg.copy(yNorm = it) }, valueRange = 0.05f..0.95f)
                                            }
                                        }
                                    }
                                }

                                "layers" -> {
                                    (workingBitmap ?: previewBitmap)?.let { bmp ->
                                        val latestLayerIdx by rememberUpdatedState(selectedLayerIdx)
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(250.dp)
                                                .clip(RoundedCornerShape(18.dp))
                                                .background(Color(0xFF101318))
                                                .pointerInput(layerObjects.size) {
                                                    detectTransformGestures { _, pan, zoomChange, rotChange ->
                                                        val idx = latestLayerIdx
                                                        val cur = layerObjects.getOrNull(idx) ?: return@detectTransformGestures
                                                        if (cur.locked) return@detectTransformGestures
                                                        val w = size.width.toFloat().coerceAtLeast(1f)
                                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                                        layerObjects[idx] = cur.copy(
                                                            xNorm = (cur.xNorm + pan.x / w).coerceIn(0.05f, 0.95f),
                                                            yNorm = (cur.yNorm + pan.y / h).coerceIn(0.05f, 0.95f),
                                                            scale = (cur.scale * zoomChange).coerceIn(0.1f, 2.2f),
                                                            rotationDegrees = (cur.rotationDegrees + rotChange),
                                                        )
                                                    }
                                                },
                                        ) {
                                            val layerImgBmp = remember(bmp) { bmp.asImageBitmap() }
                                            Image(
                                                bitmap = layerImgBmp,
                                                contentDescription = "Layers preview",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                        Text(
                                            "Drag, pinch-zoom, or twist with two fingers to adjust the selected layer directly.",
                                            fontSize = 11.sp,
                                            color = palette.secondaryInk,
                                        )
                                    }
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        ScrollablePillRow {
                                            GlassPill("Add Image Layer", accented = true, onClick = {
                                                layerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            })
                                            GlassPill("Render Preview", onClick = {
                                                scope.launch {
                                                    isBusy = true
                                                    try {
                                                        workingBitmap = LayersRenderer.composite(previewBitmap, layerObjects.toList())
                                                        toast = "Updated composite preview"
                                                    } catch (e: Throwable) {
                                                        if (e is kotlinx.coroutines.CancellationException) throw e
                                                        toast = "Error: ${e.message ?: "Failed"}"
                                                    } finally {
                                                        isBusy = false
                                                    }
                                                }
                                            })
                                        }
                                        if (layerObjects.isNotEmpty()) {
                                            Spacer(Modifier.height(8.dp))
                                            ScrollablePillRow {
                                                layerObjects.forEachIndexed { idx, obj ->
                                                    GlassChip(
                                                        label = "${if (obj.visible) "" else "🙈 "}${if (obj.locked) "🔒 " else ""}${obj.name}",
                                                        selected = selectedLayerIdx == idx,
                                                        onClick = { selectedLayerIdx = idx },
                                                    )
                                                }
                                            }
                                        }
                                        val activeLayer = layerObjects.getOrNull(selectedLayerIdx)
                                        if (activeLayer != null) {
                                            Spacer(Modifier.height(8.dp))
                                            ScrollablePillRow {
                                                GlassChip(if (activeLayer.visible) "Hide" else "Show", !activeLayer.visible, {
                                                    layerObjects[selectedLayerIdx] = activeLayer.copy(visible = !activeLayer.visible)
                                                })
                                                GlassChip(if (activeLayer.locked) "Unlock" else "Lock", activeLayer.locked, {
                                                    layerObjects[selectedLayerIdx] = activeLayer.copy(locked = !activeLayer.locked)
                                                })
                                                GlassChip("Forward", false, {
                                                    if (selectedLayerIdx < layerObjects.lastIndex) {
                                                        val tmp = layerObjects[selectedLayerIdx]
                                                        layerObjects[selectedLayerIdx] = layerObjects[selectedLayerIdx + 1]
                                                        layerObjects[selectedLayerIdx + 1] = tmp
                                                        selectedLayerIdx++
                                                    }
                                                })
                                                GlassChip("Back", false, {
                                                    if (selectedLayerIdx > 0) {
                                                        val tmp = layerObjects[selectedLayerIdx]
                                                        layerObjects[selectedLayerIdx] = layerObjects[selectedLayerIdx - 1]
                                                        layerObjects[selectedLayerIdx - 1] = tmp
                                                        selectedLayerIdx--
                                                    }
                                                })
                                                GlassChip("Duplicate", false, {
                                                    val copy = activeLayer.copy(id = "layer_${System.currentTimeMillis()}", name = "${activeLayer.name}*", xNorm = (activeLayer.xNorm + 0.08f).coerceAtMost(0.95f))
                                                    layerObjects.add(copy)
                                                    selectedLayerIdx = layerObjects.lastIndex
                                                })
                                                GlassChip("Delete", false, {
                                                    layerObjects.removeAt(selectedLayerIdx)
                                                    selectedLayerIdx = (selectedLayerIdx - 1).coerceAtLeast(if (layerObjects.isEmpty()) -1 else 0)
                                                })
                                            }
                                            if (!activeLayer.locked) {
                                                Text("Opacity: ${(activeLayer.alpha * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = activeLayer.alpha, onValueChange = { layerObjects[selectedLayerIdx] = activeLayer.copy(alpha = it) }, valueRange = 0.05f..1f)
                                                Text("Size: ${(activeLayer.scale * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = activeLayer.scale, onValueChange = { layerObjects[selectedLayerIdx] = activeLayer.copy(scale = it) }, valueRange = 0.1f..1.8f)
                                                Text("Rotate: ${activeLayer.rotationDegrees.toInt()}°", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = activeLayer.rotationDegrees, onValueChange = { layerObjects[selectedLayerIdx] = activeLayer.copy(rotationDegrees = it) }, valueRange = -180f..180f)
                                                Text("X: ${(activeLayer.xNorm * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = activeLayer.xNorm, onValueChange = { layerObjects[selectedLayerIdx] = activeLayer.copy(xNorm = it) }, valueRange = 0.05f..0.95f)
                                                Text("Y: ${(activeLayer.yNorm * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = activeLayer.yNorm, onValueChange = { layerObjects[selectedLayerIdx] = activeLayer.copy(yNorm = it) }, valueRange = 0.05f..0.95f)
                                            }
                                        }
                                    }
                                }

                                "draw" -> {
                                    val drawColors = remember {
                                        listOf(
                                            "Red" to AndroidColor.rgb(229, 57, 53),
                                            "Sky" to AndroidColor.rgb(56, 189, 248),
                                            "Gold" to AndroidColor.rgb(251, 191, 36),
                                            "Emerald" to AndroidColor.rgb(16, 185, 129),
                                            "Black" to AndroidColor.BLACK,
                                            "White" to AndroidColor.WHITE,
                                        )
                                    }
                                    val activeDrawColor = drawColors.firstOrNull { it.first == drawColorName }?.second ?: AndroidColor.rgb(229, 57, 53)
                                    val activeStickerColor = drawColors.firstOrNull { it.first == drawStickerColorName }?.second ?: AndroidColor.WHITE
                                    ScrollablePillRow {
                                        GlassChip("Freehand Draw", drawSubTab == "freehand", { drawSubTab = "freehand" })
                                        GlassChip("Transparent Brush", drawSubTab == "eraser", { drawSubTab = "eraser" })
                                        GlassChip("Text Sticker", drawSubTab == "sticker", { drawSubTab = "sticker" })
                                    }
                                    (workingBitmap ?: previewBitmap)?.let { bmp ->
                                        DrawImageCanvas(
                                            bitmap = bmp,
                                            strokes = drawStrokes,
                                            activeColorArgb = activeDrawColor,
                                            activeWidthNorm = drawWidth,
                                            activeAlpha = drawAlpha,
                                            activeIsEraser = drawSubTab == "eraser",
                                            height = 270.dp,
                                            textSticker = drawSticker.copy(text = drawStickerText, colorArgb = activeStickerColor),
                                            textStickerMode = drawSubTab == "sticker",
                                            onTextStickerChange = { updated -> drawSticker = updated },
                                        )
                                    }
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        if (drawSubTab == "sticker") {
                                            OutlinedTextField(
                                                value = drawStickerText,
                                                onValueChange = {
                                                    drawStickerText = it
                                                    drawSticker = drawSticker.copy(text = it, colorArgb = activeStickerColor)
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                label = { Text("Text sticker") },
                                                placeholder = { Text("Type text, then drag/pinch/rotate on image") },
                                                singleLine = true,
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            ScrollablePillRow {
                                                drawColors.forEach { (name, col) ->
                                                    GlassChip(name, drawStickerColorName == name, {
                                                        drawStickerColorName = name
                                                        drawSticker = drawSticker.copy(colorArgb = col)
                                                    })
                                                }
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text("Drag to move, pinch to zoom, twist with two fingers to rotate.", fontSize = 11.sp, color = palette.secondaryInk)
                                            Spacer(Modifier.height(6.dp))
                                            ScrollablePillRow {
                                                GlassPill("Reset Sticker", onClick = {
                                                    drawSticker = TextStickerSpec(text = drawStickerText, colorArgb = activeStickerColor)
                                                })
                                                GlassPill("Clear Sticker", onClick = {
                                                    drawStickerText = ""
                                                    drawSticker = TextStickerSpec(text = "")
                                                })
                                            }
                                        } else {
                                            if (drawSubTab == "eraser") {
                                                Text(
                                                    "Transparent Brush — drag over objects to erase them to transparent pixels (saved as PNG).",
                                                    fontSize = 11.sp,
                                                    color = palette.secondaryInk,
                                                )
                                            } else {
                                                ScrollablePillRow {
                                                    drawColors.forEach { (name, _) ->
                                                        GlassChip(name, drawColorName == name, { drawColorName = name })
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text("Brush size: ${(drawWidth * 1000).toInt()}", fontSize = 12.sp, color = palette.primaryInk)
                                            Slider(value = drawWidth, onValueChange = { drawWidth = it }, valueRange = 0.002f..0.16f)
                                            if (drawSubTab != "eraser") {
                                                Text("Opacity: ${(drawAlpha * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                                Slider(value = drawAlpha, onValueChange = { drawAlpha = it }, valueRange = 0.05f..1f)
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            ScrollablePillRow {
                                                GlassPill("Undo Stroke", onClick = {
                                                    if (drawStrokes.isNotEmpty()) drawStrokes.removeAt(drawStrokes.lastIndex)
                                                })
                                                GlassPill("Clear All", onClick = { drawStrokes.clear() })
                                            }
                                        }
                                    }
                                    previewBitmap?.let { memeSrc ->
                                        var memeTopText by remember { mutableStateOf("") }
                                        var memeBotText by remember { mutableStateOf("") }
                                        var memeBarStyle by remember { mutableStateOf(false) }
                                        var memeTextColor by remember { mutableStateOf(android.graphics.Color.WHITE) }
                                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                                            Text("Meme & Caption Styles", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                            ScrollablePillRow {
                                                GlassChip("Caption Bars", memeBarStyle, { memeBarStyle = true; memeTextColor = android.graphics.Color.BLACK })
                                                GlassChip("Classic Overlay (Transparent)", !memeBarStyle, { memeBarStyle = false; memeTextColor = android.graphics.Color.WHITE })
                                            }
                                            Text("Text Color", fontSize = 10.sp, color = palette.secondaryInk)
                                            ScrollablePillRow {
                                                listOf(
                                                    "White" to android.graphics.Color.WHITE,
                                                    "Black" to android.graphics.Color.BLACK,
                                                    "Yellow" to android.graphics.Color.YELLOW,
                                                    "Cyan" to android.graphics.Color.CYAN,
                                                    "Red" to android.graphics.Color.RED,
                                                ).forEach { (lbl, col) ->
                                                    GlassChip(lbl, memeTextColor == col, { memeTextColor = col })
                                                }
                                            }
                                            OutlinedTextField(value = memeTopText, onValueChange = { memeTopText = it.take(60) }, label = { Text("Top caption") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                            OutlinedTextField(value = memeBotText, onValueChange = { memeBotText = it.take(60) }, label = { Text("Bottom caption") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                            Spacer(Modifier.height(6.dp))
                                            GlassPill(
                                                text = if (memeBarStyle) "Apply Meme Bars" else "Apply Classic Overlay",
                                                accented = true,
                                                enabled = !isBusy && (memeTopText.isNotBlank() || memeBotText.isNotBlank()),
                                                onClick = {
                                                    scope.launch {
                                                        isBusy = true
                                                        try {
                                                            val resBmp = CreativeStudioProcessors.applyMemeCaption(memeSrc, memeTopText, memeBotText, barMode = memeBarStyle, textArgb = memeTextColor)
                                                            workingBitmap = resBmp
                                                            previewBitmap = resBmp
                                                            toast = "Meme caption applied!"
                                                        } catch (e: Throwable) {
                                                            if (e is kotlinx.coroutines.CancellationException) throw e
                                                            toast = "Error: ${e.message ?: "Failed"}"
                                                        } finally {
                                                            isBusy = false
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }

                                "print_sheet" -> {
                                    LaunchedEffect(printSheetBmps.size) {
                                        while (printCellTransforms.size < printSheetBmps.size) {
                                            printCellTransforms.add(PrintCellTransform())
                                        }
                                        if (printActiveSlot >= printSheetBmps.size) {
                                            printActiveSlot = (printSheetBmps.size - 1).coerceAtLeast(0)
                                        }
                                    }
                                    PrintSheetPreviewCanvas(
                                        bitmaps = printSheetBmps.toList(),
                                        pagesPerSheet = printPagesPerSheet,
                                        wideLeftMargin = printWideLeftMargin,
                                        leftMarginMm = printLeftMarginMm,
                                        showCutGuides = printCutGuides,
                                        cellTransforms = printCellTransforms.toList(),
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    if (printSheetBmps.isNotEmpty()) {
                                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                                            Text("Fine-Tune Image Position & Zoom (Sheet 1)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                            Spacer(Modifier.height(4.dp))
                                            val maxSlots = minOf(if (printPagesPerSheet >= 4) 4 else 2, printSheetBmps.size)
                                            ScrollablePillRow {
                                                for (si in 0 until maxSlots) {
                                                    GlassChip("Slot ${si + 1}", printActiveSlot == si, { printActiveSlot = si })
                                                }
                                                GlassPill("Reset Slot", onClick = {
                                                    if (printActiveSlot in printCellTransforms.indices) {
                                                        printCellTransforms[printActiveSlot] = PrintCellTransform()
                                                    }
                                                })
                                            }
                                            val curTf = printCellTransforms.getOrNull(printActiveSlot) ?: PrintCellTransform()
                                            Text("Zoom: ${(curTf.scale * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                            Slider(
                                                value = curTf.scale,
                                                onValueChange = { v ->
                                                    if (printActiveSlot in printCellTransforms.indices) {
                                                        printCellTransforms[printActiveSlot] = curTf.copy(scale = v)
                                                    }
                                                },
                                                valueRange = 0.4f..3.0f,
                                            )
                                            Text("Horizontal Shift: ${(curTf.offsetXNorm * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                            Slider(
                                                value = curTf.offsetXNorm,
                                                onValueChange = { v ->
                                                    if (printActiveSlot in printCellTransforms.indices) {
                                                        printCellTransforms[printActiveSlot] = curTf.copy(offsetXNorm = v)
                                                    }
                                                },
                                                valueRange = -0.6f..0.6f,
                                            )
                                            Text("Vertical Shift: ${(curTf.offsetYNorm * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                            Slider(
                                                value = curTf.offsetYNorm,
                                                onValueChange = { v ->
                                                    if (printActiveSlot in printCellTransforms.indices) {
                                                        printCellTransforms[printActiveSlot] = curTf.copy(offsetYNorm = v)
                                                    }
                                                },
                                                valueRange = -0.6f..0.6f,
                                            )
                                        }
                                        Spacer(Modifier.height(8.dp))
                                    }
                                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            "Order images for low-cost cyber printing — 2 or 4 pages per ISO A4 sheet with an optional wide left margin for staples, spirals, or laminating.",
                                            fontSize = 11.sp,
                                            color = palette.secondaryInk,
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        ScrollablePillRow {
                                            GlassPill(
                                                text = if (printSheetBmps.isEmpty()) "Select Pages (2–20)" else "Replace Pages (${printSheetBmps.size})",
                                                accented = true,
                                                onClick = { batchPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                            )
                                            GlassChip("2 Pages / Sheet", printPagesPerSheet == 2, { printPagesPerSheet = 2 })
                                            GlassChip("4 Pages / Sheet", printPagesPerSheet == 4, { printPagesPerSheet = 4 })
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        ScrollablePillRow {
                                            GlassChip("Wide Left Margin", printWideLeftMargin, { printWideLeftMargin = !printWideLeftMargin })
                                            GlassChip("Cut Guides", printCutGuides, { printCutGuides = !printCutGuides })
                                            GlassChip("PDF (A4)", printExportFormat == "PDF", { printExportFormat = "PDF" })
                                            GlassChip("PNG", printExportFormat == "PNG", { printExportFormat = "PNG" })
                                            GlassChip("JPEG", printExportFormat == "JPEG", { printExportFormat = "JPEG" })
                                        }
                                        if (printWideLeftMargin) {
                                            Spacer(Modifier.height(6.dp))
                                            Text("Left binding margin: ${printLeftMarginMm.toInt()} mm", fontSize = 12.sp, color = palette.primaryInk)
                                            Slider(value = printLeftMarginMm, onValueChange = { printLeftMarginMm = it }, valueRange = 10f..55f)
                                        }
                                        if (printSheetBmps.isNotEmpty()) {
                                            Spacer(Modifier.height(8.dp))
                                            Text("Page Order (${printSheetBmps.size} pages)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                            Spacer(Modifier.height(4.dp))
                                            printSheetBmps.forEachIndexed { idx, bmp ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text("Page ${idx + 1} (${bmp.width}×${bmp.height})", fontSize = 11.sp, color = palette.primaryInk)
                                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        if (idx > 0) {
                                                            GlassPill("↑", onClick = {
                                                                val tb = printSheetBmps[idx]; printSheetBmps[idx] = printSheetBmps[idx - 1]; printSheetBmps[idx - 1] = tb
                                                                if (printSheetUris.size > idx) { val tu = printSheetUris[idx]; printSheetUris[idx] = printSheetUris[idx - 1]; printSheetUris[idx - 1] = tu }
                                                            })
                                                        }
                                                        if (idx < printSheetBmps.lastIndex) {
                                                            GlassPill("↓", onClick = {
                                                                val tb = printSheetBmps[idx]; printSheetBmps[idx] = printSheetBmps[idx + 1]; printSheetBmps[idx + 1] = tb
                                                                if (printSheetUris.size > idx + 1) { val tu = printSheetUris[idx]; printSheetUris[idx] = printSheetUris[idx + 1]; printSheetUris[idx + 1] = tu }
                                                            })
                                                        }
                                                        GlassPill("×", onClick = {
                                                            printSheetBmps.removeAt(idx)
                                                            if (idx < printSheetUris.size) printSheetUris.removeAt(idx)
                                                        })
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                "stamp_editor" -> {
                                    ScrollablePillRow {
                                        GlassChip("Outline / Extract", !stampPasteMode, { stampPasteMode = false })
                                        GlassChip("Paste on Image", stampPasteMode, { stampPasteMode = true })
                                    }
                                    if (!stampPasteMode) {
                                        previewBitmap?.let { bmp ->
                                            Text("Draw a line around the stamp to detect Circle, Square or Rectangle:", fontSize = 11.sp, color = palette.secondaryInk)
                                            StampLassoCanvas(
                                                bitmap = bmp,
                                                onLassoCompleted = { pts ->
                                                    scope.launch {
                                                        isBusy = true
                                                        try {
                                                            val ex = LayersRenderer.extractStampFromLasso(bmp, pts, stampThreshold.toInt())
                                                            if (ex != null) {
                                                                extractedStamp = ex
                                                                stampOverlay = LayerObject("stamp_${System.currentTimeMillis()}", "Stamp (${ex.shape.label})", ex.bitmap, scale = 0.42f)
                                                                toast = "Detected ${ex.shape.label} stamp!"
                                                            } else {
                                                                toast = "Outline a larger area around the stamp"
                                                            }
                                                        } catch (e: Throwable) {
                                                            if (e is kotlinx.coroutines.CancellationException) throw e
                                                            toast = "Error: ${e.message ?: "Failed"}"
                                                        } finally {
                                                            isBusy = false
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                                            ScrollablePillRow {
                                                GlassPill("Auto-Detect Stamp", accented = true, onClick = {
                                                    val src = previewBitmap ?: return@GlassPill
                                                    scope.launch {
                                                        isBusy = true
                                                        try {
                                                            val ex = LayersRenderer.autoDetectAndExtractStamp(src, stampThreshold.toInt())
                                                            if (ex != null) {
                                                                extractedStamp = ex
                                                                stampOverlay = LayerObject("stamp_${System.currentTimeMillis()}", "Stamp (${ex.shape.label})", ex.bitmap, scale = 0.42f)
                                                                toast = "Detected ${ex.shape.label} stamp!"
                                                            } else {
                                                                toast = "No stamp found — draw an outline around it"
                                                            }
                                                        } catch (e: Throwable) {
                                                            if (e is kotlinx.coroutines.CancellationException) throw e
                                                            toast = "Error: ${e.message ?: "Failed"}"
                                                        } finally {
                                                            isBusy = false
                                                        }
                                                    }
                                                })
                                                GlassPill("Import Stamp PNG", onClick = {
                                                    layerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                                })
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text("Paper removal threshold: ${stampThreshold.toInt()}", fontSize = 11.sp, color = palette.primaryInk)
                                            Slider(value = stampThreshold, onValueChange = { stampThreshold = it }, valueRange = 120f..250f)
                                        }
                                        // Separate refined stamp tile below the image
                                        val ex = extractedStamp
                                        if (ex != null) {
                                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                                Text("Extracted Stamp — ${ex.shape.label}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.accentSky)
                                                Spacer(Modifier.height(6.dp))
                                                CompareImageView(
                                                    editedBitmap = ex.bitmap,
                                                    originalBitmap = null,
                                                    height = 140.dp,
                                                    contentDescription = "Extracted transparent stamp",
                                                )
                                                Spacer(Modifier.height(8.dp))
                                                ScrollablePillRow {
                                                    GlassPill("Save Stamp PNG", accented = true, onClick = {
                                                        scope.launch {
                                                            isBusy = true
                                                            try {
                                                                val bytes = ImageIO.encodeClean(ex.bitmap, OutputFormat.PNG, quality = 100, cacheDir = context.cacheDir)
                                                                val name = "Croply_stamp_${System.currentTimeMillis()}.png"
                                                                val res = outputProvider.writeBytes(name, OutputFormat.PNG.mimeType, bytes)
                                                                toast = saveToastMessage(res, outputProvider.displayPath)
                                                            } catch (e: Throwable) {
                                                                if (e is kotlinx.coroutines.CancellationException) throw e
                                                                toast = "Error: ${e.message ?: "Failed"}"
                                                            } finally {
                                                                isBusy = false
                                                            }
                                                        }
                                                    })
                                                    GlassPill("Paste on Another Image", onClick = {
                                                        stampPasteMode = true
                                                        singlePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                                    })
                                                }
                                            }
                                        }
                                    } else {
                                        (workingBitmap ?: previewBitmap)?.let { bmp ->
                                            ZoomableCompareImageView(
                                                editedBitmap = bmp,
                                                originalBitmap = previewBitmap,
                                                height = 240.dp,
                                                contentDescription = "Stamp placement preview",
                                            )
                                        }
                                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                                            ScrollablePillRow {
                                                GlassPill("Pick Target Image", onClick = {
                                                    singlePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                                })
                                                GlassPill("Import Stamp PNG", accented = true, onClick = {
                                                    layerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                                })
                                            }
                                            val st = stampOverlay
                                            if (st != null) {
                                                Spacer(Modifier.height(6.dp))
                                                Text("Size: ${(st.scale * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = st.scale, onValueChange = { stampOverlay = st.copy(scale = it) }, valueRange = 0.1f..1.2f)
                                                Text("Rotate: ${st.rotationDegrees.toInt()}°", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = st.rotationDegrees, onValueChange = { stampOverlay = st.copy(rotationDegrees = it) }, valueRange = -180f..180f)
                                                Text("Opacity: ${(st.alpha * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = st.alpha, onValueChange = { stampOverlay = st.copy(alpha = it) }, valueRange = 0.1f..1f)
                                                Text("Horizontal X: ${(st.xNorm * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = st.xNorm, onValueChange = { stampOverlay = st.copy(xNorm = it) }, valueRange = 0.05f..0.95f)
                                                Text("Vertical Y: ${(st.yNorm * 100).toInt()}%", fontSize = 11.sp, color = palette.primaryInk)
                                                Slider(value = st.yNorm, onValueChange = { stampOverlay = st.copy(yNorm = it) }, valueRange = 0.05f..0.95f)
                                            }
                                        }
                                    }
                                                                }

                                else -> {
                                    if (tool.id == "compress" || tool.id == "convert") {
                                        workingBitmap?.let { bmp ->
                                            ZoomableCompareImageView(
                                                editedBitmap = bmp,
                                                originalBitmap = previewBitmap,
                                                height = 250.dp,
                                                contentDescription = tool.name,
                                            )
                                            if (tool.id == "compress") {
                                                var targetKb by remember { mutableIntStateOf(200) }
                                                Spacer(Modifier.height(8.dp))
                                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                                    Text("Target KB Limit (Exact File Size)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                                    Spacer(Modifier.height(6.dp))
                                                    ScrollablePillRow {
                                                        listOf(100, 200, 500, 1024, 2048).forEach { kb ->
                                                            GlassChip(if (kb >= 1024) "${kb / 1024} MB" else "$kb KB", targetKb == kb, { targetKb = kb })
                                                        }
                                                    }
                                                    Spacer(Modifier.height(6.dp))
                                                    GlassPill(
                                                        text = "Export Under ${if (targetKb >= 1024) "${targetKb / 1024} MB" else "$targetKb KB"}",
                                                        accented = true,
                                                        enabled = !isBusy,
                                                        onClick = {
                                                            scope.launch {
                                                                isBusy = true
                                                                try {
                                                                    val res = TargetSizeCompressor.compressToTargetBytes(bmp, targetKb * 1024L, useWebp = false)
                                                                    val saved = outputProvider.writeBytes("Croply_${targetKb}KB_${System.currentTimeMillis()}.jpg", "image/jpeg", res.bytes)
                                                                    toast = saveToastMessage(saved, outputProvider.displayPath) + " (${res.bytes.size / 1024} KB)"
                                                                } catch (e: Throwable) {
                                                                    if (e is kotlinx.coroutines.CancellationException) throw e
                                                                    toast = "Compress failed: ${e.message ?: "Error"}"
                                                                } finally {
                                                                    isBusy = false
                                                                }
                                                            }
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    } else if (tool.id == "watermark") {
                                        (previewBitmap ?: workingBitmap)?.let { bmp ->
                                            val wmAlign = when (watermarkPosition) {
                                                WatermarkPosition.TOP_LEFT -> Alignment.TopStart
                                                WatermarkPosition.TOP_CENTER -> Alignment.TopCenter
                                                WatermarkPosition.TOP_RIGHT -> Alignment.TopEnd
                                                WatermarkPosition.CENTER -> Alignment.Center
                                                WatermarkPosition.BOTTOM_LEFT -> Alignment.BottomStart
                                                WatermarkPosition.BOTTOM_CENTER -> Alignment.BottomCenter
                                                WatermarkPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
                                                WatermarkPosition.TILED -> Alignment.Center
                                            }
                                            val wmAlpha = (watermarkAlpha / 255f).coerceIn(0.1f, 1f)
                                            val wmColor = when (watermarkColorName) {
                                                "Black" -> Color.Black
                                                "Navy" -> Color(0xFF16263F)
                                                "Red" -> Color(0xFFDC2626)
                                                "Blue" -> Color(0xFF2563EB)
                                                "Green" -> Color(0xFF16A34A)
                                                "Gold" -> Color(0xFFD97706)
                                                "Purple" -> Color(0xFF7C3AED)
                                                "Orange" -> Color(0xFFEA580C)
                                                "Gray" -> Color(0xFF64748B)
                                                else -> Color.White
                                            }
                                            val wmShadowColor = if (watermarkColorName == "Black" || watermarkColorName == "Navy" || watermarkColorName == "Purple") Color.White else Color.Black
                                            val wmColArgb = when (watermarkColorName) {
                                                "Black" -> AndroidColor.BLACK
                                                "Navy" -> AndroidColor.rgb(22, 38, 63)
                                                "Red" -> AndroidColor.rgb(220, 38, 38)
                                                "Blue" -> AndroidColor.rgb(37, 99, 235)
                                                "Green" -> AndroidColor.rgb(22, 163, 74)
                                                "Gold" -> AndroidColor.rgb(217, 119, 6)
                                                "Purple" -> AndroidColor.rgb(124, 58, 237)
                                                "Orange" -> AndroidColor.rgb(234, 88, 12)
                                                "Gray" -> AndroidColor.rgb(100, 116, 139)
                                                else -> AndroidColor.WHITE
                                            }
                                            var wmBakedPreview by remember(bmp) { mutableStateOf<Bitmap?>(null) }
                                            LaunchedEffect(bmp, watermarkText, watermarkAlpha, watermarkSize, watermarkPosition, wmColArgb, wmTextOffsetX, wmTextOffsetY, wmTextScale) {
                                                val baked = WatermarkProcessor.applyTextWatermark(
                                                    source = bmp,
                                                    text = watermarkText,
                                                    alpha = watermarkAlpha.toInt(),
                                                    textSizeRatio = watermarkSize,
                                                    position = watermarkPosition,
                                                    colorArgb = wmColArgb,
                                                    offsetXNorm = wmTextOffsetX,
                                                    offsetYNorm = wmTextOffsetY,
                                                    scaleMultiplier = wmTextScale,
                                                )
                                                val prev = wmBakedPreview
                                                wmBakedPreview = baked
                                                if (prev != null && prev !== bmp && prev !== baked && !prev.isRecycled) prev.recycle()
                                            }
                                            DisposableEffect(bmp) {
                                                onDispose {
                                                    val prev = wmBakedPreview
                                                    wmBakedPreview = null
                                                    if (prev != null && prev !== bmp && !prev.isRecycled) prev.recycle()
                                                }
                                            }
                                            val latestWmZoom by rememberUpdatedState(wmZoom)
                                            val latestWmPanX by rememberUpdatedState(wmPanX)
                                            val latestWmPanY by rememberUpdatedState(wmPanY)
                                            val latestWmTextScale by rememberUpdatedState(wmTextScale)
                                            val latestWmTextOffsetX by rememberUpdatedState(wmTextOffsetX)
                                            val latestWmTextOffsetY by rememberUpdatedState(wmTextOffsetY)
                                            val latestWmTarget by rememberUpdatedState(wmZoomTarget)
                                            val latestWmBox by rememberUpdatedState(wmBoxSize)
                                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                ScrollablePillRow {
                                                    GlassChip("Zoom Whole Image", wmZoomTarget == "image", { wmZoomTarget = "image" })
                                                    GlassChip("Zoom Watermark", wmZoomTarget == "watermark", { wmZoomTarget = "watermark" })
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(250.dp)
                                                        .clip(RoundedCornerShape(18.dp))
                                                        .background(Color(0xFF101318))
                                                        .onSizeChanged { wmBoxSize = it }
                                                        .pointerInput(bmp.width, bmp.height, watermarkPosition, wmZoomTarget) {
                                                            detectTransformGestures { _, pan, zoomChange, _ ->
                                                                val w = latestWmBox.width.toFloat().coerceAtLeast(1f)
                                                                val h = latestWmBox.height.toFloat().coerceAtLeast(1f)
                                                                if (latestWmTarget == "watermark") {
                                                                    wmTextScale = (latestWmTextScale * zoomChange).coerceIn(0.15f, 8f)
                                                                    wmTextOffsetX = (latestWmTextOffsetX + pan.x / w).coerceIn(-0.85f, 0.85f)
                                                                    wmTextOffsetY = (latestWmTextOffsetY + pan.y / h).coerceIn(-0.85f, 0.85f)
                                                                } else {
                                                                    val nextZoom = (latestWmZoom * zoomChange).coerceIn(1f, 4f)
                                                                    val maxP = ((nextZoom - 1f) * 0.5f).coerceAtLeast(0f)
                                                                    wmZoom = nextZoom
                                                                    wmPanX = if (nextZoom <= 1.01f) 0f else (latestWmPanX + pan.x / w).coerceIn(-maxP, maxP)
                                                                    wmPanY = if (nextZoom <= 1.01f) 0f else (latestWmPanY + pan.y / h).coerceIn(-maxP, maxP)
                                                                }
                                                            }
                                                        },
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .graphicsLayer {
                                                                scaleX = wmZoom
                                                                scaleY = wmZoom
                                                                translationX = wmPanX * size.width
                                                                translationY = wmPanY * size.height
                                                            },
                                                    ) {
                                                        val wmDisplayBmp = wmBakedPreview ?: bmp
                                                        val wmImgBmp = remember(wmDisplayBmp) { wmDisplayBmp.asImageBitmap() }
                                                        Image(
                                                            bitmap = wmImgBmp,
                                                            contentDescription = "Watermark preview",
                                                            contentScale = ContentScale.Fit,
                                                            modifier = Modifier.fillMaxSize(),
                                                        )
                                                        if (false /* preview is pixel-exact via WatermarkProcessor */) {
                                                            if (watermarkPosition == WatermarkPosition.TILED) {
                                                                Column(
                                                                    modifier = Modifier
                                                                        .fillMaxSize()
                                                                        .graphicsLayer {
                                                                            translationX = wmTextOffsetX * wmBoxSize.width
                                                                            translationY = wmTextOffsetY * wmBoxSize.height
                                                                        }
                                                                        .rotate(-30f),
                                                                    verticalArrangement = Arrangement.SpaceEvenly,
                                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                                ) {
                                                                    repeat(6) {
                                                                        Text(
                                                                            text = "$watermarkText   $watermarkText   $watermarkText   $watermarkText",
                                                                            fontSize = (watermarkSize * 210f * wmTextScale).coerceIn(8f, 96f).sp,
                                                                            fontWeight = FontWeight.Bold,
                                                                            color = wmColor.copy(alpha = wmAlpha),
                                                                            style = TextStyle(shadow = Shadow(wmShadowColor.copy(alpha = wmAlpha * 0.6f), Offset(1.5f, 1.5f), 4f)),
                                                                            maxLines = 1,
                                                                        )
                                                                    }
                                                                }
                                                            } else {
                                                                Text(
                                                                    text = watermarkText,
                                                                    fontSize = (watermarkSize * 320f * wmTextScale).coerceIn(10f, 120f).sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = wmColor.copy(alpha = wmAlpha),
                                                                    style = TextStyle(shadow = Shadow(wmShadowColor.copy(alpha = wmAlpha * 0.6f), Offset(1.5f, 1.5f), 4f)),
                                                                    modifier = Modifier
                                                                        .align(wmAlign)
                                                                        .graphicsLayer {
                                                                            translationX = wmTextOffsetX * wmBoxSize.width
                                                                            translationY = wmTextOffsetY * wmBoxSize.height
                                                                        }
                                                                        .padding(16.dp),
                                                                    maxLines = 1,
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                FiveWayZoomPanel(
                                                    zoom = if (wmZoomTarget == "watermark") wmTextScale else wmZoom,
                                                    panX = if (wmZoomTarget == "watermark") wmTextOffsetX else wmPanX,
                                                    panY = if (wmZoomTarget == "watermark") wmTextOffsetY else wmPanY,
                                                    maxZoom = if (wmZoomTarget == "watermark") 8f else 6f,
                                                    maxPan = if (wmZoomTarget == "watermark") 1.2f else ((wmZoom - 1f) * 0.5f).coerceAtLeast(0.01f),
                                                    onZoomChange = { nextZoom ->
                                                        if (wmZoomTarget == "watermark") {
                                                            wmTextScale = nextZoom.coerceIn(0.15f, 8f)
                                                        } else {
                                                            wmZoom = nextZoom
                                                            val maxP = ((nextZoom - 1f) * 0.5f).coerceAtLeast(0f)
                                                            wmPanX = wmPanX.coerceIn(-maxP, maxP)
                                                            wmPanY = wmPanY.coerceIn(-maxP, maxP)
                                                        }
                                                    },
                                                    onPanChange = { px, py ->
                                                        if (wmZoomTarget == "watermark") {
                                                            wmTextOffsetX = px.coerceIn(-0.85f, 0.85f)
                                                            wmTextOffsetY = py.coerceIn(-0.85f, 0.85f)
                                                        } else {
                                                            val maxP = ((wmZoom - 1f) * 0.5f).coerceAtLeast(0f)
                                                            wmPanX = px.coerceIn(-maxP, maxP)
                                                            wmPanY = py.coerceIn(-maxP, maxP)
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    } else {
                                        workingBitmap?.let { bmp ->
                                            CompareImageView(
                                                editedBitmap = bmp,
                                                originalBitmap = previewBitmap,
                                                height = 260.dp,
                                                contentDescription = tool.name,
                                            )
                                        }
                                    }

                                    when (tool.id) {
                                        "compress", "convert" -> {
                                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text("Quality: ${quality.toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                                    if (estimatedSizeBytes > 0L) {
                                                        val delta = if (sourceSizeBytes > 0L) {
                                                            val pct = (((estimatedSizeBytes - sourceSizeBytes).toDouble() / sourceSizeBytes) * 100.0).roundToInt()
                                                            " (${if (pct <= 0) "$pct%" else "+$pct%"})"
                                                        } else ""
                                                        Text(
                                                            "~${formatBytes(estimatedSizeBytes)}$delta",
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = palette.accentSky,
                                                        )
                                                    }
                                                }
                                                if (sourceSizeBytes > 0L) {
                                                    Text("Original: ${formatBytes(sourceSizeBytes)}", fontSize = 11.sp, color = palette.secondaryInk)
                                                }
                                                Slider(value = quality, onValueChange = { quality = it }, valueRange = 10f..100f)
                                                ScrollablePillRow {
                                                    OutputFormat.entries.forEach { fmt ->
                                                        GlassChip(fmt.name, !exportAsPdf && selectedFormat == fmt, {
                                                            exportAsPdf = false
                                                            selectedFormat = fmt
                                                        })
                                                    }
                                                    GlassChip("PDF", exportAsPdf, { exportAsPdf = true })
                                                }
                                                if (batchProgress > 0f) {
                                                    Spacer(Modifier.height(8.dp))
                                                    LinearProgressIndicator(progress = { batchProgress }, modifier = Modifier.fillMaxWidth(), color = palette.accentSky)
                                                }
                                                if (batchStatus.isNotEmpty()) {
                                                    Spacer(Modifier.height(4.dp))
                                                    Text(batchStatus, fontSize = 12.sp, color = palette.secondaryInk)
                                                }
                                            }
                                        }

                                        "book_mode" -> {
                                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                                Text("Flatten curved book pages & brighten gutter shadows.", fontSize = 11.sp, color = palette.secondaryInk)
                                                Spacer(Modifier.height(6.dp))
                                                Text("Curve flatten: ${(bookCurve * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                                Slider(value = bookCurve, onValueChange = { bookCurve = it }, valueRange = 0f..1.5f)
                                                Text("Spine brighten: ${(bookSpine * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                                Slider(value = bookSpine, onValueChange = { bookSpine = it }, valueRange = 0f..1.2f)
                                                Text("Page enhance: ${(bookEnhance * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                                Slider(value = bookEnhance, onValueChange = { bookEnhance = it }, valueRange = 0f..1f)
                                                Text("Keystone tilt: ${(bookKeystone * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                                Slider(value = bookKeystone, onValueChange = { bookKeystone = it }, valueRange = -0.5f..0.5f)
                                                Spacer(Modifier.height(6.dp))
                                                GlassPill("Reset Book Mode", onClick = {
                                                    bookCurve = 0f; bookSpine = 0f; bookEnhance = 0f; bookKeystone = 0f
                                                })
                                            }
                                        }

                                        "watermark" -> {
                                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                                OutlinedTextField(watermarkText, { watermarkText = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Watermark text") }, singleLine = true)
                                                Spacer(Modifier.height(8.dp))
                                                ScrollablePillRow {
                                                    WatermarkPosition.entries.forEach { pos ->
                                                        GlassChip(pos.label, watermarkPosition == pos, { watermarkPosition = pos })
                                                    }
                                                }
                                                Spacer(Modifier.height(6.dp))
                                                ScrollablePillRow {
                                                    listOf("White", "Black", "Navy", "Red", "Blue", "Green", "Gold", "Purple", "Orange", "Gray").forEach { cName ->
                                                        GlassChip(cName, watermarkColorName == cName, { watermarkColorName = cName })
                                                    }
                                                }
                                                Spacer(Modifier.height(6.dp))
                                                Text("Opacity: ${(watermarkAlpha / 255f * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                                Slider(value = watermarkAlpha, onValueChange = { watermarkAlpha = it }, valueRange = 10f..255f)
                                                Text("Size: ${(watermarkSize * 100).toInt()}%", fontSize = 12.sp, color = palette.primaryInk)
                                                Slider(value = watermarkSize, onValueChange = { watermarkSize = it }, valueRange = 0.01f..0.35f)
                                                Text("Watermark Zoom: ${String.format("%.2f", wmTextScale)}×", fontSize = 12.sp, color = palette.primaryInk)
                                                Slider(value = wmTextScale, onValueChange = { wmTextScale = it }, valueRange = 0.15f..8f)
                                            }
                                        }

                                        "ocr" -> {
                                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                                GlassPill("Recognize Text", accented = true, onClick = {
                                                    val src = previewBitmap ?: return@GlassPill
                                                    scope.launch {
                                                        isBusy = true
                                                        val ocr = OcrEngine()
                                                        try {
                                                            val res = ocr.recognize(src)
                                                            ocrText = res.fullText
                                                            toast = "Found ${res.blocks.size} text blocks"
                                                        } catch (e: Throwable) {
                                                            if (e is kotlinx.coroutines.CancellationException) throw e
                                                            toast = "OCR error: ${e.message ?: "Failed"}"
                                                        } finally {
                                                            ocr.close()
                                                            isBusy = false
                                                        }
                                                    }
                                                })
                                                if (ocrText.isNotBlank()) {
                                                    var ocrFontStyle by remember { mutableStateOf(HandwritingFontStyle.CURSIVE) }
                                                    var ocrInkColor by remember { mutableStateOf(android.graphics.Color.rgb(20, 35, 95)) }
                                                    var ocrFontSizePt by remember { mutableStateOf(18f) }
                                                    var ocrRuled by remember { mutableStateOf(false) }
                                                    var pasteMode by remember { mutableStateOf(PasteIntoPdfMode.OVERLAY_ON_PAGE) }
                                                    var pastePageNumText by remember { mutableStateOf("1") }
                                                    var targetPdfUri by remember { mutableStateOf<Uri?>(null) }
                                                    var targetPdfCount by remember { mutableStateOf(0) }
                                                    val ocrPdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                                                        if (uri != null) {
                                                            targetPdfUri = uri
                                                            scope.launch {
                                                                targetPdfCount = OcrHandwritingPdfExporter.getPdfPageCount(context, uri)
                                                                toast = "Selected PDF ($targetPdfCount pages)"
                                                            }
                                                        }
                                                    }
                                                    Spacer(Modifier.height(8.dp))
                                                    OutlinedTextField(
                                                        value = ocrText,
                                                        onValueChange = { ocrText = it },
                                                        label = { Text("Edit extracted text") },
                                                        minLines = 4,
                                                        maxLines = 10,
                                                        textStyle = androidx.compose.ui.text.TextStyle(
                                                            fontSize = 14.sp,
                                                            fontFamily = when (ocrFontStyle) {
                                                                HandwritingFontStyle.CURSIVE -> androidx.compose.ui.text.font.FontFamily.Cursive
                                                                HandwritingFontStyle.SERIF_ITALIC -> androidx.compose.ui.text.font.FontFamily.Serif
                                                                else -> androidx.compose.ui.text.font.FontFamily.SansSerif
                                                            },
                                                        ),
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                    Spacer(Modifier.height(6.dp))
                                                    Text("Font Style (Handwriting / Normal)", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.secondaryInk)
                                                    ScrollablePillRow {
                                                        HandwritingFontStyle.entries.forEach { fs ->
                                                            GlassChip(fs.label, ocrFontStyle == fs, { ocrFontStyle = fs })
                                                        }
                                                    }
                                                    ScrollablePillRow {
                                                        GlassChip("Ink Blue", ocrInkColor == android.graphics.Color.rgb(20, 35, 95), { ocrInkColor = android.graphics.Color.rgb(20, 35, 95) })
                                                        GlassChip("Ink Black", ocrInkColor == android.graphics.Color.BLACK, { ocrInkColor = android.graphics.Color.BLACK })
                                                        GlassChip("Royal Pen", ocrInkColor == android.graphics.Color.rgb(25, 70, 175), { ocrInkColor = android.graphics.Color.rgb(25, 70, 175) })
                                                        GlassChip("Ruled Lines", ocrRuled, { ocrRuled = !ocrRuled })
                                                    }
                                                    Text("Font size: ${ocrFontSizePt.toInt()} pt", fontSize = 10.sp, color = palette.secondaryInk)
                                                    Slider(value = ocrFontSizePt, onValueChange = { ocrFontSizePt = it }, valueRange = 10f..32f)
                                                    Spacer(Modifier.height(6.dp))
                                                    ScrollablePillRow {
                                                        GlassPill("Copy All Text", onClick = {
                                                            clipboard.setText(AnnotatedString(ocrText))
                                                            toast = "Copied text to clipboard"
                                                        })
                                                        GlassPill("Save as .txt", onClick = {
                                                            scope.launch {
                                                                try {
                                                                    val txtBytes = ocrText.toByteArray(Charsets.UTF_8)
                                                                    val res = outputProvider.writeBytes("Croply_ocr_${System.currentTimeMillis()}.txt", "text/plain", txtBytes)
                                                                    toast = saveToastMessage(res, outputProvider.displayPath)
                                                                } catch (e: Throwable) {
                                                                    if (e is kotlinx.coroutines.CancellationException) throw e
                                                                    toast = "Save failed: ${e.message ?: "Error"}"
                                                                }
                                                            }
                                                        })
                                                        GlassPill("Export Blank Page PDF", accented = true, enabled = !isBusy, onClick = {
                                                            scope.launch {
                                                                isBusy = true
                                                                try {
                                                                    val pdfBytes = OcrHandwritingPdfExporter.exportToBlankPdf(ocrText, ocrFontStyle, ocrFontSizePt, ocrInkColor, ocrRuled)
                                                                    val res = outputProvider.writeBytes("Croply_OCR_Handwriting_${System.currentTimeMillis()}.pdf", "application/pdf", pdfBytes)
                                                                    toast = saveToastMessage(res, outputProvider.displayPath)
                                                                } catch (e: Throwable) {
                                                                    if (e is kotlinx.coroutines.CancellationException) throw e
                                                                    toast = "PDF export failed: ${e.message ?: "Error"}"
                                                                } finally { isBusy = false }
                                                            }
                                                        })
                                                    }
                                                    Spacer(Modifier.height(6.dp))
                                                    Text("Paste into Existing PDF Page", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                                                    ScrollablePillRow {
                                                        GlassPill(if (targetPdfUri != null) "PDF Picked ($targetPdfCount p)" else "Pick Target PDF", onClick = { ocrPdfPicker.launch(arrayOf("application/pdf")) })
                                                        PasteIntoPdfMode.entries.forEach { pm ->
                                                            GlassChip(pm.label, pasteMode == pm, { pasteMode = pm })
                                                        }
                                                    }
                                                    if (targetPdfUri != null) {
                                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                            OutlinedTextField(
                                                                value = pastePageNumText,
                                                                onValueChange = { pastePageNumText = it.filter { c -> c.isDigit() } },
                                                                label = { Text("Page # (1–${targetPdfCount.coerceAtLeast(1)})") },
                                                                singleLine = true,
                                                                modifier = Modifier.weight(1f),
                                                            )
                                                            GlassPill("Paste & Export", accented = true, enabled = !isBusy, onClick = {
                                                                val pUri = targetPdfUri ?: return@GlassPill
                                                                val idx = ((pastePageNumText.toIntOrNull() ?: 1) - 1).coerceIn(0, (targetPdfCount - 1).coerceAtLeast(0))
                                                                scope.launch {
                                                                    isBusy = true
                                                                    try {
                                                                        val bytes = OcrHandwritingPdfExporter.pasteIntoExistingPdf(
                                                                            context = context,
                                                                            pdfUri = pUri,
                                                                            text = ocrText,
                                                                            targetPageIndex = idx,
                                                                            mode = pasteMode,
                                                                            fontStyle = ocrFontStyle,
                                                                            textSizePt = ocrFontSizePt,
                                                                            inkColorArgb = ocrInkColor,
                                                                            ruledLines = ocrRuled,
                                                                        )
                                                                        val res = outputProvider.writeBytes("Croply_OCR_Pasted_${System.currentTimeMillis()}.pdf", "application/pdf", bytes)
                                                                        toast = saveToastMessage(res, outputProvider.displayPath)
                                                                    } catch (e: Throwable) {
                                                                        if (e is kotlinx.coroutines.CancellationException) throw e
                                                                        toast = "Paste failed: ${e.message ?: "Error"}"
                                                                    } finally { isBusy = false }
                                                                }
                                                            })
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        "palette" -> {
                                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                                GlassPill("Extract Palette (k-means)", accented = true, onClick = {
                                                    val src = previewBitmap ?: return@GlassPill
                                                    scope.launch {
                                                        try {
                                                            extractedPalette = PaletteExtractor.extract(src, k = 6)
                                                        } catch (e: Throwable) {
                                                            if (e is kotlinx.coroutines.CancellationException) throw e
                                                            toast = "Error: ${e.message ?: "Failed"}"
                                                        }
                                                    }
                                                })
                                                Spacer(Modifier.height(10.dp))
                                                ScrollablePillRow {
                                                    extractedPalette.forEach { swatch ->
                                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(48.dp)
                                                                    .clip(RoundedCornerShape(10.dp))
                                                                    .background(Color(swatch.argb))
                                                                    .clickable {
                                                                        clipboard.setText(AnnotatedString(swatch.hex))
                                                                        toast = "Copied ${swatch.hex}"
                                                                    },
                                                            )
                                                            Text(swatch.hex, fontSize = 10.sp, color = palette.primaryInk)
                                                            Text(
                                                                "Use BG",
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = palette.accentSky,
                                                                modifier = Modifier.clickable {
                                                                    val bgTool = ToolCatalog.all.firstOrNull { it.id == "bg_removal" } ?: return@clickable
                                                                    route = AppRoute.Tool(bgTool, preloadedBgColor = swatch.argb)
                                                                },
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        "bg_removal" -> {
                                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                                ScrollablePillRow {
                                                    GlassChip("Transparent", bgReplacementColor == null, { bgReplacementColor = null })
                                                    GlassChip("White", bgReplacementColor == AndroidColor.WHITE, { bgReplacementColor = AndroidColor.WHITE })
                                                    GlassChip("Black", bgReplacementColor == AndroidColor.BLACK, { bgReplacementColor = AndroidColor.BLACK })
                                                }
                                                Spacer(Modifier.height(10.dp))
                                                GlassPill("Remove Background", accented = true, onClick = {
                                                    val src = previewBitmap ?: return@GlassPill
                                                    scope.launch {
                                                        isBusy = true
                                                        try {
                                                            pushBitmapUndo(workingBitmap)
                                                            val res = BackgroundRemovalEngine(context).removeBackground(src, bgReplacementColor)
                                                            workingBitmap = res.bitmap
                                                            bgStatusLabel = res.statusLabel
                                                            toast = res.statusLabel
                                                        } catch (e: kotlinx.coroutines.CancellationException) {
                                                            throw e
                                                        } catch (e: Throwable) {
                                                            if (e is kotlinx.coroutines.CancellationException) throw e
                                                            toast = "BG removal error: ${e.message ?: "Failed"}"
                                                        } finally {
                                                            isBusy = false
                                                        }
                                                    }
                                                })
                                                if (bgStatusLabel.isNotBlank()) {
                                                    Spacer(Modifier.height(6.dp))
                                                    Text(bgStatusLabel, fontSize = 12.sp, color = palette.secondaryInk)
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
        }
    }
    }
}

@Composable
internal fun ScrollablePillRow(
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun AdjustSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onStart: () -> Unit = {},
    onChange: (Float) -> Unit,
) {
    val palette = LocalGlassPalette.current
    var captured by remember { mutableStateOf(false) }
    Text("$label (${"%.2f".format(value)})", fontSize = 12.sp, color = palette.primaryInk)
    Slider(
        value = value,
        onValueChange = {
            if (!captured) {
                captured = true
                onStart()
            }
            onChange(it)
        },
        onValueChangeFinished = { captured = false },
        valueRange = range,
    )
}

/**
 * Instant 0ms GPU ColorFilter combining exposure, contrast, saturation, temperature, tint,
 * and active filter preset so sliders and filter chips react immediately on screen.
 */
private fun buildLiveColorFilter(
    exposure: Float,
    contrast: Float,
    saturation: Float,
    temperature: Float,
    tint: Float,
    filter: FilterPreset,
): ColorFilter? {
    val isIdentity = exposure == 0f && contrast == 0f && saturation == 0f &&
        temperature == 0f && tint == 0f && filter.id == "original"
    if (isIdentity) return null

    val matrices = mutableListOf<FloatArray>()
    if (exposure != 0f) {
        val gain = 2.0f.pow(exposure)
        matrices.add(com.glassedit.util.ColorMatrixMath.rgbScale(gain, gain, gain))
    }
    if (contrast != 0f) {
        matrices.add(com.glassedit.util.ColorMatrixMath.contrast(1f + contrast * 0.6f))
    }
    if (saturation != 0f) {
        matrices.add(com.glassedit.util.ColorMatrixMath.saturation((1f + saturation).coerceAtLeast(0f)))
    }
    if (temperature != 0f) {
        matrices.add(
            com.glassedit.util.ColorMatrixMath.rgbScale(
                r = (1f + temperature * 0.18f).coerceAtLeast(0.5f),
                g = 1f,
                b = (1f - temperature * 0.18f).coerceAtLeast(0.5f),
            )
        )
    }
    if (tint != 0f) {
        matrices.add(
            com.glassedit.util.ColorMatrixMath.rgbScale(
                r = (1f + tint * 0.10f).coerceAtLeast(0.5f),
                g = (1f - tint * 0.15f).coerceAtLeast(0.5f),
                b = (1f + tint * 0.10f).coerceAtLeast(0.5f),
            )
        )
    }
    if (filter.id != "original") {
        matrices.add(FilterLibrary.combineChain(listOf(filter)))
    }
    if (matrices.isEmpty()) return null
    return ColorFilter.colorMatrix(ColorMatrix(com.glassedit.util.ColorMatrixMath.chain(matrices)))
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    return if (kb >= 1024.0) {
        "${"%.2f".format(kb / 1024.0)} MB"
    } else {
        "${kb.roundToInt().coerceAtLeast(1)} KB"
    }
}

private fun saveToastMessage(res: SaveResult, path: String): String = when (res) {
    is SaveResult.Success -> "Saved ${res.finalFileName} to $path"
    is SaveResult.Failure -> "Save failed: ${res.reason}"
}

private fun resolveDisplayName(context: android.content.Context, uri: Uri): String {
    val resolver = context.applicationContext.contentResolver
    return runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "image.jpg"
}

private fun resolveFileSize(context: android.content.Context, uri: Uri): Long {
    val resolver = context.applicationContext.contentResolver
    val queried = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
        } ?: 0L
    }.getOrDefault(0L)
    if (queried > 0L) return queried
    return runCatching {
        resolver.openInputStream(uri)?.use { stream ->
            val buf = ByteArray(8192)
            var total = 0L
            while (true) {
                val n = stream.read(buf)
                if (n <= 0) break
                total += n
            }
            total
        } ?: 0L
    }.getOrDefault(0L)
}
