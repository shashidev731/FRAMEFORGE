package com.frameforge.app.ui

import androidx.media3.common.OverlaySettings
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.StaticOverlaySettings
import com.frameforge.app.data.TimelineClipEntity
import com.frameforge.app.data.TimelineTrackGroup
import com.frameforge.app.data.effectiveClipDurationMs
import com.frameforge.app.data.timelineClipVideoOpacity
import com.frameforge.app.data.hasRenderableTimelineCrossfade

/** Prevents preview/export from silently mixing clips belonging to different projects. */
internal fun validateTimelineCompositionProject(clips: List<TimelineClipEntity>) {
    require(clips.none { it.projectId.isBlank() } && clips.map { it.projectId }.distinct().size <= 1) {
        "A timeline composition must contain clips from one project only."
    }
}

internal data class TimelineVisualInput(
    val trackIndex: Int,
    val clip: TimelineClipEntity,
    val nextClip: TimelineClipEntity?
)

/** Builds one independently composited input for each visual clip, retaining same-track adjacency. */
internal fun timelineVisualInputs(visualTracks: List<TimelineTrackGroup>): List<TimelineVisualInput> =
    visualTracks.flatMap { track ->
        val ordered = track.clips
            .filter { effectiveClipDurationMs(it) > 0L }
            .sortedWith(compareBy<TimelineClipEntity> { it.timelineStartMs }.thenBy { it.position })
        ordered.mapIndexed { index, clip ->
            TimelineVisualInput(track.trackIndex, clip, ordered.getOrNull(index + 1))
        }
    }

/** Returns the first primary-track input, or the first visual input when no primary track exists. */
internal fun timelineBaseVisualInputIndex(visualInputs: List<TimelineVisualInput>): Int =
    visualInputs.indexOfFirst { it.trackIndex == 0 }
        .takeIf { it >= 0 }
        ?: if (visualInputs.isEmpty()) -1 else 0

/** Places each non-base visual track in a stable picture-in-picture corner. */
internal fun timelineOverlayPlacement(overlayOrdinal: Int): TimelineOverlayPlacement? {
    if (overlayOrdinal < 0) return null
    return when (overlayOrdinal % 4) {
        0 -> TimelineOverlayPlacement(0.34f, 0.34f, 1f, 1f, 0.82f, 0.82f)
        1 -> TimelineOverlayPlacement(0.34f, 0.34f, 1f, -1f, 0.82f, -0.82f)
        2 -> TimelineOverlayPlacement(0.34f, 0.34f, -1f, -1f, -0.82f, -0.82f)
        else -> TimelineOverlayPlacement(0.34f, 0.34f, -1f, 1f, -0.82f, 0.82f)
    }
}

internal data class TimelineOverlayPlacement(
    val scaleX: Float,
    val scaleY: Float,
    val overlayAnchorX: Float,
    val overlayAnchorY: Float,
    val backgroundAnchorX: Float,
    val backgroundAnchorY: Float
)

internal fun timelineOverlayOrdinal(
    trackIndex: Int,
    baseTrackIndex: Int,
    overlayTrackIndices: List<Int>
): Int = if (trackIndex == baseTrackIndex) -1 else overlayTrackIndices.indexOf(trackIndex)

/**
 * Composition input IDs follow visualInputs. Each visual clip is a separate
 * sequence so adjacent clips can overlap; audio sequences are appended later.
 */
@UnstableApi
internal class TimelineVideoCompositorSettings(
    private val visualInputs: List<TimelineVisualInput>
) : VideoCompositorSettings {

    private val baseInputId = timelineBaseVisualInputIndex(visualInputs)
    private val baseTrackIndex = visualInputs.getOrNull(baseInputId)?.trackIndex ?: -1
    private val overlayTrackIndices = visualInputs.map { it.trackIndex }
        .distinct()
        .filter { it != baseTrackIndex }
        .sorted()

    override fun getOutputSize(inputSizes: List<Size>): Size =
        inputSizes.getOrNull(baseInputId) ?: inputSizes.firstOrNull() ?: Size(1920, 1080)

    override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
        val input = visualInputs.getOrNull(inputId)
            ?: return StaticOverlaySettings.Builder().setAlphaScale(0f).build()
        val positionMs = (presentationTimeUs / 1_000L).coerceAtLeast(0L)
        val hasCrossfadeToNext = input.nextClip?.let {
            hasRenderableTimelineCrossfade(input.clip, it)
        } == true
        val alpha = timelineClipVideoOpacity(
            input.clip,
            positionMs,
            suppressFadeOutForCrossfade = hasCrossfadeToNext
        )
        val builder = StaticOverlaySettings.Builder().setAlphaScale(alpha)
        val ordinal = timelineOverlayOrdinal(input.trackIndex, baseTrackIndex, overlayTrackIndices)
        if (ordinal >= 0) {
            timelineOverlayPlacement(ordinal)?.let { placement ->
                builder
                    .setScale(placement.scaleX, placement.scaleY)
                    .setOverlayFrameAnchor(placement.overlayAnchorX, placement.overlayAnchorY)
                    .setBackgroundFrameAnchor(placement.backgroundAnchorX, placement.backgroundAnchorY)
            }
        }
        return builder.build()
    }
}
