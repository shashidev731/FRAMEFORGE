package com.frameforge.app.ui

import com.frameforge.app.data.TimelineClipEntity
import com.frameforge.app.data.TimelineSnapshotCodec
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID

internal data class TimelineExportRequest(
    val projectId: String,
    val clips: List<TimelineClipEntity>,
    val configuration: ExportConfiguration,
    val outputPath: String
)

internal object TimelineExportRequestCodec {
    private const val VERSION = "FFEXPORT1"

    fun encode(request: TimelineExportRequest): String {
        require(request.projectId.isNotBlank()) { "Export project ID is required." }
        require(request.clips.isNotEmpty()) { "At least one clip is required for export." }
        require(request.clips.all { it.projectId == request.projectId }) {
            "All export clips must belong to the same project."
        }
        require(request.outputPath.isNotBlank()) { "Export output path is required." }
        require(java.io.File(request.outputPath).isAbsolute) { "Export output path must be absolute." }

        val snapshot = TimelineSnapshotCodec.encode(request.clips, request.clips)
        return listOf(
            VERSION,
            encodeText(request.projectId),
            encodeText(snapshot),
            encodeText(request.configuration.resolution),
            request.configuration.frameRate.toString(),
            encodeText(request.configuration.codec),
            encodeText(request.configuration.quality),
            encodeText(request.outputPath)
        ).joinToString("|")
    }

    fun decode(payload: String): TimelineExportRequest {
        val fields = payload.split("|")
        require(fields.size == 8 && fields[0] == VERSION) { "Unsupported export request format." }
        val clips = TimelineSnapshotCodec.decode(decodeText(fields[2])).after
        val request = TimelineExportRequest(
            projectId = decodeText(fields[1]),
            clips = clips,
            configuration = ExportConfiguration(
                resolution = decodeText(fields[3]),
                frameRate = fields[4].toInt(),
                codec = decodeText(fields[5]),
                quality = decodeText(fields[6])
            ),
            outputPath = decodeText(fields[7])
        )
        require(request.projectId.isNotBlank() && request.clips.isNotEmpty()) {
            "Export request is missing its project or clips."
        }
        require(request.clips.all { it.projectId == request.projectId }) {
            "Export request contains clips from another project."
        }
        require(request.outputPath.isNotBlank() && java.io.File(request.outputPath).isAbsolute) {
            "Export request output path is invalid."
        }
        return request
    }

    private fun encodeText(value: String): String =
        Base64.getEncoder().encodeToString(value.toByteArray(StandardCharsets.UTF_8))

    private fun decodeText(value: String): String =
        String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8)
}


/**
 * Persists the private request file associated with the currently displayed WorkManager export.
 *
 * WorkInfo intentionally exposes progress and output data, not the original input Data. Keeping
 * the request path in an app-private marker lets cancellation clean up the immutable retry
 * snapshot without depending on an unavailable WorkInfo.inputData property.
 */
internal object TimelineExportJobMarker {
    private const val DIRECTORY = "export-jobs"
    private const val ACTIVE_MARKER_FILE = "active-export-marker.txt"
    private const val LEGACY_WORK_ID_FILE = "active-work-id.txt"
    private const val LEGACY_REQUEST_PATH_FILE = "active-request-path.txt"
    private const val MARKER_VERSION = "FFJOB1"

    private data class ActiveMarker(val workId: String, val requestPath: String)

    fun persist(filesDir: File, workId: UUID, requestFile: File) {
        val jobsDirectory = File(filesDir, DIRECTORY).canonicalFile
        if (!jobsDirectory.exists() && !jobsDirectory.mkdirs()) {
            throw IOException("The export job directory could not be created.")
        }
        val canonicalRequest = validatedRequestFile(requestFile.canonicalPath, jobsDirectory)
            ?: throw IOException("Export requests must stay inside the private export-jobs directory.")
        require(requestFile.extension == "ffjob" && canonicalRequest.isFile) {
            "A complete export request file is required."
        }

        val previous = readActiveMarker(jobsDirectory)
        val next = ActiveMarker(workId.toString(), canonicalRequest.path)

        // One atomic record keeps the WorkManager ID and its retry request path in sync.
        // A process death can leave either the old complete marker or the new complete marker,
        // never a mixed pair assembled from two independently replaced files.
        writeAtomically(File(jobsDirectory, ACTIVE_MARKER_FILE), encodeMarker(next))

        // Publish the new owner before cleaning the previous request. If cleanup is interrupted,
        // the current export remains recoverable and only an orphaned old request can remain.
        if (previous != null && previous.requestPath != next.requestPath) {
            deleteRequestIfOwned(previous.requestPath, jobsDirectory)
        }
        File(jobsDirectory, LEGACY_WORK_ID_FILE).delete()
        File(jobsDirectory, LEGACY_REQUEST_PATH_FILE).delete()
    }

    /**
     * Deletes the request snapshot only when the cancelled work item still owns the active marker.
     * A stale cancellation callback must never remove a newer export's retry input.
     */
    fun cleanupCancelled(filesDir: File, expectedWorkId: String): Boolean {
        val jobsDirectory = File(filesDir, DIRECTORY).canonicalFile
        val marker = readActiveMarker(jobsDirectory) ?: return false
        if (marker.workId != expectedWorkId) return false

        val requestFile = validatedRequestFile(marker.requestPath, jobsDirectory) ?: return false
        if (requestFile.exists() && !requestFile.delete()) return false

        val activeMarkerFile = File(jobsDirectory, ACTIVE_MARKER_FILE)
        val activeMarkerRemoved = !activeMarkerFile.exists() || activeMarkerFile.delete()
        val legacyWorkIdFile = File(jobsDirectory, LEGACY_WORK_ID_FILE)
        val legacyRequestPathFile = File(jobsDirectory, LEGACY_REQUEST_PATH_FILE)
        val legacyWorkIdRemoved = !legacyWorkIdFile.exists() || legacyWorkIdFile.delete()
        val legacyRequestPathRemoved = !legacyRequestPathFile.exists() || legacyRequestPathFile.delete()
        return activeMarkerRemoved && legacyWorkIdRemoved && legacyRequestPathRemoved
    }

