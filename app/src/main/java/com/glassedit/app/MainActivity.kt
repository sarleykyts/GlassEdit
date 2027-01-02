package com.glassedit.app

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.glassedit.app.ui.GlassEditAppRoot
import com.glassedit.app.ui.theme.GlassEditTheme
import com.glassedit.domain.model.GlassThemeMode

private const val PREFS_NAME = "croply_prefs"
private const val KEY_THEME_MODE = "theme_mode"
private const val EXTRA_SHORTCUT_TOOL = "croply_shortcut_tool"

/**
 * Cold-start optimized Activity:
 * - Draws a branded theme-matched window background immediately (never a black delay screen).
 * - Restores the user's saved theme from SharedPreferences using applicationContext.
 * - Handles offline Home Screen App Shortcuts and Share-to-Croply (ACTION_SEND / ACTION_SEND_MULTIPLE).
 * - Performs zero synchronous I/O and decodes no bitmaps on the main thread.
 */
class MainActivity : ComponentActivity() {

    private var pendingToolId = mutableStateOf<String?>(null)
    private var pendingSharedUris = mutableStateOf<List<Uri>>(emptyList())
    private var pendingPdfUri = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashView -> splashView.remove() }
        }
        enableEdgeToEdge()
        if (savedInstanceState == null) consumeIntent(intent)

        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedName = prefs.getString(KEY_THEME_MODE, GlassThemeMode.GLACIER.name)
        val initialTheme = GlassThemeMode.entries.firstOrNull { it.name == savedName } ?: GlassThemeMode.GLACIER
        val initialBg = windowBgFor(initialTheme)
        window.setBackgroundDrawable(ColorDrawable(initialBg))

        setContent {
            var themeMode by remember { mutableStateOf(initialTheme) }
            var backdropReady by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                withFrameNanos { }
                backdropReady = true
            }

            LaunchedEffect(themeMode) {
                if (themeMode != initialTheme) {
                    window.setBackgroundDrawable(ColorDrawable(windowBgFor(themeMode)))
                }
            }

            GlassEditTheme(themeMode = themeMode, backdropEnabled = backdropReady) {
                GlassEditAppRoot(
                    themeMode = themeMode,
                    onThemeChange = { next ->
                        themeMode = next
                        window.setBackgroundDrawable(ColorDrawable(windowBgFor(next)))
                        prefs.edit().putString(KEY_THEME_MODE, next.name).apply()
                    },
                    initialToolId = pendingToolId.value,
                    sharedImageUris = pendingSharedUris.value,
                    sharedPdfUri = pendingPdfUri.value,
                    onConsumeLaunchIntent = {
                        pendingToolId.value = null
                        pendingSharedUris.value = emptyList()
                        pendingPdfUri.value = null
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        if (intent == null) return
        val shortcut = intent.getStringExtra(EXTRA_SHORTCUT_TOOL)
        if (!shortcut.isNullOrBlank()) {
            pendingToolId.value = shortcut
        }
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val uri = intent.data
                val type = intent.type
                val isPdf = type == "application/pdf" ||
                    (uri != null && uri.toString().lowercase().endsWith(".pdf")) ||
                    (uri != null && uri.scheme == ContentResolver.SCHEME_CONTENT && runCatching { contentResolver.getType(uri) }.getOrNull() == "application/pdf")
                if (uri != null && uri.scheme == ContentResolver.SCHEME_CONTENT && isPdf) {
                    pendingPdfUri.value = uri
                    pendingToolId.value = "pdf_viewer"
                }
            }
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                }
                if (uri != null && uri.scheme == ContentResolver.SCHEME_CONTENT) {
                    val mime = intent.type ?: runCatching { contentResolver.getType(uri) }.getOrNull()
                    if (mime == "application/pdf" || uri.toString().lowercase().endsWith(".pdf")) {
                        pendingPdfUri.value = uri
                        pendingToolId.value = "pdf_viewer"
                    } else {
                        pendingSharedUris.value = listOf(uri)
                    }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                }
                val safeUris = uris?.filter { it.scheme == ContentResolver.SCHEME_CONTENT }.orEmpty()
                if (safeUris.isNotEmpty()) {
                    pendingSharedUris.value = safeUris
                }
            }
        }
    }

    private fun windowBgFor(mode: GlassThemeMode): Int = when (mode) {
        GlassThemeMode.AMOLED -> AndroidColor.BLACK
        GlassThemeMode.GLACIER -> AndroidColor.rgb(0xEE, 0xF2, 0xF6)
        GlassThemeMode.VINTAGE -> AndroidColor.rgb(0xF3, 0xEC, 0xE0)
    }
}
