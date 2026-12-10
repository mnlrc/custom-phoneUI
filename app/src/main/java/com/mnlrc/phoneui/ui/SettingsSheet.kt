package com.mnlrc.phoneui.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.ColumnScope
import com.mnlrc.phoneui.data.motion
import com.mnlrc.phoneui.data.LocalInk
import kotlin.math.abs
import com.mnlrc.phoneui.data.UiSettings
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.Canvas
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.mnlrc.phoneui.data.LocalLowPower
import kotlinx.coroutines.launch

/**
 * One line of settings. [closes] = leave the sheet before running [onClick] (it opens something
 * else); otherwise the value changes in place.
 */
sealed interface SettingRow

data class SettingItem(
    val title: String,
    val value: String?,
    val hint: String,
    val closes: Boolean = true,
    val onClick: () -> Unit,
) : SettingRow

/** A thin slider. [onChange] runs live while dragging; [onDone] when the finger lifts. */
data class SettingSlider(
    val title: String,
    val value: Float,
    val range: ClosedFloatingPointRange<Float>,
    val display: (Float) -> String,
    val onChange: (Float) -> Unit,
    val onDone: () -> Unit,
    /** Hidden sliders fold away (they belong to a setting that's off). */
    val visible: Boolean = true,
) : SettingRow

/** A few options side by side; the chosen one is lit. */
data class SettingChoice(
    val title: String,
    val options: List<String>,
    val selected: Int,
    val onSelect: (Int) -> Unit,
) : SettingRow

/** A value with ‹ › on each side (times, counts). */
data class SettingStepper(
    val title: String,
    val value: String,
    val onMinus: () -> Unit,
    val onPlus: () -> Unit,
) : SettingRow

/** [resetKeys]: the settings that "Reset to defaults" at the bottom of the page forgets. */
data class SettingSection(val name: String, val items: List<SettingRow>, val resetKeys: List<String> = emptyList())

/** Settings text follows the text-size setting (and is 20% smaller than the first versions). */
@Composable
fun ts(v: Float): TextUnit = (v * 0.8f * UiSettings.textScale).sp

val SheetFaint = Color(0xFF5E5E5E)
val SheetSoft = Color(0xFFB4B4B4)

/** What a [FullSheet]'s content can use: the opening progress and a way to close it. */
class SheetScope(
    val progress: () -> Float,
    /** Close the sheet, then run [then] (e.g. open something else). */
    val close: (then: () -> Unit) -> Unit,
    val rise: Float,
)

/**
 * A full-screen black page in the launcher's style: it fades in while its parts rise one after
 * another (see [Staggered]), scrolls when it doesn't fit, and closes with back or by pulling down
 * from the top. Used by the settings and the "Your days" dashboard.
 */
@Composable
fun FullSheet(
    onDismiss: () -> Unit,
    /** Pass a state kept by the caller to reopen the page where it was left. */
    scroll: ScrollState? = null,
    content: @Composable (SheetScope) -> Unit,
) {
    val low = LocalLowPower.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val pull = remember { Animatable(0f) }
    val density = LocalDensity.current
    val closeAt = with(density) { 110.dp.toPx() }
    val rise = with(density) { 56.dp.toPx() }
    val closing = remember { booleanArrayOf(false) }

    LaunchedEffect(Unit) {
        if (low) progress.snapTo(1f) else progress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }

    fun close(then: () -> Unit = {}) {
        if (closing[0]) return
        closing[0] = true
        scope.launch {
            if (low) progress.snapTo(0f) else progress.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
            onDismiss()
            then()
        }
    }

    val sheetScope = remember { SheetScope({ progress.value }, { then -> close(then) }, rise) }

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // No grey dim behind: the sheet itself fades the home screen out.
        (LocalView.current.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)

        // The page scrolls; once it is at the top, pulling further down drags the whole sheet
        // (and closes it past the threshold). Scrolling back up first takes back the pull.
        val scroll = scroll ?: rememberScrollState()
        val pullToClose = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (source != NestedScrollSource.UserInput || available.y >= 0f || pull.value <= 0f) return Offset.Zero
                    val take = maxOf(available.y, -pull.value)
                    scope.launch { pull.snapTo(pull.value + take) }
                    return Offset(0f, take)
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                    scope.launch { pull.snapTo(pull.value + available.y) }
                    return Offset(0f, available.y)
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    // Finger lifted: close if pulled far enough, otherwise settle back.
                    if (pull.value <= 0f) return Velocity.Zero
                    if (pull.value > closeAt) close()
                    else pull.animateTo(0f, spring(dampingRatio = 0.6f))
                    return available
                }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                .background(Color.Black)
                .nestedScroll(pullToClose),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .systemBarsPadding()
                    .padding(horizontal = 36.dp)
                    .graphicsLayer {
                        // Follows the finger at half speed and fades as it goes.
                        translationY = pull.value * 0.5f
                        alpha = 1f - (pull.value / (closeAt * 4f)).coerceIn(0f, 0.5f)
                    },
            ) {
                content(sheetScope)
            }
        }
    }
}

