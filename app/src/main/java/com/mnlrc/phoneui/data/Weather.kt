package com.mnlrc.phoneui.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.text.util.LocalePreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume

enum class Sky { CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, STORM }

data class WeatherNow(val temperature: Int, val sky: Sky, val isDay: Boolean, val fetchedAt: Long)

/**
 * Current weather from Open-Meteo (free, no account). The place comes either from a city the
 * user typed, or from the phone's approximate location (rounded before it's sent).
 */
class WeatherController(private val context: Context) {
    private val sp = context.getSharedPreferences("weather", Context.MODE_PRIVATE)

    /** "off", "city" or "location". */
    var mode by mutableStateOf(sp.getString("mode", "off")!!)
        private set
    var cityName by mutableStateOf(sp.getString("city", null))
        private set
    var now by mutableStateOf(loadCached())
        private set

    /** Follows Android's "Temperature units" regional setting, or the region's usual unit. */
    private val fahrenheit: Boolean
        get() = LocalePreferences.getTemperatureUnit() == LocalePreferences.TemperatureUnit.FAHRENHEIT

    /** Refreshes if the last reading is older than 30 minutes (or always, with [force]). */
    suspend fun refresh(force: Boolean = false) {
        if (mode == "off") return
        val last = now
        if (!force && last != null && System.currentTimeMillis() - last.fetchedAt < 30 * 60_000L) return
        val coords = when (mode) {
            "city" -> sp.getString("lat", null)?.toDoubleOrNull()?.let { it to sp.getString("lon", "0")!!.toDouble() }
            "location" -> approximateLocation()?.let { it.latitude to it.longitude }
            else -> null
        } ?: return
        fetch(coords.first, coords.second)?.let {
            now = it
            saveCached(it)
        }
    }

    /** Looks the city up and switches to it. Returns false if it can't be found. */
    suspend fun useCity(query: String): Boolean {
        val found = withContext(Dispatchers.IO) {
            runCatching {
                val q = URLEncoder.encode(query.trim(), "UTF-8")
                val json = get("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=1&language=${Locale.getDefault().language}")
                val r = JSONObject(json).optJSONArray("results")?.optJSONObject(0) ?: return@runCatching null
                Triple(r.getString("name"), r.getDouble("latitude"), r.getDouble("longitude"))
            }.getOrNull()
        } ?: return false
        sp.edit().putString("mode", "city").putString("city", found.first)
            .putString("lat", found.second.toString()).putString("lon", found.third.toString()).apply()
        mode = "city"
        cityName = found.first
        refresh(force = true)
        return true
    }

    suspend fun useLocation() {
        sp.edit().putString("mode", "location").apply()
        mode = "location"
        refresh(force = true)
    }

    fun turnOff() {
        sp.edit().putString("mode", "off").remove("cache").apply()
        mode = "off"
        now = null
    }

    @SuppressLint("MissingPermission") // only called after the user granted approximate location
    private suspend fun approximateLocation(): Location? {
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        return try {
            val fresh = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                withTimeoutOrNull(10_000) {
                    suspendCancellableCoroutine<Location?> { cont ->
                        lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, null, context.mainExecutor) { cont.resume(it) }
                    }
                }
            } else null
            fresh ?: listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
                .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .maxByOrNull { it.time }
        } catch (_: SecurityException) {
            null
        }
    }

    private suspend fun fetch(lat: Double, lon: Double): WeatherNow? = withContext(Dispatchers.IO) {
        runCatching {
            // Rounded to ~1 km: enough for weather, less precise than the phone knows.
            val url = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code,is_day%s",
                lat, lon, if (fahrenheit) "&temperature_unit=fahrenheit" else "",
            )
            val cur = JSONObject(get(url)).getJSONObject("current")
            WeatherNow(
                temperature = Math.round(cur.getDouble("temperature_2m")).toInt(),
                sky = skyFor(cur.getInt("weather_code")),
                isDay = cur.optInt("is_day", 1) == 1,
                fetchedAt = System.currentTimeMillis(),
            )
        }.getOrNull()
    }

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        return try {
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun loadCached(): WeatherNow? = runCatching {
        val o = JSONObject(sp.getString("cache", null) ?: return null)
        WeatherNow(o.getInt("t"), Sky.valueOf(o.getString("sky")), o.getBoolean("day"), o.getLong("at"))
    }.getOrNull()

    private fun saveCached(w: WeatherNow) {
        val o = JSONObject().put("t", w.temperature).put("sky", w.sky.name).put("day", w.isDay).put("at", w.fetchedAt)
        sp.edit().putString("cache", o.toString()).apply()
    }

    companion object {
        /** WMO weather codes, as used by Open-Meteo. */
        fun skyFor(code: Int): Sky = when (code) {
            0 -> Sky.CLEAR
            1, 2 -> Sky.PARTLY_CLOUDY
            3 -> Sky.CLOUDY
            45, 48 -> Sky.FOG
            in 51..57 -> Sky.DRIZZLE
            in 61..67, in 80..82 -> Sky.RAIN
            in 71..77, 85, 86 -> Sky.SNOW
            in 95..99 -> Sky.STORM
            else -> Sky.CLOUDY
        }
    }
}
