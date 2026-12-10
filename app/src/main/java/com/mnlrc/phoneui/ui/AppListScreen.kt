package com.mnlrc.phoneui.ui

import androidx.compose.foundation.clickable
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import com.mnlrc.phoneui.data.HomeAlign
import com.mnlrc.phoneui.data.UiSettings
import android.content.ComponentName
import android.graphics.Rect
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Box
import com.mnlrc.phoneui.data.LocalLowPower
import com.mnlrc.phoneui.data.LocalInk
import com.mnlrc.phoneui.data.motion
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mnlrc.phoneui.data.AppEntry
import com.mnlrc.phoneui.data.AppRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long the tapped row is highlighted before the app opens. */
private const val LAUNCH_HIGHLIGHT_MS = 140L

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppListScreen(
    apps: List<AppEntry>,
    favorites: List<ComponentName>,
    query: String,
    onQueryChange: (String) -> Unit,
    focusRequester: FocusRequester,
    /** 0 when this page is fully on screen, 1 when it is a full page away. Read only while drawing. */
    pageOffset: () -> Float,
    /** Changes every time the launcher comes back to the front. */
    resumes: Int,
    onLaunch: (ComponentName, Rect?) -> Unit,
    onToggleFavorite: (AppEntry) -> Unit,
    /** A focus session was started from search: go back home. */
    onFocusStarted: () -> Unit = {},
) {
    val results = remember(apps, query) {
        val q = AppRepository.normalize(query)
        if (q.isEmpty()) apps
        else apps.mapNotNull { app -> matchScore(app.searchKey, q)?.let { app to it } }
            .sortedBy { it.second } // stable: same score keeps alphabetical order
            .map { it.first }
    }
    // Typing "focus" (or close to it) offers a focus session above the apps.
    val showFocus = remember(query) {
        val q = AppRepository.normalize(query)
        q.length >= 3 && (matchScore("focus", q) ?: 99) <= 4
    }
    var focusDialog by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<AppEntry?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(query) { listState.scrollToItem(0) }

    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    // Where each visible row is on screen, so the opening app can grow out of it.
    val rowBounds = remember { HashMap<ComponentName, Rect>() }
    var launching by remember { mutableStateOf<ComponentName?>(null) }

    // Back from an app: show the list normally again.
    LaunchedEffect(resumes) { launching = null }

    fun launch(app: AppEntry) {
        if (launching != null) return
        launching = app.component
        scope.launch {
            delay(LAUNCH_HIGHLIGHT_MS)
            onLaunch(app.component, rowBounds[app.component])
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        TextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("Search apps", color = Color(0xFF777777)) },
            singleLine = true,
            textStyle = TextStyle(color = LocalInk.current, fontSize = 20.sp),
            keyboardOptions = KeyboardOptions(
                imeAction = ImeAction.Go,
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
            ),
            keyboardActions = KeyboardActions(onGo = { results.firstOrNull()?.let(::launch) }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color(0xFF151515),
                unfocusedContainerColor = Color(0xFF151515),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = Color.White,
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .graphicsLayer {
                    val f = pageOffset()
                    translationX = f * size.width * 0.08f
                    alpha = 1f - f
                }
                .focusRequester(focusRequester),
        )

        // Letters present in the list, for the strip on the right (only when not searching).
        val letters = remember(results, query) {
            if (query.isNotEmpty() || results.size < 15) emptyList()
            else results.map { indexLetter(it.searchKey) }.distinct()
        }
        PageAmbient(sky = UiSettings.listSky, ripples = UiSettings.listRipples, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier.fillMaxSize().shimmer(
                !com.mnlrc.phoneui.data.LocalLowPower.current && UiSettings.listShimmer,
                Color.White,
            ),
        ) {
            if (showFocus) {
                item(key = "focus") {
                    Column(
                        horizontalAlignment = listHorizontal(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(interactionSource = null, indication = null) { focusDialog = true }
                            .padding(horizontal = 28.dp, vertical = 13.dp),
                    ) {
                        Text("Focus", color = LocalInk.current, fontSize = (20 * UiSettings.listTextScale).sp, fontWeight = FontWeight.Thin, fontStyle = FontStyle.Italic)
                        Text("a quiet session · only your first home apps", color = Color(0xFF777777), fontSize = 12.sp)
                    }
                }
            }
            itemsIndexed(results, key = { _, app -> app.component.flattenToString() }) { index, app ->
                AppRow(
                    app = app,
                    index = index,
                    listState = listState,
                    pageOffset = pageOffset,
                    isFavorite = app.component in favorites,
                    launching = launching,
                    onBounds = { rowBounds[app.component] = it },
                    onClick = { launch(app) },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuFor = app
                    },
                )
            }
        }
        LetterScrubber(
            letters = letters,
            onLetter = { c ->
                val i = results.indexOfFirst { indexLetter(it.searchKey) == c }
                if (i >= 0) scope.launch { listState.scrollToItem(i) }
            },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 4.dp, top = 8.dp, bottom = 8.dp)
                .graphicsLayer { alpha = 1f - pageOffset() },
        )
        }
    }

    menuFor?.let { app ->
        AppMenu(
            app = app,
            onHome = app.component in favorites,
            homeCount = favorites.size,
            onToggleHome = { onToggleFavorite(app) },
            onDismiss = { menuFor = null },
        )
    }
    if (focusDialog) {
        val context = androidx.compose.ui.platform.LocalContext.current
        FocusDialog(
            onStart = { minutes ->
                focusDialog = false
                com.mnlrc.phoneui.data.Focus.start(context, minutes)
                onQueryChange("")
                onFocusStarted()
            },
            onDismiss = { focusDialog = false },
        )
    }
}

