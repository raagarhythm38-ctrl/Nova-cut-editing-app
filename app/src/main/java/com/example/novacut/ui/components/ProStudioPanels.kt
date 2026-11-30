package com.example.novacut.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.novacut.audio.SoundEffectItem
import com.example.novacut.captions.NovaCutFonts
import com.example.novacut.core.TimeFormatters
import com.example.novacut.domain.ChromaKeyConfig
import com.example.novacut.domain.EasingType
import com.example.novacut.domain.KeyframeProperty
import com.example.novacut.domain.MediaClip
import com.example.novacut.domain.ProjectDocument
import com.example.novacut.domain.SubtitleStylePreset
import com.example.novacut.domain.TextAlignmentMode
import com.example.novacut.domain.TextAnimationPreset
import com.example.novacut.domain.TextLayer
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusError
import java.util.Locale

@Composable
fun TextAndCaptionsPanel(
    project: ProjectDocument,
    selectedLayer: TextLayer?,
    isListeningSpeech: Boolean,
    speechPartial: String,
    onAddTitle: () -> Unit,
    onAddSubtitle: () -> Unit,
    onToggleSpeechCaption: () -> Unit,
    onSelectLayer: (String) -> Unit,
    onUpdateLayer: ((TextLayer) -> TextLayer) -> Unit,
    onDeleteLayer: () -> Unit
) {
    val colorSwatches = listOf(
        0xFFFFFFFFL, 0xFF000000L, 0xFF38BDF8L, 0xFF8B5CF6L,
        0xFFFACC15L, 0xFF22C55EL, 0xFFEF4444L, 0xFFF97316L
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { ActionChipButton("Add Title", Icons.Filled.Title, ElectricViolet, "tool_add_title_btn", onAddTitle) }
            item { ActionChipButton("Add Caption", Icons.Filled.Subtitles, ElectricBlue, "tool_add_caption_btn", onAddSubtitle) }
            item {
                ActionChipButton(
                    label = if (isListeningSpeech) "Stop Speech" else "Speech Caption",
                    icon = if (isListeningSpeech) Icons.Filled.Stop else Icons.Filled.RecordVoiceOver,
                    bg = if (isListeningSpeech) StatusError else CharcoalElevated,
                    testTag = "tool_speech_caption_btn",
                    onClick = onToggleSpeechCaption
                )
            }
        }

        if (isListeningSpeech && speechPartial.isNotBlank()) {
            Text("Hearing: $speechPartial", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
        }

        // Layer switcher chips
        if (project.textLayers.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(project.textLayers, key = { it.id }) { layer ->
                    FilterChip(
                        selected = selectedLayer?.id == layer.id,
                        onClick = { onSelectLayer(layer.id) },
                        label = { Text(layer.text.take(18), maxLines = 1) }
                    )
                }
            }
        }

        if (selectedLayer == null) {
            Text(
                "Add a title or subtitle layer, or tap an existing text block on the timeline to customize typography, color, shadow, and animation.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = selectedLayer.text,
                onValueChange = { txt -> onUpdateLayer { it.copy(text = txt) } },
                label = { Text("Text Content") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = onDeleteLayer) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete text layer", tint = StatusError)
            }
        }

        // Font selector (bundled Google Fonts)
        Text("Font", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(NovaCutFonts.options) { opt ->
                FilterChip(
                    selected = selectedLayer.fontId == opt.id,
                    onClick = { onUpdateLayer { it.copy(fontId = opt.id) } },
                    label = { Text(opt.displayName, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // Subtitle Style Presets
        Text("Subtitle Style", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(SubtitleStylePreset.entries) { st ->
                FilterChip(
                    selected = selectedLayer.subtitleStyle == st,
                    onClick = { onUpdateLayer { it.copy(subtitleStyle = st) } },
                    label = { Text(st.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // Animation Presets
        Text("Animation", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(TextAnimationPreset.entries) { anim ->
                FilterChip(
                    selected = selectedLayer.animation == anim,
                    onClick = { onUpdateLayer { it.copy(animation = anim) } },
                    label = { Text(anim.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // Color swatches
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Color", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            colorSwatches.forEach { argb ->
                val isCurrent = selectedLayer.textColorArgb == argb
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color(argb.toInt()))
                        .border(if (isCurrent) 2.5.dp else 1.dp, if (isCurrent) ElectricBlue else GlassBorder, CircleShape)
                        .clickable { onUpdateLayer { it.copy(textColorArgb = argb) } }
                )
            }
        }

        // Alignment + Shadow toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextAlignmentMode.entries.forEach { align ->
                    FilterChip(
                        selected = selectedLayer.alignment == align,
                        onClick = { onUpdateLayer { it.copy(alignment = align) } },
                        label = { Text(align.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Shadow", style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.width(4.dp))
                Switch(
                    checked = selectedLayer.shadowEnabled,
                    onCheckedChange = { s -> onUpdateLayer { it.copy(shadowEnabled = s) } }
                )
            }
        }

        PrecisionSliderRow("Font Size", "${selectedLayer.fontSizeSp.toInt()}sp", selectedLayer.fontSizeSp, 14f..64f) { v ->
            onUpdateLayer { it.copy(fontSizeSp = v) }
        }
        PrecisionSliderRow("Outline", "${selectedLayer.outlineWidth.toInt()}px", selectedLayer.outlineWidth, 0f..8f) { v ->
            onUpdateLayer { it.copy(outlineWidth = v) }
        }
        PrecisionSliderRow("Position X", "${(selectedLayer.positionX * 100).toInt()}%", selectedLayer.positionX, 0.1f..0.9f) { v ->
            onUpdateLayer { it.copy(positionX = v) }
        }
        PrecisionSliderRow("Position Y", "${(selectedLayer.positionY * 100).toInt()}%", selectedLayer.positionY, 0.1f..0.92f) { v ->
            onUpdateLayer { it.copy(positionY = v) }
        }
        PrecisionSliderRow("Duration", TimeFormatters.formatDurationShort(selectedLayer.durationMs), selectedLayer.durationMs.toFloat(), 500f..15_000f) { v ->
            onUpdateLayer { it.copy(endMs = it.startMs + v.toLong()) }
        }
        PrecisionSliderRow("Rotation", "${selectedLayer.rotationDegrees.toInt()}°", selectedLayer.rotationDegrees, -45f..45f) { v ->
            onUpdateLayer { it.copy(rotationDegrees = v) }
        }
        PrecisionSliderRow("Opacity", "${(selectedLayer.opacity * 100).toInt()}%", selectedLayer.opacity, 0.1f..1f) { v ->
            onUpdateLayer { it.copy(opacity = v) }
        }
    }
}

@Composable
fun AudioStudioPanel(
    project: ProjectDocument,
    selectedClip: MediaClip?,
    isRecordingVoiceover: Boolean,
    voiceoverAmplitude: Float,
    soundEffects: List<SoundEffectItem>,
    onImportAudio: () -> Unit,
    onToggleVoiceover: () -> Unit,
    onExtractVideoAudio: () -> Unit,
    onAddSoundEffect: (SoundEffectItem) -> Unit,
    onUpdateClip: ((MediaClip) -> MediaClip) -> Unit,
    onUpdateMasterVolumes: (Float, Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { ActionChipButton("Import Music", Icons.Filled.MusicNote, ElectricViolet, "tool_import_audio_btn", onImportAudio) }
            item {
                ActionChipButton(
                    label = if (isRecordingVoiceover) "Stop Voiceover" else "Record Voice",
                    icon = if (isRecordingVoiceover) Icons.Filled.Stop else Icons.Filled.Mic,
                    bg = if (isRecordingVoiceover) StatusError else ElectricBlue,
                    testTag = "tool_voiceover_btn",
                    onClick = onToggleVoiceover
                )
            }
            item { ActionChipButton("Extract Audio", Icons.Filled.AudioFile, CharcoalElevated, "tool_extract_audio_btn", onExtractVideoAudio) }
        }

        if (isRecordingVoiceover) {
            Column {
                Text("Recording Voiceover (AAC 44.1kHz)...", style = MaterialTheme.typography.labelMedium, color = StatusError)
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { voiceoverAmplitude.coerceIn(0.05f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    color = StatusError
                )
            }
        }

        // Sound Effects Library (procedural real WAV SFX)
        Text("Built-in Sound Effects (WAV)", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(soundEffects) { sfx ->
                OutlinedButton(
                    onClick = { onAddSoundEffect(sfx) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(sfx.title, fontSize = 11.sp)
                }
            }
        }

        // Separate Master Video vs Master Audio Volume Mixing
        PrecisionSliderRow("Video Audio Master", "${(project.videoMasterVolume * 100).toInt()}%", project.videoMasterVolume, 0f..2f) { v ->
            onUpdateMasterVolumes(v, project.audioMasterVolume)
        }
        PrecisionSliderRow("Music / Voice Master", "${(project.audioMasterVolume * 100).toInt()}%", project.audioMasterVolume, 0f..2f) { v ->
            onUpdateMasterVolumes(project.videoMasterVolume, v)
        }

        if (selectedClip != null) {
            Text("Selected Clip Audio: ${selectedClip.displayName}", style = MaterialTheme.typography.labelLarge)
            PrecisionSliderRow("Clip Volume", "${(selectedClip.volume * 100).toInt()}%", selectedClip.volume, 0f..2f) { v ->
                onUpdateClip { it.copy(volume = v, isMuted = v < 0.01f) }
            }
            PrecisionSliderRow("Fade In", String.format(Locale.US, "%.1fs", selectedClip.fadeInMs / 1000f), selectedClip.fadeInMs.toFloat(), 0f..4000f) { v ->
                onUpdateClip { it.copy(fadeInMs = v.toLong()) }
            }
            PrecisionSliderRow("Fade Out", String.format(Locale.US, "%.1fs", selectedClip.fadeOutMs / 1000f), selectedClip.fadeOutMs.toFloat(), 0f..4000f) { v ->
                onUpdateClip { it.copy(fadeOutMs = v.toLong()) }
            }
        }
    }
}

@Composable
fun KeyframeStudioPanel(
    clip: MediaClip?,
    playheadMs: Long,
    onAddKeyframe: (KeyframeProperty, Float, EasingType) -> Unit,
    onDeleteKeyframe: (String) -> Unit
) {
    if (clip == null) {
        EmptySelectionNotice("Select a clip on the timeline to animate position, scale, rotation, opacity, volume, or effect intensity with keyframes.")
        return
    }

    var selectedProp by remember { mutableStateOf(KeyframeProperty.SCALE) }
    var selectedEasing by remember { mutableStateOf(EasingType.EASE_OUT) }
    var keyValue by remember(selectedProp) {
        mutableStateOf(
            when (selectedProp) {
                KeyframeProperty.SCALE -> 1.25f
                KeyframeProperty.OPACITY -> 1f
                KeyframeProperty.VOLUME -> 1f
                KeyframeProperty.EFFECT_INTENSITY -> 1f
                else -> 0f
            }
        )
    }

    val range = when (selectedProp) {
        KeyframeProperty.POSITION_X, KeyframeProperty.POSITION_Y -> -1f..1f
        KeyframeProperty.SCALE -> 0.25f..3f
        KeyframeProperty.ROTATION -> -180f..180f
        KeyframeProperty.OPACITY, KeyframeProperty.EFFECT_INTENSITY -> 0f..1f
        KeyframeProperty.VOLUME -> 0f..2f
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(KeyframeProperty.entries) { prop ->
                FilterChip(
                    selected = selectedProp == prop,
                    onClick = { selectedProp = prop },
                    label = { Text(prop.label, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EasingType.entries.forEach { ease ->
                    FilterChip(
                        selected = selectedEasing == ease,
                        onClick = { selectedEasing = ease },
                        label = { Text(ease.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Button(
                onClick = { onAddKeyframe(selectedProp, keyValue, selectedEasing) },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(34.dp).testTag("add_keyframe_btn")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add ◆", fontSize = 11.sp)
            }
        }

        PrecisionSliderRow(
            label = "${selectedProp.label} @ ${TimeFormatters.formatDurationShort((playheadMs - clip.timelineStartMs).coerceAtLeast(0L))}",
            valueText = String.format(Locale.US, "%.2f", keyValue),
            value = keyValue,
            range = range,
            onValueChange = { keyValue = it }
        )

        if (clip.keyframes.isNotEmpty()) {
            Text("Active Keyframes (${clip.keyframes.size})", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
            clip.keyframes.forEach { kf ->
                Surface(
                    color = CharcoalElevated,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "◆ ${kf.property.label} = ${String.format(Locale.US, "%.2f", kf.value)} @ ${TimeFormatters.formatDurationShort(kf.timeOffsetMs)} (${kf.easing.label})",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onDeleteKeyframe(kf.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete keyframe", tint = StatusError, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChromaKeyPanel(
    clip: MediaClip?,
    onUpdateChromaKey: (ChromaKeyConfig) -> Unit,
    onPickBackgroundMedia: () -> Unit
) {
    if (clip == null) {
        EmptySelectionNotice("Select a video clip shot against a green or blue screen to enable GPU Chroma Key removal.")
        return
    }
    val ck = clip.chromaKey
    val keyPresets = listOf(
        0xFF00D647L to "Chroma Green",
        0xFF0055FFL to "Studio Blue",
        0xFF16A34AL to "Natural Green",
        0xFFDC2626L to "Red Key"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("GPU Chroma Key (Green Screen)", style = MaterialTheme.typography.labelLarge)
                Text(
                    "OpenGL ES color-distance keying with spill suppression. Requires solid green/blue backdrop (not AI portrait segmentation).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = ck.enabled,
                onCheckedChange = { onUpdateChromaKey(ck.copy(enabled = it)) }
            )
        }

        if (ck.enabled) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(keyPresets) { (argb, label) ->
                    FilterChip(
                        selected = ck.keyColorArgb == argb,
                        onClick = { onUpdateChromaKey(ck.copy(keyColorArgb = argb)) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb.toInt()))
                            )
                        },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            PrecisionSliderRow("Similarity", "${(ck.similarity * 100).toInt()}%", ck.similarity, 0.05f..0.85f) {
                onUpdateChromaKey(ck.copy(similarity = it))
            }
            PrecisionSliderRow("Edge Softness", "${(ck.edgeSoftness * 100).toInt()}%", ck.edgeSoftness, 0.01f..0.45f) {
                onUpdateChromaKey(ck.copy(edgeSoftness = it))
            }
            PrecisionSliderRow("Spill Reduction", "${(ck.spillReduction * 100).toInt()}%", ck.spillReduction, 0f..1f) {
                onUpdateChromaKey(ck.copy(spillReduction = it))
            }

            OutlinedButton(onClick = onPickBackgroundMedia) {
                Text(
                    if (ck.backgroundUri != null) "Change Replacement Background ✓"
                    else "Select Background Image / Video"
                )
            }
        }
    }
}
