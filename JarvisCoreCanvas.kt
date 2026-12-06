package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.data.CoreVisualState
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.StateAmber
import com.example.ui.theme.StateCrimson
import com.example.ui.theme.StateEmerald
import com.example.ui.theme.StateViolet
import com.example.ui.theme.TextMuted
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun JarvisCoreVisualizer(
    state: CoreVisualState,
    amplitude: Float,
    onCoreTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val targetColor = when (state) {
        CoreVisualState.IDLE -> HoloCyan
        CoreVisualState.LISTENING -> StateEmerald
        CoreVisualState.THINKING -> StateViolet
        CoreVisualState.SPEAKING -> ElectricBlue
        CoreVisualState.EXECUTING -> StateAmber
        CoreVisualState.ERROR -> StateCrimson
        CoreVisualState.OFFLINE -> TextMuted
    }

    val coreColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(350),
        label = "coreColor"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "jarvisCore")
    val outerAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (state == CoreVisualState.THINKING) 3600 else 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "outerAngle"
    )
    val innerAngle by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (state == CoreVisualState.EXECUTING) 2800 else 8000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "innerAngle"
    )
    val breathe by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )

    val effectiveAmplitude = when (state) {
        CoreVisualState.LISTENING, CoreVisualState.SPEAKING -> amplitude.coerceIn(0.18f, 1f)
        CoreVisualState.THINKING, CoreVisualState.EXECUTING -> 0.45f
        CoreVisualState.IDLE -> 0.12f
        else -> 0.05f
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(224.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = true, color = coreColor),
                    role = Role.Button,
                    onClick = onCoreTap
                )
                .semantics {
                    contentDescription = "Replay AI Core in ${state.label} state. Tap to activate or interrupt."
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension / 2f

                // Outer radial halo
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            coreColor.copy(alpha = 0.24f * breathe),
                            coreColor.copy(alpha = 0.06f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxR
                    ),
                    radius = maxR,
                    center = center
                )

                // Telemetry degree tick marks
                val tickRadiusOuter = maxR * 0.94f
                val tickRadiusInner = maxR * 0.89f
                for (deg in 0 until 360 step 10) {
                    val rad = Math.toRadians((deg + outerAngle * 0.25f).toDouble())
                    val isMajor = deg % 30 == 0
                    val rIn = if (isMajor) maxR * 0.85f else tickRadiusInner
                    drawLine(
                        color = coreColor.copy(alpha = if (isMajor) 0.7f else 0.25f),
                        start = Offset(
                            center.x + (rIn * cos(rad)).toFloat(),
                            center.y + (rIn * sin(rad)).toFloat()
                        ),
                        end = Offset(
                            center.x + (tickRadiusOuter * cos(rad)).toFloat(),
                            center.y + (tickRadiusOuter * sin(rad)).toFloat()
                        ),
                        strokeWidth = if (isMajor) 2.5f else 1.2f
                    )
                }

                // Segmented Outer Rotating Arcs
                val r1 = maxR * 0.78f
                val arcSize1 = Size(r1 * 2f, r1 * 2f)
                val topLeft1 = Offset(center.x - r1, center.y - r1)
                for (i in 0..2) {
                    drawArc(
                        color = coreColor.copy(alpha = 0.85f),
                        startAngle = outerAngle + i * 120f,
                        sweepAngle = 76f,
                        useCenter = false,
                        topLeft = topLeft1,
                        size = arcSize1,
                        style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                    )
                }

                // Counter-rotating Inner Arcs
                val r2 = maxR * 0.63f
                val arcSize2 = Size(r2 * 2f, r2 * 2f)
                val topLeft2 = Offset(center.x - r2, center.y - r2)
                for (i in 0..3) {
                    drawArc(
                        color = coreColor.copy(alpha = 0.65f),
                        startAngle = innerAngle + i * 90f,
                        sweepAngle = 52f,
                        useCenter = false,
                        topLeft = topLeft2,
                        size = arcSize2,
                        style = Stroke(width = 3.2f, cap = StrokeCap.Round)
                    )
                }

                // Audio-reactive orbital waveform ring
                val waveCount = 36
                val baseWaveR = maxR * 0.46f
                for (i in 0 until waveCount) {
                    val theta = (2.0 * PI * i) / waveCount
                    val waveMod = sin(theta * 4 + wavePhase) * effectiveAmplitude * (maxR * 0.11f)
                    val pStart = Offset(
                        center.x + ((baseWaveR - 3f) * cos(theta)).toFloat(),
                        center.y + ((baseWaveR - 3f) * sin(theta)).toFloat()
                    )
                    val pEnd = Offset(
                        center.x + ((baseWaveR + 4f + kotlin.math.abs(waveMod)) * cos(theta)).toFloat(),
                        center.y + ((baseWaveR + 4f + kotlin.math.abs(waveMod)) * sin(theta)).toFloat()
                    )
                    drawLine(
                        color = coreColor.copy(alpha = 0.85f),
                        start = pStart,
                        end = pEnd,
                        strokeWidth = 3f,
                        cap = StrokeCap.Round
                    )
                }

                // Luminous Core Nucleus
                val nucleusR = maxR * 0.27f * breathe * (1f + effectiveAmplitude * 0.12f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.95f),
                            coreColor.copy(alpha = 0.9f),
                            coreColor.copy(alpha = 0.2f)
                        ),
                        center = center,
                        radius = nucleusR * 1.4f
                    ),
                    radius = nucleusR,
                    center = center
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "REPLAY",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )
                Text(
                    text = state.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = coreColor
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Linear Soundwave Spectrum Bar
        SoundWaveSpectrumBar(
            color = coreColor,
            amplitude = effectiveAmplitude,
            phase = wavePhase,
            modifier = Modifier
                .fillMaxWidth(0.7f)
                .height(22.dp)
        )
    }
}

@Composable
private fun SoundWaveSpectrumBar(
    color: Color,
    amplitude: Float,
    phase: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val barCount = 28
        val spacing = size.width / barCount
        val centerY = size.height / 2f
        for (i in 0 until barCount) {
            val norm = (i.toFloat() / (barCount - 1)) * 2f - 1f
            val envelope = 1f - (norm * norm)
            val oscillation = (0.5f + 0.5f * sin(phase + i * 0.55f))
            val halfHeight = (2.5f + (size.height * 0.45f) * amplitude * envelope * oscillation)
            val x = spacing * i + spacing / 2f
            drawLine(
                color = color.copy(alpha = 0.35f + 0.55f * envelope),
                start = Offset(x, centerY - halfHeight),
                end = Offset(x, centerY + halfHeight),
                strokeWidth = 3.2f,
                cap = StrokeCap.Round
            )
        }
    }
}
