package com.qvault.app.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qvault.app.ui.theme.QuantumCyan
import com.qvault.app.ui.theme.QuantumEmerald
import com.qvault.app.ui.theme.QuantumViolet
import com.qvault.app.ui.theme.StippleMist
import com.qvault.app.ui.theme.VaultBorder
import com.qvault.app.ui.theme.VaultObsidian
import com.qvault.app.ui.theme.VaultSurface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

// ---------------------------------------------------------------------------
// 1. Minimal Flat 2D Vector Brand Mark (matches adaptive launcher icon exactly)
// ---------------------------------------------------------------------------

/**
 * Pure minimal flat 2D geometric "Q" vector emblem—two clean rounded strokes, zero fake 3D or clutter.
 */
@Composable
fun QVaultVectorMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    ringColor: Color = Color(0xFFF4F6FA),
    slashColor: Color = QuantumEmerald,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val stroke = s * 0.175f
        val cx = s * 0.485f
        val cy = s * 0.485f
        val r = s * 0.36f

        // Open continuous circular arc with symmetric 78-degree opening at bottom-right (45 deg)
        drawArc(
            color = ringColor,
            startAngle = 84f,
            sweepAngle = 282f,
            useCenter = false,
            topLeft = Offset(cx - r, cy - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        // Diagonal 45-degree capsule tail / key-turn slash
        drawLine(
            color = slashColor,
            start = Offset(s * 0.56f, s * 0.56f),
            end = Offset(s * 0.875f, s * 0.875f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

// ---------------------------------------------------------------------------
// 2. Smooth continuous frame clock (never snaps or stutters on loop boundaries)
// ---------------------------------------------------------------------------

@Composable
private fun rememberShaderTime(speed: Float = 1f): Float {
    var elapsed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(speed) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    elapsed += dt * speed
                    if (elapsed > 10_000f) elapsed -= 10_000f
                }
                lastNanos = frameNanos
            }
        }
    }
    return elapsed
}

// ---------------------------------------------------------------------------
// 3. Domain-Warped Fluid Smoky Aurora Backdrop (AGSL GPU shader on Android 13+)
// ---------------------------------------------------------------------------

private const val FLUID_SMOKE_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float iIntensity;

