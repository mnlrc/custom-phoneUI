package com.mnlrc.phoneui.ui

import com.mnlrc.phoneui.data.LowColor
import androidx.compose.ui.draw.drawWithContent
import com.mnlrc.phoneui.data.Focus
import com.mnlrc.phoneui.data.StarStyle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.geometry.Offset
import com.mnlrc.phoneui.data.Fx
import android.provider.Settings
import android.content.Intent
import com.mnlrc.phoneui.data.LocalNightTint
import com.mnlrc.phoneui.data.LocalDeepNight
import com.mnlrc.phoneui.data.DeepNight
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.key
import androidx.compose.ui.text.input.ImeAction
import com.mnlrc.phoneui.data.BtDevice
import com.mnlrc.phoneui.data.WeatherController
import com.mnlrc.phoneui.data.WeatherNow
import com.mnlrc.phoneui.data.bluetoothPermission
import com.mnlrc.phoneui.data.hasBluetoothPermission
import com.mnlrc.phoneui.data.rememberBluetoothBatteries
import androidx.compose.foundation.layout.imePadding
import com.mnlrc.phoneui.data.FaceDownTracker
import com.mnlrc.phoneui.data.MoodStore
import com.mnlrc.phoneui.data.formatDuration
import android.content.ComponentName
import com.mnlrc.phoneui.data.LocalInk
import com.mnlrc.phoneui.data.LocalNight
import com.mnlrc.phoneui.data.NightTint
import com.mnlrc.phoneui.data.TextColor
import com.mnlrc.phoneui.data.UnderClock
import com.mnlrc.phoneui.data.formatMinute
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.mnlrc.phoneui.data.BatteryStyle
import com.mnlrc.phoneui.data.HomeAlign
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.Channel
import androidx.compose.ui.input.pointer.PointerEventPass
import com.mnlrc.phoneui.data.LocalLowPower
import com.mnlrc.phoneui.data.PowerMode
import com.mnlrc.phoneui.data.UiSettings
import android.content.Context
import android.graphics.Rect
import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mnlrc.phoneui.data.AppEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** How far (dp) a vertical swipe must travel on home to count. */
private const val SWIPE_THRESHOLD_DP = 70f

/** How long home waits without a touch before its weather icon stops moving. */
private const val IDLE_MS = 8_000L

/** Last touch on home, and a doorbell for the idle loop. */
private class IdleClock {
    @Volatile var lastTouch = System.currentTimeMillis()
    val wake = Channel<Unit>(Channel.CONFLATED)

    fun touch() {
        lastTouch = System.currentTimeMillis()
        wake.trySend(Unit)
    }
}

/**
 * Restarts the idle timer when home slides back on screen. Reads the off-screen flag in its own
 * tiny scope, so a page change doesn't recompose the whole home screen.
 */
@Composable
private fun WakeWhenBackOnScreen(clock: IdleClock) {
    val offScreen = LocalLowPower.current
    LaunchedEffect(offScreen) { if (!offScreen) clock.touch() }
}

