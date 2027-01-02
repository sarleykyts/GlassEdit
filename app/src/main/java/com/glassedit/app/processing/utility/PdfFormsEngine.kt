package com.glassedit.app.processing.utility

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.glassedit.app.processing.ai.OcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

enum class FormFieldType(val label: String, val shortLabel: String) {
    TEXT("Text Field", "Text"),
    CHECKBOX("Checkbox", "Check"),
    MULTIPLE_CHOICE("Multiple Choice", "Choice"),
    LIST("List / Dropdown", "List"),
    DATE("Date Field", "Date"),
    SIGNATURE("Signature Box", "Sign"),
}

data class PdfFormField(
    val id: String = UUID.randomUUID().toString().take(8),
    val pageIndex: Int,
    val type: FormFieldType,
    val label: String,
    /** Normalized [0..1] rect relative to top-left of the rendered page/image. */
    val normRect: RectF,
    val value: String = "",
    val checked: Boolean = false,
    val options: List<String> = emptyList(),
    val selectedOption: String = "",
)

private data class FormRenderedPage(
    val widthPt: Int,
    val heightPt: Int,
    val imgW: Int,
    val imgH: Int,
    val jpg: ByteArray,
)

/**
 * 100% offline PDF & Image Forms Engine:
 * - Auto-detects text fields (colon labels / underline blanks), dates, signatures, checkboxes, multiple choice & lists.
 * - Exports real interactive fillable PDF 1.4 AcroForm documents (/FT /Tx, /Btn, /Ch).
 * - Exports flattened filled PDFs and filled PNG/JPEG images.
 * - Saves/loads reusable offline form templates via SharedPreferences.
 */
object PdfFormsEngine {

    private const val TEMPLATE_PREFS = "croply_form_templates"

