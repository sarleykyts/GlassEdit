package com.glassedit.app.processing.utility

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.glassedit.app.data.imageio.ImageIO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class PdfCompressLevel(val label: String, val maxEdge: Int, val jpegQuality: Int) {
    EXTREME("Extreme (Smallest)", 900, 48),
    HIGH("High", 1200, 62),
    BALANCED("Balanced", 1550, 76),
    LIGHT("Light (Best Quality)", 1900, 88),
}

enum class PdfPageSizePreset(val label: String, val widthPt: Int, val heightPt: Int) {
    A4("A4 (210×297 mm)", 595, 842),
    LETTER("Letter (8.5×11 in)", 612, 792),
    LEGAL("Legal (8.5×14 in)", 612, 1008),
    ORIGINAL("Original Image Size", 0, 0),
}

enum class PdfNumberPosition(val label: String) {
    BOTTOM_CENTER("Bottom Center"),
    BOTTOM_RIGHT("Bottom Right"),
    BOTTOM_LEFT("Bottom Left"),
    TOP_CENTER("Top Center"),
    TOP_RIGHT("Top Right"),
    TOP_LEFT("Top Left"),
}

data class PdfCropMargins(
    val leftPct: Float = 0f,
    val topPct: Float = 0f,
    val rightPct: Float = 0f,
    val bottomPct: Float = 0f,
)

enum class PdfPageSizeSpec(val label: String, val widthPt: Int, val heightPt: Int) {
    ORIGINAL("Original", 0, 0),
    A4("A4", 595, 842),
    LETTER("Letter", 612, 792),
    LEGAL("Legal", 612, 1008),
    A5("A5", 420, 595),
    A3("A3", 842, 1191),
    B5("B5", 499, 709),
}

enum class PdfPageScaleMode(val label: String) {
    FIT("Fit"),
    SHRINK("Shrink Only"),
}

data class PdfWatermarkConfig(
    val text: String,
    val colorArgb: Int = Color.rgb(120, 120, 130),
    val alpha: Float = 0.28f,
    val scale: Float = 1.0f,
    val tiled: Boolean = false,
    val diagonal: Boolean = true,
)

data class PdfPageNumberConfig(
    val format: String = "Page {n} of {total}",
    val headerText: String = "",
    val footerText: String = "",
    val position: PdfNumberPosition = PdfNumberPosition.BOTTOM_CENTER,
    val fontSizePt: Float = 11f,
)

/**
 * 100% offline PDF Suite Engine powered purely by Android's built-in PdfRenderer & PdfDocument.
 * Zero external dependencies, zero INTERNET permission, strict try/finally cleanup on every handle.
 */
object PdfSuiteProcessor {

    private const val CACHE_DIR = "pdf_suite"

