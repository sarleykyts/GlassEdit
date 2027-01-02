package com.glassedit.app.processing.utility

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.glassedit.app.data.imageio.ImageIO
import com.glassedit.app.processing.ai.OcrBlockResult
import com.glassedit.app.processing.ai.OcrEngine
import com.glassedit.app.processing.ai.OcrResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.nio.charset.Charset
import java.util.regex.Pattern
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

enum class PdfConvertMode(val label: String, val shortLabel: String, val description: String) {
    PDF_TO_WORD(
        "PDF → Word",
        "PDF→Word",
        "Convert PDFs into editable DOCX or DOC documents offline with layout, headings, lists & optional page images."
    ),
    PDF_TO_PPT(
        "PDF → PowerPoint",
        "PDF→PPT",
        "Turn PDF pages into editable PPTX or PPT slideshows with page visuals and OCR text boxes."
    ),
    WORD_TO_PDF(
        "Word → PDF",
        "Word→PDF",
        "Convert DOC and DOCX files into clean, paginated A4 PDFs offline."
    ),
    PPT_TO_PDF(
        "PowerPoint → PDF",
        "PPT→PDF",
        "Convert PPT and PPTX slideshows into landscape 16:9 PDFs offline."
    ),
    PDF_TO_MARKDOWN(
        "PDF → Markdown",
        "PDF→MD",
        "Turn PDFs into clean Markdown (.md) preserving headings, tables, lists & links."
    ),
}

/**
 * 100% offline Document Converter Engine.
 * Zero external Gradle dependencies: builds & parses OOXML (.docx, .pptx), Markdown (.md),
 * and Android PdfDocument / PdfRenderer natively with bundled ML Kit OcrEngine.
 */
object PdfConvertEngine {

    private val URL_REGEX: Pattern =
        Pattern.compile("(https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+|www\\.[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+)")
    private val EMAIL_REGEX: Pattern =
        Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

    private data class WordParagraph(
        val text: String,
        val headingLevel: Int = 0, // 0 = normal, 1..3 = Heading1..3
        val isBullet: Boolean = false,
        val isBold: Boolean = false,
    )

    private data class WordTable(
        val rows: List<List<String>>,
    )

    private sealed class DocElement {
        data class Paragraph(val p: WordParagraph) : DocElement()
        data class Table(val t: WordTable) : DocElement()
    }

    private data class SlideContent(
        val index: Int,
        val title: String,
        val bullets: List<String>,
        val images: List<ByteArray>,
    )

    // -------------------------------------------------------------------------
    // 1. PDF -> WORD (.docx or legacy Word-compatible .doc)
    // -------------------------------------------------------------------------

