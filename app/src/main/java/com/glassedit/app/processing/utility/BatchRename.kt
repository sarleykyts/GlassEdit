package com.glassedit.app.processing.utility

import android.net.Uri
import com.glassedit.app.data.repository.AndroidOutputPathProvider
import com.glassedit.domain.usecase.BatchRenameConfig
import com.glassedit.domain.usecase.BatchRenamePlanner
import com.glassedit.domain.usecase.RenamePlanEntry

/**
 * Zero-copy MediaStore batch rename using ContentResolver.update on DISPLAY_NAME.
 */
object BatchRename {

    fun previewPlan(
        originalNames: List<String>,
        existingNames: Set<String>,
        config: BatchRenameConfig,
    ): List<RenamePlanEntry> = BatchRenamePlanner.plan(originalNames, existingNames, config)

    suspend fun execute(
        outputProvider: AndroidOutputPathProvider,
        items: List<Pair<Uri, String>>,
        config: BatchRenameConfig,
    ): List<Pair<RenamePlanEntry, Boolean>> {
        val existing = outputProvider.listExistingNames()
        val plan = BatchRenamePlanner.plan(
            originalNames = items.map { it.second },
            existingNames = existing,
            config = config,
        )
        return plan.mapIndexed { idx, entry ->
            val ok = if (entry.skipped) {
                true
            } else {
                outputProvider.renameInPlace(items[idx].first, entry.resolvedName)
            }
            entry to ok
        }
    }
}
