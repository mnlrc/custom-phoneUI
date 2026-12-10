package com.mnlrc.phoneui.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A short, soft double buzz (the only thing the reminders and focus ever do). */
fun gentleBuzz(context: Context) {
    runCatching {
        @Suppress("DEPRECATION")
        val v = context.getSystemService(Vibrator::class.java) ?: return
        v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 35, 140, 35), -1))
    }
}

/**
 * A focus session, started by searching "focus" in the app list: home keeps only its first few
 * apps, the app list rests and other apps need a hold to open. Timed (ends by itself with a buzz)
 * or without a limit (ended by holding "end focus" on home). Each session is logged per day.
 */
object Focus {
    const val NO_LIMIT = Long.MAX_VALUE

    private lateinit var prefs: SharedPreferences

    /** When the session started (0 = no session). */
    var startedAt by mutableLongStateOf(0L)
        private set

    /** When it ends ([NO_LIMIT] = until ended by hand). */
    var until by mutableLongStateOf(0L)
        private set

    /** Bumped when the logs change. */
    var version by mutableIntStateOf(0)
        private set

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("focus", Context.MODE_PRIVATE)
        startedAt = prefs.getLong("startedAt", 0L)
        until = prefs.getLong("until", 0L)
        expireIfDone(context)
    }

    val active: Boolean get() = startedAt > 0L && (until == NO_LIMIT || System.currentTimeMillis() < until)

    /** Starts a session of [minutes] (null = no limit). */
    fun start(context: Context, minutes: Int?) {
        val now = System.currentTimeMillis()
        startedAt = now
        until = minutes?.let { now + it * 60_000L } ?: NO_LIMIT
        prefs.edit().putLong("startedAt", startedAt).putLong("until", until).apply()
        schedule(context)
    }

    /** Ends the session now (or at its planned end) and logs it. */
    fun end(context: Context) {
        if (startedAt <= 0L) return
        val end = minOf(System.currentTimeMillis(), until)
        log(startedAt, end)
        startedAt = 0L
        until = 0L
        prefs.edit().remove("startedAt").remove("until").apply()
        schedule(context)
    }

    /** A timed session whose end has passed: log it and buzz once. */
    fun expireIfDone(context: Context): Boolean {
        if (startedAt > 0L && until != NO_LIMIT && System.currentTimeMillis() >= until) {
            end(context)
            return true
        }
        return false
    }

    private fun log(from: Long, to: Long) {
        if (to <= from) return
        val zone = ZoneId.systemDefault()
        val day = Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
        val minutes = ((to - from) / 60_000L).toInt()
        prefs.edit()
            .putInt("min:$day", prefs.getInt("min:$day", 0) + minutes)
            .putInt("count:$day", prefs.getInt("count:$day", 0) + 1)
            .apply()
        version++
    }

    fun minutesOn(day: LocalDate): Int = if (::prefs.isInitialized) prefs.getInt("min:$day", 0) else 0
    fun countOn(day: LocalDate): Int = if (::prefs.isInitialized) prefs.getInt("count:$day", 0) else 0

    private fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context, 1, Intent(context, FocusReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am.cancel(pi)
        if (startedAt > 0L && until != NO_LIMIT) {
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, pi) }
        }
    }
}

/** A timed focus session has ended. */
class FocusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Focus.init(context)
        if (Focus.expireIfDone(context)) gentleBuzz(context)
    }
}

/**
 * The gentle reminder: after [UiSettings.reminderMin] minutes away from home with the screen on
 * (so, in some app), one soft buzz; then again after the same time if you're still there.
 */
object Reminder {
    /** True while the launcher is in front. */
    @Volatile var launcherInFront = false

    private fun intent(context: Context) = PendingIntent.getBroadcast(
        context, 2, Intent(context, ReminderReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun arm(context: Context) {
        val minutes = UiSettings.reminderMin
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(intent(context))
        if (minutes <= 0 || launcherInFront) return
        if (context.getSystemService(PowerManager::class.java)?.isInteractive != true) return
        runCatching {
            am.set(AlarmManager.RTC, System.currentTimeMillis() + minutes * 60_000L, intent(context))
        }
    }

    fun disarm(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(intent(context))
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val on = context.getSystemService(PowerManager::class.java)?.isInteractive == true
        if (!on || Reminder.launcherInFront) return
        gentleBuzz(context)
        Reminder.arm(context)
    }
}
