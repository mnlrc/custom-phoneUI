package com.mnlrc.phoneui.ui

import android.content.ComponentName
import android.graphics.Rect
import com.mnlrc.phoneui.data.CalEvent
import java.time.LocalDate

/** Everything the home screen can ask the activity to do. Bounds are in window pixels. */
interface HomeActions {
    fun launch(component: ComponentName, bounds: Rect?)
    fun removeFavorite(component: ComponentName)
    fun moveFavorite(from: Int, to: Int)

    fun openNotifications()
    fun openBrowser()
    fun openClock(bounds: Rect?)
    fun openCalendarApp(bounds: Rect?)

    // GESTURES-OFF
    // /** True once the "phone-UI gestures" accessibility service is turned on. */
    // fun canLock(): Boolean
    // fun lockScreen()
    // fun openGestureSettings()

    /** Opens one occurrence of an event in the calendar app. */
    fun openEvent(event: CalEvent, bounds: Rect?)
    /** Opens the calendar app's "new event" screen on [date]. */
    fun newEvent(date: LocalDate)

    fun backupSetup()
    fun restoreSetup()
}
