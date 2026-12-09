package com.mnlrc.phoneui.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import com.mnlrc.phoneui.data.LocalLowPower
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

data class BatteryState(val level: Float, val charging: Boolean)

/** Live battery level (0..1) and whether a charger is plugged in. */
@Composable
fun rememberBatteryState(): BatteryState {
    val context = LocalContext.current
    val filter = remember { IntentFilter(Intent.ACTION_BATTERY_CHANGED) }
    var state by remember {
        // The battery broadcast is sticky: registering with no receiver returns the latest value.
        mutableStateOf(readBattery(ContextCompat.registerReceiver(context, null, filter, ContextCompat.RECEIVER_NOT_EXPORTED)))
    }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                state = readBattery(intent)
            }
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return state
}

private fun readBattery(intent: Intent?): BatteryState {
    if (intent == null) return BatteryState(1f, false)
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val charging = plugged || status == BatteryManager.BATTERY_STATUS_CHARGING
    return BatteryState(if (level >= 0 && scale > 0) level / scale.toFloat() else 1f, charging)
}

/** Smooth "ease out" with a soft landing, used for the level sweep. */
private val SweepEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * A thin ring around [content] showing the battery level.
 *
 * - The arc starts at 12 o'clock and runs clockwise, so as the battery drains its end retreats
 *   counter-clockwise back towards the top. A faint full circle stays behind it as the "empty" track.
 * - On first show the arc sweeps in from empty; later level changes glide to the new value.
 * - Plugging in sends two ripples outward, then a comet of light orbits the ring while the arc
 *   gently breathes, for as long as the phone charges.
 */
private val StillZero: State<Float> = mutableFloatStateOf(0f)
private val StillOne: State<Float> = mutableFloatStateOf(1f)

/** The battery's animated values, shared by the ring and the line so both move the same way. */
class BatteryAnim(
    val shown: Animatable<Float, *>,
    val chargeVis: State<Float>,
    val orbit: State<Float>,
    val breath: State<Float>,
    val ripple1: Animatable<Float, *>,
    val ripple2: Animatable<Float, *>,
)

@Composable
fun rememberBatteryAnim(battery: BatteryState): BatteryAnim {
    // Level shown on screen, animated.
    val low = LocalLowPower.current
    val shown = remember { Animatable(0f) }
    LaunchedEffect(battery.level, low) {
        if (low) shown.snapTo(battery.level)
        else shown.animateTo(battery.level, tween(durationMillis = 1600, easing = SweepEasing))
    }

    // The charging effects only exist while charging (and not in low power mode), so an idle
    // home screen draws no frames at all.
    val animateCharge = battery.charging && !low

    // Charging effects fade in and out rather than popping.
    val chargeVis = animateFloatAsState(if (animateCharge) 1f else 0f, tween(700), label = "chargeVis")

    var orbit: State<Float> = StillZero
    var breath: State<Float> = StillOne
    if (animateCharge || chargeVis.value > 0f) {
        val infinite = rememberInfiniteTransition(label = "charging")
        orbit = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing)),
            label = "orbit",
        )
        breath = infinite.animateFloat(
            initialValue = 0.65f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
            label = "breath",
        )
    }

    // Two ripples when a charger is connected.
    val ripple1 = remember { Animatable(1f) }
    val ripple2 = remember { Animatable(1f) }
    LaunchedEffect(battery.charging) {
        if (!battery.charging || low) return@LaunchedEffect
        launch {
            ripple1.snapTo(0f)
            ripple1.animateTo(1f, tween(1100, easing = SweepEasing))
        }
        delay(220)
        ripple2.snapTo(0f)
        ripple2.animateTo(1f, tween(1100, easing = SweepEasing))
    }

    return BatteryAnim(shown, chargeVis, orbit, breath, ripple1, ripple2)
}

@Composable
fun BatteryRing(
    battery: BatteryState,
    modifier: Modifier = Modifier,
    /** Amber in night mode. */
    tint: Color = Color.White,
    content: @Composable () -> Unit,
) {
    val a = rememberBatteryAnim(battery)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.drawBehind {
            val stroke = 3.dp.toPx()
            val r = size.minDimension / 2f - stroke * 2f
            val topLeft = Offset(center.x - r, center.y - r)
            val arcSize = Size(r * 2f, r * 2f)

            // Empty-battery track: always faintly visible.
            drawCircle(tint.copy(alpha = 0.12f), radius = r, style = Stroke(1.5.dp.toPx()))

            // Battery level.
            val level = a.shown.value.coerceIn(0f, 1f)
            val chargeVis = a.chargeVis.value
            val arcAlpha = 1f - chargeVis * (1f - a.breath.value) // breathes only while charging
            if (level > 0.002f) {
                drawArc(
                    color = tint.copy(alpha = arcAlpha),
                    startAngle = -90f,
                    sweepAngle = 360f * level,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
                // A soft glowing bead at the end of the arc.
                val head = pointOn(r, -90f + 360f * level)
                drawCircle(tint.copy(alpha = 0.18f * arcAlpha), radius = stroke * 2.4f, center = head)
                drawCircle(tint.copy(alpha = arcAlpha), radius = stroke * 0.95f, center = head)
            }

            if (chargeVis > 0.01f) {
                drawComet(tint, r, topLeft, arcSize, stroke, angle = -90f + 360f * a.orbit.value, alpha = chargeVis)
            }

            drawRipple(tint, r, stroke, a.ripple1.value)
            drawRipple(tint, r, stroke, a.ripple2.value)
        },
    ) {
        content()
    }
}

