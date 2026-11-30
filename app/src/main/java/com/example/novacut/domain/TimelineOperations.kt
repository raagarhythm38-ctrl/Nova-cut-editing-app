package com.example.novacut.domain

import java.util.UUID
import kotlin.math.abs

data class EvaluatedClipTransform(
    val positionX: Float,
    val positionY: Float,
    val scale: Float,
    val rotationDegrees: Float,
    val opacity: Float,
    val volume: Float,
    val effectIntensity: Float
)

object TimelineOperations {

    private const val SNAP_THRESHOLD_MS = 250L

    fun addClipToTrack(
        project: ProjectDocument,
        trackType: TrackType,
        clip: MediaClip,
        maxVideoLayers: Int = 3
    ): ProjectDocument {
        val targetTrack = project.tracks.firstOrNull { it.type == trackType } ?: return project
        if (targetTrack.isLocked) return project

        // Guard simultaneous visual layers on 6GB RAM devices
        if (trackType.isVisual && trackType != TrackType.MAIN_VIDEO) {
            val activeVisualTracks = project.tracks.count { it.type.isVisual && it.clips.isNotEmpty() }
            if (targetTrack.clips.isEmpty() && activeVisualTracks >= maxVideoLayers) {
                return project
            }
        }

        val appendStartMs = if (clip.timelineStartMs > 0L) {
            clip.timelineStartMs
        } else {
            targetTrack.clips.maxOfOrNull { it.timelineEndMs } ?: 0L
        }
        val placedClip = clip.copy(timelineStartMs = appendStartMs)

        return updateTrack(project, targetTrack.id) { track ->
            track.copy(clips = (track.clips + placedClip).sortedBy { it.timelineStartMs })
        }
    }

    fun deleteClip(project: ProjectDocument, clipId: String): ProjectDocument {
        val (track, _) = project.findClipById(clipId) ?: return project
        if (track.isLocked) return project
        return updateTrack(project, track.id) { t ->
            val remaining = t.clips.filterNot { it.id == clipId }
            if (t.type == TrackType.MAIN_VIDEO) {
                reflowSequential(remaining)
            } else {
                remaining
            }.let { t.copy(clips = it) }
        }
    }

    fun splitClipAt(project: ProjectDocument, clipId: String, playheadMs: Long): ProjectDocument {
        val (track, clip) = project.findClipById(clipId) ?: return project
        if (track.isLocked) return project
        if (playheadMs <= clip.timelineStartMs + 150L || playheadMs >= clip.timelineEndMs - 150L) {
            return project
        }

        val elapsedTimelineMs = playheadMs - clip.timelineStartMs
        val sourceSplitOffset = if (clip.isFreezeFrame || clip.mediaType == MediaType.IMAGE) {
            elapsedTimelineMs
        } else {
            (elapsedTimelineMs * clip.speed).toLong()
        }
        val splitSourcePoint = (clip.trimStartMs + sourceSplitOffset)
            .coerceIn(clip.trimStartMs + 100L, clip.trimEndMs - 100L)

        val firstPart = clip.copy(
            trimEndMs = splitSourcePoint,
            fadeOutMs = 0L,
            keyframes = clip.keyframes.filter { it.timeOffsetMs <= elapsedTimelineMs }
        )
        val secondPart = clip.copy(
            id = UUID.randomUUID().toString(),
            trimStartMs = splitSourcePoint,
            timelineStartMs = playheadMs,
            fadeInMs = 0L,
            transitionIn = ClipTransition(),
            keyframes = clip.keyframes
                .filter { it.timeOffsetMs > elapsedTimelineMs }
                .map { it.copy(id = UUID.randomUUID().toString(), timeOffsetMs = it.timeOffsetMs - elapsedTimelineMs) }
        )

        return updateTrack(project, track.id) { t ->
            val updated = t.clips.flatMap { c ->
                if (c.id == clipId) listOf(firstPart, secondPart) else listOf(c)
            }.sortedBy { it.timelineStartMs }
            t.copy(clips = updated)
        }
    }

