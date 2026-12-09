package com.mnlrc.phoneui.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mnlrc.phoneui.data.LocalLowPower
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val Idle = Color(0xFF6A6A6A)
private val LetterStyle = TextStyle(fontSize = 11.sp)

/**
 * A strip of letters on the right edge. Slide a finger along it: the list jumps to that letter,
 * the letters around the finger swell like a lens, and the chosen letter shows large beside it.
 *
 * Built to cost nothing while idle and very little while sliding: the letters are measured once
 * and painted by a single Canvas, and the finger position, lens strength and highlighted letter
 * are only read while drawing, so sliding redraws the strip without recomposing or re-measuring
 * anything. It is not shown at all while the keyboard is up.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LetterScrubber(letters: List<Char>, onLetter: (Char) -> Unit, modifier: Modifier = Modifier) {
    if (letters.size < 2 || WindowInsets.isImeVisible) return
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestLetters by rememberUpdatedState(letters)
    val latestOnLetter by rememberUpdatedState(onLetter)
    val latestLow by rememberUpdatedState(LocalLowPower.current)

    // Read only while drawing or placing (never during composition).
    var fingerY by remember { mutableFloatStateOf(0f) }
    var currentIndex by remember { mutableIntStateOf(-1) }
    // 0 = resting, 1 = finger on the strip. Drives the lens and the big letter.
    val strength = remember { Animatable(0f) }
    // The letter in the bubble; kept after release so it can fade out with its letter.
    var bubbleLetter by remember { mutableStateOf(' ') }

    val measurer = rememberTextMeasurer()
    val measured = remember(letters, measurer) { letters.map { measurer.measure(it.toString(), LetterStyle) } }

    fun pick(y: Float, height: Float) {
        val list = latestLetters
        val n = list.size
        if (n == 0 || height <= 0f) return
        fingerY = y.coerceIn(0f, height)
        val i = ((fingerY / height) * n).toInt().coerceIn(0, n - 1)
        if (i != currentIndex) {
            currentIndex = i
            bubbleLetter = list[i]
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            latestOnLetter(list[i])
        }
    }

    fun animateTo(target: Float) = scope.launch {
        if (latestLow) strength.snapTo(target)
        else strength.animateTo(target, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow))
    }

    // Wide enough for the big letter, but only the strip itself catches touches.
    Box(modifier.width(132.dp).fillMaxHeight()) {
        val bubble = 64.dp
        val stripPad = 8.dp

        // The chosen letter, large, following the finger.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset {
                    val half = (bubble / 2).roundToPx()
                    IntOffset(0, (stripPad.toPx() + fingerY).roundToInt() - half)
                }
                .size(bubble)
                .graphicsLayer {
                    val s = strength.value
                    alpha = s.coerceIn(0f, 1f)
                    scaleX = 0.4f + 0.6f * s
                    scaleY = 0.4f + 0.6f * s
                    translationX = (1f - s) * 40.dp.toPx()
                }
                .background(Color(0xFF161616), CircleShape),
        ) {
            Text(bubbleLetter.toString(), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Light)
        }

        Canvas(
            Modifier
                .align(Alignment.CenterEnd)
                .width(30.dp)
                .fillMaxHeight()
                .padding(vertical = stripPad)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        animateTo(1f)
                        pick(down.position.y, size.height.toFloat())
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            pick(change.position.y, size.height.toFloat())
                        }
                        animateTo(0f)
                        currentIndex = -1
                    }
                },
        ) {
            val n = measured.size
            val slot = size.height / n
            val s0 = strength.value
            val pos = fingerY / slot - 0.5f
            val lean = 26.dp.toPx()
            val highlighted = currentIndex
            for (i in 0 until n) {
                val layout = measured[i]
                val cx = size.width / 2f
                val cy = (i + 0.5f) * slot
                // Lens: letters near the finger grow and lean out to the left.
                val f = if (s0 <= 0f) 0f else ((1f - abs(i - pos) / 3.2f).coerceAtLeast(0f)).let { it * it } * s0
                val sc = 1f + 1.1f * f
                val pivot = Offset(cx - lean * f, cy)
                scale(sc, pivot) {
                    drawText(
                        layout,
                        color = if (i == highlighted) Color.White else Idle,
                        topLeft = Offset(pivot.x - layout.size.width / 2f, cy - layout.size.height / 2f),
                    )
                }
            }
        }
    }
}

/** The index letter of an app: A–Z, or # for anything else. */
fun indexLetter(searchKey: String): Char {
    val c = searchKey.firstOrNull()?.uppercaseChar() ?: return '#'
    return if (c in 'A'..'Z') c else '#'
}
