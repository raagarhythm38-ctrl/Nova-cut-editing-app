package com.example.novacut.media

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.example.novacut.domain.MediaClip
import com.example.novacut.domain.MediaType
import com.example.novacut.domain.ProjectDocument
import com.example.novacut.domain.TrackType
import com.example.novacut.settings.PreviewQuality
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PreviewPlaybackState(
    val isPlaying: Boolean = false,
    val playheadMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val isMuted: Boolean = false,
    val activeClipId: String? = null,
    val playbackSpeed: Float = 1f,
    val previewError: String? = null
)

/**
 * Real Media3 ExoPlayer video + secondary audio preview controller.
 * Memory-tuned LoadControl and TrackSelector caps ensure smooth playback on 6GB RAM Android 13 devices.
 */
@UnstableApi
class VideoPreviewController(private val context: Context) {

    private var videoPlayer: ExoPlayer? = null
    private var audioPlayer: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null

    private val _playbackState = MutableStateFlow(PreviewPlaybackState())
    val playbackState: StateFlow<PreviewPlaybackState> = _playbackState.asStateFlow()

    private var mainVideoClips: List<MediaClip> = emptyList()
    private var currentClipIndex: Int = -1
    private var lastLoadedProjectSignature: String = ""
    private var currentQuality: PreviewQuality = PreviewQuality.BALANCED_720P

    fun getOrCreatePlayer(quality: PreviewQuality = currentQuality): ExoPlayer {
        currentQuality = quality
        videoPlayer?.let { return it }

        val selector = DefaultTrackSelector(context).apply {
            parameters = buildUponParameters()
                .setMaxVideoSize(quality.maxHeight * 16 / 9, quality.maxHeight)
                .setForceHighestSupportedBitrate(false)
                .build()
        }
        trackSelector = selector

        // Low-RAM LoadControl tuned for OPPO A53s 5G (6GB RAM)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs= */ 1_500,
                /* maxBufferMs= */ 6_000,
                /* bufferForPlaybackMs= */ 500,
                /* bufferForPlaybackAfterRebufferMs= */ 1_000
            )
            .build()

