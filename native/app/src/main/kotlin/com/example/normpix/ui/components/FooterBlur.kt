package com.example.normpix.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import com.example.normpix.navigation.DockFootprint
import com.example.normpix.navigation.LocalAppPreferences
import com.example.normpix.settings.AppPrefsState
import com.example.normpix.settings.collectPreference
import com.example.normpix.ui.theme.AppFrostedTokens
import kotlin.math.roundToInt

/**
 * Whether the footer is blurred right now: the bars over [backdrop] are glass ([rememberFrostedChrome]) and the user has not
 * switched the footer's blur off (Settings > Appearance > Effects > Footer blur).
 */
@Composable
fun rememberFooterBlur(backdrop: FrostedBackdrop?): Boolean {
    val on = LocalAppPreferences.current?.collectPreference(AppPrefsState::footerBlurEnabled)?.value ?: true
    return on && backdrop != null && rememberFrostedChrome(backdrop)
}

/**
 * The foot of the page, behind the floating dock or back row: what scrolls under it goes out of focus and into the page's own
 * colour, more and more towards the screen's edge - the progressive blur of DropSauce's `BarBlur`, drawn from the same recording of
 * the page the bars' glass uses ([FrostedBackdrop]); it must sit beside the page, never inside it.
 *
 * On Android 13 and later it is the real thing: a separable two-pass shader whose blur radius grows with the way to the edge
 * ([ProgressiveBlur]), so the page dissolves smoothly instead of a blurred copy fading in over a sharp one. On Android 12 a blurred
 * copy of the zone fades in from nothing ([FooterBlurFallback]).
 *
 * The zone is the navigation bar and the bars ([barsHeight]: the dock and its margin) and [AppFrostedTokens.footerZoneFactor] times
 * that, so it begins well above the dock. [visible] (0 to 1, read while drawing) is how much of it shows: as the dock slides away
 * on scroll the footer goes with it. It draws nothing where the blur is off or unavailable, and it takes no touches.
 */
@Composable
fun FooterBlur(
    backdrop: FrostedBackdrop?,
    modifier: Modifier = Modifier,
    barsHeight: Dp = DockFootprint,
    visible: () -> Float = { 1f },
) {
    if (backdrop == null || !rememberFooterBlur(backdrop)) return
    DisposableEffect(backdrop) {
        backdrop.attach()
        onDispose { backdrop.detach() }
    }
    val navigation = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val wash = MaterialTheme.colorScheme.surfaceContainer
    val blurred = rememberGraphicsLayer()
    val progressive = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { ProgressiveBlur() }.getOrNull()
        } else {
            null
        }
    }
    val needsOffscreenMask = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || progressive == null
    var position by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .fillMaxWidth()
            .height((navigation + barsHeight) * AppFrostedTokens.footerZoneFactor)
            .onGloballyPositioned { position = it.positionInWindow() }
            // Offscreen compositing is only needed for the Android 12 DstIn mask fallback; the Android 13+ shader bakes its wash in.
            .graphicsLayer {
                if (needsOffscreenMask) compositingStrategy = CompositingStrategy.Offscreen
                alpha = visible().coerceIn(0f, 1f)
            }
            .drawWithCache {
                val width = size.width.roundToInt()
                val height = size.height.roundToInt()
                val recordSize = IntSize(width, height)
                val radius = AppFrostedTokens.footerBlurRadius.toPx()
                val effect = if (width > 0 && height > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && progressive != null) {
                    runCatching {
                        progressive.effect(size.width, size.height, radius, wash, AppFrostedTokens.footerWashAlpha)
                    }.getOrNull()
                } else {
                    null
                }
                val fallbackMask = if (effect == null) FooterBlurFallback.maskBrush() else null
                val fallbackWash = if (effect == null) FooterBlurFallback.washBrush(wash) else null
                blurred.renderEffect = effect ?: if (radius >= 1f) BlurEffect(radius, radius, TileMode.Clamp) else null
                onDrawWithContent {
                    if (width <= 0 || height <= 0 || visible().coerceIn(0f, 1f) <= 0.001f) return@onDrawWithContent
                    val behind = position - backdrop.origin
                    blurred.record(size = recordSize) {
                        translate(-behind.x, -behind.y) { drawLayer(backdrop.layer) }
                    }
                    drawLayer(blurred)
                    if (fallbackMask != null && fallbackWash != null) {
                        drawRect(fallbackMask, blendMode = BlendMode.DstIn)
                        drawRect(fallbackWash)
                    }
                }
            },
    )
}

/** The Android 12 footer: the blurred copy fades in from nothing at the zone's top (a mask on it), under a wash of the page's colour. */
private object FooterBlurFallback {
    fun maskBrush(): Brush = Brush.verticalGradient(0f to Color.Transparent, 0.5f to Color.Black, 1f to Color.Black)

