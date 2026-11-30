package com.example.novacut.media

import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.example.novacut.domain.MediaClip
import com.example.novacut.domain.MediaType
import com.example.novacut.storage.ThumbnailCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

sealed interface MediaImportResult {
    data class Success(val clip: MediaClip, val thumbnailPath: String?) : MediaImportResult
    data class UnsupportedFormat(val fileName: String, val reason: String) : MediaImportResult
}

class MediaImportManager(
    private val context: Context,
    private val thumbnailCache: ThumbnailCache
) {
    private val supportedVideoExtensions = setOf("mp4", "mov", "mkv", "webm")
    private val supportedImageExtensions = setOf("jpg", "jpeg", "png", "webp")
    private val supportedAudioExtensions = setOf("mp3", "wav", "aac", "m4a")

    suspend fun importUri(uri: Uri): MediaImportResult = withContext(Dispatchers.IO) {
        // Persist read permission whenever SAF provides one
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
            // Photo Picker URIs or local files do not always support persistable flags; continue gracefully
        }

        val (displayName, fileSize) = queryDisplayNameAndSize(uri)
        val mimeType = context.contentResolver.getType(uri).orEmpty().lowercase()
        val ext = displayName.substringAfterLast('.', "").lowercase()

        val mediaType = resolveMediaType(mimeType, ext)
            ?: return@withContext MediaImportResult.UnsupportedFormat(
                fileName = displayName,
                reason = "Unsupported format (${mimeType.ifBlank { ext.ifBlank { "unknown" } }}). Supported: MP4, MOV, MKV, WEBM, JPG, PNG, WebP, MP3, WAV, AAC, M4A."
            )

        return@withContext when (mediaType) {
            MediaType.IMAGE -> importImage(uri, displayName, fileSize)
            MediaType.VIDEO -> importVideo(uri, displayName, fileSize)
            MediaType.AUDIO -> importAudio(uri, displayName, fileSize)
        }
    }

    private fun resolveMediaType(mimeType: String, ext: String): MediaType? {
        return when {
            mimeType.startsWith("video/") || ext in supportedVideoExtensions -> MediaType.VIDEO
            mimeType.startsWith("image/") || ext in supportedImageExtensions -> MediaType.IMAGE
            mimeType.startsWith("audio/") || ext in supportedAudioExtensions -> MediaType.AUDIO
            else -> null
        }
    }

    private suspend fun importImage(uri: Uri, name: String, fileSize: Long): MediaImportResult {
        val thumb = thumbnailCache.getOrCreateThumbnail(uri.toString(), isImage = true)
        val clip = MediaClip(
            uriString = uri.toString(),
            displayName = name,
            mediaType = MediaType.IMAGE,
            sourceDurationMs = 5_000L,
            trimStartMs = 0L,
            trimEndMs = 5_000L,
            width = 1920,
            height = 1080,
            fileSizeBytes = fileSize
        )
        return MediaImportResult.Success(clip, thumb)
    }

    private suspend fun importVideo(uri: Uri, name: String, fileSize: Long): MediaImportResult {
        val retriever = MediaMetadataRetriever()
        var durationMs = 5_000L
        var width = 1920
        var height = 1080
        var hasVideo = false
        try {
            if (uri.scheme == "file" || uri.scheme.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(200L) ?: 5_000L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 1920
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 1080
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            if (rotation == 90 || rotation == 270) {
                val tmp = width
                width = height
                height = tmp
            }
            hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != null || width > 0
        } catch (e: Exception) {
            Log.e(TAG, "Video metadata extraction failed for $name", e)
            return MediaImportResult.UnsupportedFormat(
                fileName = name,
                reason = "This video container or codec could not be decoded on this device (${e.localizedMessage ?: "unsupported stream"})."
            )
        } finally {
            runCatching { retriever.release() }
        }

        if (!hasVideo) {
            return MediaImportResult.UnsupportedFormat(name, "No decodable video stream found.")
        }

        val thumb = thumbnailCache.getOrCreateThumbnail(
            uriString = uri.toString(),
            isImage = false,
            frameTimeUs = (durationMs * 1000L / 4L).coerceAtMost(2_000_000L)
        )
        val waveform = extractWaveformPeaks(uri, barCount = 48)

        val clip = MediaClip(
            uriString = uri.toString(),
            displayName = name,
            mediaType = MediaType.VIDEO,
            sourceDurationMs = durationMs,
            trimStartMs = 0L,
            trimEndMs = durationMs,
            width = width,
            height = height,
            fileSizeBytes = fileSize,
            waveformPeaks = waveform
        )
        return MediaImportResult.Success(clip, thumb)
    }

    private suspend fun importAudio(uri: Uri, name: String, fileSize: Long): MediaImportResult {
        val retriever = MediaMetadataRetriever()
        var durationMs = 5_000L
        try {
            if (uri.scheme == "file" || uri.scheme.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(200L) ?: 5_000L
        } catch (e: Exception) {
            return MediaImportResult.UnsupportedFormat(
                fileName = name,
                reason = "Audio file could not be decoded on this device."
            )
        } finally {
            runCatching { retriever.release() }
        }

        val waveform = extractWaveformPeaks(uri, barCount = 64)
        val clip = MediaClip(
            uriString = uri.toString(),
            displayName = name,
            mediaType = MediaType.AUDIO,
            sourceDurationMs = durationMs,
            trimStartMs = 0L,
            trimEndMs = durationMs,
            fileSizeBytes = fileSize,
            waveformPeaks = waveform
        )
        return MediaImportResult.Success(clip, null)
    }

    fun extractWaveformPeaks(uri: Uri, barCount: Int = 48): List<Float> {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        val peaks = FloatArray(barCount)
        try {
            if (uri.scheme == "file" || uri.scheme.isNullOrBlank()) {
                extractor.setDataSource(uri.path ?: return emptyList())
            } else {
                extractor.setDataSource(context, uri, null)
            }
            var audioTrack = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    format = trackFormat
                    break
                }
            }
            if (audioTrack == -1 || format == null) return emptyList()

            extractor.selectTrack(audioTrack)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(100_000L)
            } else {
                10_000_000L
            }
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return emptyList()
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val stepUs = (durationUs / barCount).coerceAtLeast(25_000L)
            val bufferInfo = MediaCodec.BufferInfo()

            // Seek-sample at each bucket position to stay blazing fast and low-RAM on long clips
            for (bucket in 0 until barCount) {
                val targetUs = bucket * stepUs
                extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()

                val inIdx = codec.dequeueInputBuffer(15_000L)
                if (inIdx >= 0) {
                    val inputBuf = codec.getInputBuffer(inIdx)
                    if (inputBuf != null) {
                        val size = extractor.readSampleData(inputBuf, 0)
                        if (size > 0) {
                            codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                        } else {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, 0)
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 25_000L)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && bufferInfo.size > 0) {
                        peaks[bucket] = computePeakAmplitude(outBuf, bufferInfo.offset, bufferInfo.size)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Waveform sampling skipped: ${e.message}")
            return emptyList()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }

        val maxPeak = peaks.maxOrNull()?.takeIf { it > 0.01f } ?: 1f
        return peaks.map { (it / maxPeak).coerceIn(0.08f, 1f) }
    }

    private fun computePeakAmplitude(buffer: ByteBuffer, offset: Int, size: Int): Float {
        val dup = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        dup.position(offset)
        val samples = (size / 2).coerceAtMost(2048)
        var maxAmp = 0
        for (i in 0 until samples) {
            if (dup.remaining() < 2) break
            val sample = abs(dup.short.toInt())
            if (sample > maxAmp) maxAmp = sample
        }
        return (maxAmp / 32768f).coerceIn(0f, 1f)
    }

    private fun queryDisplayNameAndSize(uri: Uri): Pair<String, Long> {
        if (uri.scheme == "file" || uri.scheme.isNullOrBlank()) {
            val f = File(uri.path.orEmpty())
            return (f.name.ifBlank { "media_clip" }) to f.length()
        }
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "media_clip"
        var size = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.let { name = it }
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    companion object {
        private const val TAG = "MediaImportManager"
    }
}
