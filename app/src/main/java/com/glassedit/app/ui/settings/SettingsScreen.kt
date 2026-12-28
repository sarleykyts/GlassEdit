package com.glassedit.app.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glassedit.app.data.repository.AndroidOutputPathProvider
import com.glassedit.app.ui.glass.GlassBar
import com.glassedit.app.ui.glass.GlassCard
import com.glassedit.app.ui.glass.GlassChip
import com.glassedit.app.ui.glass.GlassCircle
import com.glassedit.app.ui.glass.GlassPill
import com.glassedit.app.ui.theme.LocalGlassPalette
import com.glassedit.domain.model.GlassThemeMode

@Composable
fun SettingsScreen(
    currentTheme: GlassThemeMode,
    outputProvider: AndroidOutputPathProvider,
    onSelectTheme: (GlassThemeMode) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalGlassPalette.current
    var savePathLabel by remember { mutableStateOf(outputProvider.displayPath) }
    var hasCustomFolder by remember { mutableStateOf(outputProvider.customTreeUriString != null) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.applicationContext.contentResolver.takePersistableUriPermission(uri, flags)
            }
            outputProvider.setCustomFolderUri(uri)
            savePathLabel = outputProvider.displayPath
            hasCustomFolder = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding(),
    ) {
        GlassBar {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassCircle(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = palette.primaryInk)
                }
                Text("Settings", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = palette.primaryInk)
            }
            Spacer(Modifier.height(1.dp))
        }

        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Theme", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Instant switch without Activity recreation.",
                    fontSize = 12.sp,
                    color = palette.secondaryInk,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassThemeMode.entries.forEach { mode ->
                        GlassChip(
                            label = mode.displayName,
                            selected = mode == currentTheme,
                            onClick = { onSelectTheme(mode) },
                        )
                    }
                }
            }

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Save Folder", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = savePathLabel,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.accentSky,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassPill(
                        text = "Choose Folder",
                        onClick = { folderPicker.launch(null) },
                        accented = true,
                    )
                    if (hasCustomFolder) {
                        GlassPill(
                            text = "Reset Default",
                            onClick = {
                                outputProvider.setCustomFolderUri(null)
                                savePathLabel = outputProvider.displayPath
                                hasCustomFolder = false
                            },
                        )
                    }
                }
            }

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Privacy & Performance", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryInk)
                Spacer(Modifier.height(8.dp))
                Text("EXIF Metadata: Stripped by default; GPS never written.", fontSize = 12.sp, color = palette.secondaryInk)
                Spacer(Modifier.height(4.dp))
                Text("Network: Offline only (INTERNET permission removed).", fontSize = 12.sp, color = palette.secondaryInk)
                Spacer(Modifier.height(4.dp))
                Text("Decode Guard: Semaphore(2) max simultaneous full-size Bitmaps.", fontSize = 12.sp, color = palette.secondaryInk)
            }
        }
    }
}
