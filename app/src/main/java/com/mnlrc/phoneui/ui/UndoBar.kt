package com.mnlrc.phoneui.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mnlrc.phoneui.data.LocalInk
import kotlinx.coroutines.delay

/** The last change that can still be taken back (for a few seconds). */
object Undo {
    class Pending(val text: String, val undo: () -> Unit)

    var pending by mutableStateOf<Pending?>(null)
        private set

    fun offer(text: String, undo: () -> Unit) { pending = Pending(text, undo) }
    fun clear() { pending = null }
}

/** "Removed WhatsApp · Undo", at the bottom for five seconds. */
@Composable
fun UndoBar(modifier: Modifier = Modifier) {
    val p = Undo.pending
    // Keeps showing the last text while it fades out.
    var shown by remember { mutableStateOf<Undo.Pending?>(null) }
    if (p != null) shown = p
    LaunchedEffect(p) {
        if (p != null) {
            delay(5000)
            if (Undo.pending === p) Undo.clear()
        }
    }
    AnimatedVisibility(
        visible = p != null,
        enter = fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 2 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(220)) { it / 2 },
        modifier = modifier,
    ) {
        val s = shown ?: return@AnimatedVisibility
        Row(
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .background(Color(0xFF141414), RoundedCornerShape(20.dp))
                .padding(start = 18.dp, end = 6.dp),
        ) {
            Text(s.text, color = Color(0xFF9A9A9A), fontSize = 14.sp)
            Text(
                "Undo",
                color = LocalInk.current,
                fontSize = 14.sp,
                modifier = Modifier
                    .clickable(interactionSource = null, indication = null) {
                        s.undo()
                        Undo.clear()
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}
