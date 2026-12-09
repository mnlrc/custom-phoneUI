package com.mnlrc.phoneui.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mnlrc.phoneui.data.Fx
import com.mnlrc.phoneui.data.UiSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Home's motion effects (Settings → Motion). The constant ones share one slow clock that ticks at
 * 15 fps (6 fps after a few seconds without touch) and only while home is on screen and low power
 * is off; everything is read while drawing, so a tick redraws without recomposing.
 */

/** Seconds since boot (wrapped daily), ticking at a low frame rate while [running]. */
@Composable
fun rememberAmbientTime(running: Boolean, idle: Boolean): FloatState {
    val time = remember { mutableFloatStateOf(now()) }
    LaunchedEffect(running, idle) {
        while (running) {
            time.floatValue = now()
            delay(if (idle) 166L else 66L)
        }
    }
    return time
}

private fun now(): Float = (SystemClock.uptimeMillis() % 86_400_000L) / 1000f

// --- Background: sky, time glow, aurora, constellation, ripples -------------------------------------

class Ripple(val at: Offset) {
    val progress = Animatable(0f)
}

/** Touch ripples: call [add] on every touch down. */
class Ripples(private val scope: CoroutineScope) {
    val list: SnapshotStateList<Ripple> = mutableStateListOf()
    fun add(at: Offset) {
        if (list.size > 6) return
        val r = Ripple(at)
        list.add(r)
        scope.launch {
            r.progress.animateTo(1f, tween(750, easing = FastOutSlowInEasing))
            list.remove(r)
        }
    }
}

@Composable
fun rememberRipples(): Ripples {
    val scope = rememberCoroutineScope()
    return remember { Ripples(scope) }
}

/**
 * Everything drawn behind home, in one Canvas. [minute] is the minute of the day (changes the sky
 * and glow colors); [time] is the ambient clock; [glowCenter] the clock's center, if known;
 * [stars] the unlock times of today (one star each).
 */
@Composable
fun AmbientBackground(
    minute: Int,
    night: Boolean,
    ink: Color,
    time: () -> Float,
    breath: () -> Float,
    glowCenter: () -> Offset?,
    stars: List<Long>,
    ripples: Ripples,
    modifier: Modifier = Modifier,
) {
    val sky = UiSettings.fxOn(Fx.SKY)
    val glow = UiSettings.fxOn(Fx.GLOW) && !night
    val aurora = UiSettings.fxOn(Fx.AURORA) && night
    val constellation = UiSettings.fxOn(Fx.CONSTELLATION)
    val ripplesOn = UiSettings.fxOn(Fx.RIPPLES)
    val skyTop = remember(minute, night) { skyColor(minute, night) }
    val glowColor = remember(minute) { glowColor(minute) }
    // Each star gets a fixed place from its unlock time.
    val starPoints = remember(stars) {
        stars.map { t ->
            val h = (t xor (t ushr 21)) * 0x9E3779B97F4A7C15uL.toLong()
            val x = ((h ushr 11) and 0xFFFF).toFloat() / 0xFFFF
            val y = ((h ushr 31) and 0xFFFF).toFloat() / 0xFFFF
            val seed = ((h ushr 47) and 0xFF).toFloat() / 0xFF * 6.28f
            Triple(0.05f + x * 0.9f, 0.04f + y * 0.92f, seed)
        }
    }

    Canvas(modifier) {
        if (sky) {
            drawRect(Brush.verticalGradient(0f to skyTop.copy(alpha = 0.75f), 0.75f to Color.Transparent))
        }
        if (glow) {
            glowCenter()?.let { c ->
                val r = 230.dp.toPx()
                val a = glowColor.alpha * (0.85f + 0.15f * breath())
                drawCircle(
                    Brush.radialGradient(listOf(glowColor.copy(alpha = a), Color.Transparent), center = c, radius = r),
                    radius = r,
                    center = c,
                )
            }
        }
        if (aurora) drawAurora(time(), ink)
        if (constellation && starPoints.isNotEmpty()) {
            val t = time()
            starPoints.forEachIndexed { i, (x, y, seed) ->
                val newest = i == starPoints.lastIndex
                val twinkle = 0.5f + 0.5f * sin(t * 0.9f + seed)
                val a = (if (newest) 0.45f else 0.2f) + 0.14f * twinkle
                drawCircle(ink.copy(alpha = a), radius = (if (newest) 1.7f else 1.2f).dp.toPx(), center = Offset(x * size.width, y * size.height))
            }
        }
        if (ripplesOn) {
            ripples.list.forEach { r ->
                val p = r.progress.value
                drawCircle(
                    ink.copy(alpha = (1f - p) * 0.35f),
                    radius = 8.dp.toPx() + p * 64.dp.toPx(),
                    center = r.at,
                    style = Stroke(1.dp.toPx()),
                )
            }
        }
    }
}

