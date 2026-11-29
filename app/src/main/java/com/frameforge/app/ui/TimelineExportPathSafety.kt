package com.frameforge.app.ui

import java.io.File

/**
 * Returns an export request only when it is a direct .ffjob child of the app-private
 * export-jobs directory. Canonical paths reject traversal and symlink escapes.
 */
internal fun validatedExportRequestFile(filesDir: File, requestPath: String): File? =
    validatedDirectChild(File(filesDir, "export-jobs"), requestPath, "ffjob")

/**
 * Returns an output only when it is a direct .mp4 child of the app-owned FRAMEFORGE
 * export directory. The worker deletes an existing partial output, so this is a
 * security boundary rather than a cosmetic filename check.
 */
internal fun validatedExportOutputFile(exportDirectory: File, outputPath: String): File? =
    validatedDirectChild(exportDirectory, outputPath, "mp4")

private fun validatedDirectChild(directory: File, path: String, extension: String): File? {
    if (path.isBlank()) return null
    val candidateInput = File(path)
    if (!candidateInput.isAbsolute) return null
    return runCatching {
        val canonicalDirectory = directory.canonicalFile
        val canonicalCandidate = candidateInput.canonicalFile
        canonicalCandidate.takeIf {
            it.parentFile == canonicalDirectory &&
                it.extension.equals(extension, ignoreCase = true) &&
                it.name != "." &&
                it.name != ".."
        }
    }.getOrNull()
}
