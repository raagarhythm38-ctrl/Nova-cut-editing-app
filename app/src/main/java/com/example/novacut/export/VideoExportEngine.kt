package com.example.novacut.export

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.example.novacut.audio.VolumeAndFadeAudioProcessor
import com.example.novacut.domain.AspectRatioPreset
import com.example.novacut.domain.MediaClip
import com.example.novacut.domain.MediaType
import com.example.novacut.domain.ProjectDocument
import com.example.novacut.domain.TrackType
import com.example.novacut.effects.Media3EffectFactory
import com.example.novacut.storage.StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

enum class ExportResolution(val label: String, val shortSide: Int, val longSide: Int) {
    RES_480P("480p SD", 480, 854),
    RES_720P("720p HD", 720, 1280),
    RES_1080P("1080p Full HD", 1080, 1920),
    RES_4K("4K UHD", 2160, 3840)
}

enum class ExportBitrateMode(val label: String, val mbps: Float) {
    LOW("Low (4 Mbps)", 4f),
    MEDIUM("Medium (8 Mbps)", 8f),
    HIGH("High (14 Mbps)", 14f),
    CUSTOM("Custom", 10f)
}

data class ExportSettings(
    val resolution: ExportResolution = ExportResolution.RES_1080P,
    val fps: Int = 30,
    val bitrateMode: ExportBitrateMode = ExportBitrateMode.MEDIUM,
    val customBitrateMbps: Float = 10f
) {
    val effectiveBitrateMbps: Float
        get() = if (bitrateMode == ExportBitrateMode.CUSTOM) customBitrateMbps.coerceIn(1f, 35f) else bitrateMode.mbps

    fun estimateSizeBytes(durationMs: Long): Long {
        val seconds = (durationMs / 1000.0).coerceAtLeast(0.5)
        val totalBitsPerSecond = (effectiveBitrateMbps * 1_000_000.0) + 128_000.0 // Video + 128kbps AAC
        return ((totalBitsPerSecond / 8.0) * seconds).toLong()
    }

    fun targetDimensions(aspectRatio: AspectRatioPreset, customW: Int, customH: Int): Pair<Int, Int> {
        val r = aspectRatio.ratio(customW, customH)
        return if (r >= 1f) {
            val h = resolution.shortSide
            val w = ((h * r).toInt() / 2) * 2
            w.coerceAtLeast(256) to h
        } else {
            val w = resolution.shortSide
            val h = ((w / r).toInt() / 2) * 2
            w to h.coerceAtLeast(256)
        }
    }
}

data class ExportValidationReport(
    val fileSizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val savedGalleryUri: String?,
    val localFilePath: String
)

sealed interface ExportUiState {
    data object Idle : ExportUiState
    data class Exporting(val progressPercent: Int, val stage: String) : ExportUiState
    data class Completed(val report: ExportValidationReport) : ExportUiState
    data class Failed(val message: String) : ExportUiState
    data object Cancelled : ExportUiState
}