/** Two soft bands of light drifting along the top of the screen. */
private fun DrawScope.drawAurora(t: Float, ink: Color) {
    val w = size.width
    val base = size.height * 0.1f
    for (band in 0..1) {
        val path = Path()
        val steps = 24
        for (s in 0..steps) {
            val x = w * s / steps
            val u = s.toFloat() / steps
            val y = base + band * 36.dp.toPx() +
                sin(u * 2f * PI.toFloat() * 1.1f + t * 0.12f + band * 1.7f) * 26.dp.toPx() +
                sin(u * 2f * PI.toFloat() * 2.7f - t * 0.07f + band) * 10.dp.toPx()
            if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val shimmer = 0.75f + 0.25f * sin(t * 0.3f + band * 2f)
        drawPath(path, ink.copy(alpha = 0.045f * shimmer), style = Stroke(70.dp.toPx()))
        drawPath(path, ink.copy(alpha = 0.06f * shimmer), style = Stroke(26.dp.toPx()))
        drawPath(path, ink.copy(alpha = 0.07f * shimmer), style = Stroke(6.dp.toPx()))
    }
}

/** The top of the sky: a barely visible tint that follows the day. */
private fun skyColor(minute: Int, night: Boolean): Color {
    if (night) return Color(0xFF05060B)
    return keyframes(
        minute,
        listOf(
            0 to Color(0xFF040509),
            5 * 60 to Color(0xFF070912),
            7 * 60 to Color(0xFF15131C), // dawn
            10 * 60 to Color(0xFF0B1016),
            15 * 60 to Color(0xFF0C1014),
            19 * 60 to Color(0xFF1A110E), // dusk
            21 * 60 + 30 to Color(0xFF08070C),
            24 * 60 to Color(0xFF040509),
        ),
    )
}

/** The glow behind the clock: cool at dawn, neutral at midday, warm in the evening. */
private fun glowColor(minute: Int): Color = keyframes(
    minute,
    listOf(
        0 to Color(0x00000000),
        5 * 60 to Color(0x00000000),
        7 * 60 to Color(0x2E5C7FB0),
        12 * 60 to Color(0x1F9A9A9A),
        17 * 60 to Color(0x26C08850),
        19 * 60 + 30 to Color(0x2CC0703A),
        22 * 60 to Color(0x00000000),
        24 * 60 to Color(0x00000000),
    ),
)

private fun keyframes(minute: Int, keys: List<Pair<Int, Color>>): Color {
    for (i in 0 until keys.lastIndex) {
        val (m0, c0) = keys[i]
        val (m1, c1) = keys[i + 1]
        if (minute in m0..m1) return lerp(c0, c1, (minute - m0).toFloat() / (m1 - m0).coerceAtLeast(1))
    }
    return keys.last().second
}

// --- Clock: breathing and shimmer -------------------------------------------------------------------

/** 0..1, six breaths a minute (in for 5 s, out for 5 s). */
fun breathAt(t: Float): Float = 0.5f - 0.5f * cos(t * 2f * PI.toFloat() / 10f)

/**
 * A soft light that passes across the content every ~14 s (smooth while it passes, idle otherwise).
 */
@Composable
fun Modifier.shimmer(enabled: Boolean, color: Color): Modifier {
    val pass = remember { Animatable(-1f) }
    LaunchedEffect(enabled) {
        if (!enabled) { pass.snapTo(-1f); return@LaunchedEffect }
        delay(3000)
        while (true) {
            pass.snapTo(0f)
            pass.animateTo(1f, tween(1400, easing = LinearEasing))
            pass.snapTo(-1f)
            delay(14_000)
        }
    }
    if (!enabled) return this
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val p = pass.value
            if (p >= 0f) {
                val w = size.width
                val x = -0.4f * w + p * 1.8f * w
                drawRect(
                    Brush.linearGradient(
                        listOf(Color.Transparent, color.copy(alpha = 0.75f), Color.Transparent),
                        start = Offset(x - w * 0.22f, 0f),
                        end = Offset(x + w * 0.22f, size.height),
                    ),
                    blendMode = BlendMode.SrcAtop,
                )
            }
        }
}

