package com.glassedit.app.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.processing.utility.CrossFeatureEngine
import com.glassedit.app.processing.utility.DataFormatKind
import com.glassedit.app.ui.ScrollablePillRow
import com.glassedit.app.ui.glass.GlassCard
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.glass.GlassPill
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.domain.usecase.OutputPathProvider
import com.glassedit.domain.usecase.SaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CrossFeatureToolkitScreen(
    toolId: String,
    outputProvider: OutputPathProvider,
    isBusy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onToast: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalGlassPalette.current

    suspend fun saveResult(fileName: String, mime: String, bytes: ByteArray) {
        when (val res = outputProvider.writeBytes(fileName, mime, bytes)) {
            is SaveResult.Success -> onToast("Saved ${res.finalFileName} to ${outputProvider.displayPath}")
            is SaveResult.Failure -> onToast("Save failed: ${res.message}")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (toolId) {
            "pdf_zip", "cross_zip" -> {
                val isPdfOnly = toolId == "pdf_zip"
                val pickedUris = remember(toolId) { mutableStateListOf<Uri>() }
                val uriNames = rememberUriDisplayNames(pickedUris, fallbackPrefix = if (isPdfOnly) "pdf" else "file")
                var password by remember(toolId) { mutableStateOf("") }
                var level by remember(toolId) { mutableIntStateOf(6) }
                val mimeFilter = if (isPdfOnly) arrayOf("application/pdf") else arrayOf("*/*")
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                    uris.forEach { if (it !in pickedUris) pickedUris.add(it) }
                }

                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        if (isPdfOnly) "ZIP & Encrypt PDFs" else "ZIP Archive (Files & Folders)",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.primaryInk,
                    )
                    Text(
                        if (isPdfOnly) "Bundle multiple PDFs into a ZIP archive with optional AES-256 encryption."
                        else "Archive any non-image/non-PDF files or private app folders with optional AES-256 password encryption.",
                        fontSize = 11.sp,
                        color = palette.secondaryInk,
                    )
                    Spacer(Modifier.height(8.dp))
                    ScrollablePillRow {
                        GlassPill(if (isPdfOnly) "+ Add PDFs" else "+ Add Files", accented = true, onClick = { picker.launch(mimeFilter) })
                        if (pickedUris.isNotEmpty()) {
                            GlassPill("Clear (${pickedUris.size})", onClick = { pickedUris.clear() })
                        }
                    }
                    pickedUris.forEachIndexed { idx, uri ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.InsertDriveFile, null, tint = palette.accentSky, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                uriNames[uri] ?: "${if (isPdfOnly) "pdf" else "file"}_${idx + 1}",
                                fontSize = 12.sp,
                                color = palette.primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { pickedUris.removeAt(idx) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Delete, "Remove", tint = palette.secondaryInk, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Compression Level: $level / 9", fontSize = 11.sp, color = palette.secondaryInk)
                    Slider(value = level.toFloat(), onValueChange = { level = it.toInt() }, valueRange = 0f..9f, steps = 8)
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Optional AES-256 password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassPill(
                            text = if (password.isNotBlank()) "Create Encrypted ZIP" else "Create ZIP",
                            accented = true,
                            enabled = !isBusy && pickedUris.isNotEmpty(),
                            onClick = {
                                scope.launch {
                                    onBusyChange(true)
                                    try {
                                        val (bytes, ext) = CrossFeatureEngine.buildZipFromUris(ctx, pickedUris.toList(), password, level)
                                        val mime = if (ext == "zip") "application/zip" else "application/octet-stream"
                                        val prefix = if (isPdfOnly) "Croply_PDFs" else "Croply_Archive"
                                        saveResult("${prefix}_${System.currentTimeMillis()}.$ext", mime, bytes)
                                    } catch (ce: CancellationException) { throw ce }
                                    catch (t: Throwable) { onToast("ZIP failed: ${t.message ?: "error"}") }
                                    finally { onBusyChange(false) }
                                }
                            },
                        )
                        if (!isPdfOnly) {
                            GlassPill(
                                text = "Zip App Folder",
                                enabled = !isBusy,
                                onClick = {
                                    scope.launch {
                                        onBusyChange(true)
                                        try {
                                            val folder = ctx.applicationContext.filesDir
                                            val (bytes, ext) = CrossFeatureEngine.buildZipFromFolder(folder, password, level)
                                            saveResult("Croply_PrivateFolder_${System.currentTimeMillis()}.$ext", if (ext == "zip") "application/zip" else "application/octet-stream", bytes)
                                        } catch (ce: CancellationException) { throw ce }
                                        catch (t: Throwable) { onToast("Folder ZIP failed: ${t.message ?: "error"}") }
                                        finally { onBusyChange(false) }
                                    }
                                },
                            )
                        }
                    }
                }
            }

            "cross_encrypt" -> {
                var selectedUri by remember { mutableStateOf<Uri?>(null) }
                var selectedName by remember { mutableStateOf("") }
                var password by remember { mutableStateOf("") }
                var isEncrypt by remember { mutableStateOf(true) }
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        selectedUri = uri
                        selectedName = "Loading…"
                        scope.launch {
                            selectedName = withContext(Dispatchers.IO) {
                                CrossFeatureEngine.queryUriName(ctx.applicationContext, uri, "file")
                            }
                        }
                    }
                }

                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("AES-256-GCM Encryption", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text("PBKDF2-HMAC-SHA256 (100k rounds) · random salt & IV · 100% offline.", fontSize = 11.sp, color = palette.secondaryInk)
                    Spacer(Modifier.height(8.dp))
                    ScrollablePillRow {
                        GlassChip("Encrypt", isEncrypt, { isEncrypt = true })
                        GlassChip("Decrypt", !isEncrypt, { isEncrypt = false })
                    }
                    Spacer(Modifier.height(6.dp))
                    GlassPill(
                        text = if (selectedName.isBlank()) "Pick File / Archive" else "Selected: $selectedName",
                        onClick = { picker.launch(arrayOf("*/*")) },
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    GlassPill(
                        text = if (isEncrypt) "Encrypt with AES-256" else "Decrypt Archive",
                        accented = true,
                        enabled = !isBusy && selectedUri != null && password.isNotBlank(),
                        onClick = {
                            val uri = selectedUri ?: return@GlassPill
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val raw = withContext(Dispatchers.IO) {
                                        val maxBytes = 100L * 1024L * 1024L
                                        ctx.applicationContext.contentResolver.openInputStream(uri)?.use { input ->
                                            val baos = java.io.ByteArrayOutputStream()
                                            val buf = ByteArray(16 * 1024)
                                            var total = 0L
                                            while (true) {
                                                val n = input.read(buf)
                                                if (n <= 0) break
                                                total += n
                                                if (total > maxBytes) error("File exceeds 100 MB in-memory AES limit")
                                                baos.write(buf, 0, n)
                                            }
                                            baos.toByteArray()
                                        } ?: error("Could not read file")
                                    }
                                    if (isEncrypt) {
                                        val enc = CrossFeatureEngine.encryptBytesAes256(raw, password)
                                        saveResult("$selectedName.enc", "application/octet-stream", enc)
                                    } else {
                                        val dec = CrossFeatureEngine.decryptBytesAes256(raw, password)
                                        val outName = if (selectedName.endsWith(".enc", ignoreCase = true)) selectedName.dropLast(4) else "decrypted_$selectedName"
                                        saveResult(outName, "application/octet-stream", dec)
                                    }
                                } catch (ce: CancellationException) { throw ce }
                                catch (t: Throwable) { onToast("AES error: ${t.message ?: "failed"}") }
                                finally { onBusyChange(false) }
                            }
                        },
                    )
                }
            }

            "cross_storage" -> {
                var activeRootIdx by remember { mutableIntStateOf(0) } // 0=filesDir, 1=cacheDir, 2=externalFiles
                var refreshKey by remember { mutableIntStateOf(0) }
                val roots = remember(ctx) {
                    listOfNotNull(
                        "Files" to ctx.applicationContext.filesDir,
                        "Cache" to ctx.applicationContext.cacheDir,
                        ctx.applicationContext.getExternalFilesDir(null)?.let { "App Ext" to it },
                    )
                }
                val currentRoot = roots.getOrNull(activeRootIdx)?.second ?: ctx.applicationContext.filesDir
                var currentDir by remember(activeRootIdx) { mutableStateOf(currentRoot) }
                var entries by remember(currentDir.absolutePath) { mutableStateOf<List<File>>(emptyList()) }
                LaunchedEffect(currentDir.absolutePath, refreshKey) {
                    entries = withContext(Dispatchers.IO) {
                        currentDir.listFiles()?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() }).orEmpty()
                    }
                }
                val shareInPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        scope.launch {
                            try {
                                val name = withContext(Dispatchers.IO) {
                                    CrossFeatureEngine.queryUriName(ctx.applicationContext, uri, "imported_${System.currentTimeMillis()}")
                                }
                                withContext(Dispatchers.IO) {
                                    val safeName = name.replace("..", "_").replace('/', '_').replace('\\', '_').trim().ifBlank { "imported_${System.currentTimeMillis()}" }
                                    val dest = File(currentDir, safeName)
                                    val dirCanon = currentDir.canonicalPath + File.separator
                                    if (!dest.canonicalPath.startsWith(dirCanon)) error("Invalid destination filename")
                                    ctx.applicationContext.contentResolver.openInputStream(uri)?.use { input ->
                                        dest.outputStream().use { out -> input.copyTo(out) }
                                    }
                                }
                                refreshKey++
                                onToast("Imported $name into ${currentDir.name}")
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (t: Throwable) {
                                onToast("Import failed: ${t.message ?: "error"}")
                            }
                        }
                    }
                }
                val df = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Private Storage Browser", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text(currentDir.absolutePath, fontSize = 10.sp, color = palette.secondaryInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    ScrollablePillRow {
                        roots.forEachIndexed { idx, (label, _) ->
                            GlassChip(label, activeRootIdx == idx, { activeRootIdx = idx })
                        }
                        GlassPill("Share-In File", accented = true, onClick = { shareInPicker.launch(arrayOf("*/*")) })
                        if (currentDir.absolutePath != currentRoot.absolutePath && currentDir.parentFile != null) {
                            GlassPill("↑ Up", onClick = { currentDir.parentFile?.let { currentDir = it } })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (entries.isEmpty()) {
                        Text("Folder is empty. Tap Share-In File to import files privately.", fontSize = 12.sp, color = palette.secondaryInk)
                    } else {
                        entries.forEach { file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { if (file.isDirectory) currentDir = file }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    if (file.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                                    contentDescription = null,
                                    tint = if (file.isDirectory) palette.accentSky else palette.secondaryInk,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = palette.primaryInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val meta = if (file.isDirectory) "${file.list()?.size ?: 0} items" else "${CrossFeatureEngine.formatBytes(file.length())} · ${df.format(Date(file.lastModified()))}"
                                    Text(meta, fontSize = 10.sp, color = palette.secondaryInk)
                                }
                                if (!file.isDirectory) {
                                    IconButton(
                                        onClick = {
                                            val ext = file.extension.lowercase()
                                            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
                                            runCatching { CrossFeatureEngine.shareFileOut(ctx, file, mime) }
                                                .onFailure { onToast("Share failed: ${it.message}") }
                                        },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(Icons.Rounded.Share, "Share Out", tint = palette.accentSky, modifier = Modifier.size(18.dp))
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        if (file.deleteRecursively()) { refreshKey++; onToast("Deleted ${file.name}") }
                                        else onToast("Could not delete ${file.name}")
                                    },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(Icons.Rounded.Delete, "Delete", tint = palette.secondaryInk, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            "cross_word_count" -> {
                var input by remember { mutableStateOf("") }
                var wpm by remember { mutableIntStateOf(200) }
                var stats by remember { mutableStateOf(CrossFeatureEngine.analyzeText("", 200)) }
                LaunchedEffect(input, wpm) {
                    if (input.length > 2000) kotlinx.coroutines.delay(90)
                    stats = withContext(Dispatchers.Default) {
                        CrossFeatureEngine.analyzeText(input, wpm)
                    }
                }
                val txtPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        scope.launch {
                            val text = withContext(Dispatchers.IO) {
                                ctx.applicationContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                            }
                            input = text
                        }
                    }
                }

                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Word & Reading-Time Counter", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                        GlassPill("Import .txt", onClick = { txtPicker.launch(arrayOf("text/*", "application/json")) })
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text("Paste or type text here") },
                        minLines = 6,
                        maxLines = 12,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Reading speed: $wpm WPM", fontSize = 11.sp, color = palette.secondaryInk)
                    Slider(value = wpm.toFloat(), onValueChange = { wpm = it.toInt() }, valueRange = 100f..350f)
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatBadge("Words", "${stats.words}")
                        StatBadge("Chars", "${stats.charsWithSpaces}")
                        StatBadge("No Spaces", "${stats.charsNoSpaces}")
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatBadge("Sentences", "${stats.sentences}")
                        StatBadge("Paragraphs", "${stats.paragraphs}")
                        StatBadge("Read Time", stats.readingTimeLabel)
                    }
                }
            }

            "cross_markdown" -> {
                var mdText by remember { mutableStateOf("# Hello Croply\n\nWrite **Markdown** offline.\n\n- Live preview\n- Export to **PDF**\n- Export to **HTML**\n\n> 100% private & local.") }
                var showPreview by remember { mutableStateOf(false) }
                val mdPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        scope.launch {
                            mdText = withContext(Dispatchers.IO) {
                                ctx.applicationContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                            }
                        }
                    }
                }

                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Markdown Preview & Export", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Spacer(Modifier.height(6.dp))
                    ScrollablePillRow {
                        GlassChip("Edit", !showPreview, { showPreview = false })
                        GlassChip("Preview", showPreview, { showPreview = true })
                        GlassPill("Import .md", onClick = { mdPicker.launch(arrayOf("text/*", "application/octet-stream")) })
                    }
                    Spacer(Modifier.height(8.dp))
                    if (!showPreview) {
                        OutlinedTextField(
                            value = mdText,
                            onValueChange = { mdText = it },
                            label = { Text("Markdown source") },
                            minLines = 8,
                            maxLines = 16,
                            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .padding(14.dp),
                        ) {
                            var renderedPreview by remember { mutableStateOf("") }
                            LaunchedEffect(mdText, showPreview) {
                                if (!showPreview) return@LaunchedEffect
                                renderedPreview = withContext(Dispatchers.Default) {
                                    val html = CrossFeatureEngine.markdownToHtmlDocument(mdText, "Preview")
                                    android.text.Html.fromHtml(html, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim()
                                }
                            }
                            Text(renderedPreview, fontSize = 13.sp, color = Color(0xFF111111), lineHeight = 19.sp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    ScrollablePillRow {
                        GlassPill("Export HTML", accented = true, enabled = !isBusy, onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val html = CrossFeatureEngine.markdownToHtmlDocument(mdText, "Croply Markdown")
                                    saveResult("Croply_Markdown_${System.currentTimeMillis()}.html", "text/html", html.toByteArray(Charsets.UTF_8))
                                } finally { onBusyChange(false) }
                            }
                        })
                        GlassPill("Export PDF", accented = true, enabled = !isBusy, onClick = {
                            scope.launch {
                                onBusyChange(true)
                                try {
                                    val pdf = CrossFeatureEngine.exportMarkdownToPdf(mdText, "Markdown Export")
                                    saveResult("Croply_Markdown_${System.currentTimeMillis()}.pdf", "application/pdf", pdf)
                                } finally { onBusyChange(false) }
                            }
                        })
                    }
                }
            }

            "cross_data_tools" -> {
                var format by remember { mutableStateOf(DataFormatKind.JSON) }
                var input by remember { mutableStateOf("{\"app\":\"Croply\",\"offline\":true,\"toolkits\":5}") }
                var statusMsg by remember { mutableStateOf("") }
                var statusValid by remember { mutableStateOf(true) }
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("JSON / XML / YAML / CSV", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
                    Text("Format, minify & validate locally offline.", fontSize = 11.sp, color = palette.secondaryInk)
                    Spacer(Modifier.height(6.dp))
                    ScrollablePillRow {
                        DataFormatKind.entries.forEach { fk ->
                            GlassChip(fk.label, format == fk, { format = fk; statusMsg = "" })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text("${format.label} content") },
                        minLines = 7,
                        maxLines = 15,
                        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (statusMsg.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            statusMsg,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (statusValid) Color(0xFF22C55E) else Color(0xFFEF4444),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    ScrollablePillRow {
                        GlassPill("Format", accented = true, onClick = {
                            scope.launch {
                                val r = withContext(Dispatchers.Default) { CrossFeatureEngine.processData(input, format, "format") }
                                input = r.output; statusMsg = r.message; statusValid = r.valid
                            }
                        })
                        GlassPill("Minify", onClick = {
                            scope.launch {
                                val r = withContext(Dispatchers.Default) { CrossFeatureEngine.processData(input, format, "minify") }
                                input = r.output; statusMsg = r.message; statusValid = r.valid
                            }
                        })
                        GlassPill("Validate", onClick = {
                            scope.launch {
                                val r = withContext(Dispatchers.Default) { CrossFeatureEngine.processData(input, format, "validate") }
                                statusMsg = r.message; statusValid = r.valid
                            }
                        })
                        GlassPill("Copy", onClick = {
                            cm?.setPrimaryClip(ClipData.newPlainText(format.label, input))
                            onToast("Copied ${format.label}")
                        })
                        GlassPill("Save .${format.ext}", onClick = {
                            scope.launch {
                                saveResult("Croply_${format.ext}_${System.currentTimeMillis()}.${format.ext}", "text/plain", input.toByteArray(Charsets.UTF_8))
                            }
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBadge(label: String, value: String) {
    val palette = LocalGlassPalette.current
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.cardTint.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.accentSky)
        Text(label, fontSize = 10.sp, color = palette.secondaryInk)
    }
}