float hash(float2 p) {
    return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453123);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + float2(1.0, 0.0));
    float c = hash(i + float2(0.0, 1.0));
    float d = hash(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm(float2 p) {
    float v = 0.0;
    float a = 0.52;
    float2x2 rot = float2x2(0.80, -0.60, 0.60, 0.80);
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = rot * p * 2.02 + float2(17.3, 9.2);
        a *= 0.5;
    }
    return v;
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(iResolution, float2(1.0));
    float aspect = iResolution.x / max(iResolution.y, 1.0);
    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5) * 2.35;
    float t = iTime * 0.16;

    // Two-stage domain warp producing organic curling vapor ribbons
    float2 q = float2(
        fbm(p + float2(0.0, t * 0.7)),
        fbm(p + float2(4.6, 1.9) - float2(t * 0.55, 0.0))
    );
    float2 r = float2(
        fbm(p + 2.6 * q + float2(1.7, 8.3) + float2(t * 0.65, -t * 0.35)),
        fbm(p + 2.4 * q + float2(7.9, 2.6) + float2(-t * 0.45, t * 0.5))
    );
    float f = fbm(p + 2.1 * r);

    float3 baseVoid = float3(0.024, 0.027, 0.043);      // #06070B
    float3 deepViolet = float3(0.16, 0.06, 0.31);       // velvety twilight plum
    float3 mistViolet = float3(0.32, 0.16, 0.56);       // soft amethyst ribbon
    float3 mossLime = float3(0.18, 0.34, 0.07);         // moody organic alien green vapor
    float3 glowLime = float3(0.54, 0.84, 0.19);         // subtle bio-lime filament
    float3 slateBlue = float3(0.10, 0.18, 0.29);        // cool misty twilight edge

    float violetBand = smoothstep(0.28, 0.82, f) * smoothstep(0.18, 0.85, q.x);
    float limeBand = smoothstep(0.38, 0.86, r.y) * smoothstep(0.32, 0.78, f);
    float limeEdge = smoothstep(0.68, 0.94, f * r.y * 1.42);
    float slateBand = smoothstep(0.34, 0.80, q.y) * (1.0 - limeBand * 0.6);

    float3 smoke = deepViolet * smoothstep(0.22, 0.76, f);
    smoke = mix(smoke, mistViolet, violetBand * 0.65);
    smoke += slateBlue * slateBand * 0.52;
    smoke = mix(smoke, mossLime, limeBand * 0.82);
    smoke += glowLime * limeEdge * 0.32;

    // Gentle framing pockets so dark areas stay genuinely moody and crisp
    float vignette = smoothstep(1.38, 0.12, length((uv - float2(0.5, 0.46)) * float2(1.05, 0.92)));
    float bandCarve = 0.52 + 0.48 * sin(uv.y * 5.2 - t * 1.4 + q.x * 2.4);

    float3 color = baseVoid + smoke * (0.48 * iIntensity) * (0.42 + 0.58 * vignette) * bandCarve;

    // Micro-dither to prevent dark OLED gradient banding
    color += (hash(fragCoord + fract(iTime) * 31.0) - 0.5) / 160.0;
    return half4(clamp(color, 0.0, 1.0), 1.0);
}
"""

/**
 * Organic smoky ultraviolet + moody alien bio-lime fluid backdrop powered by a real-time
 * AGSL domain-warped fBM shader on Android 13+ (with smooth layered vapor fallback on API 26–32),
 * accented by sparse pinpoint floating bio-lime dust motes.
 */
@Composable
fun QuantumNebulaBackdrop(
    modifier: Modifier = Modifier,
    intensity: Float = 0.85f,
    showMotes: Boolean = true,
) {
    val time = rememberShaderTime(speed = 1f)
    val runtimeShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(FLUID_SMOKE_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(VaultObsidian),
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && runtimeShader != null) {
            runtimeShader.setFloatUniform("iResolution", w, h)
            runtimeShader.setFloatUniform("iTime", time)
            runtimeShader.setFloatUniform("iIntensity", intensity)
            drawRect(brush = ShaderBrush(runtimeShader))
        } else {
            // Smooth oblique organic smoke ribbon fallback for Android 8–12
            val t = time * 0.22f
            val a = intensity.coerceIn(0.3f, 1.4f)
            val ribbons = listOf(
                Triple(Offset(w * (0.28f + 0.14f * cos(t)), h * (0.26f + 0.08f * sin(t))), Color(0xFF421C7A), 0.24f * a),
                Triple(Offset(w * (0.78f + 0.12f * sin(t * 0.8f)), h * (0.36f + 0.10f * cos(t))), Color(0xFF3E6B19), 0.22f * a),
                Triple(Offset(w * (0.22f + 0.15f * sin(t + 1.9f)), h * (0.48f + 0.09f * cos(t))), Color(0xFF325914), 0.19f * a),
                Triple(Offset(w * (0.62f + 0.16f * cos(t + 2.4f)), h * (0.76f + 0.08f * sin(t))), Color(0xFF2B1752), 0.22f * a),
                Triple(Offset(w * (0.38f + 0.12f * sin(t + 3.7f)), h * (0.86f + 0.06f * cos(t))), Color(0xFF2D5414), 0.16f * a),
            )
            ribbons.forEachIndexed { idx, (center, color, alpha) ->
                withTransform({
                    rotate(degrees = -24f + idx * 14f, pivot = center)
                    scale(scaleX = 1.65f, scaleY = 0.72f, pivot = center)
                }) {
                    val rad = minOf(w, h) * 0.56f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(color.copy(alpha = alpha), color.copy(alpha = alpha * 0.25f), Color.Transparent),
                            center = center,
                            radius = rad,
                        ),
                        radius = rad,
                        center = center,
                    )
                }
            }
        }

        // Sparse sharp floating bioluminescent flecks (restrained—never noisy snow)
        if (showMotes) {
            val moteCount = 8
            for (i in 0 until moteCount) {
                val seedX = ((i * 37 + 14) % 92 + 4) / 100f
                val seedY = ((i * 59 + 11) % 100) / 100f
                val speedY = 0.012f + (i % 3) * 0.006f
                val py = ((seedY - time * speedY) % 1f + 1f) % 1f
                val px = seedX + 0.025f * sin(time * (0.45f + i * 0.09f) + i * 1.7f)
                val fade = (0.35f + 0.65f * sin(time * (1.1f + i * 0.23f) + i)).coerceIn(0f, 1f)
                val edgeFade = sin(py * PI.toFloat()).coerceIn(0f, 1f)
                val pos = Offset(w * px, h * py)
                val coreColor = when (i % 4) {
                    0, 2 -> QuantumEmerald
                    1 -> Color(0xFFD8B4FE)
                    else -> StippleMist
                }
                val glowAlpha = fade * edgeFade * 0.34f * intensity.coerceAtMost(1.2f)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(coreColor.copy(alpha = glowAlpha), Color.Transparent),
                        center = pos,
                        radius = 7.dp.toPx(),
                    ),
                    radius = 7.dp.toPx(),
                    center = pos,
                )
                drawCircle(
                    color = coreColor.copy(alpha = (fade * edgeFade * 0.85f).coerceIn(0f, 0.9f)),
                    radius = (if (i % 3 == 0) 1.55.dp else 1.05.dp).toPx(),
                    center = pos,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 4. Morphing Liquid-Glass Iridescent Alien Droplet (AGSL shader on API 33+)
// ---------------------------------------------------------------------------

private const val LIQUID_BUBBLE_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float iEnergy;

float blobRadius(float ang, float t, float e) {
    float amp = mix(0.058, 0.105, e);
    float d = 0.0;
    d += amp * 0.92 * sin(2.0 * ang + t * 1.55 + 0.4);
    d += amp * 0.68 * cos(3.0 * ang - t * 2.15);
    d += amp * 0.36 * sin(4.0 * ang + t * 2.85 + 1.7);
    d += amp * 0.20 * cos(5.0 * ang - t * 1.9);
    return 0.72 + d;
}

half4 main(float2 fragCoord) {
    float2 uv = (fragCoord - 0.5 * iResolution) / (0.5 * min(iResolution.x, iResolution.y));
    float t = iTime;
    float e = iEnergy;

    // Gentle organic drift inside frame
    uv -= float2(0.03 * sin(t * 0.9), 0.035 * cos(t * 1.25));

    float dist = length(uv);
    float ang = atan(uv.y, uv.x);
    float rad = blobRadius(ang, t, e);

    // Subtle soft ambient caustic glow just outside the liquid membrane
    float outerDist = max(dist - rad, 0.0);
    float aura = exp(-outerDist * 7.8) * (0.28 + 0.16 * e);
    float3 lime = float3(0.72, 1.00, 0.24);     // #B8FF3D bio-lime
    float3 violet = float3(0.66, 0.42, 0.98);   // #A86BFA iridescent violet
    float3 aqua = float3(0.20, 0.90, 0.76);     // #33E6C2 thin-film teal

    float rimPhase = ang - t * 0.55;
    float wViolet = smoothstep(-0.2, 0.85, sin(rimPhase + 2.2));
    float wLime = smoothstep(-0.2, 0.85, sin(rimPhase + 0.1));
    float wAqua = smoothstep(-0.15, 0.88, sin(rimPhase - 1.9));
    float3 thinFilm = normalize(lime * (wLime + 0.12) + violet * (wViolet + 0.14) + aqua * (wAqua + 0.10)) * 1.15;

    float3 auraCol = thinFilm * aura * 0.55;

    // Anti-aliased droplet silhouette
    float px = 2.4 / max(min(iResolution.x, iResolution.y), 1.0);
    float mask = 1.0 - smoothstep(rad - px, rad + px, dist);

    // Normalized radial coordinate inside warped membrane
    float nr = clamp(dist / max(rad, 0.001), 0.0, 1.0);
    float z = sqrt(max(1.0 - nr * nr, 0.0001));

    // Subtle liquid ripple normal perturbation
    float ripX = 0.08 * sin(uv.y * 7.0 + t * 2.2) * cos(uv.x * 5.0 - t * 1.5);
    float ripY = 0.08 * cos(uv.x * 7.0 - t * 2.0) * sin(uv.y * 5.0 + t * 1.6);
    float3 N = normalize(float3(uv / max(rad, 0.001) + float2(ripX, ripY), z * 0.88));
    float3 V = float3(0.0, 0.0, 1.0);

    // Schlick Fresnel creates razor-real glossy soap-bubble/obsidian membrane rim
    float ndv = max(dot(N, V), 0.0);
    float fresnel = pow(1.0 - ndv, 2.45);
    float razorRim = pow(1.0 - ndv, 6.2);

    // Dark smoky refractive interior with soft internal caustic lobes
    float3 interior = float3(0.055, 0.062, 0.082);
    interior += violet * smoothstep(0.15, 0.95, -uv.y * 0.9 + 0.25) * (1.0 - nr * 0.35) * 0.24;
    interior += lime * smoothstep(0.10, 0.95, uv.y * 0.85 - uv.x * 0.65) * 0.26;
    interior += aqua * smoothstep(0.20, 0.95, uv.x * 0.9 + uv.y * 0.5) * 0.22;

    // Curved specular sheen on upper-top crown & secondary lower bounce
    float3 L1 = normalize(float3(-0.38, -0.78, 0.50));
    float3 H1 = normalize(L1 + V);
    float spec1 = pow(max(dot(N, H1), 0.0), 42.0) * 0.68;

    float3 L2 = normalize(float3(0.72, 0.44, 0.52));
    float3 H2 = normalize(L2 + V);
    float spec2 = pow(max(dot(N, H2), 0.0), 18.0) * 0.34;

    // Subtle crisp internal refraction band tracing the thin-film outer contour
    float innerBand = smoothstep(0.68, 0.88, nr) * (1.0 - smoothstep(0.90, 0.99, nr));
    float3 filmShift = mix(thinFilm, float3(0.92, 0.97, 1.0), razorRim * 0.45);

    float3 bubbleCol = interior
        + filmShift * fresnel * 0.95
        + thinFilm * innerBand * 0.42
        + float3(0.92, 0.88, 1.0) * spec1
        + aqua * spec2;

    // Tiny glassy caustic glint dot inside left-center chamber (like the reference droplet)
    float glint = exp(-length(uv - float2(-0.18 + 0.04 * sin(t), -0.06 + 0.03 * cos(t))) * 26.0);
    bubbleCol += float3(0.96, 1.0, 0.88) * glint * 0.85;

    float bubbleAlpha = mix(0.84, 0.99, fresnel);
    float outAlpha = clamp(mask * bubbleAlpha + (1.0 - mask) * aura, 0.0, 1.0);
    float3 outColor = mix(auraCol / max(aura, 0.001), clamp(bubbleCol, 0.0, 1.0), mask);

    // AGSL requires premultiplied alpha output
    return half4(outColor * outAlpha, outAlpha);
}
"""

