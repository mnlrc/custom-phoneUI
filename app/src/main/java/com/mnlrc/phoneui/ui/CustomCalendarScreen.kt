package com.mnlrc.phoneui.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.composed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.animation.core.AnimationVector1D
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.Animatable
import com.mnlrc.phoneui.data.LocalLowPower
import com.mnlrc.phoneui.data.motion
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.mnlrc.phoneui.data.CalEvent
import com.mnlrc.phoneui.data.CalendarRepository
import com.mnlrc.phoneui.data.FaceDownTracker
import com.mnlrc.phoneui.data.MoodStore
import com.mnlrc.phoneui.data.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs

private val Dim = Color(0xFF8A8A8A)
private val Faint = Color(0xFF3A3A3A)

/**
 * Minimal black-and-white calendar built from the phone's calendar data.
 * Month grid on top (swipe up/down or use the arrows to change month, tap the title for today),
 * the selected day's events below, then what's coming next.
 */
@Composable
fun CustomCalendarScreen(
    resumes: Int,
    onOpenEvent: (CalEvent, Rect?) -> Unit,
    onNewEvent: (LocalDate) -> Unit,
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED)
    }
    var askedOnce by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        askedOnce = true
    }
    // Permission may be granted or revoked from Settings while we're away.
    LaunchedEffect(resumes) {
        granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
    }

    val shimmerOn = !com.mnlrc.phoneui.data.LocalLowPower.current && com.mnlrc.phoneui.data.UiSettings.calShimmer
    PageAmbient(
        sky = com.mnlrc.phoneui.data.UiSettings.calSky,
        ripples = com.mnlrc.phoneui.data.UiSettings.calRipples,
        modifier = Modifier.fillMaxSize(),
    ) {
    Box(Modifier.fillMaxSize().systemBarsPadding().shimmer(shimmerOn, Color.White)) {
        if (granted) {
            CalendarContent(resumes, onOpenEvent, onNewEvent)
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("Your calendar", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Light)
                Text(
                    "phone-UI shows the events from Samsung Calendar here.\nIt only reads them; nothing leaves your phone.",
                    color = Dim,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
                TextButton(onClick = {
                    if (askedOnce) {
                        // Android stops showing the prompt after a refusal: send the user to App info.
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    } else {
                        request.launch(Manifest.permission.READ_CALENDAR)
                    }
                }) {
                    Text(if (askedOnce) "Open settings" else "Allow access", color = Color.White, fontSize = 18.sp)
                }
            }
        }
    }
}
    }

