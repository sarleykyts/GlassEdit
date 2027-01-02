package com.glassedit.app.processing.utility

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.coroutines.coroutineContext

data class PdfProtectConfig(
    val userPassword: String,
    val ownerPassword: String = "",
    val allowPrinting: Boolean = true,
    val allowCopying: Boolean = false,
    val allowModifying: Boolean = false,
    val maxPageEdge: Int = 1600,
    val jpegQuality: Int = 82,
)

/**
 * 100% offline PDF Password Encryption Engine.
 * Implements ISO 32000-1 (PDF 1.7) Standard Security Handler:
 *   /Filter /Standard  /V 2  /R 3  /Length 128  (RC4-128)
 * Pure Kotlin using java.security.MessageDigest (MD5) — zero external dependencies.
 */
private data class SecRenderedPage(val widthPt: Int, val heightPt: Int, val imgW: Int, val imgH: Int, val jpg: ByteArray)

object PdfSecurityEngine {

    private val PADDING = byteArrayOf(
        0x28, 0xBF.toByte(), 0x4E, 0x5E, 0x4E, 0x75, 0x8A.toByte(), 0x41,
        0x64, 0x00, 0x4E, 0x56, 0xFF.toByte(), 0xFA.toByte(), 0x01, 0x08,
        0x2E, 0x2E, 0x00, 0xB6.toByte(), 0xD0.toByte(), 0x68, 0x3E, 0x80.toByte(),
        0x2F, 0x0C, 0xA9.toByte(), 0xFE.toByte(), 0x64, 0x53, 0x69, 0x7A,
    )

    suspend fun protectPdf(
        pages: List<PdfPageRef>,
        config: PdfProtectConfig,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): ByteArray = withContext(Dispatchers.IO) {
        if (pages.isEmpty()) throw IllegalArgumentException("Load a PDF first.")
        if (config.userPassword.isEmpty()) throw IllegalArgumentException("Enter a password to protect the PDF.")

        val ownerPwd = if (config.ownerPassword.isNotBlank()) config.ownerPassword else config.userPassword
        val docId = ByteArray(16).also { SecureRandom().nextBytes(it) }

        // ISO 32000-1 Table 22 permission flags (bits 1-indexed; reserved bits 7,8,13-32 set to 1)
        var perms = 0xFFFFF0C0.toInt()
        if (config.allowPrinting) perms = perms or (1 shl 2) or (1 shl 11) // bits 3 & 12
        if (config.allowModifying) perms = perms or (1 shl 3) or (1 shl 5) // bits 4 & 6
        if (config.allowCopying) perms = perms or (1 shl 4) or (1 shl 9)   // bits 5 & 10

        val ownerHash = computeOwnerEntry(ownerPwd, config.userPassword)
        val fileKey = computeEncryptionKey(config.userPassword, ownerHash, perms, docId)
        val userHash = computeUserEntry(fileKey, docId)

        // Pre-render each page as a crisp JPEG stream (safe offline compatibility with any source PDF)
        val renderedPages = mutableListOf<SecRenderedPage>()
        pages.forEachIndexed { idx, ref ->
            coroutineContext.ensureActive()
            withContext(Dispatchers.Main) { onProgress(idx + 1, pages.size) }
            val bmp = PdfSuiteProcessor.renderPage(ref, maxEdge = config.maxPageEdge, forPrint = true)
            try {
                val baos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, config.jpegQuality.coerceIn(45, 95), baos)
                renderedPages.add(SecRenderedPage(ref.widthPt.coerceAtLeast(1), ref.heightPt.coerceAtLeast(1), bmp.width, bmp.height, baos.toByteArray()))
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }

        // Build PDF 1.4 with encrypted streams & strings
        val out = ByteArrayOutputStream()
        val offsets = mutableListOf<Int>()
        fun writeAscii(s: String) {
            out.write(s.toByteArray(Charsets.ISO_8859_1))
        }
        fun startObj(num: Int) {
            while (offsets.size < num) offsets.add(0)
            offsets[num - 1] = out.size()
            writeAscii("$num 0 obj\n")
        }
        fun endObj() {
            writeAscii("\nendobj\n")
        }

        // Header + binary marker
        writeAscii("%PDF-1.4\n")
        out.write(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))

        // Object layout:
        // 1: Catalog
        // 2: Pages
        // 3: Encrypt dict (NOT itself encrypted)
        // For each page i in 0 until N:
        //   4 + i*3: Page
        //   5 + i*3: Image XObject (/DCTDecode) — encrypted
        //   6 + i*3: Content stream — encrypted
        val n = renderedPages.size
        val pageObjIds = (0 until n).map { 4 + it * 3 }

        // 1: Catalog
        startObj(1)
        writeAscii("<< /Type /Catalog /Pages 2 0 R >>")
        endObj()

        // 2: Pages
        startObj(2)
        val kids = pageObjIds.joinToString(" ") { "$it 0 R" }
        writeAscii("<< /Type /Pages /Count $n /Kids [ $kids ] >>")
        endObj()

        // 3: Encrypt dictionary
        startObj(3)
        writeAscii(
            "<< /Filter /Standard /V 2 /R 3 /Length 128 /P $perms " +
                "/O <${toHex(ownerHash)}> /U <${toHex(userHash)}> >>"
        )
        endObj()

        renderedPages.forEachIndexed { idx, rp ->
            val pw = rp.widthPt; val ph = rp.heightPt; val jpg = rp.jpg
            val pObj = 4 + idx * 3
            val imgObj = 5 + idx * 3
            val cntObj = 6 + idx * 3

            // Page object
            startObj(pObj)
            writeAscii(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $pw $ph] " +
                    "/Resources << /XObject << /Im$idx $imgObj 0 R >> >> " +
                    "/Contents $cntObj 0 R >>"
            )
            endObj()