    fun trimClip(
        project: ProjectDocument,
        clipId: String,
        newTrimStartMs: Long,
        newTrimEndMs: Long
    ): ProjectDocument {
        val (track, clip) = project.findClipById(clipId) ?: return project
        if (track.isLocked) return project

        val clampedStart = newTrimStartMs.coerceIn(0L, (clip.sourceDurationMs - 200L).coerceAtLeast(0L))
        val clampedEnd = newTrimEndMs.coerceIn(clampedStart + 200L, clip.sourceDurationMs.coerceAtLeast(clampedStart + 200L))

        return updateTrack(project, track.id) { t ->
            val updated = t.clips.map { c ->
                if (c.id == clipId) c.copy(trimStartMs = clampedStart, trimEndMs = clampedEnd) else c
            }
            val finalClips = if (t.type == TrackType.MAIN_VIDEO) reflowSequential(updated) else updated
            t.copy(clips = finalClips)
        }
    }

    fun moveClip(
        project: ProjectDocument,
        clipId: String,
        proposedStartMs: Long,
        magneticSnapEnabled: Boolean = true,
        playheadMs: Long = 0L
    ): ProjectDocument {
        val (track, clip) = project.findClipById(clipId) ?: return project
        if (track.isLocked) return project

        var targetStart = proposedStartMs.coerceAtLeast(0L)
        if (magneticSnapEnabled) {
            val snapCandidates = buildList {
                add(0L)
                add(playheadMs)
                project.tracks.forEach { tr ->
                    tr.clips.filter { it.id != clipId }.forEach { other ->
                        add(other.timelineStartMs)
                        add(other.timelineEndMs)
                    }
                }
            }
            val closest = snapCandidates.minByOrNull { abs(it - targetStart) }
            if (closest != null && abs(closest - targetStart) <= SNAP_THRESHOLD_MS) {
                targetStart = closest
            }
        }

        return updateTrack(project, track.id) { t ->
            val moved = t.clips.map { if (it.id == clipId) it.copy(timelineStartMs = targetStart) else it }
                .sortedBy { it.timelineStartMs }
            val resolved = if (t.type == TrackType.MAIN_VIDEO) reflowSequential(moved) else moved
            t.copy(clips = resolved)
        }
    }

    fun reorderClipInTrack(
        project: ProjectDocument,
        clipId: String,
        moveEarlier: Boolean
    ): ProjectDocument {
        val (track, _) = project.findClipById(clipId) ?: return project
        if (track.isLocked) return project
        val index = track.clips.indexOfFirst { it.id == clipId }
        if (index == -1) return project
        val targetIndex = if (moveEarlier) index - 1 else index + 1
        if (targetIndex !in track.clips.indices) return project

        val mutable = track.clips.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(targetIndex, item)

        return updateTrack(project, track.id) { t ->
            t.copy(clips = reflowSequential(mutable))
        }
    }

    fun duplicateClip(project: ProjectDocument, clipId: String): ProjectDocument {
        val (track, clip) = project.findClipById(clipId) ?: return project
        if (track.isLocked) return project
        val copy = clip.copy(
            id = UUID.randomUUID().toString(),
            timelineStartMs = clip.timelineEndMs,
            keyframes = clip.keyframes.map { it.copy(id = UUID.randomUUID().toString()) }
        )
        return updateTrack(project, track.id) { t ->
            val index = t.clips.indexOfFirst { it.id == clipId }
            val mutable = t.clips.toMutableList()
            mutable.add(index + 1, copy)
            val resolved = if (t.type == TrackType.MAIN_VIDEO) reflowSequential(mutable) else mutable.sortedBy { it.timelineStartMs }
            t.copy(clips = resolved)
        }
    }

    fun mergeWithNextClip(project: ProjectDocument, clipId: String): ProjectDocument {
        val (track, clip) = project.findClipById(clipId) ?: return project
        if (track.isLocked) return project
        val index = track.clips.indexOfFirst { it.id == clipId }
        if (index == -1 || index >= track.clips.lastIndex) return project
        val nextClip = track.clips[index + 1]
        // True non-destructive merge when both segments come from the same contiguous media source
        if (clip.uriString != nextClip.uriString || clip.mediaType != nextClip.mediaType) {
            return project
        }
        val merged = clip.copy(
            trimStartMs = minOf(clip.trimStartMs, nextClip.trimStartMs),
            trimEndMs = maxOf(clip.trimEndMs, nextClip.trimEndMs),
            fadeOutMs = nextClip.fadeOutMs
        )
        return updateTrack(project, track.id) { t ->
            val mutable = t.clips.toMutableList()
            mutable[index] = merged
            mutable.removeAt(index + 1)
            t.copy(clips = if (t.type == TrackType.MAIN_VIDEO) reflowSequential(mutable) else mutable)
        }
    }

