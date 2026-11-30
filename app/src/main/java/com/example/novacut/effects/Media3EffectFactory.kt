package com.example.novacut.effects

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.opengl.GLES20
import androidx.media3.common.Effect
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Crop
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.TextureOverlay
import com.example.novacut.captions.TextOverlayBitmapRenderer
import com.example.novacut.domain.ChromaKeyConfig
import com.example.novacut.domain.ClipEffects
import com.example.novacut.domain.ClipTransition
import com.example.novacut.domain.FilterPreset
import com.example.novacut.domain.MediaClip
import com.example.novacut.domain.TextLayer
import com.example.novacut.domain.TimelineOperations
import com.example.novacut.domain.TransitionType
import kotlin.math.abs

@UnstableApi
object Media3EffectFactory {

    fun buildClipVideoEffects(
        context: Context,
        clip: MediaClip,
        overlappingTextLayers: List<TextLayer>,
        targetWidth: Int,
        targetHeight: Int
    ): List<Effect> {
        val effects = mutableListOf<Effect>()

        // 1. Crop (normalized Media3 range is [-1, 1])
        if (clip.cropLeft > 0f || clip.cropRight > 0f || clip.cropTop > 0f || clip.cropBottom > 0f) {
            val left = (-1f + clip.cropLeft.coerceIn(0f, 0.45f) * 2f)
            val right = (1f - clip.cropRight.coerceIn(0f, 0.45f) * 2f)
            val bottom = (-1f + clip.cropBottom.coerceIn(0f, 0.45f) * 2f)
            val top = (1f - clip.cropTop.coerceIn(0f, 0.45f) * 2f)
            if (right > left + 0.05f && top > bottom + 0.05f) {
                effects.add(Crop(left, right, bottom, top))
            }
        }

        // 2. Transform (Flip, Rotate, Scale, Position, Keyframes, and geometric Transitions)
        val hasDynamicMotion = clip.keyframes.isNotEmpty() ||
            clip.transitionIn.type in setOf(
                TransitionType.SLIDE,
                TransitionType.ZOOM,
                TransitionType.PUSH,
                TransitionType.ROTATE
            )

        if (hasDynamicMotion) {
            effects.add(buildDynamicMatrixEffect(clip))
        } else if (
            clip.rotationDegrees != 0f ||
            clip.flipHorizontal ||
            clip.flipVertical ||
            clip.scaleX != 1f ||
            clip.scaleY != 1f
        ) {
            val sx = clip.scaleX * if (clip.flipHorizontal) -1f else 1f
            val sy = clip.scaleY * if (clip.flipVertical) -1f else 1f
            effects.add(
                ScaleAndRotateTransformation.Builder()
                    .setScale(sx, sy)
                    .setRotationDegrees(-clip.rotationDegrees)
                    .build()
            )
        }

        // 3. GPU Color Grading, Filter Presets, Blur/Sharpen, Vignette, Opacity, Chroma Key,
        //    and shader-based Transitions (Fade, Dissolve, Wipe, Blur)
        val needsShader = !clip.effects.isIdentity() ||
            clip.chromaKey.enabled ||
            clip.opacity < 0.999f ||
            clip.transitionIn.type in setOf(
                TransitionType.FADE,
                TransitionType.DISSOLVE,
                TransitionType.WIPE,
                TransitionType.BLUR
            )

        if (needsShader) {
            effects.add(
                NovaCutGpuGlEffect(
                    clipEffects = clip.effects,
                    chromaKey = clip.chromaKey,
                    baseOpacity = clip.opacity,
                    transition = clip.transitionIn,
                    clipDurationMs = clip.effectiveDurationMs
                )
            )
        }

        // 4. Burned-in Text & Caption overlays overlapping this clip
        if (overlappingTextLayers.isNotEmpty()) {
            val overlays = overlappingTextLayers.map { layer ->
                TimedTextBitmapOverlay(
                    context = context,
                    layer = layer,
                    clipTimelineStartMs = clip.timelineStartMs,
                    renderWidth = targetWidth,
                    renderHeight = targetHeight
                )
            }
            effects.add(OverlayEffect(overlays))
        }

        return effects
    }

