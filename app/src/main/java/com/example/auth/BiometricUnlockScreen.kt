package com.example.auth

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.theme.LocalBillPulseColors
import com.example.ui.components.GlassCard
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

enum class BiometricScanStage {
    IDLE,
    SCANNING,
    SUCCESS,
    ERROR
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

/**
 * Interactive animated fingerprint unlock medallion built with Compose Canvas:
 * - IDLE: staggered radar ripple pulses + rotating dashed scanner ring + softly breathing fingerprint ridges
 * - SCANNING: high-luminance laser scan sweep illuminating ridges progressively + orbiting arc
 * - SUCCESS: celebratory emerald burst ring + smooth animated stroke checkmark draw
 * - ERROR: crimson flash + damped horizontal spring shake
 */
@Composable
fun AnimatedFingerprintSensor(
    stage: BiometricScanStage,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 172.dp,
    shakeTrigger: Int = 0
) {
    val customColors = LocalBillPulseColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val successColor = customColors.success
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

    val accentColor by animateColorAsState(
        targetValue = when (stage) {
            BiometricScanStage.IDLE -> primaryColor
            BiometricScanStage.SCANNING -> tertiaryColor
            BiometricScanStage.SUCCESS -> successColor
            BiometricScanStage.ERROR -> errorColor
        },
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "fp_accent_color"
    )

    val sensorScale by animateFloatAsState(
        targetValue = when (stage) {
            BiometricScanStage.IDLE -> 1f
            BiometricScanStage.SCANNING -> 1.05f
            BiometricScanStage.SUCCESS -> 1.08f
            BiometricScanStage.ERROR -> 0.96f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "fp_scale"
    )

    // Horizontal shake offset on authentication error
    val shakeOffsetPx = remember { Animatable(0f) }
    LaunchedEffect(shakeTrigger) {
        if (shakeTrigger > 0) {
            val sequence = listOf(-26f, 22f, -16f, 12f, -6f, 0f)
            for (target in sequence) {
                shakeOffsetPx.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 48, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    // Celebratory checkmark draw & burst ring on SUCCESS
    val successDrawProgress = remember { Animatable(0f) }
    val successBurstProgress = remember { Animatable(0f) }
    LaunchedEffect(stage) {
        if (stage == BiometricScanStage.SUCCESS) {
            successDrawProgress.snapTo(0f)
            successBurstProgress.snapTo(0f)
            successBurstProgress.animateTo(1f, animationSpec = tween(320, easing = FastOutSlowInEasing))
        } else {
            successDrawProgress.snapTo(0f)
            successBurstProgress.snapTo(0f)
        }
    }
    LaunchedEffect(stage) {
        if (stage == BiometricScanStage.SUCCESS) {
            delay(40L)
            successDrawProgress.animateTo(1f, animationSpec = tween(250, easing = FastOutSlowInEasing))
        }
    }

    // Continuous ambient & scan animations
    val infiniteTransition = rememberInfiniteTransition(label = "fp_infinite")
    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "fp_pulse_phase"
    )
    val rotationDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (stage == BiometricScanStage.SCANNING) 1800 else 9000,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "fp_ring_rotation"
    )
    val scanLineFraction by infiniteTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "fp_scan_beam"
    )
    val idleBreathingAlpha by infiniteTransition.animateFloat(
        initialValue = 0.62f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "fp_breathing"
    )

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .offset { IntOffset(shakeOffsetPx.value.roundToInt(), 0) }
            .scale(sensorScale)
            .clip(CircleShape)
            .semantics {
                contentDescription = when (stage) {
                    BiometricScanStage.IDLE -> "Tap fingerprint sensor to unlock BillPulse"
                    BiometricScanStage.SCANNING -> "Scanning fingerprint"
                    BiometricScanStage.SUCCESS -> "Fingerprint verified"
                    BiometricScanStage.ERROR -> "Fingerprint verification failed, tap to retry"
                }
            }
            .clickable(
                enabled = stage != BiometricScanStage.SUCCESS,
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = accentColor),
                role = Role.Button,
                onClick = onTap
            )
            .testTag("animated_fingerprint_sensor")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val minDim = this.size.minDimension
            val padRadius = minDim * 0.31f

            // 1. Staggered radar ripples in IDLE / SCANNING
            if (stage == BiometricScanStage.IDLE || stage == BiometricScanStage.SCANNING) {
                val rippleCount = 3
                for (i in 0 until rippleCount) {
                    val phase = (pulsePhase + i / rippleCount.toFloat()) % 1f
                    val radius = padRadius + (minDim * 0.49f - padRadius) * phase
                    val alpha = (1f - phase) * if (stage == BiometricScanStage.SCANNING) 0.42f else 0.24f
                    drawCircle(
                        color = accentColor.copy(alpha = alpha.coerceIn(0f, 1f)),
                        radius = radius,
                        center = center,
                        style = Stroke(width = if (stage == BiometricScanStage.SCANNING) 2.5.dp.toPx() else 1.8.dp.toPx())
                    )
                }
            }

            // 2. Celebratory expanding burst ring on SUCCESS
            if (stage == BiometricScanStage.SUCCESS && successBurstProgress.value > 0f) {
                val burstR = padRadius + (minDim * 0.49f - padRadius) * successBurstProgress.value
                val burstAlpha = (1f - successBurstProgress.value) * 0.7f
                drawCircle(
                    color = successColor.copy(alpha = burstAlpha.coerceIn(0f, 1f)),
                    radius = burstR,
                    center = center,
                    style = Stroke(width = 4.dp.toPx())
                )
            }

            // 3. Soft radial ambient glow behind sensor core
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (stage == BiometricScanStage.SCANNING) 0.34f else 0.20f),
                        accentColor.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = minDim * 0.48f
                ),
                radius = minDim * 0.48f,
                center = center
            )

            // 4. Outer sensor bezel (rotating dashed ring or solid success ring)
            val bezelRadius = padRadius + 10.dp.toPx()
            if (stage == BiometricScanStage.SUCCESS) {
                drawCircle(
                    color = successColor,
                    radius = bezelRadius,
                    center = center,
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                )
            } else {
                rotate(degrees = rotationDeg, pivot = center) {
                    drawCircle(
                        color = accentColor.copy(alpha = if (stage == BiometricScanStage.SCANNING) 0.45f else 0.28f),
                        radius = bezelRadius,
                        center = center,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                        )
                    )
                    if (stage == BiometricScanStage.SCANNING) {
                        val arcTopLeft = Offset(center.x - bezelRadius, center.y - bezelRadius)
                        val arcSize = Size(bezelRadius * 2f, bezelRadius * 2f)
                        drawArc(
                            color = accentColor,
                            startAngle = -90f,
                            sweepAngle = 115f,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = primaryColor.copy(alpha = 0.8f),
                            startAngle = 90f,
                            sweepAngle = 65f,
                            useCenter = false,
                            topLeft = arcTopLeft,
                            size = arcSize,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
            }

            // 5. Inner circular glass medallion
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        surfaceColor.copy(alpha = 0.96f),
                        accentColor.copy(alpha = if (stage == BiometricScanStage.SUCCESS) 0.18f else 0.10f)
                    ),
                    startY = center.y - padRadius,
                    endY = center.y + padRadius
                ),
                radius = padRadius,
                center = center
            )
            drawCircle(
                color = accentColor.copy(alpha = 0.35f),
                radius = padRadius,
                center = center,
                style = Stroke(width = 1.4.dp.toPx())
            )

            // 6. Fingerprint ridges (or morph into animated checkmark on SUCCESS)
            val ridgeRadius = padRadius * 0.72f
            if (stage != BiometricScanStage.SUCCESS) {
                val baseRidgeColor = when (stage) {
                    BiometricScanStage.IDLE -> accentColor.copy(alpha = 0.72f * idleBreathingAlpha)
                    BiometricScanStage.SCANNING -> onSurfaceVariant.copy(alpha = 0.32f)
                    BiometricScanStage.ERROR -> errorColor.copy(alpha = 0.90f)
                    BiometricScanStage.SUCCESS -> successColor
                }

                // Draw base ridges
                drawFingerprintRidges(
                    center = center,
                    maxRadius = ridgeRadius,
                    color = baseRidgeColor,
                    strokeWidth = 2.6.dp.toPx()
                )

                // During SCANNING: illuminate ridges above/around the sweeping laser beam
                if (stage == BiometricScanStage.SCANNING) {
                    val scanTop = center.y - ridgeRadius
                    val scanBottom = center.y + ridgeRadius
                    val beamY = scanTop + (scanBottom - scanTop) * scanLineFraction

                    // Illuminated scanned ridges inside glowing clip band
                    clipRect(
                        left = center.x - ridgeRadius - 6.dp.toPx(),
                        top = (beamY - ridgeRadius * 0.55f).coerceAtLeast(scanTop - 4.dp.toPx()),
                        right = center.x + ridgeRadius + 6.dp.toPx(),
                        bottom = (beamY + ridgeRadius * 0.55f).coerceAtMost(scanBottom + 4.dp.toPx())
                    ) {
                        drawFingerprintRidges(
                            center = center,
                            maxRadius = ridgeRadius,
                            color = accentColor,
                            strokeWidth = 3.0.dp.toPx()
                        )
                    }

                    // Soft vertical laser glow halo + crisp core scan beam
                    val beamHalfWidth = padRadius * 0.78f
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                accentColor.copy(alpha = 0.32f),
                                Color.Transparent
                            ),
                            startY = beamY - 14.dp.toPx(),
                            endY = beamY + 14.dp.toPx()
                        ),
                        topLeft = Offset(center.x - beamHalfWidth, beamY - 14.dp.toPx()),
                        size = Size(beamHalfWidth * 2f, 28.dp.toPx())
                    )
                    drawLine(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                accentColor,
                                Color.White.copy(alpha = 0.9f),
                                accentColor,
                                Color.Transparent
                            ),
                            startX = center.x - beamHalfWidth,
                            endX = center.x + beamHalfWidth
                        ),
                        start = Offset(center.x - beamHalfWidth, beamY),
                        end = Offset(center.x + beamHalfWidth, beamY),
                        strokeWidth = 2.6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            } else {
                // Draw subtle faded ridges behind animated success checkmark
                val fadeOutRidges = (1f - successDrawProgress.value).coerceIn(0f, 1f) * 0.30f
                if (fadeOutRidges > 0.01f) {
                    drawFingerprintRidges(
                        center = center,
                        maxRadius = ridgeRadius,
                        color = successColor.copy(alpha = fadeOutRidges),
                        strokeWidth = 2.4.dp.toPx()
                    )
                }
                // Animated two-segment checkmark draw
                drawAnimatedCheckmark(
                    center = center,
                    radius = ridgeRadius * 0.72f,
                    progress = successDrawProgress.value,
                    color = successColor,
                    strokeWidth = 4.6.dp.toPx()
                )
            }
        }
    }
}

