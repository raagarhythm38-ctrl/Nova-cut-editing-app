package com.example.novacut.audio

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.example.novacut.storage.StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

data class SoundEffectItem(
    val id: String,
    val title: String,
    val category: String,
    val durationMs: Long
)

class VoiceoverRecorder(
    private val context: Context,
    private val storageManager: StorageManager
) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startTimeMs: Long = 0L

    val isRecording: Boolean get() = recorder != null

    fun startRecording(): Result<File> {
        return runCatching {
            stopAndDiscard()
            val file = File(storageManager.voiceoversDir, "vo_${System.currentTimeMillis()}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioSamplingRate(44100)
            mr.setAudioEncodingBitRate(128_000)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            outputFile = file
            startTimeMs = System.currentTimeMillis()
            file
        }
    }

    fun readAmplitudeNormalized(): Float {
        return try {
            val amp = recorder?.maxAmplitude ?: 0
            (amp / 32767f).coerceIn(0f, 1f)
        } catch (_: Exception) {
            0f
        }
    }

    fun stopRecording(): Pair<File, Long>? {
        val mr = recorder ?: return null
        val file = outputFile
        val elapsed = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(300L)
        recorder = null
        outputFile = null
        return try {
            mr.stop()
            mr.release()
            if (file != null && file.exists() && file.length() > 0L) file to elapsed else null
        } catch (e: Exception) {
            Log.e(TAG, "Voiceover stop failed", e)
            runCatching { mr.release() }
            file?.delete()
            null
        }
    }

    fun stopAndDiscard() {
        recorder?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        recorder = null
        outputFile?.delete()
        outputFile = null
    }

    companion object {
        private const val TAG = "VoiceoverRecorder"
    }
}

class NativeAudioExtractor(
    private val context: Context,
    private val storageManager: StorageManager
) {
    /**
     * Extracts the audio track from an MP4/MOV/MKV video clip into a standalone M4A file
     * using Android's native MediaExtractor + MediaMuxer (no FFmpeg required).
     */
    suspend fun extractAudioFromVideo(videoUri: Uri, baseName: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val extractor = MediaExtractor()
                var muxer: MediaMuxer? = null
                val cleanName = baseName.substringBeforeLast('.').replace(Regex("[^a-zA-Z0-9_-]"), "_")
                val outFile = File(storageManager.extractedAudioDir, "${cleanName}_${System.currentTimeMillis()}.m4a")
                try {
                    if (videoUri.scheme == "file" || videoUri.scheme.isNullOrBlank()) {
                        extractor.setDataSource(videoUri.path!!)
                    } else {
                        extractor.setDataSource(context, videoUri, null)
                    }
                    var audioTrackIdx = -1
                    var audioFormat: MediaFormat? = null
                    for (i in 0 until extractor.trackCount) {
                        val fmt = extractor.getTrackFormat(i)
                        val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                        if (mime.startsWith("audio/")) {
                            audioTrackIdx = i
                            audioFormat = fmt
                            break
                        }
                    }
                    require(audioTrackIdx >= 0 && audioFormat != null) {
                        "This video clip does not contain an audio track."
                    }

                    extractor.selectTrack(audioTrackIdx)
                    muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                    val dstTrack = muxer.addTrack(audioFormat)
                    muxer.start()

                    val buffer = ByteBuffer.allocate(256 * 1024)
                    val bufferInfo = android.media.MediaCodec.BufferInfo()
                    while (true) {
                        bufferInfo.offset = 0
                        bufferInfo.size = extractor.readSampleData(buffer, 0)
                        if (bufferInfo.size < 0) break
                        bufferInfo.presentationTimeUs = extractor.sampleTime
                        bufferInfo.flags = extractor.sampleFlags
                        muxer.writeSampleData(dstTrack, buffer, bufferInfo)
                        extractor.advance()
                    }
                    outFile
                } finally {
                    runCatching { muxer?.stop() }
                    runCatching { muxer?.release() }
                    runCatching { extractor.release() }
                }
            }
        }
}

class SoundEffectLibrary(private val storageManager: StorageManager) {

    val presets: List<SoundEffectItem> = listOf(
        SoundEffectItem("sfx_whoosh", "Cinema Whoosh", "Transitions", 850L),
        SoundEffectItem("sfx_pop", "Crisp Pop", "UI & Motion", 320L),
        SoundEffectItem("sfx_boom", "Sub Bass Drop", "Impact", 1200L),
        SoundEffectItem("sfx_chime", "Sparkle Chime", "Accent", 950L),
        SoundEffectItem("sfx_shutter", "Camera Shutter", "Foley", 350L),
        SoundEffectItem("sfx_riser", "Tension Riser", "Transitions", 1600L)
    )

