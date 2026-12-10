package com.mnlrc.phoneui.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/** When low power mode applies. */
enum class PowerMode(val label: String) {
    OFF("Off"),
    WITH_SAVER("With battery saver"),
    ALWAYS("Always"),
}

/** Where the home apps sit. */
enum class HomeAlign(val label: String) { LEFT("Left"), CENTER("Center"), RIGHT("Right") }

/** How the battery is drawn around the clock. */
enum class BatteryStyle(val label: String) { RING("Ring"), LINE("Line"), OFF("Off") }

/** Color of the main text (clock, apps). */
enum class TextColor(val label: String, val color: Color) {
    WHITE("White", Color(0xFFFFFFFF)),
    WARM("Warm", Color(0xFFFFE8CC)),
    DIM("Dim grey", Color(0xFF9A9A9A)),
}

/**
 * Home's motion effects ("Motion" in settings). [constant] ones run all the time while home is on
 * screen (at a low frame rate); the others play briefly when something happens.
 */
enum class Fx(val label: String, val constant: Boolean, val default: Boolean = true) {
    BREATHING("Breathing clock", true),
    SHIMMER("Shimmer", true),
    GLOW("Time glow", true),
    SKY("Sky", true),
    AURORA("Night aurora", true),
    CONSTELLATION("Unlock stars", true),
    WAKE("Wake reveal", false),
    MIDNIGHT("Midnight date", false),
    RIPPLES("Touch ripples", false),
}

/** What the small line under the clock shows. */
enum class UnderClock(val label: String) { NONE("Nothing"), ALARM("Next alarm"), EVENT("Next event") }

/**
 * Night mode palettes: [ink] for the main text, [soft] for secondary text (date, info line),
 * [battery] for the ring or line. All are dimmed, so night turns the lights down.
 */
enum class NightTint(val label: String, val base: Color) {
    MONO("Grey", Color(0xFFE6E6E6)),
    SEPIA("Sepia", Color(0xFFFFD9A8)),
    AMBER("Amber", Color(0xFFFFB13B)),
    RED("Red", Color(0xFFFF4B3E)),
    ROSE("Rose", Color(0xFFFF6FA5)),
    VIOLET("Violet", Color(0xFFB07CFF)),
    BLUE("Blue", Color(0xFF5C8DFF)),
    TEAL("Teal", Color(0xFF34E0C8)),
    GREEN("Green", Color(0xFF7BE07A)),
}

/** The night colors actually used: the chosen tint at the chosen brightness. */
data class NightPalette(val ink: Color, val soft: Color, val battery: Color) {
    companion object {
        fun of(tint: NightTint, brightness: Float): NightPalette {
            fun dim(f: Float) = tint.base.let { Color(it.red * f, it.green * f, it.blue * f) }
            val b = brightness.coerceIn(0.1f, 1f)
            return NightPalette(ink = dim(b), soft = dim(b * 0.62f), battery = dim(b * 0.8f))
        }

        /** Deep night level 3: red, never brighter than half. */
        fun deep(brightness: Float): NightPalette = of(NightTint.RED, minOf(brightness, 0.5f) * 0.85f)
    }
}

/** How today's unlocks are drawn on home (the day constellation). */
enum class StarStyle(val label: String) {
    POINTS("Points"),
    STARS("Stars"),
    FIREFLIES("Fireflies"),
    LINES("Lines"),
}

/** Launcher-wide display settings. */
object UiSettings {
    private lateinit var app: Context
    private val sp by lazy { app.getSharedPreferences("ui", Context.MODE_PRIVATE) }

    var powerMode by mutableStateOf(PowerMode.WITH_SAVER)
        private set

    /** Size of the home apps and the settings text. 1 = default (20% smaller than the first versions). */
    var textScale by mutableFloatStateOf(1f)
        private set

    /** Size of the clock (and its battery ring). 1 = default. */
    var clockScale by mutableFloatStateOf(1f)
        private set

    var homeAlign by mutableStateOf(HomeAlign.RIGHT)
        private set

    /** Show the evening question on home. */
    var moodEnabled by mutableStateOf(true)
        private set

    var batteryStyle by mutableStateOf(BatteryStyle.RING)
        private set

    fun init(context: Context) {
        app = context.applicationContext
        powerMode = runCatching { PowerMode.valueOf(sp.getString("powerMode", null)!!) }.getOrDefault(PowerMode.WITH_SAVER)
        textScale = sp.getFloat("textScale", 1f).coerceIn(TEXT_RANGE)
        clockScale = sp.getFloat("clockScale", 1f).coerceIn(CLOCK_RANGE)
        homeAlign = runCatching { HomeAlign.valueOf(sp.getString("homeAlign", null)!!) }.getOrDefault(HomeAlign.RIGHT)
        moodEnabled = sp.getBoolean("moodEnabled", true)
        batteryStyle = runCatching { BatteryStyle.valueOf(sp.getString("batteryStyle", null)!!) }.getOrDefault(BatteryStyle.RING)
        loadMore()
    }

