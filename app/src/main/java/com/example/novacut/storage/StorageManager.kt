package com.example.novacut.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class StorageSummary(
    val deviceTotalBytes: Long,
    val deviceAvailableBytes: Long,
    val projectsBytes: Long,
    val thumbnailsCacheBytes: Long,
    val tempExportBytes: Long,
    val voiceoverBytes: Long,
    val isLowStorage: Boolean
) {
    val totalAppBytes: Long
        get() = projectsBytes + thumbnailsCacheBytes + tempExportBytes + voiceoverBytes
}

class StorageManager(private val context: Context) {

    val thumbnailsDir: File
        get() = File(context.cacheDir, "thumbnails").apply { if (!exists()) mkdirs() }

    val tempExportsDir: File
        get() = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }

    val voiceoversDir: File
        get() = File(context.filesDir, "voiceovers").apply { if (!exists()) mkdirs() }

    val extractedAudioDir: File
        get() = File(context.filesDir, "extracted_audio").apply { if (!exists()) mkdirs() }

    val sfxDir: File
        get() = File(context.filesDir, "sfx").apply { if (!exists()) mkdirs() }

    suspend fun getStorageSummary(): StorageSummary = withContext(Dispatchers.IO) {
        val statFs = StatFs(Environment.getDataDirectory().path)
        val avail = statFs.availableBytes
        val total = statFs.totalBytes
        StorageSummary(
            deviceTotalBytes = total,
            deviceAvailableBytes = avail,
            projectsBytes = dirSize(File(context.filesDir, "projects")),
            thumbnailsCacheBytes = dirSize(thumbnailsDir),
            tempExportBytes = dirSize(tempExportsDir),
            voiceoverBytes = dirSize(voiceoversDir) + dirSize(extractedAudioDir),
            isLowStorage = avail < 500L * 1024L * 1024L
        )
    }

    suspend fun clearTemporaryFiles(): Long = withContext(Dispatchers.IO) {
        val before = dirSize(thumbnailsDir) + dirSize(tempExportsDir)
        thumbnailsDir.listFiles()?.forEach { it.deleteRecursively() }
        tempExportsDir.listFiles()?.forEach { it.deleteRecursively() }
        before
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}

class ThumbnailCache(
    private val context: Context,
    private val storageManager: StorageManager
) {
    // Cap in-memory thumbnail cache at 12 MB for smooth performance on 6GB RAM devices
    private val memoryCache = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    suspend fun getOrCreateThumbnail(
        uriString: String,
        isImage: Boolean,
        frameTimeUs: Long = 500_000L,
        maxWidth: Int = 240
    ): String? = withContext(Dispatchers.IO) {
        val key = "${uriString.hashCode()}_${frameTimeUs}_$maxWidth"
        val diskFile = File(storageManager.thumbnailsDir, "$key.jpg")
        if (diskFile.exists() && diskFile.length() > 0L) {
            return@withContext diskFile.absolutePath
        }

        val bitmap: Bitmap? = try {
            if (isImage) {
                decodeSampledImage(Uri.parse(uriString), maxWidth)
            } else {
                extractVideoFrame(Uri.parse(uriString), frameTimeUs, maxWidth)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Thumbnail generation failed for $uriString: ${e.message}")
            null
        }

        if (bitmap != null) {
            try {
                FileOutputStream(diskFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 78, out)
                }
                memoryCache.put(key, bitmap)
                diskFile.absolutePath
            } catch (e: Exception) {
                Log.w(TAG, "Failed to cache thumbnail: ${e.message}")
                null
            }
        } else {
            null
        }
    }

    fun clearMemory() {
        memoryCache.evictAll()
    }

    private fun extractVideoFrame(uri: Uri, timeUs: Long, maxWidth: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            if (uri.scheme == "file" || uri.scheme.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxWidth,
                    maxWidth
                )
            } else {
                val full = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                full?.let { downscaleBitmap(it, maxWidth) }
            }
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeSampledImage(uri: Uri, maxWidth: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        val sample = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxWidth, maxWidth)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        }
    }

    private fun downscaleBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val ratio = maxDim.toFloat() / maxOf(src.width, src.height).coerceAtLeast(1)
        if (ratio >= 1f) return src
        val scaled = Bitmap.createScaledBitmap(
            src,
            (src.width * ratio).toInt().coerceAtLeast(1),
            (src.height * ratio).toInt().coerceAtLeast(1),
            true
        )
        if (scaled !== src) src.recycle()
        return scaled
    }

    private fun computeInSampleSize(w: Int, h: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (h > reqH || w > reqW) {
            val halfH = h / 2
            val halfW = w / 2
            while (halfH / inSampleSize >= reqH && halfW / inSampleSize >= reqW) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    companion object {
        private const val TAG = "ThumbnailCache"
    }
}
