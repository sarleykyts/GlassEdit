package com.glassedit.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.glassedit.domain.model.GlassThemeMode
import com.glassedit.domain.model.ToolCatalog

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "GlassEdit",
    ) {
        DesktopApp()
    }
}

@Composable
fun DesktopApp() {
    var theme by remember { mutableStateOf(GlassThemeMode.GLACIER) }
    val outputProvider = remember { DesktopOutputPathProvider() }
    val bgColor = when (theme) {
        GlassThemeMode.AMOLED -> Color(0xFF000000)
        GlassThemeMode.GLACIER -> Color(0xFFEEF2F6)
        GlassThemeMode.VINTAGE -> Color(0xFFF3ECE0)
    }
    val ink = if (theme == GlassThemeMode.AMOLED) Color(0xFFF4F7FA) else Color(0xFF1A2028)
    val cardBg = if (theme == GlassThemeMode.AMOLED) Color(0x22FFFFFF) else Color(0xCCFFFFFF)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .padding(20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("GlassEdit Desktop", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = ink)
                Text("Output: ${outputProvider.displayPath}", fontSize = 12.sp, color = ink.copy(alpha = 0.7f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassThemeMode.entries.forEach { mode ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (mode == theme) Color(0xFF0B84D8) else cardBg,
                        modifier = Modifier.clickable { theme = mode },
                    ) {
                        Text(
                            text = mode.displayName,
                            color = if (mode == theme) Color.White else ink,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 160.dp),
            contentPadding = PaddingValues(4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items = ToolCatalog.all, key = { it.id }) { tool ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cardBg,
                ) {
                    Box(modifier = Modifier.padding(16.dp)) {
                        Column {
                            Text(tool.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ink)
                            Spacer(Modifier.height(4.dp))
                            Text(tool.description, fontSize = 11.sp, color = ink.copy(alpha = 0.72f))
                        }
                    }
                }
            }
        }
    }
}