    suspend fun getOrGenerateWavFile(item: SoundEffectItem): File = withContext(Dispatchers.IO) {
        val file = File(storageManager.sfxDir, "${item.id}.wav")
        if (file.exists() && file.length() > 100L) return@withContext file
        val sampleRate = 44100
        val totalSamples = ((item.durationMs / 1000.0) * sampleRate).toInt().coerceAtLeast(4410)
        val pcm = ShortArray(totalSamples)
        val rng = Random(item.id.hashCode())

        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate
            val norm = i.toDouble() / totalSamples
            val sample = when (item.id) {
                "sfx_whoosh" -> {
                    val env = sin(PI * norm) * sin(PI * norm)
                    val noise = (rng.nextDouble() * 2.0 - 1.0)
                    val sweep = sin(2.0 * PI * (120.0 + 480.0 * norm) * t) * 0.35
                    (noise * 0.55 + sweep) * env
                }
                "sfx_pop" -> {
                    val env = exp(-norm * 10.0)
                    sin(2.0 * PI * (680.0 - 460.0 * norm) * t) * env
                }
                "sfx_boom" -> {
                    val env = exp(-norm * 3.8)
                    val freq = 115.0 * exp(-norm * 2.1) + 36.0
                    sin(2.0 * PI * freq * t) * env
                }
                "sfx_chime" -> {
                    val env = exp(-norm * 4.2)
                    (sin(2.0 * PI * 880.0 * t) * 0.5 +
                        sin(2.0 * PI * 1318.5 * t) * 0.35 +
                        sin(2.0 * PI * 1760.0 * t) * 0.15) * env
                }
                "sfx_shutter" -> {
                    val click1 = if (norm < 0.25) exp(-norm * 28.0) * (rng.nextDouble() * 2 - 1) else 0.0
                    val click2 = if (norm in 0.45..0.75) exp(-(norm - 0.45) * 28.0) * (rng.nextDouble() * 2 - 1) else 0.0
                    (click1 + click2) * 0.9
                }
                else -> {
                    val env = norm * norm
                    val freq = 180.0 + 900.0 * norm * norm
                    sin(2.0 * PI * freq * t) * env * 0.75
                }
            }
            pcm[i] = (sample.coerceIn(-1.0, 1.0) * 30000.0).toInt().toShort()
        }

        writeWav(file, pcm, sampleRate)
        file
    }

    private fun writeWav(file: File, pcm: ShortArray, sampleRate: Int) {
        val dataSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1) // PCM
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(dataSize)
        }
        val body = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        pcm.forEach { body.putShort(it) }
        FileOutputStream(file).use { out ->
            out.write(header.array())
            out.write(body.array())
        }
    }
}

/**
 * Real Media3 AudioProcessor applying clip gain, mute, and smooth fade-in/fade-out
 * directly to PCM samples during Media3 Transformer export.
 */
@UnstableApi
class VolumeAndFadeAudioProcessor(
    private val volume: Float,
    private val durationMs: Long,
    private val fadeInMs: Long,
    private val fadeOutMs: Long
) : BaseAudioProcessor() {

    private var processedFrames: Long = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun onFlush() {
        processedFrames = 0L
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(1)
        val bytesPerFrame = channels * 2

        val inOrder = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val outOrder = outputBuffer.order(ByteOrder.LITTLE_ENDIAN)

        val totalFrames = remaining / bytesPerFrame
        for (f in 0 until totalFrames) {
            val timeMs = (processedFrames * 1000L) / sampleRate
            var gain = volume.coerceIn(0f, 2f)
            if (fadeInMs > 0L && timeMs < fadeInMs) {
                gain *= (timeMs.toFloat() / fadeInMs.toFloat()).coerceIn(0f, 1f)
            }
            if (fadeOutMs > 0L && durationMs > fadeOutMs && timeMs > (durationMs - fadeOutMs)) {
                val rem = (durationMs - timeMs).coerceAtLeast(0L)
                gain *= (rem.toFloat() / fadeOutMs.toFloat()).coerceIn(0f, 1f)
            }

            for (ch in 0 until channels) {
                val sample = inOrder.short
                val scaled = (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                outOrder.putShort(scaled)
            }
            processedFrames++
        }
        inputBuffer.position(inputBuffer.limit())
        outputBuffer.flip()
    }
}