/**
 * The launcher's settings, in the home screen's style: black, thin type, centered rows that
 * cascade in. The first page lists the sections; each section opens on its own page ([page] is
 * its index, -1 for the list). Pull down from the top to close; back returns to the list first.
 */
@Composable
fun SettingsSheet(
    sections: List<SettingSection>,
    page: Int,
    onPage: (Int) -> Unit,
    onDismiss: () -> Unit,
    scroll: ScrollState,
) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
    }
    val ink = LocalInk.current
    val low = LocalLowPower.current
    val scope = rememberCoroutineScope()
    fun go(to: Int) {
        scope.launch { scroll.scrollTo(0) }
        onPage(to)
    }
    FullSheet(onDismiss, scroll) { sheet ->
        BackHandler(enabled = page >= 0) { go(-1) }
        val current = page.takeIf { it in sections.indices }
        AnimatedContent(
            targetState = current,
            transitionSpec = {
                val forward = (targetState ?: -1) > (initialState ?: -1)
                if (low) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                else (slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { w -> if (forward) w / 3 else -w / 3 } + fadeIn(tween(260))) togetherWith
                    (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { w -> if (forward) -w / 3 else w / 3 } + fadeOut(tween(180)))
            },
            contentAlignment = Alignment.TopCenter,
            label = "settingsPage",
        ) { shown ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                if (shown == null) {
                    // The list of sections.
                    val count = sections.size + 2
                    Spacer(Modifier.height(64.dp))
                    Staggered(sheet.progress, 0, count, sheet.rise) {
                        Text("Settings", color = ink, fontSize = ts(46f), fontWeight = FontWeight.Thin)
                    }
                    Staggered(sheet.progress, 0, count, sheet.rise) {
                        Text("pull down to close", color = SheetFaint, fontSize = ts(12f))
                    }
                    Spacer(Modifier.height(30.dp))
                    sections.forEachIndexed { i, section ->
                        Staggered(sheet.progress, i + 1, count, sheet.rise) {
                            SheetRow(SettingItem(section.name, null, "", closes = false) {}, onClick = { go(i) })
                        }
                    }
                    Spacer(Modifier.height(48.dp))
                    Text(
                        "phone-UI" + (version?.let { " $it" } ?: ""),
                        color = Color(0xFF333333),
                        fontSize = ts(11f),
                        modifier = Modifier.padding(bottom = 20.dp),
                    )
                } else {
                    val section = sections[shown]
                    val count = section.items.size + 2
                    Spacer(Modifier.height(48.dp))
                    Text(
                        "‹ Settings",
                        color = SheetSoft,
                        fontSize = ts(15f),
                        modifier = Modifier
                            .clickable(interactionSource = null, indication = null) { go(-1) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    Staggered(sheet.progress, 0, count, sheet.rise) {
                        Text(section.name, color = ink, fontSize = ts(40f), fontWeight = FontWeight.Thin, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(24.dp))
                    section.items.forEachIndexed { i, item ->
                        Staggered(sheet.progress, i + 1, count, sheet.rise) {
                            when (item) {
                                is SettingItem -> SheetRow(item, onClick = { if (item.closes) sheet.close(item.onClick) else item.onClick() })
                                // Sliders drop down under their setting when it's on, and fold away when it's off.
                                is SettingSlider -> AnimatedVisibility(
                                    visible = item.visible,
                                    enter = if (low) fadeIn(tween(0)) else expandVertically(tween(320, easing = FastOutSlowInEasing)) + fadeIn(tween(320)),
                                    exit = if (low) fadeOut(tween(0)) else shrinkVertically(tween(260, easing = FastOutSlowInEasing)) + fadeOut(tween(180)),
                                ) { SheetSlider(item) }
                                is SettingChoice -> SheetChoice(item)
                                is SettingStepper -> SheetStepper(item)
                            }
                        }
                    }
                    if (section.resetKeys.isNotEmpty()) {
                        // Two taps, so it can't happen by accident.
                        var armed by remember(shown) { mutableStateOf(false) }
                        LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(3000); armed = false } }
                        Spacer(Modifier.height(36.dp))
                        Text(
                            if (armed) "tap again to reset" else "Reset to defaults",
                            color = if (armed) ink else SheetFaint,
                            fontSize = ts(14f),
                            modifier = Modifier
                                .clickable(interactionSource = null, indication = null) {
                                    if (armed) { UiSettings.reset(section.resetKeys); armed = false } else armed = true
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                    Spacer(Modifier.height(64.dp))
                }
            }
        }
    }
}

/** Rises and fades in with the sheet, each element a little after the one above. */
@Composable
fun Staggered(progress: () -> Float, index: Int, count: Int, rise: Float, content: @Composable () -> Unit) {
    // The delay between rows shrinks for long pages, so even the last row finishes by the end.
    val step = minOf(0.045f, 0.5f / count.coerceAtLeast(1))
    val span = 1f - step * count
    Box(
        Modifier.graphicsLayer {
            // Read while drawing only: the opening animation repaints, it never recomposes.
            val t = ((progress() - index * step) / span).coerceIn(0f, 1f)
            val e = FastOutSlowInEasing.transform(t)
            alpha = e
            translationY = (1f - e) * rise
        },
    ) { content() }
}

@Composable
private fun SheetRow(item: SettingItem, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val low = LocalLowPower.current
    // The pressed line swells a little.
    val lift by animateFloatAsState(
        if (pressed) 1f else 0f,
        if (low) tween(0) else spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "rowLift",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = 1f + 0.06f * lift
                scaleX = s
                scaleY = s
            }
            .clickable(interactionSource = interaction, indication = null) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(vertical = 9.dp),
    ) {
        Text(item.title, color = LocalInk.current, fontSize = ts(25f), fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
        // The current value slides in from below when it changes.
        AnimatedContent(
            targetState = item.value ?: item.hint,
            transitionSpec = {
                if (low) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                else (slideInVertically(spring(dampingRatio = 0.8f)) { it / 2 } + fadeIn(tween(200))) togetherWith
                    (slideOutVertically(tween(160)) { -it / 2 } + fadeOut(tween(120)))
            },
            contentAlignment = Alignment.Center,
            label = "settingValue",
        ) { text ->
            Text(
                text,
                color = if (item.value != null) SheetSoft else SheetFaint,
                fontSize = if (item.value != null) ts(15f) else ts(13f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SheetSlider(row: SettingSlider) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
    ) {
        Text(row.title, color = LocalInk.current, fontSize = ts(25f), fontWeight = FontWeight.Light)
        Text(row.display(row.value), color = SheetSoft, fontSize = ts(15f))
        Spacer(Modifier.height(6.dp))
        ThinSlider(
            value = row.value,
            range = row.range,
            onChange = row.onChange,
            onDone = row.onDone,
            modifier = Modifier.width(230.dp).height(36.dp),
        )
    }
}

/**
 * A hairline slider: a faint track, a lit part and a small dot that swells while held. Snaps to
 * the default (1×) when close to it, with a tick, so the default is easy to get back to.
 */
@Composable
private fun ThinSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val latestChange by rememberUpdatedState(onChange)
    val latestDone by rememberUpdatedState(onDone)
    val latestValue by rememberUpdatedState(value)
    var held by remember { mutableStateOf(false) }
    val low = LocalLowPower.current
    val grow by animateFloatAsState(
        if (held) 1f else 0f,
        if (low) tween(0) else spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "thumb",
    )
    val span = range.endInclusive - range.start

    Canvas(
        modifier.pointerInput(range) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                held = true
                fun set(x: Float) {
                    var v = range.start + (x / size.width).coerceIn(0f, 1f) * span
                    if (abs(v - 1f) < span * 0.03f) v = 1f
                    val before = latestValue
                    if ((before - 1f) * (v - 1f) <= 0f && before != v) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    latestChange(v)
                }
                set(down.position.x)
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    change.consume()
                    set(change.position.x)
                }
                held = false
                latestDone()
            }
        },
    ) {
        val y = size.height / 2f
        val f = ((value - range.start) / span).coerceIn(0f, 1f)
        val x = f * size.width
        drawLine(Color.White.copy(alpha = 0.16f), Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(), StrokeCap.Round)
        // The default position, as a faint tick.
        val dx = ((1f - range.start) / span) * size.width
        drawCircle(Color.White.copy(alpha = 0.3f), 2.dp.toPx(), Offset(dx, y))
        drawLine(Color.White, Offset(0f, y), Offset(x, y), 2.dp.toPx(), StrokeCap.Round)
        val r = 6.dp.toPx() * (1f + 0.45f * grow)
        drawCircle(Color.White.copy(alpha = 0.15f * grow), r * 2.2f, Offset(x, y))
        drawCircle(Color.White, r, Offset(x, y))
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SheetChoice(row: SettingChoice) {
    val haptics = LocalHapticFeedback.current
    val low = LocalLowPower.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
    ) {
        Text(row.title, color = LocalInk.current, fontSize = ts(25f), fontWeight = FontWeight.Light)
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(if (row.options.size > 4) 10.dp else 18.dp, Alignment.CenterHorizontally),
        ) {
            row.options.forEachIndexed { i, label ->
                val on = i == row.selected
                val color by animateColorAsState(if (on) Color.White else SheetFaint, if (low) tween(0) else tween(220), label = "choiceColor")
                val scale by animateFloatAsState(
                    if (on) 1.08f else 1f,
                    if (low) tween(0) else spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
                    label = "choiceScale",
                )
                Text(
                    label,
                    color = color,
                    fontSize = ts(16f),
                    modifier = Modifier
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                        .clickable(interactionSource = null, indication = null) {
                            if (!on) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                row.onSelect(i)
                            }
                        }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun SheetStepper(row: SettingStepper) {
    val haptics = LocalHapticFeedback.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
    ) {
        Text(row.title, color = LocalInk.current, fontSize = ts(25f), fontWeight = FontWeight.Light)
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepArrow("‹") { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); row.onMinus() }
            Text(row.value, color = SheetSoft, fontSize = ts(17f), modifier = Modifier.padding(horizontal = 14.dp))
            StepArrow("›") { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); row.onPlus() }
        }
    }
}

@Composable
private fun StepArrow(label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.8f else 1f, motion(spring(dampingRatio = 0.5f)), label = "stepArrow")
    Text(
        label,
        color = SheetFaint,
        fontSize = ts(26f),
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 2.dp),
    )
}