@Composable
fun HomeScreen(
    apps: List<AppEntry>,
    favorites: List<ComponentName>,
    actions: HomeActions,
    resumes: Int,
    /** Bumped when Home is pressed: closes settings and anything else open over home. */
    homeRequests: Int = 0,
) {
    val byComponent = remember(apps) { apps.associateBy { it.component } }
    // At night, only the first few apps stay on home.
    val night = LocalNight.current
    val deep = LocalDeepNight.current
    val shownApps = if (night) minOf(UiSettings.nightApps, UiSettings.maxApps) else UiSettings.maxApps
    val appContext = LocalContext.current
    val deepHome = remember(apps, deep) {
        if (deep < DeepNight.SLEEP) emptySet() else DeepNight.homePackages(appContext)
    }
    // Deep night level 3: home holds only WhatsApp, Phone and Messages.
    val entries = if (deep >= DeepNight.SLEEP) apps.filter { it.component.packageName in deepHome }
    // Focus: only the first few home apps stay.
    else favorites.mapNotNull { byComponent[it] }.take(if (Focus.active) minOf(UiSettings.focusApps, shownApps) else shownApps)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val thresholdPx = with(density) { SWIPE_THRESHOLD_DP.dp.toPx() }

    val context = LocalContext.current
    var showSettings by remember { mutableStateOf(false) }
    // Kept here (not in the sheet) so the settings reopen scrolled where they were left.
    val settingsScroll = rememberScrollState()
    // Set when a touch starts on a home app, so holding an app (to drag it) doesn't also open settings.
    val touchOnApp = remember { booleanArrayOf(false) }
    var showWeather by remember { mutableStateOf(false) }
    var showDashboard by remember { mutableStateOf(false) }
    var showSwipePicker by remember { mutableStateOf(false) }
    var showJournal by remember { mutableStateOf(false) }
    // Which settings page is open (-1 = the list of sections); kept so settings reopen there.
    var settingsPage by remember { mutableIntStateOf(-1) }
    // Pressing Home while something is open over home closes it.
    LaunchedEffect(homeRequests) {
        if (homeRequests > 0) {
            showSettings = false
            showWeather = false
            showDashboard = false
            showSwipePicker = false
            showJournal = false
        }
    }

    // A coarse clock for the daily things (rechecked every minute and on every return to home).
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(resumes) {
        while (true) {
            now = LocalDateTime.now()
            delay((60 - now.second) * 1000L + 100)
        }
    }
    val today = now.toLocalDate()

    // Idle pause: after IDLE_MS without a touch, home's weather icon freezes in place, so an
    // untouched home screen draws nothing. Any touch, or coming back to home, wakes it.
    // The touch time is a plain field (not Compose state), so touches never recompose home; the
    // loop below only flips `idle` when it actually changes.
    val idleClock = remember { IdleClock() }
    var idle by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            val wait = idleClock.lastTouch + IDLE_MS - System.currentTimeMillis()
            if (wait > 0) {
                if (idle) idle = false
                delay(wait)
            } else {
                if (!idle) idle = true
                idleClock.wake.receive()
            }
        }
    }
    LaunchedEffect(resumes) { idleClock.touch() }
    WakeWhenBackOnScreen(idleClock)

    // Face-down time today (updated when a session ends).
    val faceDownToday = remember(FaceDownTracker.version, today, resumes) { FaceDownTracker.totalOn(today) }
    val screenOffToday = remember(FaceDownTracker.version, now, resumes) { FaceDownTracker.screenOffOn(today) }

    // Today's mood question: shown from the evening until answered or skipped.
    val moods = remember { MoodStore.get(context) }
    var answerEarly by remember { mutableStateOf(false) }
    LaunchedEffect(today) { answerEarly = false }
    val askMood = remember(moods.version, now.hour, today, answerEarly, UiSettings.moodEnabled) {
        moods.entry(today) == null && (answerEarly || (UiSettings.moodEnabled && moods.shouldAsk(today, now.hour)))
    }
    var writing by remember { mutableStateOf(false) }

    // --- Motion effects (Settings → Motion). All stop while low power is on, deep night is on,
    // or home is off screen; the constant ones tick at 15 fps (6 fps once idle).
    val still = LocalLowPower.current
    val anyConstant = Fx.entries.any { it.constant && UiSettings.fxOn(it) }
    val ambient = rememberAmbientTime(running = !still && anyConstant, idle = idle)
    val breathing = !still && UiSettings.fxOn(Fx.BREATHING)
    val ripples = rememberRipples()
    val reveal = remember { Animatable(1f) }
    LaunchedEffect(FaceDownTracker.screenOns) {
        if (FaceDownTracker.screenOns > 0 && UiSettings.fxOn(Fx.WAKE) && !still) {
            reveal.snapTo(0f)
            delay(120) // let the display finish turning on, so the reveal is actually seen
            reveal.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
        }
    }
    // Window positions (plain holders: read while drawing, never recompose).
    val clockAt = remember { arrayOfNulls<Offset>(1) }
    val outerAt = remember { arrayOf(Offset.Zero) }
    val stars = remember(FaceDownTracker.version, today) { FaceDownTracker.unlockTimesOn(today) }
    val clockFx = ClockFx(
        breath = { if (breathing) breathAt(ambient.floatValue) else 0f },
        reveal = { reveal.value },
        shimmer = !still && UiSettings.fxOn(Fx.SHIMMER),
        midnight = !still && UiSettings.fxOn(Fx.MIDNIGHT),
        onCenter = { clockAt[0] = it },
    )
    LaunchedEffect(askMood) { if (!askMood) writing = false }

    // Weather: refreshed whenever home comes back (at most every 30 min).
    val weather = remember { WeatherController(context.applicationContext) }
    LaunchedEffect(resumes) { weather.refresh() }

    // Bluetooth device batteries, once the user has allowed "Nearby devices".
    var btAllowed by remember { mutableStateOf(hasBluetoothPermission(context)) }
    LaunchedEffect(resumes) { btAllowed = hasBluetoothPermission(context) }
    val btDevices = rememberBluetoothBatteries(btAllowed, resumes)
    val btRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        btAllowed = granted
        if (!granted) openAppSettings(context)
    }
    // var showLockSetup by remember { mutableStateOf(false) }  // GESTURES-OFF

    // Rubber-band feedback while swiping up/down on the home screen.
    val pull = remember { Animatable(0f) }
    LaunchedEffect(resumes) { pull.snapTo(0f) }

    val ripplesOn = !still && UiSettings.fxOn(Fx.RIPPLES)
    // "Edge" battery style: a line around the whole screen.
    val edge = UiSettings.batteryStyle == BatteryStyle.EDGE
    val edgeBattery = if (edge) rememberBatteryState() else null
    val edgeLevel = edgeBattery?.let { rememberEdgeLevel(it) }
    val edgeTint = edgeBattery?.let { batteryTint(it.level) } ?: Color.White
    Box(
        Modifier
            .fillMaxSize()
            .drawWithContent {
                drawContent()
                edgeLevel?.let { drawBatteryEdge(it(), edgeTint) }
            }
            .onGloballyPositioned { outerAt[0] = it.positionInWindow() }
            .pointerInput(ripplesOn) {
                if (!ripplesOn) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { if (it.changedToDown()) ripples.add(it.position) }
                    }
                }
            },
    ) {
    AmbientBackground(
        minute = now.hour * 60 + now.minute,
        night = night,
        ink = LocalInk.current,
        time = { ambient.floatValue },
        breath = { if (breathing) breathAt(ambient.floatValue) else 0f },
        glowCenter = { clockAt[0]?.minus(outerAt[0]) },
        stars = if (UiSettings.fxOn(Fx.CONSTELLATION)) stars else emptyList(),
        ripples = ripples,
        modifier = Modifier.fillMaxSize(),
    )
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                // Watches every touch on home (without taking it) to reset the idle pause.
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        idleClock.touch()
                        // A new touch: forget whether the previous one started on an app.
                        if (event.changes.any { it.changedToDown() }) touchOnApp[0] = false
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    // GESTURES-OFF: double-tap to lock
                    // onDoubleTap = {
                    //     if (actions.canLock()) actions.lockScreen() else showLockSetup = true
                    // },
                    onLongPress = { if (!touchOnApp[0]) showSettings = true },
                )
            }
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onVerticalDrag = { change, dy ->
                        change.consume()
                        total += dy
                        scope.launch { pull.snapTo(total) }
                    },
                    onDragEnd = {
                        when {
                            total < -thresholdPx -> actions.openBrowser()
                            total > thresholdPx -> actions.openNotifications()
                        }
                        scope.launch { pull.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow)) }
                    },
                    onDragCancel = {
                        scope.launch { pull.animateTo(0f, spring(dampingRatio = 0.6f)) }
                    },
                )
            }
            .graphicsLayer {
                // Follows the finger at a quarter of the distance, and fades a little.
                val p = pull.value
                translationY = p * 0.25f
                alpha = 1f - (abs(p) / (thresholdPx * 6f)).coerceIn(0f, 0.35f)
            }
            .systemBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Clock(
                onTimeClick = actions::openClock,
                onDateClick = actions::openCalendarApp,
                under = {
                    UnderClockLine(
                        mode = UiSettings.underClock,
                        tick = now to resumes,
                        onAlarmClick = actions::openClock,
                        onEventClick = actions::openEvent,
                    )
                    if (Focus.active) FocusBanner()
                },
                info = {
                    InfoLine(
                        weather = weather.now,
                        devices = btDevices,
                        faceDownToday = faceDownToday,
                        weatherMoving = !idle,
                        screenOffToday = screenOffToday,
                        onWeatherClick = {
                            val samsungWeather = context.packageManager.getLaunchIntentForPackage("com.sec.android.daemonapp")
                            if (samsungWeather != null) context.startActivity(samsungWeather) else showWeather = true
                        },
                        onWeatherLongClick = { showWeather = true },
                        onFaceDownClick = { showDashboard = true },
                    )
                },
                fx = clockFx,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 48.dp),
            )

            // The middle of the screen: today's question, when it's time.
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                // Last night's thought, once its morning has come (even if night mode was skipped).
                val parked = remember(DeepNight.version, night, now) { if (night) null else DeepNight.parkedForMorning() }
                when {
                    deep >= DeepNight.SLEEP -> ParkThought(onWriting = { writing = it })
                    parked != null -> MorningThought(parked)
                    else -> FadeVisibility(askMood) {
                        MoodCard(store = moods, day = today, onWriting = { writing = it })
                    }
                }
            }

            // Home apps step aside while you write (the keyboard would cover them anyway).
            AnimatedVisibility(!writing, enter = fadeIn(), exit = fadeOut()) {
                // Scrolls only when the apps don't fit (large text): otherwise vertical swipes
                // here stay home gestures (browser / notifications).
                val favScroll = rememberScrollState()
                Box(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            // Wake reveal: the apps rise in last.
                            val r = revealStep(reveal.value, 2)
                            translationY = (1f - r) * 10.dp.toPx()
                            alpha = r
                        }
                        .padding(bottom = 132.dp)
                        .shimmer(clockFx.shimmer, Color.White)
                        .verticalScroll(favScroll, enabled = favScroll.maxValue > 0)
                        .padding(end = 36.dp, start = 36.dp),
                ) {
                    if (entries.isEmpty()) {
                        Text(
                            "Swipe left and long-press an app\nto add it here",
                            color = Color(0xFF555555),
                            fontSize = 14.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                            modifier = Modifier.align(Alignment.BottomEnd),
                        )
                    } else {
                        FavoritesColumn(
                            entries = entries,
                            resumes = resumes,
                            onLaunch = actions::launch,
                            // At deep night these aren't your favorites: nothing to move or remove.
                            onMove = if (deep >= DeepNight.SLEEP) { _, _ -> } else actions::moveFavorite,
                            onRemove = if (deep >= DeepNight.SLEEP) { _ -> } else actions::removeFavorite,
                            onTouchStart = { touchOnApp[0] = true },
                            modifier = Modifier.align(Alignment.BottomEnd),
                        )
                    }
                }
            }
        }
    }
    }

    if (showSettings) {
        val weatherLabel = when (weather.mode) {
            "city" -> weather.cityName ?: "City"
            "location" -> "My location"
            else -> "Off"
        }
        val lowNow = LocalLowPower.current
        SettingsSheet(
            scroll = settingsScroll,
            page = settingsPage,
            onPage = { settingsPage = it },
            sections = run {
                val pct = { v: Float -> "${(v * 100).roundToInt()}%" }
                fun onOff(title: String, on: Boolean, choose: (Boolean) -> Unit) =
                    SettingChoice(title, listOf("On", "Off"), if (on) 0 else 1) { choose(it == 0) }
                // [get] is read again when the finger lifts, so the saved value is the final one.
                fun slider(title: String, get: () -> Float, range: ClosedFloatingPointRange<Float>, change: (Float, Boolean) -> Unit, visible: Boolean = true, display: (Float) -> String = pct) =
                    SettingSlider(title, get(), range, display = display, onChange = { change(it, false) }, onDone = { change(get(), true) }, visible = visible)
                listOf(
                SettingSection(
                    "Look",
                    listOf(
                        SettingSlider(
                            "Text size",
                            UiSettings.textScale,
                            UiSettings.TEXT_RANGE,
                            display = pct,
                            onChange = { UiSettings.changeTextScale(it, save = false) },
                            onDone = { UiSettings.changeTextScale(UiSettings.textScale, save = true) },
                        ),
                        SettingSlider(
                            "Clock size",
                            UiSettings.clockScale,
                            UiSettings.CLOCK_RANGE,
                            display = pct,
                            onChange = { UiSettings.changeClockScale(it, save = false) },
                            onDone = { UiSettings.changeClockScale(UiSettings.clockScale, save = true) },
                        ),
                        SettingChoice("Time format", listOf("24 h", "12 h"), if (UiSettings.clock24) 0 else 1) { UiSettings.chooseClock24(it == 0) },
                        onOff("Seconds", UiSettings.showSeconds, UiSettings::chooseShowSeconds),
                        SettingChoice(
                            "Text color",
                            TextColor.entries.map { it.label },
                            UiSettings.textColor.ordinal,
                        ) { UiSettings.chooseTextColor(TextColor.entries[it]) },
                        SettingChoice(
                            "Under the clock",
                            UnderClock.entries.map { it.label },
                            UiSettings.underClock.ordinal,
                        ) { UiSettings.chooseUnderClock(UnderClock.entries[it]) },
                    ),
                    resetKeys = listOf("textScale", "clockScale", "clock24", "showSeconds", "textColor", "underClock"),
                ),
                SettingSection(
                    "Battery",
                    listOf(
                        SettingChoice(
                            "Style",
                            BatteryStyle.entries.map { it.label },
                            UiSettings.batteryStyle.ordinal,
                        ) { UiSettings.chooseBatteryStyle(BatteryStyle.entries[it]) },
                        onOff("Low battery color", UiSettings.lowBatteryOn, UiSettings::chooseLowBatteryOn),
                        slider(
                            "Low below", { UiSettings.lowBatteryAt / 100f }, 0.05f..0.5f,
                            { v, _ -> UiSettings.chooseLowBatteryAt((v * 100).roundToInt()) },
                            visible = UiSettings.lowBatteryOn,
                        ),
                    ) + (
                        if (UiSettings.lowBatteryOn) listOf(
                            SettingChoice("Low color", LowColor.entries.map { it.label }, UiSettings.lowColor.ordinal) {
                                UiSettings.chooseLowColor(LowColor.entries[it])
                            },
                        ) else emptyList()
                    ),
                    resetKeys = listOf("batteryStyle", "lowBatteryOn", "lowBatteryAt", "lowColor"),
                ),
                SettingSection(
                    "Home apps",
                    listOf(
                        SettingChoice(
                            "Position",
                            HomeAlign.entries.map { it.label },
                            UiSettings.homeAlign.ordinal,
                        ) { UiSettings.chooseHomeAlign(HomeAlign.entries[it]) },
                        SettingStepper(
                            "How many",
                            "${UiSettings.maxApps}",
                            onMinus = { UiSettings.chooseMaxApps(UiSettings.maxApps - 1) },
                            onPlus = { UiSettings.chooseMaxApps(UiSettings.maxApps + 1) },
                        ),
                        slider("Line spacing", { UiSettings.appSpacing }, UiSettings.SPACING_RANGE, UiSettings::changeAppSpacing),
                        slider(
                            "Letter spacing", { UiSettings.letterSpacing }, UiSettings.LETTER_RANGE, UiSettings::changeLetterSpacing,
                            display = { "+${(it * 100).roundToInt()}" },
                        ),
                        SettingItem(
                            "Swipe up opens",
                            UiSettings.swipeUpApp?.let { c -> apps.firstOrNull { it.component.flattenToString() == c }?.label } ?: "Default browser",
                            "",
                        ) { showSwipePicker = true },
                    ),
                    resetKeys = listOf("homeAlign", "maxApps", "appSpacing", "letterSpacing", "swipeUpApp"),
                ),
                SettingSection(
                    "Motion",
                    Fx.entries.flatMap { f ->
                        val choice = SettingChoice(f.label, listOf("On", "Off"), if (UiSettings.fxOn(f)) 0 else 1) { UiSettings.chooseFx(f, it == 0) }
                        when (f) {
                            Fx.SKY -> listOf(
                                choice,
                                slider("Sky visibility", { UiSettings.skyLevel }, 0f..1f, UiSettings::changeSkyLevel, visible = UiSettings.fxOn(f)),
                                slider("Day tint", { UiSettings.dayTint }, 0f..1f, UiSettings::changeDayTint, visible = UiSettings.fxOn(f)),
                                slider("Season tint", { UiSettings.seasonTint }, 0f..1f, UiSettings::changeSeasonTint, visible = UiSettings.fxOn(f)),
                            )
                            Fx.GLOW -> listOf(
                                choice,
                                slider("Glow visibility", { UiSettings.glowLevel }, 0f..1f, UiSettings::changeGlowLevel, visible = UiSettings.fxOn(f)),
                            )
                            // How the unlocks look, only while they're shown.
                            Fx.CONSTELLATION -> listOf(choice) + if (UiSettings.fxOn(f)) listOf(
                                SettingChoice(
                                    "Unlock style",
                                    StarStyle.entries.map { it.label },
                                    UiSettings.starStyle.ordinal,
                                ) { UiSettings.chooseStarStyle(StarStyle.entries[it]) },
                            ) else emptyList()
                            else -> listOf(choice)
                        }
                    },
                    resetKeys = Fx.entries.map { "fx_${it.name}" } + listOf("skyLevel", "dayTint", "seasonTint", "glowLevel", "starStyle"),
                ),
                SettingSection(
                    "Calendar & list",
                    listOf(
                        onOff("List sky", UiSettings.listSky, UiSettings::chooseListSky),
                        onOff("List ripples", UiSettings.listRipples, UiSettings::chooseListRipples),
                        onOff("List shimmer", UiSettings.listShimmer, UiSettings::chooseListShimmer),
                        slider("List text size", { UiSettings.listTextScale }, UiSettings.LIST_TEXT_RANGE, UiSettings::changeListTextScale),
                        SettingChoice("List position", HomeAlign.entries.map { it.label }, UiSettings.listAlign.ordinal) {
                            UiSettings.chooseListAlign(HomeAlign.entries[it])
                        },
                        onOff("Calendar sky", UiSettings.calSky, UiSettings::chooseCalSky),
                        onOff("Calendar ripples", UiSettings.calRipples, UiSettings::chooseCalRipples),
                        onOff("Calendar shimmer", UiSettings.calShimmer, UiSettings::chooseCalShimmer),
                    ),
                    resetKeys = listOf("listSky", "listRipples", "listShimmer", "listTextScale", "listAlign", "calSky", "calRipples", "calShimmer"),
                ),
                SettingSection(
                    "Night",
                    listOf(
                        SettingChoice(
                            "Night mode" + when {
                                night -> " · now"
                                UiSettings.nightSkipped -> " · off tonight"
                                else -> ""
                            },
                            listOf("On", "Off"),
                            if (UiSettings.nightEnabled && !UiSettings.nightSkipped) 0 else 1,
                        ) { UiSettings.chooseNightEnabled(it == 0) },
                        SettingChoice(
                            "Night color",
                            NightTint.entries.map { it.label },
                            UiSettings.nightTint.ordinal,
                        ) { UiSettings.chooseNightTint(NightTint.entries[it]) },
                        SettingSlider(
                            "Night brightness",
                            UiSettings.nightBrightness,
                            0.1f..1f,
                            display = { "${(it * 100).roundToInt()}%" },
                            onChange = { UiSettings.changeNightBrightness(it, save = false) },
                            onDone = { UiSettings.changeNightBrightness(UiSettings.nightBrightness, save = true) },
                            visible = UiSettings.nightEnabled,
                        ),
                        SettingChoice(
                            "Deep night",
                            DeepNight.LABELS,
                            UiSettings.deepNight,
                        ) {
                            UiSettings.chooseDeepNight(it)
                            // Level 3 needs Do Not Disturb access: go straight to the page that grants it.
                            if (it >= DeepNight.SLEEP && !DeepNight.canSetDnd(context)) DeepNight.askDndAccess(context)
                        },
                        SettingItem(
                            DeepNight.DESCRIPTIONS[UiSettings.deepNight],
                            null,
                            "",
                            closes = false,
                        ) {},
                    ) + (
                        if (UiSettings.deepNight >= DeepNight.SLEEP && !DeepNight.canSetDnd(context)) listOf(
                            SettingItem("Allow Do Not Disturb", null, "So level 3 can silence the night") {
                                DeepNight.askDndAccess(context)
                            },
                        ) else emptyList()
                    ) + listOf(
                        SettingStepper(
                            "From",
                            formatMinute(UiSettings.nightStart),
                            onMinus = { UiSettings.chooseNightStart(UiSettings.nightStart - 30) },
                            onPlus = { UiSettings.chooseNightStart(UiSettings.nightStart + 30) },
                        ),
                        SettingStepper(
                            "Until",
                            formatMinute(UiSettings.nightEnd),
                            onMinus = { UiSettings.chooseNightEnd(UiSettings.nightEnd - 30) },
                            onPlus = { UiSettings.chooseNightEnd(UiSettings.nightEnd + 30) },
                        ),
                        SettingStepper(
                            "Apps at night",
                            "${UiSettings.nightApps}",
                            onMinus = { UiSettings.chooseNightApps(UiSettings.nightApps - 1) },
                            onPlus = { UiSettings.chooseNightApps(UiSettings.nightApps + 1) },
                        ),
                    ),
                    resetKeys = listOf(
                        "nightEnabled", "nightSkipUntil", "nightTint", "nightBrightness", "deepNight",
                        "nightStart", "nightEnd", "nightApps",
                    ),
                ),
                SettingSection(
                    "Home",
                    listOf(
                        SettingItem("Back up setup", null, "Save your home apps to a file") { actions.backupSetup() },
                        SettingItem("Restore setup", null, "Load a backup file") { actions.restoreSetup() },
                    ),
                ),
                SettingSection(
                    "Under the date",
                    listOf(
                        SettingItem("Weather", weatherLabel, "") { showWeather = true },
                        SettingItem("Bluetooth battery", if (btAllowed) "On" else "Off", "") {
                            if (btAllowed) openAppSettings(context) else bluetoothPermission?.let(btRequest::launch)
                        },
                    ),
                ),
                SettingSection(
                    "Daily",
                    listOf(
                        SettingChoice(
                            "Evening question",
                            listOf("On", "Off"),
                            if (UiSettings.moodEnabled) 0 else 1,
                        ) { UiSettings.chooseMoodEnabled(it == 0) },
                        SettingStepper(
                            "Screen time goal",
                            formatDuration(UiSettings.screenGoalMin * 60_000L),
                            onMinus = { UiSettings.chooseScreenGoal(UiSettings.screenGoalMin - 30) },
                            onPlus = { UiSettings.chooseScreenGoal(UiSettings.screenGoalMin + 30) },
                        ),
                        SettingChoice(
                            "Gentle reminder",
                            listOf("Off", "20 min", "30 min", "45 min"),
                            listOf(0, 20, 30, 45).indexOf(UiSettings.reminderMin).coerceAtLeast(0),
                        ) { UiSettings.chooseReminder(listOf(0, 20, 30, 45)[it]) },
                        SettingStepper(
                            "Apps while focusing",
                            "${UiSettings.focusApps}",
                            onMinus = { UiSettings.chooseFocusApps(UiSettings.focusApps - 1) },
                            onPlus = { UiSettings.chooseFocusApps(UiSettings.focusApps + 1) },
                        ),
                        SettingItem("Mood journal", null, "Your answers to the daily question") { showJournal = true },
                        SettingItem("Your days", null, "Screen time, unlocks, streaks, focus, mood") { showDashboard = true },
                    ),
                    resetKeys = listOf("moodEnabled", "screenGoalMin", "reminderMin", "focusApps"),
                ),
                SettingSection(
                    "Power",
                    listOf(
                        SettingChoice(
                            "Low power" + if (lowNow) " · active" else "",
                            listOf("Off", "With saver", "Always"),
                            UiSettings.powerMode.ordinal,
                        ) { UiSettings.choosePowerMode(PowerMode.entries[it]) },
                    ),
                    resetKeys = listOf("powerMode"),
                ),
            
                )
            },
            onDismiss = { showSettings = false },
        )
    }

    if (showWeather) {
        WeatherDialog(weather, onDismiss = { showWeather = false })
    }
    if (showDashboard) {
        DashboardSheet(onDismiss = { showDashboard = false })
    }
    if (showSwipePicker) {
        AppPickerSheet(
            title = "Swipe up opens",
            apps = apps,
            selected = UiSettings.swipeUpApp,
            defaultLabel = "Default browser",
            onPick = { UiSettings.chooseSwipeUpApp(it) },
            onDismiss = { showSwipePicker = false },
        )
    }
    if (showJournal) {
        MoodJournalDialog(
            store = moods,
            today = today,
            onAnswerNow = { showJournal = false; answerEarly = true; moods.unskip(today) },
            onDismiss = { showJournal = false },
        )
    }

    // GESTURES-OFF
    // if (showLockSetup) {
        // AlertDialog(
            // onDismissRequest = { showLockSetup = false },
            // title = { Text("Double-tap to lock") },
            // text = {
                // Text(
                    // "To lock the phone with a double-tap, turn on \"phone-UI gestures\" in " +
                        // "Accessibility → Installed apps.\n\n" +
                        // "If Android says the setting is restricted: open App info for phone-UI, " +
                        // "tap ⋮ → Allow restricted settings, then try again.",
                // )
            // },
            // confirmButton = {
                // TextButton(onClick = { showLockSetup = false; actions.openGestureSettings() }) { Text("Open settings") }
            // },
            // dismissButton = { TextButton(onClick = { showLockSetup = false }) { Text("Not now") } },
        // )
    // }
}