/**
 * Draws stylized concentric biometric fingerprint ridge arcs with organic breaks and core whorl.
 */
private fun DrawScope.drawFingerprintRidges(
    center: Offset,
    maxRadius: Float,
    color: Color,
    strokeWidth: Float
) {
    val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)

    // 5 concentric elliptical ridge bands with authentic gaps
    data class RidgeArc(
        val rxScale: Float,
        val ryScale: Float,
        val startAngle: Float,
        val sweepAngle: Float
    )

    val arcs = listOf(
        // Outer ridge
        RidgeArc(1.00f, 1.06f, -155f, 130f),
        RidgeArc(1.00f, 1.06f, 20f, 75f),
        // Ring 2
        RidgeArc(0.80f, 0.88f, -172f, 195f),
        RidgeArc(0.80f, 0.88f, 48f, 102f),
        // Ring 3
        RidgeArc(0.60f, 0.69f, -185f, 225f),
        RidgeArc(0.60f, 0.69f, 68f, 82f),
        // Ring 4
        RidgeArc(0.41f, 0.50f, -195f, 250f),
        RidgeArc(0.41f, 0.50f, 82f, 62f),
        // Inner core whorl
        RidgeArc(0.22f, 0.30f, -190f, 290f)
    )

    for (arc in arcs) {
        val rx = maxRadius * arc.rxScale
        val ry = maxRadius * arc.ryScale
        drawArc(
            color = color,
            startAngle = arc.startAngle,
            sweepAngle = arc.sweepAngle,
            useCenter = false,
            topLeft = Offset(center.x - rx, center.y - ry),
            size = Size(rx * 2f, ry * 2f),
            style = stroke
        )
    }

    // Core vertical stem at center of fingerprint
    drawLine(
        color = color,
        start = Offset(center.x, center.y - maxRadius * 0.08f),
        end = Offset(center.x, center.y + maxRadius * 0.24f),
        strokeWidth = strokeWidth,
        cap = StrokeCap.Round
    )
}