/**
 * Floating organic liquid-glass iridescent droplet inspired by thin-film ferrofluid/soap-bubble optics
 * (deep translucent obsidian core with acid bio-lime, electric violet, and aqua Fresnel rim shimmer).
 * Uses a real-time AGSL RuntimeShader on Android 13+ with a harmonic cubic-Bezier Canvas fallback on API 26–32.
 */
@Composable
fun LiquidIridescentBubble(
    modifier: Modifier = Modifier,
    size: Dp = 84.dp,
    active: Boolean = false,
) {
    val time = rememberShaderTime(speed = if (active) 1.75f else 1.0f)
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(LIQUID_BUBBLE_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        if (w <= 0f || h <= 0f) return@Canvas

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null) {
            shader.setFloatUniform("iResolution", w, h)
            shader.setFloatUniform("iTime", time)
            shader.setFloatUniform("iEnergy", if (active) 1f else 0.25f)
            drawRect(brush = ShaderBrush(shader))
        } else {
            // Smooth harmonic deformed Bezier droplet fallback (API 26–32)
            val cx = w / 2f + w * 0.025f * sin(time * 0.9f)
            val cy = h / 2f + h * 0.03f * cos(time * 1.2f)
            val baseR = minOf(w, h) * 0.36f
            val amp = if (active) 0.10f else 0.06f
            val count = 18
            val pts = Array(count) { i ->
                val ang = (i.toFloat() / count) * (2.0 * PI).toFloat()
                val deform = 1f +
                    amp * sin(2f * ang + time * 1.6f) +
                    amp * 0.65f * cos(3f * ang - time * 2.1f) +
                    amp * 0.32f * sin(4f * ang + time * 2.7f)
                Offset(cx + baseR * deform * cos(ang), cy + baseR * deform * sin(ang))
            }
            val path = Path()
            for (i in 0 until count) {
                val p0 = pts[(i - 1 + count) % count]
                val p1 = pts[i]
                val p2 = pts[(i + 1) % count]
                val p3 = pts[(i + 2) % count]
                if (i == 0) path.moveTo(p1.x, p1.y)
                val cp1 = Offset(p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f)
                val cp2 = Offset(p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f)
                path.cubicTo(cp1.x, cp1.y, cp2.x, cp2.y, p2.x, p2.y)
            }
            path.close()

            // Outer faint halo
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFF9F67FA).copy(alpha = 0.24f), QuantumEmerald.copy(alpha = 0.12f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = baseR * 1.38f,
                ),
                radius = baseR * 1.38f,
                center = Offset(cx, cy),
            )
            // Glossy translucent dark interior
            drawPath(
                path = path,
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF181924), Color(0xFF0E181A), Color(0xFF281A3D)),
                    center = Offset(cx - baseR * 0.18f, cy - baseR * 0.22f),
                    radius = baseR * 1.25f,
                ),
            )
            // Iridescent thin-film rim stroke
            drawPath(
                path = path,
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color(0xFFA86BFA),
                        Color(0xFF2EE6C5),
                        QuantumEmerald,
                        Color(0xFF84CC16),
                        Color(0xFFC084FC),
                        Color(0xFFA86BFA),
                    ),
                    center = Offset(cx, cy),
                ),
                style = Stroke(width = 2.6.dp.toPx()),
            )
            // Tiny glint dot inside droplet
            drawCircle(
                color = Color(0xFFF3FFE0).copy(alpha = 0.85f),
                radius = 1.6.dp.toPx(),
                center = Offset(cx - baseR * 0.22f, cy - baseR * 0.08f),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 5. Gemini-Style 3D Perspective Flowing Stipple Dot-Wave Surface
// ---------------------------------------------------------------------------

/**
 * Dreamy atmospheric rounded container draped with a continuously undulating 3D parametric
 * particle-mesh silk veil made of silky converging halftone micro-dots.
 */
@Composable
fun StippleWaveCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    speed: Float = 1f,
    bioTint: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val time = rememberShaderTime(speed = speed)
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .clip(shape),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            // Soft luminous mist wash (deep velvet slate-navy rising toward a muted glow at upper center)
            drawRect(
                brush = Brush.verticalGradient(
                    colors = if (bioTint) {
                        listOf(Color(0xFF131829), Color(0xFF1D283D), Color(0xFF16202C))
                    } else {
                        listOf(Color(0xFF162138), Color(0xFF2A3B5C), Color(0xFF1E2A45))
                    },
                ),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = if (bioTint) {
                        listOf(Color(0xFF475580).copy(alpha = 0.42f), Color(0xFF2D1E4D).copy(alpha = 0.22f), Color.Transparent)
                    } else {
                        listOf(Color(0xFF5D739C).copy(alpha = 0.46f), Color(0xFF334366).copy(alpha = 0.16f), Color.Transparent)
                    },
                    center = Offset(w * (0.50f + 0.08f * sin(time * 0.35f)), h * (0.28f + 0.05f * cos(time * 0.3f))),
                    radius = maxOf(w, h) * 0.68f,
                ),
                radius = maxOf(w, h) * 0.68f,
                center = Offset(w * (0.50f + 0.08f * sin(time * 0.35f)), h * (0.28f + 0.05f * cos(time * 0.3f))),
            )

            // Draped 3D flowing curved stipple silk mesh projected in perspective along lower curves
            val cols = 48
            val rows = 28
            val t = time * 0.85f
            val focal = minOf(w, h) * 1.08f
            val baseDotPx = 0.92.dp.toPx()

            for (r in 0 until rows) {
                val v = r.toFloat() / (rows - 1) // 0 = far/back, 1 = near/front
                val zDepth = 1.18f + (1f - v) * 2.15f
                val persp = focal / zDepth

                for (c in 0 until cols) {
                    val u = (c.toFloat() / (cols - 1)) * 2f - 1f // -1 .. 1

                    // Graceful organic twisting fold creating swirling silk contours
                    val twist = sin(u * 2.15f + v * 3.1f - t * 0.72f)
                    val swell = cos(u * 1.45f - v * 2.65f + t * 0.56f)
                    val ridge = sin((u * u * 1.3f + v * 2.2f) * 2.1f - t * 0.92f)

                    val x3d = u * (1.28f + 0.18f * twist) + 0.12f * swell * (1f - v)
                    val elevation = 0.22f * twist + 0.17f * swell + 0.08f * ridge
                    val y3d = 0.52f + (v - 0.35f) * 0.44f - elevation

                    val sx = w * 0.5f + x3d * persp * 0.82f
                    val sy = h * 0.52f + y3d * persp * 0.64f

                    if (sx < -4f || sx > w + 4f || sy < h * 0.06f || sy > h + 4f) continue

                    // Fade smoothly near the upper center where text sits; concentrate luminous shimmer on draped lower folds
                    val lowerWeight = ((sy / h) - 0.20f).coerceIn(0f, 1f).pow(1.45f)
                    val crestLight = (0.5f + 0.5f * ridge).pow(1.35f)
                    val depthFade = (0.28f + 0.72f * v)
                    val alpha = (lowerWeight * depthFade * (0.18f + 0.62f * crestLight)).coerceIn(0f, 0.76f)
                    if (alpha < 0.025f) continue

                    val dotColor = if (bioTint) {
                        when {
                            crestLight > 0.78f && u > 0.12f -> Color(0xFFD9FF8C)
                            twist < -0.45f -> Color(0xFFD8B4FE)
                            else -> StippleMist
                        }
                    } else {
                        Color(0xFFE6EEFC)
                    }
                    val radius = baseDotPx * (0.58f + 0.72f * v * (0.55f + 0.45f * crestLight))
                    drawCircle(
                        color = dotColor.copy(alpha = alpha),
                        radius = radius,
                        center = Offset(sx, sy),
                    )
                }
            }

            // Soft vignette rim blending edges subtly inward
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.09f),
                        Color.White.copy(alpha = 0.03f),
                        Color.White.copy(alpha = 0.11f),
                    ),
                ),
                cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx()),
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        content()
    }
}

