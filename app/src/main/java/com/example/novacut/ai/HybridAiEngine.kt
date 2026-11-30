package com.example.novacut.ai

import android.content.Context
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.novacut.core.TimeFormatters
import com.example.novacut.domain.MediaClip
import com.example.novacut.domain.ProjectDocument
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

data class SilenceSegment(
    val startMs: Long,
    val endMs: Long
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

data class SceneCutPoint(
    val timestampMs: Long,
    val changeScore: Float
)

data class OfflineAnalysisReport(
    val clipName: String,
    val silentSegments: List<SilenceSegment>,
    val sceneCuts: List<SceneCutPoint>,
    val localSuggestions: List<String>
)

/**
 * 100% OFFLINE on-device media & timeline analysis engine.
 * Works with zero internet connection and zero API keys.
 */
class OfflineMediaAnalyzer(private val context: Context) {

    suspend fun analyzeClipAndProject(
        clip: MediaClip?,
        project: ProjectDocument?
    ): OfflineAnalysisReport = withContext(Dispatchers.IO) {
        val silences = if (clip != null && !clip.isMissingFile) {
            detectSilences(Uri.parse(clip.uriString))
        } else {
            emptyList()
        }
        val sceneCuts = if (clip != null && !clip.isMissingFile) {
            detectSceneChanges(Uri.parse(clip.uriString), clip.sourceDurationMs)
        } else {
            emptyList()
        }

        val suggestions = buildLocalSuggestions(clip, project, silences, sceneCuts)

        OfflineAnalysisReport(
            clipName = clip?.displayName ?: project?.name ?: "Current Workspace",
            silentSegments = silences,
            sceneCuts = sceneCuts,
            localSuggestions = suggestions
        )
    }

    private fun detectSilences(uri: Uri): List<SilenceSegment> {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        val silences = mutableListOf<SilenceSegment>()
        try {
            if (uri.scheme == "file" || uri.scheme.isNullOrBlank()) {
                extractor.setDataSource(uri.path ?: return emptyList())
            } else {
                extractor.setDataSource(context, uri, null)
            }
            var audioTrack = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")) {
                    audioTrack = i
                    format = fmt
                    break
                }
            }
            if (audioTrack == -1 || format == null) return emptyList()

            extractor.selectTrack(audioTrack)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else 15_000_000L
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return emptyList()
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val samplePoints = 60
            val stepUs = (durationUs / samplePoints).coerceAtLeast(250_000L)
            val info = MediaCodec.BufferInfo()
            var silenceStartMs: Long? = null

            for (idx in 0 until samplePoints) {
                val posUs = idx * stepUs
                if (posUs >= durationUs) break
                extractor.seekTo(posUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()

                val inIdx = codec.dequeueInputBuffer(12_000L)
                if (inIdx >= 0) {
                    val buf = codec.getInputBuffer(inIdx)
                    val sz = if (buf != null) extractor.readSampleData(buf, 0) else -1
                    if (sz > 0) codec.queueInputBuffer(inIdx, 0, sz, posUs, 0)
                    else codec.queueInputBuffer(inIdx, 0, 0, 0, 0)
                }

                val outIdx = codec.dequeueOutputBuffer(info, 20_000L)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    val rms = if (outBuf != null && info.size > 0) {
                        computeRms(outBuf, info.offset, info.size)
                    } else 0f
                    codec.releaseOutputBuffer(outIdx, false)

                    val posMs = posUs / 1000L
                    if (rms < 0.025f) {
                        if (silenceStartMs == null) silenceStartMs = posMs
                    } else if (silenceStartMs != null) {
                        if (posMs - silenceStartMs >= 750L) {
                            silences.add(SilenceSegment(silenceStartMs, posMs))
                        }
                        silenceStartMs = null
                    }
                }
            }
            if (silenceStartMs != null) {
                val endMs = durationUs / 1000L
                if (endMs - silenceStartMs >= 750L) {
                    silences.add(SilenceSegment(silenceStartMs, endMs))
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Offline silence detection skipped: ${e.message}")
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
        return silences
    }

    private fun detectSceneChanges(uri: Uri, durationMs: Long): List<SceneCutPoint> {
        if (durationMs < 2000L) return emptyList()
        val retriever = MediaMetadataRetriever()
        val cuts = mutableListOf<SceneCutPoint>()
        try {
            if (uri.scheme == "file" || uri.scheme.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val samples = 14
            val stepMs = (durationMs / samples).coerceAtLeast(500L)
            var prevLuma: FloatArray? = null

            for (i in 0 until samples) {
                val tMs = i * stepMs
                val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(tMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 48, 27)
                } else {
                    retriever.getFrameAtTime(tMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } ?: continue

                val hist = FloatArray(16)
                val stepX = (bmp.width / 12).coerceAtLeast(1)
                val stepY = (bmp.height / 8).coerceAtLeast(1)
                var count = 0
                var y = 0
                while (y < bmp.height) {
                    var x = 0
                    while (x < bmp.width) {
                        val px = bmp.getPixel(x, y)
                        val luma = (0.299f * Color.red(px) + 0.587f * Color.green(px) + 0.114f * Color.blue(px)) / 255f
                        val bin = (luma * 15f).toInt().coerceIn(0, 15)
                        hist[bin] += 1f
                        count++
                        x += stepX
                    }
                    y += stepY
                }
                bmp.recycle()
                if (count > 0) {
                    for (b in hist.indices) hist[b] /= count.toFloat()
                    prevLuma?.let { prev ->
                        var diff = 0f
                        for (b in hist.indices) diff += abs(hist[b] - prev[b])
                        if (diff > 0.52f) {
                            cuts.add(SceneCutPoint(tMs, diff.coerceAtMost(2f)))
                        }
                    }
                    prevLuma = hist
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Offline scene detection skipped: ${e.message}")
        } finally {
            runCatching { retriever.release() }
        }
        return cuts
    }

    private fun buildLocalSuggestions(
        clip: MediaClip?,
        project: ProjectDocument?,
        silences: List<SilenceSegment>,
        sceneCuts: List<SceneCutPoint>
    ): List<String> {
        val tips = mutableListOf<String>()
        if (silences.isNotEmpty()) {
            tips.add(
                "Detected ${silences.size} quiet pause(s) (first at ${TimeFormatters.formatDurationShort(silences.first().startMs)}). Consider splitting and trimming pauses for tighter pacing."
            )
        } else if (clip != null) {
            tips.add("Audio energy looks consistent across ${clip.displayName} with no long dead-air pauses.")
        }

        if (sceneCuts.isNotEmpty()) {
            tips.add(
                "Found ${sceneCuts.size} natural visual scene transition(s). Splitting at ${TimeFormatters.formatDurationShort(sceneCuts.first().timestampMs)} lets you drop in a Dissolve or Zoom transition cleanly."
            )
        }

        if (project != null) {
            if (project.textLayers.isEmpty()) {
                tips.add("No captions or title cards yet — adding an opening title in the first 2 seconds boosts viewer retention.")
            }
            if (project.totalDurationMs > 60_000L && project.aspectRatio.label == "9:16") {
                tips.add("Your vertical 9:16 timeline exceeds 60s; trimming under 58s fits Shorts/Reels constraints.")
            }
            if (project.totalClipCount >= 4) {
                tips.add("For smooth 6GB RAM playback on OPPO A53s 5G, keep Preview Quality at 720p Balanced while editing and export at 1080p.")
            }
        }
        return tips
    }

    private fun computeRms(buffer: ByteBuffer, offset: Int, size: Int): Float {
        val dup = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        dup.position(offset)
        val count = (size / 2).coerceAtMost(2048)
        if (count == 0) return 0f
        var sumSq = 0.0
        for (i in 0 until count) {
            if (dup.remaining() < 2) break
            val norm = dup.short / 32768.0
            sumSq += norm * norm
        }
        return sqrt(sumSq / count).toFloat()
    }

    companion object {
        private const val TAG = "OfflineMediaAnalyzer"
    }
}

enum class OnlineAiTaskType(val title: String, val subtitle: String) {
    EDITING_SUGGESTIONS("Editing Suggestions", "Pacing, cut timing & effect advice for your timeline"),
    SUBTITLE_TRANSLATION("Subtitle Translation", "Translate captions between English, Hindi & more"),
    CAPTION_REWRITING("Caption Rewriting", "Rewrite subtitles into punchy, cinematic hooks"),
    TITLE_SUGGESTIONS("Video Titles", "High-CTR title options tailored to your edit"),
    DESCRIPTION_GENERATOR("Descriptions & Tags", "SEO-ready descriptions and chapter summaries"),
    SHORT_FORM_IDEAS("Short-Form Ideas", "Reels & Shorts hooks and shot lists"),
    SMART_ASSISTANT("Smart Editing Assistant", "Ask anything about color, pacing, audio & workflow")
}

sealed interface OnlineAiStreamState {
    data object Idle : OnlineAiStreamState
    data object Loading : OnlineAiStreamState
    data class Streaming(val text: String) : OnlineAiStreamState
    data class Success(val text: String) : OnlineAiStreamState
    data class Error(val message: String) : OnlineAiStreamState
}

/**
 * Optional Online Gemini AI powered via Firebase AI Logic (no client-side API key needed).
 * Strictly gated by user settings toggle and explicit privacy consent.
 */
class OnlineGeminiAiService(private val context: Context) {

    private val model by lazy {
        Firebase.ai.generativeModel("gemini-3.8-flash")
    }

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun runTaskStream(
        taskType: OnlineAiTaskType,
        userPrompt: String,
        project: ProjectDocument?,
        targetLanguage: String = "Hindi"
    ): Flow<OnlineAiStreamState> = flow {
        if (!isNetworkAvailable()) {
            emit(
                OnlineAiStreamState.Error(
                    "No internet connection detected. Online Gemini AI requires internet access, while all core editing and Offline AI analysis continue working locally."
                )
            )
            return@flow
        }

        emit(OnlineAiStreamState.Loading)
        val projectSummary = buildProjectContext(project)
        val fullPrompt = buildString {
            appendLine("You are NovaCut AI, a concise expert mobile video editing assistant.")
            appendLine("Task: ${taskType.title}")
            if (taskType == OnlineAiTaskType.SUBTITLE_TRANSLATION) {
                appendLine("Target language: $targetLanguage")
            }
            if (projectSummary.isNotBlank()) {
                appendLine("Project metadata (text metadata only, no raw video uploaded):")
                appendLine(projectSummary)
            }
            appendLine("User request:")
            appendLine(userPrompt.ifBlank { "Give actionable suggestions based on the current project." })
            appendLine("Respond clearly with structured bullet points and practical timestamps or wording.")
        }

        val accumulated = StringBuilder()
        try {
            withTimeout(60_000L) {
                model.generateContentStream(fullPrompt).collect { chunk ->
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        accumulated.append(piece)
                        emit(OnlineAiStreamState.Streaming(accumulated.toString()))
                    }
                }
            }
            if (accumulated.isNotBlank()) {
                emit(OnlineAiStreamState.Success(accumulated.toString()))
            } else {
                emit(OnlineAiStreamState.Error("Gemini returned an empty response. Please try again."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini AI request timed out", e)
            emit(OnlineAiStreamState.Error("Online AI request timed out after 60 seconds. Check your connection and retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini AI inference failed", e)
            emit(
                OnlineAiStreamState.Error(
                    "Online AI is currently unavailable (${e.localizedMessage ?: "service or quota error"}). Core offline editing remains fully available."
                )
            )
        }
    }

    private fun buildProjectContext(project: ProjectDocument?): String {
        if (project == null) return ""
        val clips = project.tracks.flatMap { t -> t.clips.map { "${t.name}: ${it.displayName} (${TimeFormatters.formatDurationShort(it.effectiveDurationMs)}, speed ${it.speed}x)" } }
        val captions = project.textLayers.joinToString(" | ") { "[${TimeFormatters.formatDurationShort(it.startMs)}] ${it.text}" }
        return buildString {
            appendLine("- Project Name: ${project.name}")
            appendLine("- Aspect Ratio: ${project.aspectRatio.label}, FPS: ${project.frameRate}")
            appendLine("- Total Duration: ${TimeFormatters.formatDurationShort(project.totalDurationMs)}")
            if (clips.isNotEmpty()) appendLine("- Clips: ${clips.take(12).joinToString("; ")}")
            if (captions.isNotBlank()) appendLine("- Existing Text/Captions: $captions")
        }
    }

    companion object {
        private const val TAG = "OnlineGeminiAiService"
    }
}