// --- Tilt and pick-up (accelerometer) --------------------------------------------------------------

/** How the phone leans compared with how it's usually held (-1..1 each way), plus pick-ups. */
class Motion {
    val tilt = mutableStateOf(Offset.Zero)
    /** Bumped when the phone is lifted from a flat position. */
    val pickups: MutableIntState = mutableIntStateOf(0)
}

/**
 * Listens to the accelerometer while [tilt] or [pickup] is wanted (and home is active). Tilt is
 * relative to a slowly following baseline, so it's the same however you usually hold the phone.
 */
@Composable
fun rememberMotion(tilt: Boolean, pickup: Boolean): Motion {
    val context = LocalContext.current
    val motion = remember { Motion() }
    DisposableEffect(tilt, pickup) {
        if (!tilt && !pickup) {
            motion.tilt.value = Offset.Zero
            return@DisposableEffect onDispose { }
        }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var bx = Float.NaN
        var by = 0f
        var sx = 0f
        var sy = 0f
        var flatSince = 0L
        var lastPickup = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val x = e.values[0]
                val y = e.values[1]
                val z = e.values[2]
                if (tilt) {
                    if (bx.isNaN()) { bx = x; by = y }
                    bx += (x - bx) * 0.02f
                    by += (y - by) * 0.02f
                    sx += ((x - bx) - sx) * 0.25f
                    sy += ((y - by) - sy) * 0.25f
                    motion.tilt.value = Offset((-sx / 4f).coerceIn(-1f, 1f), (sy / 4f).coerceIn(-1f, 1f))
                }
                if (pickup) {
                    val now = SystemClock.uptimeMillis()
                    val g = sqrt(x * x + y * y + z * z)
                    val flat = abs(z) > 9f && g in 8.5f..11f
                    if (flat) {
                        if (flatSince == 0L) flatSince = now
                    } else if (flatSince != 0L && now - flatSince > 1200 && abs(z) < 7f && now - lastPickup > 3000) {
                        lastPickup = now
                        flatSince = 0L
                        motion.pickups.intValue++
                    } else if (abs(z) < 7f) {
                        flatSince = 0L
                    }
                }
            }

            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose {
            sm.unregisterListener(listener)
            motion.tilt.value = Offset.Zero
        }
    }
    return motion
}

/** Phase of a wave passing down [count] rows: for row [i], 0 outside the wave, up to 1 at its peak. */
fun waveBump(wave: Float, i: Int, count: Int): Float {
    if (wave <= 0f || wave >= 1f) return 0f
    val phase = wave * (count + 1.5f) - i
    return if (phase in 0f..1.5f) sin(phase / 1.5f * PI.toFloat()) else 0f
}
