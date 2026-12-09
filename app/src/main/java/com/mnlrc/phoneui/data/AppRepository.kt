package com.mnlrc.phoneui.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import java.text.Normalizer

data class AppEntry(
    val label: String,
    val component: ComponentName,
    /** Lower-case, accent-free label used for searching. */
    val searchKey: String,
)

/** Lists launchable apps and starts them, through [LauncherApps]. */
class AppRepository(private val context: Context) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val user: UserHandle = Process.myUserHandle()

    fun loadApps(): List<AppEntry> =
        launcherApps.getActivityList(null, user)
            .filter { it.componentName.packageName != context.packageName }
            .map {
                val label = it.label.toString()
                AppEntry(label, it.componentName, normalize(label))
            }
            .distinctBy { it.component }
            .sortedBy { it.searchKey }

    fun launch(component: ComponentName, sourceBounds: Rect? = null, options: Bundle? = null): Boolean = try {
        launcherApps.startMainActivity(component, user, sourceBounds, options)
        true
    } catch (e: Exception) {
        false
    }

    /** Calls [onChange] whenever an app is installed, removed or updated. Returns an unregister function. */
    fun watch(onChange: () -> Unit): () -> Unit {
        val callback = object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String, user: UserHandle) = onChange()
            override fun onPackageAdded(packageName: String, user: UserHandle) = onChange()
            override fun onPackageChanged(packageName: String, user: UserHandle) = onChange()
            override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = onChange()
            override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = onChange()
        }
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        return { launcherApps.unregisterCallback(callback) }
    }

    companion object {
        private val MARKS = "\\p{Mn}+".toRegex()

        fun normalize(s: String): String =
            MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase().trim()
    }
}
