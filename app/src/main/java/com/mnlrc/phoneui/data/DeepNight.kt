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

    /**
     * Turns Do Not Disturb (priority only) on when level 3 starts, and back off when it ends, but
     * only if this app turned it on: a DND you set yourself is left alone.
     */
    fun syncDnd(context: Context) {
        if (!::prefs.isInitialized) init(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.isNotificationPolicyAccessGranted) return
        val sleeping = levelNow() >= SLEEP
        val byUs = prefs.getBoolean("dndByUs", false)
        runCatching {
            if (sleeping && !byUs && nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                prefs.edit().putBoolean("dndByUs", true).apply()
            } else if (!sleeping && byUs) {
                if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                }
                prefs.edit().putBoolean("dndByUs", false).apply()
            }
        }
    }

    // --- Parked thought: written at night, shown in the morning ---------------------------------

    fun parked(): String? = prefs.getString("parked", null)?.takeIf { it.isNotBlank() }

    fun park(text: String) {
        prefs.edit().putString("parked", text.trim()).apply()
        version++
    }

    fun clearParked() {
        prefs.edit().remove("parked").apply()
        version++
    }
}

/** The deep night level in effect (0 outside the night window). */
val LocalDeepNight = compositionLocalOf { 0 }

/** The night palette in effect (deep red at level 3). */
val LocalNightTint = compositionLocalOf { NightTint.MONO }
