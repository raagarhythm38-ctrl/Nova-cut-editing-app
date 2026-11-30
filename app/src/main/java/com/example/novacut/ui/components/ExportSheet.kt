package com.example.novacut.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.novacut.core.DeviceCapabilities
import com.example.novacut.core.TimeFormatters
import com.example.novacut.domain.ProjectDocument
import com.example.novacut.export.ExportBitrateMode
import com.example.novacut.export.ExportResolution
import com.example.novacut.export.ExportSettings
import com.example.novacut.export.ExportUiState
import com.example.novacut.export.ExportValidationReport
import com.example.novacut.ui.localization.LocalNovaCutStrings
import com.example.ui.theme.CharcoalCard
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportBottomSheet(
    project: ProjectDocument,
    capabilities: DeviceCapabilities?,
    exportState: ExportUiState,
    onDismiss: () -> Unit,
    onStartExport: (ExportSettings, Boolean) -> Unit,
    onCancelExport: () -> Unit,
    onShareReport: (ExportValidationReport) -> Unit
) {
    val strings = LocalNovaCutStrings.current
    val supports4k = capabilities?.supports4kH264Encode == true
    val supports60Fps = capabilities?.supports1080p60Encode == true

    var resolution by remember { mutableStateOf(ExportResolution.RES_1080P) }
    var fps by remember { mutableStateOf(project.frameRate.coerceIn(24, if (supports60Fps) 60 else 30)) }
    var bitrateMode by remember { mutableStateOf(ExportBitrateMode.MEDIUM) }
    var customBitrate by remember { mutableStateOf(10f) }
    var runInBackground by remember { mutableStateOf(false) }

    val settings = ExportSettings(resolution, fps, bitrateMode, customBitrate)
    val estSize = settings.estimateSizeBytes(project.totalDurationMs)
    val (targetW, targetH) = settings.targetDimensions(
        project.aspectRatio,
        project.customAspectWidth,
        project.customAspectHeight
    )

    ModalBottomSheet(
        onDismissRequest = {
            if (exportState !is ExportUiState.Exporting) onDismiss()
        },
        containerColor = CharcoalCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Export MP4 (H.264 + AAC)", style = MaterialTheme.typography.headlineMedium)

            when (exportState) {
                is ExportUiState.Exporting -> {
                    Surface(
                        color = CharcoalElevated,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ElectricViolet.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(exportState.stage, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${exportState.progressPercent}%",
                                    fontFamily = JetBrainsMonoFamily,
                                    color = ElectricBlue,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            LinearProgressIndicator(
                                progress = { exportState.progressPercent / 100f },
                                modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
                                color = ElectricViolet
                            )
                            Text(
                                "Real Media3 Transformer hardware H.264/AAC encoding in progress.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onCancelExport,
                                modifier = Modifier.fillMaxWidth().testTag("cancel_export_btn"),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusError),
                                border = BorderStroke(1.dp, StatusError)
                            ) {
                                Icon(Icons.Filled.Cancel, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(strings.cancelExport)
                            }
                        }
                    }
                }

                is ExportUiState.Completed -> {
                    val report = exportState.report
                    Surface(
                        color = StatusSuccess.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, StatusSuccess.copy(alpha = 0.6f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StatusSuccess)
                                Spacer(Modifier.width(8.dp))
                                Text("Export Validated & Saved!", style = MaterialTheme.typography.titleMedium, color = StatusSuccess)
                            }
                            Text(
                                "Resolution: ${report.width}x${report.height} • Duration: ${TimeFormatters.formatDurationShort(report.durationMs)} • Size: ${TimeFormatters.formatFileSize(report.fileSizeBytes)}",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp
                            )
                            Text(
                                if (report.savedGalleryUri != null) "Saved to Gallery: Movies/NovaCut AI"
                                else "Saved locally: ${report.localFilePath}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { onShareReport(report) },
                                    modifier = Modifier.weight(1f).testTag("share_exported_video_btn"),
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet)
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.shareVideo)
                                }
                                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                                    Text("Done")
                                }
                            }
                        }
                    }
                }

                is ExportUiState.Failed -> {
                    Surface(
                        color = StatusError.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StatusError)
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Error, contentDescription = null, tint = StatusError)
                            Spacer(Modifier.width(8.dp))
                            Text(exportState.message, style = MaterialTheme.typography.bodyMedium, color = StatusError)
                        }
                    }
                }

                ExportUiState.Cancelled -> {
                    Text("Export was cancelled.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                ExportUiState.Idle -> Unit
            }

            if (exportState !is ExportUiState.Exporting && exportState !is ExportUiState.Completed) {
                // Resolution choices
                Text("Resolution (${targetW}×${targetH})", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val resOptions = buildList {
                        add(ExportResolution.RES_480P)
                        add(ExportResolution.RES_720P)
                        add(ExportResolution.RES_1080P)
                        if (supports4k) add(ExportResolution.RES_4K)
                    }
                    resOptions.forEach { res ->
                        FilterChip(
                            selected = resolution == res,
                            onClick = { resolution = res },
                            label = { Text(res.label.substringBefore(" "), style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ElectricViolet)
                        )
                    }
                }
                if (!supports4k) {
                    Text(
                        "4K export is disabled on 6GB RAM / non-4K hardware encoders for thermal stability. 1080p is recommended.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Frame Rate
                Text("Frame Rate", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val fpsOptions = if (supports60Fps) listOf(24, 25, 30, 60) else listOf(24, 25, 30)
                    fpsOptions.forEach { f ->
                        FilterChip(
                            selected = fps == f,
                            onClick = { fps = f },
                            label = { Text("${f}fps", style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ElectricViolet)
                        )
                    }
                }

                // Bitrate
                Text("Bitrate (${String.format(Locale.US, "%.1f", settings.effectiveBitrateMbps)} Mbps)", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExportBitrateMode.entries.forEach { mode ->
                        FilterChip(
                            selected = bitrateMode == mode,
                            onClick = { bitrateMode = mode },
                            label = { Text(mode.label.substringBefore(" "), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                if (bitrateMode == ExportBitrateMode.CUSTOM) {
                    PrecisionSliderRow("Custom Bitrate", "${String.format(Locale.US, "%.1f", customBitrate)} Mbps", customBitrate, 2f..28f) {
                        customBitrate = it
                    }
                }

                // Background WorkManager switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Background Export (WorkManager)", style = MaterialTheme.typography.labelLarge)
                        Text("Keeps encoding running safely if you switch apps.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = runInBackground, onCheckedChange = { runInBackground = it })
                }

                // Transparent capability summary
                Surface(
                    color = CharcoalElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, GlassBorder)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Estimated MP4 Size: ~${TimeFormatters.formatFileSize(estSize)}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = ElectricBlue
                        )
                        Text(
                            "Included in MP4 render: Main Video cuts/trims, images & freeze frames, speed & pitch, crop/rotate/flip, keyframes, GPU color/filters/blur/sharpen/vignette, GPU chroma key, transitions, burned-in text/captions, and mixed AAC audio tracks with fades.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "Current export note: Video Reverse & simultaneous multi-video PiP compositing are not yet included in MP4 render.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFF59E0B)
                        )
                    }
                }

                Button(
                    onClick = { onStartExport(settings, runInBackground) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("start_export_mp4_btn"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet)
                ) {
                    Icon(Icons.Filled.FileDownload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.startExport, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
