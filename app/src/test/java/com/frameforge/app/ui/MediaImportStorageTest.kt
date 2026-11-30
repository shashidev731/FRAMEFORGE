package com.frameforge.app.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

class MediaImportStorageTest {
    @Test
    fun sanitizesProviderNamesWithoutPreservingPathSegments() {
        assertEquals("My_Video__final_.mp4", sanitizeImportedMediaName("../../My Video (final).mp4"))
        assertEquals("imported-media", sanitizeImportedMediaName("   "))
        assertEquals("recording.mp3", sanitizeImportedMediaName("C:\\Users\\User\\recording.mp3"))
    }

    @Test
    fun copiesCompleteMediaAndPublishesOnlyTheFinalFile() {
        val directory = temporaryDirectory()
        val bytes = ByteArray(65_537) { index -> (index % 239).toByte() }
        val destination = File(directory, "clip.mp4")
        try {
            val copied = copyImportedMedia(ByteArrayInputStream(bytes), destination)

            assertEquals(bytes.size.toLong(), copied)
            assertArrayEquals(bytes, destination.readBytes())
            assertTrue(directory.listFiles().orEmpty().none { it.name.endsWith(".partial") })
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun failedCopyDoesNotPublishOrLeaveTemporaryFiles() {
        val directory = temporaryDirectory()
        val destination = File(directory, "broken.mp4")
        val failingInput = object : InputStream() {
            private var reads = 0
            override fun read(): Int {
                if (reads++ < 4) return 65 + reads
                throw IOException("simulated provider read failure")
            }
        }
        try {
            val failure = runCatching { copyImportedMedia(failingInput, destination) }.exceptionOrNull()

            assertTrue(failure is IOException)
            assertFalse(destination.exists())
            assertTrue(directory.listFiles().orEmpty().isEmpty())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun refusesToOverwriteAnExistingMediaFile() {
        val directory = temporaryDirectory()
        val destination = File(directory, "existing.mp4").apply { writeText("keep") }
        try {
            val failure = runCatching {
                copyImportedMedia(ByteArrayInputStream("replacement".toByteArray()), destination)
            }.exceptionOrNull()

            assertTrue(failure is IOException)
            assertEquals("keep", destination.readText())
            assertEquals(listOf("existing.mp4"), directory.listFiles().orEmpty().map { it.name })
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun staleCleanupDeletesOnlyOldPartialsInsideTheImportDirectory() {
        val filesDir = temporaryDirectory()
        val importDirectory = File(filesDir, "imported_media").apply { assertTrue(mkdirs()) }
        val stale = File(importDirectory, "old.partial").apply { writeText("partial") }
        val fresh = File(importDirectory, "active.partial").apply { writeText("active") }
        val complete = File(importDirectory, "complete.mp4").apply { writeText("complete") }
        val outside = File(filesDir, "outside.partial").apply { writeText("outside") }
        val now = System.currentTimeMillis()
        stale.setLastModified(now - 10_000L)
        fresh.setLastModified(now - 500L)
        try {
            assertEquals(1, cleanupStaleImportedMediaPartials(filesDir, nowMs = now, maxAgeMs = 1_000L))
            assertFalse(stale.exists())
            assertTrue(fresh.exists())
            assertTrue(complete.exists())
            assertTrue(outside.exists())
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun staleCleanupDoesNotFollowSymlinkedPartialFiles() {
        val filesDir = temporaryDirectory()
        val importDirectory = File(filesDir, "imported_media").apply { assertTrue(mkdirs()) }
        val outside = File(filesDir, "outside.bin").apply { writeText("keep") }
        val link = File(importDirectory, "linked.partial")
        try {
            val created = runCatching {
                java.nio.file.Files.createSymbolicLink(link.toPath(), outside.toPath())
            }.isSuccess
            if (!created) return
            link.setLastModified(System.currentTimeMillis() - 10_000L)

            assertEquals(0, cleanupStaleImportedMediaPartials(filesDir, maxAgeMs = 1L))
            assertTrue(outside.exists())
            assertTrue(link.exists())
        } finally {
            filesDir.deleteRecursively()
        }
    }

    private fun temporaryDirectory(): File =
        File(System.getProperty("java.io.tmpdir"), "frameforge-import-${UUID.randomUUID()}").apply {
            check(mkdirs()) { "Could not create a temporary import directory." }
        }
}
