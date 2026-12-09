package com.mnlrc.phoneui.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mnlrc.phoneui.data.FaceDownTracker
import com.mnlrc.phoneui.data.LocalInk
import com.mnlrc.phoneui.data.LocalLowPower
import com.mnlrc.phoneui.data.MoodStore
import com.mnlrc.phoneui.data.formatDuration
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** One day of logs. Null = not measured (before the logs started, or a partial first day). */
private data class DayLog(
    val day: LocalDate,
    val screenTime: Long?,
    val unlocks: Int?,
    val wakes: Int?,
    val faceDown: Long?,
    val screenOff: Long,
    val mood: Int?,
)

/**
 * "Your days": everything the launcher logs on this phone, in the same quiet style as the rest:
 * today in large thin numbers, then each measure as a row of thin bars over the last week or month.
 */
@Composable
fun DashboardSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val moods = remember { MoodStore.get(context) }
    val ink = LocalInk.current
    val low = LocalLowPower.current
    var month by remember { mutableStateOf(false) }
    val days = if (month) 30 else 7
    val today = LocalDate.now()

    val logs = remember(days, FaceDownTracker.version, moods.version, today) {
        (days - 1 downTo 0).map { back ->
            val d = today.minusDays(back.toLong())
            val logged = !d.isBefore(FaceDownTracker.since())
            DayLog(
                day = d,
                screenTime = FaceDownTracker.screenOnOn(d),
                // Days before logging started are unknown, not zero.
                unlocks = FaceDownTracker.unlocksOn(d).takeIf { logged },
                wakes = FaceDownTracker.wakesOn(d).takeIf { logged },
                faceDown = FaceDownTracker.totalOn(d).takeIf { logged },
                screenOff = FaceDownTracker.screenOffOn(d),
                mood = moods.entry(d)?.mood,
            )
        }
    }
    val now = logs.last()

    // Bars grow in after the page opens (and again when switching week/month).
    val grow = remember { Animatable(0f) }
    LaunchedEffect(days) {
        if (low) grow.snapTo(1f)
        else {
            grow.snapTo(0f)
            grow.animateTo(1f, tween(700, delayMillis = 180, easing = FastOutSlowInEasing))
        }
    }

    FullSheet(onDismiss) { sheet ->
        val n = 12
        Spacer(Modifier.height(64.dp))
        Staggered(sheet.progress, 0, n, sheet.rise) {
            Text("Your days", color = ink, fontSize = ts(46f), fontWeight = FontWeight.Thin)
        }
        Staggered(sheet.progress, 0, n, sheet.rise) {
            Text("logged on this phone only", color = SheetFaint, fontSize = ts(12f))
        }

        // Today, in large numbers.
        Spacer(Modifier.height(30.dp))
        Staggered(sheet.progress, 1, n, sheet.rise) { Label("Today") }
        Staggered(sheet.progress, 2, n, sheet.rise) {
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                BigStat(now.screenTime?.let(::formatDuration) ?: "—", "screen time")
                BigStat("${now.unlocks ?: 0}", "unlocks")
            }
        }
        Staggered(sheet.progress, 3, n, sheet.rise) {
            Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
                BigStat(formatDuration(now.faceDown ?: 0L), "face down")
                BigStat("${now.wakes ?: 0}", "screen on")
            }
        }
        Staggered(sheet.progress, 4, n, sheet.rise) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 18.dp)) {
                if (now.mood != null) {
                    MoodPie(now.mood, size = 26.dp, color = ink)
                    Text(MoodStore.LABELS[now.mood - 1].lowercase(), color = SheetFaint, fontSize = ts(12f), modifier = Modifier.padding(top = 4.dp))
                } else {
                    Text("no mood logged yet", color = SheetFaint, fontSize = ts(12f))
                }
            }
        }

        // Week / month.
        Spacer(Modifier.height(34.dp))
        Staggered(sheet.progress, 5, n, sheet.rise) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                RangeTab("Week", !month) { month = false }
                RangeTab("Month", month) { month = true }
            }
        }

        val dayFmt = remember { DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
        Staggered(sheet.progress, 6, n, sheet.rise) {
            Trend("Screen time", logs, { it.screenTime?.toFloat() }, { formatDuration(it.toLong()) }, grow.value, ink, month)
        }
        Staggered(sheet.progress, 7, n, sheet.rise) {
            Trend("Unlocks", logs, { it.unlocks?.toFloat() }, { "${it.roundToInt()}" }, grow.value, ink, month)
        }
        Staggered(sheet.progress, 8, n, sheet.rise) {
            Trend("Screen turned on", logs, { it.wakes?.toFloat() }, { "${it.roundToInt()}" }, grow.value, ink, month)
        }
        Staggered(sheet.progress, 9, n, sheet.rise) {
            Trend("Face down", logs, { it.faceDown?.toFloat() }, { formatDuration(it.toLong()) }, grow.value, ink, month)
        }
        Staggered(sheet.progress, 10, n, sheet.rise) {
            MoodRow(logs, ink, month)
        }

        Spacer(Modifier.height(40.dp))
        Text(
            "since ${FaceDownTracker.since().format(dayFmt)} · nothing leaves the phone",
            color = Color(0xFF333333),
            fontSize = ts(11f),
            modifier = Modifier.padding(bottom = 20.dp),
        )
    }
}

