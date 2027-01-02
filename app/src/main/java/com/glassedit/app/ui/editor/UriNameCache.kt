package com.glassedit.app.ui.editor

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.glassedit.app.processing.utility.CrossFeatureEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resolves SAF URI display names strictly off the Main thread (Dispatchers.IO)
 * and caches them in a Compose SnapshotStateMap so Lazy/scroll recompositions
 * perform zero binder IPC and never drop frames.
 */
@Composable
fun rememberUriDisplayNames(uris: List<Uri>, fallbackPrefix: String = "file"): Map<Uri, String> {
    val appCtx = LocalContext.current.applicationContext
    val cache = remember { mutableStateMapOf<Uri, String>() }
    val snapshotKeys = uris.toList()
    LaunchedEffect(snapshotKeys) {
        snapshotKeys.forEachIndexed { idx, uri ->
            if (!cache.containsKey(uri)) {
                val resolved = withContext(Dispatchers.IO) {
                    CrossFeatureEngine.queryUriName(appCtx, uri, "${fallbackPrefix}_${idx + 1}")
                }
                cache[uri] = resolved
            }
        }
    }
    return cache
}
