package com.example.novacut.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.novacut.core.TimeFormatters
import com.example.novacut.domain.MediaClip
import com.example.novacut.domain.ProjectDocument
import com.example.novacut.domain.TextLayer
import com.example.novacut.domain.TimelineTrack
import com.example.novacut.domain.TrackType
import com.example.ui.theme.CharcoalCard
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.CharcoalPanel
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusError
import com.example.ui.theme.TrackAudioColor
import com.example.ui.theme.TrackCaptionColor
import com.example.ui.theme.TrackImageColor
import com.example.ui.theme.TrackOverlayColor
import com.example.ui.theme.TrackTextColor
import com.example.ui.theme.TrackVideoColor
import com.example.ui.theme.TrackVoiceColor

@Composable
fun MultiTrackTimeline(
    project: ProjectDocument,
    playheadMs: Long,
    selectedClipId: String?,
    selectedTextLayerId: String?,
    zoomScale: Float,
    magneticSnapEnabled: Boolean,
    onSeek: (Long) -> Unit,
    onSelectClip: (String) -> Unit,
    onSelectTextLayer: (String) -> Unit,
    onZoomChange: (Float) -> Unit,
    onToggleSnap: () -> Unit,
    onToggleTrackVisibility: (String) -> Unit,
    onToggleTrackMute: (String) -> Unit,
    onToggleTrackLock: (String) -> Unit,
    onAddVisualMedia: () -> Unit,
    onAddAudioMedia: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAllTracks by remember { mutableStateOf(false) }
    val horizontalScroll = rememberScrollState()
    val verticalScroll = rememberScrollState()

    val dpPerSecond = (44f * zoomScale).coerceIn(18f, 180f)
    val totalSeconds = ((project.totalDurationMs.coerceAtLeast(10_000L) + 6_000L) / 1000f)
    val timelineWidthDp: Dp = (totalSeconds * dpPerSecond).dp.coerceAtLeast(360.dp)
    val headerWidth = 98.dp
    val density = LocalDensity.current

    // Show active tracks plus core tracks by default; toggle shows all 9 tracks explicitly
    val visibleTracks = remember(project, showAllTracks) {
        if (showAllTracks) {
            project.tracks
        } else {
            project.tracks.filter { track ->
                track.type == TrackType.MAIN_VIDEO ||
                    track.type == TrackType.MAIN_AUDIO ||
                    track.type == TrackType.TEXT ||
                    track.clips.isNotEmpty() ||
                    (track.type == TrackType.CAPTIONS && project.textLayers.any { it.trackType == TrackType.CAPTIONS })
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(CharcoalPanel)
    ) {
        // Timeline Control Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CharcoalCard)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    onClick = onAddVisualMedia,
                    shape = RoundedCornerShape(8.dp),
                    color = ElectricViolet,
                    modifier = Modifier.testTag("timeline_add_media_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Add video or photo", tint = Color.White, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("Media", style = MaterialTheme.typography.labelMedium, color = Color.White)
                    }
                }
                Surface(
                    onClick = onAddAudioMedia,
                    shape = RoundedCornerShape(8.dp),
                    color = CharcoalElevated,
                    border = BorderStroke(1.dp, GlassBorder),
                    modifier = Modifier.testTag("timeline_add_audio_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.AudioFile, contentDescription = "Add audio", tint = ElectricBlue, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("Audio", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
                    }
                }
                Surface(
                    onClick = { showAllTracks = !showAllTracks },
                    shape = RoundedCornerShape(8.dp),
                    color = if (showAllTracks) ElectricBlue.copy(alpha = 0.2f) else CharcoalElevated,
                    border = BorderStroke(1.dp, GlassBorder)
                ) {
                    Text(
                        text = if (showAllTracks) "9 Tracks" else "All 9",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (showAllTracks) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onToggleSnap,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.GpsFixed,
                        contentDescription = "Magnetic snapping",
                        tint = if (magneticSnapEnabled) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { onZoomChange((zoomScale - 0.3f).coerceAtLeast(0.4f)) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = "${(zoomScale * 100).toInt()}%",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(
                    onClick = { onZoomChange((zoomScale + 0.3f).coerceAtMost(4f)) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Scrollable Multi-Track Grid + Time Ruler + Playhead
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            // Left Fixed Track Headers Column
            Column(
                modifier = Modifier
                    .width(headerWidth)
                    .fillMaxHeight()
                    .background(CharcoalCard)
                    .verticalScroll(verticalScroll)
            ) {
                // Ruler corner spacer
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .background(Color(0xFF0C0D16)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("TRACKS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                visibleTracks.forEach { track ->
                    TrackHeaderCell(
                        track = track,
                        onToggleVisibility = { onToggleTrackVisibility(track.id) },
                        onToggleMute = { onToggleTrackMute(track.id) },
                        onToggleLock = { onToggleTrackLock(track.id) }
                    )
                }
            }

            // Right Horizontally & Vertically Scrollable Lanes + Playhead
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalScroll(horizontalScroll)
            ) {
                Column(
                    modifier = Modifier
                        .width(timelineWidthDp)
                        .verticalScroll(verticalScroll)
                ) {
                    // Interactive Time Ruler
                    val dpPerSecPx = with(density) { dpPerSecond.dp.toPx() }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .background(Color(0xFF0C0D16))
                            .pointerInput(dpPerSecPx, project.totalDurationMs) {
                                detectTapGestures { offset ->
                                    val targetMs = ((offset.x / dpPerSecPx) * 1000f).toLong()
                                        .coerceIn(0L, project.totalDurationMs.coerceAtLeast(1000L))
                                    onSeek(targetMs)
                                }
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stepSec = if (dpPerSecond < 30f) 5 else if (dpPerSecond < 60f) 2 else 1
                            val maxSec = totalSeconds.toInt()
                            for (s in 0..maxSec) {
                                val x = s * dpPerSecPx
                                val isMajor = s % stepSec == 0
                                drawLine(
                                    color = if (isMajor) Color(0xFF6B728E) else Color(0xFF2B2F45),
                                    start = Offset(x, if (isMajor) 4f else 12f),
                                    end = Offset(x, size.height),
                                    strokeWidth = if (isMajor) 2f else 1f
                                )
                            }
                        }
                        val stepSec = if (dpPerSecond < 30f) 5 else if (dpPerSecond < 60f) 2 else 1
                        for (s in 0..totalSeconds.toInt() step stepSec) {
                            Text(
                                text = "${s}s",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                color = Color(0xFFA0A7C2),
                                modifier = Modifier
                                    .offset(x = (s * dpPerSecond + 3f).dp, y = 2.dp)
                            )
                        }
                    }

                    // Track Lanes
                    visibleTracks.forEach { track ->
                        TrackLaneRow(
                            track = track,
                            textLayers = if (track.type == TrackType.TEXT || track.type == TrackType.CAPTIONS) {
                                project.textLayers.filter { it.trackType == track.type }
                            } else emptyList(),
                            dpPerSecond = dpPerSecond,
                            selectedClipId = selectedClipId,
                            selectedTextLayerId = selectedTextLayerId,
                            onSelectClip = onSelectClip,
                            onSelectTextLayer = onSelectTextLayer
                        )
                    }
                }

                // Live Playhead Vertical Indicator Line
                val playheadX = ((playheadMs / 1000f) * dpPerSecond).dp
                Box(
                    modifier = Modifier
                        .offset(x = playheadX)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(ElectricBlue)
                )
            }
        }
    }
}

@Composable
private fun TrackHeaderCell(
    track: TimelineTrack,
    onToggleVisibility: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleLock: () -> Unit
) {
    val accent = trackAccentColor(track.type)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .border(0.5.dp, GlassBorder.copy(alpha = 0.5f))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(accent)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = track.name,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (track.type.isVisual || track.type.isText) {
                Icon(
                    imageVector = if (track.isVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                    contentDescription = "Toggle visibility",
                    tint = if (track.isVisible) Color(0xFFA0A7C2) else StatusError,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = onToggleVisibility)
                        .padding(1.dp)
                )
            }
            if (track.type.isAudio) {
                Icon(
                    imageVector = if (track.isMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                    contentDescription = "Toggle mute",
                    tint = if (track.isMuted) StatusError else Color(0xFFA0A7C2),
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = onToggleMute)
                        .padding(1.dp)
                )
            }
            Icon(
                imageVector = if (track.isLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                contentDescription = "Toggle lock",
                tint = if (track.isLocked) ElectricBlue else Color(0xFF6B728E),
                modifier = Modifier
                    .size(18.dp)
                    .clickable(onClick = onToggleLock)
                    .padding(1.dp)
            )
        }
    }
}

@Composable
private fun TrackLaneRow(
    track: TimelineTrack,
    textLayers: List<TextLayer>,
    dpPerSecond: Float,
    selectedClipId: String?,
    selectedTextLayerId: String?,
    onSelectClip: (String) -> Unit,
    onSelectTextLayer: (String) -> Unit
) {
    val accent = trackAccentColor(track.type)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(if (track.isLocked) Color(0xFF0C0C14) else Color(0xFF10111B))
            .border(0.5.dp, GlassBorder.copy(alpha = 0.35f))
    ) {
        // Media clips
        track.clips.forEach { clip ->
            val leftDp = ((clip.timelineStartMs / 1000f) * dpPerSecond).dp
            val widthDp = ((clip.effectiveDurationMs / 1000f) * dpPerSecond).dp.coerceAtLeast(38.dp)
            val isSelected = clip.id == selectedClipId

            TimelineClipBlock(
                clip = clip,
                accent = accent,
                isSelected = isSelected,
                modifier = Modifier
                    .offset(x = leftDp, y = 4.dp)
                    .width(widthDp)
                    .height(46.dp)
                    .clickable { onSelectClip(clip.id) }
                    .testTag("timeline_clip_${clip.id}")
            )
        }

        // Text & Caption layer blocks
        textLayers.forEach { layer ->
            val leftDp = ((layer.startMs / 1000f) * dpPerSecond).dp
            val widthDp = ((layer.durationMs / 1000f) * dpPerSecond).dp.coerceAtLeast(48.dp)
            val isSelected = layer.id == selectedTextLayerId

            Surface(
                color = accent.copy(alpha = if (isSelected) 0.55f else 0.30f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) ElectricBlue else accent),
                modifier = Modifier
                    .offset(x = leftDp, y = 6.dp)
                    .width(widthDp)
                    .height(42.dp)
                    .clickable { onSelectTextLayer(layer.id) }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = layer.text,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = TimeFormatters.formatDurationShort(layer.durationMs),
                        fontSize = 9.sp,
                        fontFamily = JetBrainsMonoFamily,
                        color = Color(0xFFD6DEFF)
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineClipBlock(
    clip: MediaClip,
    accent: Color,
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (clip.isMissingFile) StatusError.copy(alpha = 0.25f) else accent.copy(alpha = if (isSelected) 0.48f else 0.28f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = when {
                clip.isMissingFile -> StatusError
                isSelected -> ElectricBlue
                else -> accent.copy(alpha = 0.8f)
            }
        ),
        modifier = modifier
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Audio waveform bars rendered underneath clip title
            if (clip.waveformPeaks.isNotEmpty()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 3.dp, vertical = 2.dp)
                ) {
                    val count = clip.waveformPeaks.size
                    val barW = (size.width / count).coerceAtLeast(1.5f)
                    clip.waveformPeaks.forEachIndexed { idx, amp ->
                        val h = (size.height * amp.coerceIn(0.1f, 1f))
                        val x = idx * barW
                        drawLine(
                            color = Color.White.copy(alpha = 0.45f),
                            start = Offset(x, size.height),
                            end = Offset(x, size.height - h),
                            strokeWidth = (barW * 0.65f).coerceAtLeast(1f)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (clip.isMissingFile) {
                        Icon(Icons.Filled.Warning, contentDescription = "Missing media", tint = StatusError, modifier = Modifier.size(12.dp))
                    }
                    Text(
                        text = clip.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = TimeFormatters.formatDurationShort(clip.effectiveDurationMs),
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        color = Color(0xFFE2E8F0)
                    )
                    if (clip.speed != 1f) {
                        Text(
                            text = "${clip.speed}x",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 9.sp,
                            color = ElectricBlue
                        )
                    }
                    if (clip.keyframes.isNotEmpty()) {
                        Text(
                            text = "◆${clip.keyframes.size}",
                            fontSize = 9.sp,
                            color = Color(0xFFFBBF24)
                        )
                    }
                }
            }
        }
    }
}

private fun trackAccentColor(type: TrackType): Color = when (type) {
    TrackType.MAIN_VIDEO -> TrackVideoColor
    TrackType.ADDITIONAL_VIDEO -> ElectricViolet
    TrackType.OVERLAY -> TrackOverlayColor
    TrackType.IMAGES -> TrackImageColor
    TrackType.TEXT -> TrackTextColor
    TrackType.MAIN_AUDIO -> TrackAudioColor
    TrackType.ADDITIONAL_AUDIO -> Color(0xFF10B981)
    TrackType.VOICEOVER -> TrackVoiceColor
    TrackType.CAPTIONS -> TrackCaptionColor
}