            // Encrypted JPEG stream
            val encJpg = cryptObject(fileKey, imgObj, 0, jpg)
            startObj(imgObj)
            writeAscii(
                "<< /Type /XObject /Subtype /Image /Width ${rp.imgW} /Height ${rp.imgH} " +
                    "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${encJpg.size} >>\nstream\n"
            )
            out.write(encJpg)
            writeAscii("\nendstream")
            endObj()

            // Encrypted content stream
            val rawContent = "q $pw 0 0 $ph 0 0 cm /Im$idx Do Q\n".toByteArray(Charsets.ISO_8859_1)
            val encContent = cryptObject(fileKey, cntObj, 0, rawContent)
            startObj(cntObj)
            writeAscii("<< /Length ${encContent.size} >>\nstream\n")
            out.write(encContent)
            writeAscii("\nendstream")
            endObj()
        }

        // Cross-reference table
        val xrefPos = out.size()
        val totalObjs = offsets.size + 1
        writeAscii("xref\n0 $totalObjs\n")
        writeAscii("0000000000 65535 f \n")
        offsets.forEach { off ->
            writeAscii(String.format(java.util.Locale.US, "%010d 00000 n \n", off))
        }

        val idHex = toHex(docId)
        writeAscii(
            "trailer\n<< /Size $totalObjs /Root 1 0 R /Encrypt 3 0 R /ID [ <$idHex> <$idHex> ] >>\n" +
                "startxref\n$xrefPos\n%%EOF\n"
        )
        out.toByteArray()
    }

    // -------------------------------------------------------------------------
    // ISO 32000-1 Algorithms 1, 2, 3, 5 (RC4-128, R=3)
    // -------------------------------------------------------------------------

    private fun padPassword(pwd: String): ByteArray {
        val raw = pwd.toByteArray(Charsets.ISO_8859_1)
        val out = ByteArray(32)
        val copyLen = minOf(raw.size, 32)
        System.arraycopy(raw, 0, out, 0, copyLen)
        if (copyLen < 32) {
            System.arraycopy(PADDING, 0, out, copyLen, 32 - copyLen)
        }
        return out
    }

    private fun md5(vararg chunks: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("MD5")
        chunks.forEach { md.update(it) }
        return md.digest()
    }

    private fun rc4(key: ByteArray, data: ByteArray): ByteArray {
        val s = IntArray(256) { it }
        var j = 0
        for (i in 0 until 256) {
            j = (j + s[i] + (key[i % key.size].toInt() and 0xFF)) and 0xFF
            val tmp = s[i]; s[i] = s[j]; s[j] = tmp
        }
        val out = ByteArray(data.size)
        var i = 0
        j = 0
        for (k in data.indices) {
            i = (i + 1) and 0xFF
            j = (j + s[i]) and 0xFF
            val tmp = s[i]; s[i] = s[j]; s[j] = tmp
            val t = (s[i] + s[j]) and 0xFF
            out[k] = (data[k].toInt() xor s[t]).toByte()
        }
        return out
    }

    private fun computeOwnerEntry(ownerPwd: String, userPwd: String): ByteArray {
        var key = md5(padPassword(ownerPwd))
        repeat(50) { key = md5(key) }
        val key128 = key.copyOf(16)
        var enc = rc4(key128, padPassword(userPwd))
        val tmpKey = ByteArray(16)
        for (i in 1..19) {
            for (b in 0 until 16) tmpKey[b] = (key128[b].toInt() xor i).toByte()
            enc = rc4(tmpKey, enc)
        }
        return enc
    }

    private fun computeEncryptionKey(
        userPwd: String,
        ownerEntry: ByteArray,
        permissions: Int,
        docId: ByteArray,
    ): ByteArray {
        val pBytes = byteArrayOf(
            (permissions and 0xFF).toByte(),
            ((permissions ushr 8) and 0xFF).toByte(),
            ((permissions ushr 16) and 0xFF).toByte(),
            ((permissions ushr 24) and 0xFF).toByte(),
        )
        var hash = md5(padPassword(userPwd), ownerEntry, pBytes, docId)
        repeat(50) { hash = md5(hash.copyOf(16)) }
        return hash.copyOf(16)
    }

    private fun computeUserEntry(fileKey: ByteArray, docId: ByteArray): ByteArray {
        val hash = md5(PADDING, docId)
        var enc = rc4(fileKey, hash)
        val tmpKey = ByteArray(16)
        for (i in 1..19) {
            for (b in 0 until 16) tmpKey[b] = (fileKey[b].toInt() xor i).toByte()
            enc = rc4(tmpKey, enc)
        }
        return enc + ByteArray(16) // Pad to 32 bytes for /U
    }

    private fun cryptObject(fileKey: ByteArray, objNum: Int, genNum: Int, data: ByteArray): ByteArray {
        val ext = byteArrayOf(
            (objNum and 0xFF).toByte(),
            ((objNum ushr 8) and 0xFF).toByte(),
            ((objNum ushr 16) and 0xFF).toByte(),
            (genNum and 0xFF).toByte(),
            ((genNum ushr 8) and 0xFF).toByte(),
        )
        val objKey = md5(fileKey, ext).copyOf(minOf(fileKey.size + 5, 16))
        return rc4(objKey, data)
    }

    private fun toHex(bytes: ByteArray): String {
        val hex = "0123456789ABCDEF"
        val sb = StringBuilder(bytes.size * 2)
        bytes.forEach { b ->
            val v = b.toInt() and 0xFF
            sb.append(hex[v ushr 4])
            sb.append(hex[v and 0x0F])
        }
        return sb.toString()
    }
}