@Composable
private fun CalendarContent(
    resumes: Int,
    onOpenEvent: (CalEvent, Rect?) -> Unit,
    onNewEvent: (LocalDate) -> Unit,
) {
    val context = LocalContext.current
    val repo = remember { CalendarRepository(context) }
    val moods = remember { MoodStore.get(context) }
    val zone = remember { ZoneId.systemDefault() }
    val firstDay = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }

    // "Today" rolls over at midnight and is rechecked on every return to the launcher.
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(resumes) {
        while (true) {
            today = LocalDate.now()
            val untilMidnight = java.time.Duration.between(LocalDateTime.now(), today.plusDays(1).atStartOfDay()).toMillis()
            delay(untilMidnight + 500)
        }
    }

    var month by remember { mutableStateOf(YearMonth.now()) }
    var selected by remember { mutableStateOf(LocalDate.now()) }

    // Reload when the calendar data changes (e.g. an event added in Samsung Calendar).
    var changes by remember { mutableIntStateOf(0) }
    DisposableEffect(repo) {
        val stop = repo.watch { changes++ }
        onDispose { stop() }
    }

    val gridStart = month.atDay(1).with(TemporalAdjusters.previousOrSame(firstDay))
    val loadStart = minOf(gridStart, selected)
    val loadEnd = maxOf(gridStart.plusDays(42), selected.plusDays(31))
    val events by produceState(initialValue = emptyList<CalEvent>(), loadStart, loadEnd, changes, resumes) {
        value = withContext(Dispatchers.IO) {
            repo.instances(
                loadStart.atStartOfDay(zone).toInstant().toEpochMilli(),
                loadEnd.atStartOfDay(zone).toInstant().toEpochMilli(),
            )
        }
    }
    val byDay = remember(events) {
        val map = HashMap<LocalDate, MutableList<CalEvent>>()
        events.forEach { e -> e.days(zone).forEach { d -> map.getOrPut(d) { ArrayList() } += e } }
        map
    }

    fun changeMonth(delta: Long) {
        month = month.plusMonths(delta)
        selected = if (month == YearMonth.from(today)) today else month.atDay(1)
    }

    val low = LocalLowPower.current
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        // Header: month title (tap = today), arrows, new event.
        Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(
                targetState = month,
                transitionSpec = {
                    if (low) EnterTransition.None togetherWith ExitTransition.None
                    else (fadeIn(tween(220)) togetherWith fadeOut(tween(120)))
                },
                label = "title",
                modifier = Modifier.weight(1f),
            ) { m ->
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.clickable(interactionSource = null, indication = null) {
                        month = YearMonth.from(today)
                        selected = today
                    },
                ) {
                    Text(
                        m.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()).replaceFirstChar { it.titlecase() },
                        color = Color.White,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Light,
                    )
                    if (m.year != today.year) {
                        Text("  ${m.year}", color = Dim, fontSize = 18.sp, modifier = Modifier.padding(bottom = 4.dp))
                    }
                }
            }
            HeaderButton("‹") { changeMonth(-1) }
            HeaderButton("›") { changeMonth(1) }
            HeaderButton("+") { onNewEvent(selected) }
        }

        // Weekday initials, starting on the locale's first day of the week.
        Row(Modifier.fillMaxWidth()) {
            for (i in 0 until 7) {
                val dow = firstDay.plus(i.toLong())
                Text(
                    dow.getDisplayName(TextStyle.NARROW_STANDALONE, Locale.getDefault()),
                    color = if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) Color(0xFF5A5A5A) else Dim,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        // Month grid. Swipe up/down to change month (left/right belongs to the pages).
        var dragTotal by remember { mutableStateOf(0f) }
        AnimatedContent(
            targetState = month,
            transitionSpec = {
                if (low) return@AnimatedContent EnterTransition.None togetherWith ExitTransition.None
                val forward = targetState > initialState
                val enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { h -> if (forward) h / 5 else -h / 5 } +
                    fadeIn(tween(260))
                val exit = slideOutVertically(tween(200)) { h -> if (forward) -h / 6 else h / 6 } + fadeOut(tween(160))
                enter togetherWith exit
            },
            label = "grid",
            modifier = Modifier.pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onVerticalDrag = { change, dy -> change.consume(); dragTotal += dy },
                    onDragEnd = {
                        if (abs(dragTotal) > 60.dp.toPx()) changeMonth(if (dragTotal < 0) 1 else -1)
                    },
                )
            },
        ) { m ->
            MonthGrid(
                month = m,
                firstDay = firstDay,
                today = today,
                selected = selected,
                hasEvents = { byDay[it]?.size ?: 0 },
                onSelect = { d ->
                    selected = d
                    if (YearMonth.from(d) != month) month = YearMonth.from(d)
                },
            )
        }

        Spacer(Modifier.height(18.dp))

        // Agenda: the selected day, then what's next. Computed per shown day, so the outgoing
        // and incoming lists stay consistent while they cross-fade.
        fun dayEventsOf(day: LocalDate) = byDay[day].orEmpty().sortedWith(compareBy({ !it.allDay }, { it.begin }))
        fun upcomingAfter(day: LocalDate): List<CalEvent> {
            val seen = HashSet<Pair<Long, Long>>()
            return events.filter { e ->
                val first = e.days(zone).first()
                first.isAfter(day) && !first.isAfter(day.plusDays(30)) && seen.add(e.eventId to e.begin)
            }.take(6)
        }

        AnimatedContent(
            targetState = selected,
            transitionSpec = {
                if (low) EnterTransition.None togetherWith ExitTransition.None
                else fadeIn(tween(200)) togetherWith fadeOut(tween(120))
            },
            label = "agenda",
            modifier = Modifier.weight(1f),
        ) { day ->
            val dayEvents = remember(events, day) { dayEventsOf(day) }
            // Your own traces of that day: the mood you logged and the time the phone lay face down.
            val mood = remember(day, moods.version) { moods.entry(day) }
            val faceDown = remember(day, FaceDownTracker.version) { if (day.isAfter(today)) 0L else FaceDownTracker.totalOn(day) }
            val screenOff = remember(day, FaceDownTracker.version) { if (day.isAfter(today)) 0L else FaceDownTracker.screenOffOn(day) }
            val upcoming = remember(events, day) { upcomingAfter(day) }
            val listState = rememberLazyListState()
            val jelly = rememberJelly(listState)
            // Rows rise in one after another when a day is shown, once each (not again on scroll).
            val appeared = remember(day) { HashSet<Int>() }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.nestedScroll(jelly.connection),
            ) {
                // Row numbers for the elastic effect; counted afresh every time the list is built.
                var row = 0
                item { SectionTitle(dayLabel(day, today)) }
                if (dayEvents.isEmpty()) {
                    item { Text("Nothing planned", color = Dim, fontSize = 15.sp, modifier = Modifier.padding(vertical = 10.dp)) }
                }
                val dayBase = row
                row += dayEvents.size
                itemsIndexed(dayEvents, key = { _, it -> "d${it.eventId}-${it.begin}" }) { i, e ->
                    Box(Modifier.elastic(jelly, listState, dayBase + i, appeared)) { EventRow(e, day, zone, onOpenEvent) }
                }
                if (mood != null || faceDown >= 60_000L || screenOff >= 60_000L) {
                    item { Spacer(Modifier.height(14.dp)); SectionTitle("Your day") }
                    if (screenOff >= 60_000L) {
                        item {
                            Text(
                                "Screen off ${formatDuration(screenOff)}",
                                color = Color.White,
                                fontSize = 16.sp,
                                modifier = Modifier.padding(start = 30.dp, top = 8.dp, bottom = 4.dp),
                            )
                        }
                    }
                    mood?.let { m -> item { MoodEntryRow(m, DateTimeFormatter.ISO_DATE, showDate = false) } }
                    if (faceDown >= 60_000L) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                                FaceDownGlyph(size = 18.dp, color = Color.White)
                                Spacer(Modifier.width(12.dp))
                                Text("Face down ${formatDuration(faceDown)}", color = Color.White, fontSize = 16.sp)
                            }
                        }
                    }
                }
                if (upcoming.isNotEmpty()) {
                    item { Spacer(Modifier.height(14.dp)); SectionTitle("Coming up") }
                    val upBase = row
                    row += upcoming.size
                    itemsIndexed(upcoming, key = { _, it -> "u${it.eventId}-${it.begin}" }) { i, e ->
                        Box(Modifier.elastic(jelly, listState, upBase + i, appeared)) { EventRow(e, null, zone, onOpenEvent, showDate = true) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderButton(label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.85f else 1f, motion(spring(dampingRatio = 0.5f)), label = "hdrBtn")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Text(label, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Light)
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    firstDay: DayOfWeek,
    today: LocalDate,
    selected: LocalDate,
    hasEvents: (LocalDate) -> Int,
    onSelect: (LocalDate) -> Unit,
) {
    val start = month.atDay(1).with(TemporalAdjusters.previousOrSame(firstDay))
    Column {
        for (week in 0 until 6) {
            Row(Modifier.fillMaxWidth()) {
                for (dow in 0 until 7) {
                    val date = start.plusDays((week * 7 + dow).toLong())
                    DayCell(
                        date = date,
                        inMonth = YearMonth.from(date) == month,
                        isToday = date == today,
                        isSelected = date == selected,
                        events = hasEvents(date),
                        onClick = { onSelect(date) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    inMonth: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    events: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The selection ring pops in with a little spring.
    val ring by animateFloatAsState(
        if (isSelected && !isToday) 1f else 0f,
        motion(spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)),
        label = "ring",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(46.dp)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
    ) {
        if (isToday) {
            Box(Modifier.size(34.dp).background(Color.White, CircleShape))
        }
        if (ring > 0.01f) {
            Box(
                Modifier
                    .size(34.dp)
                    .graphicsLayer { scaleX = ring; scaleY = ring; alpha = ring.coerceIn(0f, 1f) }
                    .border(1.dp, Color.White, CircleShape),
            )
        }
        Text(
            date.dayOfMonth.toString(),
            color = when {
                isToday -> Color.Black
                !inMonth -> Faint
                else -> Color.White
            },
            fontSize = 15.sp,
            fontWeight = if (isToday) FontWeight.Medium else FontWeight.Light,
        )
        if (events > 0) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 1.dp),
            ) {
                repeat(minOf(events, 3)) {
                    Box(Modifier.size(4.dp).background(if (inMonth) Color.White else Faint, CircleShape))
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        color = Dim,
        fontSize = 12.sp,
        letterSpacing = 1.5.sp,
        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
    )
}

@Composable
private fun EventRow(
    e: CalEvent,
    day: LocalDate?,
    zone: ZoneId,
    onOpen: (CalEvent, Rect?) -> Unit,
    showDate: Boolean = false,
) {
    val context = LocalContext.current
    val is24 = com.mnlrc.phoneui.data.UiSettings.clock24
    val timeFmt = remember(is24) { DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", Locale.getDefault()) }
    val dateFmt = remember { DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()) }
    val start = Instant.ofEpochMilli(e.begin).atZone(zone)
    val end = Instant.ofEpochMilli(e.end).atZone(zone)

    val whenLines: Pair<String, String?> = when {
        showDate -> e.days(zone).first().format(dateFmt) to (if (e.allDay) null else start.format(timeFmt))
        e.allDay -> "All day" to null
        // Multi-day timed event: show where this day sits in it.
        day != null && start.toLocalDate() != day && end.toLocalDate() != day -> "All day" to null
        day != null && start.toLocalDate() != day -> "until" to end.format(timeFmt)
        else -> start.format(timeFmt) to end.format(timeFmt)
    }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.95f else 1f,
        motion(spring(dampingRatio = 0.38f, stiffness = Spring.StiffnessMediumLow)),
        label = "evScale",
    )
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords = it }
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (pressed) 0.7f else 1f }
            .clickable(interactionSource = interaction, indication = null) {
                onOpen(e, coords?.takeIf { it.isAttached }?.boundsInWindow()?.toRect())
            }
            .padding(vertical = 9.dp),
    ) {
        Column(Modifier.width(78.dp)) {
            Text(whenLines.first, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Light)
            whenLines.second?.let { Text(it, color = Dim, fontSize = 13.sp) }
        }
        // The calendar's own color, as a small accent.
        Box(Modifier.size(6.dp).background(Color(e.color).copy(alpha = 1f), CircleShape))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, color = Color.White, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            e.location?.let { Text(it, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

private fun dayLabel(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    today.minusDays(1) -> "Yesterday"
    else -> day.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()))
}

/**
 * Elastic agenda: scrolling kicks a springy offset, and each row follows it a little more than the
 * one above, so the gaps open as you scroll and settle back with a small wobble.
 */
private class Jelly(val offset: Animatable<Float, AnimationVector1D>, val connection: NestedScrollConnection, val enabled: Boolean)

@Composable
private fun rememberJelly(listState: LazyListState): Jelly {
    val low = LocalLowPower.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val connection = remember(low) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!low && available.y != 0f) {
                    scope.launch {
                        // The rows lag behind the finger, then spring back.
                        offset.snapTo((offset.value - available.y * 0.22f).coerceIn(-90f, 90f))
                        offset.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessLow))
                    }
                }
                return Offset.Zero
            }
        }
    }
    return remember(connection) { Jelly(offset, connection, !low) }
}

private fun Modifier.elastic(jelly: Jelly, listState: LazyListState, row: Int, appeared: HashSet<Int>): Modifier = composed {
    val first = remember { !appeared.contains(row) }
    val rise = remember { Animatable(if (first && jelly.enabled) 0f else 1f) }
    LaunchedEffect(Unit) {
        appeared.add(row)
        if (rise.value < 1f) {
            delay(40L * row.coerceAtMost(8))
            rise.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow))
        }
    }
    graphicsLayer {
        // Rows further down the visible list trail more.
        val depth = (row - listState.firstVisibleItemIndex + 2).coerceIn(0, 10) * 0.16f
        val r = rise.value
        translationY = jelly.offset.value * depth + (1f - r) * 28.dp.toPx()
        alpha = r.coerceIn(0f, 1f)
    }
}
