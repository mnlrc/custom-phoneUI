package com.mnlrc.phoneui.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mnlrc.phoneui.data.Sky
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Thin-line icons drawn on a 24×24 grid, white on black, with small idle animations.
 * Animations only run while the home screen is on screen.
 */

private const val GRID = 24f

/** Scales the 24-unit grid to the canvas. */
private class Grid(val scope: DrawScope) {
    val k = scope.size.minDimension / GRID
    fun p(x: Float, y: Float) = Offset(x * k, y * k)
    fun u(v: Float) = v * k
}

@Composable
fun WeatherIcon(
    sky: Sky,
    isDay: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    color: Color = Color.White,
    /** False = freeze where it is (idle home); true again = carry on from there, no jump. */
    moving: Boolean = true,
) {
    if (com.mnlrc.phoneui.data.LocalLowPower.current) {
        // Low power: the same drawing, frozen (no frame is drawn until something else changes).
        WeatherCanvas(sky, isDay, modifier, size, color) { FROZEN_MS }
        return
    }
    // One running clock (in ms) drives every motion, so it can stop and resume anywhere.
    val clock = remember { Animatable(0f) }
    LaunchedEffect(moving) {
        while (moving) {
            clock.animateTo(clock.value + 72_000f, tween(72_000, easing = LinearEasing))
        }
    }
    // The clock is read only while drawing: each frame repaints the icon, nothing is recomposed.
    WeatherCanvas(sky, isDay, modifier, size, color) { clock.value }
}

/** A calm moment of every motion (clouds centred, no lightning), used when frozen in low power. */
private const val FROZEN_MS = 1_600f

/** Lightning: dark, then two quick flashes near the end of each 3.6 s cycle. */
private fun flashAt(t: Float): Float {
    val keys = floatArrayOf(0f, 2_800f, 2_880f, 2_980f, 3_060f, 3_400f, 3_600f)
    val vals = floatArrayOf(0f, 0f, 1f, 0.2f, 1f, 0f, 0f)
    for (i in 1 until keys.size) {
        if (t <= keys[i]) {
            val f = (t - keys[i - 1]) / (keys[i] - keys[i - 1])
            return vals[i - 1] + (vals[i] - vals[i - 1]) * f
        }
    }
    return 0f
}