@Composable
private fun Clock(
    onTimeClick: (Rect?) -> Unit,
    onDateClick: (Rect?) -> Unit,
    under: @Composable () -> Unit,
    info: @Composable () -> Unit,
    fx: ClockFx,
    modifier: Modifier = Modifier,
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    // Seconds tick only while home is awake (not in low power or deep night).
    val seconds = UiSettings.showSeconds && !LocalLowPower.current

    LaunchedEffect(seconds) {
        while (true) {
            now = LocalDateTime.now()
            // Wake up right after the next second (or minute) boundary.
            if (seconds) delay(1000L - now.nano / 1_000_000 + 20)
            else delay((60 - now.second) * 1000L - now.nano / 1_000_000 + 50)
        }
    }

    Column(
        modifier.graphicsLayer {
            // Wake reveal: the clock rises in first.
            val r = revealStep(fx.reveal(), 0)
            translationY = (1f - r) * 10.dp.toPx()
            alpha = r
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val clockScale = UiSettings.clockScale
        val battery = rememberBatteryState()
        val style = UiSettings.batteryStyle
        // The night tint at night, white otherwise; the low-battery color below the threshold.
        val tint = batteryTint(battery.level)
        val fillAnim = if (style == BatteryStyle.FILL) rememberBatteryAnim(battery) else null
        val ink = LocalInk.current
        val time = @Composable {
            val is24 = UiSettings.clock24
            ClockFace(
                time = now.format(DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm", Locale.getDefault())),
                seconds = if (seconds) "%02d".format(now.second) else null,
                amPm = if (is24) null else now.format(DateTimeFormatter.ofPattern("a", Locale.ENGLISH)).lowercase(),
                fontSize = 68f * clockScale,
                color = ink,
                onClick = onTimeClick,
                modifier = Modifier
                    .onGloballyPositioned { fx.onCenter(it.boundsInWindow().center) }
                    .graphicsLayer { alpha = 1f - 0.2f * fx.breath() }
                    .shimmer(fx.shimmer, Color.White)
                    .then(if (fillAnim != null) Modifier.fillLevel({ fillAnim.shown.value }, tint) else Modifier),
            )
        }
        when (style) {
            BatteryStyle.RING -> {
                BatteryRing(battery = battery, modifier = Modifier.size(232.dp * clockScale), tint = tint) { time() }
                Spacer(Modifier.height(14.dp))
            }
            BatteryStyle.FILL, BatteryStyle.EDGE -> {
                // Fill: the digits are the battery. Edge: drawn around the screen by home.
                Spacer(Modifier.height(24.dp * clockScale))
                time()
                Spacer(Modifier.height(14.dp))
            }
            BatteryStyle.ARC -> {
                BatteryArc(battery, tint, Modifier.width(250.dp * clockScale).height(150.dp * clockScale)) { time() }
                Spacer(Modifier.height(14.dp))
            }
            BatteryStyle.HOURGLASS -> {
                Spacer(Modifier.height(24.dp * clockScale))
                time()
                BatteryHourglass(battery, tint, Modifier.padding(top = 2.dp, bottom = 12.dp).size(20.dp * clockScale, 34.dp * clockScale))
            }
            BatteryStyle.LINE -> {
                Spacer(Modifier.height(24.dp * clockScale))
                time()
                BatteryLine(battery, Modifier.width(150.dp * clockScale).height(18.dp), tint = tint)
                Spacer(Modifier.height(10.dp))
            }
            BatteryStyle.OFF -> {
                Spacer(Modifier.height(24.dp * clockScale))
                time()
                Spacer(Modifier.height(14.dp))
            }
        }
        // Midnight date: the old date drops away and the new one settles in.
        val dateText = now.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()))
        val dateColor = if (LocalNight.current) LocalNightTint.current.soft else Color(0xFFAAAAAA)
        AnimatedContent(
            targetState = dateText,
            transitionSpec = {
                if (!fx.midnight) EnterTransition.None togetherWith ExitTransition.None
                else (slideInVertically(tween(700, delayMillis = 250)) { -it } + fadeIn(tween(500, delayMillis = 250))) togetherWith
                    (slideOutVertically(tween(600)) { it * 2 } + fadeOut(tween(450)))
            },
            label = "date",
            modifier = Modifier.graphicsLayer { alpha = revealStep(fx.reveal(), 1) },
        ) { text ->
            PressableText(
                text = text,
                fontSize = 17f,
                weight = FontWeight.Normal,
                color = dateColor,
                onClick = onDateClick,
            )
        }
        under()
        Spacer(Modifier.height(10.dp))
        info()
    }
}

