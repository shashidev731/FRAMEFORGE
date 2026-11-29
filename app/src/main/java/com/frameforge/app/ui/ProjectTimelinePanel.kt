package com.frameforge.app.ui

import android.net.Uri
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.widget.ImageView
import android.widget.VideoView
import android.widget.MediaController
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.frameforge.app.data.MediaEntity
import com.frameforge.app.data.TimelineClipEntity
import com.frameforge.app.data.FIRST_OVERLAY_TRACK_INDEX
import com.frameforge.app.data.LAST_AUDIO_TRACK_INDEX
import com.frameforge.app.data.TimelineRepository
import com.frameforge.app.data.normalizedClipTrimStartMs
import com.frameforge.app.data.normalizedClipTrimEndMs
import com.frameforge.app.data.normalizedClipAudioVolume
import com.frameforge.app.data.effectiveClipDurationMs
import com.frameforge.app.data.isTimelinePositionInsideClip
import com.frameforge.app.data.isVisualTimelineClip
import com.frameforge.app.data.sourceTimeAtTimelinePositionMs
import com.frameforge.app.ui.theme.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@UnstableApi
@Composable
fun ProjectTimelinePanel(projectId: String, media: List<MediaEntity>, repository: TimelineRepository) {
    val clips by repository.clips(projectId).collectAsStateWithLifecycle(initialValue = emptyList())
    val timelineHistory by repository.timelineHistory(projectId).collectAsStateWithLifecycle(initialValue = emptyList())
    val canUndoTimeline = timelineHistory.any { it.isApplied }
    val canRedoTimeline = timelineHistory.any { !it.isApplied }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var selectedClipId by remember(projectId) { mutableStateOf<String?>(null) }
    var addMenu by remember { mutableStateOf(false) }
    var timelinePlayheadMs by remember(projectId) { mutableLongStateOf(0L) }
    val selectedClip = clips.firstOrNull { it.clipId == selectedClipId }
    val available = media.filter { item -> clips.none { it.mediaUri == item.uri } }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Project timeline", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${clips.map { it.trackIndex }.distinct().size} track(s) • ${clips.size} clip(s)", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { scope.launch { repository.undo(projectId) } }, enabled = canUndoTimeline) { Text("Undo") }
            TextButton(onClick = { scope.launch { repository.redo(projectId) } }, enabled = canRedoTimeline) { Text("Redo") }
            TextButton(onClick = { scope.launch { repository.clear(projectId) } }, enabled = clips.isNotEmpty()) { Text("Clear") }
            Box {
                Button(onClick = { addMenu = true }, enabled = available.isNotEmpty()) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(5.dp))
                    Text("Add media")
                }
                DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                    available.forEach { item ->
                        DropdownMenuItem(
                            text = { Column {
                                Text(item.displayName, maxLines = 1)
                                Text(item.mimeType, color = Muted, style = MaterialTheme.typography.labelSmall)
                            } },
                            onClick = {
                                addMenu = false
                                scope.launch {
                                    val duration = withContext(Dispatchers.IO) { readTimelineMediaDuration(context, item.uri, item.mimeType) }
                                    repository.add(projectId, item.uri, item.displayName, item.mimeType, duration)
                                }
                            }
                        )
                    }
                }
            }
        }
        TimelineRuler(clips)
        var timelineZoom by remember(projectId) { mutableFloatStateOf(18f) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Timeline zoom", color = Muted, style = MaterialTheme.typography.labelSmall)
        Slider(value = timelineZoom, onValueChange = { timelineZoom = it }, valueRange = 6f..36f, modifier = Modifier.weight(1f))
        Text("${timelineZoom.toInt()}×", color = Muted, style = MaterialTheme.typography.labelSmall)
    }
    TimelineClipStrip(clips, selectedClipId, timelineZoom, onSelect = { selectedClipId = it })
        TimelineCompositionPreview(clips, onPlayheadChange = { timelinePlayheadMs = it })
        if (selectedClip != null) {
            Surface(shape = RoundedCornerShape(16.dp), color = Ink, border = BorderStroke(1.dp, Line)) {
                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Selected clip: " + selectedClip.displayName, color = SurfaceWhite, maxLines = 1, fontWeight = FontWeight.SemiBold)
                    var gapDraftMs by remember(selectedClip.clipId, selectedClip.gapBeforeMs) {
                        mutableFloatStateOf(selectedClip.gapBeforeMs.coerceIn(0L, 600_000L).toFloat())
                    }
                    Text(
                        "Clip start offset: " + formatTimelineDuration(selectedClip.timelineStartMs) +
                            " • Gap before: " + formatTimelineDuration(selectedClip.gapBeforeMs),
                        color = SurfaceWhite.copy(alpha = .8f), style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = gapDraftMs,
                        onValueChange = { gapDraftMs = it },
                        valueRange = 0f..600_000f,
                        steps = 599
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Adjust gap up to 10 minutes", color = SurfaceWhite.copy(alpha = .65f),
                            style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                        Button(
                            onClick = { scope.launch { repository.setGapBefore(selectedClip.clipId, gapDraftMs.toLong()) } },
                            enabled = gapDraftMs.toLong() != selectedClip.gapBeforeMs
                        ) { Text("Apply position") }
                    }
                    val sameTrackClips = clips.filter { it.trackIndex == selectedClip.trackIndex }.sortedBy { it.position }
                    if (sameTrackClips.size > 1) {
                        var targetPosition by remember(selectedClip.clipId, selectedClip.position) {
                            mutableFloatStateOf(selectedClip.position.toFloat())
                        }
                        Text("Clip order • ${selectedClip.position + 1} of ${sameTrackClips.size}",
                            color = SurfaceWhite, style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = targetPosition.coerceIn(0f, sameTrackClips.lastIndex.toFloat()),
                            onValueChange = { targetPosition = it },
                            valueRange = 0f..sameTrackClips.lastIndex.toFloat(),
                            steps = (sameTrackClips.size - 2).coerceAtLeast(0)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Move anywhere in this track", color = SurfaceWhite.copy(alpha = .65f),
                                style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                            Button(
                                onClick = { scope.launch { repository.moveToPosition(selectedClip.clipId, targetPosition.toInt()) } },
                                enabled = targetPosition.toInt() != selectedClip.position
                            ) { Text("Move clip") }
                        }
                    }
                    Text("Track assignment", color = SurfaceWhite, style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        val trackAssignments = if (selectedClip.mimeType.startsWith("audio/")) {
                            listOf(1 to "Audio 1", 2 to "Audio 2", 3 to "Audio 3")
                        } else {
                            listOf(
                                0 to "Main video",
                                100 to "Overlay 1",
                                101 to "Overlay 2",
                                102 to "Overlay 3"
                            )
                        }
                        trackAssignments.forEach { (track, label) ->
                            OutlinedButton(
                                onClick = { scope.launch { repository.moveToTrack(selectedClip.clipId, track) } },
                                enabled = selectedClip.trackIndex != track,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) { Text(label, style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    repository.setGapBefore(selectedClip.clipId, (selectedClip.gapBeforeMs - 1000L).coerceAtLeast(0L))
                                }
                            },
                            enabled = selectedClip.gapBeforeMs > 0L,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) { Text("−1s") }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    repository.setGapBefore(selectedClip.clipId, (selectedClip.gapBeforeMs + 1000L).coerceAtMost(600_000L))
                                }
                            },
                            enabled = selectedClip.gapBeforeMs < 600_000L,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) { Text("+1s") }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    repository.setGapBefore(selectedClip.clipId, (selectedClip.gapBeforeMs + 5000L).coerceAtMost(600_000L))
                                }
                            },
                            enabled = selectedClip.gapBeforeMs <= 595_000L,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) { Text("+5s") }
                        OutlinedButton(
                            onClick = { scope.launch { repository.setGapBefore(selectedClip.clipId, 0L) } },
                            enabled = selectedClip.gapBeforeMs > 0L,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) { Text("Reset") }
                    }
                    if (selectedClip.mimeType.startsWith("video/")) {
                        key(selectedClip.clipId) {
                            AndroidView(
                                factory = { viewContext ->
                                    VideoView(viewContext).apply {
                                        val controller = MediaController(viewContext)
                                        controller.setAnchorView(this)
                                        setMediaController(controller)
                                        setVideoURI(Uri.parse(selectedClip.mediaUri))
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(210.dp),
                                onRelease = { it.stopPlayback() }
                            )
                        }
                    } else if (selectedClip.mimeType.startsWith("image/")) {
                        AndroidView(
                            factory = { viewContext ->
                                ImageView(viewContext).apply {
                                    scaleType = ImageView.ScaleType.FIT_CENTER
                                    setImageURI(Uri.parse(selectedClip.mediaUri))
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(210.dp)
                        )
                    } else if (selectedClip.mimeType.startsWith("audio/")) {
                        var audioPlayer by remember(selectedClip.clipId) { mutableStateOf<MediaPlayer?>(null) }
                        var audioPlaying by remember(selectedClip.clipId) { mutableStateOf(false) }
                        var audioLoading by remember(selectedClip.clipId) { mutableStateOf(false) }
                        var audioError by remember(selectedClip.clipId) { mutableStateOf<String?>(null) }
                        var volumeDraft by remember(selectedClip.clipId, selectedClip.audioVolume) {
                            mutableFloatStateOf(normalizedClipAudioVolume(selectedClip.audioVolume))
                        }
                        val fadeRangeMs = selectedClip.durationMs.coerceIn(1L, 5000L).toFloat()
                        var fadeInDraft by remember(selectedClip.clipId, selectedClip.audioFadeInMs) {
                            mutableFloatStateOf(selectedClip.audioFadeInMs.toFloat().coerceIn(0f, fadeRangeMs))
                        }
                        var fadeOutDraft by remember(selectedClip.clipId, selectedClip.audioFadeOutMs) {
                            mutableFloatStateOf(selectedClip.audioFadeOutMs.toFloat().coerceIn(0f, fadeRangeMs))
                        }
                        DisposableEffect(selectedClip.clipId) {
                            onDispose {
                                runCatching { audioPlayer?.stop() }
                                runCatching { audioPlayer?.release() }
                                audioPlayer = null
                                audioPlaying = false
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                enabled = !audioLoading,
                                onClick = {
                                    val current = audioPlayer
                                    if (current != null) {
                                        runCatching {
                                            if (current.isPlaying) {
                                                current.pause()
                                                audioPlaying = false
                                            } else {
                                                current.start()
                                                audioPlaying = true
                                            }
                                        }.onFailure { audioError = it.message ?: "Audio playback failed" }
                                    } else {
                                        audioLoading = true
                                        audioError = null
                                        runCatching {
                                            MediaPlayer().also { player ->
                                                audioPlayer = player
                                                player.setVolume(volumeDraft, volumeDraft)
                                                player.setOnPreparedListener {
                                                    audioLoading = false
                                                    it.start()
                                                    audioPlaying = true
                                                }
                                                player.setOnCompletionListener {
                                                    audioPlaying = false
                                                    runCatching { it.seekTo(0) }
                                                }
                                                player.setOnErrorListener { _, _, _ ->
                                                    audioLoading = false
                                                    audioPlaying = false
                                                    audioError = "Unable to play this audio file."
                                                    runCatching { audioPlayer?.release() }
                                                    audioPlayer = null
                                                    true
                                                }
                                                player.setDataSource(context, Uri.parse(selectedClip.mediaUri))
                                                player.prepareAsync()
                                            }
                                        }.onFailure {
                                            audioLoading = false
                                            audioError = it.message ?: "Unable to open audio file."
                                            runCatching { audioPlayer?.release() }
                                            audioPlayer = null
                                        }
                                    }
                                }
                            ) { Text(if (audioLoading) "Loading…" else if (audioPlaying) "Pause audio" else "Play audio") }
                            Text(audioError ?: "Audio preview", color = if (audioError == null) SurfaceWhite.copy(alpha = .75f) else MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Text("Clip volume • ${(volumeDraft * 100).toInt()}%", color = SurfaceWhite, style = MaterialTheme.typography.labelMedium)
                        Slider(value = volumeDraft, onValueChange = { volumeDraft = it; runCatching { audioPlayer?.setVolume(it, it) } }, valueRange = 0f..1f, steps = 9)
                        Text("Fade in • ${(fadeInDraft / 1000f).formatAudioFadeSeconds()}s", color = SurfaceWhite, style = MaterialTheme.typography.labelMedium)
                        Slider(value = fadeInDraft, onValueChange = { fadeInDraft = it }, valueRange = 0f..fadeRangeMs, steps = 9)
                        Text("Fade out • ${(fadeOutDraft / 1000f).formatAudioFadeSeconds()}s", color = SurfaceWhite, style = MaterialTheme.typography.labelMedium)
                        Slider(value = fadeOutDraft, onValueChange = { fadeOutDraft = it }, valueRange = 0f..fadeRangeMs, steps = 9)
                        Text("Fade timing is applied to timeline preview and export. Overlapping fade lengths are proportionally shortened.", color = SurfaceWhite.copy(alpha = .65f), style = MaterialTheme.typography.labelSmall)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("0% muted • 100% original", color = SurfaceWhite.copy(alpha = .7f), modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                            OutlinedButton(onClick = { scope.launch { repository.setAudioMix(selectedClip.clipId, volumeDraft, fadeInDraft.toLong(), fadeOutDraft.toLong()) } }, enabled = volumeDraft != selectedClip.audioVolume || fadeInDraft.toLong() != selectedClip.audioFadeInMs || fadeOutDraft.toLong() != selectedClip.audioFadeOutMs) { Text("Apply audio") }
                        }
                    } else {
                        Text("Unsupported media preview.", color = SurfaceWhite.copy(alpha = .75f))
                    }
                    if (selectedClip.durationMs > 0L) {
                        val durationFloat = selectedClip.durationMs.toFloat()
                        val clipEnd = selectedClip.trimEndMs ?: selectedClip.durationMs
                        var trimStart by remember(selectedClip.clipId, selectedClip.trimStartMs) {
                            mutableFloatStateOf(selectedClip.trimStartMs.toFloat().coerceIn(0f, durationFloat - 1f))
                        }
                        var trimEnd by remember(selectedClip.clipId, selectedClip.trimEndMs, selectedClip.durationMs) {
                            mutableFloatStateOf(clipEnd.toFloat().coerceIn(1f, durationFloat))
                        }
                        Text("Trim start • " + formatTimelineDuration(trimStart.toLong()), color = SurfaceWhite, style = MaterialTheme.typography.labelMedium)
                        Slider(value = trimStart, onValueChange = { trimStart = it.coerceAtMost(trimEnd - 1f) },
                            valueRange = 0f..(durationFloat - 1f).coerceAtLeast(0f))
                        Text("Trim end • " + formatTimelineDuration(trimEnd.toLong()), color = SurfaceWhite, style = MaterialTheme.typography.labelMedium)
                        Slider(value = trimEnd, onValueChange = { trimEnd = it.coerceAtLeast(trimStart + 1f) },
                            valueRange = (trimStart + 1f).coerceAtMost(durationFloat)..durationFloat)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { scope.launch { repository.updateTrim(selectedClip, trimStart.toLong(), trimEnd.toLong()) } },
                                enabled = trimEnd - trimStart >= 1f
                            ) { Text("Apply trim") }
                            OutlinedButton(
                                onClick = { scope.launch { repository.duplicate(selectedClip.clipId) } }
                            ) { Text("Duplicate") }
                            OutlinedButton(
                                onClick = {
                                    val sourceSplitMs = sourceTimeAtTimelinePositionMs(selectedClip, timelinePlayheadMs)
                                    scope.launch { repository.splitAt(selectedClip.clipId, sourceSplitMs) }
                                },
                                enabled = isTimelinePositionInsideClip(selectedClip, timelinePlayheadMs)
                            ) { Text("Split at playhead") }
                            OutlinedButton(
                                onClick = { scope.launch { repository.remove(selectedClip.clipId); selectedClipId = null } }
                            ) {
                                Icon(Icons.Default.Delete, "Delete clip", tint = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.width(4.dp))
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    } else {
                        Text("Duration unavailable. Trim and split are disabled until the media duration can be read.",
                            color = SurfaceWhite.copy(alpha = .75f), style = MaterialTheme.typography.bodySmall)
                    }

                    // Speed controls apply to visual media; audio speed is intentionally not exposed.
                    if (selectedClip.mimeType.startsWith("video/") || selectedClip.mimeType.startsWith("image/")) {
                        Text("Speed • ${selectedClip.speed}x", color = SurfaceWhite, style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speedOption ->
                                FilterChip(
                                    selected = selectedClip.speed == speedOption,
                                    onClick = { scope.launch { repository.setSpeed(selectedClip.clipId, speedOption) } },
                                    label = { Text("${speedOption}x", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }

                    if (isVisualTimelineClip(selectedClip) && effectiveClipDurationMs(selectedClip) > 0L) {
                        val transitionRangeMs = effectiveClipDurationMs(selectedClip).coerceAtMost(10_000L).toFloat()
                        var videoFadeInDraft by remember(selectedClip.clipId, selectedClip.videoFadeInMs) {
                            mutableFloatStateOf(selectedClip.videoFadeInMs.toFloat().coerceIn(0f, transitionRangeMs))
                        }
                        var videoFadeOutDraft by remember(selectedClip.clipId, selectedClip.videoFadeOutMs) {
                            mutableFloatStateOf(selectedClip.videoFadeOutMs.toFloat().coerceIn(0f, transitionRangeMs))
                        }
                        Text("Video fade-in • ${formatTimelineDuration(videoFadeInDraft.toLong())}",
                            color = SurfaceWhite, style = MaterialTheme.typography.labelMedium)
                        Slider(value = videoFadeInDraft, onValueChange = { videoFadeInDraft = it },
                            valueRange = 0f..transitionRangeMs, steps = 9)
                        Text("Video fade-out • ${formatTimelineDuration(videoFadeOutDraft.toLong())}",
                            color = SurfaceWhite, style = MaterialTheme.typography.labelMedium)
                        Slider(value = videoFadeOutDraft, onValueChange = { videoFadeOutDraft = it },
                            valueRange = 0f..transitionRangeMs, steps = 9)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Main-track fades reveal black; overlay fades reveal lower layers.",
                                color = SurfaceWhite.copy(alpha = .65f), modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.labelSmall)
                            OutlinedButton(
                                onClick = { scope.launch { repository.setVideoFades(selectedClip.clipId, videoFadeInDraft.toLong(), videoFadeOutDraft.toLong()) } },
                                enabled = videoFadeInDraft.toLong() != selectedClip.videoFadeInMs ||
                                    videoFadeOutDraft.toLong() != selectedClip.videoFadeOutMs
                            ) { Text("Apply fades") }
                        }
                        Text("Fade curves are shared by live composition preview and MP4 export. Overlapping fades are proportionally shortened.",
                            color = SurfaceWhite.copy(alpha = .65f), style = MaterialTheme.typography.labelSmall)

                        val visualTrackClips = clips
                            .filter {
                                it.projectId == selectedClip.projectId &&
                                    it.trackIndex == selectedClip.trackIndex &&
                                    isVisualTimelineClip(it)
                            }
                            .sortedBy { it.position }
                        val visualClipIndexInTrack = visualTrackClips.indexOfFirst { it.clipId == selectedClip.clipId }
                        val previousVisualClip = visualTrackClips.getOrNull(visualClipIndexInTrack - 1)
                        if (previousVisualClip != null) {
                            val crossfadeRangeMs = minOf(
                                effectiveClipDurationMs(selectedClip),
                                effectiveClipDurationMs(previousVisualClip)
                            ).coerceAtMost(5_000L).toFloat()
                            if (crossfadeRangeMs > 0f) {
                                var crossfadeDraft by remember(
                                    selectedClip.clipId,
                                    selectedClip.videoFadeInMs,
                                    selectedClip.gapBeforeMs,
                                    previousVisualClip.clipId,
                                    previousVisualClip.videoFadeOutMs,
                                    selectedClip.trimStartMs,
                                    selectedClip.trimEndMs,
                                    selectedClip.speed
                                ) {
                                    mutableFloatStateOf(
                                        minOf(selectedClip.videoFadeInMs, previousVisualClip.videoFadeOutMs)
                                            .toFloat().coerceIn(0f, crossfadeRangeMs)
                                    )
                                }
                                Text(
                                    "Cross-dissolve with previous • ${formatTimelineDuration(crossfadeDraft.toLong())}",
                                    color = SurfaceWhite,
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Slider(
                                    value = crossfadeDraft,
                                    onValueChange = { crossfadeDraft = it },
                                    valueRange = 0f..crossfadeRangeMs,
                                    steps = 9
                                )
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            repository.setCrossfadeWithPrevious(
                                                selectedClip.clipId,
                                                crossfadeDraft.toLong()
                                            )
                                        }
                                    },
                                    enabled = crossfadeDraft.toLong() > 0L && (
                                        selectedClip.videoFadeInMs != crossfadeDraft.toLong() ||
                                            previousVisualClip.videoFadeOutMs != crossfadeDraft.toLong() ||
                                            selectedClip.gapBeforeMs != 0L
                                        )
                                ) { Text("Apply cross-dissolve") }
                                Text(
                                    "The incoming clip fades over the previous clip instead of dipping through black. Preview and MP4 export share this composition.",
                                    color = SurfaceWhite.copy(alpha = .65f),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }

                    if (selectedClip.mimeType.startsWith("video/") || selectedClip.mimeType.startsWith("image/")) {
                        // Visual Filters
                        Text("Visual Filter • ${selectedClip.filterEffect}", color = SurfaceWhite, style = MaterialTheme.typography.labelMedium)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("NONE" to "Normal", "BW" to "B&W", "CONTRAST" to "Vivid", "BRIGHT" to "Bright", "WARM" to "Warm", "COOL" to "Cool", "SEPIA" to "Vintage", "INVERT" to "Invert").forEach { (code, label) ->
                                FilterChip(
                                    selected = selectedClip.filterEffect == code,
                                    onClick = { scope.launch { repository.setFilterEffect(selectedClip.clipId, code) } },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        // Rotation
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Rotation • ${selectedClip.rotationDegrees}°", color = SurfaceWhite, style = MaterialTheme.typography.labelMedium)
                            OutlinedButton(
                                onClick = { scope.launch { repository.setRotation(selectedClip.clipId, (selectedClip.rotationDegrees + 90) % 360) } }
                            ) {
                                Text("Rotate 90°")
                            }
                        }

                        // Text Overlay
                        var textDraft by remember(selectedClip.clipId, selectedClip.textOverlay) { mutableStateOf(selectedClip.textOverlay) }
                        OutlinedTextField(
                            value = textDraft,
                            onValueChange = { textDraft = it },
                            label = { Text("Text / Caption Overlay") },
                            placeholder = { Text("Add text subtitle for this clip…") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (textDraft != selectedClip.textOverlay) {
                            Button(
                                onClick = { scope.launch { repository.setTextOverlay(selectedClip.clipId, textDraft) } }
                            ) { Text("Apply Text Overlay") }
                        }
                    }

                    Text("Trimming changes only this timeline segment; the source file remains untouched.",
                        color = SurfaceWhite.copy(alpha = .7f), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Surface(shape = RoundedCornerShape(16.dp), color = SurfaceWhite, border = BorderStroke(1.dp, Line)) {
            if (clips.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Default.Movie, null, tint = Accent, modifier = Modifier.size(30.dp))
                    Text("Your timeline is empty", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (media.isEmpty()) "Import media into the Media Library first, then add it here."
                        else "Add media from your library to build this project's clip sequence.",
                        color = Muted, style = MaterialTheme.typography.bodySmall
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    clips.groupBy { it.trackIndex }.toSortedMap().forEach { (trackIndex, trackClips) ->
                        item(key = "track-header-$trackIndex") {
                            Text(
                                when {
                                    trackIndex == 0 -> "MAIN VIDEO TRACK"
                                    trackIndex in 1..LAST_AUDIO_TRACK_INDEX -> "AUDIO TRACK $trackIndex"
                                    else -> "VISUAL OVERLAY TRACK ${trackIndex - FIRST_OVERLAY_TRACK_INDEX + 1}"
                                },
                                color = Accent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                            )
                        }
                        itemsIndexed(trackClips, key = { _, clip -> clip.clipId }) { index, clip ->
                            TimelineClipRow(
                                clip = clip, index = index, selected = selectedClipId == clip.clipId,
                                canMoveUp = index > 0, canMoveDown = index < trackClips.lastIndex,
                                onSelect = { selectedClipId = clip.clipId },
                                onMoveUp = { scope.launch { repository.moveEarlier(clip.clipId) } },
                                onMoveDown = { scope.launch { repository.moveLater(clip.clipId) } },
                                onRemove = { scope.launch { repository.remove(clip.clipId) } },
                                onDragStep = { direction -> scope.launch { if (direction < 0) repository.moveEarlier(clip.clipId) else repository.moveLater(clip.clipId) } }
                            )
                        }
                    }
                }
            }
        }
        Text(
            "Clips are saved per project. Preview and MP4 export compose each visual clip as an independent layer, allowing same-track cross-dissolves and concurrent audio tracks.",
            color = Muted, style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun TimelineClipRow(
    clip: TimelineClipEntity, index: Int, selected: Boolean, canMoveUp: Boolean, canMoveDown: Boolean,
    onSelect: () -> Unit, onMoveUp: () -> Unit, onMoveDown: () -> Unit, onRemove: () -> Unit,
    onDragStep: (Int) -> Unit
) {
    Surface(shape = RoundedCornerShape(12.dp), color = if (selected) SurfaceWhite else Canvas,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) Accent else Line),
        modifier = Modifier
            .pointerInput(clip.clipId, canMoveUp, canMoveDown) {
                var accumulated = 0f
                detectDragGesturesAfterLongPress(
                    onDragEnd = { accumulated = 0f },
                    onDragCancel = { accumulated = 0f },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        accumulated += dragAmount.y
                        val threshold = 48.dp.toPx()
                        if (accumulated <= -threshold && canMoveUp) {
                            onDragStep(-1)
                            accumulated = 0f
                        } else if (accumulated >= threshold && canMoveDown) {
                            onDragStep(1)
                            accumulated = 0f
                        }
                    }
                )
            }
            .clickable(onClick = onSelect)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${index + 1}", color = Accent, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(9.dp))
            Icon(
                when {
                    clip.mimeType.startsWith("video/") -> Icons.Default.Movie
                    clip.mimeType.startsWith("audio/") -> Icons.Default.AudioFile
                    else -> Icons.Default.Image
                }, null, tint = Accent
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(clip.displayName, fontWeight = FontWeight.SemiBold, maxLines = 1)
                val clipLengthMs = effectiveClipDurationMs(clip)
                Text(
                    if (clip.durationMs > 0L) "Starts ${formatTimelineDuration(clip.timelineStartMs)} • ${formatTimelineDuration(clipLengthMs)} • Gap ${formatTimelineDuration(clip.gapBeforeMs)}"
                    else "Starts ${formatTimelineDuration(clip.timelineStartMs)} • Duration unknown • Gap ${formatTimelineDuration(clip.gapBeforeMs)}",
                    color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1
                )
                if (clip.mimeType.startsWith("audio/")) {
                    AudioWaveform(uriText = clip.mediaUri, durationMs = clip.durationMs)
                }
            }
            IconButton(onClick = onMoveUp, enabled = canMoveUp) { Icon(Icons.Default.ArrowUpward, "Move earlier") }
            IconButton(onClick = onMoveDown, enabled = canMoveDown) { Icon(Icons.Default.ArrowDownward, "Move later") }
            IconButton(onClick = onRemove) { Icon(Icons.Default.Delete, "Remove from timeline", tint = Muted) }
        }
    }
}


private fun readTimelineMediaDuration(context: android.content.Context, uriText: String, mimeType: String): Long {
    if (mimeType.startsWith("image/")) return 5000L
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, Uri.parse(uriText))
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0L } ?: 0L
    } catch (_: Exception) {
        0L
    } finally {
        runCatching { retriever.release() }
    }
}

private fun Float.formatAudioFadeSeconds(): String = String.format(java.util.Locale.US, "%.1f", this)

internal fun formatTimelineDuration(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0L) / 1000L
    val minutes = seconds / 60L
    val remainingSeconds = seconds % 60L
    return "%02d:%02d".format(minutes, remainingSeconds)
}

@Composable
private fun TimelineClipThumbnail(clip: TimelineClipEntity, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var bitmap by remember(clip.clipId, clip.mediaUri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(clip.clipId, clip.mediaUri, clip.mimeType) {
        bitmap = if (clip.mimeType.startsWith("image/")) null else withContext(Dispatchers.IO) {
            runCatching {
                MediaMetadataRetriever().let { retriever ->
                    try {
                        retriever.setDataSource(context, Uri.parse(clip.mediaUri))
                        retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    } finally {
                        runCatching { retriever.release() }
                    }
                }
            }.getOrNull()
        }
    }
    AndroidView(
        factory = { viewContext -> ImageView(viewContext).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
        update = { view ->
            if (clip.mimeType.startsWith("image/")) view.setImageURI(Uri.parse(clip.mediaUri))
            else view.setImageBitmap(bitmap)
        },
        modifier = modifier
    )
}

@Composable
private fun TimelineClipStrip(
    clips: List<TimelineClipEntity>,
    selectedClipId: String?,
    zoomDpPerSecond: Float,
    onSelect: (String) -> Unit
) {
    val tracks = clips.groupBy { it.trackIndex }.toSortedMap()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("MULTITRACK OVERVIEW • TAP A CLIP", color = Muted, style = MaterialTheme.typography.labelSmall)
        tracks.forEach { (trackIndex, trackClips) ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val trackScroll = rememberScrollState()
                Text(
                    when {
                        trackIndex == 0 -> "MAIN VISUAL"
                        trackIndex in 1..LAST_AUDIO_TRACK_INDEX -> "AUDIO $trackIndex"
                        else -> "VISUAL OVERLAY ${trackIndex - FIRST_OVERLAY_TRACK_INDEX + 1}"
                    },
                    color = Accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold
                )
                Row(Modifier.fillMaxWidth().horizontalScroll(trackScroll), verticalAlignment = Alignment.CenterVertically) {
                    trackClips.sortedBy { it.position }.forEach { clip ->
                        if (clip.gapBeforeMs > 0L) {
                            Box(
                                Modifier.width((clip.gapBeforeMs / 1000f * zoomDpPerSecond).coerceIn(2f, 600f).dp)
                                    .height(30.dp).background(Line, RoundedCornerShape(3.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("gap", color = Muted, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        val lengthMs = effectiveClipDurationMs(clip)
                        val blockWidth = (lengthMs / 1000f * zoomDpPerSecond).coerceIn(36f, 900f)
                        Surface(
                            modifier = Modifier.width(blockWidth.dp).height(38.dp).clickable { onSelect(clip.clipId) },
                            color = if (selectedClipId == clip.clipId) Accent.copy(alpha = .22f) else Canvas,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(if (selectedClipId == clip.clipId) 2.dp else 1.dp, if (selectedClipId == clip.clipId) Accent else Line)
                        ) {
                            Row(Modifier.padding(horizontal = 5.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                TimelineClipThumbnail(clip, Modifier.size(32.dp))
                                Spacer(Modifier.width(5.dp))
                                Column(verticalArrangement = Arrangement.Center) {
                                    Text(clip.displayName, maxLines = 1, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                    Text(formatTimelineDuration(lengthMs), maxLines = 1, color = Muted, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                }
            }
        }
    }
}