    /** Imports a PDF URI into a private temp file and renders lightweight page thumbnails. */
    suspend fun importPdf(
        context: Context,
        uri: Uri,
        displayName: String,
        maxThumbEdge: Int = 220,
    ): List<PdfPageRef> = withContext(Dispatchers.IO) {
        val dir = File(context.applicationContext.cacheDir, CACHE_DIR)
        if (!dir.exists()) dir.mkdirs()
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.lastModified() < cutoff) runCatching { f.delete() }
        }
        val tempFile = File(dir, "suite_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.pdf")
        try {
            val ins = context.applicationContext.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Cannot open PDF: $displayName")
            ins.use { input ->
                FileOutputStream(tempFile).use { output -> input.copyTo(output) }
            }
            if (!tempFile.exists() || tempFile.length() == 0L) {
                throw IllegalStateException("Selected PDF is empty: $displayName")
            }

            val refs = mutableListOf<PdfPageRef>()
            val pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                val renderer = PdfRenderer(pfd)
                try {
                    if (renderer.pageCount <= 0) {
                        throw IllegalStateException("PDF has no readable pages: $displayName")
                    }
                    if (renderer.pageCount > 300) {
                        throw IllegalStateException("PDF exceeds 300-page offline limit (${renderer.pageCount} pages). Split it first.")
                    }
                    val effectiveThumbEdge = if (renderer.pageCount > 80) minOf(maxThumbEdge, 140) else maxThumbEdge
                    for (i in 0 until renderer.pageCount) {
                        coroutineContext.ensureActive()
                        val page = renderer.openPage(i)
                        try {
                            val pw = page.width.coerceAtLeast(1)
                            val ph = page.height.coerceAtLeast(1)
                            val scale = effectiveThumbEdge.toFloat() / maxOf(pw, ph).toFloat()
                            val tw = (pw * scale).toInt().coerceAtLeast(1)
                            val th = (ph * scale).toInt().coerceAtLeast(1)
                            val thumb = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                            thumb.eraseColor(Color.WHITE)
                            page.render(thumb, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            refs.add(
                                PdfPageRef(
                                    id = "${tempFile.name}_p$i",
                                    tempFile = tempFile,
                                    sourceName = displayName,
                                    sourcePageIndex = i,
                                    widthPt = pw,
                                    heightPt = ph,
                                    rotationDeg = 0,
                                    selected = true,
                                    thumb = thumb,
                                )
                            )
                        } finally {
                            page.close()
                        }
                    }
                } finally {
                    renderer.close()
                }
            } finally {
                pfd.close()
            }
            refs
        } catch (ce: CancellationException) {
            tempFile.delete()
            throw ce
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    /** Renders a single PDF page with rotation, optional grayscale, invert, crop, watermark, numbering, or redaction. */
    suspend fun renderPage(
        ref: PdfPageRef,
        maxEdge: Int = 1400,
        grayscale: Boolean = false,
        invertColors: Boolean = false,
        crop: PdfCropMargins? = null,
        forPrint: Boolean = false,
    ): Bitmap = withContext(Dispatchers.IO) {
        if (!ref.tempFile.exists()) {
            throw IllegalStateException("Cached PDF missing for ${ref.sourceName}")
        }
        val pfd = ParcelFileDescriptor.open(ref.tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
        val rawBmp: Bitmap
        try {
            val renderer = PdfRenderer(pfd)
            try {
                if (renderer.pageCount <= 0) {
                    throw IllegalStateException("PDF has no readable pages: ${ref.sourceName}")
                }
                val page = renderer.openPage(ref.sourcePageIndex.coerceIn(0, renderer.pageCount - 1))
                try {
                    val pw = page.width.coerceAtLeast(1)
                    val ph = page.height.coerceAtLeast(1)
                    val scale = maxEdge.toFloat() / maxOf(pw, ph).toFloat()
                    val rw = (pw * scale).toInt().coerceAtLeast(1)
                    val rh = (ph * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    val mode = if (forPrint) PdfRenderer.Page.RENDER_MODE_FOR_PRINT else PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                    page.render(bmp, null, null, mode)
                    rawBmp = bmp
                } finally {
                    page.close()
                }
            } finally {
                renderer.close()
            }
        } finally {
            pfd.close()
        }

        val rot = ((ref.rotationDeg % 360) + 360) % 360
        var work = if (rot != 0) {
            val m = Matrix().apply { postRotate(rot.toFloat()) }
            val rotated = Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, m, true)
            if (rotated !== rawBmp && !rawBmp.isRecycled) rawBmp.recycle()
            rotated
        } else {
            rawBmp
        }

        if (crop != null && (crop.leftPct > 0.005f || crop.topPct > 0.005f || crop.rightPct > 0.005f || crop.bottomPct > 0.005f)) {
            val l = (work.width * crop.leftPct.coerceIn(0f, 0.42f)).toInt()
            val t = (work.height * crop.topPct.coerceIn(0f, 0.42f)).toInt()
            val r = (work.width * (1f - crop.rightPct.coerceIn(0f, 0.42f))).toInt()
            val b = (work.height * (1f - crop.bottomPct.coerceIn(0f, 0.42f))).toInt()
            val cw = (r - l).coerceAtLeast(24).coerceAtMost(work.width - l)
            val ch = (b - t).coerceAtLeast(24).coerceAtMost(work.height - t)
            if (cw > 0 && ch > 0 && (cw != work.width || ch != work.height)) {
                val cropped = Bitmap.createBitmap(work, l, t, cw, ch)
                if (cropped !== work && !work.isRecycled) work.recycle()
                work = cropped
            }
        }

        if (grayscale || invertColors) {
            val out = Bitmap.createBitmap(work.width, work.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val cm = ColorMatrix()
            if (grayscale) cm.setSaturation(0f)
            if (invertColors) {
                cm.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            -1f, 0f, 0f, 0f, 255f,
                            0f, -1f, 0f, 0f, 255f,
                            0f, 0f, -1f, 0f, 255f,
                            0f, 0f, 0f, 1f, 0f,
                        )
                    )
                )
            }
            val p = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
            canvas.drawBitmap(work, 0f, 0f, p)
            if (out !== work && !work.isRecycled) work.recycle()
            work = out
        }

        work
    }

    /** Parses range strings like "1-3, 5, 8-10" into 0-based page indices. */
    fun parsePageRanges(raw: String, pageCount: Int): List<Int> {
        if (pageCount <= 0) return emptyList()
        if (raw.isBlank()) return (0 until pageCount).toList()
        val result = linkedSetOf<Int>()
        raw.split(",").map { it.trim() }.forEach { part ->
            if (part.contains("-")) {
                val halves = part.split("-").mapNotNull { it.trim().toIntOrNull() }
                if (halves.size == 2) {
                    val start = minOf(halves[0], halves[1]).coerceIn(1, pageCount)
                    val end = maxOf(halves[0], halves[1]).coerceIn(1, pageCount)
                    for (p in start..end) result.add(p - 1)
                }
            } else {
                val single = part.toIntOrNull()
                if (single != null && single in 1..pageCount) result.add(single - 1)
            }
        }
        return result.toList()
    }

    /** Core PDF rebuild engine backing Merge, Organize, Rotate, Remove, Extract, Compress, Grayscale, Crop, Watermark, Page Numbers, Sign, Redact, and Repair. */
    suspend fun buildPdf(
        pages: List<PdfPageRef>,
        maxEdge: Int = 1550,
        jpegQuality: Int = 100,
        grayscale: Boolean = false,
        crop: PdfCropMargins? = null,
        watermark: PdfWatermarkConfig? = null,
        numbering: PdfPageNumberConfig? = null,
        signatureBitmap: Bitmap? = null,
        signaturePageIndex: Int = -1, // -1 = all pages
        signatureNormX: Float = 0.72f,
        signatureNormY: Float = 0.82f,
        signatureScale: Float = 0.28f,
        redactionRectsNorm: List<RectF> = emptyList(),
        redactionPageIndex: Int = -1, // -1 = all pages
        forPrint: Boolean = true,
        targetPageSize: PdfPageSizeSpec = PdfPageSizeSpec.ORIGINAL,
        targetScaleMode: PdfPageScaleMode = PdfPageScaleMode.FIT,
    ): ByteArray = withContext(Dispatchers.Default) {
        require(pages.isNotEmpty()) { "No pages selected to export" }
        val pdf = PdfDocument()
        try {
            val total = pages.size
            pages.forEachIndexed { idx, ref ->
                coroutineContext.ensureActive()
                val bmp = renderPage(
                    ref = ref,
                    maxEdge = maxEdge,
                    grayscale = grayscale,
                    crop = crop,
                    forPrint = forPrint,
                )
                try {
                    val rot = ((ref.rotationDeg % 360) + 360) % 360
                    val baseW = if (rot == 90 || rot == 270) ref.heightPt else ref.widthPt
                    val baseH = if (rot == 90 || rot == 270) ref.widthPt else ref.heightPt
                    val contentW = if (crop != null) {
                        (baseW * (1f - crop.leftPct.coerceIn(0f, 0.47f) - crop.rightPct.coerceIn(0f, 0.47f))).toInt().coerceAtLeast(100)
                    } else baseW.coerceAtLeast(1)
                    val contentH = if (crop != null) {
                        (baseH * (1f - crop.topPct.coerceIn(0f, 0.47f) - crop.bottomPct.coerceIn(0f, 0.47f))).toInt().coerceAtLeast(100)
                    } else baseH.coerceAtLeast(1)

                    val useCustomSize = targetPageSize != PdfPageSizeSpec.ORIGINAL
                    val isLandscape = contentW > contentH
                    val pageW = if (useCustomSize) (if (isLandscape) targetPageSize.heightPt else targetPageSize.widthPt) else contentW
                    val pageH = if (useCustomSize) (if (isLandscape) targetPageSize.widthPt else targetPageSize.heightPt) else contentH

                    val destRect = if (useCustomSize) {
                        val fitScale = minOf(pageW.toFloat() / contentW, pageH.toFloat() / contentH)
                        val sc = if (targetScaleMode == PdfPageScaleMode.SHRINK) minOf(1f, fitScale) else fitScale
                        val dw = contentW * sc
                        val dh = contentH * sc
                        val ox = (pageW - dw) * 0.5f
                        val oy = (pageH - dh) * 0.5f
                        RectF(ox, oy, ox + dw, oy + dh)
                    } else {
                        RectF(0f, 0f, pageW.toFloat(), pageH.toFloat())
                    }

                    val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create())
                    val canvas = page.canvas
                    canvas.drawColor(Color.WHITE)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    val drawBmp = if (jpegQuality in 25..95) {
                        val baos = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, jpegQuality, baos)
                        ImageIO.decodeJpegBytes(baos.toByteArray()) ?: bmp
                    } else bmp
                    try {
                        canvas.drawBitmap(drawBmp, null, destRect, paint)
                    } finally {
                        if (drawBmp !== bmp && !drawBmp.isRecycled) drawBmp.recycle()
                    }

                    // Permanent opaque black redaction boxes
                    if (redactionRectsNorm.isNotEmpty() && (redactionPageIndex == -1 || redactionPageIndex == idx)) {
                        val rPaint = Paint().apply { color = Color.BLACK; style = Paint.Style.FILL }
                        redactionRectsNorm.forEach { nr ->
                            canvas.drawRect(nr.left * pageW, nr.top * pageH, nr.right * pageW, nr.bottom * pageH, rPaint)
                        }
                    }

                    // Signature overlay
                    if (signatureBitmap != null && !signatureBitmap.isRecycled && (signaturePageIndex == -1 || signaturePageIndex == idx)) {
                        val sw = (pageW * signatureScale.coerceIn(0.08f, 0.75f))
                        val sh = sw * (signatureBitmap.height.toFloat() / signatureBitmap.width.coerceAtLeast(1))
                        val cx = signatureNormX.coerceIn(0.05f, 0.95f) * pageW
                        val cy = signatureNormY.coerceIn(0.05f, 0.95f) * pageH
                        val safeSig = if (signatureBitmap.config == Bitmap.Config.HARDWARE) {
                            signatureBitmap.copy(Bitmap.Config.ARGB_8888, false)
                        } else signatureBitmap
                        try {
                            canvas.drawBitmap(safeSig, null, RectF(cx - sw / 2f, cy - sh / 2f, cx + sw / 2f, cy + sh / 2f), paint)
                        } finally {
                            if (safeSig !== signatureBitmap && !safeSig.isRecycled) safeSig.recycle()
                        }
                    }

                    // Watermark overlay
                    if (watermark != null && watermark.text.isNotBlank()) {
                        drawWatermark(canvas, pageW.toFloat(), pageH.toFloat(), watermark)
                    }

                    // Page numbers & header/footer
                    if (numbering != null) {
                        drawNumberingAndHeaderFooter(canvas, pageW.toFloat(), pageH.toFloat(), idx + 1, total, numbering)
                    }

                    pdf.finishPage(page)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
            val out = ByteArrayOutputStream()
            pdf.writeTo(out)
            out.toByteArray()
        } finally {
            pdf.close()
        }
    }

    /** Images to PDF with A4, Letter, Legal, or Original size + margin option. */
    suspend fun imagesToPdf(
        bitmaps: List<Bitmap>,
        preset: PdfPageSizePreset = PdfPageSizePreset.A4,
        marginMm: Float = 8f,
    ): ByteArray = withContext(Dispatchers.Default) {
        val valid = bitmaps.filter { !it.isRecycled && it.width > 0 && it.height > 0 }
        require(valid.isNotEmpty()) { "No images selected" }
        val pdf = PdfDocument()
        try {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            valid.forEachIndexed { idx, bmp ->
                coroutineContext.ensureActive()
                val pageW = if (preset == PdfPageSizePreset.ORIGINAL) bmp.width.coerceIn(100, 3000) else preset.widthPt
                val pageH = if (preset == PdfPageSizePreset.ORIGINAL) bmp.height.coerceIn(100, 4000) else preset.heightPt
                val ptPerMm = pageW / 210f
                val m = if (preset == PdfPageSizePreset.ORIGINAL) 0f else marginMm.coerceIn(0f, 30f) * ptPerMm
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create())
                val c = page.canvas
                c.drawColor(Color.WHITE)
                val availW = (pageW - m * 2f).coerceAtLeast(10f)
                val availH = (pageH - m * 2f).coerceAtLeast(10f)
                val scale = minOf(availW / bmp.width.toFloat(), availH / bmp.height.toFloat())
                val dw = bmp.width * scale
                val dh = bmp.height * scale
                val dx = (pageW - dw) * 0.5f
                val dy = (pageH - dh) * 0.5f
                val safe = if (bmp.config == Bitmap.Config.HARDWARE) bmp.copy(Bitmap.Config.ARGB_8888, false) else bmp
                try {
                    c.drawBitmap(safe, null, RectF(dx, dy, dx + dw, dy + dh), paint)
                } finally {
                    if (safe !== bmp && !safe.isRecycled) safe.recycle()
                }
                pdf.finishPage(page)
            }
            val out = ByteArrayOutputStream()
            pdf.writeTo(out)
            out.toByteArray()
        } finally {
            pdf.close()
        }
    }

    /** Exports selected PDF pages as a clean ZIP of PNG or JPEG images. */
    suspend fun exportPagesAsImageZip(
        pages: List<PdfPageRef>,
        asJpeg: Boolean = true,
        maxEdge: Int = 1600,
    ): ByteArray = withContext(Dispatchers.IO) {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            pages.forEachIndexed { idx, ref ->
                coroutineContext.ensureActive()
                val bmp = renderPage(ref, maxEdge = maxEdge, forPrint = true)
                try {
                    val imgOut = ByteArrayOutputStream()
                    val fmt = if (asJpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
                    bmp.compress(fmt, if (asJpeg) 90 else 100, imgOut)
                    val ext = if (asJpeg) "jpg" else "png"
                    val base = ref.sourceName.substringBeforeLast('.').replace("..", "_").replace(Regex("[^A-Za-z0-9._-]"), "_").trimStart('.').take(24).ifEmpty { "page" }
                    zos.putNextEntry(ZipEntry("${base}_p${idx + 1}.$ext"))
                    zos.write(imgOut.toByteArray())
                    zos.closeEntry()
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
        }
        baos.toByteArray()
    }

    /** Splits pages into individual single-page PDFs bundled in a ZIP archive. */
    suspend fun exportSplitAsZip(pages: List<PdfPageRef>, maxEdge: Int = 1550): ByteArray = withContext(Dispatchers.IO) {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            pages.forEachIndexed { idx, ref ->
                coroutineContext.ensureActive()
                val pdfBytes = buildPdf(listOf(ref), maxEdge = maxEdge)
                val base = ref.sourceName.substringBeforeLast('.').replace("..", "_").replace(Regex("[^A-Za-z0-9._-]"), "_").trimStart('.').take(24).ifEmpty { "doc" }
                zos.putNextEntry(ZipEntry("${base}_p${idx + 1}.pdf"))
                zos.write(pdfBytes)
                zos.closeEntry()
            }
        }
        baos.toByteArray()
    }

    private fun drawWatermark(canvas: Canvas, w: Float, h: Float, cfg: PdfWatermarkConfig) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cfg.colorArgb
            alpha = (cfg.alpha.coerceIn(0.05f, 0.9f) * 255f).toInt()
            textSize = (minOf(w, h) * 0.085f * cfg.scale.coerceIn(0.4f, 2.2f)).coerceIn(14f, 110f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val angle = if (cfg.diagonal) -34f else 0f
        if (cfg.tiled) {
            val stepX = (w * 0.48f).coerceAtLeast(120f)
            val stepY = (h * 0.24f).coerceAtLeast(100f)
            var y = stepY * 0.5f
            while (y < h + stepY) {
                var x = stepX * 0.5f
                while (x < w + stepX) {
                    canvas.save()
                    canvas.rotate(angle, x, y)
                    canvas.drawText(cfg.text, x, y, paint)
                    canvas.restore()
                    x += stepX
                }
                y += stepY
            }
        } else {
            canvas.save()
            canvas.rotate(angle, w * 0.5f, h * 0.5f)
            canvas.drawText(cfg.text, w * 0.5f, h * 0.5f, paint)
            canvas.restore()
        }
    }

    private fun drawNumberingAndHeaderFooter(
        canvas: Canvas,
        w: Float,
        h: Float,
        pageNum: Int,
        total: Int,
        cfg: PdfPageNumberConfig,
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(60, 72, 88)
            textSize = cfg.fontSizePt.coerceIn(7f, 24f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val margin = 24f
        if (cfg.headerText.isNotBlank()) {
            p.textAlign = Paint.Align.LEFT
            canvas.drawText(cfg.headerText, margin, margin, p)
        }
        if (cfg.footerText.isNotBlank()) {
            p.textAlign = Paint.Align.LEFT
            canvas.drawText(cfg.footerText, margin, h - 12f, p)
        }
        val label = cfg.format.replace("{n}", pageNum.toString()).replace("{total}", total.toString())
        val (x, y, align) = when (cfg.position) {
            PdfNumberPosition.BOTTOM_CENTER -> Triple(w * 0.5f, h - 12f, Paint.Align.CENTER)
            PdfNumberPosition.BOTTOM_RIGHT -> Triple(w - margin, h - 12f, Paint.Align.RIGHT)
            PdfNumberPosition.BOTTOM_LEFT -> Triple(margin, h - 12f, Paint.Align.LEFT)
            PdfNumberPosition.TOP_CENTER -> Triple(w * 0.5f, margin, Paint.Align.CENTER)
            PdfNumberPosition.TOP_RIGHT -> Triple(w - margin, margin, Paint.Align.RIGHT)
            PdfNumberPosition.TOP_LEFT -> Triple(margin, margin, Paint.Align.LEFT)
        }
        p.textAlign = align
        canvas.drawText(label, x, y, p)
    }
}
