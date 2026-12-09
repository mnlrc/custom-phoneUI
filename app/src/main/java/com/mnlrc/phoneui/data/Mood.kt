package com.mnlrc.phoneui.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.time.LocalDate

/** One day's answer: a mood from 1 (low) to 5 (great), an optional word or sentence, and the question asked. */
data class MoodEntry(val date: LocalDate, val mood: Int, val text: String, val question: String, val at: Long)

/**
 * A daily question, stored only on the phone. The question changes every day; the 1–5 mood
 * scale stays the same so days can be compared.
 */
class MoodStore(context: Context) {
    private val sp = context.getSharedPreferences("mood", Context.MODE_PRIVATE)

    /** Bumped on every change, so the UI can redraw. */
    var version by mutableIntStateOf(0)
        private set

    fun questionFor(day: LocalDate): String = QUESTIONS[(day.toEpochDay() % QUESTIONS.size).toInt()]

    fun entry(day: LocalDate): MoodEntry? = runCatching {
        val o = JSONObject(sp.getString(day.toString(), null) ?: return null)
        MoodEntry(day, o.getInt("mood"), o.optString("text"), o.optString("q"), o.optLong("at"))
    }.getOrNull()

    fun save(day: LocalDate, mood: Int, text: String) {
        val o = JSONObject()
            .put("mood", mood.coerceIn(1, 5))
            .put("text", text.trim())
            .put("q", questionFor(day))
            .put("at", System.currentTimeMillis())
        sp.edit().putString(day.toString(), o.toString()).remove("skip:$day").apply()
        version++
    }

    fun skip(day: LocalDate) {
        sp.edit().putBoolean("skip:$day", true).apply()
        version++
    }

    /** Should home ask today's question now? */
    fun shouldAsk(day: LocalDate, hour: Int): Boolean =
        hour >= ASK_FROM_HOUR && entry(day) == null && !sp.getBoolean("skip:$day", false)

    /** Forget a "not today", so the question shows again (used by "answer now" in the journal). */
    fun unskip(day: LocalDate) {
        sp.edit().remove("skip:$day").apply()
        version++
    }

    fun entries(): List<MoodEntry> =
        sp.all.keys
            .filter { !it.startsWith("skip:") }
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .mapNotNull { entry(it) }
            .sortedByDescending { it.date }

    companion object {
        @Volatile private var instance: MoodStore? = null

        /** One shared store, so every screen sees the same answers. */
        fun get(context: Context): MoodStore =
            instance ?: synchronized(this) { instance ?: MoodStore(context.applicationContext).also { instance = it } }

        /** The question appears on home from this hour until midnight. */
        const val ASK_FROM_HOUR = 18

        val QUESTIONS = listOf(
            "How was today?",
            "One word for today?",
            "What made you smile today?",
            "What's on your mind?",
            "What drained you today?",
            "What are you grateful for today?",
            "What did you learn today?",
            "What would you do differently?",
            "Who did you enjoy seeing today?",
            "What are you looking forward to?",
        )

        val LABELS = listOf("Rough", "Meh", "Okay", "Good", "Great")
    }
}
