package com.glassedit.domain.usecase

enum class RenamePatternMode {
    PREFIX_SEQUENCE,
    ORIGINAL_SUFFIX,
    DATE_SEQUENCE,
    REGEX_REPLACE,
}

enum class CaseMode {
    UNCHANGED,
    LOWERCASE,
    UPPERCASE,
    TITLE_CASE,
}

enum class ConflictPolicy {
    AUTO_RENAME,
    SKIP,
    OVERWRITE,
}

data class BatchRenameConfig(
    val mode: RenamePatternMode = RenamePatternMode.PREFIX_SEQUENCE,
    val prefix: String = "Croply",
    val suffix: String = "_edited",
    val dateStamp: String = "20261225",
    val regexPattern: String = "",
    val regexReplacement: String = "",
    val caseMode: CaseMode = CaseMode.UNCHANGED,
    val startIndex: Int = 1,
    val padWidth: Int = 3,
    val conflictPolicy: ConflictPolicy = ConflictPolicy.AUTO_RENAME,
)

data class RenamePlanEntry(
    val originalName: String,
    val proposedName: String,
    val resolvedName: String,
    val hasConflict: Boolean,
    val skipped: Boolean,
)

/**
 * Pure Kotlin batch rename planner (cross-platform).
 */
object BatchRenamePlanner {

    fun plan(
        originalNames: List<String>,
        existingNames: Set<String>,
        config: BatchRenameConfig,
    ): List<RenamePlanEntry> {
        val taken = existingNames.toMutableSet()
        val results = mutableListOf<RenamePlanEntry>()
        val compiledRegex = if (config.mode == RenamePatternMode.REGEX_REPLACE && config.regexPattern.isNotEmpty()) {
            if (config.regexPattern.length in 1..128) runCatching { Regex(config.regexPattern) }.getOrNull() else null
        } else null

        originalNames.forEachIndexed { idx, original ->
            val dotIdx = original.lastIndexOf('.')
            val baseName = if (dotIdx > 0) original.substring(0, dotIdx) else original
            val extension = if (dotIdx > 0) original.substring(dotIdx) else ""
            val seq = (config.startIndex + idx).toString().padStart(config.padWidth, '0')

            val rawBase = when (config.mode) {
                RenamePatternMode.PREFIX_SEQUENCE -> "${config.prefix}_$seq"
                RenamePatternMode.ORIGINAL_SUFFIX -> "${baseName}${config.suffix}"
                RenamePatternMode.DATE_SEQUENCE -> "${config.dateStamp}_$seq"
                RenamePatternMode.REGEX_REPLACE ->
                    if (compiledRegex != null) baseName.replace(compiledRegex, config.regexReplacement) else baseName
            }

            val casedBase = applyCase(rawBase, config.caseMode)
            val proposed = "$casedBase$extension"
            val conflict = taken.contains(proposed) && proposed != original

            if (!conflict) {
                taken.add(proposed)
                results.add(RenamePlanEntry(original, proposed, proposed, hasConflict = false, skipped = false))
            } else {
                when (config.conflictPolicy) {
                    ConflictPolicy.SKIP -> {
                        results.add(RenamePlanEntry(original, proposed, original, hasConflict = true, skipped = true))
                    }
                    ConflictPolicy.OVERWRITE -> {
                        taken.add(proposed)
                        results.add(RenamePlanEntry(original, proposed, proposed, hasConflict = true, skipped = false))
                    }
                    ConflictPolicy.AUTO_RENAME -> {
                        var counter = 1
                        var candidate = "${casedBase}_$counter$extension"
                        while (taken.contains(candidate)) {
                            counter++
                            candidate = "${casedBase}_$counter$extension"
                        }
                        taken.add(candidate)
                        results.add(RenamePlanEntry(original, proposed, candidate, hasConflict = true, skipped = false))
                    }
                }
            }
        }
        return results
    }

    private fun applyCase(text: String, mode: CaseMode): String = when (mode) {
        CaseMode.UNCHANGED -> text
        CaseMode.LOWERCASE -> text.lowercase()
        CaseMode.UPPERCASE -> text.uppercase()
        CaseMode.TITLE_CASE -> text.split(' ', '_', '-').joinToString("_") { token ->
            token.lowercase().replaceFirstChar { it.uppercase() }
        }
    }
}
