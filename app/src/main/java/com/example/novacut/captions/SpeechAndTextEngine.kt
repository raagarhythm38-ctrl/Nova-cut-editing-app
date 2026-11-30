package com.example.novacut.captions

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.novacut.domain.SubtitleStylePreset
import com.example.novacut.domain.TextAlignmentMode
import com.example.novacut.domain.TextAnimationPreset
import com.example.novacut.domain.TextLayer
import java.util.Locale

data class BundledFontOption(
    val id: String,
    val displayName: String,
    val fontResId: Int
)

object NovaCutFonts {
    val options: List<BundledFontOption> = listOf(
        BundledFontOption("space_grotesk", "Space Grotesk", R.font.space_grotesk),
        BundledFontOption("inter", "Inter Clean", R.font.inter),
        BundledFontOption("bebas_neue", "Bebas Impact", R.font.bebas_neue),
        BundledFontOption("oswald", "Oswald Cinema", R.font.oswald),
        BundledFontOption("playfair_display", "Playfair Serif", R.font.playfair_display),
        BundledFontOption("jetbrains_mono", "JetBrains Mono", R.font.jetbrains_mono)
    )

    fun resolveTypeface(context: Context, fontId: String): Typeface {
        val resId = options.firstOrNull { it.id == fontId }?.fontResId ?: R.font.space_grotesk
        return runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull() ?: Typeface.DEFAULT_BOLD
    }
}

/**
 * Renders TextLayer / Caption overlays into crisp transparent Bitmaps for
 * Media3 OverlayEffect export (guaranteed WYSIWYG text & captions in exported MP4).
 */
object TextOverlayBitmapRenderer {

    fun renderOverlayBitmap(
        context: Context,
        layer: TextLayer,
        videoWidth: Int,
        videoHeight: Int,
        progressInLayer: Float = 1f
    ): Bitmap {
        val safeW = videoWidth.coerceIn(320, 1920)
        val safeH = videoHeight.coerceIn(320, 1920)
        val bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val animAlpha = when (layer.animation) {
            TextAnimationPreset.FADE_IN, TextAnimationPreset.CINEMA_REVEAL ->
                (progressInLayer / 0.25f).coerceIn(0f, 1f)
            else -> 1f
        }
        val animScale = when (layer.animation) {
            TextAnimationPreset.POP_SCALE -> 0.7f + 0.3f * (progressInLayer / 0.2f).coerceIn(0f, 1f)
            else -> 1f
        }
        val animOffsetY = when (layer.animation) {
            TextAnimationPreset.SLIDE_UP -> (1f - (progressInLayer / 0.25f).coerceIn(0f, 1f)) * (safeH * 0.08f)
            else -> 0f
        }
        val visibleText = if (layer.animation == TextAnimationPreset.TYPEWRITER) {
            val count = (layer.text.length * (progressInLayer / 0.65f).coerceIn(0.05f, 1f)).toInt()
            layer.text.take(count.coerceAtLeast(1))
        } else {
            layer.text
        }

        val scaleFactor = safeW / 720f
        val typeface = NovaCutFonts.resolveTypeface(context, layer.fontId)
        val effectiveAlpha = ((layer.opacity * animAlpha).coerceIn(0f, 1f) * 255).toInt()

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = layer.fontSizeSp * 2.1f * scaleFactor
            color = layer.textColorArgb.toInt()
            alpha = effectiveAlpha
            if (layer.shadowEnabled) {
                setShadowLayer(8f * scaleFactor, 3f * scaleFactor, 3f * scaleFactor, Color.argb(180, 0, 0, 0))
            }
        }

        val maxTextWidth = (safeW * 0.84f).toInt().coerceAtLeast(100)
        val layoutAlign = when (layer.alignment) {
            TextAlignmentMode.LEFT -> Layout.Alignment.ALIGN_NORMAL
            TextAlignmentMode.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlignmentMode.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }

        val layout = StaticLayout.Builder
            .obtain(visibleText, 0, visibleText.length, textPaint, maxTextWidth)
            .setAlignment(layoutAlign)
            .setLineSpacing(4f * scaleFactor, 1.12f)
            .setIncludePad(true)
            .build()

        val cx = (layer.positionX.coerceIn(0.08f, 0.92f) * safeW)
        val cy = (layer.positionY.coerceIn(0.08f, 0.92f) * safeH) + animOffsetY

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(layer.rotationDegrees)
        canvas.scale(animScale, animScale)

        val contentW = (0 until layout.lineCount).maxOfOrNull { layout.getLineWidth(it) } ?: maxTextWidth.toFloat()
        val contentH = layout.height.toFloat()
        val padX = 24f * scaleFactor
        val padY = 14f * scaleFactor

        // Draw background pill/box if enabled by color or subtitle style
        val bgColor = when (layer.subtitleStyle) {
            SubtitleStylePreset.BROADCAST_BOX -> 0xD90B0B14.toInt()
            SubtitleStylePreset.DOCUMENTARY -> 0xCC111827.toInt()
            else -> layer.backgroundColorArgb.toInt()
        }
        if (Color.alpha(bgColor) > 0) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = bgColor
                alpha = ((Color.alpha(bgColor) / 255f) * effectiveAlpha).toInt()
            }
            val rect = RectF(
                -contentW / 2f - padX,
                -contentH / 2f - padY,
                contentW / 2f + padX,
                contentH / 2f + padY
            )
            canvas.drawRoundRect(rect, 16f * scaleFactor, 16f * scaleFactor, bgPaint)
        }

        canvas.translate(-maxTextWidth / 2f, -contentH / 2f)

        // Optional stroke outline
        if (layer.outlineWidth > 0.2f || layer.subtitleStyle == SubtitleStylePreset.NEON_OUTLINE) {
            val strokePaint = TextPaint(textPaint).apply {
                style = Paint.Style.STROKE
                strokeWidth = (if (layer.subtitleStyle == SubtitleStylePreset.NEON_OUTLINE) 6f else layer.outlineWidth * 2f) * scaleFactor
                color = if (layer.subtitleStyle == SubtitleStylePreset.NEON_OUTLINE) 0xFF38BDF8.toInt() else layer.outlineColorArgb.toInt()
                alpha = effectiveAlpha
            }
            val strokeLayout = StaticLayout.Builder
                .obtain(visibleText, 0, visibleText.length, strokePaint, maxTextWidth)
                .setAlignment(layoutAlign)
                .setLineSpacing(4f * scaleFactor, 1.12f)
                .setIncludePad(true)
                .build()
            strokeLayout.draw(canvas)
        }

        layout.draw(canvas)
        canvas.restore()
        return bitmap
    }
}

class OnDeviceSpeechCaptioner(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(
        languageTag: String = Locale.getDefault().toLanguageTag(),
        onPartial: (String) -> Unit,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!isAvailable()) {
            onError("On-device speech recognition service is not installed or enabled on this Android device.")
            return
        }
        stopListening()
        val sr = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) onPartial(text)
            }

            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) {
                    onFinalResult(text)
                } else {
                    onError("No speech detected. Speak clearly near the microphone.")
                }
            }

            override fun onError(error: Int) {
                val msg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Device speech engine requires network or offline language pack download in Android Settings."
                    SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized. Try again."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out with no speech."
                    else -> "Speech recognition unavailable (code $error)."
                }
                onError(msg)
            }
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        sr.startListening(intent)
    }

    fun stopListening() {
        recognizer?.let {
            runCatching { it.stopListening() }
            runCatching { it.destroy() }
        }
        recognizer = null
    }
}
