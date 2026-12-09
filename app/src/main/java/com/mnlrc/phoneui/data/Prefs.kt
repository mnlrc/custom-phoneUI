package com.mnlrc.phoneui.data

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

/** Small SharedPreferences wrapper: the home favorites and the hosted calendar widget. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    var favorites: List<ComponentName>
        get() = sp.getString(KEY_FAVORITES, "")!!
            .split('\n')
            .filter { it.isNotBlank() }
            .mapNotNull { ComponentName.unflattenFromString(it) }
        set(value) {
            sp.edit().putString(KEY_FAVORITES, value.joinToString("\n") { it.flattenToString() }).apply()
        }

    var calendarWidgetId: Int
        get() = sp.getInt(KEY_WIDGET, AppWidgetManager.INVALID_APPWIDGET_ID)
        set(value) {
            sp.edit().putInt(KEY_WIDGET, value).apply()
        }

    companion object {
        const val MAX_FAVORITES = 5
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_WIDGET = "calendar_widget_id"
    }
}
