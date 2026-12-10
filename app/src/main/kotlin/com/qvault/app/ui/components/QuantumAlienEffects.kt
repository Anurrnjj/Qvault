package com.qvault.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qvault.app.ui.theme.QuantumCyan
import com.qvault.app.ui.theme.QuantumEmerald
import com.qvault.app.ui.theme.QuantumViolet
import com.qvault.app.ui.theme.VaultObsidian
import com.qvault.app.ui.theme.VaultSurface
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ambient futuristic alien-tech nebula backdrop inspired by shimmering prismatic AI generation fields.
 * Uses pure GPU-accelerated Canvas radial plasma drifts, a faint micro-lattice dot matrix,
 * and delicate floating energy motes while preserving crisp contrast for foreground UI.
 */
@Composable
fun QuantumNebulaBackdrop(
    modifier: Modifier = Modifier,
    intensity: Float = 1f,
) {
    val transition = rememberInfiniteTransition(label = "quantum_nebula")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 18_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "nebula_drift",
    )
    val breathe by transition.animateFloat(
        initialValue = 0.82f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6_400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "nebula_breathe",
    )
    val shimmerSweep by transition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8_500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "nebula_sweep",
    )

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(VaultObsidian),
    ) {
        val w = size.width
        val h = size.height
        val minDim = minOf(w, h)
        val alphaScale = intensity.coerceIn(0.25f, 1.5f)

        // Orbiting bioluminescent plasma cloud 1 (emerald)
        val c1 = Offset(
            x = w * (0.26f + 0.16f * cos(drift)),
            y = h * (0.20f + 0.09f * sin(drift * 0.9f)),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    QuantumEmerald.copy(alpha = 0.22f * alphaScale),
                    QuantumEmerald.copy(alpha = 0.06f * alphaScale),
                    Color.Transparent,
                ),
                center = c1,
                radius = minDim * 0.78f * breathe,
            ),
            radius = minDim * 0.78f * breathe,
            center = c1,
        )

        // Orbiting bioluminescent plasma cloud 2 (alien cyan)
        val c2 = Offset(
            x = w * (0.76f + 0.14f * sin(drift + 1.2f)),
            y = h * (0.28f + 0.12f * cos(drift + 0.7f)),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    QuantumCyan.copy(alpha = 0.19f * alphaScale),
                    QuantumCyan.copy(alpha = 0.05f * alphaScale),
                    Color.Transparent,
                ),
                center = c2,
                radius = minDim * 0.72f * (2f - breathe),
            ),
            radius = minDim * 0.72f * (2f - breathe),
            center = c2,
        )

        // Deep lower plasma cloud 3 (prismatic violet-indigo shimmer)
        val c3 = Offset(
            x = w * (0.50f + 0.20f * cos(drift + 2.8f)),
            y = h * (0.78f + 0.10f * sin(drift + 2.1f)),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    QuantumViolet.copy(alpha = 0.17f * alphaScale),
                    QuantumCyan.copy(alpha = 0.05f * alphaScale),
                    Color.Transparent,
                ),
                center = c3,
                radius = minDim * 0.85f * breathe,
            ),
            radius = minDim * 0.85f * breathe,
            center = c3,
        )

        // Subtle futuristic micro-dot lattice that wakes up near the diagonal prism wave
        val spacing = 30.dp.toPx()
        val cols = (w / spacing).toInt() + 1
        val rows = (h / spacing).toInt() + 1
        for (r in 0..rows) {
            val py = r * spacing
            val ny = py / h.coerceAtLeast(1f)
            for (c in 0..cols) {
                val px = c * spacing
                val nx = px / w.coerceAtLeast(1f)
                val diag = nx * 0.55f + ny * 0.45f
                val dist = kotlin.math.abs(diag - shimmerSweep)
                val waveBoost = (1f - (dist / 0.24f).coerceIn(0f, 1f))
                val dotAlpha = (0.045f + 0.18f * waveBoost * waveBoost) * alphaScale
                val dotColor = if (waveBoost > 0.35f) QuantumCyan else Color(0xFF64748B)
                drawCircle(
                    color = dotColor.copy(alpha = dotAlpha.coerceAtMost(0.28f)),
                    radius = (1.0.dp + (0.9f * waveBoost).dp).toPx(),
                    center = Offset(px, py),
                )
            }
        }

        // Subtle diagonal iridescent veil sweep
        val sweepCenter = Offset(w * shimmerSweep, h * shimmerSweep)
        val band = minDim * 0.55f
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    QuantumCyan.copy(alpha = 0.045f * alphaScale),
                    QuantumEmerald.copy(alpha = 0.055f * alphaScale),
                    QuantumViolet.copy(alpha = 0.04f * alphaScale),
                    Color.Transparent,
                ),
                start = Offset(sweepCenter.x - band, sweepCenter.y - band * 0.6f),
                end = Offset(sweepCenter.x + band, sweepCenter.y + band * 0.6f),
            ),
        )
    }
}

