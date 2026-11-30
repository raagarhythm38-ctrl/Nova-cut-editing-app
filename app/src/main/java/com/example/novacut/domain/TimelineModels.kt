package com.example.novacut.domain

import com.squareup.moshi.JsonClass
import java.util.UUID

enum class AspectRatioPreset(
    val label: String,
    val widthRatio: Float,
    val heightRatio: Float
) {
    RATIO_9_16("9:16", 9f, 16f),
    RATIO_16_9("16:9", 16f, 9f),
    RATIO_1_1("1:1", 1f, 1f),
    RATIO_4_5("4:5", 4f, 5f),
    CUSTOM("Custom", 16f, 9f);

    fun ratio(customW: Int = 1920, customH: Int = 1080): Float {
        return if (this == CUSTOM && customW > 0 && customH > 0) {
            customW.toFloat() / customH.toFloat()
        } else {
            widthRatio / heightRatio
        }
    }
}

enum class TrackType(
    val displayName: String,
    val isVisual: Boolean,
    val isAudio: Boolean,
    val isText: Boolean
) {
    MAIN_VIDEO("Main Video", true, true, false),
    ADDITIONAL_VIDEO("Video 2", true, true, false),
    OVERLAY("Overlay", true, false, false),
    IMAGES("Images", true, false, false),
    TEXT("Text", false, false, true),
    MAIN_AUDIO("Main Audio", false, true, false),
    ADDITIONAL_AUDIO("Music / SFX", false, true, false),
    VOICEOVER("Voiceover", false, true, false),
    CAPTIONS("Captions", false, false, true)
}

enum class MediaType {
    VIDEO, IMAGE, AUDIO
}

enum class FilterPreset(val label: String) {
    NONE("Original"),
    GRAYSCALE("Grayscale"),
    SEPIA("Sepia"),
    VINTAGE("Vintage"),
    CINEMATIC("Cinematic"),
    WARM("Warm"),
    COOL("Cool"),
    BLACK_AND_WHITE("B&W High")
}

enum class TransitionType(
    val label: String,
    val exportSupported: Boolean
) {
    NONE("None", true),
    FADE("Fade", true),
    DISSOLVE("Dissolve", true),
    SLIDE("Slide", true),
    ZOOM("Zoom", true),
    WIPE("Wipe", true),
    PUSH("Push", true),
    BLUR("Blur", true),
    ROTATE("Rotate", true)
}

enum class KeyframeProperty(val label: String) {
    POSITION_X("Position X"),
    POSITION_Y("Position Y"),
    SCALE("Scale"),
    ROTATION("Rotation"),
    OPACITY("Opacity"),
    VOLUME("Volume"),
    EFFECT_INTENSITY("Effect Intensity")
}

enum class EasingType(val label: String) {
    LINEAR("Linear"),
    EASE_IN("Ease In"),
    EASE_OUT("Ease Out")
}

enum class TextAnimationPreset(val label: String) {
    NONE("Static"),
    FADE_IN("Fade In"),
    SLIDE_UP("Slide Up"),
    POP_SCALE("Pop Scale"),
    TYPEWRITER("Typewriter"),
    CINEMA_REVEAL("Cinema Reveal")
}

enum class SubtitleStylePreset(val label: String) {
    MINIMAL("Minimal"),
    BROADCAST_BOX("Broadcast Box"),
    KINETIC_BOLD("Kinetic Bold"),
    NEON_OUTLINE("Neon Outline"),
    DOCUMENTARY("Documentary")
}

enum class TextAlignmentMode(val label: String) {
    LEFT("Left"),
    CENTER("Center"),
    RIGHT("Right")
}

@JsonClass(generateAdapter = true)
data class ClipEffects(
    val brightness: Float = 0f,        // -1.0 to 1.0
    val contrast: Float = 0f,          // -1.0 to 1.0
    val saturation: Float = 0f,        // -1.0 to 1.0
    val exposure: Float = 0f,          // -1.0 to 1.0
    val temperature: Float = 0f,       // -1.0 (cool) to 1.0 (warm)
    val tint: Float = 0f,              // -1.0 (green) to 1.0 (magenta)
    val sharpen: Float = 0f,           // 0.0 to 1.0
    val blur: Float = 0f,              // 0.0 to 1.0
    val vignette: Float = 0f,          // 0.0 to 1.0
    val filterPreset: FilterPreset = FilterPreset.NONE,
    val filterIntensity: Float = 1f    // 0.0 to 1.0
) {
    fun isIdentity(): Boolean =
        brightness == 0f && contrast == 0f && saturation == 0f &&
            exposure == 0f && temperature == 0f && tint == 0f &&
            sharpen == 0f && blur == 0f && vignette == 0f &&
            (filterPreset == FilterPreset.NONE || filterIntensity <= 0.001f)
}

@JsonClass(generateAdapter = true)
data class ClipTransition(
    val type: TransitionType = TransitionType.NONE,
    val durationMs: Long = 500L
)

@JsonClass(generateAdapter = true)
data class ClipKeyframe(
    val id: String = UUID.randomUUID().toString(),
    val timeOffsetMs: Long,
    val property: KeyframeProperty,
    val value: Float,
    val easing: EasingType = EasingType.LINEAR
)

@JsonClass(generateAdapter = true)
data class ChromaKeyConfig(
    val enabled: Boolean = false,
    val keyColorArgb: Long = 0xFF00D647L, // Standard chroma green
    val similarity: Float = 0.35f,        // 0.05 to 0.90
    val edgeSoftness: Float = 0.12f,      // 0.0 to 0.50
    val spillReduction: Float = 0.40f,    // 0.0 to 1.0
    val backgroundUri: String? = null,
    val backgroundMediaType: MediaType? = null
)

