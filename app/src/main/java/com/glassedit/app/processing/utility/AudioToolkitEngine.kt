package com.glassedit.app.processing.utility

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class AudioOutputFormat(val label: String, val ext: String, val mime: String) {
    M4A("M4A (AAC)", "m4a", "audio/mp4"),
    WAV("WAV (Lossless)", "wav", "audio/wav"),
    OGG("OGG (Opus)", "ogg", "audio/ogg"),
    MP3("MP3*", "m4a", "audio/mp4"), // Android SDK has no built-in MP3 encoder; safely outputs compact AAC M4A offline
}

enum class ChannelMode(val label: String) {
    STEREO("Mono → Stereo"),
    MONO("Stereo → Mono"),
    KEEP_LEFT("Keep Left"),
    KEEP_RIGHT("Keep Right"),
}

data class AudioMetadataInfo(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0L,
    val sampleRate: Int = 44100,
    val channels: Int = 2,
    val bitrateBps: Int = 0,
    val sizeBytes: Long = 0L,
)

class AudioPcm(
    val samples: ShortArray, // interleaved PCM 16-bit
    val sampleRate: Int,
    val channels: Int,
) {
    val frameCount: Int get() = if (channels <= 0) 0 else samples.size / channels
    val durationMs: Long get() = if (sampleRate <= 0) 0L else (frameCount * 1000L) / sampleRate
}

/**
 * 100% offline Android SDK audio DSP & transcoding engine (zero external binaries/network).
 */
object AudioToolkitEngine {

    private const val MAX_DECODE_SECONDS = 600 // safety cap: 10 min PCM in RAM

