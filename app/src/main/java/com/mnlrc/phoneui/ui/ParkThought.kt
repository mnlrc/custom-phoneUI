package com.mnlrc.phoneui.ui

import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.activity.compose.BackHandler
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
    var text by remember { mutableStateOf(TextFieldValue("")) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun startWriting(from: String) {
        text = TextFieldValue(from, TextRange(from.length))
        writing = true
        onWriting(true)
    }

    fun stopWriting(save: Boolean) {
        // Saving an empty line removes the parked thought.
        if (save) DeepNight.park(text.text)
        keyboard?.hide()
        writing = false
        onWriting(false)
    }

    // Back leaves the prompt without saving.
    BackHandler(enabled = writing) { stopWriting(save = false) }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 36.dp)) {
        when {
            writing -> {
                LaunchedEffect(Unit) { focus.requestFocus() }
                BasicTextField(
                    value = text,
                    onValueChange = { text = if (it.text.length <= 140) it else it.copy(text = it.text.take(140)) },
                    textStyle = TextStyle(color = ink, fontSize = 20.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center),
                    cursorBrush = SolidColor(ink),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { stopWriting(save = true) }),
                    modifier = Modifier.widthIn(max = 300.dp).focusRequester(focus),
                )
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Text(
                        "cancel",
                        color = soft,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clickable(interactionSource = null, indication = null) { stopWriting(save = false) }
                            .padding(8.dp),
                    )
                    Text(
                        "park it",
                        color = ink,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clickable(interactionSource = null, indication = null) { stopWriting(save = true) }
                            .padding(8.dp),
                    )
                }
            }
            parked != null -> {
                // Tap to change it (or empty it to remove it).
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable(interactionSource = null, indication = null) { startWriting(parked) }
                        .padding(12.dp),
                ) {
                    Text(parked, color = soft, fontSize = 18.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
                    Text(
                        "parked until morning · tap to edit",
                        color = soft.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            else -> {
                Text(
                    "something on your mind?\npark it for the morning",
                    color = soft,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clickable(interactionSource = null, indication = null) { startWriting("") }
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
