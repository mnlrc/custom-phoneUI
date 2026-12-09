// GESTURES-OFF: whole file disabled; uncomment together with the <service> in AndroidManifest.xml.
// package com.mnlrc.phoneui

// import android.accessibilityservice.AccessibilityService
// import android.content.Intent
// import android.os.Build
// import android.view.accessibility.AccessibilityEvent

// /**
 // * Accessibility service used only for two system actions a launcher can't do on its own:
 // * locking the screen (double-tap on home) and opening the notification shade (swipe down).
 // * It reads nothing on screen.
 // */
// class LockService : AccessibilityService() {

    // override fun onServiceConnected() {
        // instance = this
    // }

    // override fun onUnbind(intent: Intent?): Boolean {
        // instance = null
        // return super.onUnbind(intent)
    // }

    // override fun onDestroy() {
        // instance = null
        // super.onDestroy()
    // }

    // override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    // override fun onInterrupt() {}

    // companion object {
        // @Volatile
        // var instance: LockService? = null
            // private set

        // val isEnabled: Boolean get() = instance != null

        // fun lock(): Boolean =
            // Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                // instance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true

        // fun openNotifications(): Boolean =
            // instance?.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) == true
    // }
// }
