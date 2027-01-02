package com.glassedit.app.processing.utility

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

enum class HandwritingFontStyle(val label: String, val familyName: String, val style: Int) {
    NORMAL("Normal", "sans-serif", Typeface.NORMAL),
    CURSIVE("Cursive Script", "cursive", Typeface.NORMAL),
    CASUAL("Hand Casual", "casual", Typeface.NORMAL),
    SERIF_ITALIC("Italic Pen", "serif", Typeface.ITALIC),
}

enum class PasteIntoPdfMode(val label: String) {
    OVERLAY_ON_PAGE("Overlay on Page"),
    INSERT_BEFORE("Insert Before Page"),
    INSERT_AFTER("Insert After Page"),
}

/**
 * Offline OCR text -> Handwriting styled blank page PDF exporter & PDF page paster.
 */
object OcrHandwritingPdfExporter {

    private const val A4_W_PT = 595
    private const val A4_H_PT = 842

    private fun buildTypeface(font: HandwritingFontStyle): Typeface {
        return runCatching {
            Typeface.create(font.familyName, font.style)
        }.getOrElse {
            when (font) {
                HandwritingFontStyle.SERIF_ITALIC -> Typeface.create(Typeface.SERIF, Typeface.ITALIC)
                else -> Typeface.SANS_SERIF
            }
        }
    }

    /** Renders edited text onto one or more blank (or lightly ruled) A4 PDF pages. */
    suspend fun exportToBlankPdf(
        text: String,
        fontStyle: HandwritingFontStyle = HandwritingFontStyle.CURSIVE,
        textSizePt: Float = 18f,
        inkColorArgb: Int = Color.rgb(20, 35, 95),
        ruledLines: Boolean = false,
        marginPt: Float = 44f,
    ): ByteArray = withContext(Dispatchers.Default) {
        val cleanText = text.ifEmpty { " " }
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColorArgb
            textSize = textSizePt.coerceIn(10f, 40f)
            typeface = buildTypeface(fontStyle)
        }
        val contentW = (A4_W_PT - marginPt * 2f).toInt().coerceAtLeast(120)
        val contentH = (A4_H_PT - marginPt * 2f).toFloat()

        val fullLayout = StaticLayout.Builder
            .obtain(cleanText, 0, cleanText.length, tp, contentW)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(6f, 1.25f)
            .build()

