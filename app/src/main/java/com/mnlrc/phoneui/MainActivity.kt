package com.mnlrc.phoneui

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import com.mnlrc.phoneui.ui.Undo
import com.mnlrc.phoneui.ui.UndoBar
import com.mnlrc.phoneui.data.Reminder
import com.mnlrc.phoneui.data.Focus
import androidx.compose.runtime.LaunchedEffect
import com.mnlrc.phoneui.ui.NightGateOverlay
import com.mnlrc.phoneui.ui.NightGate
import com.mnlrc.phoneui.data.formatMinute
import com.mnlrc.phoneui.data.NightPalette
import com.mnlrc.phoneui.data.LocalNightTint
import com.mnlrc.phoneui.data.LocalDeepNight
import com.mnlrc.phoneui.data.DeepNight
import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ContentUris
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
// import android.provider.Settings  // GESTURES-OFF
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import com.mnlrc.phoneui.data.LocalInk
import com.mnlrc.phoneui.data.LocalNight
import com.mnlrc.phoneui.data.TextColor
import com.mnlrc.phoneui.data.UiSettings
import com.mnlrc.phoneui.data.rememberNightActive
import androidx.compose.runtime.getValue
import com.mnlrc.phoneui.data.LocalLowPower
import com.mnlrc.phoneui.data.rememberLowPowerActive
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mnlrc.phoneui.data.AppEntry
import com.mnlrc.phoneui.data.AppRepository
import com.mnlrc.phoneui.data.Backup
import com.mnlrc.phoneui.data.CalEvent
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import com.mnlrc.phoneui.data.Prefs
import com.mnlrc.phoneui.ui.HomeActions
import com.mnlrc.phoneui.ui.LauncherPager

class MainActivity : ComponentActivity(), HomeActions {

    private lateinit var prefs: Prefs
    private lateinit var repo: AppRepository
    private lateinit var widgetHost: AppWidgetHost
    private lateinit var widgetManager: AppWidgetManager
    private var unwatchApps: (() -> Unit)? = null

    // UI state shared with Compose.
    private var apps by mutableStateOf(emptyList<AppEntry>())
    private val favorites = mutableStateListOf<android.content.ComponentName>()
    private var widgetId by mutableIntStateOf(AppWidgetManager.INVALID_APPWIDGET_ID)

    /** Bumped when the Home button is pressed while the launcher is in front. */
    private var homeRequests by mutableIntStateOf(0)

    /** Bumped on every resume, so the app list can re-open the keyboard. */
    private var resumes by mutableIntStateOf(0)

    /** Set by the UI; run when the launcher goes to the background. */
    private val onBackground = mutableStateOf<(() -> Unit)?>(null)

