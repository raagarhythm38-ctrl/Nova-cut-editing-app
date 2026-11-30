package com.example.novacut.export

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.novacut.core.NovaCutContainer
import kotlinx.coroutines.flow.first

@UnstableApi
class ExportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val projectId = inputData.getString(KEY_PROJECT_ID) ?: return Result.failure()
        val resName = inputData.getString(KEY_RESOLUTION) ?: ExportResolution.RES_1080P.name
        val fps = inputData.getInt(KEY_FPS, 30)
        val bitrateModeName = inputData.getString(KEY_BITRATE_MODE) ?: ExportBitrateMode.MEDIUM.name
        val customBitrate = inputData.getFloat(KEY_CUSTOM_BITRATE, 10f)

        val container = NovaCutContainer.get(applicationContext)
        val project = container.projectRepository.loadProject(projectId) ?: return Result.failure()
        val settings = ExportSettings(
            resolution = runCatching { ExportResolution.valueOf(resName) }.getOrDefault(ExportResolution.RES_1080P),
            fps = fps,
            bitrateMode = runCatching { ExportBitrateMode.valueOf(bitrateModeName) }.getOrDefault(ExportBitrateMode.MEDIUM),
            customBitrateMbps = customBitrate
        )

        container.videoExportEngine.startExport(project, settings)

        // Suspend until export reaches terminal state
        val terminal = container.videoExportEngine.state.first { state ->
            state is ExportUiState.Completed || state is ExportUiState.Failed || state is ExportUiState.Cancelled
        }
        return when (terminal) {
            is ExportUiState.Completed -> Result.success()
            else -> Result.failure()
        }
    }

    companion object {
        const val KEY_PROJECT_ID = "project_id"
        const val KEY_RESOLUTION = "resolution"
        const val KEY_FPS = "fps"
        const val KEY_BITRATE_MODE = "bitrate_mode"
        const val KEY_CUSTOM_BITRATE = "custom_bitrate"

        fun enqueue(context: Context, projectId: String, settings: ExportSettings) {
            val data = Data.Builder()
                .putString(KEY_PROJECT_ID, projectId)
                .putString(KEY_RESOLUTION, settings.resolution.name)
                .putInt(KEY_FPS, settings.fps)
                .putString(KEY_BITRATE_MODE, settings.bitrateMode.name)
                .putFloat(KEY_CUSTOM_BITRATE, settings.customBitrateMbps)
                .build()
            val req = OneTimeWorkRequestBuilder<ExportWorker>()
                .setInputData(data)
                .addTag("novacut_export")
                .build()
            WorkManager.getInstance(context).enqueue(req)
        }
    }
}