// ---------------------------------------------------------------------------
// 6. Smoked Glass Card & Editorial Gradient Hairline Divider (Reference 1)
// ---------------------------------------------------------------------------

/**
 * Sleek dark smoked-obsidian glass card with ultra-restrained translucent hairline border
 * and whisper-soft inner violet/lime diagonal sheen.
 */
@Composable
fun SmokedGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    containerColor: Color = VaultSurface.copy(alpha = 0.80f),
    highlighted: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(containerColor),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = 1.dp.toPx()
            val cr = cornerRadius.toPx()
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = if (highlighted) {
                        listOf(
                            QuantumEmerald.copy(alpha = 0.48f),
                            QuantumViolet.copy(alpha = 0.36f),
                            Color.White.copy(alpha = 0.08f),
                        )
                    } else {
                        listOf(
                            Color.White.copy(alpha = 0.13f),
                            Color.White.copy(alpha = 0.06f),
                            QuantumViolet.copy(alpha = 0.10f),
                        )
                    },
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                size = Size(size.width - strokePx, size.height - strokePx),
                cornerRadius = CornerRadius(cr, cr),
                style = Stroke(width = strokePx),
            )
        }
        content()
    }
}

/**
 * Razor-thin acid bio-lime -> violet -> aqua fading horizontal accent rule with a slow drifting light bead.
 */
