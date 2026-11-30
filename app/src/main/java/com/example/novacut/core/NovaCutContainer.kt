package com.example.novacut.core

import android.content.Context
import androidx.media3.common.util.UnstableApi
import com.example.novacut.ai.OfflineMediaAnalyzer
import com.example.novacut.ai.OnlineGeminiAiService
import com.example.novacut.audio.NativeAudioExtractor
import com.example.novacut.audio.SoundEffectLibrary
import com.example.novacut.audio.VoiceoverRecorder
import com.example.novacut.captions.OnDeviceSpeechCaptioner
import com.example.novacut.data.NovaCutDatabase
import com.example.novacut.data.ProjectRepository
import com.example.novacut.export.VideoExportEngine
import com.example.novacut.media.MediaImportManager
import com.example.novacut.settings.SettingsRepository
import com.example.novacut.storage.StorageManager
import com.example.novacut.storage.ThumbnailCache

@UnstableApi
class NovaCutContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: NovaCutDatabase by lazy { NovaCutDatabase.getInstance(appContext) }
    val storageManager: StorageManager by lazy { StorageManager(appContext) }
    val thumbnailCache: ThumbnailCache by lazy { ThumbnailCache(appContext, storageManager) }
    val projectRepository: ProjectRepository by lazy { ProjectRepository(appContext, database.projectDao()) }
    val mediaImportManager: MediaImportManager by lazy { MediaImportManager(appContext, thumbnailCache) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }
    val deviceInspector: DeviceCapabilityInspector by lazy { DeviceCapabilityInspector(appContext) }
    val voiceoverRecorder: VoiceoverRecorder by lazy { VoiceoverRecorder(appContext, storageManager) }
    val audioExtractor: NativeAudioExtractor by lazy { NativeAudioExtractor(appContext, storageManager) }
    val soundEffectLibrary: SoundEffectLibrary by lazy { SoundEffectLibrary(storageManager) }
    val speechCaptioner: OnDeviceSpeechCaptioner by lazy { OnDeviceSpeechCaptioner(appContext) }
    val offlineMediaAnalyzer: OfflineMediaAnalyzer by lazy { OfflineMediaAnalyzer(appContext) }
    val onlineGeminiAiService: OnlineGeminiAiService by lazy { OnlineGeminiAiService(appContext) }
    val videoExportEngine: VideoExportEngine by lazy { VideoExportEngine(appContext, storageManager) }

    companion object {
        @Volatile
        private var instance: NovaCutContainer? = null

        fun get(context: Context): NovaCutContainer {
            return instance ?: synchronized(this) {
                instance ?: NovaCutContainer(context).also { instance = it }
            }
        }
    }
}