@Composable
private fun WeatherCanvas(
    sky: Sky,
    isDay: Boolean,
    modifier: Modifier,
    size: Dp,
    color: Color,
    /** Animation time in ms; read while drawing. */
    time: () -> Float,
) {
    Canvas(modifier.size(size)) {
        val ms = time()
        val spin = (ms % 24_000f) / 24_000f * 360f
        // Side to side and back every 6.4 s, easing at the ends.
        val drift = -0.6f * cos(2f * PI.toFloat() * (ms % 6_400f) / 6_400f)
        val fallPeriod = if (sky == Sky.SNOW) 2_600f else 1_100f
        val fall = (ms % fallPeriod) / fallPeriod
        val flash = flashAt(ms % 3_600f)
        val g = Grid(this)
        val stroke = Stroke(width = g.u(1.5f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (sky) {
            Sky.CLEAR -> if (isDay) sun(g, color, stroke, Offset(12f, 12f), 4.2f, spin) else moon(g, color, stroke, Offset(12f, 12f), 6.5f)
            Sky.PARTLY_CLOUDY -> {
                if (isDay) sun(g, color, stroke, Offset(15.5f, 8.5f), 3.2f, spin, rays = 0.7f)
                else moon(g, color, stroke, Offset(16.5f, 7.5f), 4.8f)
                cloud(g, color, Offset(drift - 1.5f, 3f), scale = 0.85f)
            }
            Sky.CLOUDY -> {
                cloud(g, color.copy(alpha = 0.55f), Offset(4f - drift, -3.5f), scale = 0.6f)
                cloud(g, color, Offset(drift, 1f))
            }
            Sky.FOG -> {
                for (i in 0 until 3) {
                    val y = 8f + i * 4f
                    val shift = if (i % 2 == 0) drift * 2f else -drift * 2f
                    drawLine(color, g.p(4f + shift, y), g.p(20f + shift - (i * 2f), y), stroke.width, StrokeCap.Round)
                }
            }
            Sky.DRIZZLE, Sky.RAIN -> {
                cloud(g, color, Offset(0f, -2.5f))
                val n = if (sky == Sky.RAIN) 3 else 2
                for (i in 0 until n) {
                    val x = if (n == 3) 8f + i * 4f else 10f + i * 4f
                    val phase = (fall + i * 0.37f) % 1f
                    val y = 16.5f + phase * 5f
                    val a = (1f - phase).coerceIn(0f, 1f)
                    drawLine(color.copy(alpha = a), g.p(x, y), g.p(x - 0.8f, y + if (sky == Sky.RAIN) 2.2f else 1.2f), stroke.width, StrokeCap.Round)
                }
            }
            Sky.SNOW -> {
                cloud(g, color, Offset(0f, -2.5f))
                for (i in 0 until 3) {
                    val phase = (fall + i * 0.33f) % 1f
                    val x = 8f + i * 4f + sin((phase * 2f * PI).toFloat()) * 0.8f
                    val y = 17f + phase * 5f
                    drawCircle(color.copy(alpha = (1f - phase).coerceIn(0f, 1f)), g.u(0.9f), g.p(x, y))
                }
            }
            Sky.STORM -> {
                cloud(g, color, Offset(0f, -2.5f))
                val bolt = Path().apply {
                    moveTo(g.u(13f), g.u(14.5f)); lineTo(g.u(10.5f), g.u(18.5f)); lineTo(g.u(13f), g.u(18.5f)); lineTo(g.u(11f), g.u(22.5f))
                }
                drawPath(bolt, color.copy(alpha = 0.45f + 0.55f * flash), style = stroke)
            }
        }
    }
}

private fun DrawScope.sun(g: Grid, color: Color, stroke: Stroke, c: Offset, r: Float, spin: Float, rays: Float = 1f) {
    drawCircle(color, g.u(r), g.p(c.x, c.y), style = stroke)
    rotate(spin, pivot = g.p(c.x, c.y)) {
        for (i in 0 until 8) {
            val a = (i * PI / 4).toFloat()
            val r1 = r + 2f * rays
            val r2 = r + 4f * rays
            drawLine(
                color,
                g.p(c.x + cos(a) * r1, c.y + sin(a) * r1),
                g.p(c.x + cos(a) * r2, c.y + sin(a) * r2),
                stroke.width,
                StrokeCap.Round,
            )
        }
    }
}

/** Crescent: a circle with a smaller circle cut out of its upper right, outlined. */
private fun DrawScope.moon(g: Grid, color: Color, stroke: Stroke, c: Offset, r: Float) {
    fun circle(x: Float, y: Float, rr: Float) = Path().apply {
        addOval(Rect(g.p(x - rr, y - rr), Size(g.u(2 * rr), g.u(2 * rr))))
    }
    val crescent = Path().apply {
        op(circle(c.x, c.y, r), circle(c.x + r * 0.55f, c.y - r * 0.35f, r * 0.82f), PathOperation.Difference)
    }
    drawPath(crescent, color, style = stroke)
}

/**
 * Cloud outline: a white silhouette with a slightly smaller black one on top, which leaves a clean
 * outline on the black background even where the bumps overlap.
 */
private fun DrawScope.cloud(g: Grid, color: Color, offset: Offset, scale: Float = 1f) {
    fun shape(inset: Float, paint: Color) {
        val bumps = listOf(Triple(8f, 14f, 3.2f), Triple(12.5f, 11f, 4.6f), Triple(17f, 14f, 3.2f))
        val cx = 12.5f
        val cy = 14f
        for ((x, y, r) in bumps) {
            val sx = cx + (x - cx) * scale + offset.x
            val sy = cy + (y - cy) * scale + offset.y
            drawCircle(paint, g.u(r * scale - inset), g.p(sx, sy))
        }
        val left = cx + (8f - cx) * scale + offset.x
        val right = cx + (17f - cx) * scale + offset.x
        val top = cy + offset.y
        val bottom = cy + 3.2f * scale + offset.y
        drawRect(paint, g.p(left, top), Size(g.u(right - left), g.u(bottom - top - inset)))
    }
    shape(0f, color)
    shape(1.5f, Color.Black)
}

/** Kinds of Bluetooth device we draw a glyph for. */
enum class DeviceKind { HEADPHONES, WATCH, OTHER }

@Composable
fun DeviceGlyph(kind: DeviceKind, modifier: Modifier = Modifier, size: Dp = 18.dp, color: Color = Color(0xFFAAAAAA)) {
    Canvas(modifier.size(size)) {
        val g = Grid(this)
        val stroke = Stroke(width = g.u(1.7f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            DeviceKind.HEADPHONES -> {
                val band = Path().apply {
                    moveTo(g.u(4.5f), g.u(15f))
                    cubicTo(g.u(4.5f), g.u(4f), g.u(19.5f), g.u(4f), g.u(19.5f), g.u(15f))
                }
                drawPath(band, color, style = stroke)
                drawRoundRect(color, g.p(3.5f, 13.5f), Size(g.u(4f), g.u(7f)), androidx.compose.ui.geometry.CornerRadius(g.u(1.5f)))
                drawRoundRect(color, g.p(16.5f, 13.5f), Size(g.u(4f), g.u(7f)), androidx.compose.ui.geometry.CornerRadius(g.u(1.5f)))
            }
            DeviceKind.WATCH -> {
                drawLine(color, g.p(9f, 2.5f), g.p(9f, 6.5f), stroke.width, StrokeCap.Round)
                drawLine(color, g.p(15f, 2.5f), g.p(15f, 6.5f), stroke.width, StrokeCap.Round)
                drawLine(color, g.p(9f, 17.5f), g.p(9f, 21.5f), stroke.width, StrokeCap.Round)
                drawLine(color, g.p(15f, 17.5f), g.p(15f, 21.5f), stroke.width, StrokeCap.Round)
                drawCircle(color, g.u(6f), g.p(12f, 12f), style = stroke)
            }
            DeviceKind.OTHER -> {
                // Bluetooth rune.
                val rune = Path().apply {
                    moveTo(g.u(7f), g.u(7.5f)); lineTo(g.u(17f), g.u(16.5f)); lineTo(g.u(12f), g.u(21f)); lineTo(g.u(12f), g.u(3f))
                    lineTo(g.u(17f), g.u(7.5f)); lineTo(g.u(7f), g.u(16.5f))
                }
                drawPath(rune, color, style = stroke)
            }
        }
    }
}

/** The back of a phone (camera dot at the top): "lying face down". */
@Composable
fun FaceDownGlyph(modifier: Modifier = Modifier, size: Dp = 16.dp, color: Color = Color(0xFFAAAAAA)) {
    Canvas(modifier.size(size)) {
        val g = Grid(this)
        val w = g.u(1.7f)
        drawRoundRect(
            color,
            g.p(6.5f, 2.5f),
            Size(g.u(11f), g.u(19f)),
            androidx.compose.ui.geometry.CornerRadius(g.u(2.5f)),
            style = Stroke(w),
        )
        drawCircle(color, g.u(1.4f), g.p(9.6f, 6f))
    }
}

/** Mood 1..5 as a circle filled like a pie: empty for 1, full for 5. */
@Composable
fun MoodPie(level: Int, modifier: Modifier = Modifier, size: Dp = 30.dp, color: Color = Color.White) {
    Canvas(modifier.size(size)) {
        val w = 1.6.dp.toPx()
        val r = this.size.minDimension / 2f - w
        drawCircle(color, r, style = Stroke(w))
        val sweep = 360f * (level - 1) / 4f
        if (sweep > 0f) {
            val inset = w * 2.2f
            drawArc(
                color,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = true,
                topLeft = Offset(center.x - r + inset, center.y - r + inset),
                size = Size((r - inset) * 2f, (r - inset) * 2f),
            )
        }
    }
}

/** A phone with a dark, crossed screen: "screen off". */
@Composable
fun ScreenOffGlyph(modifier: Modifier = Modifier, size: Dp = 16.dp, color: Color = Color(0xFFAAAAAA)) {
    Canvas(modifier.size(size)) {
        val g = Grid(this)
        val w = g.u(1.7f)
        drawRoundRect(
            color,
            g.p(6.5f, 2.5f),
            Size(g.u(11f), g.u(19f)),
            androidx.compose.ui.geometry.CornerRadius(g.u(2.5f)),
            style = Stroke(w),
        )
        drawLine(color, g.p(9.5f, 8f), g.p(14.5f, 16f), w, StrokeCap.Round)
    }
}
