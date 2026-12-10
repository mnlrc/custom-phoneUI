package com.mnlrc.phoneui.ui

import androidx.compose.ui.unit.em
import android.content.ComponentName
import android.graphics.Rect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mnlrc.phoneui.data.AppEntry
import com.mnlrc.phoneui.data.LocalInk
import com.mnlrc.phoneui.data.HomeAlign
import com.mnlrc.phoneui.data.UiSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Row height and text size at the default text size (20% smaller than the first versions). */
private val SLOT = 38.dp
private const val FONT_SP = 21f
private const val LAUNCH_HIGHLIGHT_MS = 140L

/**
 * The home apps, aligned left, center or right (settings), sized by the text-size setting.
 * Tap to open (the app grows out of its name).
 * Long-press and drag to reorder: the name lifts up and the others glide out of its way.
 * Long-press and release without moving to remove it.
 */
@Composable
fun FavoritesColumn(
    entries: List<AppEntry>,
    resumes: Int,
    onLaunch: (ComponentName, Rect?) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    onRemove: (ComponentName) -> Unit,
    /** Called when a touch starts on the apps (without taking it, so the list can still scroll). */
    onTouchStart: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val sizeScale = UiSettings.textScale
    val align = UiSettings.homeAlign
    val slot = SLOT * sizeScale * UiSettings.appSpacing
    val slotPx = with(density) { slot.toPx() }
    // Which way a lifted name leans, and where it grows from.
    val leanDir = when (align) { HomeAlign.RIGHT -> -1f; HomeAlign.LEFT -> 1f; HomeAlign.CENTER -> 0f }
    val originX = when (align) { HomeAlign.RIGHT -> 1f; HomeAlign.LEFT -> 0f; HomeAlign.CENTER -> 0.5f }
    val rowAlign = when (align) { HomeAlign.RIGHT -> Alignment.CenterEnd; HomeAlign.LEFT -> Alignment.CenterStart; HomeAlign.CENTER -> Alignment.Center }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    // Drag state.
    var dragKey by remember { mutableStateOf<ComponentName?>(null) }
    var dragFrom by remember { mutableStateOf(0) }
    var dragDy by remember { mutableFloatStateOf(0f) }
    var dragMoved by remember { mutableStateOf(false) }

    // Launch state.
    var launching by remember { mutableStateOf<ComponentName?>(null) }
    LaunchedEffect(resumes) { launching = null }
    // If the app didn't open after all (e.g. the night hold was cancelled), undim the others.
    LaunchedEffect(launching) { if (launching != null) { kotlinx.coroutines.delay(1500); launching = null } }

    var toRemove by remember { mutableStateOf<AppEntry?>(null) }

    val n = entries.size
    val count by rememberUpdatedState(n)
    val dragTarget = if (dragKey == null) -1
    else (dragFrom + (dragDy / slotPx).roundToInt()).coerceIn(0, n - 1)

    // Tick every time the lifted name passes another one.
    LaunchedEffect(dragTarget) {
        if (dragKey != null && dragMoved) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    /** Finger lifted: commit the new order, or offer removal if the name was held without moving. */
    fun finishDrag(app: AppEntry) {
        if (dragKey == null) return
        // Read live state here: gesture handlers outlive the composition they were made in.
        val from = dragFrom
        val to = (from + (dragDy / slotPx).roundToInt()).coerceIn(0, count - 1)
        val moved = dragMoved
        dragKey = null
        dragDy = 0f
        if (moved) onMove(from, to) else toRemove = app
    }

    // Each name's vertical position, animated so they glide when the order changes.
    val positions = remember { mutableStateMapOf<ComponentName, Animatable<Float, *>>() }
    val coords = remember { HashMap<ComponentName, LayoutCoordinates>() }

    Box(
        modifier
            .fillMaxWidth()
            .height(slot * n),
    ) {
        entries.forEachIndexed { index, app ->
            key(app.component) {
                val isDragged = app.component == dragKey
                // Where this name should sit, given the order the drag is currently showing.
                val displayIndex = when {
                    dragKey == null || isDragged -> index
                    dragFrom < dragTarget && index in (dragFrom + 1)..dragTarget -> index - 1
                    dragFrom > dragTarget && index in dragTarget until dragFrom -> index + 1
                    else -> index
                }
                val targetY = displayIndex * slotPx
                val y = positions.getOrPut(app.component) { Animatable(targetY) }
                val currentIndex by rememberUpdatedState(index)

                LaunchedEffect(targetY, isDragged) {
                    if (!isDragged) y.animateTo(targetY, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow))
                }

                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val isLaunching = launching == app.component
                val scale by animateFloatAsState(
                    when {
                        isDragged -> 1.22f
                        isLaunching -> 1.08f
                        pressed -> 0.93f
                        else -> 1f
                    },
                    spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow),
                    label = "favScale",
                )
                // Lifted name leans out to the left, like it was picked up off the list.
                val lift by animateFloatAsState(
                    if (isDragged) 1f else 0f,
                    spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
                    label = "favLift",
                )
                val dim by animateFloatAsState(
                    when {
                        isDragged || isLaunching -> 1f
                        dragKey != null -> 0.35f
                        launching != null -> 0.15f
                        pressed -> 0.7f
                        else -> 1f
                    },
                    tween(160),
                    label = "favDim",
                )

                Box(
                    contentAlignment = rowAlign,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(slot)
                        .graphicsLayer {
                            translationY = y.value
                            translationX = leanDir * lift * 18.dp.toPx()
                            alpha = dim
                        },
                ) {
                    Text(
                        text = app.label,
                        color = LocalInk.current,
                        fontSize = (FONT_SP * sizeScale).sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = UiSettings.letterSpacing.em,
                        modifier = Modifier
                            .onGloballyPositioned { coords[app.component] = it }
                            // Only a touch on the name itself is "on an app": the rest of the row
                            // stays home (a long-press there opens settings). Not consumed, so the
                            // apps can still scroll when they don't fit.
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    onTouchStart()
                                }
                            }
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                rotationZ = 2.5f * leanDir * lift
                                transformOrigin = TransformOrigin(originX, 0.5f)
                            }
                            .pointerInput(app.component) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        dragKey = app.component
                                        dragFrom = currentIndex
                                        dragDy = 0f
                                        dragMoved = false
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragDy += amount.y
                                        if (abs(dragDy) > 8.dp.toPx()) dragMoved = true
                                        val raw = dragFrom * slotPx + dragDy
                                        scope.launch { y.snapTo(raw) }
                                    },
                                    // A still hold ends as a "cancel" (the tap handler takes the finger-up),
                                    // so both endings are handled the same way.
                                    onDragEnd = { finishDrag(app) },
                                    onDragCancel = { finishDrag(app) },
                                )
                            }
                            .clickable(interactionSource = interaction, indication = null) {
                                if (launching != null || dragKey != null) return@clickable
                                launching = app.component
                                val bounds = coords[app.component]?.takeIf { it.isAttached }?.boundsInWindow()?.toRect()
                                scope.launch {
                                    delay(LAUNCH_HIGHLIGHT_MS)
                                    onLaunch(app.component, bounds)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp * sizeScale),
                    )
                }
            }
        }
    }

    toRemove?.let { app ->
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text(app.label) },
            text = { Text("Remove from the home menu?\n\nTip: hold and drag to reorder.") },
            confirmButton = {
                TextButton(onClick = {
                    onRemove(app.component)
                    toRemove = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text("Cancel") } },
        )
    }
}