    /** Live while a slider moves; [save] when the finger lifts (avoids a disk write per frame). */
    fun changeTextScale(v: Float, save: Boolean) {
        textScale = v.coerceIn(TEXT_RANGE)
        if (save) sp.edit().putFloat("textScale", textScale).apply()
    }

    fun changeClockScale(v: Float, save: Boolean) {
        clockScale = v.coerceIn(CLOCK_RANGE)
        if (save) sp.edit().putFloat("clockScale", clockScale).apply()
    }

    fun chooseHomeAlign(a: HomeAlign) {
        homeAlign = a
        sp.edit().putString("homeAlign", a.name).apply()
    }

    fun chooseMoodEnabled(on: Boolean) {
        moodEnabled = on
        sp.edit().putBoolean("moodEnabled", on).apply()
    }

    fun chooseBatteryStyle(style: BatteryStyle) {
        batteryStyle = style
        sp.edit().putString("batteryStyle", style.name).apply()
    }

    var textColor by mutableStateOf(TextColor.WHITE)
        private set

    /** How many apps home shows (1..7). */
    var maxApps by mutableIntStateOf(5)
        private set

    var underClock by mutableStateOf(UnderClock.NONE)
        private set

    /** App opened by swiping up on home (flattened component), or null for the default browser. */
    var swipeUpApp by mutableStateOf<String?>(null)
        private set

    // Night mode: from [nightStart] to [nightEnd] (minutes after midnight), the text dims to a warm
    // grey, the battery turns amber and home shows only [nightApps] apps.
    var nightEnabled by mutableStateOf(false)
        private set
    var nightStart by mutableIntStateOf(22 * 60)
        private set
    var nightEnd by mutableIntStateOf(7 * 60)
        private set
    var nightApps by mutableIntStateOf(2)
        private set
    var nightTint by mutableStateOf(NightTint.MONO)
        private set

    /** How bright the night colors are (0.1..1). */
    var nightBrightness by mutableFloatStateOf(0.55f)
        private set

    /** Until when tonight's night mode is skipped (epoch millis, 0 = not skipped). */
    var nightSkipUntil by mutableLongStateOf(0L)
        private set

    /** Visibility of the sky gradient and the time glow (0..1). */
    var skyLevel by mutableFloatStateOf(0.5f)
        private set
    var glowLevel by mutableFloatStateOf(0.5f)
        private set

    private val fx = mutableStateMapOf<Fx, Boolean>()

    /** Is this motion effect turned on? */
    fun fxOn(f: Fx): Boolean = fx[f] ?: f.default

    var starStyle by mutableStateOf(StarStyle.POINTS)
        private set

    fun chooseStarStyle(s: StarStyle) { starStyle = s; sp.edit().putString("starStyle", s.name).apply() }

    fun chooseFx(f: Fx, on: Boolean) { fx[f] = on; sp.edit().putBoolean("fx_${f.name}", on).apply() }

    /** Deep night level 0..3 (see DeepNight). */
    var deepNight by mutableIntStateOf(0)
        private set

    private fun loadMore() {
        textColor = runCatching { TextColor.valueOf(sp.getString("textColor", null)!!) }.getOrDefault(TextColor.WHITE)
        maxApps = sp.getInt("maxApps", 5).coerceIn(1, MAX_APPS)
        underClock = runCatching { UnderClock.valueOf(sp.getString("underClock", null)!!) }.getOrDefault(UnderClock.NONE)
        swipeUpApp = sp.getString("swipeUpApp", null)
        nightEnabled = sp.getBoolean("nightEnabled", false)
        nightStart = sp.getInt("nightStart", 22 * 60)
        nightEnd = sp.getInt("nightEnd", 7 * 60)
        nightApps = sp.getInt("nightApps", 2).coerceIn(1, MAX_APPS)
        deepNight = sp.getInt("deepNight", 0).coerceIn(0, 3)
        Fx.entries.forEach { fx[it] = sp.getBoolean("fx_${it.name}", it.default) }
        starStyle = runCatching { StarStyle.valueOf(sp.getString("starStyle", null)!!) }.getOrDefault(StarStyle.POINTS)
        nightBrightness = sp.getFloat("nightBrightness", 0.55f)
        nightSkipUntil = sp.getLong("nightSkipUntil", 0L)
        skyLevel = sp.getFloat("skyLevel", 0.5f)
        glowLevel = sp.getFloat("glowLevel", 0.5f)
        nightTint = runCatching { NightTint.valueOf(sp.getString("nightTint", null)!!) }.getOrDefault(NightTint.MONO)
    }

    fun chooseTextColor(c: TextColor) { textColor = c; sp.edit().putString("textColor", c.name).apply() }
    fun chooseMaxApps(n: Int) { maxApps = n.coerceIn(1, MAX_APPS); sp.edit().putInt("maxApps", maxApps).apply() }
    fun chooseUnderClock(u: UnderClock) { underClock = u; sp.edit().putString("underClock", u.name).apply() }
    fun chooseSwipeUpApp(component: String?) { swipeUpApp = component; sp.edit().putString("swipeUpApp", component).apply() }
    /**
     * Turning night mode off while a night is under way only skips the rest of that night: it
     * comes back on its own the next evening. Turning it off outside the night window disables it.
     */
    fun chooseNightEnabled(on: Boolean) {
        if (!on && nightEnabled && inNightWindow(nowMinute())) {
            nightSkipUntil = currentNightEnd()
            sp.edit().putLong("nightSkipUntil", nightSkipUntil).apply()
            return
        }
        nightEnabled = on
        nightSkipUntil = 0L
        sp.edit().putBoolean("nightEnabled", on).putLong("nightSkipUntil", 0L).apply()
    }

