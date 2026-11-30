package com.example.novacut.editor

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.example.novacut.ai.OfflineAnalysisReport
import com.example.novacut.ai.OnlineAiStreamState
import com.example.novacut.ai.OnlineAiTaskType
import com.example.novacut.core.DeviceCapabilities
import com.example.novacut.core.NovaCutContainer
import com.example.novacut.data.ProjectEntity
import com.example.novacut.domain.AspectRatioPreset
import com.example.novacut.domain.MediaType
import com.example.novacut.domain.ProjectDocument
import com.example.novacut.domain.TimelineOperations
import com.example.novacut.domain.TrackType
import com.example.novacut.media.MediaImportResult
import com.example.novacut.settings.AppLanguage
import com.example.novacut.settings.AppThemeMode
import com.example.novacut.settings.ExportQualityPreset
import com.example.novacut.settings.PreviewQuality
import com.example.novacut.settings.UserSettings
import com.example.novacut.storage.StorageSummary
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@UnstableApi
class HomeViewModel(private val container: NovaCutContainer) : ViewModel() {

    val allProjects: StateFlow<List<ProjectEntity>> = container.projectRepository.allProjects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val draftProjects: StateFlow<List<ProjectEntity>> = container.projectRepository.draftProjects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _storageSummary = MutableStateFlow<StorageSummary?>(null)
    val storageSummary: StateFlow<StorageSummary?> = _storageSummary.asStateFlow()

    private val _deviceCapabilities = MutableStateFlow(container.deviceInspector.inspect())
    val deviceCapabilities: StateFlow<DeviceCapabilities> = _deviceCapabilities.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    init {
        refreshDiagnostics()
    }

    fun refreshDiagnostics() {
        viewModelScope.launch {
            _storageSummary.value = container.storageManager.getStorageSummary()
            _deviceCapabilities.value = container.deviceInspector.inspect()
        }
    }

    fun createNewProject(
        name: String,
        aspectRatio: AspectRatioPreset,
        fps: Int,
        onCreated: (String) -> Unit
    ) {
        viewModelScope.launch {
            val doc = container.projectRepository.createProject(name, aspectRatio, fps)
            refreshDiagnostics()
            onCreated(doc.id)
        }
    }

    fun createProjectFromImportedUris(
        uris: List<Uri>,
        onCreated: (String) -> Unit
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var doc = container.projectRepository.createProject(
                name = "Edit ${android.text.format.DateFormat.format("MMM dd HH:mm", System.currentTimeMillis())}",
                aspectRatio = AspectRatioPreset.RATIO_16_9
            )
            var thumbPath: String? = null
            val errors = mutableListOf<String>()

            for (uri in uris) {
                when (val result = container.mediaImportManager.importUri(uri)) {
                    is MediaImportResult.Success -> {
                        if (thumbPath == null && result.thumbnailPath != null) {
                            thumbPath = result.thumbnailPath
                        }
                        val trackType = when (result.clip.mediaType) {
                            MediaType.VIDEO -> TrackType.MAIN_VIDEO
                            MediaType.IMAGE -> TrackType.MAIN_VIDEO
                            MediaType.AUDIO -> TrackType.MAIN_AUDIO
                        }
                        doc = TimelineOperations.addClipToTrack(doc, trackType, result.clip)
                    }
                    is MediaImportResult.UnsupportedFormat -> {
                        errors.add("${result.fileName}: ${result.reason}")
                    }
                }
            }

            if (errors.isNotEmpty()) {
                _statusBanner.value = errors.joinToString("\n")
            }
            container.projectRepository.saveProject(doc, thumbnailPath = thumbPath)
            refreshDiagnostics()
            onCreated(doc.id)
        }
    }

    fun renameProject(projectId: String, newName: String) {
        viewModelScope.launch {
            container.projectRepository.renameProject(projectId, newName)
        }
    }

    fun duplicateProject(projectId: String) {
        viewModelScope.launch {
            container.projectRepository.duplicateProject(projectId)
            refreshDiagnostics()
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            container.projectRepository.deleteProject(projectId)
            refreshDiagnostics()
        }
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }
}

@UnstableApi
class SettingsViewModel(private val container: NovaCutContainer) : ViewModel() {

    val settings: StateFlow<UserSettings> = container.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _storageSummary = MutableStateFlow<StorageSummary?>(null)
    val storageSummary: StateFlow<StorageSummary?> = _storageSummary.asStateFlow()

    private val _capabilities = MutableStateFlow(container.deviceInspector.inspect())
    val capabilities: StateFlow<DeviceCapabilities> = _capabilities.asStateFlow()

    private val _cacheClearedMessage = MutableStateFlow<String?>(null)
    val cacheClearedMessage: StateFlow<String?> = _cacheClearedMessage.asStateFlow()

    init {
        refreshStorage()
    }

    fun refreshStorage() {
        viewModelScope.launch {
            _storageSummary.value = container.storageManager.getStorageSummary()
            _capabilities.value = container.deviceInspector.inspect()
        }
    }