@Composable
private fun listHorizontal(): Alignment.Horizontal = when (UiSettings.listAlign) {
    HomeAlign.LEFT -> Alignment.Start
    HomeAlign.CENTER -> Alignment.CenterHorizontally
    HomeAlign.RIGHT -> Alignment.End
}

/**
 * How well [q] matches an app's search key (lower is better), or null for no match. Exact starts
 * first, then word starts, then anywhere; from 3 letters on, small typos are forgiven (one wrong,
 * missing or extra letter; two from 6 letters on).
 */
internal fun matchScore(key: String, q: String): Int? {
    if (key.startsWith(q)) return 0
    val words = key.split(' ', '-', '.', '_').filter { it.isNotEmpty() }
    if (words.any { it.startsWith(q) }) return 1
    if (q in key) return 2
    if (q.length < 3) return null
    val allowed = if (q.length >= 6) 2 else 1
    val d = (words + key).minOf { prefixDistance(it, q) }
    return if (d <= allowed) 2 + d else null
}

/** Edit distance between [q] and the closest-matching start of [word]. */
private fun prefixDistance(word: String, q: String): Int {
    var prev = IntArray(word.length + 1) { 0 } // matching nothing of q against any prefix
    for (j in 0..word.length) prev[j] = j
    for (i in 1..q.length) {
        val cur = IntArray(word.length + 1)
        cur[0] = i
        for (j in 1..word.length) {
            val cost = if (q[i - 1] == word[j - 1]) 0 else 1
            cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
        }
        prev = cur
    }
    return prev.minOrNull() ?: q.length
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LazyItemScope.AppRow(
    app: AppEntry,
    index: Int,
    listState: LazyListState,
    pageOffset: () -> Float,
    isFavorite: Boolean,
    launching: ComponentName?,
    onBounds: (Rect) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val isLaunching = launching == app.component
    val othersLaunching = launching != null && !isLaunching
    val low = LocalLowPower.current

    // Springy press: shrinks under the finger, pops slightly when opening.
    val scale by animateFloatAsState(
        targetValue = when {
            isLaunching -> 1.08f
            pressed -> 0.94f
            else -> 1f
        },
        animationSpec = motion(spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)),
        label = "rowScale",
    )
    // Everything else steps back while an app opens.
    val dim by animateFloatAsState(
        targetValue = if (othersLaunching) 0.15f else if (pressed) 0.7f else 1f,
        animationSpec = motion(tween(if (othersLaunching) 160 else 90)),
        label = "rowDim",
    )

    Text(
        text = if (isFavorite) "${app.label}  ·" else app.label,
        color = LocalInk.current,
        fontSize = (20 * UiSettings.listTextScale).sp,
        textAlign = when (UiSettings.listAlign) {
            HomeAlign.LEFT -> TextAlign.Start
            HomeAlign.CENTER -> TextAlign.Center
            HomeAlign.RIGHT -> TextAlign.End
        },
        fontWeight = FontWeight.Light,
        modifier = Modifier
            .animateItem(
                fadeInSpec = if (low) null else tween(220),
                placementSpec = if (low) null else spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                fadeOutSpec = if (low) null else tween(140),
            )
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                val b = coords.boundsInWindow()
                onBounds(Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()))
            }
            .graphicsLayer {
                // Cascade: while the page slides in, each row trails a bit more than the one above,
                // so the list "pours" into place and settles exactly as your finger lets go.
                val f = pageOffset()
                val k = (index - listState.firstVisibleItemIndex).coerceIn(0, 14)
                translationX = f * size.width * (0.10f + 0.045f * k)
                alpha = ((1f - f * (1.25f + 0.08f * k)).coerceIn(0f, 1f)) * dim
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(
                    when (UiSettings.listAlign) { HomeAlign.LEFT -> 0f; HomeAlign.CENTER -> 0.5f; HomeAlign.RIGHT -> 1f },
                    0.5f,
                )
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 28.dp, vertical = 13.dp),
    )
}