    fun insertFreezeFrame(
        project: ProjectDocument,
        clipId: String,
        playheadMs: Long,
        freezeDurationMs: Long = 2000L
    ): ProjectDocument {
        val (track, clip) = project.findClipById(clipId) ?: return project
        if (track.isLocked || clip.mediaType != MediaType.VIDEO) return project

        val relativeMs = (playheadMs - clip.timelineStartMs).coerceIn(0L, clip.effectiveDurationMs)
        val sourceFreezeAt = (clip.trimStartMs + (relativeMs * clip.speed).toLong())
            .coerceIn(clip.trimStartMs, clip.trimEndMs)

        val freezeClip = clip.copy(
            id = UUID.randomUUID().toString(),
            displayName = "${clip.displayName} (Freeze)",
            isFreezeFrame = true,
            freezeFramePositionMs = sourceFreezeAt,
            trimStartMs = 0L,
            trimEndMs = freezeDurationMs,
            sourceDurationMs = freezeDurationMs,
            speed = 1f,
            volume = 0f,
            isMuted = true,
            timelineStartMs = clip.timelineEndMs
        )

        return updateTrack(project, track.id) { t ->
            val index = t.clips.indexOfFirst { it.id == clipId }
            val mutable = t.clips.toMutableList()
            mutable.add(index + 1, freezeClip)
            t.copy(clips = if (t.type == TrackType.MAIN_VIDEO) reflowSequential(mutable) else mutable)
        }
    }

    fun replaceClipMedia(
        project: ProjectDocument,
        clipId: String,
        newUriString: String,
        newDisplayName: String,
        newSourceDurationMs: Long,
        newWidth: Int,
        newHeight: Int,
        newFileSize: Long
    ): ProjectDocument {
        val (track, _) = project.findClipById(clipId) ?: return project
        if (track.isLocked) return project
        return updateClip(project, clipId) { clip ->
            val desiredLen = clip.trimmedSourceDurationMs.coerceAtMost(newSourceDurationMs)
            clip.copy(
                uriString = newUriString,
                displayName = newDisplayName,
                sourceDurationMs = newSourceDurationMs,
                trimStartMs = 0L,
                trimEndMs = desiredLen.coerceAtLeast(200L),
                width = newWidth,
                height = newHeight,
                fileSizeBytes = newFileSize,
                isMissingFile = false
            )
        }
    }

    fun updateClip(
        project: ProjectDocument,
        clipId: String,
        transform: (MediaClip) -> MediaClip
    ): ProjectDocument {
        val (track, _) = project.findClipById(clipId) ?: return project
        if (track.isLocked) return project
        return updateTrack(project, track.id) { t ->
            val updated = t.clips.map { if (it.id == clipId) transform(it) else it }
            val finalClips = if (t.type == TrackType.MAIN_VIDEO) reflowSequential(updated) else updated
            t.copy(clips = finalClips)
        }
    }

    fun addOrUpdateKeyframe(
        project: ProjectDocument,
        clipId: String,
        keyframe: ClipKeyframe
    ): ProjectDocument {
        return updateClip(project, clipId) { clip ->
            val clampedOffset = keyframe.timeOffsetMs.coerceIn(0L, clip.effectiveDurationMs)
            val filtered = clip.keyframes.filterNot {
                it.id == keyframe.id ||
                    (it.property == keyframe.property && abs(it.timeOffsetMs - clampedOffset) < 60L)
            }
            clip.copy(
                keyframes = (filtered + keyframe.copy(timeOffsetMs = clampedOffset))
                    .sortedBy { it.timeOffsetMs }
            )
        }
    }

    fun deleteKeyframe(project: ProjectDocument, clipId: String, keyframeId: String): ProjectDocument {
        return updateClip(project, clipId) { clip ->
            clip.copy(keyframes = clip.keyframes.filterNot { it.id == keyframeId })
        }
    }

