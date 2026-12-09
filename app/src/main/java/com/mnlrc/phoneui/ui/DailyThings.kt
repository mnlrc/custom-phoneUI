package com.mnlrc.phoneui.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mnlrc.phoneui.data.FaceDownTracker
import com.mnlrc.phoneui.data.MoodEntry
import com.mnlrc.phoneui.data.MoodStore
import com.mnlrc.phoneui.data.formatDuration
import com.mnlrc.phoneui.data.toLocalTime
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Gray = Color(0xFF8A8A8A)

/**
 * Today's question on home: pick a mood (five circles, empty to full), then optionally write a word
 * or a sentence. [onWriting] tells home when the text field is in use, so it can make room.
 */
@Composable
fun MoodCard(
    store: MoodStore,
    day: LocalDate,
    onWriting: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    var mood by remember(day) { mutableIntStateOf(0) }
    var text by remember(day) { mutableStateOf("") }
    val focus = remember { FocusRequester() }

    fun save() {
        if (mood == 0) return
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onWriting(false)
        store.save(day, mood, text)
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(store.questionFor(day), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Light)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            for (level in 1..5) {
                val selected = level == mood
                val scale by animateFloatAsState(
                    if (selected) 1.22f else 1f,
                    spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
                    label = "moodScale",
                )
                val alpha by animateFloatAsState(if (mood == 0 || selected) 1f else 0.35f, tween(180), label = "moodAlpha")
                MoodPie(
                    level,
                    size = 30.dp,
                    modifier = Modifier
                        .graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }
                        .clickable(interactionSource = null, indication = null) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            mood = level
                        },
                )
            }
        }
        // The label of the picked mood, then a place to write.
        AnimatedVisibility(mood > 0, enter = fadeIn(tween(250)) + expandVertically(), exit = fadeOut()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(8.dp))
                Text(MoodStore.LABELS[(mood - 1).coerceAtLeast(0)], color = Gray, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                BasicTextField(
                    value = text,
                    onValueChange = { if (it.length <= 280) text = it },
                    textStyle = TextStyle(color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    maxLines = 3,
                    decorationBox = { inner ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .background(Color(0xFF141414), RoundedCornerShape(14.dp))
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            if (text.isEmpty()) Text("A word or a sentence…", color = Color(0xFF5A5A5A), fontSize = 17.sp)
                            inner()
                        }
                    },
                    modifier = Modifier
                        .padding(horizontal = 40.dp)
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .focusRequester(focus)
                        .onFocusChanged { onWriting(it.isFocused) },
                )
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = { save() }) { Text("Save", color = Color.White, fontSize = 16.sp) }
            }
        }
        if (mood == 0) {
            Text(
                "not today",
                color = Color(0xFF4A4A4A),
                fontSize = 12.sp,
                modifier = Modifier
                    .padding(top = 10.dp)
                    .clickable(interactionSource = null, indication = null) { store.skip(day) }
                    .padding(6.dp),
            )
        }
    }
}

/** Today's face-down time, the sessions, and the last 7 days as small bars. */
@Composable
fun FaceDownDialog(today: LocalDate, onDismiss: () -> Unit) {
    val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()) }
    val sessions = remember(FaceDownTracker.version) { FaceDownTracker.sessionsOn(today) }
    val week = remember(FaceDownTracker.version) { (6 downTo 0).map { today.minusDays(it.toLong()) }.map { it to FaceDownTracker.totalOn(it) } }
    val max = (week.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(60 * 60_000L)
    val screenOff = remember(FaceDownTracker.version) { FaceDownTracker.screenOffOn(today) }
    val wakes = remember(FaceDownTracker.version) { FaceDownTracker.wakesOn(today) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Screen off today: ${formatDuration(screenOff)}") },
        text = {
            Column {
                Text(
                    "Screen turned on $wakes time${if (wakes == 1) "" else "s"} today.",
                    fontSize = 15.sp,
                    color = Color.White,
                )
                Spacer(Modifier.height(14.dp))
                Text("Face down: ${formatDuration(week.last().second)}", fontSize = 17.sp, color = Color.White)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Counted when the phone lies flat with the screen down, from screen-off until it's picked up. Sessions under a minute are ignored.",
                    fontSize = 13.sp,
                    color = Gray,
                )
                Spacer(Modifier.height(16.dp))
                // Last 7 days.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.fillMaxWidth().height(90.dp),
                ) {
                    week.forEach { (day, total) ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            val target = (total.toFloat() / max).coerceIn(0.02f, 1f)
                            var grown by remember { mutableStateOf(false) }
                            LaunchedEffect(Unit) { delay(80); grown = true }
                            val h by animateFloatAsState(if (grown) target else 0f, spring(dampingRatio = 0.7f), label = "bar")
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height((62 * h).dp)
                                    .background(if (day == today) Color.White else Color(0xFF555555), RoundedCornerShape(3.dp)),
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(day.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault()), fontSize = 11.sp, color = Gray)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                if (sessions.isEmpty()) {
                    Text("No sessions yet today.", fontSize = 14.sp, color = Gray)
                } else {
                    sessions.takeLast(6).reversed().forEach {
                        Text(
                            "${it.start.toLocalTime().format(timeFmt)} – ${it.end.toLocalTime().format(timeFmt)}   ${formatDuration(it.millis)}",
                            fontSize = 14.sp,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** Past answers, newest first. Also lets you answer today's question before the evening. */
@Composable
fun MoodJournalDialog(store: MoodStore, today: LocalDate, onAnswerNow: () -> Unit, onDismiss: () -> Unit) {
    val entries = remember(store.version) { store.entries() }
    val dateFmt = remember { DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mood journal") },
        text = {
            Column {
                Text("Saved only on this phone.", fontSize = 13.sp, color = Gray)
                Spacer(Modifier.height(10.dp))
                if (entries.isEmpty()) {
                    Text("No answers yet. The question shows on home from ${MoodStore.ASK_FROM_HOUR}:00.", fontSize = 14.sp, color = Gray)
                }
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(entries, key = { it.date.toString() }) { e -> MoodEntryRow(e, dateFmt) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = if (store.entry(today) == null) {
            { TextButton(onClick = onAnswerNow) { Text("Answer today's") } }
        } else null,
    )
}

@Composable
fun MoodEntryRow(e: MoodEntry, dateFmt: DateTimeFormatter, showDate: Boolean = true) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        MoodPie(e.mood, size = 18.dp, color = Color.White, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                (if (showDate) e.date.format(dateFmt) + " · " else "") + MoodStore.LABELS[e.mood - 1],
                fontSize = 13.sp,
                color = Gray,
            )
            if (e.text.isNotBlank()) Text(e.text, fontSize = 16.sp, color = Color.White)
            if (e.question.isNotBlank() && e.text.isNotBlank()) Text(e.question, fontSize = 12.sp, color = Color(0xFF555555))
        }
    }
}