    /**
     * Automatically detects candidate interactive form fields on a rendered page or image using
     * bundled offline ML Kit OCR + lightweight pixel inspection for blank underlines.
     */
    suspend fun detectFields(
        pageBmp: Bitmap,
        pageIndex: Int,
        ocrEngine: OcrEngine,
    ): List<PdfFormField> = withContext(Dispatchers.IO) {
        val detected = mutableListOf<PdfFormField>()
        val w = pageBmp.width.coerceAtLeast(1).toFloat()
        val h = pageBmp.height.coerceAtLeast(1).toFloat()
        val ocr = runCatching { ocrEngine.recognize(pageBmp) }.getOrNull()

        val labelHints = listOf(
            "name", "date", "email", "phone", "address", "city", "country", "zip",
            "signature", "sign", "title", "company", "id", "number", "no.", "age",
            "gender", "amount", "total", "notes", "comments", "account", "dob",
        )

        ocr?.blocks?.forEach { block ->
            coroutineContext.ensureActive()
            val lines = block.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val box = block.boundingBox ?: return@forEach
            val lineCount = lines.size.coerceAtLeast(1)
            val lineH = (box.height().toFloat() / lineCount).coerceAtLeast(18f)

            lines.forEachIndexed { li, line ->
                val top = box.top + li * lineH
                val bottom = (top + lineH * 1.15f).coerceAtMost(h)
                val lower = line.lowercase(Locale.US)

                when {
                    // Checkbox syntax in text: [ ] Option or ☐ Option
                    line.contains("[ ]") || line.contains("☐") || line.contains("□") -> {
                        val cleanLabel = line.replace("[ ]", "").replace("☐", "").replace("□", "").trim().take(40)
                        val side = (lineH * 0.9f).coerceIn(18f, 44f)
                        val rect = RectF(
                            (box.left / w).coerceIn(0.02f, 0.90f),
                            (top / h).coerceIn(0.02f, 0.94f),
                            ((box.left + side) / w).coerceIn(0.04f, 0.96f),
                            ((top + side) / h).coerceIn(0.04f, 0.97f),
                        )
                        detected.add(
                            PdfFormField(
                                pageIndex = pageIndex,
                                type = FormFieldType.CHECKBOX,
                                label = cleanLabel.ifBlank { "Checkbox ${detected.size + 1}" },
                                normRect = rect,
                            )
                        )
                    }
                    // Multiple choice pattern like "Yes / No" or "( ) Option"
                    lower.contains("yes / no") || lower.contains("yes/no") || line.contains("( )") -> {
                        val opts = if (lower.contains("yes")) listOf("Yes", "No")
                        else line.split(Regex("[/|]")).map { it.replace("( )", "").trim() }.filter { it.isNotEmpty() }.take(5)
                        val fieldLeft = ((box.right + 12f) / w).coerceIn(0.05f, 0.72f)
                        val rect = RectF(
                            fieldLeft,
                            (top / h).coerceIn(0.02f, 0.92f),
                            (fieldLeft + 0.24f).coerceAtMost(0.96f),
                            (bottom / h).coerceAtLeast(top / h + 0.035f).coerceAtMost(0.97f),
                        )
                        detected.add(
                            PdfFormField(
                                pageIndex = pageIndex,
                                type = FormFieldType.MULTIPLE_CHOICE,
                                label = line.substringBefore(":").take(32).ifBlank { "Choice ${detected.size + 1}" },
                                normRect = rect,
                                options = if (opts.size >= 2) opts else listOf("Option A", "Option B", "Option C"),
                                selectedOption = opts.firstOrNull().orEmpty(),
                            )
                        )
                    }
                    // Underline blank or colon label -> smartly classify DATE, SIGNATURE, or TEXT
                    line.contains("___") || line.endsWith(":") || labelHints.any { lower.startsWith(it) && line.length < 36 } -> {
                        val label = line.replace(Regex("_+"), "").trimEnd(':').trim().take(36)
                        val guessedType = when {
                            lower.contains("signature") || lower.startsWith("sign") -> FormFieldType.SIGNATURE
                            lower.contains("date") || lower.contains("dob") -> FormFieldType.DATE
                            else -> FormFieldType.TEXT
                        }
                        val fieldHeightBoost = if (guessedType == FormFieldType.SIGNATURE) 0.068f else 0.034f
                        val hasUnderscoreInline = line.contains("___")
                        val rect = if (hasUnderscoreInline) {
                            val estStart = (box.left + box.width() * 0.35f) / w
                            RectF(
                                estStart.coerceIn(0.04f, 0.70f),
                                (top / h).coerceIn(0.02f, 0.93f),
                                (box.right / w).coerceAtLeast(estStart + 0.22f).coerceAtMost(0.96f),
                                (bottom / h).coerceAtLeast(top / h + fieldHeightBoost).coerceAtMost(0.97f),
                            )
                        } else if (box.right < w * 0.68f) {
                            val left = ((box.right + 14f) / w).coerceIn(0.05f, 0.72f)
                            RectF(
                                left,
                                (top / h).coerceIn(0.02f, 0.93f),
                                (left + 0.28f).coerceAtMost(0.96f),
                                (bottom / h).coerceAtLeast(top / h + fieldHeightBoost).coerceAtMost(0.97f),
                            )
                        } else {
                            val belowTop = ((bottom + 4f) / h).coerceIn(0.04f, 0.90f)
                            RectF(
                                (box.left / w).coerceIn(0.04f, 0.60f),
                                belowTop,
                                ((box.left / w) + 0.42f).coerceAtMost(0.96f),
                                (belowTop + fieldHeightBoost).coerceAtMost(0.97f),
                            )
                        }
                        if (!overlapsExisting(detected, rect)) {
                            detected.add(
                                PdfFormField(
                                    pageIndex = pageIndex,
                                    type = guessedType,
                                    label = label.ifBlank { "Field ${detected.size + 1}" },
                                    normRect = rect,
                                )
                            )
                        }
                    }
                }
            }
        }

        if (detected.size < 3) {
            detected.addAll(scanHorizontalBlankLines(pageBmp, pageIndex, detected))
        }
        detected.take(30)
    }

