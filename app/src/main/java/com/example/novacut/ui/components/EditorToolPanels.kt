package com.example.novacut.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.novacut.core.TimeFormatters
import com.example.novacut.domain.ClipEffects
import com.example.novacut.domain.ClipTransition
import com.example.novacut.domain.FilterPreset
import com.example.novacut.domain.MediaClip
import com.example.novacut.domain.TransitionType
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusSuccess
import java.util.Locale

@Composable
fun EditClipPanel(
    clip: MediaClip?,
    onSplit: () -> Unit,
    onMerge: () -> Unit,
    onFreezeFrame: () -> Unit,
    onDuplicate: () -> Unit,
    onMoveEarlier: () -> Unit,
    onMoveLater: () -> Unit,
    onReplaceClip: () -> Unit,
    onDeleteClip: () -> Unit,
    onTrimChange: (Long, Long) -> Unit
) {
    if (clip == null) {
        EmptySelectionNotice("Tap any clip on the timeline to edit, trim, split, merge, or freeze frame.")
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Action chips row
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { ActionChipButton("Split", Icons.Filled.ContentCut, ElectricViolet, "tool_split_btn", onSplit) }
            item { ActionChipButton("Merge", Icons.Filled.CallMerge, ElectricBlue, "tool_merge_btn", onMerge) }
            item { ActionChipButton("Freeze", Icons.Filled.PauseCircleOutline, Color(0xFF06B6D4), "tool_freeze_btn", onFreezeFrame) }
            item { ActionChipButton("Duplicate", Icons.Filled.ContentCopy, CharcoalElevated, "tool_duplicate_btn", onDuplicate) }
            item { ActionChipButton("Replace", Icons.Filled.SwapHoriz, CharcoalElevated, "tool_replace_btn", onReplaceClip) }
            item { ActionChipButton("Earlier", Icons.Filled.ArrowBack, CharcoalElevated, "tool_reorder_left", onMoveEarlier) }
            item { ActionChipButton("Later", Icons.Filled.ArrowForward, CharcoalElevated, "tool_reorder_right", onMoveLater) }
            item { ActionChipButton("Delete", Icons.Filled.Delete, MaterialTheme.colorScheme.error, "tool_delete_btn", onDeleteClip) }
        }

        // Precision Trim Sliders
        val maxDur = clip.sourceDurationMs.coerceAtLeast(500L).toFloat()
        PrecisionSliderRow(
            label = "Trim In",
            valueText = TimeFormatters.formatDurationShort(clip.trimStartMs),
            value = clip.trimStartMs.toFloat(),
            range = 0f..(clip.trimEndMs - 200L).coerceAtLeast(100L).toFloat(),
            onValueChange = { onTrimChange(it.toLong(), clip.trimEndMs) }
        )
        PrecisionSliderRow(
            label = "Trim Out",
            valueText = TimeFormatters.formatDurationShort(clip.trimEndMs),
            value = clip.trimEndMs.toFloat(),
            range = (clip.trimStartMs + 200L).coerceAtMost(maxDur.toLong()).toFloat()..maxDur,
            onValueChange = { onTrimChange(clip.trimStartMs, it.toLong()) }
        )

        Text(
            text = "Clip: ${clip.displayName} • Effective: ${TimeFormatters.formatDurationShort(clip.effectiveDurationMs)} • Reverse export: planned (not yet implemented).",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun TransformPanel(
    clip: MediaClip?,
    onUpdateClip: ((MediaClip) -> MediaClip) -> Unit
) {
    if (clip == null) {
        EmptySelectionNotice("Select a visual clip to crop, rotate, flip, resize, reposition, or adjust opacity.")
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChipButton("Rotate 90°", Icons.Filled.Rotate90DegreesCw, ElectricViolet, "tool_rotate90_btn") {
                onUpdateClip { it.copy(rotationDegrees = (it.rotationDegrees + 90f) % 360f) }
            }
            ActionChipButton(
                label = if (clip.flipHorizontal) "Flip H ✓" else "Flip H",
                icon = Icons.Filled.Flip,
                bg = if (clip.flipHorizontal) ElectricBlue else CharcoalElevated,
                testTag = "tool_flip_h_btn"
            ) {
                onUpdateClip { it.copy(flipHorizontal = !it.flipHorizontal) }
            }
            ActionChipButton(
                label = if (clip.flipVertical) "Flip V ✓" else "Flip V",
                icon = Icons.Filled.Flip,
                bg = if (clip.flipVertical) ElectricBlue else CharcoalElevated,
                testTag = "tool_flip_v_btn"
            ) {
                onUpdateClip { it.copy(flipVertical = !it.flipVertical) }
            }
            ActionChipButton("Reset", Icons.Filled.Refresh, CharcoalElevated, "tool_transform_reset") {
                onUpdateClip {
                    it.copy(
                        rotationDegrees = 0f, flipHorizontal = false, flipVertical = false,
                        scaleX = 1f, scaleY = 1f, positionX = 0f, positionY = 0f,
                        cropLeft = 0f, cropRight = 0f, cropTop = 0f, cropBottom = 0f, opacity = 1f
                    )
                }
            }
        }

        PrecisionSliderRow("Scale", "${(clip.scaleX * 100).toInt()}%", clip.scaleX, 0.25f..3f) { v ->
            onUpdateClip { it.copy(scaleX = v, scaleY = v) }
        }
        PrecisionSliderRow("Rotation", "${clip.rotationDegrees.toInt()}°", clip.rotationDegrees, 0f..360f) { v ->
            onUpdateClip { it.copy(rotationDegrees = v) }
        }
        PrecisionSliderRow("Position X", String.format(Locale.US, "%.2f", clip.positionX), clip.positionX, -1f..1f) { v ->
            onUpdateClip { it.copy(positionX = v) }
        }
        PrecisionSliderRow("Position Y", String.format(Locale.US, "%.2f", clip.positionY), clip.positionY, -1f..1f) { v ->
            onUpdateClip { it.copy(positionY = v) }
        }
        PrecisionSliderRow("Opacity", "${(clip.opacity * 100).toInt()}%", clip.opacity, 0f..1f) { v ->
            onUpdateClip { it.copy(opacity = v) }
        }
        PrecisionSliderRow("Crop Left / Right", "${(clip.cropLeft * 100).toInt()}%", clip.cropLeft, 0f..0.4f) { v ->
            onUpdateClip { it.copy(cropLeft = v, cropRight = v) }
        }
        PrecisionSliderRow("Crop Top / Bottom", "${(clip.cropTop * 100).toInt()}%", clip.cropTop, 0f..0.4f) { v ->
            onUpdateClip { it.copy(cropTop = v, cropBottom = v) }
        }
    }
}

@Composable
fun SpeedPanel(
    clip: MediaClip?,
    onSpeedChange: (Float, Boolean) -> Unit
) {
    if (clip == null) {
        EmptySelectionNotice("Select a clip to adjust playback speed (0.25x to 4.0x) and audio pitch preservation.")
        return
    }

    val presets = listOf(0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 3f, 4f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(presets) { speed ->
                FilterChip(
                    selected = kotlin.math.abs(clip.speed - speed) < 0.02f,
                    onClick = { onSpeedChange(speed, clip.preservePitch) },
                    label = { Text("${speed}x", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricViolet,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        PrecisionSliderRow(
            label = "Custom Speed",
            valueText = String.format(Locale.US, "%.2fx", clip.speed),
            value = clip.speed,
            range = 0.25f..4f,
            onValueChange = { onSpeedChange(it, clip.preservePitch) }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Preserve Audio Pitch", style = MaterialTheme.typography.labelLarge)
                Text(
                    "Uses Media3 SonicAudioProcessor to keep voices natural during slow/fast motion.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = clip.preservePitch,
                onCheckedChange = { onSpeedChange(clip.speed, it) }
            )
        }
    }
}

@Composable
fun EffectsStudioPanel(
    clip: MediaClip?,
    beforeAfterCompare: Boolean,
    onToggleBeforeAfter: () -> Unit,
    onUpdateEffects: (ClipEffects) -> Unit
) {
    if (clip == null) {
        EmptySelectionNotice("Select a clip to apply real GPU color grading, sharpen, blur, vignette, and film filters.")
        return
    }
    val fx = clip.effects

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("GPU Color & Filter Studio", style = MaterialTheme.typography.labelLarge, color = ElectricBlue)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = onToggleBeforeAfter,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(if (beforeAfterCompare) "Showing Before" else "Before/After", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = { onUpdateEffects(ClipEffects()) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text("Reset", fontSize = 11.sp)
                }
            }
        }

        // Filter Presets
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(FilterPreset.entries) { preset ->
                FilterChip(
                    selected = fx.filterPreset == preset,
                    onClick = { onUpdateEffects(fx.copy(filterPreset = preset)) },
                    label = { Text(preset.label, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricViolet,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        if (fx.filterPreset != FilterPreset.NONE) {
            PrecisionSliderRow("Filter Intensity", "${(fx.filterIntensity * 100).toInt()}%", fx.filterIntensity, 0f..1f) {
                onUpdateEffects(fx.copy(filterIntensity = it))
            }
        }

        PrecisionSliderRow("Brightness", pctSigned(fx.brightness), fx.brightness, -1f..1f) { onUpdateEffects(fx.copy(brightness = it)) }
        PrecisionSliderRow("Contrast", pctSigned(fx.contrast), fx.contrast, -1f..1f) { onUpdateEffects(fx.copy(contrast = it)) }
        PrecisionSliderRow("Saturation", pctSigned(fx.saturation), fx.saturation, -1f..1f) { onUpdateEffects(fx.copy(saturation = it)) }
        PrecisionSliderRow("Exposure", pctSigned(fx.exposure), fx.exposure, -1f..1f) { onUpdateEffects(fx.copy(exposure = it)) }
        PrecisionSliderRow("Temperature", pctSigned(fx.temperature), fx.temperature, -1f..1f) { onUpdateEffects(fx.copy(temperature = it)) }
        PrecisionSliderRow("Tint", pctSigned(fx.tint), fx.tint, -1f..1f) { onUpdateEffects(fx.copy(tint = it)) }
        PrecisionSliderRow("Sharpen", "${(fx.sharpen * 100).toInt()}%", fx.sharpen, 0f..1f) { onUpdateEffects(fx.copy(sharpen = it)) }
        PrecisionSliderRow("Blur", "${(fx.blur * 100).toInt()}%", fx.blur, 0f..1f) { onUpdateEffects(fx.copy(blur = it)) }
        PrecisionSliderRow("Vignette", "${(fx.vignette * 100).toInt()}%", fx.vignette, 0f..1f) { onUpdateEffects(fx.copy(vignette = it)) }
    }
}

@Composable
fun TransitionsPanel(
    clip: MediaClip?,
    onUpdateTransition: (ClipTransition) -> Unit
) {
    if (clip == null) {
        EmptySelectionNotice("Select a clip to apply GPU-accelerated entry transitions.")
        return
    }
    val tr = clip.transitionIn

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Clip Entry Transitions", style = MaterialTheme.typography.labelLarge)
            Surface(
                color = StatusSuccess.copy(alpha = 0.16f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = "GPU Export Supported",
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusSuccess,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(TransitionType.entries.filter { it.exportSupported }) { type ->
                FilterChip(
                    selected = tr.type == type,
                    onClick = { onUpdateTransition(tr.copy(type = type)) },
                    label = { Text(type.label, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ElectricViolet,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        if (tr.type != TransitionType.NONE) {
            PrecisionSliderRow(
                label = "Duration",
                valueText = String.format(Locale.US, "%.2fs", tr.durationMs / 1000f),
                value = tr.durationMs.toFloat(),
                range = 200f..2000f,
                onValueChange = { onUpdateTransition(tr.copy(durationMs = it.toLong())) }
            )
        }
    }
}

@Composable
fun ActionChipButton(
    label: String,
    icon: ImageVector,
    bg: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = bg),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        modifier = Modifier
            .height(38.dp)
            .testTag(testTag)
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(16.dp), tint = Color.White)
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

@Composable
fun PrecisionSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(valueText, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, color = ElectricBlue)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = ElectricBlue,
                activeTrackColor = ElectricViolet,
                inactiveTrackColor = GlassBorder
            ),
            modifier = Modifier.height(28.dp)
        )
    }
}

@Composable
fun EmptySelectionNotice(message: String) {
    Surface(
        color = CharcoalElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, GlassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp)
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(14.dp)
        )
    }
}

private fun pctSigned(v: Float): String {
    val pct = (v * 100).toInt()
    return if (pct > 0) "+$pct%" else "$pct%"
}
