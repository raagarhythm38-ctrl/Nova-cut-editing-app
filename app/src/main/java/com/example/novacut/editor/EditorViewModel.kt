package com.example.novacut.editor

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.example.novacut.audio.SoundEffectItem
import com.example.novacut.core.DeviceCapabilities
import com.example.novacut.core.NovaCutContainer
import com.example.novacut.domain.AspectRatioPreset
import com.example.novacut.domain.ChromaKeyConfig
import com.example.novacut.domain.ClipEffects
import com.example.novacut.domain.ClipKeyframe
import com.example.novacut.domain.ClipTransition
import com.example.novacut.domain.EasingType
import com.example.novacut.domain.KeyframeProperty
import com.example.novacut.domain.MediaClip
import com.example.novacut.domain.MediaType
import com.example.novacut.domain.ProjectDocument
import com.example.novacut.domain.TextLayer
import com.example.novacut.domain.TimelineOperations
import com.example.novacut.domain.TrackType
import com.example.novacut.domain.UndoRedoManager
import com.example.novacut.export.ExportSettings
import com.example.novacut.export.ExportUiState
import com.example.novacut.export.ExportWorker
import com.example.novacut.media.MediaImportResult
import com.example.novacut.media.PreviewPlaybackState
import com.example.novacut.media.VideoPreviewController
import com.example.novacut.settings.PreviewQuality
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class EditorToolTab(val label: String) {
    EDIT("Edit"),
    TRANSFORM("Transform"),
    SPEED("Speed"),
    EFFECTS("Effects"),
    TRANSITIONS("Transitions"),
    TEXT("Text"),
    AUDIO("Audio"),
    KEYFRAMES("Keyframes"),
    CHROMA("Chroma Key")
}

data class EditorUiState(
    val project: ProjectDocument? = null,
    val selectedClipId: String? = null,
    val selectedTextLayerId: String? = null,
    val activeTool: EditorToolTab = EditorToolTab.EDIT,
    val zoomScale: Float = 1f,
    val magneticSnapEnabled: Boolean = true,
    val beforeAfterCompare: Boolean = false,
    val isFullscreenPreview: Boolean = false,
    val previewQuality: PreviewQuality = PreviewQuality.BALANCED_720P,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val isRecordingVoiceover: Boolean = false,
    val voiceoverAmplitude: Float = 0f,
    val isListeningSpeech: Boolean = false,
    val speechPartialText: String = "",
    val showRecoveryPrompt: Boolean = false,
    val showExportSheet: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val capabilities: DeviceCapabilities? = null
) {
    val selectedClip: MediaClip?
        get() = selectedClipId?.let { id -> project?.findClipById(id)?.second }

    val selectedTextLayer: TextLayer?
        get() = selectedTextLayerId?.let { id -> project?.textLayers?.firstOrNull { it.id == id } }
}

