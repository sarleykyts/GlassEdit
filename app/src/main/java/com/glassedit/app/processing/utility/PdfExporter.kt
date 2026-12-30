package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * 100% offline Image-to-PDF exporter using Android's built-in PdfDocument API.
 * Supports single image or multi-page PDF from a batch of bitmaps.
 */
object PdfExporter {

    suspend fun exportToPdf(bitmaps: List<Bitmap>): ByteArray = withContext(Dispatchers.Default) {
        val pdf = PdfDocument()
        try {
            bitmaps.forEachIndexed { idx, bmp ->
                val safeW = bmp.width.coerceAtLeast(1)
                val safeH = bmp.height.coerceAtLeast(1)
                // Cap page dimensions cleanly to keep PDFs lightweight & fast to open
                val maxDim = 1600f
                val scale = if (maxOf(safeW, safeH) > maxDim) maxDim / maxOf(safeW, safeH) else 1f
                val pageW = (safeW * scale).toInt().coerceAtLeast(1)
                val pageH = (safeH * scale).toInt().coerceAtLeast(1)

                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                val page = pdf.startPage(pageInfo)
                val canvas = page.canvas
                val drawBmp = if (scale < 1f) {
                    Bitmap.createScaledBitmap(bmp, pageW, pageH, true)
                } else {
                    bmp
                }
                canvas.drawBitmap(drawBmp, 0f, 0f, null)
                pdf.finishPage(page)
                if (drawBmp !== bmp) {
                    drawBmp.recycle()
                }
            }
            val out = ByteArrayOutputStream()
            pdf.writeTo(out)
            out.toByteArray()
        } finally {
            pdf.close()
        }
    }

    /**
     * Exports a single bitmap onto an exact ISO A4 page (595 x 842 pt = 210 x 297 mm)
     * so cyber cafe printing at 100% scale keeps physical ID card sizes accurate.
     */
    suspend fun exportExactA4Pdf(bitmap: Bitmap): ByteArray = withContext(Dispatchers.Default) {
        val pdf = PdfDocument()
        try {
            val pageW = 595
            val pageH = 842
            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, 1).create()
            val page = pdf.startPage(pageInfo)
            val canvas = page.canvas
            val dst = android.graphics.Rect(0, 0, pageW, pageH)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(bitmap, null, dst, paint)
            pdf.finishPage(page)
            val out = ByteArrayOutputStream()
            pdf.writeTo(out)
            out.toByteArray()
        } finally {
            pdf.close()
        }
    }

    suspend fun exportStreamingToPdf(
        count: Int,
        bitmapProvider: suspend (Int) -> Bitmap,
        shouldRecycle: Boolean = true,
    ): ByteArray = withContext(Dispatchers.Default) {
        val pdf = PdfDocument()
        try {
            for (idx in 0 until count) {
                val bmp = bitmapProvider(idx)
                try {
                    val safeW = bmp.width.coerceAtLeast(1)
                    val safeH = bmp.height.coerceAtLeast(1)
                    val maxDim = 1600f
                    val scale = if (maxOf(safeW, safeH) > maxDim) maxDim / maxOf(safeW, safeH) else 1f
                    val pageW = (safeW * scale).toInt().coerceAtLeast(1)
                    val pageH = (safeH * scale).toInt().coerceAtLeast(1)

                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                    val page = pdf.startPage(pageInfo)
                    val drawBmp = if (scale < 1f) {
                        Bitmap.createScaledBitmap(bmp, pageW, pageH, true)
                    } else {
                        bmp
                    }
                    page.canvas.drawBitmap(drawBmp, 0f, 0f, null)
                    pdf.finishPage(page)
                    if (drawBmp !== bmp && !drawBmp.isRecycled) {
                        drawBmp.recycle()
                    }
                } finally {
                    if (shouldRecycle && !bmp.isRecycled) {
                        bmp.recycle()
                    }
                }
            }
            val out = ByteArrayOutputStream()
            pdf.writeTo(out)
            out.toByteArray()
        } finally {
            pdf.close()
        }
    }
}