@UnstableApi
class VideoExportEngine(
    private val context: Context,
    private val storageManager: StorageManager
) {
    private val _state = MutableStateFlow<ExportUiState>(ExportUiState.Idle)
    val state: StateFlow<ExportUiState> = _state.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeTransformer: Transformer? = null
    private var progressRunnable: Runnable? = null
    private var activeTempOutput: File? = null

    fun resetState() {
        _state.value = ExportUiState.Idle
    }

    fun cancelExport() {
        stopProgressPolling()
        mainHandler.post {
            runCatching { activeTransformer?.cancel() }
            activeTransformer = null
            activeTempOutput?.delete()
            activeTempOutput = null
            _state.value = ExportUiState.Cancelled
        }
    }

    suspend fun startExport(
        project: ProjectDocument,
        settings: ExportSettings
    ) {
        val mainTrack = project.tracks.firstOrNull { it.type == TrackType.MAIN_VIDEO }
        val mainClips = mainTrack?.clips?.filter { !it.isMissingFile }.orEmpty()
        if (mainClips.isEmpty()) {
            _state.value = ExportUiState.Failed("Add at least one valid video or image clip to Main Video before exporting.")
            return
        }

        val summary = storageManager.getStorageSummary()
        val estBytes = settings.estimateSizeBytes(project.totalDurationMs)
        if (summary.deviceAvailableBytes < estBytes + 100L * 1024L * 1024L) {
            _state.value = ExportUiState.Failed(
                "Not enough free storage space for export. Free up space and try again."
            )
            return
        }

        _state.value = ExportUiState.Exporting(2, "Preparing timeline composition...")

        val (targetW, targetH) = settings.targetDimensions(
            project.aspectRatio,
            project.customAspectWidth,
            project.customAspectHeight
        )

        val editedMainItems = withContext(Dispatchers.IO) {
            mainClips.mapNotNull { clip ->
                buildEditedMediaItem(
                    project = project,
                    clip = clip,
                    trackMuted = mainTrack?.isMuted == true,
                    trackVolume = (mainTrack?.volume ?: 1f) * project.videoMasterVolume * project.masterVolume,
                    targetW = targetW,
                    targetH = targetH,
                    fps = settings.fps
                )
            }
        }

        if (editedMainItems.isEmpty()) {
            _state.value = ExportUiState.Failed("No exportable media items could be prepared.")
            return
        }

        val sequences = mutableListOf<EditedMediaItemSequence>()
        sequences.add(EditedMediaItemSequence.Builder(editedMainItems).build())

        // Mix active audio tracks (Main Audio, Music/SFX, Voiceover) via real Media3 Composition sequences
        val audioTracks = project.tracks.filter {
            it.type in setOf(TrackType.MAIN_AUDIO, TrackType.ADDITIONAL_AUDIO, TrackType.VOICEOVER) &&
                !it.isMuted && it.clips.any { c -> !c.isMissingFile }
        }
        for (audioTrack in audioTracks) {
            val audioItems = audioTrack.clips.filter { !it.isMissingFile }.map { clip ->
                val clipVol = if (clip.isMuted) 0f else clip.volume * audioTrack.volume * project.audioMasterVolume * project.masterVolume
                val audioProcessors = buildList {
                    if (clip.speed != 1f) {
                        add(SonicAudioProcessor().apply {
                            setSpeed(clip.speed.coerceIn(0.25f, 4f))
                            setPitch(if (clip.preservePitch) 1f else clip.speed.coerceIn(0.25f, 4f))
                        })
                    }
                    add(
                        VolumeAndFadeAudioProcessor(
                            volume = clipVol,
                            durationMs = clip.effectiveDurationMs,
                            fadeInMs = clip.fadeInMs,
                            fadeOutMs = clip.fadeOutMs
                        )
                    )
                }
                val item = MediaItem.Builder()
                    .setUri(Uri.parse(clip.uriString))
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(clip.trimStartMs)
                            .setEndPositionMs(clip.trimEndMs)
                            .build()
                    )
                    .build()
                EditedMediaItem.Builder(item)
                    .setRemoveVideo(true)
                    .setEffects(Effects(audioProcessors, emptyList()))
                    .build()
            }
            if (audioItems.isNotEmpty()) {
                sequences.add(EditedMediaItemSequence.Builder(audioItems).build())
            }
        }

        val globalPresentation = Presentation.createForWidthAndHeight(
            targetW,
            targetH,
            Presentation.LAYOUT_SCALE_TO_FIT
        )
        val composition = Composition.Builder(sequences)
            .setEffects(Effects(emptyList(), listOf(globalPresentation)))
            .build()

        val safeFileName = project.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "NovaCut" }
        val outputFile = File(storageManager.tempExportsDir, "${safeFileName}_${System.currentTimeMillis()}.mp4")
        activeTempOutput = outputFile

        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate((settings.effectiveBitrateMbps * 1_000_000f).toInt())
                    .build()
            )
            .setEnableFallback(true)
            .build()

        mainHandler.post {
            try {
                val transformer = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .setEncoderFactory(encoderFactory)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            stopProgressPolling()
                            activeTransformer = null
                            finalizeAndValidateExport(outputFile, "${safeFileName}_${System.currentTimeMillis()}.mp4")
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            stopProgressPolling()
                            activeTransformer = null
                            Log.e(TAG, "Transformer export failed", exportException)
                            outputFile.delete()
                            _state.value = ExportUiState.Failed(
                                "Export failed (${exportException.errorCodeName}): ${exportException.localizedMessage ?: "Check codec or clip format."}"
                            )
                        }
                    })
                    .build()

                activeTransformer = transformer
                _state.value = ExportUiState.Exporting(5, "Encoding H.264 MP4 + AAC...")
                transformer.start(composition, outputFile.absolutePath)
                startProgressPolling(transformer)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start Media3 Transformer", e)
                _state.value = ExportUiState.Failed(e.localizedMessage ?: "Could not start video encoder.")
            }
        }
    }

    private fun buildEditedMediaItem(
        project: ProjectDocument,
        clip: MediaClip,
        trackMuted: Boolean,
        trackVolume: Float,
        targetW: Int,
        targetH: Int,
        fps: Int
    ): EditedMediaItem? {
        val overlappingText = project.textLayers.filter { layer ->
            layer.endMs > clip.timelineStartMs && layer.startMs < clip.timelineEndMs
        }

        val videoEffects = Media3EffectFactory.buildClipVideoEffects(
            context = context,
            clip = clip,
            overlappingTextLayers = overlappingText,
            targetWidth = targetW,
            targetHeight = targetH
        ).toMutableList()

        val audioProcessors = mutableListOf<androidx.media3.common.audio.AudioProcessor>()

        // Handle Freeze Frame by extracting the exact video frame into a static PNG image clip
        if (clip.isFreezeFrame) {
            val freezeFile = extractFreezeFramePng(clip) ?: return null
            val mediaItem = MediaItem.Builder()
                .setUri(Uri.fromFile(freezeFile))
                .setImageDurationMs(clip.effectiveDurationMs)
                .build()
            return EditedMediaItem.Builder(mediaItem)
                .setFrameRate(fps)
                .setRemoveAudio(true)
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
        }

        if (clip.mediaType == MediaType.IMAGE) {
            val mediaItem = MediaItem.Builder()
                .setUri(Uri.parse(clip.uriString))
                .setImageDurationMs(clip.effectiveDurationMs)
                .build()
            return EditedMediaItem.Builder(mediaItem)
                .setFrameRate(fps)
                .setRemoveAudio(true)
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
        }

        // Standard video clip with trimming, speed, pitch preservation, and audio fades
        if (clip.speed != 1f) {
            val safeSpeed = clip.speed.coerceIn(0.25f, 4f)
            videoEffects.add(SpeedChangeEffect(safeSpeed))
            audioProcessors.add(
                SonicAudioProcessor().apply {
                    setSpeed(safeSpeed)
                    setPitch(if (clip.preservePitch) 1f else safeSpeed)
                }
            )
        }

        val effectiveVol = if (trackMuted || clip.isMuted) 0f else (clip.volume * trackVolume)
        if (effectiveVol > 0.001f) {
            audioProcessors.add(
                VolumeAndFadeAudioProcessor(
                    volume = effectiveVol,
                    durationMs = clip.effectiveDurationMs,
                    fadeInMs = clip.fadeInMs,
                    fadeOutMs = clip.fadeOutMs
                )
            )
        }

        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(clip.uriString))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.trimStartMs)
                    .setEndPositionMs(clip.trimEndMs)
                    .build()
            )
            .build()

        return EditedMediaItem.Builder(mediaItem)
            .setRemoveAudio(effectiveVol <= 0.001f)
            .setEffects(Effects(audioProcessors, videoEffects))
            .build()
    }

    private fun extractFreezeFramePng(clip: MediaClip): File? {
        val retriever = MediaMetadataRetriever()
        return try {
            val uri = Uri.parse(clip.uriString)
            if (uri.scheme == "file" || uri.scheme.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val frame = retriever.getFrameAtTime(
                clip.freezeFramePositionMs * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST
            ) ?: return null
            val out = File(storageManager.tempExportsDir, "freeze_${clip.id}.png")
            FileOutputStream(out).use { frame.compress(Bitmap.CompressFormat.PNG, 95, it) }
            frame.recycle()
            out
        } catch (e: Exception) {
            Log.e(TAG, "Freeze frame extraction failed", e)
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun startProgressPolling(transformer: Transformer) {
        stopProgressPolling()
        val holder = ProgressHolder()
        val runnable = object : Runnable {
            override fun run() {
                if (activeTransformer !== transformer) return
                val state = transformer.getProgress(holder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    val pct = holder.progress.coerceIn(0, 99)
                    _state.value = ExportUiState.Exporting(pct, "Rendering & encoding ($pct%)...")
                }
                mainHandler.postDelayed(this, 250L)
            }
        }
        progressRunnable = runnable
        mainHandler.postDelayed(runnable, 250L)
    }

    private fun stopProgressPolling() {
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        progressRunnable = null
    }

    private fun finalizeAndValidateExport(outputFile: File, displayFileName: String) {
        Thread {
            if (!outputFile.exists() || outputFile.length() == 0L) {
                _state.value = ExportUiState.Failed("Export produced an empty file.")
                return@Thread
            }

            // Validate exported MP4 with MediaMetadataRetriever
            var durationMs = 0L
            var width = 0
            var height = 0
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(outputFile.absolutePath)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            } catch (e: Exception) {
                Log.e(TAG, "Exported MP4 validation failed", e)
                _state.value = ExportUiState.Failed("Exported video failed integrity validation: ${e.localizedMessage}")
                return@Thread
            } finally {
                runCatching { retriever.release() }
            }

            if (durationMs <= 0L || width <= 0 || height <= 0) {
                _state.value = ExportUiState.Failed("Exported MP4 has invalid video stream metadata.")
                return@Thread
            }

            val savedGalleryUri = saveToMediaStoreGallery(outputFile, displayFileName)
            sendCompletionNotification(displayFileName)

            _state.value = ExportUiState.Completed(
                ExportValidationReport(
                    fileSizeBytes = outputFile.length(),
                    durationMs = durationMs,
                    width = width,
                    height = height,
                    savedGalleryUri = savedGalleryUri?.toString(),
                    localFilePath = outputFile.absolutePath
                )
            )
        }.start()
    }

    private fun saveToMediaStoreGallery(sourceFile: File, fileName: String): Uri? {
        return try {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/NovaCut AI")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            val itemUri = resolver.insert(collection, values) ?: return null
            resolver.openOutputStream(itemUri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                resolver.update(itemUri, done, null, null)
            }
            itemUri
        } catch (e: Exception) {
            Log.w(TAG, "MediaStore gallery save failed, local file preserved: ${e.message}")
            null
        }
    }

    fun buildShareIntent(report: ExportValidationReport): Intent {
        val shareUri = report.savedGalleryUri?.let { Uri.parse(it) } ?: FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            File(report.localFilePath)
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun sendCompletionNotification(fileName: String) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channelId = "novacut_exports"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    channelId,
                    "Video Exports",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
                nm.createNotificationChannel(channel)
            }
            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("NovaCut AI Export Complete")
                .setContentText("Saved $fileName to Movies/NovaCut AI")
                .setAutoCancel(true)
                .build()
            nm.notify(EXPORT_NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Log.d(TAG, "POST_NOTIFICATIONS permission not granted; skipping export notification.")
        } catch (e: Exception) {
            Log.w(TAG, "Notification skipped: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "VideoExportEngine"
        private const val EXPORT_NOTIFICATION_ID = 4091
    }
}
