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