    fun evaluateKeyframesAt(clip: MediaClip, localTimeMs: Long): EvaluatedClipTransform {
        fun sample(prop: KeyframeProperty, defaultVal: Float): Float {
            val keys = clip.keyframes
                .filter { it.property == prop }
                .sortedBy { it.timeOffsetMs }
            if (keys.isEmpty()) return defaultVal
            if (localTimeMs <= keys.first().timeOffsetMs) return keys.first().value
            if (localTimeMs >= keys.last().timeOffsetMs) return keys.last().value

            for (i in 0 until keys.lastIndex) {
                val a = keys[i]
                val b = keys[i + 1]
                if (localTimeMs in a.timeOffsetMs..b.timeOffsetMs) {
                    val span = (b.timeOffsetMs - a.timeOffsetMs).coerceAtLeast(1L).toFloat()
                    val t = ((localTimeMs - a.timeOffsetMs) / span).coerceIn(0f, 1f)
                    val eased = when (b.easing) {
                        EasingType.LINEAR -> t
                        EasingType.EASE_IN -> t * t
                        EasingType.EASE_OUT -> 1f - (1f - t) * (1f - t)
                    }
                    return a.value + (b.value - a.value) * eased
                }
            }
            return defaultVal
        }

        return EvaluatedClipTransform(
            positionX = sample(KeyframeProperty.POSITION_X, clip.positionX),
            positionY = sample(KeyframeProperty.POSITION_Y, clip.positionY),
            scale = sample(KeyframeProperty.SCALE, clip.scaleX),
            rotationDegrees = sample(KeyframeProperty.ROTATION, clip.rotationDegrees),
            opacity = sample(KeyframeProperty.OPACITY, clip.opacity).coerceIn(0f, 1f),
            volume = sample(KeyframeProperty.VOLUME, clip.volume).coerceIn(0f, 2f),
            effectIntensity = sample(KeyframeProperty.EFFECT_INTENSITY, clip.effects.filterIntensity).coerceIn(0f, 1f)
        )
    }

    fun addTextLayer(project: ProjectDocument, layer: TextLayer): ProjectDocument {
        return project.copy(
            textLayers = (project.textLayers + layer).sortedBy { it.startMs },
            updatedAt = System.currentTimeMillis()
        )
    }

    fun updateTextLayer(
        project: ProjectDocument,
        layerId: String,
        transform: (TextLayer) -> TextLayer
    ): ProjectDocument {
        return project.copy(
            textLayers = project.textLayers.map { if (it.id == layerId) transform(it) else it },
            updatedAt = System.currentTimeMillis()
        )
    }

    fun deleteTextLayer(project: ProjectDocument, layerId: String): ProjectDocument {
        return project.copy(
            textLayers = project.textLayers.filterNot { it.id == layerId },
            updatedAt = System.currentTimeMillis()
        )
    }

    fun toggleTrackVisibility(project: ProjectDocument, trackId: String): ProjectDocument =
        updateTrack(project, trackId) { it.copy(isVisible = !it.isVisible) }

    fun toggleTrackMute(project: ProjectDocument, trackId: String): ProjectDocument =
        updateTrack(project, trackId) { it.copy(isMuted = !it.isMuted) }

    fun toggleTrackLock(project: ProjectDocument, trackId: String): ProjectDocument =
        updateTrack(project, trackId) { it.copy(isLocked = !it.isLocked) }

    private fun updateTrack(
        project: ProjectDocument,
        trackId: String,
        updater: (TimelineTrack) -> TimelineTrack
    ): ProjectDocument {
        return project.copy(
            tracks = project.tracks.map { if (it.id == trackId) updater(it) else it },
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun reflowSequential(clips: List<MediaClip>): List<MediaClip> {
        var cursor = 0L
        return clips.map { clip ->
            val adjusted = clip.copy(timelineStartMs = cursor)
            cursor += adjusted.effectiveDurationMs
            adjusted
        }
    }
}

class UndoRedoManager(private val maxHistory: Int = 40) {
    private val undoStack = ArrayDeque<ProjectDocument>()
    private val redoStack = ArrayDeque<ProjectDocument>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun recordState(previousState: ProjectDocument) {
        if (undoStack.size >= maxHistory) {
            undoStack.removeFirst()
        }
        undoStack.addLast(previousState)
        redoStack.clear()
    }

    fun undo(currentState: ProjectDocument): ProjectDocument? {
        if (undoStack.isEmpty()) return null
        val previous = undoStack.removeLast()
        redoStack.addLast(currentState)
        return previous
    }

    fun redo(currentState: ProjectDocument): ProjectDocument? {
        if (redoStack.isEmpty()) return null
        val next = redoStack.removeLast()
        undoStack.addLast(currentState)
        return next
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
