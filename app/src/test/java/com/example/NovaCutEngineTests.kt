package com.example

import com.example.novacut.core.TimeFormatters
import com.example.novacut.domain.AspectRatioPreset
import com.example.novacut.domain.ChromaKeyConfig
import com.example.novacut.domain.ClipEffects
import com.example.novacut.domain.ClipKeyframe
import com.example.novacut.domain.ClipTransition
import com.example.novacut.domain.EasingType
import com.example.novacut.domain.FilterPreset
import com.example.novacut.domain.KeyframeProperty
import com.example.novacut.domain.MediaClip
import com.example.novacut.domain.MediaType
import com.example.novacut.domain.ProjectDocument
import com.example.novacut.domain.TextLayer
import com.example.novacut.domain.TimelineOperations
import com.example.novacut.domain.TrackType
import com.example.novacut.domain.TransitionType
import com.example.novacut.domain.UndoRedoManager
import com.example.novacut.export.ExportBitrateMode
import com.example.novacut.export.ExportResolution
import com.example.novacut.export.ExportSettings
import com.example.novacut.settings.AppLanguage
import com.example.novacut.ui.localization.LocalizedStrings
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NovaCutEngineTests {

    private fun sampleClip(id: String = "clip_1", durationMs: Long = 10_000L): MediaClip = MediaClip(
        id = id,
        uriString = "content://media/external/video/media/1",
        displayName = "sample.mp4",
        mediaType = MediaType.VIDEO,
        sourceDurationMs = durationMs,
        trimStartMs = 0L,
        trimEndMs = durationMs
    )

    @Test
    fun `split, trim, merge, duplicate, freeze frame, reorder, replace, and delete update timeline accurately`() {
        var doc = ProjectDocument(name = "Test Edit")
        doc = TimelineOperations.addClipToTrack(doc, TrackType.MAIN_VIDEO, sampleClip("c1", 10_000L))
        assertEquals(10_000L, doc.totalDurationMs)

        // Split at 4s
        doc = TimelineOperations.splitClipAt(doc, "c1", 4_000L)
        val clipsAfterSplit = doc.tracks.first { it.type == TrackType.MAIN_VIDEO }.clips
        assertEquals(2, clipsAfterSplit.size)
        assertEquals(4_000L, clipsAfterSplit[0].effectiveDurationMs)
        assertEquals(6_000L, clipsAfterSplit[1].effectiveDurationMs)

        // Reorder second clip before first
        doc = TimelineOperations.reorderClipInTrack(doc, clipsAfterSplit[1].id, moveEarlier = true)
        val reordered = doc.tracks.first { it.type == TrackType.MAIN_VIDEO }.clips
        assertEquals(clipsAfterSplit[1].id, reordered[0].id)
        assertEquals(0L, reordered[0].timelineStartMs)
        assertEquals(6_000L, reordered[1].timelineStartMs)

        // Move back and merge
        doc = TimelineOperations.reorderClipInTrack(doc, clipsAfterSplit[1].id, moveEarlier = false)
        val restoredOrder = doc.tracks.first { it.type == TrackType.MAIN_VIDEO }.clips
        doc = TimelineOperations.mergeWithNextClip(doc, restoredOrder[0].id)
        assertEquals(1, doc.tracks.first { it.type == TrackType.MAIN_VIDEO }.clips.size)
        assertEquals(10_000L, doc.totalDurationMs)

        // Trim to [1s, 7s] -> 6s effective
        val id = doc.tracks.first { it.type == TrackType.MAIN_VIDEO }.clips.first().id
        doc = TimelineOperations.trimClip(doc, id, 1_000L, 7_000L)
        assertEquals(6_000L, doc.totalDurationMs)

        // Replace media source
        doc = TimelineOperations.replaceClipMedia(
            project = doc,
            clipId = id,
            newUriString = "content://media/external/video/media/99",
            newDisplayName = "replacement.mp4",
            newSourceDurationMs = 12_000L,
            newWidth = 1920,
            newHeight = 1080,
            newFileSize = 4_200_000L
        )
        assertEquals("replacement.mp4", doc.findClipById(id)?.second?.displayName)

        // Insert 2s freeze frame
        doc = TimelineOperations.insertFreezeFrame(doc, id, 3_000L, freezeDurationMs = 2_000L)
        assertEquals(2, doc.tracks.first { it.type == TrackType.MAIN_VIDEO }.clips.size)
        assertEquals(8_000L, doc.totalDurationMs)

        // Duplicate clip
        doc = TimelineOperations.duplicateClip(doc, id)
        assertEquals(3, doc.tracks.first { it.type == TrackType.MAIN_VIDEO }.clips.size)

        // Delete clip
        doc = TimelineOperations.deleteClip(doc, id)
        assertEquals(2, doc.tracks.first { it.type == TrackType.MAIN_VIDEO }.clips.size)
    }

    @Test
    fun `speed adjustment recalculates effective clip duration accurately`() {
        val clip = sampleClip("sp", 8_000L).copy(speed = 2f)
        assertEquals(4_000L, clip.effectiveDurationMs)
        val slowClip = sampleClip("sl", 8_000L).copy(speed = 0.5f)
        assertEquals(16_000L, slowClip.effectiveDurationMs)
    }

    @Test
    fun `magnetic snapping snaps moved audio clip to nearby playhead`() {
        var doc = ProjectDocument(name = "Snap Test")
        val audio = MediaClip(
            id = "a1",
            uriString = "file:///audio.mp3",
            displayName = "bgm.mp3",
            mediaType = MediaType.AUDIO,
            sourceDurationMs = 5_000L,
            timelineStartMs = 0L
        )
        doc = TimelineOperations.addClipToTrack(doc, TrackType.MAIN_AUDIO, audio)
        // Propose 3120ms when playhead is at 3000ms (within 250ms threshold)
        doc = TimelineOperations.moveClip(doc, "a1", proposedStartMs = 3_120L, magneticSnapEnabled = true, playheadMs = 3_000L)
        assertEquals(3_000L, doc.findClipById("a1")?.second?.timelineStartMs)
    }

    @Test
    fun `keyframe interpolation evaluates linear, ease-in, and ease-out accurately`() {
        val clip = sampleClip("kf_clip", 10_000L).copy(
            keyframes = listOf(
                ClipKeyframe(timeOffsetMs = 0L, property = KeyframeProperty.SCALE, value = 1.0f, easing = EasingType.LINEAR),
                ClipKeyframe(timeOffsetMs = 2_000L, property = KeyframeProperty.SCALE, value = 2.0f, easing = EasingType.LINEAR),
                ClipKeyframe(timeOffsetMs = 0L, property = KeyframeProperty.OPACITY, value = 0.0f, easing = EasingType.EASE_IN),
                ClipKeyframe(timeOffsetMs = 2_000L, property = KeyframeProperty.OPACITY, value = 1.0f, easing = EasingType.EASE_IN),
                ClipKeyframe(timeOffsetMs = 0L, property = KeyframeProperty.ROTATION, value = 0.0f, easing = EasingType.EASE_OUT),
                ClipKeyframe(timeOffsetMs = 2_000L, property = KeyframeProperty.ROTATION, value = 100.0f, easing = EasingType.EASE_OUT)
            )
        )

        val mid = TimelineOperations.evaluateKeyframesAt(clip, 1_000L)
        assertEquals(1.5f, mid.scale, 0.01f)
        assertEquals(0.25f, mid.opacity, 0.01f)
        assertEquals(75.0f, mid.rotationDegrees, 0.5f)
    }

    @Test
    fun `project document Moshi JSON serialization round-trips all tracks, effects, chroma key, transitions, and text`() {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val adapter = moshi.adapter(ProjectDocument::class.java)

        var doc = ProjectDocument(name = "Pro Roundtrip", aspectRatio = AspectRatioPreset.RATIO_9_16, frameRate = 30)
        val styledClip = sampleClip("styled_1", 9_000L).copy(
            speed = 1.5f,
            preservePitch = true,
            effects = ClipEffects(brightness = 0.2f, contrast = 0.15f, vignette = 0.4f, filterPreset = FilterPreset.CINEMATIC),
            transitionIn = ClipTransition(TransitionType.DISSOLVE, 650L),
            chromaKey = ChromaKeyConfig(enabled = true, similarity = 0.42f, spillReduction = 0.6f)
        )
        doc = TimelineOperations.addClipToTrack(doc, TrackType.MAIN_VIDEO, styledClip)
        doc = TimelineOperations.addTextLayer(doc, TextLayer(text = "नमस्ते NovaCut", startMs = 500L, endMs = 3_500L))

        val json = adapter.toJson(doc)
        val restored = adapter.fromJson(json)

        assertNotNull(restored)
        assertEquals(9, restored!!.tracks.size)
        assertEquals("Pro Roundtrip", restored.name)
        val restoredClip = restored.findClipById("styled_1")?.second
        assertNotNull(restoredClip)
        assertEquals(1.5f, restoredClip!!.speed, 0.001f)
        assertEquals(FilterPreset.CINEMATIC, restoredClip.effects.filterPreset)
        assertEquals(TransitionType.DISSOLVE, restoredClip.transitionIn.type)
        assertTrue(restoredClip.chromaKey.enabled)
        assertEquals("नमस्ते NovaCut", restored.textLayers.first().text)
    }

    @Test
    fun `undo and redo preserve full project snapshots including effects and text layers`() {
        val undoRedo = UndoRedoManager()
        val initial = ProjectDocument(name = "Undo Test")
        undoRedo.recordState(initial)

        val step1 = TimelineOperations.addClipToTrack(initial, TrackType.MAIN_VIDEO, sampleClip("u1", 5_000L))
        undoRedo.recordState(step1)

        val step2 = TimelineOperations.updateClip(step1, "u1") {
            it.copy(effects = ClipEffects(brightness = 0.25f, filterPreset = FilterPreset.CINEMATIC))
        }
        undoRedo.recordState(step2)

        val step3 = TimelineOperations.addTextLayer(step2, TextLayer(text = "Intro Title", startMs = 0L, endMs = 2_500L))

        val undone1 = undoRedo.undo(step3)
        assertNotNull(undone1)
        assertEquals(0, undone1!!.textLayers.size)
        assertEquals(FilterPreset.CINEMATIC, undone1.findClipById("u1")?.second?.effects?.filterPreset)

        val redone1 = undoRedo.redo(undone1)
        assertNotNull(redone1)
        assertEquals(1, redone1!!.textLayers.size)
    }

    @Test
    fun `locked track prevents clip deletion and mutations`() {
        var doc = ProjectDocument(name = "Lock Test")
        doc = TimelineOperations.addClipToTrack(doc, TrackType.MAIN_VIDEO, sampleClip("lock_c1", 4_000L))
        val mainTrackId = doc.tracks.first { it.type == TrackType.MAIN_VIDEO }.id
        doc = TimelineOperations.toggleTrackLock(doc, mainTrackId)

        val afterDeleteAttempt = TimelineOperations.deleteClip(doc, "lock_c1")
        assertEquals(1, afterDeleteAttempt.tracks.first { it.id == mainTrackId }.clips.size)
    }

    @Test
    fun `export settings calculate accurate dimensions, estimated MP4 size, and Hindi localization`() {
        val portrait1080 = ExportSettings(ExportResolution.RES_1080P, fps = 30, ExportBitrateMode.MEDIUM)
        val (w916, h916) = portrait1080.targetDimensions(AspectRatioPreset.RATIO_9_16, 1080, 1920)
        assertEquals(1080, w916)
        assertEquals(1920, h916)

        val (w169, h169) = portrait1080.targetDimensions(AspectRatioPreset.RATIO_16_9, 1920, 1080)
        assertEquals(1920, w169)
        assertEquals(1080, h169)

        val est10Sec = portrait1080.estimateSizeBytes(10_000L)
        assertTrue(est10Sec in 9_000_000L..12_000_000L)
        assertFalse(TimeFormatters.formatFileSize(est10Sec).isBlank())
        assertEquals("00:01.15", TimeFormatters.formatTimecode(1_500L, 30))

        val hi = LocalizedStrings.forLanguage(AppLanguage.HINDI)
        val en = LocalizedStrings.forLanguage(AppLanguage.ENGLISH)
        assertEquals("नया प्रोजेक्ट", hi.newProject)
        assertEquals("New Project", en.newProject)
    }
}
