package com.mnlrc.phoneui.data

import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.telecom.TelecomManager
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.time.LocalTime

/**
 * Deep night: optional extra steps on top of night mode, active only during the night window.
 *
 * 1. Still: no animations.
 * 2. Hold: opening an app needs a short hold.
 * 3. Sleep: dim red text; home shows only WhatsApp, Phone and Messages; the app list and search
 *    are locked; the calendar and the clock (alarms) stay reachable; Do Not Disturb is turned on;
 *    and you can "park a thought" for the morning.
 *
 * Each level includes the ones below it.
 */
object DeepNight {
    const val STILL = 1
    const val HOLD = 2
    const val SLEEP = 3

    val LABELS = listOf("Off", "Still", "Hold", "Sleep")
    val DESCRIPTIONS = listOf(
        "Night mode only",
        "No animations",
        "No animations · hold to open apps",
        "Dim red · only WhatsApp, Phone, Messages from home · no app list · Do Not Disturb",
    )

    private val WHATSAPP = setOf("com.whatsapp", "com.whatsapp.w4b")
    private val DIALERS = setOf("com.samsung.android.dialer", "com.google.android.dialer", "com.android.dialer")
    private val MESSAGES = setOf("com.samsung.android.messaging", "com.google.android.apps.messaging", "com.android.mms")
    private val CALENDARS = setOf("com.samsung.android.calendar", "com.google.android.calendar", "com.android.calendar")

    private lateinit var prefs: SharedPreferences

    /** Bumped when the parked thought changes. */
    var version by mutableIntStateOf(0)
        private set

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("deepnight", Context.MODE_PRIVATE)
    }

    /** The deep night level right now (0 outside the night window). */
    fun levelNow(): Int {
        val now = LocalTime.now()
        return if (UiSettings.isNight(now.hour * 60 + now.minute)) UiSettings.deepNight else 0
    }

    /** Apps shown on home at level 3: WhatsApp, the phone app and the messages app. */
    fun homePackages(context: Context): Set<String> {
        val dialer = runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
        val sms = runCatching { android.provider.Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        return WHATSAPP + DIALERS + MESSAGES + listOfNotNull(dialer, sms)
    }

    /** Apps that can still be opened at level 3: home's, the clock (alarms) and the calendar. */
    fun allowedPackages(context: Context, clockPackages: List<String>): Set<String> =
        homePackages(context) + clockPackages + CALENDARS

    // --- Do Not Disturb -------------------------------------------------------------------------

    fun canSetDnd(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true

    /** Opens the system page where Do Not Disturb access is granted. */
    fun askDndAccess(context: Context) {
        runCatching {
            context.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** Which night the window under way belongs to (the date it started), or null outside it. */
    private fun nightKey(): String? {
        val now = java.time.LocalDateTime.now()
        val minute = now.hour * 60 + now.minute
        if (!UiSettings.isNight(minute)) return null
        val crossesMidnight = UiSettings.nightStart > UiSettings.nightEnd
        val started = if (crossesMidnight && minute < UiSettings.nightEnd) now.toLocalDate().minusDays(1) else now.toLocalDate()
        return started.toString()
    }

    /**
     * Turns Do Not Disturb (priority only) on once per night when level 3 starts, and back off when
     * the night ends, but only if this app turned it on: a DND you set yourself is left alone, and
     * if you turn it off in the middle of the night it stays off until the next night.
     * Also schedules the next check, so it happens even when the phone sits untouched.
     */
    fun syncDnd(context: Context) {
        if (!::prefs.isInitialized) init(context)
        scheduleNextCheck(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.isNotificationPolicyAccessGranted) return
        val key = if (UiSettings.deepNight >= SLEEP) nightKey() else null
        val doneFor = prefs.getString("dndFor", null)
        val ours = prefs.getBoolean("dndOurs", false)
        runCatching {
            if (key != null && doneFor != key) {
                val wasOff = nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
                if (wasOff) nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                prefs.edit().putString("dndFor", key).putBoolean("dndOurs", wasOff).apply()
            } else if (key == null && doneFor != null) {
                if (ours && nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) {
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                }
                prefs.edit().remove("dndFor").remove("dndOurs").apply()
            }
        }
    }

    /** Wakes the app shortly after the next night start or end (inexact, works in doze). */
    private fun scheduleNextCheck(context: Context) {
        val am = context.getSystemService(android.app.AlarmManager::class.java) ?: return
        val intent = android.app.PendingIntent.getBroadcast(
            context, 0,
            android.content.Intent(context, DndReceiver::class.java),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am.cancel(intent)
        if (UiSettings.deepNight < SLEEP || !UiSettings.nightEnabled) return
        val now = java.time.LocalDateTime.now()
        fun next(minute: Int): java.time.LocalDateTime {
            var t = now.toLocalDate().atTime(minute / 60, minute % 60)
            if (!t.isAfter(now)) t = t.plusDays(1)
            return t
        }
        val at = minOf(next(UiSettings.nightStart), next(UiSettings.nightEnd)).plusSeconds(20)
        val millis = at.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        runCatching { am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, millis, intent) }
    }

    // --- Parked thought: written at night, shown in the morning ---------------------------------

    /** The parked thought, whatever the time. */
    fun parked(): String? = prefs.getString("parked", null)?.takeIf { it.isNotBlank() }

    /** The parked thought once its morning has come (the end of the night it was written in). */
    fun parkedForMorning(): String? =
        parked()?.takeIf { System.currentTimeMillis() >= prefs.getLong("parkedRelease", 0L) }

    fun park(text: String) {
        val t = text.trim()
        if (t.isEmpty()) { clearParked(); return }
        // Shown from the end of tonight's window, even if night mode is skipped meanwhile.
        val now = java.time.LocalDateTime.now()
        var release = now.toLocalDate().atTime(UiSettings.nightEnd / 60, UiSettings.nightEnd % 60)
        if (!release.isAfter(now)) release = release.plusDays(1)
        prefs.edit()
            .putString("parked", t)
            .putLong("parkedRelease", release.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
            .apply()
        version++
    }

    fun clearParked() {
        prefs.edit().remove("parked").remove("parkedRelease").apply()
        version++
    }
}

/** Runs the Do Not Disturb check at the start and end of the night. */
class DndReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: android.content.Intent) {
        // The app's process (and its settings) is already up: PhoneUiApp runs first.
        DeepNight.syncDnd(context)
    }
}

/** The deep night level in effect (0 outside the night window). */
val LocalDeepNight = compositionLocalOf { 0 }

/** The night palette in effect (deep red at level 3). */
val LocalNightTint = compositionLocalOf { NightPalette.of(NightTint.MONO, 0.55f) }