    fun washBrush(wash: Color): Brush =
        Brush.verticalGradient(0f to Color.Transparent, 1f to wash.copy(alpha = AppFrostedTokens.footerWashAlpha))
}

/**
 * DropSauce's progressive blur as a separable two-pass AGSL shader chain on the zone's picture of the page: at a pixel [t]
 * of the way down the zone (0 at its top, 1 at the screen's edge) the page is blurred over a radius of t^1.5 x the most,
 * and mixed with the page's colour by t x [washAlpha]. Splitting the Gaussian into horizontal + vertical passes cuts GPU work
 * from 81 to 18 samples per pixel while producing the same smooth progressive dissolve with no edge at the top of the zone.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ProgressiveBlur {
    private val horizontal = RuntimeShader(AGSL_HORIZONTAL)
    private val vertical = RuntimeShader(AGSL_VERTICAL)
    private var effect: RenderEffect? = null
    private var lastW = Float.NaN
    private var lastH = Float.NaN
    private var lastR = Float.NaN
    private var lastWash = 0
    private var lastAlpha = Float.NaN

    fun effect(widthPx: Float, heightPx: Float, maxRadiusPx: Float, wash: Color, washAlpha: Float): RenderEffect {
        val washArgb = wash.toArgb()
        effect?.let {
            if (widthPx == lastW && heightPx == lastH && maxRadiusPx == lastR && washArgb == lastWash && washAlpha == lastAlpha) {
                return it
            }
        }
        horizontal.setFloatUniform("size", widthPx, heightPx)
        horizontal.setFloatUniform("maxRadius", maxRadiusPx)
        vertical.setFloatUniform("size", widthPx, heightPx)
        vertical.setFloatUniform("maxRadius", maxRadiusPx)
        vertical.setFloatUniform("washAlpha", washAlpha)
        try {
            vertical.setColorUniform("wash", washArgb)
        } catch (_: Throwable) {
            vertical.setFloatUniform("wash", wash.red, wash.green, wash.blue, wash.alpha)
        }
        lastW = widthPx
        lastH = heightPx
        lastR = maxRadiusPx
        lastWash = washArgb
        lastAlpha = washAlpha
        val hEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(horizontal, "content")
        val vEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(vertical, "content")
        return android.graphics.RenderEffect.createChainEffect(vEffect, hEffect).asComposeRenderEffect().also { effect = it }
    }

    private companion object {
        const val AGSL_HORIZONTAL = """
            uniform shader content;
            uniform float2 size;
            uniform float maxRadius;

            const int SAMPLES = 4;

            half4 main(float2 p) {
                float t = clamp(p.y / size.y, 0.0, 1.0);
                float radius = pow(t, 1.5) * maxRadius;
                if (radius < 0.75) {
                    return content.eval(p);
                }
                float dither = fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
                float stepPx = radius / float(SAMPLES);
                half4 accum = half4(0.0);
                float weights = 0.0;
                for (int i = -SAMPLES; i <= SAMPLES; i++) {
                    float dx = (float(i) + dither) * stepPx;
                    float u = dx / radius;
                    if (abs(u) <= 1.0) {
                        float w = exp(-3.0 * u * u);
                        float x = clamp(p.x + dx, 0.5, size.x - 0.5);
                        accum += content.eval(float2(x, p.y)) * w;
                        weights += w;
                    }
                }
                return weights > 0.0 ? accum / weights : content.eval(p);
            }
        """

        const val AGSL_VERTICAL = """
            uniform shader content;
            uniform float2 size;
            uniform float maxRadius;
            uniform float washAlpha;
            layout(color) uniform half4 wash;

            const int SAMPLES = 4;

            half4 main(float2 p) {
                float t = clamp(p.y / size.y, 0.0, 1.0);
                float radius = pow(t, 1.5) * maxRadius;
                half4 base;
                if (radius < 0.75) {
                    base = content.eval(p);
                } else {
                    float dither = fract(sin(dot(p, float2(78.233, 12.9898))) * 43758.5453) - 0.5;
                    float stepPx = radius / float(SAMPLES);
                    half4 accum = half4(0.0);
                    float weights = 0.0;
                    for (int i = -SAMPLES; i <= SAMPLES; i++) {
                        float dy = (float(i) + dither) * stepPx;
                        float u = dy / radius;
                        if (abs(u) <= 1.0) {
                            float w = exp(-3.0 * u * u);
                            float y = clamp(p.y + dy, 0.5, size.y - 0.5);
                            accum += content.eval(float2(p.x, y)) * w;
                            weights += w;
                        }
                    }
                    base = weights > 0.0 ? accum / weights : content.eval(p);
                }
                return mix(base, wash, t * washAlpha);
            }
        """
    }
}