/** What the clock needs for its motion effects (each a cheap read during drawing). */
class ClockFx(
    val breath: () -> Float,
    val reveal: () -> Float,
    val shimmer: Boolean,
    val midnight: Boolean,
    val onCenter: (Offset) -> Unit,
)

/** Wake reveal, step [k] (0 clock, 1 date, 2 apps): each starts a little after the one before. */
internal fun revealStep(r: Float, k: Int): Float = (r * 1.6f - k * 0.3f).coerceIn(0f, 1f)

/** Fades content in and out (usable inside any layout scope). */
@Composable
private fun FadeVisibility(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(tween(600)), exit = fadeOut(tween(400))) { content() }
}

/** One quiet line under the date: weather, then each connected device's battery. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InfoLine(
    weather: WeatherNow?,
    devices: List<BtDevice>,
    faceDownToday: Long,
    weatherMoving: Boolean,
    screenOffToday: Long,
    onWeatherClick: () -> Unit,
    onWeatherLongClick: () -> Unit,
    onFaceDownClick: () -> Unit,
) {
    val gray = if (LocalNight.current) LocalNightTint.current.soft else Color(0xFFAAAAAA)
    Row(
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(26.dp).animateContentSize(),
    ) {
        AnimatedVisibility(weather != null, enter = fadeIn(tween(500)), exit = fadeOut()) {
            if (weather != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.combinedClickable(
                        interactionSource = null,
                        indication = null,
                        onClick = onWeatherClick,
                        onLongClick = onWeatherLongClick,
                    ),
                ) {
                    WeatherIcon(weather.sky, weather.isDay, size = 24.dp, color = Color.White, moving = weatherMoving)
                    Spacer(Modifier.width(7.dp))
                    Text("${weather.temperature}°", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Light)
                }
            }
        }
        devices.forEach { d ->
            key(d.address) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DeviceGlyph(d.kind, size = 16.dp, color = gray)
                    Spacer(Modifier.width(5.dp))
                    Text("${d.level}%", color = gray, fontSize = 15.sp)
                }
            }
        }
        // Screen-off time today (face-down time next to it once there is any); tap for details.
        if (screenOffToday >= 60_000L) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable(interactionSource = null, indication = null, onClick = onFaceDownClick),
            ) {
                ScreenOffGlyph(size = 16.dp, color = gray)
                Spacer(Modifier.width(5.dp))
                Text(formatDuration(screenOffToday), color = gray, fontSize = 15.sp)
            }
        }
        if (faceDownToday >= 60_000L) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable(interactionSource = null, indication = null, onClick = onFaceDownClick),
            ) {
                FaceDownGlyph(size = 16.dp, color = gray)
                Spacer(Modifier.width(5.dp))
                Text(formatDuration(faceDownToday), color = gray, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun WeatherDialog(weather: WeatherController, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var city by remember { mutableStateOf(weather.cityName.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val locationRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            scope.launch {
                busy = true
                weather.useLocation()
                busy = false
                if (weather.now == null) error = "Couldn't get your location. Is location turned on?" else onDismiss()
            }
        } else {
            error = "Location not allowed. You can type a city instead."
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Weather") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Temperatures come from Open-Meteo. Your city (or your approximate location, rounded to about 1 km) is sent to it to get the forecast.",
                    fontSize = 13.sp,
                    color = Color(0xFF999999),
                )
                OutlinedTextField(
                    value = city,
                    onValueChange = { city = it; error = null },
                    singleLine = true,
                    placeholder = { Text("City") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (city.isNotBlank()) scope.launch {
                            busy = true
                            val ok = weather.useCity(city)
                            busy = false
                            if (ok) onDismiss() else error = "City not found"
                        }
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    enabled = !busy && city.isNotBlank(),
                    onClick = {
                        scope.launch {
                            busy = true
                            val ok = weather.useCity(city)
                            busy = false
                            if (ok) onDismiss() else error = "City not found"
                        }
                    },
                ) { Text("Use this city") }
                TextButton(enabled = !busy, onClick = { locationRequest.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }) {
                    Text("Use my approximate location")
                }
                if (weather.mode != "off") {
                    TextButton(enabled = !busy, onClick = { weather.turnOff(); onDismiss() }) { Text("Turn weather off") }
                }
                error?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp) }
                if (busy) Text("Loading…", fontSize = 13.sp, color = Color(0xFF999999))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private fun openAppSettings(context: android.content.Context) {
    context.startActivity(
        android.content.Intent(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.fromParts("package", context.packageName, null),
        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

/** Text that sinks slightly under the finger and reports where it is, for the opening animation. */
@Composable
private fun PressableText(
    text: String,
    fontSize: Float,
    weight: FontWeight,
    color: Color,
    onClick: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.95f else 1f,
        spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "pressScale",
    )
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Text(
        text = text,
        color = color,
        fontSize = fontSize.sp,
        fontWeight = weight,
        modifier = modifier
            .onGloballyPositioned { coords = it }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (pressed) 0.75f else 1f
            }
            .clickable(interactionSource = interaction, indication = null) {
                onClick(coords?.takeIf { it.isAttached }?.boundsInWindow()?.toRect())
            },
    )
}