@JsonClass(generateAdapter = true)
data class MediaClip(
    val id: String = UUID.randomUUID().toString(),
    val uriString: String,
    val displayName: String,
    val mediaType: MediaType,
    val sourceDurationMs: Long,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = sourceDurationMs,
    val timelineStartMs: Long = 0L,
    val speed: Float = 1f,               // 0.25x to 4.0x
    val preservePitch: Boolean = true,
    val volume: Float = 1f,              // 0.0 to 2.0
    val isMuted: Boolean = false,
    val fadeInMs: Long = 0L,
    val fadeOutMs: Long = 0L,
    val rotationDegrees: Float = 0f,     // 0..360
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val positionX: Float = 0f,           // Normalized -1..1
    val positionY: Float = 0f,           // Normalized -1..1
    val cropLeft: Float = 0f,            // 0..0.45
    val cropRight: Float = 0f,           // 0..0.45
    val cropTop: Float = 0f,             // 0..0.45
    val cropBottom: Float = 0f,          // 0..0.45
    val opacity: Float = 1f,             // 0..1
    val isFreezeFrame: Boolean = false,
    val freezeFramePositionMs: Long = 0L,
    val effects: ClipEffects = ClipEffects(),
    val transitionIn: ClipTransition = ClipTransition(),
    val keyframes: List<ClipKeyframe> = emptyList(),
    val chromaKey: ChromaKeyConfig = ChromaKeyConfig(),
    val waveformPeaks: List<Float> = emptyList(),
    val width: Int = 1920,
    val height: Int = 1080,
    val fileSizeBytes: Long = 0L,
    val isMissingFile: Boolean = false
) {
    val trimmedSourceDurationMs: Long
        get() = (trimEndMs - trimStartMs).coerceAtLeast(100L)

    val effectiveDurationMs: Long
        get() = if (isFreezeFrame || mediaType == MediaType.IMAGE) {
            trimmedSourceDurationMs
        } else {
            (trimmedSourceDurationMs / speed.coerceIn(0.25f, 4f)).toLong().coerceAtLeast(100L)
        }

    val timelineEndMs: Long
        get() = timelineStartMs + effectiveDurationMs
}

@JsonClass(generateAdapter = true)
data class TextLayer(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val trackType: TrackType = TrackType.TEXT,
    val startMs: Long = 0L,
    val endMs: Long = 3000L,
    val fontId: String = "space_grotesk",
    val fontSizeSp: Float = 28f,
    val textColorArgb: Long = 0xFFFFFFFFL,
    val backgroundColorArgb: Long = 0x80000000L,
    val outlineColorArgb: Long = 0xFF000000L,
    val outlineWidth: Float = 2f,
    val shadowEnabled: Boolean = true,
    val alignment: TextAlignmentMode = TextAlignmentMode.CENTER,
    val positionX: Float = 0.5f,          // 0..1 normalized canvas
    val positionY: Float = 0.80f,         // 0..1 normalized canvas
    val rotationDegrees: Float = 0f,
    val opacity: Float = 1f,
    val animation: TextAnimationPreset = TextAnimationPreset.FADE_IN,
    val subtitleStyle: SubtitleStylePreset = SubtitleStylePreset.MINIMAL
) {
    val durationMs: Long
        get() = (endMs - startMs).coerceAtLeast(200L)
}

@JsonClass(generateAdapter = true)
data class TimelineTrack(
    val id: String = UUID.randomUUID().toString(),
    val type: TrackType,
    val name: String = type.displayName,
    val isVisible: Boolean = true,
    val isMuted: Boolean = false,
    val isLocked: Boolean = false,
    val volume: Float = 1f,
    val clips: List<MediaClip> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ProjectDocument(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val aspectRatio: AspectRatioPreset = AspectRatioPreset.RATIO_16_9,
    val customAspectWidth: Int = 1920,
    val customAspectHeight: Int = 1080,
    val frameRate: Int = 30,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDraft: Boolean = true,
    val tracks: List<TimelineTrack> = defaultTracks(),
    val textLayers: List<TextLayer> = emptyList(),
    val masterVolume: Float = 1f,
    val videoMasterVolume: Float = 1f,
    val audioMasterVolume: Float = 1f
) {
    val totalDurationMs: Long
        get() {
            val clipMax = tracks.flatMap { it.clips }.maxOfOrNull { it.timelineEndMs } ?: 0L
            val textMax = textLayers.maxOfOrNull { it.endMs } ?: 0L
            return maxOf(clipMax, textMax)
        }

    val totalClipCount: Int
        get() = tracks.sumOf { it.clips.size }

    fun findClipById(clipId: String): Pair<TimelineTrack, MediaClip>? {
        for (track in tracks) {
            val found = track.clips.firstOrNull { it.id == clipId }
            if (found != null) return track to found
        }
        return null
    }

    companion object {
        fun defaultTracks(): List<TimelineTrack> = listOf(
            TimelineTrack(id = "track_main_video", type = TrackType.MAIN_VIDEO),
            TimelineTrack(id = "track_add_video", type = TrackType.ADDITIONAL_VIDEO),
            TimelineTrack(id = "track_overlay", type = TrackType.OVERLAY),
            TimelineTrack(id = "track_images", type = TrackType.IMAGES),
            TimelineTrack(id = "track_text", type = TrackType.TEXT),
            TimelineTrack(id = "track_main_audio", type = TrackType.MAIN_AUDIO),
            TimelineTrack(id = "track_add_audio", type = TrackType.ADDITIONAL_AUDIO),
            TimelineTrack(id = "track_voiceover", type = TrackType.VOICEOVER),
            TimelineTrack(id = "track_captions", type = TrackType.CAPTIONS)
        )
    }
}
