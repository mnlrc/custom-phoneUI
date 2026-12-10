package com.mnlrc.phoneui.ui

import android.Manifest
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Rect
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.mnlrc.phoneui.data.CalEvent
import com.mnlrc.phoneui.data.CalendarRepository
import com.mnlrc.phoneui.data.UnderClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * One quiet, tappable line under the date: the next alarm (opens the clock app) or the next
 * calendar event (opens it in the calendar app). Shows nothing when there is none.
 *
 * [tick] changes every minute and whenever home comes back, so the line stays current.
 */
@Composable
fun UnderClockLine(
    mode: UnderClock,
    tick: Any,
    onAlarmClick: (Rect?) -> Unit,
    onEventClick: (CalEvent, Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (mode == UnderClock.NONE) return
    val context = LocalContext.current
    val is24 = com.mnlrc.phoneui.data.UiSettings.clock24
    val timeFmt = remember(is24) { DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", Locale.getDefault()) }
    val dayFmt = remember { DateTimeFormatter.ofPattern("EEE", Locale.getDefault()) }
    val zone = ZoneId.systemDefault()

    // The alarm changes outside the app; listen for it.
    var alarmChanges by remember { mutableIntStateOf(0) }
    if (mode == UnderClock.ALARM) {
        DisposableEffect(Unit) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) { alarmChanges++ }
            }
            ContextCompat.registerReceiver(
                context, receiver,
                IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            onDispose { context.unregisterReceiver(receiver) }
        }
    }

    // Calendar edits (from any app) refresh the line right away.
    var calendarChanges by remember { mutableIntStateOf(0) }
    if (mode == UnderClock.EVENT) {
        DisposableEffect(Unit) {
            val unwatch = CalendarRepository(context).watch { calendarChanges++ }
            onDispose { unwatch() }
        }
    }

    val nextEvent by produceState<CalEvent?>(null, mode, tick, calendarChanges) {
        value = if (mode != UnderClock.EVENT) null else withContext(Dispatchers.IO) { nextEvent(context) }
    }
    val alarmAt = remember(mode, tick, alarmChanges) {
        if (mode != UnderClock.ALARM) null
        else context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime
    }

    fun whenLabel(millis: Long, allDay: Boolean = false): String {
        val at = Instant.ofEpochMilli(millis).atZone(if (allDay) ZoneId.of("UTC") else zone)
        val today = LocalDate.now(zone)
        val day = when (at.toLocalDate()) {
            today -> if (allDay) "Today" else null
            today.plusDays(1) -> "Tomorrow"
            else -> at.format(dayFmt)
        }
        return listOfNotNull(day, if (allDay) null else at.format(timeFmt)).joinToString(" ")
    }

    val text: String? = when (mode) {
        // Say so when there's no alarm, instead of leaving the line empty (tap still opens the clock).
        UnderClock.ALARM -> alarmAt?.let { "Alarm  ${whenLabel(it)}" } ?: "No alarm"
        UnderClock.EVENT -> nextEvent?.let { "${whenLabel(it.begin, it.allDay)}  ·  ${it.title.ifBlank { "Event" }}" }
        UnderClock.NONE -> null
    }

    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    AnimatedContent(
        targetState = text,
        transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
        label = "underClock",
        modifier = modifier,
    ) { line ->
        if (line != null) {
            Text(
                line,
                color = if (com.mnlrc.phoneui.data.LocalNight.current) com.mnlrc.phoneui.data.LocalNightTint.current.soft else Color(0xFF8A8A8A),
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = 280.dp)
                    .onGloballyPositioned { coords = it }
                    .clickable(interactionSource = null, indication = null) {
                        val bounds = coords?.takeIf { it.isAttached }?.boundsInWindow()?.toRect()
                        when (mode) {
                            UnderClock.ALARM -> onAlarmClick(bounds)
                            UnderClock.EVENT -> nextEvent?.let { onEventClick(it, bounds) }
                            UnderClock.NONE -> Unit
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * The next event: the first timed event that hasn't started yet, or an all-day event on a later
 * day if that comes first. An event already in progress and today's all-day events (holidays,
 * birthdays…) don't count as "next". Looks up to 60 days ahead.
 */
private fun nextEvent(context: Context): CalEvent? {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return null
    val now = System.currentTimeMillis()
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val events = runCatching { CalendarRepository(context).instances(now - 86_400_000L, now + 60 * 86_400_000L) }.getOrDefault(emptyList())
    return events
        .mapNotNull { e ->
            if (e.allDay) {
                // All-day events are stored in UTC: compare them as dates.
                val day = Instant.ofEpochMilli(e.begin).atZone(ZoneId.of("UTC")).toLocalDate()
                if (day.isAfter(today)) e to day.atStartOfDay(zone).toInstant().toEpochMilli() else null
            } else {
                if (e.begin >= now) e to e.begin else null
            }
        }
        // Same start: timed events before all-day ones.
        .minWithOrNull(compareBy<Pair<CalEvent, Long>> { it.second }.thenBy { it.first.allDay })
        ?.first
}
