package com.mnlrc.phoneui.ui

import com.mnlrc.phoneui.data.UiSettings
import com.mnlrc.phoneui.data.LocalDeepNight
import com.mnlrc.phoneui.data.DeepNight
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.mnlrc.phoneui.data.LocalLowPower
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.layout.fillMaxSize
import com.mnlrc.phoneui.data.AppEntry
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Page order: [Calendar] <- [Home] -> [App list]. */
private const val PAGE_CALENDAR = 0
private const val PAGE_HOME = 1
private const val PAGE_APPS = 2

@Composable
fun LauncherPager(
    apps: List<AppEntry>,
    favorites: List<ComponentName>,
    homeRequests: Int,
    resumes: Int,
    onLaunch: (ComponentName, Rect?) -> Unit,
    onToggleFavorite: (AppEntry) -> Unit,
    homeActions: HomeActions,
    widgetId: Int,
    createWidgetView: (Int) -> AppWidgetHostView?,
    widgetProviders: () -> List<AppWidgetProviderInfo>,
    onPickWidget: (AppWidgetProviderInfo) -> Unit,
    onResetWidget: () -> Unit,
    /** Slot the activity calls from onStop. */
    onBackground: MutableState<(() -> Unit)?>,
) {
    MaterialTheme(colorScheme = darkColorScheme(background = Color.Black, surface = Color.Black)) {
        val pager = rememberPagerState(initialPage = PAGE_HOME) { 3 }
        val scope = rememberCoroutineScope()
        val keyboard = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        val searchFocus = remember { FocusRequester() }
        var query by rememberSaveable { mutableStateOf("") }
        var clearQueryOnReturn by remember { mutableStateOf(false) }

        // Back from an app opened from the list: start with an empty search.
        LaunchedEffect(resumes) {
            if (clearQueryOnReturn) {
                query = ""
                clearQueryOnReturn = false
            }
        }

        fun goHome(animate: Boolean) {
            scope.launch {
                if (animate) pager.animateScrollToPage(PAGE_HOME) else pager.scrollToPage(PAGE_HOME)
            }
        }

        // Home button pressed while we're in front.
        LaunchedEffect(homeRequests) {
            if (homeRequests > 0) {
                query = ""
                pager.animateScrollToPage(PAGE_HOME)
            }
        }

        // Keyboard: opens as soon as the finger lets go and the pager is heading to the app list,
        // and closes the moment you start dragging away (or anything sends you elsewhere).
        val dragging by pager.interactionSource.collectIsDraggedAsState()
        // Deep night level 3 locks the app list: no keyboard either.
        val focusing = com.mnlrc.phoneui.data.Focus.active
        val listLocked = LocalDeepNight.current >= DeepNight.SLEEP || focusing
        val keyboardWanted = !listLocked && !dragging && pager.targetPage == PAGE_APPS && pager.currentPage == PAGE_APPS
        LaunchedEffect(keyboardWanted, resumes) {
            if (keyboardWanted) {
                delay(30) // let the page attach before requesting focus
                try {
                    searchFocus.requestFocus()
                } catch (_: IllegalStateException) {
                }
                keyboard?.show()
            } else {
                focusManager.clearFocus(force = true)
                keyboard?.hide()
                // A keyboard show that was already in flight (e.g. Home pressed mid-transition)
                // can land after the first hide; hide once more to be sure.
                delay(300)
                keyboard?.hide()
            }
        }
        // When the launcher goes to the background, drop focus so Android doesn't restore the
        // keyboard on its own when we come back (e.g. Home pressed from another app).
        DisposableEffect(Unit) {
            onBackground.value = { focusManager.clearFocus(force = true) }
            onDispose { onBackground.value = null }
        }
        LaunchedEffect(pager.settledPage) {
            if (pager.settledPage == PAGE_HOME) query = ""
        }

        // Back never leaves the launcher: from a side page it returns to the main menu.
        BackHandler(enabled = true) {
            if (pager.currentPage != PAGE_HOME) goHome(animate = true)
        }

        HorizontalPager(
            state = pager,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize().background(Color.Black),
        ) { page ->
            when (page) {
                // Pages off screen are "low power" too: their shimmer and animations rest.
                PAGE_APPS -> if (listLocked) LockedList(focusing) else CompositionLocalProvider(
                    LocalLowPower provides (LocalLowPower.current || pager.currentPage != PAGE_APPS),
                ) { AppListScreen(
                    apps = apps,
                    favorites = favorites,
                    query = query,
                    onQueryChange = { query = it },
                    focusRequester = searchFocus,
                    pageOffset = {
                        abs(pager.currentPage - PAGE_APPS + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                    },
                    resumes = resumes,
                    onLaunch = { component, bounds ->
                        onLaunch(component, bounds)
                        clearQueryOnReturn = true
                    },
                    onToggleFavorite = onToggleFavorite,
                    onFocusStarted = { scope.launch { pager.animateScrollToPage(PAGE_HOME) } },
                ) }
                // Home's living details (weather icon, charging comet) pause while home is off
                // screen, so the app list and calendar don't keep drawing them in the background.
                PAGE_HOME -> CompositionLocalProvider(
                    LocalLowPower provides (LocalLowPower.current || pager.currentPage != PAGE_HOME),
                ) {
                    HomeScreen(
                        apps = apps,
                        favorites = favorites,
                        actions = homeActions,
                        resumes = resumes,
                        homeRequests = homeRequests,
                    )
                }
                // The old hosted-widget page (CalendarScreen) is kept in the code; swap it back in here if wanted.
                PAGE_CALENDAR -> CompositionLocalProvider(
                    LocalLowPower provides (LocalLowPower.current || pager.currentPage != PAGE_CALENDAR),
                ) {
                    CustomCalendarScreen(
                        resumes = resumes,
                        onOpenEvent = homeActions::openEvent,
                        onNewEvent = homeActions::newEvent,
                    )
                }
            }
        }
    }
}

/** Deep night level 3: the app list rests until morning. */
@Composable
private fun LockedList(focusing: Boolean) {
    val soft = com.mnlrc.phoneui.data.LocalNightTint.current.soft
    androidx.compose.foundation.layout.Box(
        androidx.compose.ui.Modifier.fillMaxSize(),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.material3.Text(
            if (focusing) "the app list rests\nwhile you focus"
            else "the app list is asleep\nuntil ${com.mnlrc.phoneui.data.formatMinute(UiSettings.nightEnd)}",
            color = soft,
            fontSize = androidx.compose.ui.unit.TextUnit(17f, androidx.compose.ui.unit.TextUnitType.Sp),
            fontWeight = androidx.compose.ui.text.font.FontWeight.Light,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}