/**
 * Progressively draws a crisp rounded checkmark from 0f..1f.
 */
private fun DrawScope.drawAnimatedCheckmark(
    center: Offset,
    radius: Float,
    progress: Float,
    color: Color,
    strokeWidth: Float
) {
    if (progress <= 0f) return
    val p1 = Offset(center.x - radius * 0.72f, center.y + radius * 0.04f)
    val p2 = Offset(center.x - radius * 0.16f, center.y + radius * 0.58f)
    val p3 = Offset(center.x + radius * 0.78f, center.y - radius * 0.48f)

    val path = Path().apply {
        moveTo(p1.x, p1.y)
        val firstSeg = (progress / 0.42f).coerceIn(0f, 1f)
        lineTo(
            p1.x + (p2.x - p1.x) * firstSeg,
            p1.y + (p2.y - p1.y) * firstSeg
        )
        if (progress > 0.42f) {
            val secondSeg = ((progress - 0.42f) / 0.58f).coerceIn(0f, 1f)
            lineTo(
                p2.x + (p3.x - p2.x) * secondSeg,
                p2.y + (p3.y - p2.y) * secondSeg
            )
        }
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

/**
 * Full-screen animated Biometric Unlock gate shown on app launch when Biometric App Lock is active
 * (or launched in preview mode from Settings).
 */
@Composable
fun BiometricUnlockScreen(
    userEmail: String,
    onUnlocked: () -> Unit,
    onSignOut: () -> Unit,
    isPreviewMode: Boolean = false
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val customColors = LocalBillPulseColors.current
    var scanStage by remember { mutableStateOf(BiometricScanStage.IDLE) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var shakeTrigger by remember { mutableIntStateOf(0) }
    var autoLaunched by remember { mutableStateOf(false) }

    fun handleSuccess() {
        errorText = null
        scanStage = BiometricScanStage.SUCCESS
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun handleFailure(message: String) {
        errorText = message
        scanStage = BiometricScanStage.ERROR
        shakeTrigger += 1
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun triggerBiometric() {
        if (scanStage == BiometricScanStage.SUCCESS) return
        errorText = null
        scanStage = BiometricScanStage.SCANNING
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

        val activity = context.findFragmentActivity()
        if (activity != null && BiometricHelper.isBiometricAvailable(context)) {
            BiometricHelper.showBiometricPrompt(
                activity = activity,
                title = context.getString(R.string.biometric_unlock_title),
                subtitle = context.getString(R.string.biometric_unlock_subtitle),
                onSuccess = { handleSuccess() },
                onError = { msg -> handleFailure(msg) }
            )
        } else if (isPreviewMode) {
            // In preview mode on emulators without enrolled biometrics, demonstrate the full scan -> unlock animation
            // handled cleanly by the LaunchedEffect below
        } else {
            handleSuccess()
        }
    }

    // Complete celebratory checkmark animation before dismissing the lock screen
    LaunchedEffect(scanStage) {
        when (scanStage) {
            BiometricScanStage.SUCCESS -> {
                delay(340L)
                onUnlocked()
            }
            BiometricScanStage.ERROR -> {
                delay(1600L)
                if (scanStage == BiometricScanStage.ERROR) {
                    scanStage = BiometricScanStage.IDLE
                }
            }
            BiometricScanStage.SCANNING -> {
                if (isPreviewMode && !BiometricHelper.isBiometricAvailable(context)) {
                    delay(1450L)
                    if (scanStage == BiometricScanStage.SCANNING) {
                        handleSuccess()
                    }
                }
            }
            BiometricScanStage.IDLE -> Unit
        }
    }

    // Smoothly auto-launch BiometricPrompt once on initial screen appearance
    LaunchedEffect(Unit) {
        if (!autoLaunched && !isPreviewMode) {
            autoLaunched = true
            delay(280L)
            if (BiometricHelper.isBiometricAvailable(context) && scanStage == BiometricScanStage.IDLE) {
                triggerBiometric()
            }
        }
    }

    val primaryGlow = MaterialTheme.colorScheme.primary
    val tertiaryGlow = MaterialTheme.colorScheme.tertiary
    val successGlow = customColors.success

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind {
                val topAura = if (scanStage == BiometricScanStage.SUCCESS) successGlow else primaryGlow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(topAura.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.24f),
                        radius = size.minDimension * 0.85f
                    ),
                    radius = size.minDimension * 0.85f,
                    center = Offset(size.width * 0.5f, size.height * 0.24f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(tertiaryGlow.copy(alpha = 0.10f), Color.Transparent),
                        center = Offset(size.width * 0.82f, size.height * 0.82f),
                        radius = size.minDimension * 0.7f
                    ),
                    radius = size.minDimension * 0.7f,
                    center = Offset(size.width * 0.82f, size.height * 0.82f)
                )
            }
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassCard(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top security status chip
                Surface(
                    color = when (scanStage) {
                        BiometricScanStage.SUCCESS -> customColors.success.copy(alpha = 0.16f)
                        BiometricScanStage.ERROR -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    },
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = when (scanStage) {
                                BiometricScanStage.SUCCESS -> Icons.Filled.LockOpen
                                BiometricScanStage.SCANNING -> Icons.Filled.Fingerprint
                                else -> Icons.Filled.Lock
                            },
                            contentDescription = null,
                            tint = when (scanStage) {
                                BiometricScanStage.SUCCESS -> customColors.success
                                BiometricScanStage.ERROR -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = when (scanStage) {
                                BiometricScanStage.IDLE -> "BIOMETRIC PROTECTED"
                                BiometricScanStage.SCANNING -> "VERIFYING IDENTITY"
                                BiometricScanStage.SUCCESS -> "UNLOCKED"
                                BiometricScanStage.ERROR -> "TRY AGAIN"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = when (scanStage) {
                                BiometricScanStage.SUCCESS -> customColors.success
                                BiometricScanStage.ERROR -> MaterialTheme.colorScheme.onErrorContainer
                                else -> MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                // Hero Animated Fingerprint Medallion
                AnimatedFingerprintSensor(
                    stage = scanStage,
                    onTap = { triggerBiometric() },
                    size = 180.dp,
                    shakeTrigger = shakeTrigger
                )

                Spacer(Modifier.height(18.dp))

                // Animated headline & status copy
                AnimatedContent(
                    targetState = scanStage,
                    transitionSpec = {
                        (fadeIn(tween(220)) + scaleIn(initialScale = 0.96f, animationSpec = tween(220))) togetherWith
                            (fadeOut(tween(180)) + scaleOut(targetScale = 0.96f, animationSpec = tween(180)))
                    },
                    label = "biometric_headline"
                ) { stage ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = when (stage) {
                                BiometricScanStage.IDLE -> "Touch Sensor to Unlock"
                                BiometricScanStage.SCANNING -> "Scanning Fingerprint..."
                                BiometricScanStage.SUCCESS -> "Identity Verified"
                                BiometricScanStage.ERROR -> "Verification Failed"
                            },
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = when (stage) {
                                BiometricScanStage.SUCCESS -> customColors.success
                                BiometricScanStage.ERROR -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = when (stage) {
                                BiometricScanStage.SUCCESS -> "Opening your BillPulse workspace..."
                                BiometricScanStage.SCANNING -> "Place your finger on the sensor"
                                else -> "Signed in as $userEmail"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                AnimatedVisibility(visible = !errorText.isNullOrBlank()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorText.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))

                Button(
                    onClick = { triggerBiometric() },
                    enabled = scanStage != BiometricScanStage.SUCCESS,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("biometric_unlock_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = if (scanStage == BiometricScanStage.SUCCESS) Icons.Filled.Shield else Icons.Filled.Fingerprint,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when (scanStage) {
                            BiometricScanStage.SCANNING -> "Scanning..."
                            BiometricScanStage.SUCCESS -> "Unlocked"
                            BiometricScanStage.ERROR -> "Retry Fingerprint"
                            BiometricScanStage.IDLE -> "Unlock with Biometrics"
                        },
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onSignOut,
                    enabled = scanStage != BiometricScanStage.SUCCESS,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors()
                ) {
                    Text(
                        text = if (isPreviewMode) "Close Preview" else "Sign Out",
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