    private var pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    private val bindWidget = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = pendingWidgetId
        if (result.resultCode == Activity.RESULT_OK && id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            configureOrFinish(id)
        } else {
            discardPending()
        }
    }

    private val exportSetup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Backup.toJson(favorites.toList()).toByteArray()) }
            toast("Setup saved")
        } catch (e: Exception) {
            toast("Couldn't save the backup")
        }
    }

    private val importSetup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        val restored = try {
            contentResolver.openInputStream(uri)!!.use { Backup.favoritesFrom(it.readBytes().decodeToString()) }
        } catch (_: Exception) {
            null
        }
        if (restored == null) {
            toast("That file isn't a phone-UI backup")
            return@registerForActivityResult
        }
        val installed = apps.map { it.component }.toSet()
        val kept = restored.filter { it in installed }.distinct().take(UiSettings.MAX_APPS)
        favorites.clear()
        favorites.addAll(kept)
        prefs.favorites = kept
        val missing = restored.size - kept.size
        toast(if (missing > 0) "Setup restored ($missing app(s) not installed)" else "Setup restored")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK),
        )
        super.onCreate(savedInstanceState)

        prefs = Prefs(this)
        repo = AppRepository(this)
        widgetManager = AppWidgetManager.getInstance(this)
        widgetHost = AppWidgetHost(this, WIDGET_HOST_ID)

        reloadApps()
        unwatchApps = repo.watch { reloadApps() }

        widgetId = prefs.calendarWidgetId.takeIf { widgetManager.getAppWidgetInfo(it) != null }
            ?: AppWidgetManager.INVALID_APPWIDGET_ID

        setContent {
            val night = rememberNightActive()
            val deep = if (night) UiSettings.deepNight else 0
            val tint = if (deep >= DeepNight.SLEEP) NightPalette.deep(UiSettings.nightBrightness)
            else NightPalette.of(UiSettings.nightTint, UiSettings.nightBrightness)
            val ink = when {
                night -> tint.ink
                else -> UiSettings.textColor.color
            }
            // Do Not Disturb follows level 3 while the launcher is open (and on screen on/off).
            LaunchedEffect(
                deep >= DeepNight.SLEEP, UiSettings.deepNight, UiSettings.nightEnabled,
                UiSettings.nightStart, UiSettings.nightEnd, UiSettings.nightSkipUntil,
            ) { DeepNight.syncDnd(this@MainActivity) }
            CompositionLocalProvider(
                LocalLowPower provides (rememberLowPowerActive() || deep >= DeepNight.STILL),
                LocalNight provides night,
                LocalDeepNight provides deep,
                LocalNightTint provides tint,
                LocalInk provides ink,
            ) {
            LauncherPager(
                apps = apps,
                favorites = favorites,
                homeRequests = homeRequests,
                resumes = resumes,
                onLaunch = ::launch,
                onToggleFavorite = ::toggleFavorite,
                homeActions = this,
                widgetId = widgetId,
                createWidgetView = ::createWidgetView,
                widgetProviders = ::calendarProviders,
                onPickWidget = ::pickWidget,
                onResetWidget = ::resetWidget,
                onBackground = onBackground,
            )
            nightGate?.let { NightGateOverlay(it) { nightGate = null } }
            androidx.compose.foundation.layout.Box(
                androidx.compose.ui.Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 28.dp),
                contentAlignment = androidx.compose.ui.Alignment.BottomCenter,
            ) { UndoBar() }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Reminder.launcherInFront = true
        Reminder.disarm(this)
        widgetHost.startListening()
    }

    override fun onStop() {
        // Off into an app (screen still on): the gentle reminder starts counting.
        Reminder.launcherInFront = false
        Reminder.arm(this)
        onBackground.value?.invoke()
        super.onStop()
        try {
            widgetHost.stopListening()
        } catch (_: Exception) {
        }
    }

    override fun onResume() {
        super.onResume()
        DeepNight.syncDnd(this)
        Focus.expireIfDone(this)
        resumes++
    }

    override fun onDestroy() {
        unwatchApps?.invoke()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Home button pressed: go back to the main menu.
        if (intent.hasCategory(Intent.CATEGORY_HOME) || intent.action == Intent.ACTION_MAIN) {
            homeRequests++
        }
    }

    // ---- Apps & favorites ----

    private fun reloadApps() {
        apps = repo.loadApps()
        val installed = apps.map { it.component }.toSet()
        val kept = prefs.favorites.filter { it in installed }
        favorites.clear()
        favorites.addAll(kept)
        prefs.favorites = kept
    }

    /**
     * Opens an app. With [bounds] (the tapped row, in window pixels) the app grows out of that spot;
     * without, the system default transition is used.
     */
    override fun launch(component: android.content.ComponentName, bounds: Rect?) {
        val label = apps.firstOrNull { it.component == component }?.label ?: "this app"
        nightGated(component.packageName, label) {
            if (!repo.launch(component, bounds, scaleUp(bounds))) toast("Couldn't open this app")
        }
    }

    /** Shown over everything during deep night (hold to open, or "not now"). */
    private var nightGate by mutableStateOf<NightGate?>(null)

    /**
     * Deep night: level 3 only lets through home's apps, the clock and the calendar; level 2 asks
     * for a short hold first. Otherwise opens right away.
     */
    private fun nightGated(pkg: String?, label: String, open: () -> Unit) {
        val level = DeepNight.levelNow()
        if (level >= DeepNight.SLEEP && (pkg == null || pkg !in DeepNight.allowedPackages(this, CLOCK_PACKAGES))) {
            nightGate = NightGate.Blocked("$label is asleep\nuntil ${formatMinute(UiSettings.nightEnd)}")
            return
        }
        if (level >= DeepNight.HOLD) {
            nightGate = NightGate.Hold(label, open)
            return
        }
        // Focus: apps other than the ones kept on home (and the clock and calendar) need a hold.
        if (Focus.active && (pkg == null || pkg !in focusPackages())) {
            nightGate = NightGate.Hold(label, open, hint = "focusing · hold to open")
            return
        }
        open()
    }

    /** What a focus session lets through without a hold: home's first apps, the clock, calendars. */
    private fun focusPackages(): Set<String> =
        favorites.take(UiSettings.focusApps).map { it.packageName }.toSet() + CLOCK_PACKAGES + DeepNight.CALENDARS

    private fun scaleUp(bounds: Rect?): Bundle? = bounds?.let {
        ActivityOptions.makeScaleUpAnimation(window.decorView, it.left, it.top, it.width(), it.height()).toBundle()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    /** Starts [intent], falling back to [fallback]; returns false if neither could be opened. */
    private fun start(intent: Intent, options: Bundle?, fallback: Intent? = null): Boolean {
        for (i in listOfNotNull(intent, fallback)) {
            try {
                startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options)
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    private fun toggleFavorite(app: AppEntry) {
        if (app.component in favorites) {
            removeFavorite(app.component)
            return
        }
        if (favorites.size >= UiSettings.maxApps) {
            Toast.makeText(this, "Home already has ${UiSettings.maxApps} apps. Remove one first (or allow more in settings).", Toast.LENGTH_SHORT).show()
            return
        }
        val before = favorites.toList()
        favorites.add(app.component)
        prefs.favorites = favorites.toList()
        Undo.offer("${app.label} added to home") { setFavorites(before) }
    }

    private fun setFavorites(list: List<android.content.ComponentName>) {
        favorites.clear()
        favorites.addAll(list)
        prefs.favorites = list
    }

    private fun labelOf(component: android.content.ComponentName) =
        apps.firstOrNull { it.component == component }?.label ?: "App"

    override fun removeFavorite(component: android.content.ComponentName) {
        val before = favorites.toList()
        favorites.remove(component)
        prefs.favorites = favorites.toList()
        Undo.offer("${labelOf(component)} removed") { setFavorites(before) }
    }

    override fun moveFavorite(from: Int, to: Int) {
        if (from !in favorites.indices || to !in favorites.indices || from == to) return
        val before = favorites.toList()
        favorites.add(to, favorites.removeAt(from))
        prefs.favorites = favorites.toList()
        Undo.offer("${labelOf(favorites[to])} moved") { setFavorites(before) }
    }

    // ---- Home gestures ----

    override fun openNotifications() {
        // GESTURES-OFF
        // if (LockService.openNotifications()) return
        // Without the accessibility service, use the status bar's own (hidden but long-standing) call.
        try {
            val sbm = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sbm)
        } catch (_: Exception) {
            toast("Couldn't open notifications")
        }
    }

    override fun openBrowser() {
        val anim = ActivityOptions.makeCustomAnimation(this, R.anim.slide_up_in, R.anim.fade_back).toBundle()
        // The app chosen in settings, if it is still installed; otherwise the default browser.
        val chosen = UiSettings.swipeUpApp?.let { ComponentName.unflattenFromString(it) }?.takeIf { c -> apps.any { it.component == c } }
        val label = chosen?.let { c -> apps.first { it.component == c }.label } ?: "The browser"
        nightGated(chosen?.packageName, label) {
            if (chosen != null && repo.launch(chosen, null, anim)) return@nightGated
            val browser = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
            val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"))
            if (!start(browser, anim, web)) toast("No browser found")
        }
    }

    override fun openClock(bounds: Rect?) {
        // Samsung's Clock doesn't always answer the standard "show alarms" request, so ask the
        // known clock apps by name first, then the standard request, then any app called "clock".
        val byPackage = CLOCK_PACKAGES.firstNotNullOfOrNull { packageManager.getLaunchIntentForPackage(it) }
        val byName = apps.firstOrNull { app ->
            val label = app.label.lowercase()
            CLOCK_NAMES.any { it in label }
        }?.let { Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(it.component) }
        val options = scaleUp(bounds)
        val ok = listOfNotNull(byPackage, Intent(AlarmClock.ACTION_SHOW_ALARMS), byName).any { start(it, options) }
        if (!ok) toast("No clock app found")
    }

    override fun openCalendarApp(bounds: Rect?) {
        val samsung = packageManager.getLaunchIntentForPackage(SAMSUNG_CALENDAR)
        val today = Intent(
            Intent.ACTION_VIEW,
            CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(System.currentTimeMillis().toString()).build(),
        )
        if (!start(samsung ?: today, scaleUp(bounds), today)) toast("No calendar app found")
    }

    // GESTURES-OFF
    // override fun canLock(): Boolean = LockService.isEnabled

    // override fun lockScreen() {
        // if (!LockService.lock()) toast("Turn on phone-UI gestures to lock with a double-tap")
    // }

    // override fun openGestureSettings() {
        // start(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), null)
    // }

    override fun openEvent(event: CalEvent, bounds: Rect?) {
        val intent = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.eventId))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end)
        if (!start(intent, scaleUp(bounds))) toast("No calendar app found")
    }

    override fun newEvent(date: LocalDate) {
        // Suggest the next full hour today, or 9:00 on another day.
        val now = LocalDateTime.now()
        val startAt = if (date == now.toLocalDate()) now.plusHours(1).withMinute(0).withSecond(0).withNano(0) else date.atTime(9, 0)
        val begin = startAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + 60 * 60 * 1000L)
        if (!start(intent, null)) toast("No calendar app found")
    }

    override fun backupSetup() = exportSetup.launch("phone-ui-setup.json")

    override fun restoreSetup() = importSetup.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))

    // ---- Calendar widget ----

    private fun calendarProviders(): List<AppWidgetProviderInfo> {
        val all = widgetManager.installedProviders
        val samsung = all.filter { it.provider.packageName == SAMSUNG_CALENDAR }
        if (samsung.isNotEmpty()) return samsung
        val calendars = all.filter { it.provider.packageName.contains("calendar", ignoreCase = true) }
        return calendars.ifEmpty { all }
    }

    private fun pickWidget(info: AppWidgetProviderInfo) {
        val id = widgetHost.allocateAppWidgetId()
        pendingWidgetId = id
        if (widgetManager.bindAppWidgetIdIfAllowed(id, info.provider)) {
            configureOrFinish(id)
        } else {
            // Ask the user once for permission to place widgets.
            bindWidget.launch(
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            )
        }
    }

    private fun configureOrFinish(id: Int) {
        val info = widgetManager.getAppWidgetInfo(id)
        if (info?.configure != null) {
            try {
                widgetHost.startAppWidgetConfigureActivityForResult(this, id, 0, REQUEST_CONFIGURE, null)
                return
            } catch (_: Exception) {
                // Some widgets don't really need configuration; fall through and use it as is.
            }
        }
        commitWidget(id)
    }

    @Deprecated("Needed for AppWidgetHost.startAppWidgetConfigureActivityForResult")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CONFIGURE) {
            val id = pendingWidgetId
            if (resultCode == Activity.RESULT_OK && id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                commitWidget(id)
            } else {
                discardPending()
            }
        }
    }

    private fun commitWidget(id: Int) {
        val old = widgetId
        if (old != AppWidgetManager.INVALID_APPWIDGET_ID && old != id) widgetHost.deleteAppWidgetId(old)
        pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        prefs.calendarWidgetId = id
        widgetId = id
    }

    private fun discardPending() {
        if (pendingWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) widgetHost.deleteAppWidgetId(pendingWidgetId)
        pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    }

    private fun resetWidget() {
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) widgetHost.deleteAppWidgetId(widgetId)
        prefs.calendarWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    }

    private fun createWidgetView(id: Int): AppWidgetHostView? {
        val info = widgetManager.getAppWidgetInfo(id) ?: return null
        return widgetHost.createView(applicationContext, id, info)
    }

    companion object {
        private val CLOCK_PACKAGES = listOf(
            "com.sec.android.app.clockpackage", // Samsung Clock
            "com.google.android.deskclock",     // Google Clock
            "com.android.deskclock",            // Android's own clock
        )
        private val CLOCK_NAMES = listOf("clock", "horloge", "klok", "uhr")
        private const val WIDGET_HOST_ID = 1024
        private const val REQUEST_CONFIGURE = 7
        private const val SAMSUNG_CALENDAR = "com.samsung.android.calendar"
    }
}
