package com.example.novacut.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.CropRotate
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FilterVintage
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.example.novacut.core.NovaCutContainer
import com.example.novacut.domain.AspectRatioPreset
import com.example.novacut.domain.TrackType
import com.example.novacut.editor.EditorToolTab
import com.example.novacut.editor.EditorViewModel
import com.example.novacut.settings.PreviewQuality
import com.example.novacut.ui.components.AudioStudioPanel
import com.example.novacut.ui.components.ChromaKeyPanel
import com.example.novacut.ui.components.EditClipPanel
import com.example.novacut.ui.components.EffectsStudioPanel
import com.example.novacut.ui.components.ExportBottomSheet
import com.example.novacut.ui.components.KeyframeStudioPanel
import com.example.novacut.ui.components.MultiTrackTimeline
import com.example.novacut.ui.components.SpeedPanel
import com.example.novacut.ui.components.TextAndCaptionsPanel
import com.example.novacut.ui.components.TransformPanel
import com.example.novacut.ui.components.TransitionsPanel
import com.example.novacut.ui.components.VideoPreviewSurface
import com.example.ui.theme.CharcoalCard
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.CharcoalPanel
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.GlassBorder
import java.util.Locale

@UnstableApi
@Composable
fun EditorScreen(
    projectId: String,
    viewModel: EditorViewModel,
    onNavigateBack: () -> Unit,
    onOpenAiStudio: (String) -> Unit
) {
    val context = LocalContext.current
    val container = remember { NovaCutContainer.get(context) }
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val playback by viewModel.playbackState.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showAspectMenu by remember { mutableStateOf(false) }
    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    LaunchedEffect(projectId) {
        viewModel.loadProject(projectId)
    }

    LaunchedEffect(ui.statusMessage, ui.errorMessage) {
        val msg = ui.errorMessage ?: ui.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearNotices()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.previewController.pause()
        }
    }

    BackHandler(enabled = ui.isFullscreenPreview) {
        viewModel.setFullscreenPreview(false)
    }

    // Zero-permission Photo Picker for Video & Image import
    val visualPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 12)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewModel.importMediaUris(uris)
    }

    // SAF OpenMultipleDocuments for Audio (MP3, WAV, AAC, M4A) and MKV/WEBM/MOV containers
    val audioSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) viewModel.importMediaUris(uris, preferredTrack = TrackType.MAIN_AUDIO)
    }

    // Replace selected clip launcher
    val replaceClipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) viewModel.replaceSelectedClipMedia(uri)
    }

    // Chroma key background picker
    val chromaBgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        val clip = ui.selectedClip
        if (uri != null && clip != null) {
            viewModel.updateSelectedChromaKey(clip.chromaKey.copy(backgroundUri = uri.toString()))
        }
    }

    // Runtime RECORD_AUDIO permission request only when voiceover or speech captions are tapped
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingMicAction?.invoke()
        }
        pendingMicAction = null
    }

    // Runtime POST_NOTIFICATIONS permission on Android 13+ when opening export
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.openExportSheet(true)
    }

    fun requestMicThen(action: () -> Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            action()
        } else {
            pendingMicAction = action
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val project = ui.project
    if (project == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            Text("Loading project workspace...", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    // Fullscreen preview overlay mode
    if (ui.isFullscreenPreview) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            VideoPreviewSurface(
                project = project,
                playback = playback,
                previewController = viewModel.previewController,
                beforeAfterCompare = ui.beforeAfterCompare,
                isFullscreen = true,
                previewQuality = ui.previewQuality,
                onTogglePlay = { viewModel.previewController.togglePlayPause() },
                onStepFrame = { d -> viewModel.previewController.stepFrame(d, project.frameRate) },
                onToggleMute = { viewModel.previewController.setMuted(!playback.isMuted) },
                onToggleBeforeAfter = viewModel::toggleBeforeAfter,
                onToggleFullscreen = { viewModel.setFullscreenPreview(false) },
                onCyclePreviewQuality = {
                    val next = when (ui.previewQuality) {
                        PreviewQuality.LOW_480P -> PreviewQuality.BALANCED_720P
                        PreviewQuality.BALANCED_720P -> PreviewQuality.HIGH_1080P
                        PreviewQuality.HIGH_1080P -> PreviewQuality.LOW_480P
                    }
                    viewModel.setPreviewQuality(next)
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Pro Studio Toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CharcoalCard)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = {
                            viewModel.saveProjectNow()
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("editor_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = project.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (ui.hasUnsavedChanges) "Autosaving..." else "Saved • ${project.aspectRatio.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricBlue
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = viewModel::undo,
                        enabled = ui.canUndo,
                        modifier = Modifier.size(38.dp).testTag("editor_undo_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Undo",
                            tint = if (ui.canUndo) Color.White else Color(0xFF4B5563)
                        )
                    }
                    IconButton(
                        onClick = viewModel::redo,
                        enabled = ui.canRedo,
                        modifier = Modifier.size(38.dp).testTag("editor_redo_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Redo,
                            contentDescription = "Redo",
                            tint = if (ui.canRedo) Color.White else Color(0xFF4B5563)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showAspectMenu = true },
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.Filled.AspectRatio, contentDescription = "Aspect ratio", tint = ElectricBlue)
                        }
                        DropdownMenu(
                            expanded = showAspectMenu,
                            onDismissRequest = { showAspectMenu = false }
                        ) {
                            AspectRatioPreset.entries.forEach { preset ->
                                DropdownMenuItem(
                                    text = { Text("${preset.label}${if (preset == project.aspectRatio) " ✓" else ""}") },
                                    onClick = {
                                        viewModel.setAspectRatio(preset)
                                        showAspectMenu = false
                                    }
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { onOpenAiStudio(project.id) },
                        modifier = Modifier.size(38.dp).testTag("editor_ai_studio_btn")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = "AI Studio", tint = ElectricViolet)
                    }

                    IconButton(
                        onClick = viewModel::saveProjectNow,
                        modifier = Modifier.size(38.dp).testTag("editor_save_btn")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = "Save project", tint = Color.White)
                    }

                    Button(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.openExportSheet(true)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(36.dp).testTag("editor_export_btn")
                    ) {
                        Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Export", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Responsive Main Body: Landscape/Tablet Split Pane vs Mobile Portrait Stacked
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val isLandscapeOrTablet = maxWidth >= 660.dp

                if (isLandscapeOrTablet) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(modifier = Modifier.weight(0.56f).fillMaxWidth()) {
                            VideoPreviewSurface(
                                project = project,
                                playback = playback,
                                previewController = viewModel.previewController,
                                beforeAfterCompare = ui.beforeAfterCompare,
                                isFullscreen = false,
                                previewQuality = ui.previewQuality,
                                onTogglePlay = { viewModel.previewController.togglePlayPause() },
                                onStepFrame = { d -> viewModel.previewController.stepFrame(d, project.frameRate) },
                                onToggleMute = { viewModel.previewController.setMuted(!playback.isMuted) },
                                onToggleBeforeAfter = viewModel::toggleBeforeAfter,
                                onToggleFullscreen = { viewModel.setFullscreenPreview(true) },
                                onCyclePreviewQuality = {
                                    val next = when (ui.previewQuality) {
                                        PreviewQuality.LOW_480P -> PreviewQuality.BALANCED_720P
                                        PreviewQuality.BALANCED_720P -> PreviewQuality.HIGH_1080P
                                        PreviewQuality.HIGH_1080P -> PreviewQuality.LOW_480P
                                    }
                                    viewModel.setPreviewQuality(next)
                                },
                                modifier = Modifier.weight(0.55f).fillMaxHeight()
                            )

                            // Side Tool Inspector Panel on Landscape / Tablet
                            Surface(
                                color = CharcoalPanel,
                                border = BorderStroke(0.5.dp, GlassBorder),
                                modifier = Modifier.weight(0.45f).fillMaxHeight()
                            ) {
                                ActiveToolInspector(
                                    ui = ui,
                                    playheadMs = playback.playheadMs,
                                    viewModel = viewModel,
                                    onPickAudio = { audioSafLauncher.launch(arrayOf("audio/*")) },
                                    onReplaceClip = {
                                        replaceClipLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                        )
                                    },
                                    onPickChromaBg = {
                                        chromaBgLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                        )
                                    },
                                    onRequestMicThen = ::requestMicThen
                                )
                            }
                        }

                        MultiTrackTimeline(
                            project = project,
                            playheadMs = playback.playheadMs,
                            selectedClipId = ui.selectedClipId,
                            selectedTextLayerId = ui.selectedTextLayerId,
                            zoomScale = ui.zoomScale,
                            magneticSnapEnabled = ui.magneticSnapEnabled,
                            onSeek = { viewModel.previewController.seekToTimelinePosition(it) },
                            onSelectClip = viewModel::selectClip,
                            onSelectTextLayer = {
                                viewModel.selectTextLayer(it)
                                viewModel.selectTool(EditorToolTab.TEXT)
                            },
                            onZoomChange = viewModel::setZoom,
                            onToggleSnap = viewModel::toggleMagneticSnap,
                            onToggleTrackVisibility = viewModel::toggleTrackVisibility,
                            onToggleTrackMute = viewModel::toggleTrackMute,
                            onToggleTrackLock = viewModel::toggleTrackLock,
                            onAddVisualMedia = {
                                visualPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            },
                            onAddAudioMedia = { audioSafLauncher.launch(arrayOf("audio/*")) },
                            modifier = Modifier.weight(0.44f)
                        )
                    }
                } else {
                    // Mobile Portrait Pro Layout
                    Column(modifier = Modifier.fillMaxSize()) {
                        VideoPreviewSurface(
                            project = project,
                            playback = playback,
                            previewController = viewModel.previewController,
                            beforeAfterCompare = ui.beforeAfterCompare,
                            isFullscreen = false,
                            previewQuality = ui.previewQuality,
                            onTogglePlay = { viewModel.previewController.togglePlayPause() },
                            onStepFrame = { d -> viewModel.previewController.stepFrame(d, project.frameRate) },
                            onToggleMute = { viewModel.previewController.setMuted(!playback.isMuted) },
                            onToggleBeforeAfter = viewModel::toggleBeforeAfter,
                            onToggleFullscreen = { viewModel.setFullscreenPreview(true) },
                            onCyclePreviewQuality = {
                                val next = when (ui.previewQuality) {
                                    PreviewQuality.LOW_480P -> PreviewQuality.BALANCED_720P
                                    PreviewQuality.BALANCED_720P -> PreviewQuality.HIGH_1080P
                                    PreviewQuality.HIGH_1080P -> PreviewQuality.LOW_480P
                                }
                                viewModel.setPreviewQuality(next)
                            },
                            modifier = Modifier.weight(0.36f)
                        )

                        MultiTrackTimeline(
                            project = project,
                            playheadMs = playback.playheadMs,
                            selectedClipId = ui.selectedClipId,
                            selectedTextLayerId = ui.selectedTextLayerId,
                            zoomScale = ui.zoomScale,
                            magneticSnapEnabled = ui.magneticSnapEnabled,
                            onSeek = { viewModel.previewController.seekToTimelinePosition(it) },
                            onSelectClip = viewModel::selectClip,
                            onSelectTextLayer = {
                                viewModel.selectTextLayer(it)
                                viewModel.selectTool(EditorToolTab.TEXT)
                            },
                            onZoomChange = viewModel::setZoom,
                            onToggleSnap = viewModel::toggleMagneticSnap,
                            onToggleTrackVisibility = viewModel::toggleTrackVisibility,
                            onToggleTrackMute = viewModel::toggleTrackMute,
                            onToggleTrackLock = viewModel::toggleTrackLock,
                            onAddVisualMedia = {
                                visualPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            },
                            onAddAudioMedia = { audioSafLauncher.launch(arrayOf("audio/*")) },
                            modifier = Modifier.weight(0.34f)
                        )

                        Surface(
                            color = CharcoalPanel,
                            border = BorderStroke(0.5.dp, GlassBorder),
                            modifier = Modifier.weight(0.30f).fillMaxWidth()
                        ) {
                            ActiveToolInspector(
                                ui = ui,
                                playheadMs = playback.playheadMs,
                                viewModel = viewModel,
                                onPickAudio = { audioSafLauncher.launch(arrayOf("audio/*")) },
                                onReplaceClip = {
                                    replaceClipLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                    )
                                },
                                onPickChromaBg = {
                                    chromaBgLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                    )
                                },
                                onRequestMicThen = ::requestMicThen
                            )
                        }
                    }
                }
            }

            // Bottom Tool Tab Dock
            Surface(
                color = CharcoalCard,
                border = BorderStroke(0.5.dp, GlassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(EditorToolTab.entries) { tab ->
                        val active = ui.activeTool == tab
                        Surface(
                            color = if (active) ElectricViolet.copy(alpha = 0.25f) else Color.Transparent,
                            shape = RoundedCornerShape(10.dp),
                            border = if (active) BorderStroke(1.dp, ElectricViolet) else null,
                            modifier = Modifier
                                .clickable { viewModel.selectTool(tab) }
                                .testTag("editor_tab_${tab.name.lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = toolTabIcon(tab),
                                    contentDescription = tab.label,
                                    tint = if (active) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = tab.label,
                                    fontSize = 10.sp,
                                    color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp)
        )
    }

    if (ui.showRecoveryPrompt) {
        AlertDialog(
            onDismissRequest = viewModel::dismissRecoveryPrompt,
            title = { Text("Recover Unsaved Edits?") },
            text = { Text("An autosaved snapshot newer than the last manual save was found for this project. Restore it?") },
            confirmButton = {
                Button(onClick = viewModel::restoreRecoverySnapshot) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissRecoveryPrompt) { Text("Keep Saved") }
            }
        )
    }

    if (ui.showExportSheet) {
        ExportBottomSheet(
            project = project,
            capabilities = ui.capabilities,
            exportState = exportState,
            onDismiss = { viewModel.openExportSheet(false) },
            onStartExport = { settings, bg ->
                viewModel.startRealExport(context, settings, bg)
            },
            onCancelExport = viewModel::cancelExport,
            onShareReport = { report ->
                val shareIntent = container.videoExportEngine.buildShareIntent(report)
                context.startActivity(Intent.createChooser(shareIntent, "Share exported video"))
            }
        )
    }
}

