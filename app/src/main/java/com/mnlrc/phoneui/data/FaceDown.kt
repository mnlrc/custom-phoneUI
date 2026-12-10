package com.mnlrc.phoneui.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import org.json.JSONArray
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.sqrt

/** One stretch of time the phone lay face down, in epoch millis. */
data class FaceDownSession(val start: Long, val end: Long) {
    val millis get() = end - start
}

/**
 * Times how long the phone lies face down.
 *
 * It doesn't keep the phone awake to watch the sensors. Instead it looks at the phone's position
 * at two moments: when the screen turns off (is it lying face down? then a session starts) and when
 * the screen turns back on (still face down, e.g. a notification lit it? keep going; otherwise the
 * session ends). If the phone has a "significant motion" sensor, picking it up and walking away
 * also ends the session, even if the screen stays off.
 *
 * It runs inside the launcher's process, which Android keeps alive because it's the home app.
 */
object FaceDownTracker {
    private const val MIN_SESSION_MS = 60_000L
    private const val KEEP_DAYS = 120L

    /** Bumped whenever the stored sessions change, so the UI can redraw. */
    var version by mutableIntStateOf(0)
        private set

    private lateinit var app: Context
    private val prefs by lazy { app.getSharedPreferences("facedown", Context.MODE_PRIVATE) }
    private val sensors by lazy { app.getSystemService(SensorManager::class.java) }
    private val main = Handler(Looper.getMainLooper())
    private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        // The first day with complete logs (used to show screen time only for whole days).
        if (!prefs.contains("since")) prefs.edit().putString("since", LocalDate.now().toString()).apply()
        if (!prefs.contains("sinceAt")) prefs.edit().putLong("sinceAt", System.currentTimeMillis()).apply()
        ContextCompat.registerReceiver(
            app,
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    when (intent.action) {
                        Intent.ACTION_SCREEN_OFF -> { markScreenOff(); onScreenOff(); DeepNight.syncDnd(c); Reminder.disarm(c) }
                        Intent.ACTION_SCREEN_ON -> { markScreenOn(); onScreenOn(); DeepNight.syncDnd(c); screenOns++ }
                    }
                }
            },
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // "Unlocked" is registered on its own and exported: some Android versions don't deliver
        // it to a not-exported receiver. Only the system can send it (protected broadcast).
        ContextCompat.registerReceiver(
            app,
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    if (intent.action == Intent.ACTION_USER_PRESENT) {
                        markUnlock(); screenOns++
                        // Unlocked straight into an app: the reminder counts from now.
                        if (!Reminder.launcherInFront) Reminder.arm(c)
                    }
                }
            },
            IntentFilter(Intent.ACTION_USER_PRESENT),
            ContextCompat.RECEIVER_EXPORTED,
        )
    }

    // --- Screen-off time: every stretch with the screen off, summed per day (split at midnight). ---

    private fun markScreenOff() {
        if (prefs.getLong("offSince", 0L) == 0L) prefs.edit().putLong("offSince", System.currentTimeMillis()).apply()
    }

    private fun markScreenOn() {
        val now = System.currentTimeMillis()
        val since = prefs.getLong("offSince", 0L)
        val zone = ZoneId.systemDefault()
        val edit = prefs.edit().remove("offSince")
        val today = LocalDate.now(zone)
        edit.putInt("wakes:$today", prefs.getInt("wakes:$today", 0) + 1)
        if (since in 1 until now) {
            var day = Instant.ofEpochMilli(since).atZone(zone).toLocalDate()
            while (!day.isAfter(today)) {
                val from = maxOf(since, day.atStartOfDay(zone).toInstant().toEpochMilli())
                val to = minOf(now, day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
                if (to > from) edit.putLong("off:$day", prefs.getLong("off:$day", 0L) + (to - from))
                day = day.plusDays(1)
            }
        }
        // Forget per-day totals older than KEEP_DAYS.
        val oldest = today.minusDays(KEEP_DAYS)
        prefs.all.keys
            .filter { it.startsWith("off:") || it.startsWith("wakes:") || it.startsWith("unlocks:") || it.startsWith("unlockTimes:") }
            .filter { k -> runCatching { LocalDate.parse(k.substringAfter(':')).isBefore(oldest) }.getOrDefault(false) }
            .forEach { edit.remove(it) }
        edit.apply()
        version++
    }

    /** Total time the screen was off on [day], including a stretch still in progress. */
    fun screenOffOn(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long {
        var total = prefs.getLong("off:$day", 0L)
        val since = prefs.getLong("offSince", 0L)
        if (since > 0) {
            val from = maxOf(since, day.atStartOfDay(zone).toInstant().toEpochMilli())
            val to = minOf(System.currentTimeMillis(), day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            total += (to - from).coerceAtLeast(0)
        }
        return total
    }

    private fun markUnlock() {
        val today = LocalDate.now()
        val times = prefs.getString("unlockTimes:$today", "").orEmpty()
        prefs.edit()
            .putInt("unlocks:$today", prefs.getInt("unlocks:$today", 0) + 1)
            .putString("unlockTimes:$today", if (times.isEmpty()) "${System.currentTimeMillis()}" else "$times,${System.currentTimeMillis()}")
            .apply()
        version++
    }

    /** When the phone was unlocked during [day] (epoch millis). */
    fun unlockTimesOn(day: LocalDate): List<Long> =
        prefs.getString("unlockTimes:$day", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    /** Bumped each time the screen turns on (home replays its "wake reveal"). */
    var screenOns by mutableIntStateOf(0)
        private set

    /** How many times the phone was unlocked during [day]. */
    fun unlocksOn(day: LocalDate): Int = prefs.getInt("unlocks:$day", 0)

    /** First day the logs were kept (that day itself is partial). */
    fun since(): LocalDate = runCatching { LocalDate.parse(prefs.getString("since", null)) }.getOrDefault(LocalDate.now())

    /**
     * Time with the screen on during [day]: the day's length (or so far, for today) minus screen-off
     * time. Null for days before the logs started.
     */
    fun screenOnOn(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (day.isBefore(since())) return null
        // The first day counts from the moment logging started.
        val start = maxOf(day.atStartOfDay(zone).toInstant().toEpochMilli(), prefs.getLong("sinceAt", 0L))
        val end = minOf(System.currentTimeMillis(), day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        if (end <= start) return null
        return (end - start - screenOffOn(day, zone)).coerceAtLeast(0L)
    }

    /**
     * The longest time between two unlocks on [day] (for today, the time since the last unlock
     * counts too). Null when there aren't two unlocks to measure between.
     */
    fun longestBreakOn(day: LocalDate): Long? {
        val times = unlockTimesOn(day).sorted().toMutableList()
        if (day == LocalDate.now() && times.isNotEmpty()) times += System.currentTimeMillis()
        if (times.size < 2) return null
        return times.zipWithNext { a, b -> b - a }.maxOrNull()
    }

    /** How many times the screen was turned on during [day]. */
    fun wakesOn(day: LocalDate): Int = prefs.getInt("wakes:$day", 0)

    /** Start of the session in progress, or null. */
    val activeSince: Long?
        get() = prefs.getLong("active", 0L).takeIf { it > 0 }

    private fun onScreenOff() {
        if (activeSince != null) {
            armMotionTrigger()
            return
        }
        val screenOffAt = System.currentTimeMillis()
        // Keep the CPU awake just long enough to read the accelerometer.
        val wake = app.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "phoneui:facedown")
            .apply { acquire(3_000) }
        readFaceDown { faceDown ->
            if (faceDown) {
                prefs.edit().putLong("active", screenOffAt).apply()
                armMotionTrigger()
            }
            if (wake.isHeld) wake.release()
        }
    }

    private fun onScreenOn() {
        val since = activeSince ?: return
        readFaceDown { faceDown ->
            if (!faceDown) finish(since, System.currentTimeMillis())
        }
    }

    private fun finish(start: Long, end: Long) {
        disarmMotionTrigger()
        prefs.edit().remove("active").apply()
        if (end - start >= MIN_SESSION_MS) {
            val cutoff = System.currentTimeMillis() - Duration.ofDays(KEEP_DAYS).toMillis()
            val kept = sessions().filter { it.end > cutoff } + FaceDownSession(start, end)
            val arr = JSONArray()
            kept.forEach { arr.put(JSONArray().put(it.start).put(it.end)) }
            prefs.edit().putString("sessions", arr.toString()).apply()
        }
        version++
    }

    /** Averages a few accelerometer readings: lying flat with the screen towards the ground? */
    private fun readFaceDown(result: (Boolean) -> Unit) {
        val accel = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accel == null) {
            result(false)
            return
        }
        val samples = ArrayList<FloatArray>()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                samples += e.values.copyOf()
                if (samples.size >= 6) done()
            }

            override fun onAccuracyChanged(s: Sensor?, a: Int) {}

            var finished = false
            fun done() {
                if (finished) return
                finished = true
                sensors.unregisterListener(this)
                if (samples.isEmpty()) {
                    result(false)
                    return
                }
                val x = samples.map { it[0] }.average()
                val y = samples.map { it[1] }.average()
                val z = samples.map { it[2] }.average()
                // Face down: gravity points out of the screen (z ≈ -9.8) and the phone is about flat.
                result(z < -8.0 && sqrt(x * x + y * y) < 3.5)
            }
        }
        sensors.registerListener(listener, accel, SensorManager.SENSOR_DELAY_GAME, main)
        main.postDelayed({ listener.done() }, 1_500)
    }

    // Significant motion: a one-shot, low-power sensor that fires when the phone is carried around.
    private val motionListener = object : TriggerEventListener() {
        override fun onTrigger(event: TriggerEvent) {
            activeSince?.let { finish(it, System.currentTimeMillis()) }
        }
    }

    private fun armMotionTrigger() {
        val s = sensors?.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION) ?: return
        sensors.requestTriggerSensor(motionListener, s)
    }

    private fun disarmMotionTrigger() {
        val s = sensors?.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION) ?: return
        sensors.cancelTriggerSensor(motionListener, s)
    }

    fun sessions(): List<FaceDownSession> = runCatching {
        val arr = JSONArray(prefs.getString("sessions", "[]"))
        (0 until arr.length()).map { arr.getJSONArray(it).let { p -> FaceDownSession(p.getLong(0), p.getLong(1)) } }
    }.getOrDefault(emptyList())

    /** Total face-down time on [day] (sessions crossing midnight are split), in millis. */
    fun totalOn(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long {
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return sessions().sumOf { (minOf(it.end, to) - maxOf(it.start, from)).coerceAtLeast(0) }
    }

    fun sessionsOn(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<FaceDownSession> {
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return sessions().filter { it.end > from && it.start < to }
    }
}

/** "1h 24m", "35m", "<1m". */
fun formatDuration(millis: Long): String {
    val minutes = millis / 60_000
    return when {
        minutes < 1 -> "<1m"
        minutes < 60 -> "${minutes}m"
        else -> "${minutes / 60}h ${minutes % 60}m"
    }
}

fun Long.toLocalTime(zone: ZoneId = ZoneId.systemDefault()) = Instant.ofEpochMilli(this).atZone(zone).toLocalTime()