    suspend fun pdfToWord(
        pages: List<PdfPageRef>,
        ocrEngine: OcrEngine,
        legacyDoc: Boolean,
        includePageImages: Boolean,
        renderMaxEdge: Int = 1350,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
    ): ByteArray = withContext(Dispatchers.IO) {
        if (pages.isEmpty()) throw IllegalArgumentException("Load a PDF first.")
        if (legacyDoc) {
            return@withContext buildLegacyDocHtml(pages, ocrEngine, includePageImages, renderMaxEdge, onProgress)
        }
        val bodyXml = StringBuilder()
        val relsXml = StringBuilder()
        val media = mutableListOf<Pair<String, ByteArray>>()
        var relId = 2 // rId1 reserved for styles.xml

        pages.forEachIndexed { idx, ref ->
            coroutineContext.ensureActive()
            withContext(Dispatchers.Main) { onProgress(idx + 1, pages.size, "Converting page ${idx + 1} of ${pages.size}...") }
            val bmp = PdfSuiteProcessor.renderPage(ref, maxEdge = renderMaxEdge.coerceIn(800, 1900), forPrint = true)
            try {
                val ocr = runCatching { ocrEngine.recognize(bmp) }.getOrNull()
                if (includePageImages) {
                    val jpg = compressJpeg(bmp, 80)
                    val mediaName = "page_${idx + 1}.jpg"
                    media.add(mediaName to jpg)
                    val rId = "rId$relId"
                    relId++
                    relsXml.append(
                        """<Relationship Id="$rId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/$mediaName"/>"""
                    )
                    // Fit image to ~6.2 inches wide (1 inch = 914400 EMU)
                    val cx = 5669280L
                    val ratio = bmp.height.toFloat() / bmp.width.coerceAtLeast(1)
                    val cy = (cx * ratio).toLong().coerceIn(914400L, 7315200L)
                    bodyXml.append(buildDocxImageParagraph(rId, idx + 1, cx, cy))
                }
                if (ocr != null && ocr.fullText.isNotBlank()) {
                    bodyXml.append(buildDocxTextBlocks(ocr, bmp.height))
                } else if (!includePageImages) {
                    bodyXml.append(docxParagraph("(No selectable text detected on page ${idx + 1})", null, false))
                }
                if (idx < pages.size - 1) {
                    bodyXml.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
                }
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", DOCX_CONTENT_TYPES)
            writeZipEntry(zip, "_rels/.rels", DOCX_ROOT_RELS)
            writeZipEntry(
                zip,
                "word/_rels/document.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                    """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                    """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""" +
                    relsXml.toString() +
                    """</Relationships>"""
            )
            writeZipEntry(zip, "word/styles.xml", DOCX_STYLES)
            val docXml =
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                    """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """ +
                    """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """ +
                    """xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" """ +
                    """xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
                    """xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
                    """<w:body>$bodyXml""" +
                    """<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1080" w:right="1080" w:bottom="1080" w:left="1080"/></w:sectPr>""" +
                    """</w:body></w:document>"""
            writeZipEntry(zip, "word/document.xml", docXml)
            media.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry("word/media/$name"))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        out.toByteArray()
    }

    private suspend fun buildLegacyDocHtml(
        pages: List<PdfPageRef>,
        ocrEngine: OcrEngine,
        includePageImages: Boolean,
        renderMaxEdge: Int = 1350,
        onProgress: (Int, Int, String) -> Unit,
    ): ByteArray {
        // Word-compatible RTF output (.doc opens natively in Microsoft Word, LibreOffice, WPS)
        val rtf = StringBuilder()
        rtf.append("{\\rtf1\\ansi\\deff0{\\fonttbl{\\f0 Calibri;}}\\viewkind4\\uc1\\pard\\fs22\n")
        pages.forEachIndexed { idx, ref ->
            coroutineContext.ensureActive()
            withContext(Dispatchers.Main) { onProgress(idx + 1, pages.size, "Converting page ${idx + 1} of ${pages.size}...") }
            val bmp = PdfSuiteProcessor.renderPage(ref, maxEdge = renderMaxEdge.coerceIn(800, 1700), forPrint = true)
            try {
                val ocr = runCatching { ocrEngine.recognize(bmp) }.getOrNull()
                if (includePageImages) {
                    val jpg = compressJpeg(bmp, 72)
                    val hex = bytesToHex(jpg)
                    val twipW = 8640 // 6 inches
                    val twipH = (twipW * (bmp.height.toFloat() / bmp.width.coerceAtLeast(1))).roundToInt().coerceIn(1440, 12000)
                    rtf.append("{\\pict\\jpegblip\\picw${bmp.width}\\pich${bmp.height}\\picwgoal$twipW\\pichgoal$twipH\n")
                    rtf.append(hex)
                    rtf.append("}\\par\n")
                }
                val text = ocr?.fullText.orEmpty()
                if (text.isNotBlank()) {
                    text.lines().forEach { line ->
                        rtf.append(escapeRtf(line)).append("\\par\n")
                    }
                } else if (!includePageImages) {
                    rtf.append("(Page ${idx + 1} - no selectable text detected)\\par\n")
                }
                if (idx < pages.size - 1) rtf.append("\\page\n")
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
        rtf.append("}")
        return rtf.toString().toByteArray(Charsets.UTF_8)
    }

    private fun buildDocxTextBlocks(ocr: OcrResult, pageHeight: Int): String {
        val sb = StringBuilder()
        val sorted = ocr.blocks.sortedBy { it.boundingBox?.top ?: 0 }
        val avgLineH = computeAvgLineHeight(sorted, pageHeight)
        sorted.forEach { block ->
            val lines = block.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) return@forEach
            val boxH = block.boundingBox?.height()?.toFloat() ?: avgLineH
            val estLineH = boxH / lines.size.coerceAtLeast(1)
            val isHeading = lines.size == 1 && estLineH > avgLineH * 1.28f && lines[0].length < 90
            lines.forEach { line ->
                val isBullet = line.startsWith("- ") || line.startsWith("• ") || line.startsWith("* ")
                val style = if (isHeading) "Heading2" else if (isBullet) "ListParagraph" else null
                sb.append(docxParagraph(line, style, isHeading))
            }
        }
        return sb.toString()
    }

    private fun docxParagraph(text: String, styleId: String?, bold: Boolean): String {
        val pPr = if (styleId != null) """<w:pPr><w:pStyle w:val="$styleId"/></w:pPr>""" else ""
        val rPr = if (bold) """<w:rPr><w:b/></w:rPr>""" else ""
        return """<w:p>$pPr<w:r>$rPr<w:t xml:space="preserve">${xmlEscape(text)}</w:t></w:r></w:p>"""
    }

    private fun buildDocxImageParagraph(rId: String, docPrId: Int, cx: Long, cy: Long): String =
        """<w:p><w:r><w:drawing>""" +
            """<wp:inline distT="0" distB="0" distL="0" distR="0">""" +
            """<wp:extent cx="$cx" cy="$cy"/>""" +
            """<wp:docPr id="$docPrId" name="Page $docPrId"/>""" +
            """<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
            """<pic:pic><pic:nvPicPr><pic:cNvPr id="$docPrId" name="page_$docPrId.jpg"/><pic:cNvPicPr/></pic:nvPicPr>""" +
            """<pic:blipFill><a:blip r:embed="$rId"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>""" +
            """<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm>""" +
            """<a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>""" +
            """</a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"""

    // -------------------------------------------------------------------------
    // 2. PDF -> POWERPOINT (.pptx)
    // -------------------------------------------------------------------------

    suspend fun pdfToPptx(
        pages: List<PdfPageRef>,
        ocrEngine: OcrEngine,
        addEditableTextBoxes: Boolean,
        renderMaxEdge: Int = 1350,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
    ): ByteArray = withContext(Dispatchers.IO) {
        if (pages.isEmpty()) throw IllegalArgumentException("Load a PDF first.")
        val slideW = 9144000L // 10 in
        val slideH = 6858000L // 7.5 in (4:3 friendly) or adapt from first page
        val firstRef = pages.first()
        val isWide = firstRef.widthPt >= firstRef.heightPt
        val cx = if (isWide) 12192000L else 6858000L
        val cy = if (isWide) 6858000L else 9144000L

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            val slideIds = StringBuilder()
            val presRels = StringBuilder()
            val contentOverrides = StringBuilder()

            pages.forEachIndexed { idx, ref ->
                coroutineContext.ensureActive()
                val num = idx + 1
                withContext(Dispatchers.Main) { onProgress(num, pages.size, "Building slide $num of ${pages.size}...") }
                val bmp = PdfSuiteProcessor.renderPage(ref, maxEdge = renderMaxEdge.coerceIn(800, 1900), forPrint = true)
                try {
                    val jpg = compressJpeg(bmp, 82)
                    zip.putNextEntry(ZipEntry("ppt/media/slide$num.jpg"))
                    zip.write(jpg)
                    zip.closeEntry()

                    val ocr = if (addEditableTextBoxes) runCatching { ocrEngine.recognize(bmp) }.getOrNull() else null
                    val textShapes = if (ocr != null) {
                        buildPptxTextBoxes(ocr, bmp.width, bmp.height, cx, cy)
                    } else ""

                    val slideXml = buildPptxSlideXml(cx, cy, textShapes)
                    writeZipEntry(zip, "ppt/slides/slide$num.xml", slideXml)
                    writeZipEntry(
                        zip,
                        "ppt/slides/_rels/slide$num.xml.rels",
                        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/slide$num.jpg"/>""" +
                            """</Relationships>"""
                    )

                    val rId = "rId${num + 1}"
                    slideIds.append("""<p:sldId id="${255 + num}" r:id="$rId"/>""")
                    presRels.append(
                        """<Relationship Id="$rId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide$num.xml"/>"""
                    )
                    contentOverrides.append(
                        """<Override PartName="/ppt/slides/slide$num.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>"""
                    )
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }

