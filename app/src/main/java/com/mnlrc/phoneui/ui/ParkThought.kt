package com.mnlrc.phoneui.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mnlrc.phoneui.data.DeepNight
import com.mnlrc.phoneui.data.LocalInk
import com.mnlrc.phoneui.data.LocalNightTint

/**
 * Deep night's small ritual: "park a thought". Whatever keeps you awake goes into one line; it
 * waits on home until the morning, then you tap it away.
 */
@Composable
fun ParkThought(onWriting: (Boolean) -> Unit) {
    val ink = LocalInk.current
    val soft = LocalNightTint.current.soft
    val parked = remember(DeepNight.version) { DeepNight.parked() }
    var writing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 36.dp)) {
        when {
            writing -> {
                LaunchedEffect(Unit) { focus.requestFocus() }
                BasicTextField(
                    value = text,
                    onValueChange = { text = it.take(140) },
                    textStyle = TextStyle(color = ink, fontSize = 20.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center),
                    cursorBrush = SolidColor(ink),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (text.isNotBlank()) DeepNight.park(text)
                        writing = false; onWriting(false)
                    }),
                    modifier = Modifier.widthIn(max = 300.dp).focusRequester(focus),
                )
                Text("parked until morning once you press done", color = soft, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
            }
            parked != null -> {
                Text(parked, color = soft, fontSize = 18.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
                Text(
                    "parked · it'll be here in the morning",
                    color = soft.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            else -> {
                Text(
                    "something on your mind?\npark it for the morning",
                    color = soft,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clickable(interactionSource = null, indication = null) {
                            text = ""; writing = true; onWriting(true)
                        }
                        .padding(12.dp),
                )
            }
        }
    }
}

/** In the morning: last night's parked thought, until tapped away. */
@Composable
fun MorningThought(text: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .padding(horizontal = 36.dp)
            .clickable(interactionSource = null, indication = null) { DeepNight.clearParked() }
            .padding(12.dp),
    ) {
        Text("FROM LAST NIGHT", color = SheetFaint, fontSize = 11.sp, letterSpacing = 2.4.sp)
        Text(
            text,
            color = LocalInk.current,
            fontSize = 20.sp,
            fontWeight = FontWeight.Light,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text("tap when done", color = SheetFaint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
    }
}
