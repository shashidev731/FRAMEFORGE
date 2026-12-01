package com.frameforge.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID

class TimelineExportJobMarkerTest {
    @Test
    fun cancelledWorkRemovesItsPrivateRetryRequestAndMarkers() {
        val filesDir = temporaryDirectory()
        try {
            val jobsDirectory = File(filesDir, "export-jobs").apply { assertTrue(mkdirs()) }
            val requestFile = File(jobsDirectory, "request.ffjob").apply { writeText("immutable request") }
            val workId = UUID.randomUUID()

            TimelineExportJobMarker.persist(filesDir, workId, requestFile)

            assertTrue(TimelineExportJobMarker.cleanupCancelled(filesDir, workId.toString()))
            assertFalse(requestFile.exists())
            assertFalse(File(jobsDirectory, "active-export-marker.txt").exists())
            assertFalse(File(jobsDirectory, "active-work-id.txt").exists())
            assertFalse(File(jobsDirectory, "active-request-path.txt").exists())
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun replacingAnExportMarkerPublishesOneConsistentRecordWithoutTemporaryFiles() {
        val filesDir = temporaryDirectory()
        try {
            val jobsDirectory = File(filesDir, "export-jobs").apply { assertTrue(mkdirs()) }
            val firstRequest = File(jobsDirectory, "first.ffjob").apply { writeText("first") }
            val secondRequest = File(jobsDirectory, "second.ffjob").apply { writeText("second") }
            val firstWorkId = UUID.randomUUID()
            val secondWorkId = UUID.randomUUID()

            TimelineExportJobMarker.persist(filesDir, firstWorkId, firstRequest)
            TimelineExportJobMarker.persist(filesDir, secondWorkId, secondRequest)

            val marker = File(jobsDirectory, "active-export-marker.txt")
            val fields = marker.readText().split("|")
            assertEquals(3, fields.size)
            assertEquals("FFJOB1", fields[0])
            assertEquals(secondWorkId.toString(), fields[1])
            assertEquals(
                secondRequest.canonicalPath,
                String(Base64.getDecoder().decode(fields[2]), StandardCharsets.UTF_8)
            )
            assertFalse(File(jobsDirectory, "active-work-id.txt").exists())
            assertFalse(File(jobsDirectory, "active-request-path.txt").exists())
            assertFalse(firstRequest.exists())
            assertTrue(secondRequest.exists())
            assertTrue(jobsDirectory.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun staleCancellationCannotDeleteTheNewerExportsRequest() {
        val filesDir = temporaryDirectory()
        try {
            val jobsDirectory = File(filesDir, "export-jobs").apply { assertTrue(mkdirs()) }
            val olderRequest = File(jobsDirectory, "older.ffjob").apply { writeText("older") }
            val newerRequest = File(jobsDirectory, "newer.ffjob").apply { writeText("newer") }
            val olderWorkId = UUID.randomUUID()
            val newerWorkId = UUID.randomUUID()

            TimelineExportJobMarker.persist(filesDir, olderWorkId, olderRequest)
            TimelineExportJobMarker.persist(filesDir, newerWorkId, newerRequest)

            assertFalse(TimelineExportJobMarker.cleanupCancelled(filesDir, olderWorkId.toString()))
            assertTrue(newerRequest.exists())
            assertFalse(olderRequest.exists())
            assertTrue(TimelineExportJobMarker.cleanupCancelled(filesDir, newerWorkId.toString()))
            assertFalse(newerRequest.exists())
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun migratesTheLegacyTwoFileMarkerBeforeReplacingItsRequest() {
        val filesDir = temporaryDirectory()
        try {
            val jobsDirectory = File(filesDir, "export-jobs").apply { assertTrue(mkdirs()) }
            val oldRequest = File(jobsDirectory, "old.ffjob").apply { writeText("old") }
            val newRequest = File(jobsDirectory, "new.ffjob").apply { writeText("new") }
            val oldWorkId = UUID.randomUUID()
            val newWorkId = UUID.randomUUID()
            File(jobsDirectory, "active-work-id.txt").writeText(oldWorkId.toString())
            File(jobsDirectory, "active-request-path.txt").writeText(oldRequest.canonicalPath)

            TimelineExportJobMarker.persist(filesDir, newWorkId, newRequest)

            assertFalse(oldRequest.exists())
            assertTrue(newRequest.exists())
            assertTrue(File(jobsDirectory, "active-export-marker.txt").isFile)
            assertFalse(File(jobsDirectory, "active-work-id.txt").exists())
            assertFalse(File(jobsDirectory, "active-request-path.txt").exists())
            assertTrue(TimelineExportJobMarker.cleanupCancelled(filesDir, newWorkId.toString()))
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun refusesToDeleteARequestOutsideThePrivateExportDirectory() {
        val filesDir = temporaryDirectory()
        try {
            val jobsDirectory = File(filesDir, "export-jobs").apply { assertTrue(mkdirs()) }
            val requestFile = File(jobsDirectory, "request.ffjob").apply { writeText("request") }
            val outsideFile = File(filesDir, "do-not-delete.ffjob").apply { writeText("keep") }
            val workId = UUID.randomUUID()
            TimelineExportJobMarker.persist(filesDir, workId, requestFile)

            val encodedPath = Base64.getEncoder().encodeToString(outsideFile.canonicalPath.toByteArray(StandardCharsets.UTF_8))
            File(jobsDirectory, "active-export-marker.txt").writeText("FFJOB1|${workId}|$encodedPath")

            assertFalse(TimelineExportJobMarker.cleanupCancelled(filesDir, workId.toString()))
            assertTrue(outsideFile.exists())
            assertTrue(requestFile.exists())
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun staleCleanupPreservesTheActiveAndFreshRequestsAndRemovesOldOrphans() {
        val filesDir = temporaryDirectory()
        try {
            val jobsDirectory = File(filesDir, "export-jobs").apply { assertTrue(mkdirs()) }
            val activeRequest = File(jobsDirectory, "active.ffjob").apply { writeText("active") }
            val orphanRequest = File(jobsDirectory, "orphan.ffjob").apply { writeText("orphan") }
            val freshRequest = File(jobsDirectory, "fresh.ffjob").apply { writeText("fresh") }
            val unrelated = File(jobsDirectory, "notes.txt").apply { writeText("keep") }
            val staleTemporary = File(jobsDirectory, "active-export-marker.txt.abandoned.tmp").apply { writeText("temp") }
            val outside = File(filesDir, "outside.ffjob").apply { writeText("outside") }
            val workId = UUID.randomUUID()
            TimelineExportJobMarker.persist(filesDir, workId, activeRequest)

            val now = System.currentTimeMillis()
            listOf(activeRequest, orphanRequest, unrelated, staleTemporary, outside)
                .forEach { it.setLastModified(now - 10_000L) }
            freshRequest.setLastModified(now - 500L)

            assertEquals(2, TimelineExportJobMarker.cleanupStaleRequests(filesDir, nowMs = now, maxAgeMs = 1_000L))
            assertTrue(activeRequest.exists())
            assertFalse(orphanRequest.exists())
            assertTrue(freshRequest.exists())
            assertTrue(unrelated.exists())
            assertFalse(staleTemporary.exists())
            assertTrue(outside.exists())
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun staleCleanupFailsClosedWhenTheActiveMarkerIsCorrupt() {
        val filesDir = temporaryDirectory()
        try {
            val jobsDirectory = File(filesDir, "export-jobs").apply { assertTrue(mkdirs()) }
            val oldRequest = File(jobsDirectory, "old.ffjob").apply { writeText("keep until ownership is known") }
            oldRequest.setLastModified(System.currentTimeMillis() - 10_000L)
            File(jobsDirectory, "active-export-marker.txt").writeText("corrupt marker")

            assertEquals(0, TimelineExportJobMarker.cleanupStaleRequests(filesDir, maxAgeMs = 1L))
            assertTrue(oldRequest.exists())
        } finally {
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun staleCleanupDoesNotFollowSymlinkedRequestFiles() {
        val filesDir = temporaryDirectory()
        try {
            val jobsDirectory = File(filesDir, "export-jobs").apply { assertTrue(mkdirs()) }
            val outside = File(filesDir, "outside.ffjob").apply { writeText("keep") }
            val link = File(jobsDirectory, "linked.ffjob")
            val created = runCatching {
                java.nio.file.Files.createSymbolicLink(link.toPath(), outside.toPath())
            }.isSuccess
            if (!created) return
            link.setLastModified(System.currentTimeMillis() - 10_000L)

            assertEquals(0, TimelineExportJobMarker.cleanupStaleRequests(filesDir, maxAgeMs = 1L))
            assertTrue(outside.exists())
            assertTrue(link.exists())
        } finally {
            filesDir.deleteRecursively()
        }
    }

    private fun temporaryDirectory(): File =
        File(System.getProperty("java.io.tmpdir"), "frameforge-marker-${UUID.randomUUID()}").apply {
            check(mkdirs()) { "Could not create a temporary test directory." }
        }
}
