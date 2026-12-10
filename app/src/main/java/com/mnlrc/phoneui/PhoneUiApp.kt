package com.mnlrc.phoneui

import android.app.Application
import com.mnlrc.phoneui.data.FaceDownTracker
import com.mnlrc.phoneui.data.UiSettings

/** Starts the background bits that live as long as the launcher's process. */
class PhoneUiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        UiSettings.init(this)
        com.mnlrc.phoneui.data.DeepNight.init(this)
        com.mnlrc.phoneui.data.Focus.init(this)
        // Re-arms the night's Do Not Disturb check (alarms don't survive a reboot).
        com.mnlrc.phoneui.data.DeepNight.syncDnd(this)
        FaceDownTracker.start(this)
    }
}