        val player = ExoPlayer.Builder(context)
            .setTrackSelector(selector)
            .setLoadControl(loadControl)
            .build()

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _playbackState.value = _playbackState.value.copy(isPlaying = isPlaying)
                syncAudioPlayState(isPlaying)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentClipIndex = player.currentMediaItemIndex
                val activeClip = mainVideoClips.getOrNull(currentClipIndex)
                applyClipPlaybackParameters(player, activeClip)
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "ExoPlayer preview error", error)
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = false,
                    previewError = "Preview codec notice: ${error.errorCodeName}"
                )
            }
        })

        videoPlayer = player
        return player
    }

    fun updatePreviewQuality(quality: PreviewQuality) {
        currentQuality = quality
        trackSelector?.let { selector ->
            selector.parameters = selector.buildUponParameters()
                .setMaxVideoSize(quality.maxHeight * 16 / 9, quality.maxHeight)
                .build()
        }
    }

    fun loadProject(project: ProjectDocument, preservePlayheadMs: Long = _playbackState.value.playheadMs) {
        val mainTrack = project.tracks.firstOrNull { it.type == TrackType.MAIN_VIDEO }
        val playableVideoClips = mainTrack?.clips
            ?.filter { !it.isMissingFile && it.mediaType == MediaType.VIDEO && !it.isFreezeFrame }
            .orEmpty()

        val sig = buildString {
            playableVideoClips.forEach {
                append("${it.id}:${it.uriString}:${it.trimStartMs}:${it.trimEndMs}:${it.speed}:${it.preservePitch}:${it.volume}:${it.isMuted}|")
            }
            project.tracks.filter { it.type.isAudio && !it.type.isVisual }.forEach { tr ->
                append("A:${tr.isMuted}:${tr.volume}:")
                tr.clips.forEach { append("${it.id}:${it.trimStartMs}:${it.trimEndMs}:${it.volume};") }
            }
        }

        mainVideoClips = playableVideoClips
        _playbackState.value = _playbackState.value.copy(
            totalDurationMs = project.totalDurationMs,
            previewError = null
        )

        if (sig == lastLoadedProjectSignature && videoPlayer != null) {
            return
        }
        lastLoadedProjectSignature = sig

        val player = getOrCreatePlayer()
        val wasPlaying = player.isPlaying
        player.clearMediaItems()

        if (playableVideoClips.isNotEmpty()) {
            val items = playableVideoClips.map { clip ->
                MediaItem.Builder()
                    .setMediaId(clip.id)
                    .setUri(Uri.parse(clip.uriString))
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(clip.trimStartMs)
                            .setEndPositionMs(clip.trimEndMs)
                            .build()
                    )
                    .build()
            }
            player.setMediaItems(items)
            player.prepare()
            seekToTimelinePosition(preservePlayheadMs.coerceIn(0L, project.totalDurationMs))
            val active = mainVideoClips.getOrNull(player.currentMediaItemIndex)
            applyClipPlaybackParameters(player, active, mainTrack?.isMuted == true, project.videoMasterVolume * project.masterVolume)
            if (wasPlaying) player.play()
        } else {
            player.stop()
        }

        prepareSecondaryAudioTrack(project)
    }

    private fun prepareSecondaryAudioTrack(project: ProjectDocument) {
        val audioClips = project.tracks
            .filter {
                it.type in setOf(TrackType.MAIN_AUDIO, TrackType.ADDITIONAL_AUDIO, TrackType.VOICEOVER) &&
                    !it.isMuted
            }
            .flatMap { it.clips }
            .filter { !it.isMissingFile && !it.isMuted }
            .sortedBy { it.timelineStartMs }

        if (audioClips.isEmpty()) {
            audioPlayer?.stop()
            audioPlayer?.clearMediaItems()
            return
        }

        val ap = audioPlayer ?: ExoPlayer.Builder(context).build().also { audioPlayer = it }
        val items = audioClips.map { clip ->
            MediaItem.Builder()
                .setUri(Uri.parse(clip.uriString))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.trimStartMs)
                        .setEndPositionMs(clip.trimEndMs)
                        .build()
                )
                .build()
        }
        ap.setMediaItems(items)
        ap.volume = if (_playbackState.value.isMuted) 0f else (project.audioMasterVolume * project.masterVolume).coerceIn(0f, 1f)
        ap.prepare()
    }

    private fun applyClipPlaybackParameters(
        player: ExoPlayer,
        clip: MediaClip?,
        trackMuted: Boolean = false,
        masterVol: Float = 1f
    ) {
        if (clip == null) return
        val speed = clip.speed.coerceIn(0.25f, 4f)
        val pitch = if (clip.preservePitch) 1f else speed
        player.playbackParameters = PlaybackParameters(speed, pitch)
        val muted = _playbackState.value.isMuted || trackMuted || clip.isMuted
        player.volume = if (muted) 0f else (clip.volume * masterVol).coerceIn(0f, 1f)
        _playbackState.value = _playbackState.value.copy(
            activeClipId = clip.id,
            playbackSpeed = speed
        )
    }

    fun togglePlayPause() {
        val player = videoPlayer ?: return
        if (mainVideoClips.isEmpty()) return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0, 0L)
                audioPlayer?.seekTo(0, 0L)
            }
            player.play()
        }
    }

    fun pause() {
        videoPlayer?.pause()
        audioPlayer?.pause()
    }

    fun setMuted(muted: Boolean) {
        _playbackState.value = _playbackState.value.copy(isMuted = muted)
        videoPlayer?.volume = if (muted) 0f else 1f
        audioPlayer?.volume = if (muted) 0f else 1f
    }

    fun setPreviewSpeed(speed: Float, preservePitch: Boolean = true) {
        val s = speed.coerceIn(0.25f, 4f)
        videoPlayer?.playbackParameters = PlaybackParameters(s, if (preservePitch) 1f else s)
        _playbackState.value = _playbackState.value.copy(playbackSpeed = s)
    }

    fun seekToTimelinePosition(timelineMs: Long) {
        val clamped = timelineMs.coerceAtLeast(0L)
        _playbackState.value = _playbackState.value.copy(playheadMs = clamped)

        val player = videoPlayer ?: return
        if (mainVideoClips.isEmpty()) return

        var targetIndex = mainVideoClips.lastIndex
        var offsetInClipMs = 0L
        for (i in mainVideoClips.indices) {
            val clip = mainVideoClips[i]
            if (clamped <= clip.timelineEndMs || i == mainVideoClips.lastIndex) {
                targetIndex = i
                val localTimeline = (clamped - clip.timelineStartMs).coerceIn(0L, clip.effectiveDurationMs)
                offsetInClipMs = (localTimeline * clip.speed).toLong()
                break
            }
        }
        if (targetIndex in 0 until player.mediaItemCount) {
            player.seekTo(targetIndex, offsetInClipMs)
            applyClipPlaybackParameters(player, mainVideoClips[targetIndex])
        }
        audioPlayer?.let { ap ->
            if (ap.mediaItemCount > 0) {
                runCatching { ap.seekTo(clamped.coerceAtMost(ap.duration.coerceAtLeast(0L))) }
            }
        }
    }

    fun stepFrame(deltaFrames: Int, fps: Int = 30) {
        pause()
        val frameMs = (1000L / fps.coerceAtLeast(15)) * deltaFrames
        val next = (_playbackState.value.playheadMs + frameMs).coerceIn(0L, _playbackState.value.totalDurationMs)
        seekToTimelinePosition(next)
    }

    fun pollCurrentTimelinePosition(): Long {
        val player = videoPlayer ?: return _playbackState.value.playheadMs
        if (mainVideoClips.isEmpty()) return _playbackState.value.playheadMs
        val idx = player.currentMediaItemIndex
        val clip = mainVideoClips.getOrNull(idx) ?: return _playbackState.value.playheadMs
        val posInSource = player.currentPosition.coerceAtLeast(0L)
        val timelineMs = clip.timelineStartMs + (posInSource / clip.speed.coerceIn(0.25f, 4f)).toLong()
        val bounded = timelineMs.coerceIn(0L, _playbackState.value.totalDurationMs.coerceAtLeast(timelineMs))
        _playbackState.value = _playbackState.value.copy(
            playheadMs = bounded,
            activeClipId = clip.id
        )
        return bounded
    }

    private fun syncAudioPlayState(isPlaying: Boolean) {
        audioPlayer?.let { ap ->
            if (ap.mediaItemCount > 0) {
                if (isPlaying) ap.play() else ap.pause()
            }
        }
    }

    fun release() {
        videoPlayer?.release()
        videoPlayer = null
        audioPlayer?.release()
        audioPlayer = null
        trackSelector = null
        lastLoadedProjectSignature = ""
    }

    companion object {
        private const val TAG = "VideoPreviewController"
    }
}
