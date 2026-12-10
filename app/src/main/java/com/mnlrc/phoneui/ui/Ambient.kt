package com.mnlrc.phoneui.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt
import com.mnlrc.phoneui.data.StarStyle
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
            r.progress.animateTo(1f, tween(1100, easing = LinearEasing))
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
    /** Overrides for the other pages (app list, calendar), which choose their own effects. */
    skyOn: Boolean = UiSettings.fxOn(Fx.SKY),
    ripplesOn: Boolean = UiSettings.fxOn(Fx.RIPPLES),
    homeOnly: Boolean = true,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val sky = skyOn
    val glow = homeOnly && UiSettings.fxOn(Fx.GLOW) && !night && UiSettings.glowLevel > 0f
    val aurora = homeOnly && UiSettings.fxOn(Fx.AURORA) && night
    val constellation = homeOnly && UiSettings.fxOn(Fx.CONSTELLATION)
    val skyTop = remember(minute, night, UiSettings.dayTint, UiSettings.seasonTint) { skyColor(context, minute, night) }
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
            val level = UiSettings.skyLevel
            if (level > 0f) drawRect(Brush.verticalGradient(0f to skyTop.copy(alpha = level), 0.8f to Color.Transparent))
        }
        if (glow) {
            glowCenter()?.let { c ->
                val r = 230.dp.toPx()
                // 50% on the slider is the original strength; 100% is twice as strong.
                val a = (glowColor.alpha * UiSettings.glowLevel * 2f * (0.85f + 0.15f * breath())).coerceAtMost(1f)
                drawCircle(
                    Brush.radialGradient(listOf(glowColor.copy(alpha = a), Color.Transparent), center = c, radius = r),
                    radius = r,
                    center = c,
                )
            }
        }
        if (aurora) drawAurora(time(), ink, glowCenter()?.y)
        if (constellation && starPoints.isNotEmpty()) drawUnlocks(starPoints, time(), ink, UiSettings.starStyle)
        if (ripplesOn) {
            ripples.list.forEach { r -> drawRipple(r.progress.value, r.at, ink) }
        }
    }
}

/**
 * Today's unlocks, one mark each. Every mark drifts slowly on its own small loop (fireflies
 * wander further), twinkles, and the newest is brighter.
 */
private fun DrawScope.drawUnlocks(points: List<Triple<Float, Float, Float>>, t: Float, ink: Color, style: StarStyle) {
    val reach = (if (style == StarStyle.FIREFLIES) 16 else 7).dp.toPx()
    val places = points.map { (x, y, seed) ->
        // Two slow, unrelated sines per axis: a loop that never quite repeats.
        val dx = sin(t * 0.21f + seed) * 0.7f + sin(t * 0.13f + seed * 2.3f) * 0.3f
        val dy = cos(t * 0.17f + seed * 1.7f) * 0.7f + sin(t * 0.11f + seed * 0.6f) * 0.3f
        Offset(x * size.width + dx * reach, y * size.height + dy * reach)
    }
    if (style == StarStyle.LINES && places.size > 1) {
        // A constellation: the unlocks joined in the order they happened.
        for (i in 1 until places.size) {
            drawLine(ink.copy(alpha = 0.07f), places[i - 1], places[i], strokeWidth = 0.7.dp.toPx())
        }
    }
    places.forEachIndexed { i, at ->
        val seed = points[i].third
        val newest = i == places.lastIndex
        val twinkle = 0.5f + 0.5f * sin(t * 0.9f + seed)
        val a = (if (newest) 0.45f else 0.2f) + 0.14f * twinkle
        when (style) {
            StarStyle.POINTS, StarStyle.LINES ->
                drawCircle(ink.copy(alpha = a), radius = (if (newest) 1.7f else 1.2f).dp.toPx(), center = at)
            StarStyle.STARS -> {
                // A four-pointed sparkle that turns slowly; the rays pulse with the twinkle.
                val r = (if (newest) 5f else 3.6f).dp.toPx() * (0.75f + 0.25f * twinkle)
                val w = r * 0.22f
                val turn = t * 0.15f + seed
                val path = Path()
                for (k in 0 until 8) {
                    val ang = turn + k * (PI.toFloat() / 4f)
                    val len = if (k % 2 == 0) r else w
                    val p = Offset(at.x + cos(ang) * len, at.y + sin(ang) * len)
                    if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                }
                path.close()
                drawPath(path, ink.copy(alpha = (a * 1.3f).coerceAtMost(1f)))
            }
            StarStyle.FIREFLIES -> {
                // A warm glow that slowly breathes in and out, each at its own pace.
                val pulse = (0.5f + 0.5f * sin(t * (0.6f + seed * 0.08f) + seed)).let { it * it }
                val warm = Color(
                    ink.red * 0.6f + 1f * 0.4f,
                    ink.green * 0.6f + 0.86f * 0.4f,
                    ink.blue * 0.6f + 0.45f * 0.4f,
                )
                val halo = (if (newest) 11f else 8f).dp.toPx()
                drawCircle(
                    Brush.radialGradient(listOf(warm.copy(alpha = 0.22f * pulse), Color.Transparent), center = at, radius = halo),
                    radius = halo,
                    center = at,
                )
                drawCircle(warm.copy(alpha = 0.15f + 0.5f * pulse), radius = 1.4.dp.toPx(), center = at)
            }
        }
    }
}

