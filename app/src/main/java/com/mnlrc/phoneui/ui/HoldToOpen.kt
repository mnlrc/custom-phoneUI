package com.mnlrc.phoneui.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mnlrc.phoneui.data.LocalInk
import com.mnlrc.phoneui.data.LocalNightTint
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the night overlay is showing: an app waiting for a hold, or a short "not now" note. */
sealed interface NightGate {
    data class Hold(val label: String, val open: () -> Unit, val hint: String = "it's late · hold to open") : NightGate
    data class Blocked(val message: String) : NightGate
}

private const val HOLD_MS = 1400

/**
 * Deep night's pause. For [NightGate.Hold]: hold anywhere and a thin line fills; the app opens when
 * it's full, letting go early drains it. Back or a tap leaves. For [NightGate.Blocked]: a quiet
 * note that fades away by itself.
 */
@Composable
fun NightGateOverlay(gate: NightGate, onDismiss: () -> Unit) {
    val ink = LocalInk.current
    val soft = LocalNightTint.current.soft
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val fill = remember(gate) { Animatable(0f) }
    BackHandler(onBack = onDismiss)

    if (gate is NightGate.Blocked) {
        LaunchedEffect(gate) { delay(2200); onDismiss() }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.94f))
            .pointerInput(gate) {
                awaitEachGesture {
                    awaitFirstDown()
                    if (gate !is NightGate.Hold) {
                        waitForUpOrCancellation(); onDismiss(); return@awaitEachGesture
                    }
                    var job: Job? = scope.launch {
                        fill.animateTo(1f, tween((HOLD_MS * (1f - fill.value)).toInt(), easing = LinearEasing))
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDismiss()
                        gate.open()
                    }
                    val up = waitForUpOrCancellation()
                    if (fill.value < 1f) {
                        job?.cancel(); job = null
                        // A quick tap (barely started) leaves; a released hold just drains.
                        if (up != null && fill.value < 0.08f) onDismiss()
                        else scope.launch { fill.animateTo(0f, tween(250)) }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(36.dp)) {
            when (gate) {
                is NightGate.Hold -> {
                    Text(gate.label, color = ink, fontSize = 34.sp, fontWeight = FontWeight.Thin, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(22.dp))
                    Canvas(Modifier.width(160.dp).height(4.dp)) {
                        val y = size.height / 2f
                        drawLine(soft.copy(alpha = 0.5f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), StrokeCap.Round)
                        if (fill.value > 0f) {
                            drawLine(ink, Offset(0f, y), Offset(size.width * fill.value, y), 2.dp.toPx(), StrokeCap.Round)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(gate.hint, color = soft, fontSize = 13.sp)
                }
                is NightGate.Blocked -> {
                    Text(gate.message, color = soft, fontSize = 17.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
