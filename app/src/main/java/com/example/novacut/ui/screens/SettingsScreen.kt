package com.example.novacut.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.example.novacut.core.TimeFormatters
import com.example.novacut.editor.SettingsViewModel
import com.example.novacut.settings.AppLanguage
import com.example.novacut.settings.AppThemeMode
import com.example.novacut.settings.ExportQualityPreset
import com.example.novacut.settings.PreviewQuality
import com.example.novacut.ui.localization.LocalNovaCutStrings
import com.example.ui.theme.CharcoalCard
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.GlassBorder

@UnstableApi
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit
) {
    val strings = LocalNovaCutStrings.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val storage by viewModel.storageSummary.collectAsStateWithLifecycle()
    val caps by viewModel.capabilities.collectAsStateWithLifecycle()
    val clearedMsg by viewModel.cacheClearedMessage.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { viewModel.refreshStorage() }
    LaunchedEffect(clearedMsg) {
        if (!clearedMsg.isNullOrBlank()) {
            snackbar.showSnackbar(clearedMsg.orEmpty())
            viewModel.clearMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.settings) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CharcoalCard)
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Language (English & Hindi)
            item {
                SettingsSectionCard(title = strings.languageLabel) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = settings.language == lang,
                                onClick = { viewModel.setLanguage(lang) },
                                label = { Text(lang.displayName) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ElectricViolet),
                                modifier = Modifier.testTag("lang_${lang.code}_chip")
                            )
                        }
                    }
                }
            }

            // Theme
            item {
                SettingsSectionCard(title = strings.themeLabel) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { viewModel.setTheme(mode) },
                                label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = ElectricViolet)
                            )
                        }
                    }
                }
            }

            // Preview & Export Defaults
            item {
                SettingsSectionCard(title = "${strings.previewQualityLabel} & Export Defaults") {
                    Text("Preview Resolution", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PreviewQuality.entries.forEach { q ->
                            FilterChip(
                                selected = settings.previewQuality == q,
                                onClick = { viewModel.setPreviewQuality(q) },
                                label = { Text("${q.maxHeight}p", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text("Default Export Resolution", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(480, 720, 1080).forEach { h ->
                            FilterChip(
                                selected = settings.defaultResolutionHeight == h,
                                onClick = { viewModel.setDefaultResolution(h) },
                                label = { Text("${h}p") }
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text("Default Frame Rate", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val fpsList = if (caps.supports1080p60Encode) listOf(24, 25, 30, 60) else listOf(24, 25, 30)
                        fpsList.forEach { f ->
                            FilterChip(
                                selected = settings.defaultFrameRate == f,
                                onClick = { viewModel.setDefaultFps(f) },
                                label = { Text("${f}fps") }
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(strings.exportQualityLabel, style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExportQualityPreset.entries.forEach { eq ->
                            FilterChip(
                                selected = settings.exportQuality == eq,
                                onClick = { viewModel.setExportQuality(eq) },
                                label = { Text(eq.label.substringBefore(" ")) }
                            )
                        }
                    }
                }
            }

            // Hardware & 6GB RAM Performance (OPPO A53s 5G optimized)
            item {
                SettingsSectionCard(title = "Performance & Device Hardware") {
                    Text(
                        "${caps.deviceModel} • ${caps.androidVersion}",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricBlue
                    )
                    Text(
                        "Total RAM: ${TimeFormatters.formatFileSize(caps.totalRamBytes)} (Free: ${TimeFormatters.formatFileSize(caps.availableRamBytes)}) • HW H.264 Encoders: ${caps.hardwareH264EncoderCount} • 4K Encode: ${if (caps.supports4kH264Encode) "Supported" else "Capped at 1080p"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SettingsToggleRow(
                        title = "Hardware Video Decoding",
                        subtitle = "Prioritize MediaCodec hardware decoders for smooth 1080p scrubbing.",
                        checked = settings.hardwareDecodingEnabled,
                        onCheckedChange = viewModel::setHardwareDecode
                    )
                    SettingsToggleRow(
                        title = "6GB RAM Low-Memory Guard",
                        subtitle = "Bounds thumbnail cache (12 MB) and limits simultaneous layers to ${caps.recommendedMaxVideoLayers}.",
                        checked = settings.lowRamOptimizationEnabled,
                        onCheckedChange = viewModel::setLowRamMode
                    )
                }
            }

            // Cache & Storage Management
            item {
                SettingsSectionCard(title = strings.storageInfo) {
                    storage?.let { st ->
                        Text(
                            "Device Free Space: ${TimeFormatters.formatFileSize(st.deviceAvailableBytes)} / ${TimeFormatters.formatFileSize(st.deviceTotalBytes)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ElectricBlue
                        )
                        Text(
                            "Projects: ${TimeFormatters.formatFileSize(st.projectsBytes)} • Thumbnails: ${TimeFormatters.formatFileSize(st.thumbnailsCacheBytes)} • Temp Exports: ${TimeFormatters.formatFileSize(st.tempExportBytes)} • Voiceovers: ${TimeFormatters.formatFileSize(st.voiceoverBytes)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = viewModel::clearTemporaryFiles,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet),
                        modifier = Modifier.fillMaxWidth().testTag("clear_cache_btn")
                    ) {
                        Icon(Icons.Filled.CleaningServices, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(strings.clearCache)
                    }
                }
            }

            // AI & Privacy
            item {
                SettingsSectionCard(title = strings.privacySecurityLabel) {
                    SettingsToggleRow(
                        title = "Enable Optional Online Gemini AI",
                        subtitle = "Off by default. Raw videos never leave your device; only explicit text prompts are sent.",
                        checked = settings.onlineAiEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled) viewModel.setOnlineAiConsent(true)
                            viewModel.setOnlineAiEnabled(enabled)
                        }
                    )
                    Text(
                        "• Media stays 100% local on device storage.\n• Zero advertisements, zero compulsory login, zero paid subscriptions.\n• Zero broad storage permissions — uses Android Photo Picker & SAF.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // About NovaCut AI
            item {
                SettingsSectionCard(title = strings.aboutLabel) {
                    Text("NovaCut AI v1.0 (com.novacut.ai)", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(
                        "Native Android video editor built with Kotlin, Jetpack Compose, Material 3, Android Media3 ExoPlayer & Transformer, OpenGL ES 2.0 Shaders, Room, DataStore, WorkManager, and optional Firebase AI Logic.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, GlassBorder),
        colors = CardDefaults.cardColors(containerColor = CharcoalCard)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
