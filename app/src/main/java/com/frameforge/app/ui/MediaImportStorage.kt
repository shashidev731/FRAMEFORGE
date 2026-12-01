package com.frameforge.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID

internal data class ImportedMediaRecord(
    val uri: String,
    val displayName: String,
    val mimeType: String,
    val copiedLocally: Boolean
)

/**
 * Prefer a persisted document-provider read grant. If the provider refuses a
 * persistable grant, copy the selected file into app-private storage so the
 * library reference remains readable after the picker activity ends.
 */
internal fun persistOrCopyImportedMedia(
    context: Context,
    sourceUri: Uri,
    displayName: String
): Pair<Uri, Boolean> {
    if (sourceUri.scheme != "content") return sourceUri to false

    try {
        context.contentResolver.takePersistableUriPermission(
            sourceUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        return sourceUri to false
    } catch (_: Exception) {
        // Some document providers return readable but non-persistable URIs.
    }

    val directory = File(context.filesDir, "imported_media")
    if (!directory.exists() && !directory.mkdirs()) {
        throw IOException("Could not create the private media import directory.")
    }
    val destination = File(
        directory,
        UUID.randomUUID().toString() + "_" + sanitizeImportedMediaName(displayName)
    )
    val input = context.contentResolver.openInputStream(sourceUri)
        ?: throw IOException("The selected media could not be opened for copying.")
    copyImportedMedia(input, destination)
    return Uri.fromFile(destination) to true
}

internal fun sanitizeImportedMediaName(displayName: String): String {
    val leafName = displayName.trim()
        .substringAfterLast('/')
        .substringAfterLast(92.toChar())
    val safeName = leafName
        .replace(Regex("[^A-Za-z0-9._-]"), "_")
        .trim('.', '_')
        .take(100)
    return safeName.ifBlank { "imported-media" }
}

/**
 * Copies into a sibling temporary file and publishes it with a same-directory rename.
 * A failed or interrupted copy is never exposed as a completed library item.
 */
internal fun copyImportedMedia(input: InputStream, destination: File): Long {
    val directory = destination.absoluteFile.parentFile
        ?: throw IOException("The media destination has no parent directory.")
    if (!directory.isDirectory && !directory.mkdirs()) {
        throw IOException("Could not create the media destination directory.")
    }
    if (destination.exists()) {
        throw IOException("The media destination already exists.")
    }

    val temporary = File(directory, ".${destination.name}.${UUID.randomUUID()}.partial")
    try {
        val copiedBytes = input.use { source ->
            FileOutputStream(temporary).use { target ->
                val count = source.copyTo(target)
                target.fd.sync()
                count
            }
        }
        if (copiedBytes <= 0L) throw IOException("The selected media file is empty.")
        if (destination.exists() || !temporary.renameTo(destination)) {
            throw IOException("The completed media copy could not be published.")
        }
        return copiedBytes
    } catch (failure: Exception) {
        temporary.delete()
        throw failure
    }
}

/**
 * Removes only old, unpublished copy files. The age guard prevents cleanup from
 * racing an active import; canonical-path equality avoids following symlinks.
 */
internal fun cleanupStaleImportedMediaPartials(
    filesDir: File,
    nowMs: Long = System.currentTimeMillis(),
    maxAgeMs: Long = 24L * 60L * 60L * 1_000L
): Int {
    require(maxAgeMs >= 0L) { "The partial-file age threshold cannot be negative." }
    val directory = runCatching { File(filesDir, "imported_media").canonicalFile }.getOrNull()
        ?: return 0
    if (!directory.isDirectory) return 0
    val cutoff = nowMs - maxAgeMs
    return directory.listFiles().orEmpty().count { candidate ->
        val canonical = runCatching { candidate.canonicalFile }.getOrNull()
        candidate.name.endsWith(".partial") &&
            candidate.isFile &&
            canonical == candidate.absoluteFile &&
            canonical.parentFile == directory &&
            candidate.lastModified() <= cutoff &&
            candidate.delete()
    }
}


/**
 * Removes completed app-managed imports left behind if the process died after the file copy
 * was published but before the library row or its first timeline/photo-history reference was saved.
 *
 * Only UUID-prefixed files directly inside imported_media are eligible. A 24-hour grace period
 * protects active imports, and every persisted local URI is checked before deletion.
 */
internal fun cleanupOrphanedImportedMedia(
    filesDir: File,
    referencedMediaUris: Set<String>,
    nowMs: Long = System.currentTimeMillis(),
    maxAgeMs: Long = 24L * 60L * 60L * 1_000L
): Int {
    require(maxAgeMs >= 0L) { "The orphaned-import age threshold cannot be negative." }
    val directory = runCatching { File(filesDir, "imported_media").canonicalFile }.getOrNull()
        ?: return 0
    if (!directory.isDirectory) return 0

    val referencedPaths = referencedMediaUris.mapNotNull { value ->
        runCatching {
            val uri = java.net.URI(value)
            if (uri.scheme.equals("file", ignoreCase = true)) {
                uri.path?.let { File(it).canonicalPath }
            } else {
                null
            }
        }.getOrNull()
    }.toSet()
    val cutoff = if (maxAgeMs > nowMs) Long.MIN_VALUE else nowMs - maxAgeMs

    return directory.listFiles().orEmpty().count { candidate ->
        val canonical = runCatching { candidate.canonicalFile }.getOrNull()
        val managedName = runCatching {
            UUID.fromString(candidate.name.substringBefore('_'))
            true
        }.getOrDefault(false)
        candidate.isFile &&
            !candidate.name.endsWith(".partial") &&
            managedName &&
            canonical == candidate.absoluteFile &&
            canonical.parentFile == directory &&
            canonical.path !in referencedPaths &&
            candidate.lastModified() <= cutoff &&
            candidate.delete()
    }
}