    private fun buildDynamicMatrixEffect(clip: MediaClip): MatrixTransformation {
        val transitionDurationUs = (clip.transitionIn.durationMs.coerceIn(150L, 2500L)) * 1000L
        return MatrixTransformation { presentationTimeUs ->
            val localMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)
            val evaluated = TimelineOperations.evaluateKeyframesAt(clip, localMs)

            val matrix = Matrix()
            var scaleX = evaluated.scale * if (clip.flipHorizontal) -1f else 1f
            var scaleY = evaluated.scale * if (clip.flipVertical) -1f else 1f
            var rot = -evaluated.rotationDegrees
            var tx = evaluated.positionX
            var ty = -evaluated.positionY

            if (transitionDurationUs > 0L && presentationTimeUs < transitionDurationUs) {
                val p = (presentationTimeUs.toFloat() / transitionDurationUs.toFloat()).coerceIn(0f, 1f)
                val eased = 1f - (1f - p) * (1f - p)
                when (clip.transitionIn.type) {
                    TransitionType.SLIDE, TransitionType.PUSH -> {
                        tx += (1f - eased) * 2f
                    }
                    TransitionType.ZOOM -> {
                        val z = 0.35f + 0.65f * eased
                        scaleX *= z
                        scaleY *= z
                    }
                    TransitionType.ROTATE -> {
                        rot += (1f - eased) * 180f
                        val z = 0.5f + 0.5f * eased
                        scaleX *= z
                        scaleY *= z
                    }
                    else -> Unit
                }
            }

            matrix.postScale(scaleX, scaleY)
            matrix.postRotate(rot)
            matrix.postTranslate(tx, ty)
            matrix
        }
    }
}

@UnstableApi
private class TimedTextBitmapOverlay(
    private val context: Context,
    private val layer: TextLayer,
    private val clipTimelineStartMs: Long,
    private val renderWidth: Int,
    private val renderHeight: Int
) : BitmapOverlay() {

    private val emptyBitmap: Bitmap by lazy {
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
    }
    private val staticRenderedBitmap: Bitmap by lazy {
        TextOverlayBitmapRenderer.renderOverlayBitmap(
            context = context,
            layer = layer,
            videoWidth = renderWidth,
            videoHeight = renderHeight,
            progressInLayer = 1f
        )
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val timelineMs = clipTimelineStartMs + (presentationTimeUs / 1000L)
        return if (timelineMs in layer.startMs..layer.endMs) {
            staticRenderedBitmap
        } else {
            emptyBitmap
        }
    }

    override fun release() {
        super.release()
        if (!emptyBitmap.isRecycled) emptyBitmap.recycle()
        if (!staticRenderedBitmap.isRecycled) staticRenderedBitmap.recycle()
    }
}

/**
 * Custom OpenGL ES 2.0 Media3 GlEffect applying real GPU color grading, filter presets,
 * blur/sharpen, vignette, chroma key green-screen removal, opacity, and fade/wipe/blur transitions.
 */
@UnstableApi
class NovaCutGpuGlEffect(
    private val clipEffects: ClipEffects,
    private val chromaKey: ChromaKeyConfig,
    private val baseOpacity: Float,
    private val transition: ClipTransition,
    private val clipDurationMs: Long
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return NovaCutGpuShaderProgram(
            clipEffects = clipEffects,
            chromaKey = chromaKey,
            baseOpacity = baseOpacity,
            transition = transition,
            clipDurationMs = clipDurationMs,
            useHdr = useHdr
        )
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        return clipEffects.isIdentity() &&
            !chromaKey.enabled &&
            abs(baseOpacity - 1f) < 0.001f &&
            transition.type == TransitionType.NONE
    }
}