    private fun scanHorizontalBlankLines(
        bmp: Bitmap,
        pageIndex: Int,
        existing: List<PdfFormField>,
    ): List<PdfFormField> {
        val found = mutableListOf<PdfFormField>()
        val w = bmp.width
        val h = bmp.height
        val rowStep = (h / 90).coerceAtLeast(4)
        val colStep = 4
        val minRun = (w * 0.16f).toInt()
        val pixels = IntArray(w)

        var y = (h * 0.08f).toInt()
        while (y < (h * 0.94f).toInt() && found.size < 8) {
            bmp.getPixels(pixels, 0, w, 0, y, w, 1)
            var runStart = -1
            var x = 0
            while (x < w) {
                val c = pixels[x]
                val lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
                if (lum < 145) {
                    if (runStart < 0) runStart = x
                } else {
                    if (runStart >= 0) {
                        val len = x - runStart
                        if (len in minRun..(w * 0.72f).toInt()) {
                            val top = ((y - (h * 0.032f)) / h).coerceIn(0.02f, 0.94f)
                            val bot = (y.toFloat() / h).coerceIn(top + 0.026f, 0.97f)
                            val rect = RectF(
                                (runStart.toFloat() / w).coerceIn(0.03f, 0.85f),
                                top,
                                (x.toFloat() / w).coerceAtMost(0.97f),
                                bot,
                            )
                            if (!overlapsExisting(existing, rect) && !overlapsExisting(found, rect)) {
                                found.add(
                                    PdfFormField(
                                        pageIndex = pageIndex,
                                        type = FormFieldType.TEXT,
                                        label = "Line Field ${existing.size + found.size + 1}",
                                        normRect = rect,
                                    )
                                )
                            }
                        }
                        runStart = -1
                    }
                }
                x += colStep
            }
            y += rowStep
        }
        return found
    }

    private fun overlapsExisting(list: List<PdfFormField>, rect: RectF): Boolean {
        return list.any { f ->
            val a = f.normRect
            val overlapX = minOf(a.right, rect.right) - maxOf(a.left, rect.left)
            val overlapY = minOf(a.bottom, rect.bottom) - maxOf(a.top, rect.top)
            overlapX > 0.02f && overlapY > 0.015f
        }
    }

    // -------------------------------------------------------------------------
    // Export Fillable AcroForm PDF (from PdfPageRef list OR Image Bitmap list)
    // -------------------------------------------------------------------------

    suspend fun exportFillablePdf(
        pages: List<PdfPageRef>,
        fields: List<PdfFormField>,
        maxPageEdge: Int = 1500,
    ): ByteArray = withContext(Dispatchers.IO) {
        if (pages.isEmpty()) throw IllegalArgumentException("Load a PDF first.")
        val rendered = mutableListOf<FormRenderedPage>()
        pages.forEach { ref ->
            coroutineContext.ensureActive()
            val bmp = PdfSuiteProcessor.renderPage(ref, maxEdge = maxPageEdge, forPrint = true)
            try {
                val baos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 84, baos)
                rendered.add(
                    FormRenderedPage(
                        ref.widthPt.coerceAtLeast(1),
                        ref.heightPt.coerceAtLeast(1),
                        bmp.width,
                        bmp.height,
                        baos.toByteArray(),
                    )
                )
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
        writeFillableAcroFormPdf(rendered, fields)
    }

    suspend fun exportFillablePdfFromBitmaps(
        bitmaps: List<Bitmap>,
        fields: List<PdfFormField>,
    ): ByteArray = withContext(Dispatchers.IO) {
        if (bitmaps.isEmpty()) throw IllegalArgumentException("Select at least one image.")
        val rendered = bitmaps.map { bmp ->
            coroutineContext.ensureActive()
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 86, baos)
            val aspect = bmp.height.toFloat() / bmp.width.coerceAtLeast(1)
            val pw = if (bmp.width >= bmp.height) 842 else 595
            val ph = (pw * aspect).toInt().coerceIn(200, 1200)
            FormRenderedPage(pw, ph, bmp.width, bmp.height, baos.toByteArray())
        }
        writeFillableAcroFormPdf(rendered, fields)
    }