/**
 * Animated alien-technology quantum core medallion featuring counter-rotating segmented orbital rings,
 * precision astro-ticks, an inscribed rotating ML-KEM lattice hexagon, swirling prismatic halo,
 * and pulsing orbital beacons.
 */
@Composable
fun QuantumAlienCoreOrb(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 124.dp,
    active: Boolean = false,
) {
    val transition = rememberInfiniteTransition(label = "alien_core")
    val slowAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "slow_orbit",
    )
    val fastAngle by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "fast_orbit",
    )
    val prismAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3_600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "prism_spin",
    )
    val pulse by transition.animateFloat(
        initialValue = 0.90f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "core_pulse",
    )
    val energy by animateFloatAsState(
        targetValue = if (active) 1f else 0.55f,
        animationSpec = tween(durationMillis = 450),
        label = "core_energy",
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f
            val center = Offset(r, r)

            // Outer volumetric alien aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        QuantumCyan.copy(alpha = 0.34f * energy),
                        QuantumEmerald.copy(alpha = 0.22f * energy),
                        QuantumViolet.copy(alpha = 0.12f * energy),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = r * (0.98f * pulse).coerceAtMost(1.04f),
                ),
                radius = r,
                center = center,
            )

            // Outer precision glyph ticks
            rotate(degrees = slowAngle * 0.5f, pivot = center) {
                val tickCount = 24
                for (i in 0 until tickCount) {
                    val rad = (i * (360f / tickCount)) * (PI / 180.0)
                    val major = i % 6 == 0
                    val innerR = r * if (major) 0.85f else 0.89f
                    val outerR = r * 0.94f
                    drawLine(
                        color = (if (major) QuantumCyan else QuantumEmerald).copy(
                            alpha = (if (major) 0.72f else 0.28f) * energy,
                        ),
                        start = Offset(
                            center.x + innerR * cos(rad).toFloat(),
                            center.y + innerR * sin(rad).toFloat(),
                        ),
                        end = Offset(
                            center.x + outerR * cos(rad).toFloat(),
                            center.y + outerR * sin(rad).toFloat(),
                        ),
                        strokeWidth = (if (major) 1.7.dp else 1.0.dp).toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }

            // Segmented iridescent primary orbital ring
            rotate(degrees = if (active) prismAngle * 1.4f else slowAngle, pivot = center) {
                val ringRadius = r * 0.79f
                val topLeft = Offset(center.x - ringRadius, center.y - ringRadius)
                val arcSize = Size(ringRadius * 2f, ringRadius * 2f)
                val sweepBrush = Brush.sweepGradient(
                    colors = listOf(
                        QuantumEmerald,
                        QuantumCyan,
                        QuantumViolet,
                        Color.Transparent,
                        QuantumCyan,
                        QuantumEmerald,
                    ),
                    center = center,
                )
                drawArc(
                    brush = sweepBrush,
                    startAngle = 0f,
                    sweepAngle = 118f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
                )
                drawArc(
                    brush = sweepBrush,
                    startAngle = 165f,
                    sweepAngle = 92f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round),
                )
                drawArc(
                    color = QuantumEmerald.copy(alpha = 0.65f * energy),
                    startAngle = 290f,
                    sweepAngle = 38f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
                )

                // Orbiting luminous nodes on outer ring
                val beaconAngles = listOf(0f, 165f, 290f)
                beaconAngles.forEachIndexed { idx, deg ->
                    val rad = deg * (PI / 180.0)
                    val bx = center.x + ringRadius * cos(rad).toFloat()
                    val by = center.y + ringRadius * sin(rad).toFloat()
                    val nodeColor = if (idx == 1) QuantumViolet else QuantumCyan
                    drawCircle(
                        color = nodeColor.copy(alpha = 0.45f),
                        radius = 4.5.dp.toPx(),
                        center = Offset(bx, by),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.92f),
                        radius = 1.9.dp.toPx(),
                        center = Offset(bx, by),
                    )
                }
            }

            // Counter-rotating inscribed lattice hexagon (ML-KEM homage)
            rotate(degrees = if (active) fastAngle * 1.5f else fastAngle * 0.55f, pivot = center) {
                val hexR = r * 0.65f
                val hexPath = Path()
                for (i in 0 until 6) {
                    val rad = (i * 60f - 30f) * (PI / 180.0)
                    val px = center.x + hexR * cos(rad).toFloat()
                    val py = center.y + hexR * sin(rad).toFloat()
                    if (i == 0) hexPath.moveTo(px, py) else hexPath.lineTo(px, py)
                }
                hexPath.close()
                drawPath(
                    path = hexPath,
                    color = QuantumCyan.copy(alpha = 0.34f * energy),
                    style = Stroke(width = 1.2.dp.toPx()),
                )

                val arcR = r * 0.69f
                val tl = Offset(center.x - arcR, center.y - arcR)
                val sz = Size(arcR * 2f, arcR * 2f)
                drawArc(
                    color = QuantumViolet.copy(alpha = 0.58f * energy),
                    startAngle = 35f,
                    sweepAngle = 58f,
                    useCenter = false,
                    topLeft = tl,
                    size = sz,
                    style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
                )
                drawArc(
                    color = QuantumEmerald.copy(alpha = 0.62f * energy),
                    startAngle = 215f,
                    sweepAngle = 58f,
                    useCenter = false,
                    topLeft = tl,
                    size = sz,
                    style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
                )
            }

            // Swirling holographic rim encircling the inner obsidian nucleus
            val nucleusR = r * 0.48f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF102230), Color(0xFF070D18)),
                    center = center,
                    radius = nucleusR,
                ),
                radius = nucleusR,
                center = center,
            )
            rotate(degrees = prismAngle, pivot = center) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            QuantumEmerald,
                            QuantumCyan,
                            Color(0xFF818CF8),
                            QuantumCyan.copy(alpha = 0.35f),
                            QuantumEmerald,
                        ),
                        center = center,
                    ),
                    radius = nucleusR,
                    center = center,
                    style = Stroke(width = 2.0.dp.toPx()),
                )
            }
        }

        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = QuantumCyan,
            modifier = Modifier.size(size * 0.28f),
        )
    }
}