@Composable
fun QuantumHairlineRule(
    modifier: Modifier = Modifier,
    animatePulse: Boolean = true,
) {
    val transition = rememberInfiniteTransition(label = "hairline_rule")
    val pulseX by transition.animateFloat(
        initialValue = 0.02f,
        targetValue = 0.86f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6_200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "hairline_bead",
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp),
    ) {
        val y = size.height / 2f
        val w = size.width
        drawLine(
            color = VaultBorder.copy(alpha = 0.45f),
            start = Offset(0f, y),
            end = Offset(w, y),
            strokeWidth = 0.8.dp.toPx(),
        )
        drawLine(
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.00f to QuantumEmerald.copy(alpha = 0.92f),
                    0.34f to QuantumViolet.copy(alpha = 0.72f),
                    0.62f to QuantumCyan.copy(alpha = 0.35f),
                    0.88f to Color.Transparent,
                ),
            ),
            start = Offset(0f, y),
            end = Offset(w, y),
            strokeWidth = 1.15.dp.toPx(),
            cap = StrokeCap.Round,
        )
        if (animatePulse) {
            val bx = w * pulseX
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(QuantumEmerald.copy(alpha = 0.65f), Color.Transparent),
                    center = Offset(bx, y),
                    radius = 5.dp.toPx(),
                ),
                radius = 5.dp.toPx(),
                center = Offset(bx, y),
            )
            drawCircle(
                color = Color(0xFFF3FFE0),
                radius = 1.3.dp.toPx(),
                center = Offset(bx, y),
            )
        }
    }
}