@UnstableApi
private class NovaCutGpuShaderProgram(
    private val clipEffects: ClipEffects,
    private val chromaKey: ChromaKeyConfig,
    private val baseOpacity: Float,
    private val transition: ClipTransition,
    private val clipDurationMs: Long,
    useHdr: Boolean
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity= */ 1) {

    private var glProgram: GlProgram? = null
    private var texWidth = 1280f
    private var texHeight = 720f

    init {
        try {
            glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).apply {
                setBufferAttribute(
                    "aFramePosition",
                    GlUtil.getNormalizedCoordinateBounds(),
                    GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
                )
            }
        } catch (e: Exception) {
            throw VideoFrameProcessingException("Failed to compile NovaCut GLSL shader", e)
        }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        texWidth = inputWidth.toFloat().coerceAtLeast(1f)
        texHeight = inputHeight.toFloat().coerceAtLeast(1f)
        return Size(inputWidth, inputHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val program = glProgram ?: return
        try {
            program.use()
            program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            program.setFloatUniform("uBrightness", clipEffects.brightness)
            program.setFloatUniform("uContrast", 1f + clipEffects.contrast * 0.85f)
            program.setFloatUniform("uSaturation", 1f + clipEffects.saturation)
            program.setFloatUniform("uExposure", clipEffects.exposure)
            program.setFloatUniform("uTemperature", clipEffects.temperature)
            program.setFloatUniform("uTint", clipEffects.tint)
            program.setFloatUniform("uVignette", clipEffects.vignette)
            program.setFloatUniform("uSharpen", clipEffects.sharpen)

            val transDurationUs = (transition.durationMs.coerceIn(150L, 2500L)) * 1000L
            val transProgress = if (transDurationUs > 0L && presentationTimeUs < transDurationUs) {
                (presentationTimeUs.toFloat() / transDurationUs.toFloat()).coerceIn(0f, 1f)
            } else {
                1f
            }

            val dynamicBlur = if (transition.type == TransitionType.BLUR && transProgress < 1f) {
                maxOf(clipEffects.blur, (1f - transProgress) * 0.9f)
            } else {
                clipEffects.blur
            }
            program.setFloatUniform("uBlur", dynamicBlur)
            program.setFloatsUniform("uTexelSize", floatArrayOf(1f / texWidth, 1f / texHeight))

            val presetId = when (clipEffects.filterPreset) {
                FilterPreset.NONE -> 0
                FilterPreset.GRAYSCALE -> 1
                FilterPreset.SEPIA -> 2
                FilterPreset.VINTAGE -> 3
                FilterPreset.CINEMATIC -> 4
                FilterPreset.WARM -> 5
                FilterPreset.COOL -> 6
                FilterPreset.BLACK_AND_WHITE -> 7
            }
            program.setIntUniform("uFilterPreset", presetId)
            program.setFloatUniform("uFilterIntensity", clipEffects.filterIntensity)

            val effectiveAlpha = when (transition.type) {
                TransitionType.FADE, TransitionType.DISSOLVE -> baseOpacity * transProgress
                else -> baseOpacity
            }
            program.setFloatUniform("uOpacity", effectiveAlpha.coerceIn(0f, 1f))
            program.setFloatUniform(
                "uWipeProgress",
                if (transition.type == TransitionType.WIPE) transProgress else 1f
            )

            val keyInt = chromaKey.keyColorArgb.toInt()
            program.setIntUniform("uChromaEnabled", if (chromaKey.enabled) 1 else 0)
            program.setFloatsUniform(
                "uKeyColor",
                floatArrayOf(
                    Color.red(keyInt) / 255f,
                    Color.green(keyInt) / 255f,
                    Color.blue(keyInt) / 255f
                )
            )
            program.setFloatUniform("uChromaSimilarity", chromaKey.similarity)
            program.setFloatUniform("uChromaSoftness", chromaKey.edgeSoftness.coerceAtLeast(0.01f))
            program.setFloatUniform("uSpillReduction", chromaKey.spillReduction)

            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GlUtil.checkGlError()
        } catch (e: Exception) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun release() {
        super.release()
        runCatching { glProgram?.delete() }
        glProgram = null
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTexSampler;
            varying vec2 vTexSamplingCoord;

            uniform float uBrightness;
            uniform float uContrast;
            uniform float uSaturation;
            uniform float uExposure;
            uniform float uTemperature;
            uniform float uTint;
            uniform float uVignette;
            uniform float uSharpen;
            uniform float uBlur;
            uniform vec2 uTexelSize;
            uniform int uFilterPreset;
            uniform float uFilterIntensity;
            uniform float uOpacity;
            uniform float uWipeProgress;

            uniform int uChromaEnabled;
            uniform vec3 uKeyColor;
            uniform float uChromaSimilarity;
            uniform float uChromaSoftness;
            uniform float uSpillReduction;

            vec3 applyPreset(vec3 c, int preset) {
                float luma = dot(c, vec3(0.299, 0.587, 0.114));
                if (preset == 1) {
                    return vec3(luma);
                } else if (preset == 2) {
                    return vec3(
                        dot(c, vec3(0.393, 0.769, 0.189)),
                        dot(c, vec3(0.349, 0.686, 0.168)),
                        dot(c, vec3(0.272, 0.534, 0.131))
                    );
                } else if (preset == 3) {
                    vec3 v = vec3(c.r * 1.08 + 0.04, c.g * 0.96 + 0.02, c.b * 0.82 + 0.05);
                    return mix(vec3(luma), v, 0.72);
                } else if (preset == 4) {
                    // Teal & Orange Cinematic grade
                    vec3 shadows = vec3(0.0, 0.06, 0.10) * (1.0 - luma);
                    vec3 highlights = vec3(0.10, 0.04, -0.04) * luma;
                    return (c - 0.5) * 1.15 + 0.5 + shadows + highlights;
                } else if (preset == 5) {
                    return vec3(c.r * 1.12, c.g * 1.03, c.b * 0.88);
                } else if (preset == 6) {
                    return vec3(c.r * 0.88, c.g * 1.01, c.b * 1.14);
                } else if (preset == 7) {
                    float bw = clamp((luma - 0.5) * 1.45 + 0.5, 0.0, 1.0);
                    return vec3(bw);
                }
                return c;
            }

            void main() {
                if (vTexSamplingCoord.x > uWipeProgress) {
                    gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
                    return;
                }

                vec4 baseSample = texture2D(uTexSampler, vTexSamplingCoord);
                vec3 color = baseSample.rgb;

                // Optional box blur
                if (uBlur > 0.01) {
                    float rad = uBlur * 4.5;
                    vec2 off = uTexelSize * rad;
                    vec3 sum = color * 0.25;
                    sum += texture2D(uTexSampler, vTexSamplingCoord + vec2(off.x, 0.0)).rgb * 0.1875;
                    sum += texture2D(uTexSampler, vTexSamplingCoord - vec2(off.x, 0.0)).rgb * 0.1875;
                    sum += texture2D(uTexSampler, vTexSamplingCoord + vec2(0.0, off.y)).rgb * 0.1875;
                    sum += texture2D(uTexSampler, vTexSamplingCoord - vec2(0.0, off.y)).rgb * 0.1875;
                    color = sum;
                }

                // Optional unsharp mask sharpen
                if (uSharpen > 0.01) {
                    vec2 off = uTexelSize * 1.5;
                    vec3 blurRef = (
                        texture2D(uTexSampler, vTexSamplingCoord + vec2(off.x, 0.0)).rgb +
                        texture2D(uTexSampler, vTexSamplingCoord - vec2(off.x, 0.0)).rgb +
                        texture2D(uTexSampler, vTexSamplingCoord + vec2(0.0, off.y)).rgb +
                        texture2D(uTexSampler, vTexSamplingCoord - vec2(0.0, off.y)).rgb
                    ) * 0.25;
                    color = color + (color - blurRef) * (uSharpen * 1.8);
                }

                // Exposure & Brightness
                color = color * pow(2.0, uExposure * 1.2) + vec3(uBrightness * 0.5);

                // Contrast
                color = (color - 0.5) * uContrast + 0.5;

                // Temperature & Tint
                color.r += uTemperature * 0.14 + uTint * 0.06;
                color.g -= uTint * 0.10;
                color.b -= uTemperature * 0.14 - uTint * 0.06;

                // Saturation
                float lum = dot(color, vec3(0.299, 0.587, 0.114));
                color = mix(vec3(lum), color, uSaturation);

                // Filter Preset
                if (uFilterPreset > 0 && uFilterIntensity > 0.001) {
                    vec3 graded = applyPreset(clamp(color, 0.0, 1.0), uFilterPreset);
                    color = mix(color, graded, clamp(uFilterIntensity, 0.0, 1.0));
                }

                // Vignette
                if (uVignette > 0.01) {
                    float dist = distance(vTexSamplingCoord, vec2(0.5, 0.5));
                    float vig = smoothstep(0.85, 0.25, dist * (1.0 + uVignette * 0.6));
                    color *= mix(1.0, vig, uVignette);
                }

                // GPU Chroma Key (green screen / custom color removal + spill suppression)
                if (uChromaEnabled == 1) {
                    float d = distance(color, uKeyColor);
                    float mask = smoothstep(uChromaSimilarity, uChromaSimilarity + uChromaSoftness, d);
                    // Spill reduction desaturates residual key tint near edges
                    float spillAmount = (1.0 - mask) * uSpillReduction;
                    float edgeLum = dot(color, vec3(0.299, 0.587, 0.114));
                    color = mix(color, vec3(edgeLum), spillAmount * 0.7);
                    color *= mask;
                }

                color = clamp(color, 0.0, 1.0) * uOpacity;
                gl_FragColor = vec4(color, 1.0);
            }
        """
    }
}
