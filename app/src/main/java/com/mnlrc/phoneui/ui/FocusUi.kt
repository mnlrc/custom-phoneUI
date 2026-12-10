package com.mnlrc.phoneui.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mnlrc.phoneui.data.Focus
import com.mnlrc.phoneui.data.LocalInk
import com.mnlrc.phoneui.data.gentleBuzz
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Choose how long to focus: 25 / 50 / 90 min, a custom time, or no limit. */
@Composable
fun FocusDialog(onStart: (minutes: Int?) -> Unit, onDismiss: () -> Unit) {
    val ink = LocalInk.current
    // -1 = no limit.
    var minutes by remember { mutableIntStateOf(25) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(max = 330.dp)
                .background(Color(0xFF0E0E0E), RoundedCornerShape(24.dp))
                .padding(vertical = 24.dp, horizontal = 20.dp),
        ) {
            Text("Focus", color = ink, fontSize = 30.sp, fontWeight = FontWeight.Thin)
            Text(
                "home keeps only its first apps, the app list rests,\nother apps need a hold to open",
                color = Color(0xFF6A6A6A),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp, bottom = 16.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                listOf(25, 50, 90).forEach { m -> Option("$m min", minutes == m) { minutes = m } }
                Option("No limit", minutes == -1) { minutes = -1 }
            }
            Spacer(Modifier.height(12.dp))
            // Custom time: ‹ 35 min ›
            Row(verticalAlignment = Alignment.CenterVertically) {
                val custom = if (minutes > 0) minutes else 25
                Text(
                    "‹",
                    color = Color(0xFF8A8A8A),
                    fontSize = 24.sp,
                    modifier = Modifier
                        .clickable(interactionSource = null, indication = null) { minutes = (custom - 5).coerceAtLeast(5) }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Text(
                    if (minutes > 0) "$minutes min" else "—",
                    color = if (minutes > 0) ink else Color(0xFF555555),
                    fontSize = 18.sp,
                    modifier = Modifier.width(90.dp),
                    textAlign = TextAlign.Center,
                )
                Text(
                    "›",
                    color = Color(0xFF8A8A8A),
                    fontSize = 24.sp,
                    modifier = Modifier
                        .clickable(interactionSource = null, indication = null) { minutes = (custom + 5).coerceAtMost(240) }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "Start",
                color = ink,
                fontSize = 20.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier
                    .clickable(interactionSource = null, indication = null) { onStart(minutes.takeIf { it > 0 }) }
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun Option(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (on) LocalInk.current else Color(0xFF5E5E5E),
        fontSize = 14.sp,
        modifier = Modifier
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(vertical = 6.dp),
    )
}

/**
 * Under the clock during a focus session: the time left with a thin line running down (or the
 * time so far, without a limit), and "hold to end focus": a line fills while held, then it ends.
 */
@Composable
fun FocusBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ink = LocalInk.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Focus.startedAt) {
        while (true) {
            now = System.currentTimeMillis()
            if (Focus.expireIfDone(context)) { gentleBuzz(context); break }
            delay(15_000)
        }
    }
    val timed = Focus.until != Focus.NO_LIMIT
    val text = if (timed) {
        val left = ((Focus.until - now) / 60_000L + 1).coerceAtLeast(1)
        "focus · $left min left"
    } else {
        "focus · ${((now - Focus.startedAt) / 60_000L)} min"
    }
    val progress = if (timed) ((Focus.until - now).toFloat() / (Focus.until - Focus.startedAt)).coerceIn(0f, 1f) else 1f
    val hold = remember { Animatable(0f) }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.padding(top = 12.dp)) {
        Text(text, color = ink.copy(alpha = 0.8f), fontSize = 15.sp, fontWeight = FontWeight.Light)
        Canvas(Modifier.width(120.dp).height(6.dp)) {
            val y = size.height / 2
            drawLine(ink.copy(alpha = 0.12f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            drawLine(ink.copy(alpha = 0.6f), Offset(0f, y), Offset(size.width * progress, y), 1.5.dp.toPx(), StrokeCap.Round)
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        val job = scope.launch {
                            hold.animateTo(1f, tween(1200, easing = LinearEasing))
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            Focus.end(context)
                        }
                        waitForUpOrCancellation()
                        job.cancel()
                        scope.launch { hold.animateTo(0f, tween(250)) }
                    }
                }
                .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Text("hold to end focus", color = Color(0xFF6A6A6A), fontSize = 12.sp)
            Canvas(Modifier.width(90.dp).height(4.dp)) {
                val p = hold.value
                if (p > 0f) drawLine(ink, Offset(0f, size.height / 2), Offset(size.width * p, size.height / 2), 1.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}