        val pdf = PdfDocument()
        try {
            var lineIdx = 0
            var pageNum = 1
            while (lineIdx < fullLayout.lineCount || pageNum == 1) {
                coroutineContext.ensureActive()
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(A4_W_PT, A4_H_PT, pageNum).create())
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                if (ruledLines) {
                    val rulePaint = Paint().apply {
                        color = Color.argb(60, 100, 149, 237)
                        strokeWidth = 0.8f
                    }
                    val step = (tp.textSize * 1.55f).coerceAtLeast(18f)
                    var y = marginPt + step
                    while (y < A4_H_PT - marginPt) {
                        canvas.drawLine(marginPt * 0.7f, y, A4_W_PT - marginPt * 0.7f, y, rulePaint)
                        y += step
                    }
                }

                if (lineIdx < fullLayout.lineCount) {
                    val startY = fullLayout.getLineTop(lineIdx)
                    var endLine = lineIdx
                    while (endLine < fullLayout.lineCount) {
                        val bottom = fullLayout.getLineBottom(endLine) - startY
                        if (bottom > contentH && endLine > lineIdx) break
                        endLine++
                    }
                    canvas.save()
                    canvas.translate(marginPt, marginPt - startY)
                    canvas.clipRect(0f, startY.toFloat(), contentW.toFloat(), fullLayout.getLineBottom(endLine - 1).toFloat())
                    fullLayout.draw(canvas)
                    canvas.restore()
                    lineIdx = endLine
                }

                pdf.finishPage(page)
                pageNum++
                if (pageNum > 100) break
            }
            ByteArrayOutputStream().use { baos ->
                pdf.writeTo(baos)
                baos.toByteArray()
            }
        } finally {
            pdf.close()
        }
    }

    /** Renders the handwritten text transparently as a bitmap overlay matched to target width/height. */
    fun renderOverlayBitmap(
        text: String,
        targetW: Int,
        targetH: Int,
        fontStyle: HandwritingFontStyle = HandwritingFontStyle.CURSIVE,
        textSizePt: Float = 18f,
        inkColorArgb: Int = Color.rgb(20, 35, 95),
    ): Bitmap {
        val safeW = targetW.coerceIn(100, 2200)
        val safeH = targetH.coerceIn(100, 3000)
        val bmp = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val scale = safeW / A4_W_PT.toFloat()
        val margin = 44f * scale
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColorArgb
            textSize = (textSizePt * scale).coerceIn(12f, 120f)
            typeface = buildTypeface(fontStyle)
        }
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, tp, (safeW - margin * 2f).toInt().coerceAtLeast(60))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(6f * scale, 1.25f)
            .build()
        canvas.save()
        canvas.translate(margin, margin)
        layout.draw(canvas)
        canvas.restore()
        return bmp
    }

    /** Returns page count of an external PDF URI safely. */
    suspend fun getPdfPageCount(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
        val tmp = File.createTempFile("ocr_probe_", ".pdf", context.applicationContext.cacheDir)
        try {
            context.applicationContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tmp).use { output -> input.copyTo(output) }
            } ?: return@withContext 0
            ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { it.pageCount }
            }
        } finally {
            tmp.delete()
        }
    }

    /**
     * Pastes the edited handwriting OCR text into a target existing PDF at `targetPageIndex` (0-based):
     * - OVERLAY_ON_PAGE: renders transparent handwritten text directly onto that page
     * - INSERT_BEFORE / INSERT_AFTER: inserts a brand new blank handwritten page at that slot
     */
    suspend fun pasteIntoExistingPdf(
        context: Context,
        pdfUri: Uri,
        text: String,
        targetPageIndex: Int,
        mode: PasteIntoPdfMode,
        fontStyle: HandwritingFontStyle = HandwritingFontStyle.CURSIVE,
        textSizePt: Float = 18f,
        inkColorArgb: Int = Color.rgb(20, 35, 95),
        ruledLines: Boolean = false,
    ): ByteArray = withContext(Dispatchers.Default) {
        val appCtx = context.applicationContext
        val tmp = File.createTempFile("ocr_paste_", ".pdf", appCtx.cacheDir)
        val outPdf = PdfDocument()
        try {
            appCtx.contentResolver.openInputStream(pdfUri)?.use { input ->
                FileOutputStream(tmp).use { output -> input.copyTo(output) }
            } ?: error("Could not read selected PDF")

            val handPdfBytes = if (mode != PasteIntoPdfMode.OVERLAY_ON_PAGE) {
                exportToBlankPdf(text, fontStyle, textSizePt, inkColorArgb, ruledLines)
            } else null
            val handTmp = handPdfBytes?.let { bytes ->
                File.createTempFile("ocr_hand_", ".pdf", appCtx.cacheDir).also { it.writeBytes(bytes) }
            }

            try {
                ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val total = renderer.pageCount
                        val clampedTarget = targetPageIndex.coerceIn(0, (total - 1).coerceAtLeast(0))
                        var outPageNum = 1

                        fun appendHandPages() {
                            val hFile = handTmp ?: return
                            ParcelFileDescriptor.open(hFile, ParcelFileDescriptor.MODE_READ_ONLY).use { hpfd ->
                                PdfRenderer(hpfd).use { hRenderer ->
                                    for (hi in 0 until hRenderer.pageCount) {
                                        val hPage = hRenderer.openPage(hi)
                                        try {
                                            val scale = 2.0f
                                            val bw = (hPage.width * scale).toInt().coerceAtMost(1800)
                                            val bh = (hPage.height * scale).toInt().coerceAtMost(2400)
                                            val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                                            bmp.eraseColor(Color.WHITE)
                                            hPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                            val p = outPdf.startPage(PdfDocument.PageInfo.Builder(hPage.width, hPage.height, outPageNum++).create())
                                            p.canvas.drawBitmap(bmp, null, RectF(0f, 0f, hPage.width.toFloat(), hPage.height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                                            outPdf.finishPage(p)
                                            bmp.recycle()
                                        } finally {
                                            hPage.close()
                                        }
                                    }
                                }
                            }
                        }

                        for (i in 0 until total) {
                            coroutineContext.ensureActive()
                            if (mode == PasteIntoPdfMode.INSERT_BEFORE && i == clampedTarget) {
                                appendHandPages()
                            }
                            val page = renderer.openPage(i)
                            try {
                                val pw = page.width
                                val ph = page.height
                                val maxEdge = 1550f
                                val sc = minOf(maxEdge / maxOf(pw, ph).coerceAtLeast(1), 2.5f)
                                val bw = (pw * sc).toInt().coerceAtLeast(1)
                                val bh = (ph * sc).toInt().coerceAtLeast(1)
                                val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                                val outPage = outPdf.startPage(PdfDocument.PageInfo.Builder(pw, ph, outPageNum++).create())
                                val c = outPage.canvas
                                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                                c.drawBitmap(bmp, null, RectF(0f, 0f, pw.toFloat(), ph.toFloat()), paint)
                                bmp.recycle()

                                if (mode == PasteIntoPdfMode.OVERLAY_ON_PAGE && i == clampedTarget) {
                                    val overlay = renderOverlayBitmap(text, bw, bh, fontStyle, textSizePt, inkColorArgb)
                                    c.drawBitmap(overlay, null, RectF(0f, 0f, pw.toFloat(), ph.toFloat()), paint)
                                    overlay.recycle()
                                }
                                outPdf.finishPage(outPage)
                            } finally {
                                page.close()
                            }
                            if (mode == PasteIntoPdfMode.INSERT_AFTER && i == clampedTarget) {
                                appendHandPages()
                            }
                        }
                    }
                }
            } finally {
                handTmp?.delete()
            }

            ByteArrayOutputStream().use { baos ->
                outPdf.writeTo(baos)
                baos.toByteArray()
            }
        } finally {
            outPdf.close()
            tmp.delete()
        }
    }
}