/**
 * Compact live orbital reactor badge for the TopAppBar so the app subtly breathes with futuristic energy.
 */
@Composable
fun QuantumMiniCore(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
) {
    val transition = rememberInfiniteTransition(label = "mini_core")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7_500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "mini_spin",
    )

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f
            val center = Offset(r, r)
            drawCircle(
                color = Color(0xFF0A1422),
                radius = r * 0.86f,
                center = center,
            )
            rotate(degrees = spin, pivot = center) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            QuantumEmerald,
                            QuantumCyan,
                            QuantumViolet.copy(alpha = 0.8f),
                            QuantumEmerald.copy(alpha = 0.2f),
                            QuantumEmerald,
                        ),
                        center = center,
                    ),
                    radius = r * 0.88f,
                    center = center,
                    style = Stroke(width = 1.6.dp.toPx()),
                )
            }
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = QuantumEmerald,
            modifier = Modifier.size(size * 0.48f),
        )
    }
}

/**
 * Glassy obsidian card wrapped in a slowly revolving subtle holographic prism rim.
 */
@Composable
fun QuantumPrismCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    borderAlpha: Float = 0.52f,
    containerColor: Color = VaultSurface.copy(alpha = 0.88f),
    content: @Composable BoxScope.() -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "prism_card")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "prism_border_angle",
    )

    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(containerColor),
    ) {
        content()
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = 1.15.dp.toPx()
            val cr = cornerRadius.toPx()
            val rad = angle * (PI / 180.0)
            val dx = (size.width * 0.6f * cos(rad)).toFloat()
            val dy = (size.height * 0.6f * sin(rad)).toFloat()
            val center = Offset(size.width / 2f, size.height / 2f)
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        QuantumEmerald.copy(alpha = borderAlpha),
                        QuantumCyan.copy(alpha = borderAlpha * 0.85f),
                        Color(0xFF24324A).copy(alpha = 0.55f),
                        QuantumViolet.copy(alpha = borderAlpha * 0.72f),
                        Color(0xFF24324A).copy(alpha = 0.55f),
                    ),
                    start = Offset(center.x - dx, center.y - dy),
                    end = Offset(center.x + dx, center.y + dy),
                ),
                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                size = Size(size.width - strokePx, size.height - strokePx),
                cornerRadius = CornerRadius(cr, cr),
                style = Stroke(width = strokePx),
            )
        }
    }
}