internal fun androidx.compose.ui.geometry.Rect.toRect() =
    Rect(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())

/**
 * The time, with the seconds small at its top right and am/pm small at its bottom right. The
 * small parts sit outside the time's own width, so the time stays centered.
 */
@Composable
private fun ClockFace(
    time: String,
    seconds: String?,
    amPm: String?,
    fontSize: Float,
    color: Color,
    onClick: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val small = (fontSize * 0.22f).coerceAtLeast(11f)
    androidx.compose.ui.layout.Layout(
        content = {
            PressableText(text = time, fontSize = fontSize, weight = FontWeight.Thin, color = color, onClick = onClick, modifier = modifier)
            if (seconds != null) Text(seconds, color = color.copy(alpha = 0.6f), fontSize = small.sp, fontWeight = FontWeight.Light)
            if (amPm != null) Text(amPm, color = color.copy(alpha = 0.6f), fontSize = small.sp, fontWeight = FontWeight.Light)
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val t = measurables[0].measure(loose)
        var i = 1
        val sec = if (seconds != null) measurables[i++].measure(loose) else null
        val ap = if (amPm != null) measurables[i].measure(loose) else null
        val gap = (3 * density).toInt()
        layout(t.width, t.height) {
            t.place(0, 0)
            sec?.place(t.width + gap, (t.height * 0.22f).toInt())
            ap?.place(t.width + gap, (t.height * 0.80f).toInt() - ap.height)
        }
    }
}

/** The battery's color: night tint or white, or the low-battery color once it runs low. */
@Composable
private fun batteryTint(level: Float): Color {
    val night = LocalNight.current
    val base = if (night) LocalNightTint.current.battery else Color.White
    if (!UiSettings.lowBatteryOn || level * 100f >= UiSettings.lowBatteryAt) return base
    val c = UiSettings.lowColor.color
    if (!night) return c
    val f = UiSettings.nightBrightness.coerceAtLeast(0.4f)
    return Color(c.red * f, c.green * f, c.blue * f)
}
