package com.glassedit.app.processing.utility

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.coroutines.coroutineContext

data class PdfPageRef(
    val id: String,
    val tempFile: File,
    val sourceName: String,
    val sourcePageIndex: Int,
    val widthPt: Int,
    val heightPt: Int,
    val rotationDeg: Int = 0,
    val selected: Boolean = true,
    val thumb: Bitmap,
)

data class PdfOverlayItem(
    val id: String = UUID.randomUUID().toString(),
    val isImage: Boolean,
    val bitmap: Bitmap? = null,
    val text: String = "",
    val colorArgb: Int = 0xFF1E3A8A.toInt(),
    val normX: Float = 0.5f,
    val normY: Float = 0.80f,
    val scale: Float = 0.28f,
    val opacity: Float = 1f,
)

/**
 * 100% offline PDF Toolkit powered by Android's built-in PdfRenderer and PdfDocument.
 * Copies picked content:// PDFs to a temporary cache file so ParcelFileDescriptor is seekable,
 * serializes PdfRenderer page access safely on Dispatchers.IO, and frees bitmaps immediately.
 */
object PdfToolkitProcessor {

    private const val CACHE_SUBDIR = "pdf_toolkit"

    suspend fun importPdf(
        context: Context,
        uri: Uri,
        displayName: String,
        maxThumbEdge: Int = 260,
    ): List<PdfPageRef> = withContext(Dispatchers.IO) {
        val dir = File(context.applicationContext.cacheDir, CACHE_SUBDIR)
        if (!dir.exists()) dir.mkdirs()
        // Prune stale temp PDFs older than 24h so cache storage stays bounded
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.lastModified() < cutoff) runCatching { f.delete() }
        }
        val tempFile = File(dir, "pdf_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.pdf")

        try {
            val resolver = context.applicationContext.contentResolver
            val input = resolver.openInputStream(uri)
                ?: throw IllegalStateException("Cannot open PDF: $displayName")
            input.use { ins ->
                FileOutputStream(tempFile).use { outs ->
                    ins.copyTo(outs)
                }
            }
            if (!tempFile.exists() || tempFile.length() == 0L) {
                throw IllegalStateException("Selected PDF is empty: $displayName")
            }

            val refs = mutableListOf<PdfPageRef>()
            val pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                val renderer = PdfRenderer(pfd)
                try {
                    val count = renderer.pageCount
                    for (i in 0 until count) {
                        coroutineContext.ensureActive()
                        val page = renderer.openPage(i)
                        try {
                            val pw = page.width.coerceAtLeast(1)
                            val ph = page.height.coerceAtLeast(1)
                            val scale = maxThumbEdge.toFloat() / maxOf(pw, ph).toFloat()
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
        } catch (e: CancellationException) {
            tempFile.delete()
            throw e
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    suspend fun renderPageBitmap(
        ref: PdfPageRef,
        maxEdge: Int = 1650,
        overlays: List<PdfOverlayItem> = emptyList(),
        forPrint: Boolean = false,
    ): Bitmap = withContext(Dispatchers.IO) {
        if (!ref.tempFile.exists()) {
            throw IllegalStateException("Cached PDF file missing for ${ref.sourceName}")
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
                    val mode = if (forPrint) {
                        PdfRenderer.Page.RENDER_MODE_FOR_PRINT
                    } else {
                        PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                    }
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

        val normRot = ((ref.rotationDeg % 360) + 360) % 360
        val oriented = if (normRot != 0) {
            val m = Matrix().apply { postRotate(normRot.toFloat()) }
            val rotated = Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, m, true)
            if (rotated !== rawBmp && !rawBmp.isRecycled) rawBmp.recycle()
            rotated
        } else {
            rawBmp
        }

        if (overlays.isEmpty()) return@withContext oriented

        val mutable = if (oriented.isMutable && oriented.config == Bitmap.Config.ARGB_8888) {
            oriented
        } else {
            val copy = oriented.copy(Bitmap.Config.ARGB_8888, true)
            if (!oriented.isRecycled) oriented.recycle()
            copy
        }
        drawOverlays(Canvas(mutable), mutable.width.toFloat(), mutable.height.toFloat(), overlays)
        mutable
    }

    private fun drawOverlays(
        canvas: Canvas,
        pageW: Float,
        pageH: Float,
        overlays: List<PdfOverlayItem>,
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (item in overlays) {
            val cx = item.normX.coerceIn(0f, 1f) * pageW
            val cy = item.normY.coerceIn(0f, 1f) * pageH
            val alpha = (item.opacity.coerceIn(0.05f, 1f) * 255f).toInt()
            if (item.isImage) {
                val bmp = item.bitmap ?: continue
                if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) continue
                val targetW = (pageW * item.scale.coerceIn(0.05f, 0.95f)).coerceAtLeast(16f)
                val aspect = bmp.height.toFloat() / bmp.width.toFloat()
                val targetH = (targetW * aspect).coerceAtLeast(8f)
                paint.alpha = alpha
                val dst = RectF(cx - targetW / 2f, cy - targetH / 2f, cx + targetW / 2f, cy + targetH / 2f)
                canvas.drawBitmap(bmp, null, dst, paint)
            } else if (item.text.isNotBlank()) {
                val textSize = (pageW * item.scale.coerceIn(0.03f, 0.5f) * 0.28f).coerceAtLeast(14f)
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = item.colorArgb
                    this.alpha = alpha
                    this.textSize = textSize
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val fm = textPaint.fontMetrics
                val baseline = cy - (fm.ascent + fm.descent) / 2f
                val textW = textPaint.measureText(item.text)
                val padX = textSize * 0.45f
                val padY = textSize * 0.22f
                val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = (textSize * 0.09f).coerceAtLeast(2f)
                    color = item.colorArgb
                    this.alpha = alpha
                }
                val rect = RectF(
                    cx - textW / 2f - padX,
                    cy - textSize / 2f - padY,
                    cx + textW / 2f + padX,
                    cy + textSize / 2f + padY,
                )
                canvas.drawRoundRect(rect, textSize * 0.16f, textSize * 0.16f, boxPaint)
                canvas.drawText(item.text, cx, baseline, textPaint)
            }
        }
    }

    suspend fun exportMergedPdf(
        pages: List<PdfPageRef>,
        overlaysByPageId: Map<String, List<PdfOverlayItem>>,
        maxEdge: Int = 1650,
    ): ByteArray = withContext(Dispatchers.Default) {
        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { idx, ref ->
                coroutineContext.ensureActive()
                val bmp = renderPageBitmap(
                    ref = ref,
                    maxEdge = maxEdge,
                    overlays = overlaysByPageId[ref.id].orEmpty(),
                    forPrint = true,
                )
                try {
                    val rot = ((ref.rotationDeg % 360) + 360) % 360
                    val pageW = if (rot == 90 || rot == 270) ref.heightPt else ref.widthPt
                    val pageH = if (rot == 90 || rot == 270) ref.widthPt else ref.heightPt
                    val safeW = pageW.coerceAtLeast(1)
                    val safeH = pageH.coerceAtLeast(1)
                    val info = PdfDocument.PageInfo.Builder(safeW, safeH, idx + 1).create()
                    val page = pdf.startPage(info)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    page.canvas.drawBitmap(bmp, null, RectF(0f, 0f, safeW.toFloat(), safeH.toFloat()), paint)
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

    suspend fun exportSplitPdfs(
        pages: List<PdfPageRef>,
        overlaysByPageId: Map<String, List<PdfOverlayItem>>,
        maxEdge: Int = 1650,
    ): List<Pair<String, ByteArray>> = withContext(Dispatchers.Default) {
        val results = mutableListOf<Pair<String, ByteArray>>()
        pages.forEachIndexed { idx, ref ->
            coroutineContext.ensureActive()
            val bytes = exportMergedPdf(listOf(ref), overlaysByPageId, maxEdge = maxEdge)
            val base = ref.sourceName.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_").take(24)
            results.add("${base}_p${idx + 1}.pdf" to bytes)
        }
        results
    }

    fun cleanupTempFiles(files: Collection<File>) {
        files.distinct().forEach { f ->
            try {
                if (f.exists()) f.delete()
            } catch (_: Throwable) {
            }
        }
    }
}
