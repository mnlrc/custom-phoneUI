package com.mnlrc.phoneui.data

import android.content.ComponentName
import org.json.JSONArray
import org.json.JSONObject

/** The launcher setup as a small JSON file the user can keep anywhere. */
object Backup {
    private const val VERSION = 1

    fun toJson(favorites: List<ComponentName>): String =
        JSONObject()
            .put("app", "phone-UI")
            .put("version", VERSION)
            .put("favorites", JSONArray(favorites.map { it.flattenToString() }))
            .toString(2)

    /** Returns the favorites in the file, or null if it isn't a phone-UI backup. */
    fun favoritesFrom(json: String): List<ComponentName>? = try {
        val obj = JSONObject(json)
        if (obj.optString("app") != "phone-UI") null
        else {
            val arr = obj.getJSONArray("favorites")
            (0 until arr.length()).mapNotNull { ComponentName.unflattenFromString(arr.getString(it)) }
        }
    } catch (_: Exception) {
        null
    }
}
