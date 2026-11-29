package com.frameforge.app.data

/** Clamp video fade lengths to a clip's timeline duration and prevent their overlap. */
internal fun normalizedClipVideoFades(durationMs: Long, fadeInMs: Long, fadeOutMs: Long): Pair<Long, Long> {
    val duration = durationMs.coerceAtLeast(0L)
    var fadeIn = fadeInMs.coerceIn(0L, duration)
    var fadeOut = fadeOutMs.coerceIn(0L, duration)
    val total = fadeIn.toDouble() + fadeOut.toDouble()
    if (total > duration.toDouble() && total > 0.0) {
        fadeIn = (fadeIn.toDouble() * duration.toDouble() / total).toLong()
        fadeOut = duration - fadeIn
    }
    return fadeIn to fadeOut
}

/** Returns the usable overlap requested by an outgoing/incoming clip pair. */
internal fun normalizedCrossfadeDurationMs(
    outgoing: TimelineClipEntity,
    incoming: TimelineClipEntity,
    requestedDurationMs: Long
): Long {
    if (!isVisualTimelineClip(outgoing) || !isVisualTimelineClip(incoming)) return 0L
    if (outgoing.projectId != incoming.projectId || outgoing.trackIndex != incoming.trackIndex) return 0L
    if (incoming.position.toLong() != outgoing.position.toLong() + 1L) return 0L
    if (incoming.gapBeforeMs > 0L) return 0L
    return requestedDurationMs.coerceAtLeast(0L).coerceAtMost(
        minOf(effectiveClipDurationMs(outgoing), effectiveClipDurationMs(incoming))
    )
}

/** Actual overlap derived from the normalized fade-out/fade-in pair. */
internal fun timelineCrossfadeDurationMs(
    outgoing: TimelineClipEntity,
    incoming: TimelineClipEntity
): Long {
    val outgoingDuration = effectiveClipDurationMs(outgoing)
    val incomingDuration = effectiveClipDurationMs(incoming)
    if (outgoingDuration <= 0L || incomingDuration <= 0L) return 0L
    val outgoingFadeOut = normalizedClipVideoFades(
        outgoingDuration,
        outgoing.videoFadeInMs,
        outgoing.videoFadeOutMs
    ).second
    val incomingFadeIn = normalizedClipVideoFades(
        incomingDuration,
        incoming.videoFadeInMs,
        incoming.videoFadeOutMs
    ).first
    return normalizedCrossfadeDurationMs(outgoing, incoming, minOf(outgoingFadeOut, incomingFadeIn))
}

/**
 * Checks persisted timeline offsets before the compositor suppresses the outgoing fade.
 * Layout may request an overlap before offsets are reflowed, so this check is intentionally
 * separate from timelineCrossfadeDurationMs(), which is also used by timeline reflow.
 */
internal fun hasRenderableTimelineCrossfade(
    outgoing: TimelineClipEntity,
    incoming: TimelineClipEntity
): Boolean {
    val requestedOverlapMs = timelineCrossfadeDurationMs(outgoing, incoming)
    if (requestedOverlapMs <= 0L) return false

    val outgoingStartMs = outgoing.timelineStartMs.coerceAtLeast(0L)
    val incomingStartMs = incoming.timelineStartMs.coerceAtLeast(0L)
    if (incomingStartMs < outgoingStartMs) return false

    val outgoingEndMs = saturatingTimelineEndMs(outgoingStartMs, effectiveClipDurationMs(outgoing))
    val incomingEndMs = saturatingTimelineEndMs(incomingStartMs, effectiveClipDurationMs(incoming))
    val actualOverlapMs = (minOf(outgoingEndMs, incomingEndMs) - incomingStartMs).coerceAtLeast(0L)
    return actualOverlapMs >= requestedOverlapMs
}

/**
 * During a cross-dissolve the outgoing layer stays opaque while the incoming
 * layer fades over it. This is a linear alpha dissolve rather than a dip to black.
 */
internal fun timelineClipVideoOpacity(
    clip: TimelineClipEntity,
    timelinePositionMs: Long,
    suppressFadeOutForCrossfade: Boolean = false
): Float {
    val duration = effectiveClipDurationMs(clip)
    if (duration <= 0L) return 0f
    val start = clip.timelineStartMs.coerceAtLeast(0L)
    val end = saturatingTimelineEndMs(start, duration)
    if (timelinePositionMs < start || timelinePositionMs >= end) return 0f

    val elapsed = timelinePositionMs - start
    val (fadeIn, normalizedFadeOut) = normalizedClipVideoFades(
        duration,
        clip.videoFadeInMs,
        clip.videoFadeOutMs
    )
    val fadeOut = if (suppressFadeOutForCrossfade) 0L else normalizedFadeOut
    val fadeInOpacity = if (fadeIn == 0L) 1f else
        (elapsed.toDouble() / fadeIn.toDouble()).toFloat().coerceIn(0f, 1f)
    val remaining = duration - elapsed
    val fadeOutOpacity = if (fadeOut == 0L) 1f else
        (remaining.toDouble() / fadeOut.toDouble()).toFloat().coerceIn(0f, 1f)
    return minOf(fadeInOpacity, fadeOutOpacity)
}
