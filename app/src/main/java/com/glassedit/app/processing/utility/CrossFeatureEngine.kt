package com.glassedit.app.processing.utility

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.OpenableColumns
import android.text.Html
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xml.sax.InputSource
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringReader
import java.io.StringWriter
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil

enum class DataFormatKind(val label: String, val ext: String) {
    JSON("JSON", "json"),
    XML("XML", "xml"),
    YAML("YAML", "yaml"),
    CSV("CSV", "csv"),
}

data class TextStatsResult(
    val words: Int,
    val charsWithSpaces: Int,
    val charsNoSpaces: Int,
    val sentences: Int,
    val paragraphs: Int,
    val readingTimeLabel: String,
    val speakingTimeLabel: String,
)

data class DataToolResult(
    val output: String,
    val valid: Boolean,
    val message: String,
)

/**
 * Pure offline Cross Feature Engine:
 * - ZIP archiving (with optional AES-256-GCM encryption)
 * - Standalone AES-256-GCM file encrypt / decrypt
 * - Private storage browser + FileProvider share-out
 * - Word / char / sentence / reading-time stats
 * - Markdown -> HTML & PDF export
 * - JSON / XML / YAML / CSV format, minify, validate
 */
object CrossFeatureEngine {

    private val AES_MAGIC = "CRPLYENC1".toByteArray(Charsets.US_ASCII)
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val TAG_BITS = 128
    private const val PBKDF2_ITERS = 100_000
    private const val MAX_ENTRY_BYTES = 120L * 1024L * 1024L