@UnstableApi
@Composable
private fun ActiveToolInspector(
    ui: com.example.novacut.editor.EditorUiState,
    playheadMs: Long,
    viewModel: EditorViewModel,
    onPickAudio: () -> Unit,
    onReplaceClip: () -> Unit,
    onPickChromaBg: () -> Unit,
    onRequestMicThen: (() -> Unit) -> Unit
) {
    val project = ui.project ?: return
    when (ui.activeTool) {
        EditorToolTab.EDIT -> EditClipPanel(
            clip = ui.selectedClip,
            onSplit = viewModel::splitSelectedClipAtPlayhead,
            onMerge = viewModel::mergeSelectedWithNext,
            onFreezeFrame = viewModel::insertFreezeFrameAtPlayhead,
            onDuplicate = viewModel::duplicateSelectedClip,
            onMoveEarlier = { viewModel.reorderSelectedClip(moveEarlier = true) },
            onMoveLater = { viewModel.reorderSelectedClip(moveEarlier = false) },
            onReplaceClip = onReplaceClip,
            onDeleteClip = viewModel::deleteSelectedClip,
            onTrimChange = viewModel::trimSelectedClip
        )
        EditorToolTab.TRANSFORM -> TransformPanel(
            clip = ui.selectedClip,
            onUpdateClip = { updater -> viewModel.updateSelectedClip(reloadPreview = false, updater = updater) }
        )
        EditorToolTab.SPEED -> SpeedPanel(
            clip = ui.selectedClip,
            onSpeedChange = viewModel::setSelectedSpeed
        )
        EditorToolTab.EFFECTS -> EffectsStudioPanel(
            clip = ui.selectedClip,
            beforeAfterCompare = ui.beforeAfterCompare,
            onToggleBeforeAfter = viewModel::toggleBeforeAfter,
            onUpdateEffects = viewModel::updateSelectedEffects
        )
        EditorToolTab.TRANSITIONS -> TransitionsPanel(
            clip = ui.selectedClip,
            onUpdateTransition = viewModel::updateSelectedTransition
        )
        EditorToolTab.TEXT -> TextAndCaptionsPanel(
            project = project,
            selectedLayer = ui.selectedTextLayer,
            isListeningSpeech = ui.isListeningSpeech,
            speechPartial = ui.speechPartialText,
            onAddTitle = { viewModel.addTextOrCaption("NovaCut Title", isCaption = false) },
            onAddSubtitle = { viewModel.addTextOrCaption("Subtitle text", isCaption = true) },
            onToggleSpeechCaption = {
                if (ui.isListeningSpeech) {
                    viewModel.stopSpeechCaptionCapture()
                } else {
                    onRequestMicThen {
                        viewModel.startSpeechCaptionCapture(Locale.getDefault().toLanguageTag())
                    }
                }
            },
            onSelectLayer = viewModel::selectTextLayer,
            onUpdateLayer = viewModel::updateSelectedTextLayer,
            onDeleteLayer = viewModel::deleteSelectedTextLayer
        )
        EditorToolTab.AUDIO -> AudioStudioPanel(
            project = project,
            selectedClip = ui.selectedClip,
            isRecordingVoiceover = ui.isRecordingVoiceover,
            voiceoverAmplitude = ui.voiceoverAmplitude,
            soundEffects = viewModel.soundEffects,
            onImportAudio = onPickAudio,
            onToggleVoiceover = {
                if (ui.isRecordingVoiceover) {
                    viewModel.toggleVoiceoverRecording()
                } else {
                    onRequestMicThen { viewModel.toggleVoiceoverRecording() }
                }
            },
            onExtractVideoAudio = viewModel::extractAudioFromSelectedVideo,
            onAddSoundEffect = viewModel::addSoundEffectToTimeline,
            onUpdateClip = { updater -> viewModel.updateSelectedClip(reloadPreview = true, updater = updater) },
            onUpdateMasterVolumes = viewModel::setMasterVolumes
        )
        EditorToolTab.KEYFRAMES -> KeyframeStudioPanel(
            clip = ui.selectedClip,
            playheadMs = playheadMs,
            onAddKeyframe = viewModel::addKeyframeAtPlayhead,
            onDeleteKeyframe = viewModel::deleteKeyframe
        )
        EditorToolTab.CHROMA -> ChromaKeyPanel(
            clip = ui.selectedClip,
            onUpdateChromaKey = viewModel::updateSelectedChromaKey,
            onPickBackgroundMedia = onPickChromaBg
        )
    }
}

private fun toolTabIcon(tab: EditorToolTab): ImageVector = when (tab) {
    EditorToolTab.EDIT -> Icons.Filled.ContentCut
    EditorToolTab.TRANSFORM -> Icons.Filled.CropRotate
    EditorToolTab.SPEED -> Icons.Filled.Speed
    EditorToolTab.EFFECTS -> Icons.Filled.Tune
    EditorToolTab.TRANSITIONS -> Icons.Filled.AutoFixHigh
    EditorToolTab.TEXT -> Icons.Filled.TextFields
    EditorToolTab.AUDIO -> Icons.Filled.GraphicEq
    EditorToolTab.KEYFRAMES -> Icons.Filled.Key
    EditorToolTab.CHROMA -> Icons.Filled.FilterVintage
}
