package com.frameforge.app.data

import java.nio.charset.StandardCharsets
import java.util.Base64

internal data class ProjectSnapshotPair(val before: ProjectEntity, val after: ProjectEntity)

/** Versioned, delimiter-safe persistence for project-level editable settings. */
internal object ProjectSnapshotCodec {
    private const val VERSION = "PJS1"

    fun encode(before: ProjectEntity, after: ProjectEntity): String =
        listOf(VERSION, encodeProject(before), encodeProject(after)).joinToString("|")

    fun decode(payload: String): ProjectSnapshotPair {
        val fields = payload.split("|")
        require(fields.size == 3 && fields[0] == VERSION) { "Unsupported project history snapshot" }
        return ProjectSnapshotPair(decodeProject(fields[1]), decodeProject(fields[2]))
    }

    private fun encodeProject(project: ProjectEntity): String {
        val fields = listOf(
            encodeText(project.id), encodeText(project.name), encodeText(project.type),
            encodeText(project.aspectRatio), project.createdAt.toString(), project.updatedAt.toString(),
            encodeText(project.resolution), project.frameRate.toString()
        ).joinToString("|")
        return encodeText(fields)
    }

    private fun decodeProject(payload: String): ProjectEntity {
        val fields = decodeText(payload).split("|")
        require(fields.size == 8) { "Malformed project history snapshot" }
        val project = ProjectEntity(
            id = decodeText(fields[0]), name = decodeText(fields[1]), type = decodeText(fields[2]),
            aspectRatio = decodeText(fields[3]), createdAt = fields[4].toLong(),
            updatedAt = fields[5].toLong(), resolution = decodeText(fields[6]), frameRate = fields[7].toInt()
        )
        require(project.id.isNotBlank() && project.name.isNotBlank() && project.type.isNotBlank()) {
            "Project history snapshot is missing required fields"
        }
        return project
    }

    private fun encodeText(value: String): String =
        Base64.getEncoder().encodeToString(value.toByteArray(StandardCharsets.UTF_8))

    private fun decodeText(value: String): String =
        String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8)
}