    private fun deriveAesKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(keyBytes, "AES")
    }

    suspend fun encryptBytesAes256(plain: ByteArray, password: String): ByteArray = withContext(Dispatchers.Default) {
        require(password.isNotEmpty()) { "Password cannot be empty" }
        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { rng.nextBytes(it) }
        val key = deriveAesKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val ct = cipher.doFinal(plain)
        val bb = ByteBuffer.allocate(AES_MAGIC.size + salt.size + iv.size + ct.size)
        bb.put(AES_MAGIC)
        bb.put(salt)
        bb.put(iv)
        bb.put(ct)
        bb.array()
    }

    suspend fun decryptBytesAes256(payload: ByteArray, password: String): ByteArray = withContext(Dispatchers.Default) {
        require(password.isNotEmpty()) { "Password cannot be empty" }
        val minLen = AES_MAGIC.size + SALT_LEN + IV_LEN + 16
        require(payload.size >= minLen) { "File is too small or not a valid AES archive" }
        val header = payload.copyOfRange(0, AES_MAGIC.size)
        require(header.contentEquals(AES_MAGIC)) { "Not a Croply AES-256 encrypted file" }
        val saltStart = AES_MAGIC.size
        val ivStart = saltStart + SALT_LEN
        val ctStart = ivStart + IV_LEN
        val salt = payload.copyOfRange(saltStart, ivStart)
        val iv = payload.copyOfRange(ivStart, ctStart)
        val ct = payload.copyOfRange(ctStart, payload.size)
        val key = deriveAesKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        try {
            cipher.doFinal(ct)
        } catch (_: Exception) {
            error("Wrong password or corrupted encrypted file")
        }
    }

    /** Creates a ZIP archive from multiple SAF URIs. Optionally encrypts the ZIP with AES-256-GCM. */
    suspend fun buildZipFromUris(
        context: Context,
        uris: List<Uri>,
        password: String = "",
        compressionLevel: Int = 6,
    ): Pair<ByteArray, String> = withContext(Dispatchers.IO) {
        require(uris.isNotEmpty()) { "Pick at least one file" }
        val appCtx = context.applicationContext
        val baos = ByteArrayOutputStream()
        val usedNames = HashSet<String>()
        ZipOutputStream(baos).use { zos ->
            zos.setLevel(compressionLevel.coerceIn(0, 9))
            uris.forEachIndexed { idx, uri ->
                coroutineContext.ensureActive()
                val rawName = queryUriName(appCtx, uri, "file_${idx + 1}")
                val safeName = uniqueEntryName(rawName, usedNames)
                appCtx.contentResolver.openInputStream(uri)?.use { input ->
                    zos.putNextEntry(ZipEntry(safeName))
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_ENTRY_BYTES) error("$safeName exceeds 120 MB limit")
                        zos.write(buf, 0, read)
                    }
                    zos.closeEntry()
                }
            }
        }
        val zipBytes = baos.toByteArray()
        if (password.isNotBlank()) {
            val enc = encryptBytesAes256(zipBytes, password)
            enc to "zip.enc"
        } else {
            zipBytes to "zip"
        }
    }

    /** Creates a ZIP archive recursively from a local File folder. Optionally encrypts with AES-256-GCM. */
    suspend fun buildZipFromFolder(
        folder: File,
        password: String = "",
        compressionLevel: Int = 6,
    ): Pair<ByteArray, String> = withContext(Dispatchers.IO) {
        require(folder.exists() && folder.isDirectory) { "Folder not found" }
        val baos = ByteArrayOutputStream()
        val rootPath = folder.toPath()
        val rootCanon = folder.canonicalPath + File.separator
        val maxTotalBytes = 150L * 1024L * 1024L
        var totalWritten = 0L
        ZipOutputStream(baos).use { zos ->
            zos.setLevel(compressionLevel.coerceIn(0, 9))
            folder.walkTopDown().filter { it.isFile }.forEach { f ->
                coroutineContext.ensureActive()
                if (!f.canonicalPath.startsWith(rootCanon)) return@forEach // skip escaping symlinks
                if (f.length() > MAX_ENTRY_BYTES) error("${f.name} exceeds 120 MB limit")
                totalWritten += f.length()
                if (totalWritten > maxTotalBytes) error("Archive exceeds 150 MB in-memory limit")
                val rel = rootPath.relativize(f.toPath()).toString().replace('\\', '/')
                zos.putNextEntry(ZipEntry(rel))
                f.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        val zipBytes = baos.toByteArray()
        if (password.isNotBlank()) {
            encryptBytesAes256(zipBytes, password) to "zip.enc"
        } else {
            zipBytes to "zip"
        }
    }

    private fun uniqueEntryName(raw: String, used: MutableSet<String>): String {
        val clean = raw.replace("..", "_").replace('/', '_').replace('\\', '_').ifBlank { "file" }
        if (used.add(clean)) return clean
        val dot = clean.lastIndexOf('.')
        val stem = if (dot > 0) clean.substring(0, dot) else clean
        val ext = if (dot > 0) clean.substring(dot) else ""
        var n = 2
        while (!used.add("${stem}_$n$ext")) n++
        return "${stem}_$n$ext"
    }

    fun queryUriName(context: Context, uri: Uri, fallback: String = "file"): String {
        return runCatching {
            context.applicationContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback
    }

    fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "${"%.1f".format(bytes / 1024.0)} KB"
            bytes < 1024L * 1024L * 1024L -> "${"%.2f".format(bytes / (1024.0 * 1024.0))} MB"
            else -> "${"%.2f".format(bytes / (1024.0 * 1024.0 * 1024.0))} GB"
        }
    }

    fun shareFileOut(context: Context, file: File, mime: String = "*/*") {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share ${file.name}")
        if (context !is android.app.Activity) {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    // ─── Word, Character, Sentence & Reading Time ───
    fun analyzeText(text: String, wpm: Int = 200): TextStatsResult {
        if (text.isBlank()) {
            return TextStatsResult(0, 0, 0, 0, 0, "0 sec", "0 sec")
        }
        val words = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
        val charsWithSpaces = text.length
        val charsNoSpaces = text.count { !it.isWhitespace() }
        val sentences = Regex("[.!?]+(?:\\s|$)").findAll(text.trim()).count().coerceAtLeast(if (words > 0) 1 else 0)
        val paragraphs = text.split(Regex("\\n\\s*\\n")).count { it.isNotBlank() }.coerceAtLeast(if (words > 0) 1 else 0)
        fun fmtMinutes(rate: Int): String {
            val sec = ceil(words * 60.0 / rate.coerceAtLeast(60)).toInt()
            return if (sec < 60) "$sec sec" else {
                val m = sec / 60
                val s = sec % 60
                if (s == 0) "$m min" else "$m min $s sec"
            }
        }
        return TextStatsResult(words, charsWithSpaces, charsNoSpaces, sentences, paragraphs, fmtMinutes(wpm), fmtMinutes(130))
    }

    // ─── Markdown -> HTML & PDF ───
    fun markdownToHtmlDocument(markdown: String, title: String = "Markdown Export"): String {
        val lines = markdown.replace("\r\n", "\n").split("\n")
        val body = StringBuilder()
        var inList = false
        var inCode = false
        fun closeList() {
            if (inList) {
                body.append("</ul>\n")
                inList = false
            }
        }
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        fun inlineFmt(raw: String): String {
            var s = esc(raw)
            s = s.replace(Regex("`([^`]+)`"), "<code>$1</code>")
            s = s.replace(Regex("\\*\\*([^*]+)\\*\\*"), "<strong>$1</strong>")
            s = s.replace(Regex("__([^_]+)__"), "<strong>$1</strong>")
            s = s.replace(Regex("\\*([^*]+)\\*"), "<em>$1</em>")
            s = s.replace(Regex("_([^_]+)_"), "<em>$1</em>")
            s = s.replace(Regex("\\[([^\\]]+)]\\(([^)]+)\\)")) { m ->
                val label = m.groupValues[1]
                val rawUrl = m.groupValues[2].trim()
                val lower = rawUrl.lowercase()
                val safeScheme = lower.startsWith("http://") || lower.startsWith("https://") ||
                    lower.startsWith("mailto:") || lower.startsWith("#") || !lower.contains(":")
                if (safeScheme) {
                    val safeUrl = rawUrl.replace("\"", "&quot;")
                    "<a href=\"$safeUrl\">$label</a>"
                } else {
                    label
                }
            }
            return s
        }
        for (line in lines) {
            val trimmed = line.trimEnd()
            if (trimmed.startsWith("```")) {
                closeList()
                if (!inCode) {
                    body.append("<pre><code>")
                    inCode = true
                } else {
                    body.append("</code></pre>\n")
                    inCode = false
                }
                continue
            }
            if (inCode) {
                body.append(esc(trimmed)).append("\n")
                continue
            }
            when {
                trimmed.isBlank() -> closeList()
                trimmed.startsWith("### ") -> { closeList(); body.append("<h3>${inlineFmt(trimmed.removePrefix("### "))}</h3>\n") }
                trimmed.startsWith("## ") -> { closeList(); body.append("<h2>${inlineFmt(trimmed.removePrefix("## "))}</h2>\n") }
                trimmed.startsWith("# ") -> { closeList(); body.append("<h1>${inlineFmt(trimmed.removePrefix("# "))}</h1>\n") }
                trimmed.startsWith("> ") -> { closeList(); body.append("<blockquote>${inlineFmt(trimmed.removePrefix("> "))}</blockquote>\n") }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    if (!inList) { body.append("<ul>\n"); inList = true }
                    body.append("<li>${inlineFmt(trimmed.substring(2))}</li>\n")
                }
                trimmed == "---" || trimmed == "***" -> { closeList(); body.append("<hr/>\n") }
                else -> { closeList(); body.append("<p>${inlineFmt(trimmed)}</p>\n") }
            }
        }
        closeList()
        if (inCode) body.append("</code></pre>\n")
        return """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8"/>
<meta name="viewport" content="width=device-width,initial-scale=1"/>
<title>${esc(title)}</title>
<style>
body{font-family:-apple-system,Segoe UI,Roboto,sans-serif;max-width:780px;margin:28px auto;padding:0 18px;line-height:1.6;color:#111}
h1,h2,h3{margin-top:1.3em;margin-bottom:.4em}
code{background:#f1f3f5;padding:2px 5px;border-radius:4px;font-family:monospace;font-size:.92em}
pre{background:#12161f;color:#e6edf3;padding:14px;border-radius:8px;overflow-x:auto}
pre code{background:transparent;color:inherit;padding:0}
blockquote{border-left:4px solid #38bdf8;margin:12px 0;padding:4px 14px;color:#444;background:#f8fafc}
hr{border:none;border-top:1px solid #e2e8f0;margin:20px 0}
</style>
</head>
<body>
$body
</body>
</html>"""
    }

    suspend fun exportMarkdownToPdf(markdown: String, title: String = "Markdown"): ByteArray = withContext(Dispatchers.Default) {
        val html = markdownToHtmlDocument(markdown, title)
        val spanned = Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT)
        val text = spanned.toString().trim().ifEmpty { " " }
        exportPlainTextToPdf(text, title)
    }

    suspend fun exportPlainTextToPdf(
        text: String,
        title: String = "",
        pageWidthPt: Int = 595,
        pageHeightPt: Int = 842,
        fontSizePt: Float = 11.5f,
    ): ByteArray = withContext(Dispatchers.Default) {
        val margin = 42f
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = fontSizePt.coerceIn(8f, 28f)
            typeface = Typeface.SANS_SERIF
        }
        val bodyText = if (title.isNotBlank()) "$title\n\n$text" else text.ifEmpty { " " }
        val contentW = (pageWidthPt - margin * 2f).toInt().coerceAtLeast(100)
        val contentH = (pageHeightPt - margin * 2f).toFloat()
        val layout = StaticLayout.Builder.obtain(bodyText, 0, bodyText.length, tp, contentW)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(3f, 1.25f)
            .build()
        val pdf = PdfDocument()
        try {
            var lineIdx = 0
            var pageNum = 1
            while (lineIdx < layout.lineCount || pageNum == 1) {
                coroutineContext.ensureActive()
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, pageNum).create())
                page.canvas.drawColor(Color.WHITE)
                if (lineIdx < layout.lineCount) {
                    val startY = layout.getLineTop(lineIdx)
                    var endLine = lineIdx
                    while (endLine < layout.lineCount) {
                        if (layout.getLineBottom(endLine) - startY > contentH && endLine > lineIdx) break
                        endLine++
                    }
                    page.canvas.save()
                    page.canvas.translate(margin, margin - startY)
                    page.canvas.clipRect(0f, startY.toFloat(), contentW.toFloat(), layout.getLineBottom(endLine - 1).toFloat())
                    layout.draw(page.canvas)
                    page.canvas.restore()
                    lineIdx = endLine
                }
                pdf.finishPage(page)
                pageNum++
                if (pageNum > 200) break
            }
            ByteArrayOutputStream().use { pdf.writeTo(it); it.toByteArray() }
        } finally {
            pdf.close()
        }
    }

    // ─── JSON, XML, YAML, CSV: Format / Minify / Validate ───
    fun processData(input: String, format: DataFormatKind, action: String): DataToolResult {
        val raw = input.trim()
        if (raw.isEmpty()) return DataToolResult("", false, "Input is empty")
        return when (format) {
            DataFormatKind.JSON -> processJson(raw, action)
            DataFormatKind.XML -> processXml(raw, action)
            DataFormatKind.YAML -> processYaml(raw, action)
            DataFormatKind.CSV -> processCsv(raw, action)
        }
    }

    private fun processJson(raw: String, action: String): DataToolResult {
        return try {
            val parsed: Any = when {
                raw.startsWith("{") -> JSONObject(raw)
                raw.startsWith("[") -> JSONArray(raw)
                else -> return DataToolResult(raw, false, "JSON must start with { or [")
            }
            val out = when (action) {
                "format" -> if (parsed is JSONObject) parsed.toString(2) else (parsed as JSONArray).toString(2)
                "minify" -> parsed.toString()
                else -> raw
            }
            DataToolResult(out, true, "Valid JSON ✓")
        } catch (e: Exception) {
            DataToolResult(raw, false, "Invalid JSON: ${e.message ?: "syntax error"}")
        }
    }

    private fun processXml(raw: String, action: String): DataToolResult {
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                // Prevent XXE
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            }
            val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(raw)))
            val transformer = TransformerFactory.newInstance().newTransformer().apply {
                setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, if (raw.startsWith("<?xml")) "no" else "yes")
                setOutputProperty(OutputKeys.INDENT, if (action == "format") "yes" else "no")
                if (action == "format") setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2")
            }
            val sw = StringWriter()
            transformer.transform(DOMSource(doc), StreamResult(sw))
            val out = if (action == "minify") sw.toString().replace(Regex(">\\s+<"), "><").trim() else sw.toString().trim()
            DataToolResult(out, true, "Valid XML ✓")
        } catch (e: Exception) {
            DataToolResult(raw, false, "Invalid XML: ${e.message ?: "syntax error"}")
        }
    }

    private fun processYaml(raw: String, action: String): DataToolResult {
        val lines = raw.lines()
        val errors = mutableListOf<String>()
        lines.forEachIndexed { idx, line ->
            if (line.contains('\t')) errors.add("Line ${idx + 1}: tab character (use spaces)")
            val t = line.trim()
            if (t.isNotEmpty() && !t.startsWith("#") && !t.startsWith("-") && !t.contains(":")) {
                errors.add("Line ${idx + 1}: missing ':' key/value separator")
            }
        }
        val out = when (action) {
            "format" -> lines.joinToString("\n") { line ->
                val leading = line.takeWhile { it == ' ' || it == '\t' }.replace("\t", "  ")
                leading + line.trim()
            }.trimEnd()
            "minify" -> lines.filter { it.trim().isNotEmpty() && !it.trim().startsWith("#") }.joinToString("\n") { it.trimEnd() }
            else -> raw
        }
        return if (errors.isEmpty()) DataToolResult(out, true, "YAML structure looks valid ✓ (${lines.size} lines)")
        else DataToolResult(out, false, errors.take(3).joinToString("; "))
    }

    private fun processCsv(raw: String, action: String): DataToolResult {
        val rows = raw.lines().filter { it.isNotBlank() }.map { parseCsvLine(it) }
        if (rows.isEmpty()) return DataToolResult("", false, "No CSV rows found")
        val colCount = rows.first().size
        val mismatched = rows.indexOfFirst { it.size != colCount }
        val out = when (action) {
            "format" -> {
                val widths = IntArray(colCount)
                rows.forEach { r -> r.forEachIndexed { i, c -> if (i < colCount) widths[i] = maxOf(widths[i], c.length) } }
                rows.joinToString("\n") { r ->
                    r.mapIndexed { i, c -> if (i < colCount) c.padEnd(widths[i]) else c }.joinToString(" , ")
                }
            }
            "minify" -> rows.joinToString("\n") { r ->
                r.joinToString(",") { cell -> if (cell.contains(',') || cell.contains('"')) "\"${cell.replace("\"", "\"\"")}\"" else cell }
            }
            else -> raw
        }
        return if (mismatched == -1) DataToolResult(out, true, "Valid CSV ✓ (${rows.size} rows × $colCount cols)")
        else DataToolResult(out, false, "Row ${mismatched + 1} has ${rows[mismatched].size} cols (expected $colCount)")
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> { cur.append('"'); i++ }
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> { result.add(cur.toString().trim()); cur.clear() }
                else -> cur.append(ch)
            }
            i++
        }
        result.add(cur.toString().trim())
        return result
    }
}