    /** Night mode is on but skipped for the rest of tonight. */
    val nightSkipped: Boolean get() = nightEnabled && System.currentTimeMillis() < nightSkipUntil

    /** End of the night window that's under way now (epoch millis). */
    private fun currentNightEnd(): Long {
        val now = java.time.LocalDateTime.now()
        var end = now.toLocalDate().atTime(nightEnd / 60, nightEnd % 60)
        if (!end.isAfter(now)) end = end.plusDays(1)
        return end.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private fun nowMinute(): Int = java.time.LocalTime.now().let { it.hour * 60 + it.minute }

    fun changeNightBrightness(v: Float, save: Boolean) {
        nightBrightness = v.coerceIn(0.1f, 1f)
        if (save) sp.edit().putFloat("nightBrightness", nightBrightness).apply()
    }

    fun changeSkyLevel(v: Float, save: Boolean) {
        skyLevel = v.coerceIn(0f, 1f)
        if (save) sp.edit().putFloat("skyLevel", skyLevel).apply()
    }

    fun changeGlowLevel(v: Float, save: Boolean) {
        glowLevel = v.coerceIn(0f, 1f)
        if (save) sp.edit().putFloat("glowLevel", glowLevel).apply()
    }
    fun chooseNightStart(min: Int) { nightStart = Math.floorMod(min, 24 * 60); sp.edit().putInt("nightStart", nightStart).apply() }
    fun chooseNightEnd(min: Int) { nightEnd = Math.floorMod(min, 24 * 60); sp.edit().putInt("nightEnd", nightEnd).apply() }
    fun chooseDeepNight(level: Int) { deepNight = level.coerceIn(0, 3); sp.edit().putInt("deepNight", deepNight).apply() }
    fun chooseNightTint(t: NightTint) { nightTint = t; sp.edit().putString("nightTint", t.name).apply() }
    fun chooseNightApps(n: Int) { nightApps = n.coerceIn(1, MAX_APPS); sp.edit().putInt("nightApps", nightApps).apply() }

    /** Is [minuteOfDay] inside the night window (which may cross midnight)? */
    fun isNight(minuteOfDay: Int): Boolean {
        if (nightSkipped) return false
        return inNightWindow(minuteOfDay)
    }

    /** Is [minuteOfDay] inside the night window (night mode on, skip ignored)? */
    fun inNightWindow(minuteOfDay: Int): Boolean {
        if (!nightEnabled || nightStart == nightEnd) return false
        return if (nightStart < nightEnd) minuteOfDay in nightStart until nightEnd
        else minuteOfDay >= nightStart || minuteOfDay < nightEnd
    }

    const val MAX_APPS = 7

    val TEXT_RANGE = 0.7f..1.5f
    val CLOCK_RANGE = 0.6f..1.4f

    fun choosePowerMode(mode: PowerMode) {
        powerMode = mode
        sp.edit().putString("powerMode", mode.name).apply()
    }
}

/**
 * True while low power mode is on: continuous animations stop (weather icon, charging comet),
 * and one-shot transitions jump straight to their end.
 */
val LocalLowPower = compositionLocalOf { false }

/** Whether low power mode applies right now, following the phone's battery saver when asked to. */
@Composable
fun rememberLowPowerActive(): Boolean {
    val context = LocalContext.current
    val power = remember { context.getSystemService(PowerManager::class.java) }
    var saver by remember { mutableStateOf(power.isPowerSaveMode) }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                saver = power.isPowerSaveMode
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    return when (UiSettings.powerMode) {
        PowerMode.OFF -> false
        PowerMode.ALWAYS -> true
        PowerMode.WITH_SAVER -> saver
    }
}

/** [spec] normally, or an instant jump in low power mode. */
@Composable
fun <T> motion(spec: AnimationSpec<T>): AnimationSpec<T> = if (LocalLowPower.current) snap() else spec

/** True while night mode is on (follows the clock, checked every minute). */
val LocalNight = compositionLocalOf { false }

/** The main text color: the chosen one, or the night tint while night mode is on. */
val LocalInk = compositionLocalOf { Color.White }

@Composable
fun rememberNightActive(): Boolean {
    var minute by remember { mutableIntStateOf(java.time.LocalTime.now().let { it.hour * 60 + it.minute }) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = java.time.LocalTime.now()
            minute = now.hour * 60 + now.minute
            delay((60 - now.second) * 1000L + 50)
        }
    }
    return UiSettings.isNight(minute)
}

/** "22:00" for a minute of the day. */
fun formatMinute(min: Int): String = "%02d:%02d".format(min / 60, min % 60)
