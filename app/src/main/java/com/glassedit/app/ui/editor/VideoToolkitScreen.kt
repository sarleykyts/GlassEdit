package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.glassedit.app.data.imageio.ImageIO
import com.glassedit.app.processing.utility.CrossFeatureEngine
import com.glassedit.app.processing.utility.VideoAspectPreset
import com.glassedit.app.processing.utility.VideoBlurBoxConfig
import com.glassedit.app.processing.utility.VideoMetadataInfo
import com.glassedit.app.processing.utility.VideoTitleOverlay
import com.glassedit.app.processing.utility.VideoToolkitEngine
import com.glassedit.app.ui.ScrollablePillRow
import com.glassedit.app.ui.glass.GlassCard
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.glass.GlassPill
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.domain.usecase.OutputPathProvider
import com.glassedit.domain.usecase.SaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File

@Composable
fun VideoToolkitScreen(
    toolId: String,
    outputProvider: OutputPathProvider,
    isBusy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onToast: (String) -> Unit,
    onOpenAudioWithUri: (Uri) -> Unit = {},
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalGlassPalette.current

    val pickedVideos = remember(toolId) { mutableStateListOf<Uri>() }
    val videoNames = rememberUriDisplayNames(pickedVideos, fallbackPrefix = "video")
    val pickedImages = remember(toolId) { mutableStateListOf<Uri>() }
    var audioTrackUri by remember(toolId) { mutableStateOf<Uri?>(null) }
    var activeMeta by remember(toolId) { mutableStateOf<VideoMetadataInfo?>(null) }
    var previewFrame by remember(toolId) { mutableStateOf<Bitmap?>(null) }

    // Shared params
    var startMsText by remember(toolId) { mutableStateOf("0") }
    var endMsText by remember(toolId) { mutableStateOf("5000") }
    var isCutMode by remember(toolId) { mutableStateOf(false) }

    var rotateDeg by remember(toolId) { mutableIntStateOf(0) }
    var muteVideo by remember(toolId) { mutableStateOf(false) }
    var scaleCap by remember(toolId) { mutableIntStateOf(720) }
    var speed by remember(toolId) { mutableFloatStateOf(1f) }
    var aspectPreset by remember(toolId) { mutableStateOf(VideoAspectPreset.ORIGINAL) }

    var gifWidth by remember(toolId) { mutableIntStateOf(360) }
    var gifFps by remember(toolId) { mutableIntStateOf(8) }

    var frameTimeMs by remember(toolId) { mutableFloatStateOf(0f) }
    var frameSavePng by remember(toolId) { mutableStateOf(true) }

    val titles = remember(toolId) { mutableStateListOf<VideoTitleOverlay>() }
    var draftTitleText by remember(toolId) { mutableStateOf("") }
    var draftTitleStart by remember(toolId) { mutableStateOf("0") }
    var draftTitleEnd by remember(toolId) { mutableStateOf("4000") }
    var draftTitlePos by remember(toolId) { mutableFloatStateOf(0.85f) }

    var blurLeft by remember(toolId) { mutableFloatStateOf(0.30f) }
    var blurTop by remember(toolId) { mutableFloatStateOf(0.30f) }
    var blurRight by remember(toolId) { mutableFloatStateOf(0.70f) }
    var blurBottom by remember(toolId) { mutableFloatStateOf(0.55f) }
    var blurPixelate by remember(toolId) { mutableStateOf(true) }
    var blurWholeClip by remember(toolId) { mutableStateOf(true) }

    var compressQuality by remember(toolId) { mutableFloatStateOf(0.70f) }
    var useFitUnderSize by remember(toolId) { mutableStateOf(false) }
    var targetSizeMbText by remember(toolId) { mutableStateOf("25") }

    var slideDurationSec by remember(toolId) { mutableFloatStateOf(3f) }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { if (it !in pickedVideos) pickedVideos.add(it) }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { if (it !in pickedImages) pickedImages.add(it) }
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) audioTrackUri = uri
    }

    suspend fun saveFile(name: String, mime: String, bytes: ByteArray) {
        when (val res = outputProvider.writeBytes(name, mime, bytes)) {
            is SaveResult.Success -> onToast("Saved ${res.finalFileName} (${CrossFeatureEngine.formatBytes(bytes.size.toLong())})")
            is SaveResult.Failure -> onToast("Save failed: ${res.message}")
        }
    }

    DisposableEffect(toolId) {
        onDispose { previewFrame = null }
    }
    val firstVideo = pickedVideos.firstOrNull()
    LaunchedEffect(firstVideo) {
        val u = firstVideo ?: run { activeMeta = null; previewFrame = null; return@LaunchedEffect }
        try {
            val m = VideoToolkitEngine.readMetadata(ctx, u)
            activeMeta = m
            if (m.durationMs > 0L) {
                endMsText = m.durationMs.toString()
                draftTitleEnd = minOf(m.durationMs, 4000L).toString()
            }
            previewFrame = VideoToolkitEngine.grabFrame(ctx, u, 0L, 720)
        } catch (ce: CancellationException) { throw ce }
        catch (_: Throwable) { }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Video queue card (hidden for slideshow)
        if (toolId != "video_slideshow") {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Video Queue (${pickedVideos.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                        Text("MP4 · MOV · MKV · 100% offline", fontSize = 10.sp, color = palette.secondaryInk)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlassPill("+ Add Video", accented = true, onClick = { videoPicker.launch(arrayOf("video/*")) })
                        if (pickedVideos.isNotEmpty()) GlassPill("Clear", onClick = { pickedVideos.clear() })
                    }
                }
                pickedVideos.forEachIndexed { idx, uri ->
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.VideoLibrary, null, tint = palette.accentSky, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            videoNames[uri] ?: "video_${idx + 1}",
                            fontSize = 11.sp,
                            color = palette.primaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { pickedVideos.removeAt(idx) }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Rounded.Delete, "Remove", tint = palette.secondaryInk, modifier = Modifier.size(15.dp))
                        }
                    }
                }
                activeMeta?.let { m ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${m.displayWidth}×${m.displayHeight} · ${"%.2f".format(m.durationMs / 1000.0)}s · ${CrossFeatureEngine.formatBytes(m.sizeBytes)} · Audio: ${if (m.hasAudio) "Yes" else "No"}",
                        fontSize = 10.sp,
                        color = palette.accentSky,
                    )
                }
            }
        }

        // Preview frame card
        previewFrame?.takeIf { !it.isRecycled && toolId != "video_slideshow" }?.let { bmp ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
                    .border(1.dp, palette.edgeHighlight, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = remember(bmp) { bmp.asImageBitmap() },
                    contentDescription = "Video frame preview",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
                if (toolId == "video_blur_box") {
                    androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                        val sc = minOf(size.width / bmp.width.coerceAtLeast(1), size.height / bmp.height.coerceAtLeast(1))
                        val dw = bmp.width * sc
                        val dh = bmp.height * sc
                        val ox = (size.width - dw) * 0.5f
                        val oy = (size.height - dh) * 0.5f
                        val tl = androidx.compose.ui.geometry.Offset(ox + blurLeft * dw, oy + blurTop * dh)
                        val sz = androidx.compose.ui.geometry.Size(((blurRight - blurLeft).coerceAtLeast(0.02f)) * dw, ((blurBottom - blurTop).coerceAtLeast(0.02f)) * dh)
                        drawRect(
                            color = if (blurPixelate) Color(0xAA282830) else Color.Black,
                            topLeft = tl,
                            size = sz,
                        )
                        drawRect(
                            color = Color(0xFF38BDF8),
                            topLeft = tl,
                            size = sz,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f),
                        )
                    }
                }
            }
        }

        when (toolId) {
            "video_trim_cut" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Trim & Cut Video", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    ScrollablePillRow {
                        GlassChip("Keep Range (Trim)", !isCutMode, { isCutMode = false })
                        GlassChip("Cut Middle (Close Gap)", isCutMode, { isCutMode = true })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = startMsText, onValueChange = { startMsText = it.filter { c -> c.isDigit() } }, label = { Text("Start (ms)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = endMsText, onValueChange = { endMsText = it.filter { c -> c.isDigit() } }, label = { Text("End (ms)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = if (isCutMode) "Cut Middle & Export" else "Trim & Export",
                        accented = true,
                        enabled = !isBusy && pickedVideos.isNotEmpty(),
                        onClick = {
                            val u = pickedVideos.firstOrNull() ?: return@GlassPill
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val s = startMsText.toLongOrNull() ?: 0L
                                    val e = endMsText.toLongOrNull() ?: Long.MAX_VALUE
                                    val bytes = if (isCutMode) {
                                        VideoToolkitEngine.renderProcessedVideo(ctx, u, cutStartMs = s, cutEndMs = e)
                                    } else {
                                        VideoToolkitEngine.remuxClip(ctx, u, startMs = s, endMs = e, keepAudio = true)
                                    }
                                    saveFile("Croply_${if (isCutMode) "Cut" else "Trim"}_${System.currentTimeMillis()}.mp4", "video/mp4", bytes)
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "video_edit_join" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Edit & Join Clips", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    ScrollablePillRow {
                        listOf(0, 90, 180, 270).forEach { deg ->
                            GlassChip("${deg}°", rotateDeg == deg, { rotateDeg = deg })
                        }
                        GlassChip(if (muteVideo) "Muted" else "Keep Audio", muteVideo, { muteVideo = !muteVideo })
                    }
                    Spacer(Modifier.height(6.dp))
                    GlassPill(
                        text = if (audioTrackUri != null) "Audio Track Attached ✓" else "Replace / Add Audio Track",
                        onClick = { audioPicker.launch(arrayOf("audio/*")) },
                    )
                    Spacer(Modifier.height(8.dp))
                    ScrollablePillRow {
                        GlassPill(
                            text = "Apply Edit",
                            accented = true,
                            enabled = !isBusy && pickedVideos.isNotEmpty(),
                            onClick = {
                                val u = pickedVideos.firstOrNull() ?: return@GlassPill
                                scope.launch {
                                    onBusyChange(true)
                                    try {
                                        val bytes = VideoToolkitEngine.remuxClip(
                                            context = ctx,
                                            uri = u,
                                            keepAudio = !muteVideo,
                                            rotationHintDeg = rotateDeg.takeIf { it != 0 },
                                            replacementAudioUri = audioTrackUri,
                                        )
                                        saveFile("Croply_Edited_${System.currentTimeMillis()}.mp4", "video/mp4", bytes)
                                    } catch (ce: CancellationException) { throw ce }
                                    catch (t: Throwable) { onToast("Edit failed: ${t.message ?: "error"}") }
                                    finally { onBusyChange(false) }
                                }
                            },
                        )
                        GlassPill(
                            text = "Join ${pickedVideos.size} Clips (Crossfade)",
                            enabled = !isBusy && pickedVideos.size >= 2,
                            onClick = {
                                scope.launch {
                                    onBusyChange(true)
                                    try {
                                        val bytes = VideoToolkitEngine.joinClips(ctx, pickedVideos.toList(), crossfadeFrames = 6, maxEdge = scaleCap)
                                        saveFile("Croply_Joined_${System.currentTimeMillis()}.mp4", "video/mp4", bytes)
                                    } catch (ce: CancellationException) { throw ce }
                                    catch (t: Throwable) { onToast("Join failed: ${t.message ?: "error"}") }
                                    finally { onBusyChange(false) }
                                }
                            },
                        )
                    }
                }
            }

            "video_extract_audio" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Extract Audio → Audio Toolkit", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text("Pulls the audio track cleanly and can open it straight inside the Audio Toolkit.", fontSize = 11.sp, color = palette.secondaryInk)
                    Spacer(Modifier.height(8.dp))
                    ScrollablePillRow {
                        GlassPill(
                            text = "Extract & Open in Audio Tool",
                            accented = true,
                            enabled = !isBusy && pickedVideos.isNotEmpty(),
                            onClick = {
                                val u = pickedVideos.firstOrNull() ?: return@GlassPill
                                scope.launch {
                                    onBusyChange(true)
                                    try {
                                        val bytes = VideoToolkitEngine.extractAudioToM4a(ctx, u)
                                        val outFile = File(ctx.applicationContext.cacheDir, "extracted_${System.currentTimeMillis()}.m4a")
                                        outFile.writeBytes(bytes)
                                        val outUri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", outFile)
                                        onOpenAudioWithUri(outUri)
                                    } catch (ce: CancellationException) { throw ce }
                                    catch (t: Throwable) { onToast("Extract failed: ${t.message ?: "error"}") }
                                    finally { onBusyChange(false) }
                                }
                            },
                        )
                        GlassPill(
                            text = "Save M4A Only",
                            enabled = !isBusy && pickedVideos.isNotEmpty(),
                            onClick = {
                                val u = pickedVideos.firstOrNull() ?: return@GlassPill
                                scope.launch {
                                    onBusyChange(true)
                                    try {
                                        val bytes = VideoToolkitEngine.extractAudioToM4a(ctx, u)
                                        saveFile("Croply_Extracted_${System.currentTimeMillis()}.m4a", "audio/mp4", bytes)
                                    } catch (ce: CancellationException) { throw ce }
                                    catch (t: Throwable) { onToast("Extract failed: ${t.message ?: "error"}") }
                                    finally { onBusyChange(false) }
                                }
                            },
                        )
                    }
                }
            }

            "video_gif_webp" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("GIF / Short Animated Clip", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text("Range (ms) · Width cap: ${gifWidth}px · FPS cap: ${gifFps}fps", fontSize = 11.sp, color = palette.accentSky)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = startMsText, onValueChange = { startMsText = it.filter { c -> c.isDigit() } }, label = { Text("Start (ms)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = endMsText, onValueChange = { endMsText = it.filter { c -> c.isDigit() } }, label = { Text("End (ms)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Slider(value = gifWidth.toFloat(), onValueChange = { gifWidth = it.toInt() }, valueRange = 160f..640f)
                    Slider(value = gifFps.toFloat(), onValueChange = { gifFps = it.toInt() }, valueRange = 4f..15f)
                    Spacer(Modifier.height(6.dp))
                    GlassPill(
                        text = "Export Animated GIF",
                        accented = true,
                        enabled = !isBusy && pickedVideos.isNotEmpty(),
                        onClick = {
                            val u = pickedVideos.firstOrNull() ?: return@GlassPill
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val bytes = VideoToolkitEngine.exportShortClipAsGif(
                                        ctx, u,
                                        startMs = startMsText.toLongOrNull() ?: 0L,
                                        endMs = endMsText.toLongOrNull() ?: 4000L,
                                        maxWidth = gifWidth,
                                        fps = gifFps,
                                    )
                                    saveFile("Croply_Clip_${System.currentTimeMillis()}.gif", "image/gif", bytes)
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("GIF failed: ${t.message ?: "error"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "video_scale_down" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Scale Down Only (No Fake Upscale · Batch)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text("Smaller videos stay at their native resolution — never upscaled.", fontSize = 11.sp, color = palette.secondaryInk)
                    ScrollablePillRow {
                        GlassChip("1080p max", scaleCap == 1080, { scaleCap = 1080 })
                        GlassChip("720p max", scaleCap == 720, { scaleCap = 720 })
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = if (pickedVideos.size > 1) "Batch Scale (${pickedVideos.size})" else "Scale Video",
                        accented = true,
                        enabled = !isBusy && pickedVideos.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    pickedVideos.forEachIndexed { idx, uri ->
                                        val bytes = VideoToolkitEngine.renderProcessedVideo(ctx, uri, maxEdgeCap = scaleCap)
                                        saveFile("Croply_${scaleCap}p_${idx + 1}_${System.currentTimeMillis()}.mp4", "video/mp4", bytes)
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "video_speed" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Video Speed (0.25× – 3× · Batch)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text("Speed: ${"%.2f".format(speed)}×", fontSize = 12.sp, color = palette.accentSky)
                    Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.25f..3.0f)
                    ScrollablePillRow {
                        listOf(0.25f, 0.5f, 1.0f, 1.5f, 2.0f, 3.0f).forEach { sp ->
                            GlassChip("${sp}×", kotlin.math.abs(speed - sp) < 0.03f, { speed = sp })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = if (pickedVideos.size > 1) "Batch Speed (${pickedVideos.size})" else "Export Speed",
                        accented = true,
                        enabled = !isBusy && pickedVideos.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    pickedVideos.forEachIndexed { idx, uri ->
                                        val bytes = VideoToolkitEngine.renderProcessedVideo(ctx, uri, speed = speed, maxEdgeCap = 720)
                                        saveFile("Croply_Speed_${idx + 1}_${System.currentTimeMillis()}.mp4", "video/mp4", bytes)
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "video_aspect" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Aspect Ratio (Batch)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    ScrollablePillRow {
                        VideoAspectPreset.entries.forEach { ap ->
                            GlassChip(ap.label, aspectPreset == ap, { aspectPreset = ap })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = if (pickedVideos.size > 1) "Batch Export (${pickedVideos.size})" else "Export Aspect",
                        accented = true,
                        enabled = !isBusy && pickedVideos.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    pickedVideos.forEachIndexed { idx, uri ->
                                        val bytes = VideoToolkitEngine.renderProcessedVideo(ctx, uri, aspectPreset = aspectPreset, maxEdgeCap = 1080)
                                        saveFile("Croply_Aspect_${idx + 1}_${System.currentTimeMillis()}.mp4", "video/mp4", bytes)
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "video_strip_meta" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Strip Location & Metadata (Batch)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text("Lossless remux into a clean MP4 container without GPS/location/device metadata.", fontSize = 11.sp, color = palette.secondaryInk)
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = if (pickedVideos.size > 1) "Batch Strip (${pickedVideos.size})" else "Strip Metadata",
                        accented = true,
                        enabled = !isBusy && pickedVideos.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    pickedVideos.forEachIndexed { idx, uri ->
                                        val bytes = VideoToolkitEngine.remuxClip(ctx, uri, keepAudio = true)
                                        saveFile("Croply_Clean_${idx + 1}_${System.currentTimeMillis()}.mp4", "video/mp4", bytes)
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "video_save_frame" -> {
                val maxMs = (activeMeta?.durationMs ?: 10_000L).toFloat().coerceAtLeast(1000f)
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Save Frame as Image", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text("Timestamp: ${frameTimeMs.toLong()} ms (${"%.2f".format(frameTimeMs / 1000.0)}s)", fontSize = 11.sp, color = palette.accentSky)
                    Slider(
                        value = frameTimeMs.coerceIn(0f, maxMs),
                        onValueChange = { frameTimeMs = it },
                        onValueChangeFinished = {
                            val u = pickedVideos.firstOrNull() ?: return@Slider
                            scope.launch {
                                previewFrame = VideoToolkitEngine.grabFrame(ctx, u, frameTimeMs.toLong(), 720)
                            }
                        },
                        valueRange = 0f..maxMs,
                    )
                    ScrollablePillRow {
                        GlassChip("PNG", frameSavePng, { frameSavePng = true })
                        GlassChip("JPEG", !frameSavePng, { frameSavePng = false })
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = "Save Current Frame",
                        accented = true,
                        enabled = !isBusy && pickedVideos.isNotEmpty(),
                        onClick = {
                            val u = pickedVideos.firstOrNull() ?: return@GlassPill
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val bmp = VideoToolkitEngine.grabFrame(ctx, u, frameTimeMs.toLong(), 2160)
                                        ?: error("Could not read frame")
                                    val baos = ByteArrayOutputStream()
                                    if (frameSavePng) bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
                                    else bmp.compress(Bitmap.CompressFormat.JPEG, 94, baos)
                                    if (!bmp.isRecycled) bmp.recycle()
                                    val ext = if (frameSavePng) "png" else "jpg"
                                    val mime = if (frameSavePng) "image/png" else "image/jpeg"
                                    saveFile("Croply_Frame_${System.currentTimeMillis()}.$ext", mime, baos.toByteArray())
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "video_titles" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Burned-In Timed Titles (${titles.size})", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    OutlinedTextField(value = draftTitleText, onValueChange = { draftTitleText = it }, label = { Text("Title text") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = draftTitleStart, onValueChange = { draftTitleStart = it.filter { c -> c.isDigit() } }, label = { Text("Start (ms)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = draftTitleEnd, onValueChange = { draftTitleEnd = it.filter { c -> c.isDigit() } }, label = { Text("End (ms)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    ScrollablePillRow {
                        GlassChip("Top", draftTitlePos < 0.3f, { draftTitlePos = 0.16f })
                        GlassChip("Center", draftTitlePos in 0.3f..0.7f, { draftTitlePos = 0.50f })
                        GlassChip("Bottom", draftTitlePos > 0.7f, { draftTitlePos = 0.85f })
                        GlassPill("+ Add Title", onClick = {
                            if (draftTitleText.isNotBlank()) {
                                titles.add(VideoTitleOverlay(draftTitleText.trim(), draftTitleStart.toLongOrNull() ?: 0L, draftTitleEnd.toLongOrNull() ?: 4000L, draftTitlePos))
                                draftTitleText = ""
                            }
                        })
                    }
                    titles.forEachIndexed { i, t ->
                        Text("${i + 1}. \"${t.text}\" (${t.startMs}–${t.endMs}ms)", fontSize = 11.sp, color = palette.accentSky)
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = "Burn Titles & Export",
                        accented = true,
                        enabled = !isBusy && pickedVideos.isNotEmpty() && titles.isNotEmpty(),
                        onClick = {
                            val u = pickedVideos.firstOrNull() ?: return@GlassPill
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val bytes = VideoToolkitEngine.renderProcessedVideo(ctx, u, maxEdgeCap = 720, titles = titles.toList())
                                    saveFile("Croply_Titles_${System.currentTimeMillis()}.mp4", "video/mp4", bytes)
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "video_blur_box" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Blur / Cover Box (Face, Plate, Screen)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    ScrollablePillRow {
                        GlassChip("Mosaic Blur", blurPixelate, { blurPixelate = true })
                        GlassChip("Solid Black", !blurPixelate, { blurPixelate = false })
                        GlassChip("Whole Clip", blurWholeClip, { blurWholeClip = true })
                        GlassChip("Time Range", !blurWholeClip, { blurWholeClip = false })
                    }
                    if (!blurWholeClip) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = startMsText, onValueChange = { startMsText = it.filter { c -> c.isDigit() } }, label = { Text("Start (ms)") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = endMsText, onValueChange = { endMsText = it.filter { c -> c.isDigit() } }, label = { Text("End (ms)") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                    }
                    Text("Left ${(blurLeft * 100).toInt()}% · Right ${(blurRight * 100).toInt()}%", fontSize = 10.sp, color = palette.secondaryInk)
                    Slider(value = blurLeft, onValueChange = { blurLeft = it.coerceAtMost(blurRight - 0.05f) }, valueRange = 0f..0.95f)
                    Slider(value = blurRight, onValueChange = { blurRight = it.coerceAtLeast(blurLeft + 0.05f) }, valueRange = 0.05f..1f)
                    Text("Top ${(blurTop * 100).toInt()}% · Bottom ${(blurBottom * 100).toInt()}%", fontSize = 10.sp, color = palette.secondaryInk)
                    Slider(value = blurTop, onValueChange = { blurTop = it.coerceAtMost(blurBottom - 0.05f) }, valueRange = 0f..0.95f)
                    Slider(value = blurBottom, onValueChange = { blurBottom = it.coerceAtLeast(blurTop + 0.05f) }, valueRange = 0.05f..1f)
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = "Apply Blur Box & Export",
                        accented = true,
                        enabled = !isBusy && pickedVideos.isNotEmpty(),
                        onClick = {
                            val u = pickedVideos.firstOrNull() ?: return@GlassPill
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val box = VideoBlurBoxConfig(
                                        left = blurLeft,
                                        top = blurTop,
                                        right = blurRight,
                                        bottom = blurBottom,
                                        pixelate = blurPixelate,
                                        startMs = if (blurWholeClip) 0L else (startMsText.toLongOrNull() ?: 0L),
                                        endMs = if (blurWholeClip) Long.MAX_VALUE else (endMsText.toLongOrNull() ?: Long.MAX_VALUE),
                                    )
                                    val bytes = VideoToolkitEngine.renderProcessedVideo(ctx, u, maxEdgeCap = 720, blurBox = box)
                                    saveFile("Croply_BlurBox_${System.currentTimeMillis()}.mp4", "video/mp4", bytes)
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "video_compress" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Compress & Fit Under Size (Batch)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    ScrollablePillRow {
                        GlassChip("Quality Slider", !useFitUnderSize, { useFitUnderSize = false })
                        GlassChip("Fit Under Size (MB)", useFitUnderSize, { useFitUnderSize = true })
                    }
                    if (!useFitUnderSize) {
                        Text("Quality: ${(compressQuality * 100).toInt()}%", fontSize = 11.sp, color = palette.accentSky)
                        Slider(value = compressQuality, onValueChange = { compressQuality = it }, valueRange = 0.1f..1f)
                    } else {
                        OutlinedTextField(
                            value = targetSizeMbText,
                            onValueChange = { targetSizeMbText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("Fit under size (MB, e.g. 25)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = if (pickedVideos.size > 1) "Batch Compress (${pickedVideos.size})" else "Compress Video",
                        accented = true,
                        enabled = !isBusy && pickedVideos.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    pickedVideos.forEachIndexed { idx, uri ->
                                        val bytes = if (useFitUnderSize) {
                                            val target = ((targetSizeMbText.toDoubleOrNull() ?: 25.0) * 1024 * 1024).toLong().coerceAtLeast(100_000L)
                                            val (b, desc) = VideoToolkitEngine.compressToTargetSize(ctx, uri, target, compressQuality)
                                            onToast("Encoded $desc")
                                            b
                                        } else {
                                            val br = (400_000 + compressQuality * 3_600_000).toInt()
                                            VideoToolkitEngine.renderProcessedVideo(ctx, uri, maxEdgeCap = if (compressQuality > 0.65f) 1080 else 720, bitrateBps = br)
                                        }
                                        saveFile("Croply_Comp_${idx + 1}_${System.currentTimeMillis()}.mp4", "video/mp4", bytes)
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "video_slideshow" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Slideshow Maker (${pickedImages.size} images)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text("Still images · duration per slide · optional background audio.", fontSize = 11.sp, color = palette.secondaryInk)
                    Spacer(Modifier.height(6.dp))
                    ScrollablePillRow {
                        GlassPill("+ Add Images", accented = true, onClick = { imagePicker.launch(arrayOf("image/*")) })
                        GlassPill(if (audioTrackUri != null) "Audio Added ✓" else "+ Optional Audio", onClick = { audioPicker.launch(arrayOf("audio/*")) })
                        if (pickedImages.isNotEmpty()) GlassPill("Clear", onClick = { pickedImages.clear() })
                    }
                    Text("Duration per slide: ${"%.1f".format(slideDurationSec)}s", fontSize = 11.sp, color = palette.accentSky)
                    Slider(value = slideDurationSec, onValueChange = { slideDurationSec = it }, valueRange = 1f..10f)
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = "Export Slideshow MP4",
                        accented = true,
                        enabled = !isBusy && pickedImages.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val bmps = pickedImages.mapNotNull { ImageIO.decodePreview(ctx.applicationContext.contentResolver, it, 1280) }
                                    try {
                                        val bytes = VideoToolkitEngine.createSlideshow(ctx, bmps, slideDurationSec, audioUri = audioTrackUri)
                                        saveFile("Croply_Slideshow_${System.currentTimeMillis()}.mp4", "video/mp4", bytes)
                                    } finally {
                                        bmps.forEach { if (!it.isRecycled) it.recycle() }
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }
        }
    }
}