@UnstableApi
class EditorViewModel(
    private val container: NovaCutContainer,
    val previewController: VideoPreviewController
) : ViewModel() {

    private val undoRedo = UndoRedoManager()

    private val _uiState = MutableStateFlow(EditorUiState(capabilities = container.deviceInspector.inspect()))
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    val playbackState: StateFlow<PreviewPlaybackState> = previewController.playbackState
    val exportState: StateFlow<ExportUiState> = container.videoExportEngine.state
    val soundEffects: List<SoundEffectItem> = container.soundEffectLibrary.presets

    private var autosaveJob: Job? = null
    private var playheadPollJob: Job? = null
    private var voiceoverPollJob: Job? = null
    private var currentProjectId: String? = null

    init {
        viewModelScope.launch {
            val prefs = container.settingsRepository.settingsFlow.first()
            _uiState.value = _uiState.value.copy(previewQuality = prefs.previewQuality)
            previewController.updatePreviewQuality(prefs.previewQuality)
        }
        startPlayheadPolling()
    }

    fun loadProject(projectId: String) {
        if (currentProjectId == projectId && _uiState.value.project != null) return
        currentProjectId = projectId
        viewModelScope.launch {
            val hasRecovery = container.projectRepository.hasRecoverySnapshot(projectId)
            val loaded = container.projectRepository.loadProject(projectId, preferRecovery = false)
                ?: container.projectRepository.createProject("New Project")
            undoRedo.clear()
            val firstClip = loaded.tracks.firstOrNull { it.type == TrackType.MAIN_VIDEO }?.clips?.firstOrNull()
            _uiState.value = _uiState.value.copy(
                project = loaded,
                selectedClipId = firstClip?.id,
                canUndo = false,
                canRedo = false,
                hasUnsavedChanges = false,
                showRecoveryPrompt = hasRecovery
            )
            previewController.loadProject(loaded, preservePlayheadMs = 0L)
        }
    }

    fun restoreRecoverySnapshot() {
        val id = currentProjectId ?: return
        viewModelScope.launch {
            val recovered = container.projectRepository.loadProject(id, preferRecovery = true)
            if (recovered != null) {
                _uiState.value = _uiState.value.copy(
                    project = recovered,
                    showRecoveryPrompt = false,
                    hasUnsavedChanges = true,
                    statusMessage = "Restored autosaved session."
                )
                previewController.loadProject(recovered)
            } else {
                _uiState.value = _uiState.value.copy(showRecoveryPrompt = false)
            }
        }
    }

    fun dismissRecoveryPrompt() {
        _uiState.value = _uiState.value.copy(showRecoveryPrompt = false)
    }

    private fun applyMutation(
        recordUndo: Boolean = true,
        reloadPreview: Boolean = true,
        mutate: (ProjectDocument) -> ProjectDocument
    ) {
        val current = _uiState.value.project ?: return
        val updated = mutate(current)
        if (updated == current) return
        if (recordUndo) {
            undoRedo.recordState(current)
        }
        _uiState.value = _uiState.value.copy(
            project = updated,
            canUndo = undoRedo.canUndo,
            canRedo = undoRedo.canRedo,
            hasUnsavedChanges = true
        )
        if (reloadPreview) {
            previewController.loadProject(updated, preservePlayheadMs = playbackState.value.playheadMs)
        }
        scheduleAutosave(updated)
    }

    private fun scheduleAutosave(doc: ProjectDocument) {
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(1_200L)
            container.projectRepository.writeAutosaveSnapshot(doc)
        }
    }

    fun saveProjectNow() {
        val doc = _uiState.value.project ?: return
        viewModelScope.launch {
            val firstVisual = doc.tracks.firstOrNull { it.type == TrackType.MAIN_VIDEO }?.clips?.firstOrNull()
            val thumb = firstVisual?.let {
                container.thumbnailCache.getOrCreateThumbnail(
                    it.uriString,
                    isImage = it.mediaType == MediaType.IMAGE
                )
            }
            container.projectRepository.saveProject(doc, thumbnailPath = thumb)
            _uiState.value = _uiState.value.copy(
                hasUnsavedChanges = false,
                statusMessage = "Project saved locally."
            )
        }
    }

    fun undo() {
        val current = _uiState.value.project ?: return
        val previous = undoRedo.undo(current) ?: return
        _uiState.value = _uiState.value.copy(
            project = previous,
            canUndo = undoRedo.canUndo,
            canRedo = undoRedo.canRedo,
            hasUnsavedChanges = true
        )
        previewController.loadProject(previous, preservePlayheadMs = playbackState.value.playheadMs)
        scheduleAutosave(previous)
    }

    fun redo() {
        val current = _uiState.value.project ?: return
        val next = undoRedo.redo(current) ?: return
        _uiState.value = _uiState.value.copy(
            project = next,
            canUndo = undoRedo.canUndo,
            canRedo = undoRedo.canRedo,
            hasUnsavedChanges = true
        )
        previewController.loadProject(next, preservePlayheadMs = playbackState.value.playheadMs)
        scheduleAutosave(next)
    }

    fun selectTool(tool: EditorToolTab) {
        _uiState.value = _uiState.value.copy(activeTool = tool)
    }

    fun selectClip(clipId: String?) {
        _uiState.value = _uiState.value.copy(selectedClipId = clipId, selectedTextLayerId = null)
    }

    fun selectTextLayer(layerId: String?) {
        _uiState.value = _uiState.value.copy(selectedTextLayerId = layerId)
    }

    fun setZoom(scale: Float) {
        _uiState.value = _uiState.value.copy(zoomScale = scale.coerceIn(0.4f, 4f))
    }

    fun toggleMagneticSnap() {
        _uiState.value = _uiState.value.copy(magneticSnapEnabled = !_uiState.value.magneticSnapEnabled)
    }

    fun toggleBeforeAfter() {
        _uiState.value = _uiState.value.copy(beforeAfterCompare = !_uiState.value.beforeAfterCompare)
    }

    fun setFullscreenPreview(fullscreen: Boolean) {
        _uiState.value = _uiState.value.copy(isFullscreenPreview = fullscreen)
    }

    fun setPreviewQuality(quality: PreviewQuality) {
        _uiState.value = _uiState.value.copy(previewQuality = quality)
        previewController.updatePreviewQuality(quality)
    }

    fun setAspectRatio(preset: AspectRatioPreset, customW: Int = 1920, customH: Int = 1080) {
        applyMutation(reloadPreview = false) { doc ->
            doc.copy(
                aspectRatio = preset,
                customAspectWidth = customW.coerceIn(256, 3840),
                customAspectHeight = customH.coerceIn(256, 3840)
            )
        }
    }

    // --- Media Import ---
    fun importMediaUris(uris: List<Uri>, preferredTrack: TrackType? = null) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val maxLayers = _uiState.value.capabilities?.recommendedMaxVideoLayers ?: 3
            var addedCount = 0
            val errors = mutableListOf<String>()
            var lastAddedId: String? = null

            for (uri in uris) {
                when (val result = container.mediaImportManager.importUri(uri)) {
                    is MediaImportResult.Success -> {
                        val targetTrack = preferredTrack ?: when (result.clip.mediaType) {
                            MediaType.VIDEO -> TrackType.MAIN_VIDEO
                            MediaType.IMAGE -> TrackType.MAIN_VIDEO
                            MediaType.AUDIO -> TrackType.MAIN_AUDIO
                        }
                        applyMutation { doc ->
                            TimelineOperations.addClipToTrack(doc, targetTrack, result.clip, maxLayers)
                        }
                        lastAddedId = result.clip.id
                        addedCount++
                    }
                    is MediaImportResult.UnsupportedFormat -> {
                        errors.add("${result.fileName}: ${result.reason}")
                    }
                }
            }

            if (lastAddedId != null) {
                _uiState.value = _uiState.value.copy(
                    selectedClipId = lastAddedId,
                    statusMessage = "Imported $addedCount clip(s) to timeline."
                )
            }
            if (errors.isNotEmpty()) {
                _uiState.value = _uiState.value.copy(errorMessage = errors.joinToString("\n"))
            }
        }
    }

    fun replaceSelectedClipMedia(uri: Uri) {
        val clipId = _uiState.value.selectedClipId ?: return
        viewModelScope.launch {
            when (val result = container.mediaImportManager.importUri(uri)) {
                is MediaImportResult.Success -> {
                    val c = result.clip
                    applyMutation { doc ->
                        TimelineOperations.replaceClipMedia(
                            project = doc,
                            clipId = clipId,
                            newUriString = c.uriString,
                            newDisplayName = c.displayName,
                            newSourceDurationMs = c.sourceDurationMs,
                            newWidth = c.width,
                            newHeight = c.height,
                            newFileSize = c.fileSizeBytes
                        )
                    }
                    _uiState.value = _uiState.value.copy(statusMessage = "Replaced clip with ${c.displayName}")
                }
                is MediaImportResult.UnsupportedFormat -> {
                    _uiState.value = _uiState.value.copy(errorMessage = result.reason)
                }
            }
        }
    }

    // --- Core Timeline & Edit Tools ---
    fun splitSelectedClipAtPlayhead() {
        val clipId = _uiState.value.selectedClipId ?: return
        val pos = playbackState.value.playheadMs
        applyMutation { doc -> TimelineOperations.splitClipAt(doc, clipId, pos) }
    }

    fun trimSelectedClip(newStartMs: Long, newEndMs: Long) {
        val clipId = _uiState.value.selectedClipId ?: return
        applyMutation { doc -> TimelineOperations.trimClip(doc, clipId, newStartMs, newEndMs) }
    }

    fun moveClip(clipId: String, newTimelineStartMs: Long) {
        applyMutation { doc ->
            TimelineOperations.moveClip(
                project = doc,
                clipId = clipId,
                proposedStartMs = newTimelineStartMs,
                magneticSnapEnabled = _uiState.value.magneticSnapEnabled,
                playheadMs = playbackState.value.playheadMs
            )
        }
    }

    fun reorderSelectedClip(moveEarlier: Boolean) {
        val clipId = _uiState.value.selectedClipId ?: return
        applyMutation { doc -> TimelineOperations.reorderClipInTrack(doc, clipId, moveEarlier) }
    }

    fun duplicateSelectedClip() {
        val clipId = _uiState.value.selectedClipId ?: return
        applyMutation { doc -> TimelineOperations.duplicateClip(doc, clipId) }
    }

    fun mergeSelectedWithNext() {
        val clipId = _uiState.value.selectedClipId ?: return
        val beforeCount = _uiState.value.project?.totalClipCount ?: 0
        applyMutation { doc -> TimelineOperations.mergeWithNextClip(doc, clipId) }
        val afterCount = _uiState.value.project?.totalClipCount ?: 0
        if (afterCount == beforeCount) {
            _uiState.value = _uiState.value.copy(
                statusMessage = "Merge joins adjacent split segments from the same clip."
            )
        }
    }

    fun insertFreezeFrameAtPlayhead() {
        val clipId = _uiState.value.selectedClipId ?: return
        applyMutation { doc ->
            TimelineOperations.insertFreezeFrame(doc, clipId, playbackState.value.playheadMs)
        }
        _uiState.value = _uiState.value.copy(statusMessage = "Inserted 2.0s freeze frame.")
    }

    fun deleteSelectedClip() {
        val clipId = _uiState.value.selectedClipId ?: return
        applyMutation { doc -> TimelineOperations.deleteClip(doc, clipId) }
        val next = _uiState.value.project?.tracks?.firstOrNull { it.type == TrackType.MAIN_VIDEO }?.clips?.firstOrNull()
        _uiState.value = _uiState.value.copy(selectedClipId = next?.id)
    }

    fun updateSelectedClip(reloadPreview: Boolean = false, updater: (MediaClip) -> MediaClip) {
        val clipId = _uiState.value.selectedClipId ?: return
        applyMutation(reloadPreview = reloadPreview) { doc ->
            TimelineOperations.updateClip(doc, clipId, updater)
        }
    }

    fun updateSelectedEffects(effects: ClipEffects) {
        updateSelectedClip(reloadPreview = false) { it.copy(effects = effects) }
    }

    fun updateSelectedTransition(transition: ClipTransition) {
        updateSelectedClip(reloadPreview = false) { it.copy(transitionIn = transition) }
    }

    fun updateSelectedChromaKey(config: ChromaKeyConfig) {
        updateSelectedClip(reloadPreview = false) { it.copy(chromaKey = config) }
    }

    fun setSelectedSpeed(speed: Float, preservePitch: Boolean) {
        val clamped = speed.coerceIn(0.25f, 4f)
        updateSelectedClip(reloadPreview = true) { it.copy(speed = clamped, preservePitch = preservePitch) }
        previewController.setPreviewSpeed(clamped, preservePitch)
    }

    fun setMasterVolumes(videoVol: Float, audioVol: Float) {
        applyMutation(reloadPreview = true) { doc ->
            doc.copy(
                videoMasterVolume = videoVol.coerceIn(0f, 2f),
                audioMasterVolume = audioVol.coerceIn(0f, 2f)
            )
        }
    }

    // --- Track Controls ---
    fun toggleTrackVisibility(trackId: String) =
        applyMutation(reloadPreview = false) { TimelineOperations.toggleTrackVisibility(it, trackId) }

    fun toggleTrackMute(trackId: String) =
        applyMutation(reloadPreview = true) { TimelineOperations.toggleTrackMute(it, trackId) }

    fun toggleTrackLock(trackId: String) =
        applyMutation(reloadPreview = false) { TimelineOperations.toggleTrackLock(it, trackId) }

    // --- Keyframes ---
    fun addKeyframeAtPlayhead(property: KeyframeProperty, value: Float, easing: EasingType) {
        val clip = _uiState.value.selectedClip ?: return
        val localOffset = (playbackState.value.playheadMs - clip.timelineStartMs).coerceIn(0L, clip.effectiveDurationMs)
        val kf = ClipKeyframe(timeOffsetMs = localOffset, property = property, value = value, easing = easing)
        applyMutation(reloadPreview = false) { doc ->
            TimelineOperations.addOrUpdateKeyframe(doc, clip.id, kf)
        }
    }

    fun deleteKeyframe(keyframeId: String) {
        val clipId = _uiState.value.selectedClipId ?: return
        applyMutation(reloadPreview = false) { doc ->
            TimelineOperations.deleteKeyframe(doc, clipId, keyframeId)
        }
    }

    // --- Text & Captions ---
    fun addTextOrCaption(text: String, isCaption: Boolean) {
        val start = playbackState.value.playheadMs
        val layer = TextLayer(
            text = text.ifBlank { if (isCaption) "New Subtitle" else "NovaCut Title" },
            trackType = if (isCaption) TrackType.CAPTIONS else TrackType.TEXT,
            startMs = start,
            endMs = start + 3_000L,
            positionY = if (isCaption) 0.86f else 0.50f,
            fontSizeSp = if (isCaption) 22f else 32f
        )
        applyMutation(reloadPreview = false) { TimelineOperations.addTextLayer(it, layer) }
        _uiState.value = _uiState.value.copy(selectedTextLayerId = layer.id)
    }

    fun updateSelectedTextLayer(updater: (TextLayer) -> TextLayer) {
        val id = _uiState.value.selectedTextLayerId ?: return
        applyMutation(reloadPreview = false) { TimelineOperations.updateTextLayer(it, id, updater) }
    }

    fun deleteSelectedTextLayer() {
        val id = _uiState.value.selectedTextLayerId ?: return
        applyMutation(reloadPreview = false) { TimelineOperations.deleteTextLayer(it, id) }
        _uiState.value = _uiState.value.copy(selectedTextLayerId = null)
    }

    fun startSpeechCaptionCapture(languageTag: String) {
        _uiState.value = _uiState.value.copy(isListeningSpeech = true, speechPartialText = "")
        container.speechCaptioner.startListening(
            languageTag = languageTag,
            onPartial = { partial ->
                _uiState.value = _uiState.value.copy(speechPartialText = partial)
            },
            onFinalResult = { finalText ->
                _uiState.value = _uiState.value.copy(isListeningSpeech = false, speechPartialText = "")
                addTextOrCaption(finalText, isCaption = true)
                _uiState.value = _uiState.value.copy(statusMessage = "Caption added from speech.")
            },
            onError = { err ->
                _uiState.value = _uiState.value.copy(isListeningSpeech = false, errorMessage = err)
            }
        )
    }

    fun stopSpeechCaptionCapture() {
        container.speechCaptioner.stopListening()
        _uiState.value = _uiState.value.copy(isListeningSpeech = false)
    }

    // --- Audio Studio ---
    fun toggleVoiceoverRecording() {
        if (_uiState.value.isRecordingVoiceover) {
            voiceoverPollJob?.cancel()
            val result = container.voiceoverRecorder.stopRecording()
            _uiState.value = _uiState.value.copy(isRecordingVoiceover = false, voiceoverAmplitude = 0f)
            if (result != null) {
                val (file, durationMs) = result
                val clip = MediaClip(
                    uriString = Uri.fromFile(file).toString(),
                    displayName = "Voiceover (${file.nameWithoutExtension.takeLast(4)})",
                    mediaType = MediaType.AUDIO,
                    sourceDurationMs = durationMs,
                    trimStartMs = 0L,
                    trimEndMs = durationMs,
                    timelineStartMs = playbackState.value.playheadMs,
                    fileSizeBytes = file.length()
                )
                applyMutation { TimelineOperations.addClipToTrack(it, TrackType.VOICEOVER, clip) }
                _uiState.value = _uiState.value.copy(statusMessage = "Voiceover added to timeline.")
            }
        } else {
            val started = container.voiceoverRecorder.startRecording()
            if (started.isSuccess) {
                _uiState.value = _uiState.value.copy(isRecordingVoiceover = true)
                voiceoverPollJob?.cancel()
                voiceoverPollJob = viewModelScope.launch {
                    while (isActive && _uiState.value.isRecordingVoiceover) {
                        _uiState.value = _uiState.value.copy(
                            voiceoverAmplitude = container.voiceoverRecorder.readAmplitudeNormalized()
                        )
                        delay(80L)
                    }
                }
            } else {
                _uiState.value = _uiState.value.copy(
                    errorMessage = "Could not start microphone recording: ${started.exceptionOrNull()?.localizedMessage}"
                )
            }
        }
    }

    fun extractAudioFromSelectedVideo() {
        val clip = _uiState.value.selectedClip ?: return
        if (clip.mediaType != MediaType.VIDEO) {
            _uiState.value = _uiState.value.copy(errorMessage = "Select a video clip first to extract its audio.")
            return
        }
        viewModelScope.launch {
            val result = container.audioExtractor.extractAudioFromVideo(Uri.parse(clip.uriString), clip.displayName)
            result.onSuccess { outFile ->
                val audioClip = MediaClip(
                    uriString = Uri.fromFile(outFile).toString(),
                    displayName = "${clip.displayName} (Audio)",
                    mediaType = MediaType.AUDIO,
                    sourceDurationMs = clip.sourceDurationMs,
                    trimStartMs = clip.trimStartMs,
                    trimEndMs = clip.trimEndMs,
                    timelineStartMs = clip.timelineStartMs,
                    fileSizeBytes = outFile.length()
                )
                applyMutation { doc ->
                    val mutedVid = TimelineOperations.updateClip(doc, clip.id) { it.copy(isMuted = true) }
                    TimelineOperations.addClipToTrack(mutedVid, TrackType.MAIN_AUDIO, audioClip)
                }
                _uiState.value = _uiState.value.copy(statusMessage = "Audio extracted to Main Audio track.")
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(errorMessage = err.localizedMessage ?: "Audio extraction failed.")
            }
        }
    }

    fun addSoundEffectToTimeline(sfx: SoundEffectItem) {
        viewModelScope.launch {
            val wavFile = container.soundEffectLibrary.getOrGenerateWavFile(sfx)
            val clip = MediaClip(
                uriString = Uri.fromFile(wavFile).toString(),
                displayName = sfx.title,
                mediaType = MediaType.AUDIO,
                sourceDurationMs = sfx.durationMs,
                trimStartMs = 0L,
                trimEndMs = sfx.durationMs,
                timelineStartMs = playbackState.value.playheadMs,
                fileSizeBytes = wavFile.length()
            )
            applyMutation { TimelineOperations.addClipToTrack(it, TrackType.ADDITIONAL_AUDIO, clip) }
            _uiState.value = _uiState.value.copy(statusMessage = "Added SFX: ${sfx.title}")
        }
    }

    // --- Export ---
    fun openExportSheet(open: Boolean) {
        if (open) previewController.pause()
        _uiState.value = _uiState.value.copy(showExportSheet = open)
        if (!open && exportState.value !is ExportUiState.Exporting) {
            container.videoExportEngine.resetState()
        }
    }

    fun startRealExport(context: android.content.Context, settings: ExportSettings, runInBackground: Boolean) {
        val doc = _uiState.value.project ?: return
        viewModelScope.launch {
            container.projectRepository.saveProject(doc)
            if (runInBackground) {
                ExportWorker.enqueue(context, doc.id, settings)
            } else {
                container.videoExportEngine.startExport(doc, settings)
            }
        }
    }

    fun cancelExport() {
        container.videoExportEngine.cancelExport()
    }

    fun clearNotices() {
        _uiState.value = _uiState.value.copy(statusMessage = null, errorMessage = null)
    }

    private fun startPlayheadPolling() {
        playheadPollJob?.cancel()
        playheadPollJob = viewModelScope.launch {
            while (isActive) {
                if (playbackState.value.isPlaying) {
                    previewController.pollCurrentTimelinePosition()
                }
                delay(50L)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        playheadPollJob?.cancel()
        voiceoverPollJob?.cancel()
        container.voiceoverRecorder.stopAndDiscard()
        container.speechCaptioner.stopListening()
        previewController.release()
    }
}
