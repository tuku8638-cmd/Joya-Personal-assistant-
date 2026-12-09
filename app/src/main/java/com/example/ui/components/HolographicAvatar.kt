package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.model.AvatarState
import com.example.model.JoyaMode
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Fixed-anchor neon-purple holographic human character rendered natively in Jetpack Compose Canvas.
 * Supports natural blinking, rhythmic breathing, subtle eye tracking, and distinct Idle, Listening,
 * Thinking, and Speaking animations.
 */
@Composable
fun HolographicAvatarStage(
    avatarState: AvatarState,
    mode: JoyaMode,
    modifier: Modifier = Modifier,
    speakingIntensity: Float = 0f,
    isFreemodelHighlight: Boolean = false
) {
    val infinite = rememberInfiniteTransition(label = "joya_holo")
    val smoothIntensity by animateFloatAsState(
        targetValue = if (avatarState == AvatarState.SPEAKING) speakingIntensity.coerceIn(0f, 1f) else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "speaking_intensity"
    )

    val breathPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "breath"
    )

    val orbitAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (avatarState == AvatarState.THINKING) 2200 else 8000,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbit"
    )

    val pulseScale by infinite.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (avatarState) {
                    AvatarState.LISTENING -> 900
                    AvatarState.SPEAKING -> 450
                    AvatarState.THINKING -> 700
                    AvatarState.IDLE -> 2400
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val voiceWave by infinite.animateFloat(
        initialValue = 0.15f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "speak_wave"
    )

    val eyeDrift by infinite.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eye_drift"
    )

    // Natural periodic blink controller
    var blinkFactor by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(3400L)
            blinkFactor = 0.12f
            delay(130L)
            blinkFactor = 1f
            delay(2100L)
            blinkFactor = 0.12f
            delay(110L)
            blinkFactor = 1f
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val cyanColor = MaterialTheme.colorScheme.secondary
    val roseColor = MaterialTheme.colorScheme.tertiary
    val accentColor = when (avatarState) {
        AvatarState.IDLE -> if (mode == JoyaMode.EMOTIONAL_SUPPORT) roseColor else primaryColor
        AvatarState.LISTENING -> cyanColor
        AvatarState.THINKING -> Color(0xFFB388FF)
        AvatarState.SPEAKING -> roseColor
    }

    val stateLabel = when (avatarState) {
        AvatarState.IDLE -> "IDLE • ${mode.badgeLabel}"
        AvatarState.LISTENING -> "LISTENING"
        AvatarState.THINKING -> "THINKING"
        AvatarState.SPEAKING -> if (isFreemodelHighlight) "SPEAKING • FREEMODEL" else "SPEAKING"
    }

    Box(
        modifier = modifier
            .testTag("holo_avatar_stage")
            .semantics { contentDescription = "JOYA holographic avatar in $stateLabel state" }
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF170F2E),
                        Color(0xFF0E081E),
                        Color(0xFF1B0E3B)
                    )
                )
            )
            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val breathOffset = sin(breathPhase) * (h * 0.015f)
            val headCy = h * 0.41f + breathOffset
            val headR = minOf(w, h) * 0.165f

            // Ambient holographic projection cone from emitter base (scales with speaking intensity)
            val auraScale = if (avatarState == AvatarState.SPEAKING) {
                0.56f + 0.14f * smoothIntensity + (if (isFreemodelHighlight) 0.05f else 0f)
            } else {
                0.56f
            }
            val auraAlpha = if (avatarState == AvatarState.SPEAKING) {
                (0.32f + 0.34f * smoothIntensity) * pulseScale.coerceAtMost(1.12f)
            } else {
                0.34f * pulseScale.coerceAtMost(1.1f)
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = auraAlpha.coerceIn(0.1f, 0.78f)),
                        (if (isFreemodelHighlight && avatarState == AvatarState.SPEAKING) cyanColor else primaryColor)
                            .copy(alpha = 0.14f + 0.16f * smoothIntensity),
                        Color.Transparent
                    ),
                    center = Offset(cx, headCy + headR * 0.4f),
                    radius = minOf(w, h) * auraScale
                ),
                center = Offset(cx, headCy + headR * 0.4f),
                radius = minOf(w, h) * auraScale
            )

            // Emitter pedestal rings at bottom
            val baseY = h * 0.89f
            drawOval(
                color = accentColor.copy(alpha = (0.45f + 0.35f * smoothIntensity).coerceAtMost(0.9f)),
                topLeft = Offset(cx - w * 0.24f, baseY - 10f),
                size = Size(w * 0.48f, 20f),
                style = Stroke(width = 2.5f + 1.5f * smoothIntensity)
            )
            drawOval(
                color = cyanColor.copy(alpha = (0.28f + 0.38f * smoothIntensity).coerceAtMost(0.85f)),
                topLeft = Offset(cx - w * 0.16f, baseY - 6f),
                size = Size(w * 0.32f, 12f),
                style = Stroke(width = 1.8f + 1.2f * smoothIntensity)
            )

            // Listening / Speaking / Thinking outer aura ring
            val ringRadius = headR * when (avatarState) {
                AvatarState.LISTENING -> 1.85f + 0.25f * pulseScale
                AvatarState.SPEAKING -> 1.82f + 0.28f * smoothIntensity * pulseScale
                else -> 1.90f
            }
            rotate(degrees = orbitAngle, pivot = Offset(cx, headCy)) {
                drawCircle(
                    color = accentColor.copy(
                        alpha = when (avatarState) {
                            AvatarState.THINKING -> 0.78f
                            AvatarState.SPEAKING -> (0.40f + 0.45f * smoothIntensity).coerceAtMost(0.92f)
                            else -> 0.36f
                        }
                    ),
                    radius = ringRadius,
                    center = Offset(cx, headCy),
                    style = Stroke(
                        width = when (avatarState) {
                            AvatarState.THINKING -> 4f
                            AvatarState.SPEAKING -> 2.4f + 2.2f * smoothIntensity
                            else -> 2.2f
                        },
                        pathEffect = PathEffect.dashPathEffect(
                            if (avatarState == AvatarState.THINKING) floatArrayOf(22f, 14f) else floatArrayOf(12f, 18f)
                        )
                    )
                )
            }
            if (isFreemodelHighlight && avatarState == AvatarState.SPEAKING) {
                rotate(degrees = -orbitAngle * 1.4f, pivot = Offset(cx, headCy)) {
                    drawCircle(
                        color = cyanColor.copy(alpha = (0.35f + 0.45f * smoothIntensity).coerceAtMost(0.88f)),
                        radius = ringRadius * 1.12f,
                        center = Offset(cx, headCy),
                        style = Stroke(
                            width = 2.0f + 1.4f * smoothIntensity,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 16f))
                        )
                    )
                }
            }

            // Shoulders & holographic torso silhouette
            val shoulderTopY = headCy + headR * 1.15f + breathOffset * 0.4f
            val torsoPath = Path().apply {
                moveTo(cx - headR * 1.45f, h * 0.87f)
                quadraticTo(
                    cx - headR * 1.32f,
                    shoulderTopY,
                    cx - headR * 0.36f,
                    shoulderTopY - headR * 0.08f
                )
                lineTo(cx + headR * 0.36f, shoulderTopY - headR * 0.08f)
                quadraticTo(
                    cx + headR * 1.32f,
                    shoulderTopY,
                    cx + headR * 1.45f,
                    h * 0.87f
                )
                close()
            }
            drawPath(
                path = torsoPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.48f),
                        accentColor.copy(alpha = 0.18f),
                        Color.Transparent
                    ),
                    startY = shoulderTopY,
                    endY = h * 0.88f
                )
            )
            drawPath(
                path = torsoPath,
                color = accentColor.copy(alpha = 0.82f),
                style = Stroke(width = 2.6f)
            )

            // Neck glow
            drawLine(
                color = accentColor.copy(alpha = 0.75f),
                start = Offset(cx - headR * 0.22f, headCy + headR * 0.88f),
                end = Offset(cx - headR * 0.26f, shoulderTopY),
                strokeWidth = 2.4f
            )
            drawLine(
                color = accentColor.copy(alpha = 0.75f),
                start = Offset(cx + headR * 0.22f, headCy + headR * 0.88f),
                end = Offset(cx + headR * 0.26f, shoulderTopY),
                strokeWidth = 2.4f
            )

            // Holographic hair / crown frame
            val hairPath = Path().apply {
                moveTo(cx - headR * 1.16f, headCy + headR * 0.72f)
                quadraticTo(cx - headR * 1.35f, headCy - headR * 0.45f, cx, headCy - headR * 1.24f)
                quadraticTo(cx + headR * 1.35f, headCy - headR * 0.45f, cx + headR * 1.16f, headCy + headR * 0.72f)
            }
            drawPath(
                path = hairPath,
                color = primaryColor.copy(alpha = 0.85f),
                style = Stroke(width = 3.2f, cap = StrokeCap.Round)
            )

            // Head fill + luminous contour
            drawOval(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF3E1C78).copy(alpha = 0.75f),
                        Color(0xFF1F0E45).copy(alpha = 0.88f)
                    ),
                    startY = headCy - headR,
                    endY = headCy + headR
                ),
                topLeft = Offset(cx - headR * 0.86f, headCy - headR * 0.98f),
                size = Size(headR * 1.72f, headR * 1.96f)
            )
            drawOval(
                color = accentColor,
                topLeft = Offset(cx - headR * 0.86f, headCy - headR * 0.98f),
                size = Size(headR * 1.72f, headR * 1.96f),
                style = Stroke(width = 2.8f)
            )

            // Forehead holographic bindu / core node
            drawCircle(
                color = cyanColor,
                radius = headR * 0.08f,
                center = Offset(cx, headCy - headR * 0.48f)
            )

            // Eyes with natural blink + subtle horizontal gaze drift
            val eyeY = headCy - headR * 0.06f
            val eyeOffsetX = headR * 0.34f
            val gazeDx = if (avatarState == AvatarState.LISTENING) 0f else eyeDrift * (headR * 0.055f)
            val gazeDy = if (avatarState == AvatarState.THINKING) -headR * 0.05f else 0f
            val eyeW = headR * 0.25f
            val eyeH = (headR * 0.16f) * blinkFactor

            listOf(-eyeOffsetX, eyeOffsetX).forEach { dx ->
                drawOval(
                    color = cyanColor.copy(alpha = 0.92f),
                    topLeft = Offset(cx + dx - eyeW / 2f, eyeY - eyeH / 2f),
                    size = Size(eyeW, eyeH.coerceAtLeast(2.2f))
                )
                if (blinkFactor > 0.5f) {
                    drawCircle(
                        color = Color.White,
                        radius = headR * 0.055f,
                        center = Offset(cx + dx + gazeDx, eyeY + gazeDy)
                    )
                }
            }

            // Mouth / speaking voice modulation scaled by real-time intensity
            val mouthY = headCy + headR * 0.44f
            when (avatarState) {
                AvatarState.SPEAKING -> {
                    val dynamicGain = 0.35f + 0.65f * smoothIntensity
                    val openH = headR * (0.05f + 0.21f * voiceWave * dynamicGain)
                    val openW = headR * (0.40f + 0.10f * smoothIntensity)
                    drawRoundRect(
                        color = if (isFreemodelHighlight) lerp(roseColor, cyanColor, 0.28f * smoothIntensity) else roseColor,
                        topLeft = Offset(cx - openW / 2f, mouthY - openH / 2f),
                        size = Size(openW, openH),
                        cornerRadius = CornerRadius(openH, openH)
                    )
                }
                AvatarState.LISTENING -> {
                    drawCircle(
                        color = cyanColor,
                        radius = headR * 0.07f,
                        center = Offset(cx, mouthY)
                    )
                }
                else -> {
                    val smilePath = Path().apply {
                        moveTo(cx - headR * 0.22f, mouthY - headR * 0.03f)
                        quadraticTo(cx, mouthY + headR * 0.12f, cx + headR * 0.22f, mouthY - headR * 0.03f)
                    }
                    drawPath(
                        path = smilePath,
                        color = accentColor.copy(alpha = 0.9f),
                        style = Stroke(width = 2.6f, cap = StrokeCap.Round)
                    )
                }
            }

            // Side equalizer bars during Speaking / Listening (height & glow scale with intensity)
            if (avatarState == AvatarState.SPEAKING || avatarState == AvatarState.LISTENING) {
                val bars = 4
                val intensityGain = if (avatarState == AvatarState.SPEAKING) {
                    (0.38f + 0.88f * smoothIntensity) * voiceWave
                } else {
                    0.7f
                }
                val barColor = if (isFreemodelHighlight && avatarState == AvatarState.SPEAKING) {
                    lerp(accentColor, cyanColor, 0.45f)
                } else {
                    accentColor
                }
                val barAlpha = if (avatarState == AvatarState.SPEAKING) {
                    (0.55f + 0.42f * smoothIntensity).coerceAtMost(0.98f)
                } else {
                    0.75f
                }
                val barStroke = if (avatarState == AvatarState.SPEAKING) 3.8f + 2.4f * smoothIntensity else 4f
                for (i in 0 until bars) {
                    val phaseMod = 0.45f + 0.55f * ((sin(breathPhase * 3f + i * 1.1f) + 1f) / 2f)
                    val barH = headR * 0.50f * phaseMod * intensityGain
                    val xLeft = cx - headR * 1.45f - i * 12f
                    val xRight = cx + headR * 1.45f + i * 12f
                    drawLine(
                        color = barColor.copy(alpha = barAlpha),
                        start = Offset(xLeft, headCy - barH),
                        end = Offset(xLeft, headCy + barH),
                        strokeWidth = barStroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = barColor.copy(alpha = barAlpha),
                        start = Offset(xRight, headCy - barH),
                        end = Offset(xRight, headCy + barH),
                        strokeWidth = barStroke,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Subtle holographic scanlines overlay
            val step = 10f
            var y = 6f
            while (y < h) {
                drawLine(
                    color = Color.White.copy(alpha = 0.025f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1f
                )
                y += step
            }

            // Thinking orbital dots
            if (avatarState == AvatarState.THINKING) {
                for (k in 0..2) {
                    val rad = Math.toRadians((orbitAngle + k * 120f).toDouble())
                    val dx = cx + (ringRadius * cos(rad)).toFloat()
                    val dy = headCy + (ringRadius * sin(rad)).toFloat()
                    drawCircle(color = cyanColor, radius = 5.5f, center = Offset(dx, dy))
                }
            }
        }

        // Compact state & mode pill anchored inside the fixed avatar frame
        Text(
            text = stateLabel,
            style = MaterialTheme.typography.labelSmall,
            color = accentColor,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xAA0A0714))
                .border(0.75.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