    fun setTheme(mode: AppThemeMode) = viewModelScope.launch { container.settingsRepository.setThemeMode(mode) }
    fun setLanguage(lang: AppLanguage) = viewModelScope.launch { container.settingsRepository.setLanguage(lang) }
    fun setDefaultResolution(h: Int) = viewModelScope.launch { container.settingsRepository.setDefaultResolution(h) }
    fun setDefaultFps(fps: Int) = viewModelScope.launch { container.settingsRepository.setDefaultFrameRate(fps) }
    fun setPreviewQuality(q: PreviewQuality) = viewModelScope.launch { container.settingsRepository.setPreviewQuality(q) }
    fun setExportQuality(q: ExportQualityPreset) = viewModelScope.launch { container.settingsRepository.setExportQuality(q) }
    fun setOnlineAiEnabled(enabled: Boolean) = viewModelScope.launch { container.settingsRepository.setOnlineAiEnabled(enabled) }
    fun setOnlineAiConsent(accepted: Boolean) = viewModelScope.launch { container.settingsRepository.setOnlineAiConsentAccepted(accepted) }
    fun setHardwareDecode(enabled: Boolean) = viewModelScope.launch { container.settingsRepository.setHardwareDecodingEnabled(enabled) }
    fun setLowRamMode(enabled: Boolean) = viewModelScope.launch { container.settingsRepository.setLowRamOptimizationEnabled(enabled) }

    fun clearTemporaryFiles() {
        viewModelScope.launch {
            val freed = container.storageManager.clearTemporaryFiles()
            container.thumbnailCache.clearMemory()
            _storageSummary.value = container.storageManager.getStorageSummary()
            _cacheClearedMessage.value = "Cleared ${com.example.novacut.core.TimeFormatters.formatFileSize(freed)} of temporary cache & export files."
        }
    }

    fun clearMessage() {
        _cacheClearedMessage.value = null
    }
}

@UnstableApi
class AiStudioViewModel(private val container: NovaCutContainer) : ViewModel() {

    val settings: StateFlow<UserSettings> = container.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _activeProject = MutableStateFlow<ProjectDocument?>(null)
    val activeProject: StateFlow<ProjectDocument?> = _activeProject.asStateFlow()

    private val _offlineLoading = MutableStateFlow(false)
    val offlineLoading: StateFlow<Boolean> = _offlineLoading.asStateFlow()

    private val _offlineReport = MutableStateFlow<OfflineAnalysisReport?>(null)
    val offlineReport: StateFlow<OfflineAnalysisReport?> = _offlineReport.asStateFlow()

    private val _selectedOnlineTask = MutableStateFlow(OnlineAiTaskType.EDITING_SUGGESTIONS)
    val selectedOnlineTask: StateFlow<OnlineAiTaskType> = _selectedOnlineTask.asStateFlow()

    private val _onlineState = MutableStateFlow<OnlineAiStreamState>(OnlineAiStreamState.Idle)
    val onlineState: StateFlow<OnlineAiStreamState> = _onlineState.asStateFlow()

    private val _speechStatus = MutableStateFlow<String?>(null)
    val speechStatus: StateFlow<String?> = _speechStatus.asStateFlow()

    private val _capturedTranscript = MutableStateFlow("")
    val capturedTranscript: StateFlow<String> = _capturedTranscript.asStateFlow()

    val isSpeechAvailable: Boolean get() = container.speechCaptioner.isAvailable()

    private var onlineJob: Job? = null

    fun loadContextProject(projectId: String?) {
        if (projectId.isNullOrBlank()) return
        viewModelScope.launch {
            _activeProject.value = container.projectRepository.loadProject(projectId)
        }
    }

    fun runOfflineAnalysis() {
        viewModelScope.launch {
            _offlineLoading.value = true
            val project = _activeProject.value
            val firstClip = project?.tracks?.firstOrNull { it.type == TrackType.MAIN_VIDEO }?.clips?.firstOrNull()
            _offlineReport.value = container.offlineMediaAnalyzer.analyzeClipAndProject(firstClip, project)
            _offlineLoading.value = false
        }
    }

    fun startSpeechDictation(languageTag: String) {
        _speechStatus.value = "Listening via on-device SpeechRecognizer..."
        container.speechCaptioner.startListening(
            languageTag = languageTag,
            onPartial = { partial -> _capturedTranscript.value = partial },
            onFinalResult = { finalText ->
                _capturedTranscript.value = finalText
                _speechStatus.value = "Captured transcript locally."
            },
            onError = { err -> _speechStatus.value = err }
        )
    }

    fun stopSpeechDictation() {
        container.speechCaptioner.stopListening()
        _speechStatus.value = null
    }

    fun selectOnlineTask(task: OnlineAiTaskType) {
        _selectedOnlineTask.value = task
    }

    fun enableOnlineAiWithConsent() {
        viewModelScope.launch {
            container.settingsRepository.setOnlineAiConsentAccepted(true)
            container.settingsRepository.setOnlineAiEnabled(true)
        }
    }

    fun disableOnlineAi() {
        onlineJob?.cancel()
        viewModelScope.launch {
            container.settingsRepository.setOnlineAiEnabled(false)
        }
    }

    fun runOnlineGeminiTask(prompt: String, targetLanguage: String = "Hindi") {
        val currentSettings = settings.value
        if (!currentSettings.onlineAiEnabled || !currentSettings.onlineAiConsentAccepted) {
            _onlineState.value = OnlineAiStreamState.Error(
                "Online Gemini AI is disabled. Enable it above after reviewing the data privacy disclosure."
            )
            return
        }
        onlineJob?.cancel()
        onlineJob = viewModelScope.launch {
            container.onlineGeminiAiService
                .runTaskStream(
                    taskType = _selectedOnlineTask.value,
                    userPrompt = prompt,
                    project = _activeProject.value,
                    targetLanguage = targetLanguage
                )
                .collect { state ->
                    _onlineState.value = state
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        container.speechCaptioner.stopListening()
        onlineJob?.cancel()
    }
}