            writeZipEntry(
                zip,
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                    """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
                    """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
                    """<Default Extension="xml" ContentType="application/xml"/>""" +
                    """<Default Extension="jpg" ContentType="image/jpeg"/>""" +
                    """<Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>""" +
                    """<Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>""" +
                    """<Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>""" +
                    """<Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>""" +
                    contentOverrides.toString() +
                    """</Types>"""
            )
            writeZipEntry(
                zip,
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                    """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                    """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>""" +
                    """</Relationships>"""
            )
            writeZipEntry(
                zip,
                "ppt/_rels/presentation.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                    """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                    """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="slideMasters/slideMaster1.xml"/>""" +
                    presRels.toString() +
                    """</Relationships>"""
            )
            writeZipEntry(
                zip,
                "ppt/presentation.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                    """<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
                    """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """ +
                    """xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">""" +
                    """<p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst>""" +
                    """<p:sldIdLst>$slideIds</p:sldIdLst>""" +
                    """<p:sldSz cx="$cx" cy="$cy"/>""" +
                    """<p:notesSz cx="$slideH" cy="$slideW"/>""" +
                    """</p:presentation>"""
            )
            writeZipEntry(zip, "ppt/slideMasters/slideMaster1.xml", PPTX_SLIDE_MASTER)
            writeZipEntry(zip, "ppt/slideMasters/_rels/slideMaster1.xml.rels", PPTX_SLIDE_MASTER_RELS)
            writeZipEntry(zip, "ppt/slideLayouts/slideLayout1.xml", PPTX_SLIDE_LAYOUT)
            writeZipEntry(zip, "ppt/slideLayouts/_rels/slideLayout1.xml.rels", PPTX_SLIDE_LAYOUT_RELS)
            writeZipEntry(zip, "ppt/theme/theme1.xml", PPTX_THEME)
        }
        out.toByteArray()
    }

    private fun buildPptxSlideXml(cx: Long, cy: Long, textShapes: String): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
            """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """ +
            """xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">""" +
            """<p:cSld><p:spTree>""" +
            """<p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>""" +
            """<p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>""" +
            """<p:pic><p:nvPicPr><p:cNvPr id="2" name="PageImage"/><p:cNvPicPr><a:picLocks noChangeAspect="1"/></p:cNvPicPr><p:nvPr/></p:nvPicPr>""" +
            """<p:blipFill><a:blip r:embed="rId1"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>""" +
            """<p:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm>""" +
            """<a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr></p:pic>""" +
            textShapes +
            """</p:spTree></p:cSld></p:sld>"""

    private fun buildPptxTextBoxes(ocr: OcrResult, bmpW: Int, bmpH: Int, slideW: Long, slideH: Long): String {
        val sb = StringBuilder()
        var id = 10
        ocr.blocks.take(24).forEach { block ->
            val rect = block.boundingBox ?: return@forEach
            val text = block.text.trim()
            if (text.isEmpty()) return@forEach
            val x = (rect.left.toFloat() / bmpW.coerceAtLeast(1) * slideW).toLong().coerceIn(0, slideW)
            val y = (rect.top.toFloat() / bmpH.coerceAtLeast(1) * slideH).toLong().coerceIn(0, slideH)
            val w = (rect.width().toFloat() / bmpW.coerceAtLeast(1) * slideW).toLong().coerceAtLeast(300000L)
            val h = (rect.height().toFloat() / bmpH.coerceAtLeast(1) * slideH).toLong().coerceAtLeast(180000L)
            sb.append(
                """<p:sp><p:nvSpPr><p:cNvPr id="$id" name="Text $id"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>""" +
                    """<p:spPr><a:xfrm><a:off x="$x" y="$y"/><a:ext cx="$w" cy="$h"/></a:xfrm>""" +
                    """<a:prstGeom prst="rect"><a:avLst/></a:prstGeom><a:noFill/></p:spPr>""" +
                    """<p:txBody><a:bodyPr wrap="square"/><a:lstStyle/>""" +
                    """<a:p><a:r><a:rPr lang="en-US" sz="1200"><a:noFill/></a:rPr>""" +
                    """<a:t>${xmlEscape(text)}</a:t></a:r></a:p></p:txBody></p:sp>"""
            )
            id++
        }
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // 3. PDF -> MARKDOWN (.md)
    // -------------------------------------------------------------------------

    suspend fun pdfToMarkdown(
        pages: List<PdfPageRef>,
        ocrEngine: OcrEngine,
        includePageHeaders: Boolean = true,
        renderMaxEdge: Int = 1400,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
    ): String = withContext(Dispatchers.IO) {
        if (pages.isEmpty()) throw IllegalArgumentException("Load a PDF first.")
        val md = StringBuilder()
        pages.forEachIndexed { idx, ref ->
            coroutineContext.ensureActive()
            withContext(Dispatchers.Main) { onProgress(idx + 1, pages.size, "Extracting Markdown page ${idx + 1} of ${pages.size}...") }
            val bmp = PdfSuiteProcessor.renderPage(ref, maxEdge = renderMaxEdge.coerceIn(900, 1900), forPrint = true)
            try {
                val ocr = ocrEngine.recognize(bmp)
                if (includePageHeaders) {
                    if (md.isNotEmpty()) md.append("\n\n")
                    md.append("## Page ${idx + 1}\n\n")
                } else if (md.isNotEmpty()) {
                    md.append("\n\n")
                }
                if (ocr.blocks.isEmpty()) {
                    md.append("_No selectable text detected on this page._")
                } else {
                    md.append(blocksToMarkdown(ocr.blocks, bmp.height))
                }
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
        md.toString().trim() + "\n"
    }

    private fun blocksToMarkdown(blocks: List<OcrBlockResult>, pageHeight: Int): String {
        val sorted = blocks.sortedBy { it.boundingBox?.top ?: 0 }
        val avgLineH = computeAvgLineHeight(sorted, pageHeight)
        val out = StringBuilder()

        sorted.forEach { block ->
            val rawLines = block.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (rawLines.isEmpty()) return@forEach

            val boxH = block.boundingBox?.height()?.toFloat() ?: avgLineH
            val estLineH = boxH / rawLines.size.coerceAtLeast(1)

            // Detect simple multi-column table inside a block using tab or wide multi-space separators
            val splitRows = rawLines.map { line ->
                if (line.contains('\t')) line.split('\t').map { it.trim() }
                else line.split(Regex("\\s{3,}")).map { it.trim() }
            }
            val isTable = splitRows.size >= 2 && splitRows.count { it.size >= 2 } >= splitRows.size - 1
            if (isTable) {
                val cols = splitRows.maxOf { it.size }
                val header = splitRows.first()
                out.append("| ").append((0 until cols).joinToString(" | ") { linkifyMarkdown(header.getOrElse(it) { "" }) }).append(" |\n")
                out.append("| ").append((0 until cols).joinToString(" | ") { "---" }).append(" |\n")
                splitRows.drop(1).forEach { row ->
                    out.append("| ").append((0 until cols).joinToString(" | ") { linkifyMarkdown(row.getOrElse(it) { "" }) }).append(" |\n")
                }
                out.append("\n")
                return@forEach
            }

            if (rawLines.size == 1 && estLineH > avgLineH * 1.45f && rawLines[0].length < 80) {
                out.append("# ").append(linkifyMarkdown(rawLines[0])).append("\n\n")
            } else if (rawLines.size == 1 && estLineH > avgLineH * 1.22f && rawLines[0].length < 90) {
                out.append("### ").append(linkifyMarkdown(rawLines[0])).append("\n\n")
            } else {
                rawLines.forEach { line ->
                    val linked = linkifyMarkdown(line)
                    when {
                        line.startsWith("• ") || line.startsWith("* ") || line.startsWith("- ") ->
                            out.append("- ").append(linkifyMarkdown(line.substring(2).trim())).append("\n")
                        Regex("^\\d+[.)]\\s+").containsMatchIn(line) ->
                            out.append(linked).append("\n")
                        else ->
                            out.append(linked).append("\n")
                    }
                }
                out.append("\n")
            }
        }
        return out.toString().trimEnd()
    }

    private fun linkifyMarkdown(text: String): String {
        val m = URL_REGEX.matcher(text)
        val sb = StringBuffer()
        while (m.find()) {
            val url = m.group()
            val href = if (url.startsWith("http")) url else "https://$url"
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement("[$url]($href)"))
        }
        m.appendTail(sb)
        val withUrls = sb.toString()

        val em = EMAIL_REGEX.matcher(withUrls)
        val sb2 = StringBuffer()
        while (em.find()) {
            val mail = em.group()
            em.appendReplacement(sb2, java.util.regex.Matcher.quoteReplacement("[$mail](mailto:$mail)"))
        }
        em.appendTail(sb2)
        return sb2.toString()
    }

    // -------------------------------------------------------------------------
    // 4. WORD (.docx / .doc) -> PDF
    // -------------------------------------------------------------------------

    suspend fun wordToPdf(context: Context, uri: Uri, displayName: String): ByteArray = withContext(Dispatchers.IO) {
        val raw = context.applicationContext.contentResolver.openInputStream(uri)?.use { readBounded(it, 50 * 1024 * 1024, displayName) }
            ?: throw IllegalStateException("Cannot open $displayName")
        val elements = if (displayName.endsWith(".docx", ignoreCase = true) || isZipHeader(raw)) {
            parseDocxElements(raw)
        } else {
            // Legacy .doc fallback: extract readable text runs cleanly
            extractReadableStrings(raw).map { DocElement.Paragraph(WordParagraph(it)) }
        }
        if (elements.isEmpty()) {
            throw IllegalStateException("No readable content found in $displayName")
        }
        renderElementsToPdf(elements)
    }

    private fun parseDocxElements(bytes: ByteArray): List<DocElement> {
        var docXml: String? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (entry.name.equals("word/document.xml", ignoreCase = true)) {
                    docXml = readBounded(zis, 12 * 1024 * 1024, "word/document.xml").toString(Charsets.UTF_8)
                    break
                }
            }
        }
        val xml = docXml ?: return emptyList()
        val elements = mutableListOf<DocElement>()
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        var inTable = false
        var inRow = false
        var inCell = false
        val currentTableRows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val currentCellText = StringBuilder()

        var inParagraph = false
        var inText = false
        val paraText = StringBuilder()
        var headingLevel = 0
        var isBullet = false
        var isBold = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "tbl" -> {
                        inTable = true
                        currentTableRows.clear()
                    }
                    "tr" -> if (inTable) {
                        inRow = true
                        currentRow.clear()
                    }
                    "tc" -> if (inRow) {
                        inCell = true
                        currentCellText.clear()
                    }
                    "p" -> if (!inCell) {
                        inParagraph = true
                        paraText.clear()
                        headingLevel = 0
                        isBullet = false
                        isBold = false
                    }
                    "pStyle" -> if (inParagraph) {
                        val v = parser.getAttributeValue(null, "w:val")
                            ?: parser.getAttributeValue(null, "val").orEmpty()
                        headingLevel = when {
                            v.contains("Heading1", true) || v.equals("Title", true) -> 1
                            v.contains("Heading2", true) -> 2
                            v.contains("Heading3", true) -> 3
                            else -> 0
                        }
                        if (v.contains("List", true)) isBullet = true
                    }
                    "numPr" -> if (inParagraph) isBullet = true
                    "b" -> if (inParagraph) isBold = true
                    "t" -> inText = true
                    "tab" -> if (inCell) currentCellText.append("  ") else if (inParagraph) paraText.append("  ")
                    "br" -> if (inCell) currentCellText.append("\n") else if (inParagraph) paraText.append("\n")
                }
                XmlPullParser.TEXT -> if (inText) {
                    val t = parser.text.orEmpty()
                    if (inCell) currentCellText.append(t)
                    else if (inParagraph) paraText.append(t)
                }
                XmlPullParser.END_TAG -> when (tag) {
                    "t" -> inText = false
                    "tc" -> if (inCell) {
                        currentRow.add(currentCellText.toString().trim())
                        inCell = false
                    }
                    "tr" -> if (inRow) {
                        if (currentRow.any { it.isNotBlank() }) currentTableRows.add(currentRow.toList())
                        inRow = false
                    }
                    "tbl" -> if (inTable) {
                        if (currentTableRows.isNotEmpty()) elements.add(DocElement.Table(WordTable(currentTableRows.toList())))
                        inTable = false
                    }
                    "p" -> if (inParagraph) {
                        val txt = paraText.toString().trim()
                        if (txt.isNotEmpty()) {
                            elements.add(DocElement.Paragraph(WordParagraph(txt, headingLevel, isBullet, isBold)))
                        }
                        inParagraph = false
                    }
                }
            }
            event = parser.next()
        }
        return elements
    }

    private fun renderElementsToPdf(elements: List<DocElement>): ByteArray {
        val pageW = 595
        val pageH = 842
        val margin = 46f
        val contentW = (pageW - margin * 2).toInt().coerceAtLeast(50)
        val doc = PdfDocument()
        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
        var canvas = page.canvas
        canvas.drawColor(Color.WHITE)
        var y = margin

        fun nextPage() {
            drawPageFooter(canvas, pageW, pageH, pageNum)
            doc.finishPage(page)
            pageNum++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
            canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            y = margin
        }

        val borderPaint = Paint().apply {
            color = Color.rgb(190, 195, 205)
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }

        try {
            elements.forEach { el ->
                when (el) {
                    is DocElement.Paragraph -> {
                        val p = el.p
                        val textSize = when (p.headingLevel) {
                            1 -> 20f
                            2 -> 15.5f
                            3 -> 13f
                            else -> 11f
                        }
                        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = if (p.headingLevel > 0) Color.rgb(18, 28, 45) else Color.rgb(34, 38, 46)
                            this.textSize = textSize
                            typeface = if (p.headingLevel > 0 || p.isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                        }
                        val display = if (p.isBullet) "• ${p.text}" else p.text
                        val layout = StaticLayout.Builder.obtain(display, 0, display.length, paint, contentW)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .setLineSpacing(2f, 1.18f)
                            .build()
                        if (y + layout.height > pageH - margin - 24f && y > margin + 20f) {
                            nextPage()
                        }
                        canvas.save()
                        canvas.translate(margin, y)
                        layout.draw(canvas)
                        canvas.restore()
                        y += layout.height + if (p.headingLevel > 0) 10f else 7f
                    }
                    is DocElement.Table -> {
                        val rows = el.t.rows
                        val colCount = rows.maxOfOrNull { it.size } ?: 1
                        val colW = contentW.toFloat() / colCount
                        val cellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.rgb(30, 34, 42)
                            textSize = 9.5f
                        }
                        rows.forEachIndexed { rIdx, row ->
                            val rowH = 22f
                            if (y + rowH > pageH - margin - 24f) nextPage()
                            for (cIdx in 0 until colCount) {
                                val x = margin + cIdx * colW
                                val bg = Paint().apply {
                                    color = if (rIdx == 0) Color.rgb(235, 240, 248) else Color.WHITE
                                    style = Paint.Style.FILL
                                }
                                canvas.drawRect(x, y, x + colW, y + rowH, bg)
                                canvas.drawRect(x, y, x + colW, y + rowH, borderPaint)
                                val cellText = row.getOrElse(cIdx) { "" }.take(40)
                                cellPaint.typeface = if (rIdx == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                                canvas.drawText(cellText, x + 5f, y + 14f, cellPaint)
                            }
                            y += rowH
                        }
                        y += 10f
                    }
                }
            }
            drawPageFooter(canvas, pageW, pageH, pageNum)
            doc.finishPage(page)
            val out = ByteArrayOutputStream()
            doc.writeTo(out)
            return out.toByteArray()
        } finally {
            doc.close()
        }
    }

    // -------------------------------------------------------------------------
    // 5. POWERPOINT (.pptx / .ppt) -> PDF
    // -------------------------------------------------------------------------

    suspend fun pptToPdf(context: Context, uri: Uri, displayName: String): ByteArray = withContext(Dispatchers.IO) {
        val raw = context.applicationContext.contentResolver.openInputStream(uri)?.use { readBounded(it, 50 * 1024 * 1024, displayName) }
            ?: throw IllegalStateException("Cannot open $displayName")
        val slides = if (displayName.endsWith(".pptx", ignoreCase = true) || isZipHeader(raw)) {
            parsePptxSlides(raw)
        } else {
            val lines = extractReadableStrings(raw)
            lines.chunked(8).mapIndexed { i, chunk ->
                SlideContent(i + 1, chunk.firstOrNull().orEmpty(), chunk.drop(1), emptyList())
            }
        }
        if (slides.isEmpty()) {
            throw IllegalStateException("No readable slides found in $displayName")
        }
        renderSlidesToPdf(slides)
    }

    private fun parsePptxSlides(bytes: ByteArray): List<SlideContent> {
        val slideXmlMap = mutableMapOf<Int, String>()
        val mediaMap = mutableMapOf<String, ByteArray>()
        val slideRegex = Regex("^ppt/slides/slide(\\d+)\\.xml$", RegexOption.IGNORE_CASE)

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val match = slideRegex.find(entry.name)
                if (match != null) {
                    val num = match.groupValues[1].toIntOrNull() ?: continue
                    slideXmlMap[num] = readBounded(zis, 8 * 1024 * 1024, entry.name).toString(Charsets.UTF_8)
                } else if (entry.name.startsWith("ppt/media/", ignoreCase = true)) {
                    val ext = entry.name.substringAfterLast('.', "").lowercase()
                    if (ext in setOf("jpg", "jpeg", "png", "webp") && mediaMap.size < 30) {
                        mediaMap[entry.name] = readBounded(zis, 10 * 1024 * 1024, entry.name)
                    }
                }
            }
        }

        return slideXmlMap.keys.sorted().map { num ->
            val xml = slideXmlMap[num].orEmpty()
            val paras = extractPptxParagraphs(xml)
            val title = paras.firstOrNull().orEmpty()
            val bullets = if (paras.size > 1) paras.drop(1) else emptyList()
            val firstImg = mediaMap.entries.firstOrNull { it.key.contains("image$num.", true) || it.key.contains("slide$num", true) }?.value
            SlideContent(num, title, bullets, listOfNotNull(firstImg))
        }
    }

    private fun extractPptxParagraphs(xml: String): List<String> {
        val out = mutableListOf<String>()
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))
        var inP = false
        var inT = false
        val buf = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "p" -> { inP = true; buf.clear() }
                    "t" -> if (inP) inT = true
                }
                XmlPullParser.TEXT -> if (inT) buf.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> when (tag) {
                    "t" -> inT = false
                    "p" -> if (inP) {
                        val s = buf.toString().trim()
                        if (s.isNotEmpty()) out.add(s)
                        inP = false
                    }
                }
            }
            event = parser.next()
        }
        return out
    }

    private suspend fun renderSlidesToPdf(slides: List<SlideContent>): ByteArray {
        val pageW = 842
        val pageH = 474 // 16:9 landscape
        val doc = PdfDocument()
        try {
            slides.forEachIndexed { idx, slide ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create())
                val canvas = page.canvas
                canvas.drawColor(Color.rgb(248, 250, 253))

                // Accent bar at top
                val accent = Paint().apply { color = Color.rgb(37, 99, 235) }
                canvas.drawRect(0f, 0f, pageW.toFloat(), 10f, accent)

                // Optional embedded image on slide background
                slide.images.firstOrNull()?.let { imgBytes ->
                    val bmp = ImageIO.decodeJpegBytes(imgBytes)
                    if (bmp != null) {
                        try {
                            val dst = RectF(40f, 70f, pageW - 40f, pageH - 40f)
                            canvas.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 70 })
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    }
                }

                var y = 52f
                if (slide.title.isNotBlank()) {
                    val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(15, 23, 42)
                        textSize = 26f
                        typeface = Typeface.DEFAULT_BOLD
                    }
                    val layout = StaticLayout.Builder.obtain(slide.title, 0, slide.title.length, tp, pageW - 96)
                        .setLineSpacing(2f, 1.12f)
                        .build()
                    canvas.save()
                    canvas.translate(48f, y)
                    layout.draw(canvas)
                    canvas.restore()
                    y += layout.height + 24f
                }

                val bp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(51, 65, 85)
                    textSize = 15f
                }
                slide.bullets.forEach { b ->
                    if (y > pageH - 48f) return@forEach
                    val text = "• $b"
                    val layout = StaticLayout.Builder.obtain(text, 0, text.length, bp, pageW - 112)
                        .setLineSpacing(2f, 1.2f)
                        .build()
                    canvas.save()
                    canvas.translate(56f, y)
                    layout.draw(canvas)
                    canvas.restore()
                    y += layout.height + 10f
                }

                val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(100, 116, 139)
                    textSize = 10f
                }
                canvas.drawText("Slide ${idx + 1} / ${slides.size}", pageW - 108f, pageH - 18f, fp)
                doc.finishPage(page)
            }
            val out = ByteArrayOutputStream()
            doc.writeTo(out)
            return out.toByteArray()
        } finally {
            doc.close()
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun drawPageFooter(canvas: Canvas, pageW: Int, pageH: Int, pageNum: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(130, 138, 150)
            textSize = 9f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("Page $pageNum", pageW / 2f, pageH - 18f, p)
    }

    private fun computeAvgLineHeight(blocks: List<OcrBlockResult>, pageHeight: Int): Float {
        val heights = blocks.mapNotNull { b ->
            val lines = b.text.lines().count { it.isNotBlank() }.coerceAtLeast(1)
            b.boundingBox?.height()?.toFloat()?.div(lines)
        }
        return if (heights.isNotEmpty()) heights.average().toFloat().coerceAtLeast(10f)
        else (pageHeight * 0.02f).coerceAtLeast(12f)
    }

    private fun compressJpeg(bmp: Bitmap, quality: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(30, 95), baos)
        return baos.toByteArray()
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun xmlEscape(s: String): String =
        s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

    private fun escapeRtf(s: String): String =
        buildString {
            s.forEach { ch ->
                when {
                    ch == '\\' -> append("\\\\")
                    ch == '{' -> append("\\{")
                    ch == '}' -> append("\\}")
                    ch.code < 128 -> append(ch)
                    else -> append("\\u${ch.code}?")
                }
            }
        }

    private fun bytesToHex(bytes: ByteArray): String {
        val hex = "0123456789abcdef"
        val sb = StringBuilder(bytes.size * 2)
        bytes.forEach { b ->
            val v = b.toInt() and 0xFF
            sb.append(hex[v ushr 4])
            sb.append(hex[v and 0x0F])
        }
        return sb.toString()
    }

    private fun readBounded(input: java.io.InputStream, maxBytes: Int, label: String): ByteArray {
        val baos = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) {
                throw IllegalStateException("$label exceeds offline limit (${maxBytes / (1024 * 1024)} MB).")
            }
            baos.write(buf, 0, n)
        }
        return baos.toByteArray()
    }

    private fun isZipHeader(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    private fun extractReadableStrings(bytes: ByteArray): List<String> {
        // Basic offline printable-text extractor for legacy binary .doc / .ppt files
        val ascii = String(bytes, Charset.forName("ISO-8859-1"))
        return Regex("[A-Za-z0-9 ,.;:!?()'\"\\-/@#]{12,}")
            .findAll(ascii)
            .map { it.value.trim() }
            .filter { it.count { c -> c.isLetter() } >= 8 }
            .distinct()
            .take(400)
            .toList()
    }

    private const val DOCX_CONTENT_TYPES =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
            """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
            """<Default Extension="xml" ContentType="application/xml"/>""" +
            """<Default Extension="jpg" ContentType="image/jpeg"/>""" +
            """<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""" +
            """<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""" +
            """</Types>"""

    private const val DOCX_ROOT_RELS =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>""" +
            """</Relationships>"""

    private const val DOCX_STYLES =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""" +
            """<w:style w:type="paragraph" w:styleId="Normal" w:default="1"><w:name w:val="Normal"/></w:style>""" +
            """<w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/>""" +
            """<w:pPr><w:spacing w:before="200" w:after="100"/></w:pPr>""" +
            """<w:rPr><w:b/><w:sz w:val="30"/></w:rPr></w:style>""" +
            """<w:style w:type="paragraph" w:styleId="ListParagraph"><w:name w:val="List Paragraph"/>""" +
            """<w:pPr><w:ind w:left="360"/></w:pPr></w:style>""" +
            """</w:styles>"""

    private const val PPTX_SLIDE_MASTER_RELS =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>""" +
            """</Relationships>"""

    private const val PPTX_SLIDE_LAYOUT =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
            """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """ +
            """xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="blank" preserve="1">""" +
            """<p:cSld name="Blank"><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>""" +
            """<p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>""" +
            """</p:spTree></p:cSld></p:sldLayout>"""

    private const val PPTX_SLIDE_LAYOUT_RELS =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>""" +
            """</Relationships>"""

    private const val PPTX_THEME =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="Croply">""" +
            """<a:themeElements><a:clrScheme name="Croply">""" +
            """<a:dk1><a:srgbClr val="0F172A"/></a:dk1><a:lt1><a:srgbClr val="FFFFFF"/></a:lt1>""" +
            """<a:dk2><a:srgbClr val="334155"/></a:dk2><a:lt2><a:srgbClr val="F1F5F9"/></a:lt2>""" +
            """<a:accent1><a:srgbClr val="2563EB"/></a:accent1><a:accent2><a:srgbClr val="16A34A"/></a:accent2>""" +
            """<a:accent3><a:srgbClr val="9333EA"/></a:accent3><a:accent4><a:srgbClr val="D97706"/></a:accent4>""" +
            """<a:accent5><a:srgbClr val="0891B2"/></a:accent5><a:accent6><a:srgbClr val="DC2626"/></a:accent6>""" +
            """<a:hlink><a:srgbClr val="2563EB"/></a:hlink><a:folHlink><a:srgbClr val="6D28D9"/></a:folHlink>""" +
            """</a:clrScheme><a:fontScheme name="Croply"><a:majorFont><a:latin typeface="Calibri"/></a:majorFont>""" +
            """<a:minorFont><a:latin typeface="Calibri"/></a:minorFont></a:fontScheme>""" +
            """<a:fmtScheme name="Croply"><a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst>""" +
            """<a:lnStyleLst><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst>""" +
            """<a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>""" +
            """<a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst></a:fmtScheme>""" +
            """</a:themeElements></a:theme>"""

    private const val PPTX_SLIDE_MASTER =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
            """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """ +
            """xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">""" +
            """<p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>""" +
            """<p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>""" +
            """</p:spTree></p:cSld><p:txStyles/></p:sldMaster>"""
}