/**
 * Editorial tracked monospace section index eyebrow (e.g. `01 — PASSWORDS`) with fading gradient rule.
 */
@Composable
fun EditorialSectionHeader(
    index: String,
    label: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = index,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    color = QuantumEmerald,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "—  ${label.uppercase()}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    letterSpacing = 2.0.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (trailing != null) {
                Text(
                    text = trailing,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        QuantumHairlineRule(animatePulse = false)
    }
}

// ---------------------------------------------------------------------------
// 7. Synthesis / Processing Panel combining 3D Stipple Wave + Liquid Droplet
// ---------------------------------------------------------------------------

/**
 * Active cryptographic processing surface pairing the undulating Gemini 3D stipple silk wave
 * with the live morphing iridescent liquid-glass alien droplet.
 */
@Composable
fun QuantumSynthesisPanel(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    StippleWaveCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = if (compact) 22.dp else 28.dp,
        speed = 1.65f,
        bioTint = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = if (compact) 22.dp else 44.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            LiquidIridescentBubble(
                size = if (compact) 68.dp else 96.dp,
                active = true,
            )
            Spacer(Modifier.height(if (compact) 10.dp else 18.dp))
            Text(
                text = title,
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                color = Color(0xFFF6F8FC),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                letterSpacing = 1.4.sp,
                color = QuantumEmerald.copy(alpha = 0.92f),
                textAlign = TextAlign.Center,
            )
        }
    }
}