@Composable
private fun Label(text: String) {
    Text(text.uppercase(), color = SheetFaint, fontSize = ts(11f), letterSpacing = 2.4.sp)
}

@Composable
private fun BigStat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(140.dp)) {
        Text(value, color = LocalInk.current, fontSize = ts(34f), fontWeight = FontWeight.Thin, textAlign = TextAlign.Center)
        Text(label, color = SheetFaint, fontSize = ts(12f))
    }
}

@Composable
private fun RangeTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) LocalInk.current else SheetFaint,
        fontSize = ts(16f),
        modifier = Modifier
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

/**
 * One measure over the period: its average, then a thin bar per day (today in full ink, the rest
 * grey; a small dot where there's no data).
 */
@Composable
private fun Trend(
    title: String,
    logs: List<DayLog>,
    value: (DayLog) -> Float?,
    format: (Float) -> String,
    grow: Float,
    ink: Color,
    month: Boolean,
) {
    val values = logs.map(value)
    val known = values.filterNotNull()
    val avg = if (known.isEmpty()) null else known.average().toFloat()
    val max = (known.maxOrNull() ?: 0f).coerceAtLeast(1f)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 26.dp)) {
        Text(title, color = ink, fontSize = ts(20f), fontWeight = FontWeight.Light)
        Text(avg?.let { "${format(it)} a day on average" } ?: "not enough data yet", color = SheetFaint, fontSize = ts(12f))
        Spacer(Modifier.height(10.dp))
        Canvas(Modifier.fillMaxWidth().height(52.dp)) {
            val count = values.size
            val gap = if (month) 3.dp.toPx() else 10.dp.toPx()
            val w = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1f)
            values.forEachIndexed { i, v ->
                val x = i * (w + gap)
                val isToday = i == count - 1
                val color = if (isToday) ink else Color(0xFF4A4A4A)
                if (v == null || v <= 0f) {
                    drawCircle(Color(0xFF2E2E2E), 1.5.dp.toPx(), Offset(x + w / 2f, size.height - 1.5.dp.toPx()))
                } else {
                    // Each bar starts a little after the one before it.
                    val t = ((grow * 1.4f) - i.toFloat() / count * 0.4f).coerceIn(0f, 1f)
                    val h = (v / max * size.height * t).coerceAtLeast(2.dp.toPx())
                    drawRoundRect(color, Offset(x, size.height - h), Size(w, h), CornerRadius(minOf(w / 2f, 3.dp.toPx())))
                }
            }
        }
        if (!month) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                logs.forEach { d ->
                    Text(
                        d.day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                        color = SheetFaint,
                        fontSize = ts(10f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Mood per day, as the same filled circles used everywhere else. */
@Composable
private fun MoodRow(logs: List<DayLog>, ink: Color, month: Boolean) {
    val known = logs.mapNotNull { it.mood }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 26.dp)) {
        Text("Mood", color = ink, fontSize = ts(20f), fontWeight = FontWeight.Light)
        Text(
            if (known.isEmpty()) "no answers yet" else "mostly ${MoodStore.LABELS[(known.average().toFloat() + 0.5f).toInt().coerceIn(1, 5) - 1].lowercase()}",
            color = SheetFaint,
            fontSize = ts(12f),
        )
        Spacer(Modifier.height(10.dp))
        if (month) {
            // Five rows of six, so a month still fits the width.
            logs.chunked(6).forEach { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                    week.forEach { d -> DayMood(d.mood, 14, ink) }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth()) {
                logs.forEach { d ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { DayMood(d.mood, 18, ink) }
                }
            }
        }
    }
}

@Composable
private fun DayMood(mood: Int?, sizeDp: Int, ink: Color) {
    if (mood != null) MoodPie(mood, size = sizeDp.dp, color = ink)
    else Canvas(Modifier.width(sizeDp.dp).height(sizeDp.dp)) {
        drawCircle(Color(0xFF2E2E2E), 1.5.dp.toPx())
    }
}
