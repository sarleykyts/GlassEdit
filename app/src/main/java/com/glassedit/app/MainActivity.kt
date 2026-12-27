package com.glassedit.app

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.glassedit.app.ui.GlassEditAppRoot
import com.glassedit.app.ui.theme.GlassEditTheme
import com.glassedit.domain.model.GlassThemeMode

private const val PREFS_NAME = "croply_prefs"
private const val KEY_THEME_MODE = "theme_mode"

/**
 * Cold-start optimized Activity:
 * - Loads the user's saved theme from SharedPreferences immediately so it NEVER reverts on restart.
 * - Syncs the native Activity window background to the active theme to prevent flashes.
 * - Glass Backdrop blur activates after the first layout pass inside LaunchedEffect.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedName = prefs.getString(KEY_THEME_MODE, GlassThemeMode.GLACIER.name)
        val initialTheme = GlassThemeMode.entries.firstOrNull { it.name == savedName } ?: GlassThemeMode.GLACIER
        window.setBackgroundDrawable(ColorDrawable(windowBgFor(initialTheme)))

        setContent {
            var themeMode by remember { mutableStateOf(initialTheme) }
            var backdropReady by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                backdropReady = true
            }

            LaunchedEffect(themeMode) {
                window.setBackgroundDrawable(ColorDrawable(windowBgFor(themeMode)))
            }

            GlassEditTheme(themeMode = themeMode, backdropEnabled = backdropReady) {
                GlassEditAppRoot(
                    themeMode = themeMode,
                    onThemeChange = { next ->
                        themeMode = next
                        prefs.edit().putString(KEY_THEME_MODE, next.name).apply()
                    },
                )
            }
        }
    }

    private fun windowBgFor(mode: GlassThemeMode): Int = when (mode) {
        GlassThemeMode.AMOLED -> AndroidColor.BLACK
        GlassThemeMode.GLACIER -> AndroidColor.rgb(0xEE, 0xF2, 0xF6)
        GlassThemeMode.VINTAGE -> AndroidColor.rgb(0xF3, 0xEC, 0xE0)
    }
}