/**
 * A touch ripple: a soft glow that blooms and fades where the finger landed, then two thin rings
 * that spread out one after the other, thinning as they go (eased out, like water).
 */
private fun DrawScope.drawRipple(p: Float, at: Offset, ink: Color) {
    fun easeOut(x: Float) = 1f - (1f - x.coerceIn(0f, 1f)).let { it * it * it }
    // The bloom: quick in, slow out.
    val g = (p / 0.35f).coerceIn(0f, 1f)
    val bloomR = 10.dp.toPx() + easeOut(g) * 34.dp.toPx()
    val bloomA = 0.16f * (1f - easeOut(p))
    drawCircle(
        Brush.radialGradient(listOf(ink.copy(alpha = bloomA), Color.Transparent), center = at, radius = bloomR),
        radius = bloomR,
        center = at,
    )
    // Two rings, the second a little behind and fainter.
    for ((delay, strength) in listOf(0f to 1f, 0.18f to 0.55f)) {
        val q = ((p - delay) / (1f - delay)).coerceIn(0f, 1f)
        if (q <= 0f || q >= 1f) continue
        val e = easeOut(q)
        val alpha = (1f - q) * (1f - q) * 0.42f * strength
        drawCircle(
            ink.copy(alpha = alpha),
            radius = 6.dp.toPx() + e * 78.dp.toPx(),
            center = at,
            style = Stroke((1.6f - 1.1f * q).dp.toPx()),
        )
    }
}

