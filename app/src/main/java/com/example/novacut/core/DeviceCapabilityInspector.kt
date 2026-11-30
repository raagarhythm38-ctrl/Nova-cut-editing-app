package com.example.novacut.core

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.util.Log

data class DeviceCapabilities(
    val deviceModel: String,
    val androidVersion: String,
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val isLowRamDevice: Boolean,
    val availableStorageBytes: Long,
    val totalStorageBytes: Long,
    val supports4kH264Encode: Boolean,
    val supports1080p60Encode: Boolean,
    val hardwareH264DecoderCount: Int,
    val hardwareH264EncoderCount: Int,
    val recommendedMaxVideoLayers: Int,
    val recommendedPreviewHeight: Int,
    val lowStorageWarning: Boolean,
    val lowMemoryWarning: Boolean
)

class DeviceCapabilityInspector(private val context: Context) {

    fun inspect(): DeviceCapabilities {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val statFs = StatFs(Environment.getDataDirectory().path)
        val availStorage = statFs.availableBytes
        val totalStorage = statFs.totalBytes

        var supports4k = false
        var supports1080p60 = false
        var hwDecoders = 0
        var hwEncoders = 0

        try {
            val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            for (info in codecList.codecInfos) {
                val isHardware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    info.isHardwareAccelerated
                } else {
                    !info.name.startsWith("OMX.google.") && !info.name.startsWith("c2.android.")
                }
                if (!info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) }) {
                    continue
                }
                if (info.isEncoder) {
                    if (isHardware) hwEncoders++
                    val caps = runCatching {
                        info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
                    }.getOrNull()
                    if (caps != null) {
                        if (caps.areSizeAndRateSupported(3840, 2160, 30.0)) {
                            supports4k = true
                        }
                        if (caps.areSizeAndRateSupported(1920, 1080, 60.0)) {
                            supports1080p60 = true
                        }
                    }
                } else if (isHardware) {
                    hwDecoders++
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to inspect MediaCodec capabilities: ${e.message}")
        }

        val totalRamGb = memInfo.totalMem / 1_073_741_824.0
        val maxVideoLayers = when {
            totalRamGb <= 4.5 -> 2
            totalRamGb <= 7.0 -> 3 // Optimized specifically for 6GB devices like OPPO A53s 5G
            else -> 4
        }
        val recommendedPreview = when {
            totalRamGb <= 4.5 -> 480
            totalRamGb <= 7.0 -> 720
            else -> 1080
        }

        return DeviceCapabilities(
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            totalRamBytes = memInfo.totalMem,
            availableRamBytes = memInfo.availMem,
            isLowRamDevice = am.isLowRamDevice || totalRamGb <= 6.5,
            availableStorageBytes = availStorage,
            totalStorageBytes = totalStorage,
            supports4kH264Encode = supports4k && totalRamGb >= 7.5,
            supports1080p60Encode = supports1080p60,
            hardwareH264DecoderCount = hwDecoders,
            hardwareH264EncoderCount = hwEncoders,
            recommendedMaxVideoLayers = maxVideoLayers,
            recommendedPreviewHeight = recommendedPreview,
            lowStorageWarning = availStorage < 500L * 1024L * 1024L,
            lowMemoryWarning = memInfo.lowMemory || memInfo.availMem < 600L * 1024L * 1024L
        )
    }

    companion object {
        private const val TAG = "DeviceInspector"
    }
}
