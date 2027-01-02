package com.glassedit.app.ui.editor

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.data.imageio.ImageIO
import com.glassedit.app.processing.utility.AudioMetadataInfo
import com.glassedit.app.processing.utility.AudioOutputFormat
import com.glassedit.app.processing.utility.AudioToolkitEngine
import com.glassedit.app.processing.utility.ChannelMode
import com.glassedit.app.processing.utility.CrossFeatureEngine
import com.glassedit.app.ui.ScrollablePillRow
import com.glassedit.app.ui.glass.GlassCard
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.glass.GlassPill
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.domain.usecase.OutputPathProvider
import com.glassedit.domain.usecase.SaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun AudioToolkitScreen(
    toolId: String,
    initialAudioUri: Uri? = null,
    onConsumeInitialAudioUri: () -> Unit = {},
    outputProvider: OutputPathProvider,
    isBusy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onToast: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalGlassPalette.current

    val pickedUris = remember(toolId) { mutableStateListOf<Uri>() }
    val audioNames = rememberUriDisplayNames(pickedUris, fallbackPrefix = "audio")
    var activeMeta by remember(toolId) { mutableStateOf<AudioMetadataInfo?>(null) }
    var waveformPeaks by remember(toolId) { mutableStateOf(FloatArray(0)) }
    var waveZoom by remember(toolId) { mutableFloatStateOf(1f) }
    var waveOffset by remember(toolId) { mutableFloatStateOf(0f) }

    // Shared tool params
    var startMsText by remember(toolId) { mutableStateOf("0") }
    var endMsText by remember(toolId) { mutableStateOf("5000") }
    var isCutMode by remember(toolId) { mutableStateOf(false) }

    var peakNormalize by remember(toolId) { mutableStateOf(true) }
    var gainDb by remember(toolId) { mutableFloatStateOf(3f) }

    var outFormat by remember(toolId) { mutableStateOf(AudioOutputFormat.M4A) }
    var channelMode by remember(toolId) { mutableStateOf(ChannelMode.MONO) }
    var highPassHz by remember(toolId) { mutableFloatStateOf(90f) }
    var speed by remember(toolId) { mutableFloatStateOf(1.0f) }

    var compressQuality by remember(toolId) { mutableFloatStateOf(0.75f) }
    var targetSizeMbText by remember(toolId) { mutableStateOf("25") }
    var useFitUnderSize by remember(toolId) { mutableStateOf(false) }

    var tagTitle by remember(toolId) { mutableStateOf("") }
    var tagArtist by remember(toolId) { mutableStateOf("") }
    var tagAlbum by remember(toolId) { mutableStateOf("") }
    var stripCover by remember(toolId) { mutableStateOf(false) }
    var coverUri by remember(toolId) { mutableStateOf<Uri?>(null) }

    var fadeInMs by remember(toolId) { mutableFloatStateOf(1000f) }
    var fadeOutMs by remember(toolId) { mutableFloatStateOf(1500f) }

    val multiPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { if (it !in pickedUris) pickedUris.add(it) }
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) { coverUri = uri; stripCover = false }
    }

    suspend fun saveAudio(fileName: String, mime: String, bytes: ByteArray) {
        when (val res = outputProvider.writeBytes(fileName, mime, bytes)) {
            is SaveResult.Success -> onToast("Saved ${res.finalFileName} (${CrossFeatureEngine.formatBytes(bytes.size.toLong())})")
            is SaveResult.Failure -> onToast("Save failed: ${res.message}")
        }
    }

    // Consume extracted audio handed off straight from Video Toolkit
    LaunchedEffect(initialAudioUri) {
        val incoming = initialAudioUri ?: return@LaunchedEffect
        if (incoming !in pickedUris) pickedUris.add(0, incoming)
        onConsumeInitialAudioUri()
        onToast("Loaded extracted audio into Audio Toolkit")
    }

    // Load metadata + waveform peaks for first file
    val firstUri = pickedUris.firstOrNull()
    LaunchedEffect(firstUri) {
        val u = firstUri ?: run { activeMeta = null; waveformPeaks = FloatArray(0); return@LaunchedEffect }
        try {
            val meta = AudioToolkitEngine.readMetadata(ctx, u)
            activeMeta = meta
            if (meta.durationMs > 0L) endMsText = meta.durationMs.toString()
            if (meta.title.isNotBlank() && tagTitle.isBlank()) tagTitle = meta.title
            if (meta.artist.isNotBlank() && tagArtist.isBlank()) tagArtist = meta.artist
            if (meta.album.isNotBlank() && tagAlbum.isBlank()) tagAlbum = meta.album
            val pcm = AudioToolkitEngine.decodeToPcm(ctx, u)
            waveformPeaks = AudioToolkitEngine.extractWaveformPeaks(pcm, 240)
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
        // File picker + batch queue card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Audio Queue (${pickedUris.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text("M4A · MP3 · WAV · OGG · 100% offline", fontSize = 10.sp, color = palette.secondaryInk)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlassPill("+ Add Audio", accented = true, onClick = { multiPicker.launch(arrayOf("audio/*")) })
                    if (pickedUris.isNotEmpty()) GlassPill("Clear", onClick = { pickedUris.clear() })
                }
            }
            pickedUris.forEachIndexed { idx, uri ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Audiotrack, null, tint = palette.accentSky, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        audioNames[uri] ?: "audio_${idx + 1}",
                        fontSize = 11.sp,
                        color = palette.primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { pickedUris.removeAt(idx) }, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Rounded.Delete, "Remove", tint = palette.secondaryInk, modifier = Modifier.size(15.dp))
                    }
                }
            }
            activeMeta?.let { m ->
                Spacer(Modifier.height(4.dp))
                Text(
                    "Duration: ${m.durationMs} ms (${"%.2f".format(m.durationMs / 1000.0)}s) · ${m.sampleRate} Hz · ${CrossFeatureEngine.formatBytes(m.sizeBytes)}",
                    fontSize = 10.sp,
                    color = palette.accentSky,
                )
            }
        }

        // Zoomable Waveform View (available across Trim/Cut/Merge & Fade)
        if (waveformPeaks.isNotEmpty() && (toolId == "audio_trim_merge" || toolId == "audio_fade")) {
            val durMs = (activeMeta?.durationMs ?: 10_000L).coerceAtLeast(1L)
            val startVal = startMsText.toLongOrNull()?.coerceIn(0L, durMs) ?: 0L
            val endVal = endMsText.toLongOrNull()?.coerceIn(startVal, durMs) ?: durMs

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Waveform View (${"%.1f".format(waveZoom)}×)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                    Text("${startVal}ms – ${endVal}ms", fontSize = 10.sp, color = palette.accentSky)
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0E1420))
                        .border(1.dp, palette.edgeHighlight, RoundedCornerShape(12.dp))
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                waveZoom = (waveZoom * zoom).coerceIn(1f, 16f)
                                val maxOff = (1f - 1f / waveZoom).coerceAtLeast(0f)
                                waveOffset = (waveOffset - pan.x / (size.width * waveZoom.coerceAtLeast(1f))).coerceIn(0f, maxOff)
                            }
                        },
                ) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 8.dp)) {
                        val w = size.width
                        val h = size.height
                        val mid = h * 0.5f
                        val visibleFrac = 1f / waveZoom
                        val visStart = waveOffset.coerceIn(0f, (1f - visibleFrac).coerceAtLeast(0f))
                        val visEnd = (visStart + visibleFrac).coerceAtMost(1f)
                        val startFrac = startVal.toFloat() / durMs
                        val endFrac = endVal.toFloat() / durMs

                        val n = waveformPeaks.size
                        for (i in 0 until n) {
                            val frac = i.toFloat() / n
                            if (frac < visStart || frac > visEnd) continue
                            val x = ((frac - visStart) / (visEnd - visStart).coerceAtLeast(0.001f)) * w
                            val barH = waveformPeaks[i] * h * 0.9f
                            val inRange = frac in startFrac..endFrac
                            val barColor = if (inRange) {
                                if (isCutMode) Color(0xFFEF4444) else Color(0xFF38BDF8)
                            } else Color(0xFF475569)
                            drawLine(barColor, Offset(x, mid - barH * 0.5f), Offset(x, mid + barH * 0.5f), strokeWidth = (w / (n * visibleFrac)).coerceIn(2f, 8f))
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Waveform Zoom", fontSize = 10.sp, color = palette.secondaryInk)
                Slider(value = waveZoom, onValueChange = { waveZoom = it }, valueRange = 1f..16f)
                // Millisecond steppers
                ScrollablePillRow {
                    GlassChip("Start -100ms", false, { startMsText = (startVal - 100L).coerceAtLeast(0L).toString() })
                    GlassChip("Start -10ms", false, { startMsText = (startVal - 10L).coerceAtLeast(0L).toString() })
                    GlassChip("Start +10ms", false, { startMsText = (startVal + 10L).coerceAtMost(endVal).toString() })
                    GlassChip("End -10ms", false, { endMsText = (endVal - 10L).coerceAtLeast(startVal).toString() })
                    GlassChip("End +10ms", false, { endMsText = (endVal + 10L).coerceAtMost(durMs).toString() })
                    GlassChip("End +100ms", false, { endMsText = (endVal + 100L).coerceAtMost(durMs).toString() })
                }
            }
        }

        // Tool-specific controls
        when (toolId) {
            "audio_trim_merge" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Trim, Cut & Merge Audio", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    ScrollablePillRow {
                        GlassChip("Keep Range (Trim)", !isCutMode, { isCutMode = false })
                        GlassChip("Cut Middle (Close Gap)", isCutMode, { isCutMode = true })
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startMsText,
                            onValueChange = { startMsText = it.filter { c -> c.isDigit() } },
                            label = { Text("Start (ms)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = endMsText,
                            onValueChange = { endMsText = it.filter { c -> c.isDigit() } },
                            label = { Text("End (ms)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    ScrollablePillRow {
                        AudioOutputFormat.entries.forEach { f ->
                            GlassChip(f.label, outFormat == f, { outFormat = f })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ScrollablePillRow {
                        GlassPill(
                            text = if (isCutMode) "Export Cut Audio" else "Export Trimmed",
                            accented = true,
                            enabled = !isBusy && pickedUris.isNotEmpty(),
                            onClick = {
                                val u = pickedUris.firstOrNull() ?: return@GlassPill
                                scope.launch {
                                    onBusyChange(true)
                                    try {
                                        val pcm = AudioToolkitEngine.decodeToPcm(ctx, u)
                                        val s = startMsText.toLongOrNull() ?: 0L
                                        val e = endMsText.toLongOrNull() ?: pcm.durationMs
                                        val outPcm = if (isCutMode) AudioToolkitEngine.cutMiddle(pcm, s, e) else AudioToolkitEngine.trim(pcm, s, e)
                                        val (bytes, fmt) = AudioToolkitEngine.encodeWithFormat(ctx, outPcm, outFormat)
                                        saveAudio("Croply_${if (isCutMode) "Cut" else "Trim"}_${System.currentTimeMillis()}.${fmt.ext}", fmt.mime, bytes)
                                    } catch (ce: CancellationException) { throw ce }
                                    catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                    finally { onBusyChange(false) }
                                }
                            },
                        )
                        GlassPill(
                            text = "Merge All (${pickedUris.size})",
                            enabled = !isBusy && pickedUris.size >= 2,
                            onClick = {
                                scope.launch {
                                    onBusyChange(true)
                                    try {
                                        val clips = pickedUris.map { AudioToolkitEngine.decodeToPcm(ctx, it) }
                                        val merged = AudioToolkitEngine.merge(clips)
                                        val (bytes, fmt) = AudioToolkitEngine.encodeWithFormat(ctx, merged, outFormat)
                                        saveAudio("Croply_Merged_${System.currentTimeMillis()}.${fmt.ext}", fmt.mime, bytes)
                                    } catch (ce: CancellationException) { throw ce }
                                    catch (t: Throwable) { onToast("Merge failed: ${t.message ?: "error"}") }
                                    finally { onBusyChange(false) }
                                }
                            },
                        )
                    }
                }
            }

            "audio_normalize" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Normalize & Gain (Batch)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    ScrollablePillRow {
                        GlassChip("Peak Normalize (-0.4 dB)", peakNormalize, { peakNormalize = true })
                        GlassChip("Manual Gain Slider", !peakNormalize, { peakNormalize = false })
                    }
                    if (!peakNormalize) {
                        Text("Gain: ${if (gainDb >= 0) "+" else ""}${"%.1f".format(gainDb)} dB", fontSize = 12.sp, color = palette.accentSky)
                        Slider(value = gainDb, onValueChange = { gainDb = it }, valueRange = -18f..18f)
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = if (pickedUris.size > 1) "Batch Normalize (${pickedUris.size})" else "Apply Normalize",
                        accented = true,
                        enabled = !isBusy && pickedUris.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    pickedUris.forEachIndexed { idx, uri ->
                                        val pcm = AudioToolkitEngine.decodeToPcm(ctx, uri)
                                        val norm = AudioToolkitEngine.normalizeOrGain(pcm, peakNormalize, gainDb)
                                        val (bytes, fmt) = AudioToolkitEngine.encodeWithFormat(ctx, norm, outFormat)
                                        saveAudio("Croply_Norm_${idx + 1}_${System.currentTimeMillis()}.${fmt.ext}", fmt.mime, bytes)
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "audio_convert" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Format Convert (Batch)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text("*Android SDK encodes M4A/WAV/OGG natively offline; MP3 exports compact AAC M4A.", fontSize = 10.sp, color = palette.secondaryInk)
                    Spacer(Modifier.height(6.dp))
                    ScrollablePillRow {
                        AudioOutputFormat.entries.forEach { f ->
                            GlassChip(f.label, outFormat == f, { outFormat = f })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = if (pickedUris.size > 1) "Batch Convert (${pickedUris.size})" else "Convert Audio",
                        accented = true,
                        enabled = !isBusy && pickedUris.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    pickedUris.forEachIndexed { idx, uri ->
                                        val pcm = AudioToolkitEngine.decodeToPcm(ctx, uri)
                                        val (bytes, fmt) = AudioToolkitEngine.encodeWithFormat(ctx, pcm, outFormat)
                                        saveAudio("Croply_Conv_${idx + 1}_${System.currentTimeMillis()}.${fmt.ext}", fmt.mime, bytes)
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Convert failed: ${t.message ?: "error"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "audio_channels" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Mono / Stereo & Channel Split (Batch)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    ScrollablePillRow {
                        ChannelMode.entries.forEach { cm ->
                            GlassChip(cm.label, channelMode == cm, { channelMode = cm })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = if (pickedUris.size > 1) "Batch Apply (${pickedUris.size})" else "Export Audio",
                        accented = true,
                        enabled = !isBusy && pickedUris.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    pickedUris.forEachIndexed { idx, uri ->
                                        val pcm = AudioToolkitEngine.decodeToPcm(ctx, uri)
                                        val outPcm = AudioToolkitEngine.convertChannels(pcm, channelMode)
                                        val (bytes, fmt) = AudioToolkitEngine.encodeWithFormat(ctx, outPcm, outFormat)
                                        saveAudio("Croply_Ch_${idx + 1}_${System.currentTimeMillis()}.${fmt.ext}", fmt.mime, bytes)
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "audio_highpass" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("High-Pass Rumble Filter (Batch)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text("Cutoff: ${highPassHz.toInt()} Hz (drops mic rumble & handling noise)", fontSize = 11.sp, color = palette.accentSky)
                    Slider(value = highPassHz, onValueChange = { highPassHz = it }, valueRange = 40f..320f)
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = if (pickedUris.size > 1) "Batch High-Pass (${pickedUris.size})" else "Apply High-Pass",
                        accented = true,
                        enabled = !isBusy && pickedUris.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    pickedUris.forEachIndexed { idx, uri ->
                                        val pcm = AudioToolkitEngine.decodeToPcm(ctx, uri)
                                        val outPcm = AudioToolkitEngine.applyHighPass(pcm, highPassHz)
                                        val (bytes, fmt) = AudioToolkitEngine.encodeWithFormat(ctx, outPcm, outFormat)
                                        saveAudio("Croply_HPF_${idx + 1}_${System.currentTimeMillis()}.${fmt.ext}", fmt.mime, bytes)
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "audio_speed" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Audio Speed (0.25× – 3× · Batch)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text("Speed: ${"%.2f".format(speed)}×", fontSize = 12.sp, color = palette.accentSky)
                    Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.25f..3.0f)
                    ScrollablePillRow {
                        listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f).forEach { sp ->
                            GlassChip("${sp}×", kotlin.math.abs(speed - sp) < 0.03f, { speed = sp })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = if (pickedUris.size > 1) "Batch Speed (${pickedUris.size})" else "Export Speed",
                        accented = true,
                        enabled = !isBusy && pickedUris.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    pickedUris.forEachIndexed { idx, uri ->
                                        val pcm = AudioToolkitEngine.decodeToPcm(ctx, uri)
                                        val outPcm = AudioToolkitEngine.changeSpeed(pcm, speed)
                                        val (bytes, fmt) = AudioToolkitEngine.encodeWithFormat(ctx, outPcm, outFormat)
                                        saveAudio("Croply_Speed_${idx + 1}_${System.currentTimeMillis()}.${fmt.ext}", fmt.mime, bytes)
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "audio_compress" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Compress & Fit Under Size (Batch)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    ScrollablePillRow {
                        GlassChip("Quality Slider", !useFitUnderSize, { useFitUnderSize = false })
                        GlassChip("Fit Under Size (MB)", useFitUnderSize, { useFitUnderSize = true })
                    }
                    if (!useFitUnderSize) {
                        val brKbps = (32 + (compressQuality * 224)).toInt()
                        Text("Quality: ${(compressQuality * 100).toInt()}% (~$brKbps kbps AAC)", fontSize = 11.sp, color = palette.accentSky)
                        Slider(value = compressQuality, onValueChange = { compressQuality = it }, valueRange = 0.05f..1.0f)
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
                        text = if (pickedUris.size > 1) "Batch Compress (${pickedUris.size})" else "Compress Audio",
                        accented = true,
                        enabled = !isBusy && pickedUris.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    pickedUris.forEachIndexed { idx, uri ->
                                        val pcm = AudioToolkitEngine.decodeToPcm(ctx, uri)
                                        val bytes = if (useFitUnderSize) {
                                            val targetBytes = ((targetSizeMbText.toDoubleOrNull() ?: 25.0) * 1024 * 1024).toLong().coerceAtLeast(32_000L)
                                            val (b, br) = AudioToolkitEngine.compressToTargetSize(ctx, pcm, targetBytes)
                                            onToast("Encoded at ${br / 1000} kbps")
                                            b
                                        } else {
                                            val br = (32_000 + (compressQuality * 224_000)).toInt()
                                            AudioToolkitEngine.encodeAacM4a(ctx, pcm, br)
                                        }
                                        saveAudio("Croply_Comp_${idx + 1}_${System.currentTimeMillis()}.m4a", "audio/mp4", bytes)
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "audio_tags" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Tags & Cover Art (Batch)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    OutlinedTextField(value = tagTitle, onValueChange = { tagTitle = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = tagArtist, onValueChange = { tagArtist = it }, label = { Text("Artist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = tagAlbum, onValueChange = { tagAlbum = it }, label = { Text("Album") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    ScrollablePillRow {
                        GlassPill(if (coverUri != null) "Cover Selected ✓" else "Add Cover Art", onClick = { coverPicker.launch("image/*") })
                        GlassChip("Strip Cover Art", stripCover, { stripCover = !stripCover; if (stripCover) coverUri = null })
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = if (pickedUris.size > 1) "Batch Save Tagged WAV (${pickedUris.size})" else "Save Tagged WAV",
                        accented = true,
                        enabled = !isBusy && pickedUris.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    pickedUris.forEachIndexed { idx, uri ->
                                        val pcm = AudioToolkitEngine.decodeToPcm(ctx, uri)
                                        val wav = AudioToolkitEngine.encodeWavBytes(pcm, tagTitle, tagArtist, tagAlbum)
                                        saveAudio("Croply_Tagged_${idx + 1}_${System.currentTimeMillis()}.wav", "audio/wav", wav)
                                    }
                                    val cu = coverUri
                                    if (cu != null && !stripCover) {
                                        val bmp = ImageIO.decodePreview(ctx.applicationContext.contentResolver, cu, 1000)
                                        if (bmp != null) {
                                            val jpg = AudioToolkitEngine.encodeCoverArtJpeg(bmp)
                                            saveAudio("Croply_Cover_${System.currentTimeMillis()}.jpg", "image/jpeg", jpg)
                                            if (!bmp.isRecycled) bmp.recycle()
                                        }
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("Error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "audio_fade" -> {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Fade In & Fade Out (Batch)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text("Fade In: ${fadeInMs.toInt()} ms", fontSize = 11.sp, color = palette.accentSky)
                    Slider(value = fadeInMs, onValueChange = { fadeInMs = it }, valueRange = 0f..8000f)
                    Text("Fade Out: ${fadeOutMs.toInt()} ms", fontSize = 11.sp, color = palette.accentSky)
                    Slider(value = fadeOutMs, onValueChange = { fadeOutMs = it }, valueRange = 0f..8000f)
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = if (pickedUris.size > 1) "Batch Fade (${pickedUris.size})" else "Apply Fade",
                        accented = true,
                        enabled = !isBusy && pickedUris.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    pickedUris.forEachIndexed { idx, uri ->
                                        val pcm = AudioToolkitEngine.decodeToPcm(ctx, uri)
                                        val outPcm = AudioToolkitEngine.applyFade(pcm, fadeInMs.toLong(), fadeOutMs.toLong())
                                        val (bytes, fmt) = AudioToolkitEngine.encodeWithFormat(ctx, outPcm, outFormat)
                                        saveAudio("Croply_Fade_${idx + 1}_${System.currentTimeMillis()}.${fmt.ext}", fmt.mime, bytes)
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
