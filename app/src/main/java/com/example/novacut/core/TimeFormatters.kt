package com.example.novacut.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object TimeFormatters {
    fun formatTimecode(ms: Long, fps: Int = 30): String {
        val safeMs = ms.coerceAtLeast(0L)
        val totalSeconds = safeMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        val frames = ((safeMs % 1000L) * fps / 1000L).coerceIn(0L, (fps - 1).toLong())
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d:%02d", hours, minutes, seconds, frames)
        } else {
            String.format(Locale.US, "%02d:%02d.%02d", minutes, seconds, frames)
        }
    }

    fun formatDurationShort(ms: Long): String {
        val safeMs = ms.coerceAtLeast(0L)
        val totalSeconds = safeMs / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return if (minutes > 0L) {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        } else {
            String.format(Locale.US, "%.1fs", safeMs / 1000f)
        }
    }

    fun formatFileSize(bytes: Long): String {
        val safe = abs(bytes)
        return when {
            safe >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", safe / 1_073_741_824.0)
            safe >= 1_048_576L -> String.format(Locale.US, "%.1f MB", safe / 1_048_576.0)
            safe >= 1_024L -> String.format(Locale.US, "%.1f KB", safe / 1_024.0)
            else -> "$safe B"
        }
    }

    fun formatDate(timestampMs: Long): String {
        val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
        return sdf.format(Date(timestampMs))
    }
}