    suspend fun readMetadata(context: Context, uri: Uri): AudioMetadataInfo = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(appCtx, uri)
            val title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
            val artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
            val album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty()
            val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val sr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull() ?: 44100
            val br = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            val sz = runCatching {
                appCtx.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
            }.getOrDefault(0L)
            AudioMetadataInfo(title = title, artist = artist, album = album, durationMs = dur, sampleRate = sr, channels = 2, bitrateBps = br, sizeBytes = sz)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            AudioMetadataInfo()
        } finally {
            runCatching { mmr.release() }
        }
    }

    /** Decodes any Android-supported audio file into interleaved 16-bit PCM. */
    suspend fun decodeToPcm(context: Context, uri: Uri): AudioPcm = withContext(Dispatchers.Default) {
        val appCtx = context.applicationContext
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(appCtx, uri, null)
            var trackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            require(trackIndex >= 0 && trackFormat != null) { "No audio track found" }
            extractor.selectTrack(trackIndex)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: error("Audio track missing MIME type")
            val sampleRate = if (trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            val channels = if (trackFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2) else 2

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            val outBytes = ByteArrayOutputStream(256 * 1024)
            val maxBytes = sampleRate * channels * 2 * MAX_DECODE_SECONDS
            var sawInputEos = false
            var sawOutputEos = false
            var outSr = sampleRate
            var outCh = channels

            while (!sawOutputEos) {
                coroutineContext.ensureActive()
                if (!sawInputEos) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx) ?: continue
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEos = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = codec.outputFormat
                        if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) outSr = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) outCh = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0 && outBytes.size() < maxBytes) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val chunk = ByteArray(info.size)
                            outBuf.get(chunk)
                            outBytes.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) sawOutputEos = true
                    }
                }
            }
            val raw = outBytes.toByteArray()
            val sampleCount = raw.size / 2
            val shorts = ShortArray(sampleCount)
            ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
            AudioPcm(shorts, outSr, outCh)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** Downsamples PCM into normalized peak bars [0f..1f] for the zoomable WaveformView. */
    fun extractWaveformPeaks(pcm: AudioPcm, bucketCount: Int = 240): FloatArray {
        val frames = pcm.frameCount
        if (frames == 0 || bucketCount <= 0) return FloatArray(0)
        val out = FloatArray(bucketCount)
        val step = max(1, frames / bucketCount)
        val ch = pcm.channels
        var globalMax = 1f
        for (b in 0 until bucketCount) {
            val start = (b.toLong() * frames / bucketCount).toInt()
            val end = min(frames, start + step)
            var peak = 0
            for (f in start until end) {
                val base = f * ch
                for (c in 0 until ch) {
                    val v = abs(pcm.samples[base + c].toInt())
                    if (v > peak) peak = v
                }
            }
            out[b] = peak.toFloat()
            if (peak > globalMax) globalMax = peak.toFloat()
        }
        for (b in out.indices) out[b] = (out[b] / globalMax).coerceIn(0f, 1f)
        return out
    }

    /** Keep only [startMs..endMs]. */
    fun trim(pcm: AudioPcm, startMs: Long, endMs: Long): AudioPcm {
        val ch = pcm.channels
        val startFrame = ((startMs.coerceAtLeast(0L) * pcm.sampleRate) / 1000L).toInt().coerceIn(0, pcm.frameCount)
        val endFrame = ((endMs.coerceAtLeast(startMs) * pcm.sampleRate) / 1000L).toInt().coerceIn(startFrame, pcm.frameCount)
        if (endFrame <= startFrame) return AudioPcm(ShortArray(0), pcm.sampleRate, ch)
        return AudioPcm(pcm.samples.copyOfRange(startFrame * ch, endFrame * ch), pcm.sampleRate, ch)
    }

    /** Cut out middle [cutStartMs..cutEndMs] and close the gap seamlessly. */
    fun cutMiddle(pcm: AudioPcm, cutStartMs: Long, cutEndMs: Long): AudioPcm {
        val ch = pcm.channels
        val sF = ((cutStartMs.coerceAtLeast(0L) * pcm.sampleRate) / 1000L).toInt().coerceIn(0, pcm.frameCount)
        val eF = ((cutEndMs.coerceAtLeast(cutStartMs) * pcm.sampleRate) / 1000L).toInt().coerceIn(sF, pcm.frameCount)
        val headLen = sF * ch
        val tailStart = eF * ch
        val tailLen = pcm.samples.size - tailStart
        val out = ShortArray(headLen + tailLen)
        System.arraycopy(pcm.samples, 0, out, 0, headLen)
        System.arraycopy(pcm.samples, tailStart, out, headLen, tailLen)
        return AudioPcm(out, pcm.sampleRate, ch)
    }

    /** Merge multiple PCM clips together (resamples to first clip's rate & channels). */
    fun merge(clips: List<AudioPcm>): AudioPcm {
        if (clips.isEmpty()) return AudioPcm(ShortArray(0), 44100, 2)
        val sr = clips.first().sampleRate
        val ch = clips.maxOf { it.channels }.coerceIn(1, 2)
        val aligned = clips.map { c ->
            val chFixed = if (c.channels == ch) c else convertChannels(c, if (ch == 2) ChannelMode.STEREO else ChannelMode.MONO)
            if (chFixed.sampleRate == sr) chFixed else resample(chFixed, sr)
        }
        val totalLen = aligned.sumOf { it.samples.size }
        val out = ShortArray(totalLen)
        var off = 0
        aligned.forEach { clip ->
            System.arraycopy(clip.samples, 0, out, off, clip.samples.size)
            off += clip.samples.size
        }
        return AudioPcm(out, sr, ch)
    }

    /** Peak normalize to target peak (e.g. 0.95f) or apply manual dB gain. */
    fun normalizeOrGain(pcm: AudioPcm, peakNormalize: Boolean, gainDb: Float): AudioPcm {
        val factor = if (peakNormalize) {
            var maxAbs = 1
            for (s in pcm.samples) {
                val a = abs(s.toInt())
                if (a > maxAbs) maxAbs = a
            }
            (32767f * 0.95f) / maxAbs.toFloat()
        } else {
            10.0.pow(gainDb.toDouble() / 20.0).toFloat()
        }
        val out = ShortArray(pcm.samples.size)
        for (i in pcm.samples.indices) {
            out[i] = (pcm.samples[i] * factor).toInt().coerceIn(-32768, 32767).toShort()
        }
        return AudioPcm(out, pcm.sampleRate, pcm.channels)
    }

    /** Convert Mono↔Stereo, Keep Left, or Keep Right. */
    fun convertChannels(pcm: AudioPcm, mode: ChannelMode): AudioPcm {
        return when (mode) {
            ChannelMode.STEREO -> {
                if (pcm.channels == 2) pcm
                else {
                    val out = ShortArray(pcm.samples.size * 2)
                    for (i in pcm.samples.indices) {
                        out[i * 2] = pcm.samples[i]
                        out[i * 2 + 1] = pcm.samples[i]
                    }
                    AudioPcm(out, pcm.sampleRate, 2)
                }
            }
            ChannelMode.MONO -> {
                if (pcm.channels == 1) pcm
                else {
                    val frames = pcm.frameCount
                    val out = ShortArray(frames)
                    for (f in 0 until frames) {
                        out[f] = ((pcm.samples[f * 2].toInt() + pcm.samples[f * 2 + 1].toInt()) / 2).toShort()
                    }
                    AudioPcm(out, pcm.sampleRate, 1)
                }
            }
            ChannelMode.KEEP_LEFT -> {
                if (pcm.channels == 1) pcm
                else {
                    val frames = pcm.frameCount
                    val out = ShortArray(frames)
                    for (f in 0 until frames) out[f] = pcm.samples[f * 2]
                    AudioPcm(out, pcm.sampleRate, 1)
                }
            }
            ChannelMode.KEEP_RIGHT -> {
                if (pcm.channels == 1) pcm
                else {
                    val frames = pcm.frameCount
                    val out = ShortArray(frames)
                    for (f in 0 until frames) out[f] = pcm.samples[f * 2 + 1]
                    AudioPcm(out, pcm.sampleRate, 1)
                }
            }
        }
    }

    /** 2nd-order Butterworth high-pass filter to remove rumble and handling noise. */
    fun applyHighPass(pcm: AudioPcm, cutoffHz: Float = 90f): AudioPcm {
        val fc = cutoffHz.coerceIn(20f, (pcm.sampleRate * 0.4f))
        val omega = 2.0 * PI * fc / pcm.sampleRate
        val sn = sin(omega)
        val cs = cos(omega)
        val alpha = sn / (2.0 * 0.70710678)
        val a0 = 1.0 + alpha
        val b0 = ((1.0 + cs) / 2.0) / a0
        val b1 = (-(1.0 + cs)) / a0
        val b2 = ((1.0 + cs) / 2.0) / a0
        val a1 = (-2.0 * cs) / a0
        val a2 = (1.0 - alpha) / a0

        val ch = pcm.channels
        val frames = pcm.frameCount
        val out = ShortArray(pcm.samples.size)
        for (c in 0 until ch) {
            var x1 = 0.0; var x2 = 0.0
            var y1 = 0.0; var y2 = 0.0
            for (f in 0 until frames) {
                val idx = f * ch + c
                val x0 = pcm.samples[idx].toDouble()
                val y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1; x1 = x0
                y2 = y1; y1 = y0
                out[idx] = y0.toInt().coerceIn(-32768, 32767).toShort()
            }
        }
        return AudioPcm(out, pcm.sampleRate, ch)
    }

    /** Smooth speed change from 0.25× to 3.0×. */
    fun changeSpeed(pcm: AudioPcm, speed: Float): AudioPcm {
        val sp = speed.coerceIn(0.25f, 3.0f)
        if (abs(sp - 1f) < 0.01f) return pcm
        val ch = pcm.channels
        val inFrames = pcm.frameCount
        val outFrames = (inFrames / sp).toInt().coerceAtLeast(1)
        val out = ShortArray(outFrames * ch)
        for (f in 0 until outFrames) {
            val srcPos = f * sp
            val i0 = srcPos.toInt().coerceIn(0, inFrames - 1)
            val i1 = (i0 + 1).coerceIn(0, inFrames - 1)
            val frac = srcPos - i0
            for (c in 0 until ch) {
                val v0 = pcm.samples[i0 * ch + c].toFloat()
                val v1 = pcm.samples[i1 * ch + c].toFloat()
                out[f * ch + c] = (v0 + (v1 - v0) * frac).toInt().coerceIn(-32768, 32767).toShort()
            }
        }
        return AudioPcm(out, pcm.sampleRate, ch)
    }

    /** Apply smooth fade-in & fade-out in milliseconds. */
    fun applyFade(pcm: AudioPcm, fadeInMs: Long, fadeOutMs: Long): AudioPcm {
        val ch = pcm.channels
        val frames = pcm.frameCount
        val inFrames = ((fadeInMs.coerceAtLeast(0L) * pcm.sampleRate) / 1000L).toInt().coerceIn(0, frames)
        val outFrames = ((fadeOutMs.coerceAtLeast(0L) * pcm.sampleRate) / 1000L).toInt().coerceIn(0, frames)
        val out = pcm.samples.copyOf()
        for (f in 0 until inFrames) {
            val gain = f.toFloat() / max(1, inFrames)
            for (c in 0 until ch) out[f * ch + c] = (out[f * ch + c] * gain).toInt().toShort()
        }
        for (i in 0 until outFrames) {
            val f = frames - 1 - i
            if (f < 0) break
            val gain = i.toFloat() / max(1, outFrames)
            for (c in 0 until ch) out[f * ch + c] = (out[f * ch + c] * gain).toInt().toShort()
        }
        return AudioPcm(out, pcm.sampleRate, ch)
    }

    private fun resample(pcm: AudioPcm, targetSr: Int): AudioPcm {
        if (pcm.sampleRate == targetSr) return pcm
        val ratio = pcm.sampleRate.toFloat() / targetSr.toFloat()
        val ch = pcm.channels
        val inFrames = pcm.frameCount
        val outFrames = (inFrames / ratio).toInt().coerceAtLeast(1)
        val out = ShortArray(outFrames * ch)
        for (f in 0 until outFrames) {
            val srcPos = f * ratio
            val i0 = srcPos.toInt().coerceIn(0, inFrames - 1)
            val i1 = (i0 + 1).coerceIn(0, inFrames - 1)
            val frac = srcPos - i0
            for (c in 0 until ch) {
                val v0 = pcm.samples[i0 * ch + c].toFloat()
                val v1 = pcm.samples[i1 * ch + c].toFloat()
                out[f * ch + c] = (v0 + (v1 - v0) * frac).toInt().coerceIn(-32768, 32767).toShort()
            }
        }
        return AudioPcm(out, targetSr, ch)
    }

    /** Encodes PCM to WAV with optional RIFF INFO metadata tags (title, artist, album). */
    fun encodeWavBytes(
        pcm: AudioPcm,
        title: String = "",
        artist: String = "",
        album: String = "",
    ): ByteArray {
        val dataSize = pcm.samples.size * 2
        val infoChunks = buildWavInfoChunk(title, artist, album)
        val totalSize = 44 + dataSize + infoChunks.size
        val bb = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray(Charsets.US_ASCII))
        bb.putInt(36 + dataSize + infoChunks.size)
        bb.put("WAVE".toByteArray(Charsets.US_ASCII))
        bb.put("fmt ".toByteArray(Charsets.US_ASCII))
        bb.putInt(16)
        bb.putShort(1) // PCM
        bb.putShort(pcm.channels.toShort())
        bb.putInt(pcm.sampleRate)
        bb.putInt(pcm.sampleRate * pcm.channels * 2)
        bb.putShort((pcm.channels * 2).toShort())
        bb.putShort(16)
        bb.put("data".toByteArray(Charsets.US_ASCII))
        bb.putInt(dataSize)
        bb.asShortBuffer().put(pcm.samples)
        bb.position(44 + dataSize)
        if (infoChunks.isNotEmpty()) bb.put(infoChunks)
        return bb.array()
    }

    private fun buildWavInfoChunk(title: String, artist: String, album: String): ByteArray {
        val fields = listOfNotNull(
            title.takeIf { it.isNotBlank() }?.let { "INAM" to it },
            artist.takeIf { it.isNotBlank() }?.let { "IART" to it },
            album.takeIf { it.isNotBlank() }?.let { "IPRD" to it },
        )
        if (fields.isEmpty()) return ByteArray(0)
        val inner = ByteArrayOutputStream()
        inner.write("INFO".toByteArray(Charsets.US_ASCII))
        fields.forEach { (id, v) ->
            val raw = (v + "\u0000").toByteArray(Charsets.UTF_8)
            val paddedLen = if (raw.size % 2 == 1) raw.size + 1 else raw.size
            val hdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            hdr.put(id.toByteArray(Charsets.US_ASCII))
            hdr.putInt(raw.size)
            inner.write(hdr.array())
            inner.write(raw)
            if (paddedLen > raw.size) inner.write(0)
        }
        val body = inner.toByteArray()
        val out = ByteBuffer.allocate(8 + body.size).order(ByteOrder.LITTLE_ENDIAN)
        out.put("LIST".toByteArray(Charsets.US_ASCII))
        out.putInt(body.size)
        out.put(body)
        return out.array()
    }

    /** Encodes PCM to M4A (AAC-LC) offline via Android MediaCodec + MediaMuxer. */
    suspend fun encodeAacM4a(
        context: Context,
        pcm: AudioPcm,
        bitrateBps: Int = 128_000,
    ): ByteArray = withContext(Dispatchers.Default) {
        val tmp = File.createTempFile("croply_aud_", ".m4a", context.applicationContext.cacheDir)
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            val sr = pcm.sampleRate.coerceIn(8000, 48000)
            val ch = pcm.channels.coerceIn(1, 2)
            val workPcm = if (pcm.sampleRate != sr) resample(pcm, sr) else pcm
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sr, ch).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps.coerceIn(24_000, 320_000))
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            muxer = MediaMuxer(tmp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var trackIndex = -1
            val info = MediaCodec.BufferInfo()
            val pcmBytes = ByteArray(workPcm.samples.size * 2)
            ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(workPcm.samples)

            var byteOffset = 0
            var inputDone = false
            var outputDone = false
            val bytesPerSec = (sr * ch * 2).toDouble()

            while (!outputDone) {
                coroutineContext.ensureActive()
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx) ?: continue
                        inBuf.clear()
                        val remaining = pcmBytes.size - byteOffset
                        if (remaining <= 0) {
                            val ptsUs = ((byteOffset / bytesPerSec) * 1_000_000.0).toLong()
                            codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val toCopy = min(remaining, inBuf.capacity())
                            inBuf.put(pcmBytes, byteOffset, toCopy)
                            val ptsUs = ((byteOffset / bytesPerSec) * 1_000_000.0).toLong()
                            codec.queueInputBuffer(inIdx, 0, toCopy, ptsUs, 0)
                            byteOffset += toCopy
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && muxerStarted) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            muxer.writeSampleData(trackIndex, outBuf, info)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                    }
                }
            }
            if (muxerStarted) {
                muxer.stop()
                muxerStarted = false
            }
            tmp.readBytes()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            tmp.delete()
        }
    }

    /** Encodes PCM to OGG (Opus on API 29+). Falls back cleanly to AAC M4A if device lacks Opus encoder. */
    suspend fun encodeWithFormat(
        context: Context,
        pcm: AudioPcm,
        format: AudioOutputFormat,
        bitrateBps: Int = 128_000,
        title: String = "",
        artist: String = "",
        album: String = "",
    ): Pair<ByteArray, AudioOutputFormat> {
        return when (format) {
            AudioOutputFormat.WAV -> encodeWavBytes(pcm, title, artist, album) to AudioOutputFormat.WAV
            AudioOutputFormat.M4A, AudioOutputFormat.MP3 -> encodeAacM4a(context, pcm, bitrateBps) to format
            AudioOutputFormat.OGG -> {
                val oggAttempt = runCatching { encodeOggOpus(context, pcm, bitrateBps) }.getOrNull()
                if (oggAttempt != null && oggAttempt.isNotEmpty()) oggAttempt to AudioOutputFormat.OGG
                else encodeAacM4a(context, pcm, bitrateBps) to AudioOutputFormat.M4A
            }
        }
    }

    private suspend fun encodeOggOpus(context: Context, pcm: AudioPcm, bitrateBps: Int): ByteArray = withContext(Dispatchers.Default) {
        val tmp = File.createTempFile("croply_aud_", ".ogg", context.applicationContext.cacheDir)
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var started = false
        try {
            val sr = 48000
            val ch = pcm.channels.coerceIn(1, 2)
            val work = if (pcm.sampleRate != sr) resample(pcm, sr) else pcm
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, sr, ch).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps.coerceIn(16_000, 192_000))
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(tmp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
            var trackIdx = -1
            val info = MediaCodec.BufferInfo()
            val pcmBytes = ByteArray(work.samples.size * 2)
            ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(work.samples)
            var off = 0
            var inDone = false
            var outDone = false
            val bytesPerSec = (sr * ch * 2).toDouble()
            while (!outDone) {
                coroutineContext.ensureActive()
                if (!inDone) {
                    val iIdx = codec.dequeueInputBuffer(10_000L)
                    if (iIdx >= 0) {
                        val buf = codec.getInputBuffer(iIdx) ?: continue
                        buf.clear()
                        val rem = pcmBytes.size - off
                        if (rem <= 0) {
                            codec.queueInputBuffer(iIdx, 0, 0, ((off / bytesPerSec) * 1_000_000.0).toLong(), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            val n = min(rem, buf.capacity())
                            buf.put(pcmBytes, off, n)
                            codec.queueInputBuffer(iIdx, 0, n, ((off / bytesPerSec) * 1_000_000.0).toLong(), 0)
                            off += n
                        }
                    }
                }
                val oIdx = codec.dequeueOutputBuffer(info, 10_000L)
                when {
                    oIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!started) { trackIdx = muxer.addTrack(codec.outputFormat); muxer.start(); started = true }
                    }
                    oIdx >= 0 -> {
                        val ob = codec.getOutputBuffer(oIdx)
                        if (ob != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && started) {
                            ob.position(info.offset)
                            ob.limit(info.offset + info.size)
                            muxer.writeSampleData(trackIdx, ob, info)
                        }
                        codec.releaseOutputBuffer(oIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                    }
                }
            }
            if (started) { muxer.stop(); started = false }
            tmp.readBytes()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            if (started) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            tmp.delete()
        }
    }

    /** Automatically lowers bitrate & sample rate until encoded M4A fits under `targetBytes`. */
    suspend fun compressToTargetSize(
        context: Context,
        pcm: AudioPcm,
        targetBytes: Long,
        initialBitrateBps: Int = 192_000,
    ): Pair<ByteArray, Int> {
        val candidates = listOf(initialBitrateBps, 128_000, 96_000, 64_000, 48_000, 32_000, 24_000).distinct().sortedDescending()
        var lastBytes = ByteArray(0)
        var lastBr = candidates.last()
        for (br in candidates) {
            val work = if (br <= 48_000 && pcm.channels == 2) convertChannels(pcm, ChannelMode.MONO) else pcm
            val srWork = if (br <= 32_000 && work.sampleRate > 22050) resample(work, 22050) else work
            val out = encodeAacM4a(context, srWork, br)
            lastBytes = out
            lastBr = br
            if (out.size.toLong() <= targetBytes) break
        }
        return lastBytes to lastBr
    }

    /** Exports optional cover art beside tagged output as JPEG. */
    fun encodeCoverArtJpeg(bmp: Bitmap, quality: Int = 88): ByteArray {
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(40, 98), baos)
        return baos.toByteArray()
    }
}
