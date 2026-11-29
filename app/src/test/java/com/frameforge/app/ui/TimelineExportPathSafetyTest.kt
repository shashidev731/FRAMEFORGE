package com.frameforge.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File
import java.util.UUID

class TimelineExportPathSafetyTest {
    @Test
    fun acceptsOnlyDirectPrivateRequestFiles() {
        val filesDir = temporaryDirectory()
        try {
            val requestDirectory = File(filesDir, "export-jobs").apply { assertTrueMkdir() }
            val request = File(requestDirectory, "request.ffjob")
            assertEquals(request.canonicalFile, validatedExportRequestFile(filesDir, request.absolutePath))
            assertNull(validatedExportRequestFile(filesDir, File(filesDir, "request.ffjob").absolutePath))
            assertNull(validatedExportRequestFile(filesDir, File(requestDirectory, "nested/request.ffjob").absolutePath))
            assertNull(validatedExportRequestFile(filesDir, File(requestDirectory, "request.txt").absolutePath))
            assertNull(validatedExportRequestFile(filesDir, "relative.ffjob"))
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun acceptsOnlyDirectMp4OutputsInsideTheExportDirectory() {
        val filesDir = temporaryDirectory()
        try {
            val exportDirectory = File(filesDir, "movies/FRAMEFORGE").apply { assertTrueMkdir() }
            val output = File(exportDirectory, "FRAMEFORGE_1080p_${UUID.randomUUID()}.mp4")
            assertEquals(output.canonicalFile, validatedExportOutputFile(exportDirectory, output.absolutePath))
            assertNull(validatedExportOutputFile(exportDirectory, File(filesDir, "outside.mp4").absolutePath))
            assertNull(validatedExportOutputFile(exportDirectory, File(exportDirectory, "nested/output.mp4").absolutePath))
            assertNull(validatedExportOutputFile(exportDirectory, File(exportDirectory, "output.avi").absolutePath))
            assertNull(validatedExportOutputFile(exportDirectory, "relative.mp4"))
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun canonicalPathValidationRejectsTraversalAndSymlinkEscapeWhenSupported() {
        val filesDir = temporaryDirectory()
        try {
            val requestDirectory = File(filesDir, "export-jobs").apply { assertTrueMkdir() }
            val outside = File(filesDir, "outside.ffjob").apply { writeText("outside request") }
            val traversal = File(requestDirectory, "../outside.ffjob")
            assertNull(validatedExportRequestFile(filesDir, traversal.absolutePath))
            assertNotNull(validatedExportRequestFile(filesDir, File(requestDirectory, "valid.ffjob").absolutePath))

            val link = File(requestDirectory, "escape.ffjob")
            try {
                java.nio.file.Files.createSymbolicLink(link.toPath(), outside.toPath())
                assertNull(validatedExportRequestFile(filesDir, link.absolutePath))
            } catch (_: UnsupportedOperationException) {
                // Some test filesystems do not support symbolic links.
            } catch (_: SecurityException) {
                // Some CI environments prohibit creating symbolic links.
            } catch (_: java.io.IOException) {
                // The canonical traversal assertions above still cover path escapes.
            }
        } finally {
            filesDir.deleteRecursively()
        }
    }

    private fun temporaryDirectory(): File =
        File(System.getProperty("java.io.tmpdir"), "frameforge-export-path-${UUID.randomUUID()}").apply {
            check(mkdirs()) { "Could not create a temporary test directory." }
        }

    private fun File.assertTrueMkdir() {
        check(mkdirs() || isDirectory) { "Could not create $this" }
    }
}