/** Two soft bands of light drifting slowly across the screen at the clock's height. */
private fun DrawScope.drawAurora(t: Float, ink: Color, centerY: Float?) {
    val w = size.width
    val base = (centerY ?: size.height * 0.2f) - 40.dp.toPx()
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

/**
 * The top of the sky. The day's colors (night blue, dawn, day blue, dusk) are pinned to sunrise
 * and sunset: with the season tint on, those follow the real times for the date (and roughly
 * where you are), and the colors lean toward the season's (steel blue in winter, teal in spring,
 * gold in summer, copper in autumn). The day tint sets how strongly the colors change at all.
 */
private fun skyColor(context: android.content.Context, minute: Int, night: Boolean): Color {
    val season = UiSettings.seasonTint
    val today = java.time.LocalDate.now()
    val lat = runCatching {
        context.getSharedPreferences("weather", android.content.Context.MODE_PRIVATE).getString("lat", null)?.toDouble()
    }.getOrNull() ?: 46.0
    val (riseReal, setReal) = sunTimes(today, lat)
    val follow = (season * 2f).coerceAtMost(1f)
    val rise = (7 * 60 + (riseReal - 7 * 60) * follow).roundToInt()
    val set = (19 * 60 + (setReal - 19 * 60) * follow).roundToInt()

    val base = if (night) Color(0xFF0A0E24) else keyframes(
        minute,
        listOf(
            0 to Color(0xFF0A0E24),
            (rise - 120).coerceAtLeast(1) to Color(0xFF141A3A),
            rise to Color(0xFF3A2C4C), // dawn
            rise + 180 to Color(0xFF1C3450),
            (set - 240).coerceAtLeast(rise + 181) to Color(0xFF1E3A52),
            set to Color(0xFF4A2A22), // dusk
            (set + 150).coerceAtMost(24 * 60 - 1) to Color(0xFF151230),
            24 * 60 to Color(0xFF0A0E24),
        ).sortedBy { it.first },
    )
    // Day tint: 0 = one flat color all day, 50% = as designed, 100% = twice as vivid.
    val k = UiSettings.dayTint * 2f
    val mid = Color(0xFF1A2238)
    fun ch(c: Float, m: Float) = (m + (c - m) * k).coerceIn(0f, 1f)
    var c = Color(ch(base.red, mid.red), ch(base.green, mid.green), ch(base.blue, mid.blue))
    // Season colors, mostly in daylight.
    val daylight = if (minute in rise..set) 1f else 0.3f
    c = lerp(c, seasonColor(today, lat), season * 0.45f * daylight)
    return c
}

/** Sunrise and sunset (minutes of the day, local time) for [date] at latitude [lat]. */
private fun sunTimes(date: java.time.LocalDate, lat: Double): Pair<Int, Int> {
    val n = date.dayOfYear
    val decl = Math.toRadians(-23.44 * cos(2 * PI * (n + 10) / 365.0))
    val phi = Math.toRadians(lat.coerceIn(-65.0, 65.0))
    val cosW = (-kotlin.math.tan(phi) * kotlin.math.tan(decl)).coerceIn(-1.0, 1.0)
    val halfDay = Math.toDegrees(kotlin.math.acos(cosW)) / 15.0 * 60.0
    val zone = java.time.ZoneId.systemDefault()
    val dst = zone.rules.getDaylightSavings(date.atTime(12, 0).atZone(zone).toInstant()).toMinutes()
    val noon = 12 * 60 + dst
    return (noon - halfDay).roundToInt() to (noon + halfDay).roundToInt()
}

/** The season's color for [date], blended smoothly from one season to the next. */
private fun seasonColor(date: java.time.LocalDate, lat: Double): Color {
    // Mid-winter, mid-spring, mid-summer, mid-autumn (northern hemisphere), by day of the year.
    val centers = listOf(15, 105, 196, 288)
    val colors = listOf(Color(0xFF2C4A70), Color(0xFF2A5A50), Color(0xFF6A4E20), Color(0xFF6A3418))
    var d = date.dayOfYear
    if (lat < 0) d = (d + 182) % 365
    for (i in 0 until 4) {
        val from = centers[i]
        val to = if (i == 3) centers[0] + 365 else centers[i + 1]
        val dd = if (d < centers[0]) d + 365 else d
        if (dd in from..to) {
            val t = (dd - from).toFloat() / (to - from)
            val e = 0.5f - 0.5f * cos(t * PI.toFloat()) // eased
            return lerp(colors[i], colors[(i + 1) % 4], e)
        }
    }
    return colors[0]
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
        // An extra layer only while the light passes (it's what lets the light touch text only).
        .graphicsLayer { compositingStrategy = if (pass.value >= 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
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



/**
 * The app list's and calendar's backdrop: the same sky as home and touch ripples, each optional.
 * Draws nothing (and costs nothing) when both are off or the page is resting.
 */
@Composable
fun PageAmbient(sky: Boolean, ripples: Boolean, modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val low = com.mnlrc.phoneui.data.LocalLowPower.current
    val skyOn = sky && !low
    val ripplesOn = ripples && !low
    val r = rememberRipples()
    var minute by remember { androidx.compose.runtime.mutableIntStateOf(java.time.LocalTime.now().let { it.hour * 60 + it.minute }) }
    LaunchedEffect(skyOn) {
        while (skyOn) {
            val now = java.time.LocalTime.now()
            minute = now.hour * 60 + now.minute
            delay((60 - now.second) * 1000L + 50)
        }
    }
    androidx.compose.foundation.layout.Box(
        modifier.pointerInput(ripplesOn) {
            if (!ripplesOn) return@pointerInput
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    event.changes.forEach { if (it.changedToDown()) r.add(it.position) }
                }
            }
        },
    ) {
        if (skyOn || ripplesOn) {
            AmbientBackground(
                minute = minute,
                night = com.mnlrc.phoneui.data.LocalNight.current,
                ink = com.mnlrc.phoneui.data.LocalInk.current,
                time = { 0f },
                breath = { 0f },
                glowCenter = { null },
                stars = emptyList(),
                ripples = r,
                modifier = Modifier.matchParentSize(),
                skyOn = skyOn,
                ripplesOn = ripplesOn,
                homeOnly = false,
            )
        }
        content()
    }
}