    /**
     * Removes old request snapshots and abandoned marker-write temporaries without touching
     * the request owned by the current WorkManager export. A corrupt marker makes cleanup fail
     * closed so an active request is never guessed from directory contents.
     */
    fun cleanupStaleRequests(
        filesDir: File,
        nowMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = 7L * 24L * 60L * 60L * 1_000L
    ): Int {
        require(maxAgeMs >= 0L) { "The stale export request age threshold cannot be negative." }
        val jobsDirectory = runCatching { File(filesDir, DIRECTORY).canonicalFile }.getOrNull()
            ?: return 0
        if (!jobsDirectory.isDirectory) return 0

        val activeMarkerFile = File(jobsDirectory, ACTIVE_MARKER_FILE)
        val legacyWorkIdFile = File(jobsDirectory, LEGACY_WORK_ID_FILE)
        val legacyRequestPathFile = File(jobsDirectory, LEGACY_REQUEST_PATH_FILE)
        val markerFilesExist = activeMarkerFile.exists() || legacyWorkIdFile.exists() || legacyRequestPathFile.exists()
        val activeMarker = readActiveMarker(jobsDirectory)
        if (activeMarker == null && markerFilesExist) return 0

        val activeRequest = activeMarker?.let { validatedRequestFile(it.requestPath, jobsDirectory) ?: return 0 }
        val activePath = activeRequest?.path
        val cutoff = if (maxAgeMs > nowMs) Long.MIN_VALUE else nowMs - maxAgeMs

        return jobsDirectory.listFiles().orEmpty().count { candidate ->
            val canonical = runCatching { candidate.canonicalFile }.getOrNull()
            val staleRequest = candidate.extension == "ffjob"
            val staleMarkerTemporary = candidate.name.endsWith(".tmp") && listOf(
                ACTIVE_MARKER_FILE,
                LEGACY_WORK_ID_FILE,
                LEGACY_REQUEST_PATH_FILE
            ).any { candidate.name.startsWith("$it.") }
            candidate.isFile &&
                (staleRequest || staleMarkerTemporary) &&
                canonical == candidate.absoluteFile &&
                canonical.parentFile == jobsDirectory &&
                canonical.path != activePath &&
                candidate.lastModified() <= cutoff &&
                candidate.delete()
        }
    }

    private fun readActiveMarker(jobsDirectory: File): ActiveMarker? {
        val activeMarkerFile = File(jobsDirectory, ACTIVE_MARKER_FILE)
        val current = runCatching {
            if (activeMarkerFile.isFile) decodeMarker(activeMarkerFile.readText(Charsets.UTF_8)) else null
        }.getOrNull()
        if (current != null) return current

        // Read the previous two-file format so an app update during an export can still cancel it.
        val legacyWorkId = runCatching {
            File(jobsDirectory, LEGACY_WORK_ID_FILE).readText(Charsets.UTF_8).trim()
        }.getOrNull().orEmpty()
        val legacyRequestPath = runCatching {
            File(jobsDirectory, LEGACY_REQUEST_PATH_FILE).readText(Charsets.UTF_8).trim()
        }.getOrNull().orEmpty()
        if (legacyWorkId.isBlank() || legacyRequestPath.isBlank()) return null
        val normalizedWorkId = runCatching { UUID.fromString(legacyWorkId).toString() }.getOrNull() ?: return null
        return ActiveMarker(normalizedWorkId, legacyRequestPath)
    }

    private fun encodeMarker(marker: ActiveMarker): String = listOf(
        MARKER_VERSION,
        marker.workId,
        Base64.getEncoder().encodeToString(marker.requestPath.toByteArray(StandardCharsets.UTF_8))
    ).joinToString("|")

    private fun decodeMarker(payload: String): ActiveMarker {
        val fields = payload.split("|")
        require(fields.size == 3 && fields[0] == MARKER_VERSION) { "Unsupported export marker format." }
        val workId = UUID.fromString(fields[1]).toString()
        val requestPath = String(Base64.getDecoder().decode(fields[2]), StandardCharsets.UTF_8)
        require(requestPath.isNotBlank()) { "The export marker has no request path." }
        return ActiveMarker(workId, requestPath)
    }

    private fun validatedRequestFile(path: String, jobsDirectory: File): File? = runCatching {
        File(path).canonicalFile.takeIf { candidate ->
            candidate.parentFile == jobsDirectory && candidate.extension == "ffjob"
        }
    }.getOrNull()

    private fun deleteRequestIfOwned(path: String, jobsDirectory: File): Boolean {
        val requestFile = validatedRequestFile(path, jobsDirectory) ?: return false
        return !requestFile.exists() || requestFile.delete()
    }

    private fun writeAtomically(target: File, value: String) {
        val parent = target.parentFile ?: throw IOException("The export marker has no parent directory.")
        val temporary = File(parent, "${target.name}.${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(temporary).use { output ->
                output.write(value.toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            try {
                Files.move(
                    temporary.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                // Same-directory replacement remains safe on filesystems without atomic moves.
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (failure: Exception) {
            temporary.delete()
            throw failure
        }
    }
}