private fun DrawScope.pointOn(r: Float, angleDeg: Float): Offset {
    val a = Math.toRadians(angleDeg.toDouble())
    return Offset(center.x + r * cos(a).toFloat(), center.y + r * sin(a).toFloat())
}

/** A bright head with a smooth tail that fades out behind it. */
private fun DrawScope.drawComet(tint: Color, r: Float, topLeft: Offset, arcSize: Size, stroke: Float, angle: Float, alpha: Float) {
    val tail = 130f
    // Sweep gradients start at 3 o'clock and run clockwise; draw the tail at angle 0 and rotate it into place.
    val brush = Brush.sweepGradient(
        0f to Color.Transparent,
        (360f - tail) / 360f to Color.Transparent,
        (360f - tail * 0.45f) / 360f to tint.copy(alpha = 0.25f * alpha),
        1f to tint.copy(alpha = 0.95f * alpha),
        center = center,
    )
    rotate(angle, pivot = center) {
        drawArc(
            brush = brush,
            startAngle = -tail,
            sweepAngle = tail,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(stroke, cap = StrokeCap.Butt),
        )
    }
    val head = pointOn(r, angle)
    drawCircle(tint.copy(alpha = 0.22f * alpha), radius = stroke * 3f, center = head)
    drawCircle(tint.copy(alpha = alpha), radius = stroke * 1.1f, center = head)
}

private fun DrawScope.drawRipple(tint: Color, r: Float, stroke: Float, p: Float) {
    if (p >= 1f) return
    drawCircle(
        color = tint.copy(alpha = 0.55f * (1f - p)),
        radius = r * (1f + 0.22f * p),
        style = Stroke(stroke * (1f - p) + 0.75f),
    )
}

/**
 * The battery as a thin line under the clock, with the same motion as the ring: the level sweeps
 * in from the left and retreats towards it as the battery drains, over a faint full-length track;
 * plugging in sends two echoes outward from the line, then a comet of light glides along it while
 * the line gently breathes.
 */
@Composable
fun BatteryLine(battery: BatteryState, modifier: Modifier = Modifier, tint: Color = Color.White) {
    val a = rememberBatteryAnim(battery)
    Canvas(modifier) {
        val stroke = 2.5.dp.toPx()
        val y = size.height / 2f
        val pad = stroke * 2.5f
        val x0 = pad
        val x1 = size.width - pad
        val w = x1 - x0

        drawLine(tint.copy(alpha = 0.12f), Offset(x0, y), Offset(x1, y), 1.5.dp.toPx(), StrokeCap.Round)

        val level = a.shown.value.coerceIn(0f, 1f)
        val chargeVis = a.chargeVis.value
        val lineAlpha = 1f - chargeVis * (1f - a.breath.value)
        if (level > 0.002f) {
            val head = Offset(x0 + w * level, y)
            drawLine(tint.copy(alpha = lineAlpha), Offset(x0, y), head, stroke, StrokeCap.Round)
            drawCircle(tint.copy(alpha = 0.18f * lineAlpha), radius = stroke * 2.4f, center = head)
            drawCircle(tint.copy(alpha = lineAlpha), radius = stroke * 0.95f, center = head)
        }

        if (chargeVis > 0.01f) {
            // A comet gliding left to right, its tail fading behind it.
            val hx = x0 + w * a.orbit.value
            val tail = w * 0.36f
            drawLine(
                Brush.horizontalGradient(
                    0f to Color.Transparent,
                    1f to tint.copy(alpha = 0.95f * chargeVis),
                    startX = hx - tail,
                    endX = hx,
                ),
                Offset(maxOf(x0, hx - tail), y),
                Offset(hx, y),
                stroke,
            )
            drawCircle(tint.copy(alpha = 0.22f * chargeVis), radius = stroke * 3f, center = Offset(hx, y))
            drawCircle(tint.copy(alpha = chargeVis), radius = stroke * 1.1f, center = Offset(hx, y))
        }

        // Plug-in echoes: copies of the line that widen and fade.
        for (p in floatArrayOf(a.ripple1.value, a.ripple2.value)) {
            if (p >= 1f) continue
            val grow = w * 0.12f * p
            val dy = stroke * 3f * p
            val c = tint.copy(alpha = 0.55f * (1f - p))
            val sw = stroke * (1f - p) + 0.75f
            drawLine(c, Offset(x0 - grow, y - dy), Offset(x1 + grow, y - dy), sw, StrokeCap.Round)
            drawLine(c, Offset(x0 - grow, y + dy), Offset(x1 + grow, y + dy), sw, StrokeCap.Round)
        }
    }
}
