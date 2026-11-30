package com.example.novacut.ui.components

import android.net.Uri
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.novacut.captions.NovaCutFonts
import com.example.novacut.core.TimeFormatters
import com.example.novacut.domain.ClipEffects
import com.example.novacut.domain.FilterPreset
import com.example.novacut.domain.MediaClip
import com.example.novacut.domain.MediaType
import com.example.novacut.domain.ProjectDocument
import com.example.novacut.domain.SubtitleStylePreset
import com.example.novacut.domain.TextAlignmentMode
import com.example.novacut.domain.TextAnimationPreset
import com.example.novacut.domain.TextLayer
import com.example.novacut.domain.TimelineOperations
import com.example.novacut.domain.TrackType
import com.example.novacut.domain.TransitionType
import com.example.novacut.media.PreviewPlaybackState
import com.example.novacut.media.VideoPreviewController
import com.example.novacut.settings.PreviewQuality
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.JetBrainsMonoFamily
import kotlin.math.roundToInt

@UnstableApi
@Composable
fun VideoPreviewSurface(
    project: ProjectDocument,
    playback: PreviewPlaybackState,
    previewController: VideoPreviewController,
    beforeAfterCompare: Boolean,
    isFullscreen: Boolean,
    previewQuality: PreviewQuality,
    onTogglePlay: () -> Unit,
    onStepFrame: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onToggleBeforeAfter: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onCyclePreviewQuality: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mainTrack = project.tracks.firstOrNull { it.type == TrackType.MAIN_VIDEO }
    val activeClip = remember(project, playback.playheadMs) {
        mainTrack?.clips?.firstOrNull { playback.playheadMs in it.timelineStartMs..it.timelineEndMs }
            ?: mainTrack?.clips?.firstOrNull()
    }
    val activeTextLayers = remember(project.textLayers, playback.playheadMs) {
        project.textLayers.filter { playback.playheadMs in it.startMs..it.endMs }
    }

    val canvasRatio = project.aspectRatio.ratio(project.customAspectWidth, project.customAspectHeight)
        .coerceIn(0.45f, 2.35f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF040408))
    ) {
        // Aspect-ratio video viewport
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(canvasRatio, matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
                    .border(1.dp, GlassBorder, RoundedCornerShape(12.dp))
            ) {
                val boxWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val boxHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

                if (activeClip == null || mainTrack?.isVisible == false) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Movie,
                            contentDescription = null,
                            tint = ElectricViolet.copy(alpha = 0.6f),
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (mainTrack?.isVisible == false) "Main Video track hidden" else "Import video or photo clips to preview",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                } else {
                    val localMs = (playback.playheadMs - activeClip.timelineStartMs).coerceAtLeast(0L)
                    val eval = TimelineOperations.evaluateKeyframesAt(activeClip, localMs)

                    // Evaluate live transition progress for smooth preview feedback
                    val transP = if (activeClip.transitionIn.type != TransitionType.NONE &&
                        activeClip.transitionIn.durationMs > 0L &&
                        localMs < activeClip.transitionIn.durationMs
                    ) {
                        (localMs.toFloat() / activeClip.transitionIn.durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        1f
                    }

                    val transAlpha = when (activeClip.transitionIn.type) {
                        TransitionType.FADE, TransitionType.DISSOLVE -> transP
                        else -> 1f
                    }
                    val transScale = when (activeClip.transitionIn.type) {
                        TransitionType.ZOOM -> 0.5f + 0.5f * transP
                        else -> 1f
                    }
                    val transRot = when (activeClip.transitionIn.type) {
                        TransitionType.ROTATE -> (1f - transP) * 90f
                        else -> 0f
                    }
                    val transShiftX = when (activeClip.transitionIn.type) {
                        TransitionType.SLIDE, TransitionType.PUSH -> (1f - transP) * boxWidthPx * 0.6f
                        else -> 0f
                    }

                    val visualModifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = eval.scale * transScale * if (activeClip.flipHorizontal) -1f else 1f
                            scaleY = eval.scale * transScale * if (activeClip.flipVertical) -1f else 1f
                            rotationZ = eval.rotationDegrees + transRot
                            translationX = (eval.positionX * boxWidthPx * 0.5f) + transShiftX
                            translationY = eval.positionY * boxHeightPx * 0.5f
                            alpha = (eval.opacity * transAlpha).coerceIn(0f, 1f)
                        }

                    if (activeClip.mediaType == MediaType.IMAGE || activeClip.isFreezeFrame) {
                        AsyncImage(
                            model = Uri.parse(activeClip.uriString),
                            contentDescription = activeClip.displayName,
                            contentScale = ContentScale.Fit,
                            colorFilter = if (!beforeAfterCompare && !activeClip.effects.isIdentity()) {
                                ColorFilter.colorMatrix(buildPreviewColorMatrix(activeClip.effects))
                            } else null,
                            modifier = visualModifier
                        )
                    } else {
                        // Real Media3 ExoPlayer Surface
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    useController = false
                                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    player = previewController.getOrCreatePlayer(previewQuality)
                                }
                            },
                            update = { view ->
                                val expected = previewController.getOrCreatePlayer(previewQuality)
                                if (view.player !== expected) {
                                    view.player = expected
                                }
                            },
                            modifier = visualModifier
                        )

                        // Live tint/grade visual feedback scrim when Effects are applied & not in Before mode
                        if (!beforeAfterCompare && !activeClip.effects.isIdentity()) {
                            val tintOverlay = computePreviewGradeTint(activeClip.effects)
                            if (tintOverlay.alpha > 0.005f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(tintOverlay)
                                )
                            }
                        }
                    }

                    // Active Text & Caption Overlays
                    activeTextLayers.forEach { layer ->
                        LiveTextOverlayItem(
                            layer = layer,
                            playheadMs = playback.playheadMs,
                            containerWidthPx = boxWidthPx,
                            containerHeightPx = boxHeightPx
                        )
                    }

                    // Before/After badge
                    if (beforeAfterCompare) {
                        Surface(
                            color = ElectricBlue.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = "ORIGINAL (BEFORE)",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.Black,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (activeClip.chromaKey.enabled) {
                        Surface(
                            color = Color(0xCC16A34A),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = "GPU CHROMA KEY ON",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }

        // Precision Transport Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Live timecode
            Text(
                text = "${TimeFormatters.formatTimecode(playback.playheadMs, project.frameRate)} / ${TimeFormatters.formatTimecode(project.totalDurationMs, project.frameRate)}",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = ElectricBlue,
                modifier = Modifier.testTag("preview_timecode")
            )

            // Frame step + Play/Pause
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onStepFrame(-1) },
                    modifier = Modifier.testTag("step_prev_frame_btn")
                ) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous frame", tint = Color.White)
                }

                Surface(
                    onClick = onTogglePlay,
                    shape = CircleShape,
                    color = ElectricViolet,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("preview_play_pause_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (playback.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (playback.isPlaying) "Pause" else "Play",
                            tint = Color.White
                        )
                    }
                }

                IconButton(
                    onClick = { onStepFrame(1) },
                    modifier = Modifier.testTag("step_next_frame_btn")
                ) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next frame", tint = Color.White)
                }
            }

            // Mute, Before/After, Quality, Fullscreen
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = onCyclePreviewQuality,
                    shape = RoundedCornerShape(8.dp),
                    color = CharcoalElevated,
                    border = BorderStroke(1.dp, GlassBorder)
                ) {
                    Text(
                        text = "${previewQuality.maxHeight}p",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
                IconButton(
                    onClick = onToggleBeforeAfter,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Compare,
                        contentDescription = "Before/After compare",
                        tint = if (beforeAfterCompare) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onToggleMute,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = if (playback.isMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                        contentDescription = "Mute toggle",
                        tint = if (playback.isMuted) MaterialTheme.colorScheme.error else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onToggleFullscreen,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                        contentDescription = "Fullscreen preview",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveTextOverlayItem(
    layer: TextLayer,
    playheadMs: Long,
    containerWidthPx: Float,
    containerHeightPx: Float
) {
    val progress = ((playheadMs - layer.startMs).toFloat() / layer.durationMs.toFloat()).coerceIn(0f, 1f)
    val animAlpha = when (layer.animation) {
        TextAnimationPreset.FADE_IN, TextAnimationPreset.CINEMA_REVEAL -> (progress / 0.25f).coerceIn(0f, 1f)
        else -> 1f
    }
    val animScale = when (layer.animation) {
        TextAnimationPreset.POP_SCALE -> 0.7f + 0.3f * (progress / 0.2f).coerceIn(0f, 1f)
        else -> 1f
    }
    val visibleText = if (layer.animation == TextAnimationPreset.TYPEWRITER) {
        val count = (layer.text.length * (progress / 0.65f).coerceIn(0.05f, 1f)).toInt()
        layer.text.take(count.coerceAtLeast(1))
    } else layer.text

    val fontRes = NovaCutFonts.options.firstOrNull { it.id == layer.fontId }?.fontResId
    val fontFamily = remember(fontRes) {
        fontRes?.let { FontFamily(Font(it)) } ?: FontFamily.SansSerif
    }

    val bg = when (layer.subtitleStyle) {
        SubtitleStylePreset.BROADCAST_BOX -> Color(0xD90B0B14)
        SubtitleStylePreset.DOCUMENTARY -> Color(0xCC111827)
        else -> Color(layer.backgroundColorArgb.toInt())
    }

    val xOff = ((layer.positionX - 0.5f) * containerWidthPx * 0.78f).roundToInt()
    val yOff = ((layer.positionY - 0.5f) * containerHeightPx * 0.78f).roundToInt()

    Box(
        modifier = Modifier
            .fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(8.dp),
            border = if (layer.subtitleStyle == SubtitleStylePreset.NEON_OUTLINE || layer.outlineWidth > 0.5f) {
                BorderStroke(
                    width = 1.5.dp,
                    color = if (layer.subtitleStyle == SubtitleStylePreset.NEON_OUTLINE) ElectricBlue else Color(layer.outlineColorArgb.toInt())
                )
            } else null,
            modifier = Modifier
                .offset { IntOffset(xOff, yOff) }
                .graphicsLayer {
                    rotationZ = layer.rotationDegrees
                    scaleX = animScale
                    scaleY = animScale
                    alpha = (layer.opacity * animAlpha).coerceIn(0f, 1f)
                }
        ) {
            Text(
                text = visibleText,
                fontFamily = fontFamily,
                fontSize = (layer.fontSizeSp * 0.62f).coerceIn(11f, 32f).sp,
                color = Color(layer.textColorArgb.toInt()),
                textAlign = when (layer.alignment) {
                    TextAlignmentMode.LEFT -> TextAlign.Start
                    TextAlignmentMode.CENTER -> TextAlign.Center
                    TextAlignmentMode.RIGHT -> TextAlign.End
                },
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

private fun buildPreviewColorMatrix(effects: ClipEffects): ColorMatrix {
    val cm = ColorMatrix()
    val sat = (1f + effects.saturation).coerceIn(0f, 2f)
    if (effects.filterPreset == FilterPreset.GRAYSCALE || effects.filterPreset == FilterPreset.BLACK_AND_WHITE) {
        cm.setToSaturation(1f - effects.filterIntensity)
    } else {
        cm.setToSaturation(sat)
    }
    return cm
}

private fun computePreviewGradeTint(effects: ClipEffects): Color {
    val intensity = effects.filterIntensity.coerceIn(0f, 1f)
    return when (effects.filterPreset) {
        FilterPreset.SEPIA -> Color(0xFF704214).copy(alpha = 0.25f * intensity)
        FilterPreset.VINTAGE -> Color(0xFF8B6B3D).copy(alpha = 0.22f * intensity)
        FilterPreset.CINEMATIC -> Color(0xFF0E3A53).copy(alpha = 0.22f * intensity)
        FilterPreset.WARM -> Color(0xFFF59E0B).copy(alpha = 0.16f * intensity)
        FilterPreset.COOL -> Color(0xFF38BDF8).copy(alpha = 0.16f * intensity)
        FilterPreset.GRAYSCALE, FilterPreset.BLACK_AND_WHITE -> Color(0xFF1F2937).copy(alpha = 0.30f * intensity)
        FilterPreset.NONE -> when {
            effects.brightness > 0.05f -> Color.White.copy(alpha = (effects.brightness * 0.28f).coerceAtMost(0.35f))
            effects.brightness < -0.05f -> Color.Black.copy(alpha = (-effects.brightness * 0.4f).coerceAtMost(0.55f))
            effects.temperature > 0.05f -> Color(0xFFF59E0B).copy(alpha = effects.temperature * 0.16f)
            effects.temperature < -0.05f -> Color(0xFF38BDF8).copy(alpha = -effects.temperature * 0.16f)
            else -> Color.Transparent
        }
    }
}