/**
 * Full-bleed shimmering prismatic "synthesis" card mimicking the luminous morphing aurora & scanning lattice
 * seen during futuristic AI image generation—used for keygen, unlocking, OCR encryption, and PDF decryption.
 */
@Composable
fun QuantumSynthesisPanel(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val transition = rememberInfiniteTransition(label = "quantum_synth")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "synth_phase",
    )
    val scanY by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "synth_scan_y",
    )

    QuantumPrismCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = if (compact) 18.dp else 24.dp,
        borderAlpha = 0.88f,
        containerColor = Color(0xFF08101D),
    ) {
        // Swirling Nano-Banana-like prismatic liquid plasma aurora + alien scanline
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val maxDim = maxOf(w, h)

            val p1 = Offset(w * (0.28f + 0.25f * cos(phase)), h * (0.35f + 0.28f * sin(phase)))
            val p2 = Offset(w * (0.72f + 0.24f * sin(phase * 1.1f)), h * (0.62f + 0.26f * cos(phase)))
            val p3 = Offset(w * (0.50f + 0.30f * sin(phase + 2.2f)), h * (0.28f + 0.30f * cos(phase + 1.5f)))

            drawCircle(
                brush = Brush.radialGradient(
                    listOf(QuantumEmerald.copy(alpha = 0.38f), Color.Transparent),
                    center = p1,
                    radius = maxDim * 0.62f,
                ),
                center = p1,
                radius = maxDim * 0.62f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(QuantumCyan.copy(alpha = 0.36f), Color.Transparent),
                    center = p2,
                    radius = maxDim * 0.58f,
                ),
                center = p2,
                radius = maxDim * 0.58f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(QuantumViolet.copy(alpha = 0.34f), Color.Transparent),
                    center = p3,
                    radius = maxDim * 0.56f,
                ),
                center = p3,
                radius = maxDim * 0.56f,
            )

            // Fine shimmering constellation particles twinkling across the plasma cloud
            for (i in 0 until 22) {
                val fx = ((i * 37 + 13) % 100) / 100f
                val fy = ((i * 61 + 29) % 100) / 100f
                val twinkle = (0.5f + 0.5f * sin(phase * 2.2f + i * 0.9f))
                val cx = w * fx
                val cy = h * fy
                drawCircle(
                    color = (if (i % 3 == 0) QuantumCyan else if (i % 3 == 1) Color.White else QuantumEmerald)
                        .copy(alpha = 0.14f + 0.52f * twinkle),
                    radius = (0.9f + 1.3f * twinkle).dp.toPx(),
                    center = Offset(cx, cy),
                )
            }

            // Glowing horizontal laser/prism scan sweep
            val lineY = h * scanY
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        QuantumCyan.copy(alpha = 0.22f),
                        Color.Transparent,
                    ),
                    startY = lineY - 22.dp.toPx(),
                    endY = lineY + 22.dp.toPx(),
                ),
                topLeft = Offset(0f, lineY - 22.dp.toPx()),
                size = Size(w, 44.dp.toPx()),
            )
            drawLine(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, QuantumCyan.copy(alpha = 0.9f), QuantumEmerald, Color.Transparent),
                ),
                start = Offset(0f, lineY),
                end = Offset(w, lineY),
                strokeWidth = 1.4.dp.toPx(),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = if (compact) 18.dp else 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            QuantumAlienCoreOrb(
                icon = icon,
                size = if (compact) 72.dp else 112.dp,
                active = true,
            )
            Spacer(Modifier.height(if (compact) 10.dp else 16.dp))
            Text(
                text = title,
                style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.35f),
                border = BorderStroke(0.8.dp, QuantumCyan.copy(alpha = 0.4f)),
            ) {
                Text(
                    text = subtitle,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = QuantumCyan,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
    }
}