    private fun writeFillableAcroFormPdf(
        rendered: List<FormRenderedPage>,
        fields: List<PdfFormField>,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val offsets = mutableListOf<Int>()
        fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.ISO_8859_1))
        fun addObj(body: String): Int {
            val id = offsets.size + 1
            offsets.add(out.size())
            writeAscii("$id 0 obj\n$body\nendobj\n")
            return id
        }
        fun addStreamObj(dict: String, data: ByteArray): Int {
            val id = offsets.size + 1
            offsets.add(out.size())
            writeAscii("$id 0 obj\n$dict\nstream\n")
            out.write(data)
            writeAscii("\nendstream\nendobj\n")
            return id
        }

        writeAscii("%PDF-1.4\n")
        out.write(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))

        offsets.add(0); offsets.add(0); offsets.add(0)
        val pageIds = mutableListOf<Int>()
        val allFieldIds = mutableListOf<Int>()

        rendered.forEachIndexed { pageIdx, rp ->
            val pw = rp.widthPt
            val ph = rp.heightPt
            val imgId = addStreamObj(
                "<< /Type /XObject /Subtype /Image /Width ${rp.imgW} /Height ${rp.imgH} " +
                    "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${rp.jpg.size} >>",
                rp.jpg
            )
            val contentBytes = "q $pw 0 0 $ph 0 0 cm /Im$pageIdx Do Q\n".toByteArray(Charsets.ISO_8859_1)
            val cntId = addStreamObj("<< /Length ${contentBytes.size} >>", contentBytes)

            val pageFieldIds = mutableListOf<Int>()
            val pageFields = fields.filter { it.pageIndex == pageIdx }

            pageFields.forEachIndexed { fi, f ->
                val x1 = (f.normRect.left * pw).coerceIn(0f, pw.toFloat())
                val x2 = (f.normRect.right * pw).coerceIn(x1 + 10f, pw.toFloat())
                val yTop = ph - (f.normRect.top * ph)
                val yBot = ph - (f.normRect.bottom * ph)
                val y1 = minOf(yBot, yTop).coerceIn(0f, ph.toFloat())
                val y2 = maxOf(yBot, yTop).coerceIn(y1 + 10f, ph.toFloat())
                val rectStr = String.format(Locale.US, "[%.1f %.1f %.1f %.1f]", x1, y1, x2, y2)
                val fieldName = escapePdfStr("${f.label.ifBlank { "field" }}_${pageIdx}_$fi")

                val widgetDict = when (f.type) {
                    FormFieldType.TEXT, FormFieldType.DATE -> {
                        val v = escapePdfStr(f.value)
                        "<< /Type /Annot /Subtype /Widget /FT /Tx /T ($fieldName) /V ($v) " +
                            "/Rect $rectStr /DA (/Helv 11 Tf 0 g) " +
                            "/MK << /BC [0.15 0.39 0.92] /BG [0.95 0.97 1] >> " +
                            "/BS << /W 1 /S /S >> /F 4 >>"
                    }
                    FormFieldType.SIGNATURE -> {
                        val v = escapePdfStr(f.value)
                        "<< /Type /Annot /Subtype /Widget /FT /Sig /T ($fieldName) " +
                            (if (v.isNotBlank()) "/V ($v) " else "") +
                            "/Rect $rectStr /DA (/Helv 11 Tf 0 g) " +
                            "/MK << /BC [0.85 0.35 0.12] /BG [1 0.97 0.94] >> " +
                            "/BS << /W 1 /S /D >> /F 4 >>"
                    }
                    FormFieldType.CHECKBOX -> {
                        val state = if (f.checked) "/Yes" else "/Off"
                        "<< /Type /Annot /Subtype /Widget /FT /Btn /T ($fieldName) /V $state /AS $state " +
                            "/Rect $rectStr /Ff 0 " +
                            "/MK << /BC [0.15 0.39 0.92] /BG [0.95 0.97 1] /CA (4) >> " +
                            "/BS << /W 1 /S /S >> /F 4 >>"
                    }
                    FormFieldType.MULTIPLE_CHOICE, FormFieldType.LIST -> {
                        val opts = if (f.options.isNotEmpty()) f.options else listOf("Option 1", "Option 2", "Option 3")
                        val optArr = opts.joinToString(" ") { "(${escapePdfStr(it)})" }
                        val sel = escapePdfStr(f.selectedOption.ifBlank { opts.first() })
                        val ff = if (f.type == FormFieldType.LIST) 0 else 131072
                        "<< /Type /Annot /Subtype /Widget /FT /Ch /Ff $ff /T ($fieldName) " +
                            "/Opt [ $optArr ] /V ($sel) " +
                            "/Rect $rectStr /DA (/Helv 10 Tf 0 g) " +
                            "/MK << /BC [0.15 0.39 0.92] /BG [0.95 0.97 1] >> " +
                            "/BS << /W 1 /S /S >> /F 4 >>"
                    }
                }
                val fId = addObj(widgetDict)
                pageFieldIds.add(fId)
                allFieldIds.add(fId)
            }

            val annotsPart = if (pageFieldIds.isNotEmpty()) {
                " /Annots [ ${pageFieldIds.joinToString(" ") { "$it 0 R" }} ]"
            } else ""
            val pageId = addObj(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $pw $ph] " +
                    "/Resources << /XObject << /Im$pageIdx $imgId 0 R >> /Font << /Helv 3 0 R >> >> " +
                    "/Contents $cntId 0 R$annotsPart >>"
            )
            pageIds.add(pageId)
        }

        offsets[0] = out.size()
        val acroFieldsStr = allFieldIds.joinToString(" ") { "$it 0 R" }
        writeAscii(
            "1 0 obj\n<< /Type /Catalog /Pages 2 0 R " +
                "/AcroForm << /Fields [ $acroFieldsStr ] /NeedAppearances true /DA (/Helv 11 Tf 0 g) " +
                "/DR << /Font << /Helv 3 0 R >> >> >> >>\nendobj\n"
        )
        offsets[1] = out.size()
        writeAscii("2 0 obj\n<< /Type /Pages /Count ${pageIds.size} /Kids [ ${pageIds.joinToString(" ") { "$it 0 R" }} ] >>\nendobj\n")
        offsets[2] = out.size()
        writeAscii("3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>\nendobj\n")

        val xrefPos = out.size()
        val total = offsets.size + 1
        writeAscii("xref\n0 $total\n0000000000 65535 f \n")
        offsets.forEach { off ->
            writeAscii(String.format(Locale.US, "%010d 00000 n \n", off))
        }
        writeAscii("trailer\n<< /Size $total /Root 1 0 R >>\nstartxref\n$xrefPos\n%%EOF\n")
        return out.toByteArray()
    }

    // -------------------------------------------------------------------------
    // Export Flattened Filled PDF & Filled PNG/JPEG Image
    // -------------------------------------------------------------------------

    suspend fun exportFlattenedPdf(
        pages: List<PdfPageRef>,
        fields: List<PdfFormField>,
        signatures: Map<String, Bitmap> = emptyMap(),
    ): ByteArray = withContext(Dispatchers.IO) {
        if (pages.isEmpty()) throw IllegalArgumentException("Load a PDF first.")
        val doc = PdfDocument()
        try {
            pages.forEachIndexed { idx, ref ->
                coroutineContext.ensureActive()
                val pw = ref.widthPt.coerceAtLeast(100)
                val ph = ref.heightPt.coerceAtLeast(100)
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, idx + 1).create())
                val canvas = page.canvas
                val bmp = PdfSuiteProcessor.renderPage(ref, maxEdge = 1500, forPrint = true)
                try {
                    canvas.drawBitmap(bmp, null, RectF(0f, 0f, pw.toFloat(), ph.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
                drawFieldsOnCanvas(canvas, fields.filter { it.pageIndex == idx }, pw.toFloat(), ph.toFloat(), signatures)
                doc.finishPage(page)
            }
            val out = ByteArrayOutputStream()
            doc.writeTo(out)
            out.toByteArray()
        } finally {
            doc.close()
        }
    }

    suspend fun exportFlattenedPdfFromBitmaps(
        bitmaps: List<Bitmap>,
        fields: List<PdfFormField>,
        signatures: Map<String, Bitmap> = emptyMap(),
    ): ByteArray = withContext(Dispatchers.IO) {
        if (bitmaps.isEmpty()) throw IllegalArgumentException("Select at least one image.")
        val doc = PdfDocument()
        try {
            bitmaps.forEachIndexed { idx, bmp ->
                coroutineContext.ensureActive()
                val aspect = bmp.height.toFloat() / bmp.width.coerceAtLeast(1)
                val pw = if (bmp.width >= bmp.height) 842 else 595
                val ph = (pw * aspect).toInt().coerceIn(200, 1200)
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, idx + 1).create())
                val canvas = page.canvas
                canvas.drawBitmap(bmp, null, RectF(0f, 0f, pw.toFloat(), ph.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                drawFieldsOnCanvas(canvas, fields.filter { it.pageIndex == idx }, pw.toFloat(), ph.toFloat(), signatures)
                doc.finishPage(page)
            }
            val out = ByteArrayOutputStream()
            doc.writeTo(out)
            out.toByteArray()
        } finally {
            doc.close()
        }
    }

    suspend fun renderFilledImageBytes(
        source: Bitmap,
        pageFields: List<PdfFormField>,
        signatures: Map<String, Bitmap>,
        asPng: Boolean,
    ): ByteArray = withContext(Dispatchers.IO) {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        try {
            val canvas = Canvas(out)
            drawFieldsOnCanvas(canvas, pageFields, out.width.toFloat(), out.height.toFloat(), signatures)
            val baos = ByteArrayOutputStream()
            if (asPng) out.compress(Bitmap.CompressFormat.PNG, 100, baos)
            else out.compress(Bitmap.CompressFormat.JPEG, 92, baos)
            baos.toByteArray()
        } finally {
            if (!out.isRecycled) out.recycle()
        }
    }

    private fun drawFieldsOnCanvas(
        canvas: Canvas,
        fields: List<PdfFormField>,
        pw: Float,
        ph: Float,
        signatures: Map<String, Bitmap>,
    ) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 11f
            typeface = Typeface.DEFAULT
        }
        val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(29, 78, 216)
            style = Paint.Style.STROKE
            strokeWidth = maxOf(2f, pw * 0.003f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        fields.forEach { f ->
            val r = RectF(f.normRect.left * pw, f.normRect.top * ph, f.normRect.right * pw, f.normRect.bottom * ph)
            when (f.type) {
                FormFieldType.TEXT, FormFieldType.DATE -> {
                    if (f.value.isNotBlank()) {
                        textPaint.textSize = (r.height() * 0.56f).coerceIn(8f, pw * 0.032f)
                        canvas.drawText(f.value, r.left + r.width() * 0.02f, r.bottom - r.height() * 0.28f, textPaint)
                    }
                }
                FormFieldType.SIGNATURE -> {
                    val sig = signatures[f.id]
                    if (sig != null && !sig.isRecycled) {
                        canvas.drawBitmap(sig, null, r, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                    } else if (f.value.isNotBlank()) {
                        textPaint.typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
                        textPaint.textSize = (r.height() * 0.48f).coerceIn(10f, pw * 0.04f)
                        canvas.drawText(f.value, r.left + 4f, r.bottom - r.height() * 0.30f, textPaint)
                        textPaint.typeface = Typeface.DEFAULT
                    }
                }
                FormFieldType.CHECKBOX -> {
                    if (f.checked) {
                        val cx1 = r.left + r.width() * 0.18f
                        val cy1 = r.top + r.height() * 0.52f
                        val cx2 = r.left + r.width() * 0.44f
                        val cy2 = r.bottom - r.height() * 0.20f
                        val cx3 = r.right - r.width() * 0.14f
                        val cy3 = r.top + r.height() * 0.22f
                        canvas.drawLine(cx1, cy1, cx2, cy2, checkPaint)
                        canvas.drawLine(cx2, cy2, cx3, cy3, checkPaint)
                    }
                }
                FormFieldType.MULTIPLE_CHOICE, FormFieldType.LIST -> {
                    val v = f.selectedOption
                    if (v.isNotBlank()) {
                        textPaint.textSize = (r.height() * 0.54f).coerceIn(8f, pw * 0.03f)
                        canvas.drawText(v, r.left + r.width() * 0.02f, r.bottom - r.height() * 0.28f, textPaint)
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Offline Reusable Form Templates (SharedPreferences + org.json)
    // -------------------------------------------------------------------------

    fun saveTemplate(context: Context, name: String, fields: List<PdfFormField>) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val prefs = context.applicationContext.getSharedPreferences(TEMPLATE_PREFS, Context.MODE_PRIVATE)
        val arr = JSONArray()
        fields.forEach { f ->
            val o = JSONObject().apply {
                put("pageIndex", f.pageIndex)
                put("type", f.type.name)
                put("label", f.label)
                put("l", f.normRect.left.toDouble())
                put("t", f.normRect.top.toDouble())
                put("r", f.normRect.right.toDouble())
                put("b", f.normRect.bottom.toDouble())
                put("opts", JSONArray(f.options))
            }
            arr.put(o)
        }
        prefs.edit().putString("tpl_$clean", arr.toString()).apply()
    }

    fun listTemplates(context: Context): List<String> {
        val prefs = context.applicationContext.getSharedPreferences(TEMPLATE_PREFS, Context.MODE_PRIVATE)
        return prefs.all.keys.filter { it.startsWith("tpl_") }.map { it.removePrefix("tpl_") }.sorted()
    }

    fun loadTemplate(context: Context, name: String): List<PdfFormField> {
        val prefs = context.applicationContext.getSharedPreferences(TEMPLATE_PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString("tpl_$name", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val optsArr = o.optJSONArray("opts")
                val opts = if (optsArr != null) {
                    (0 until optsArr.length()).map { optsArr.getString(it) }
                } else emptyList()
                val type = runCatching { FormFieldType.valueOf(o.getString("type")) }.getOrDefault(FormFieldType.TEXT)
                PdfFormField(
                    pageIndex = o.optInt("pageIndex", 0),
                    type = type,
                    label = o.optString("label", "Field"),
                    normRect = RectF(
                        o.optDouble("l", 0.1).toFloat(),
                        o.optDouble("t", 0.1).toFloat(),
                        o.optDouble("r", 0.5).toFloat(),
                        o.optDouble("b", 0.14).toFloat(),
                    ),
                    options = opts,
                    selectedOption = opts.firstOrNull().orEmpty(),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun deleteTemplate(context: Context, name: String) {
        val prefs = context.applicationContext.getSharedPreferences(TEMPLATE_PREFS, Context.MODE_PRIVATE)
        prefs.edit().remove("tpl_$name").apply()
    }

    private fun escapePdfStr(s: String): String =
        buildString {
            s.forEach { ch ->
                when (ch) {
                    '\\' -> append("\\\\")
                    '(' -> append("\\(")
                    ')' -> append("\\)")
                    '\n', '\r' -> append(' ')
                    else -> if (abs(ch.code) in 32..126) append(ch) else append(' ')
                }
            }
        }
}
