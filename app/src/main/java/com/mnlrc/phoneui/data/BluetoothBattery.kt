package com.mnlrc.phoneui.data

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.mnlrc.phoneui.ui.DeviceKind
import kotlinx.coroutines.delay

data class BtDevice(val address: String, val name: String, val kind: DeviceKind, val level: Int)

/** The permission needed to see connected devices (Android 12+); older versions need none at runtime. */
val bluetoothPermission: String? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Manifest.permission.BLUETOOTH_CONNECT else null

fun hasBluetoothPermission(context: Context): Boolean =
    bluetoothPermission == null ||
        ContextCompat.checkSelfPermission(context, bluetoothPermission) == PackageManager.PERMISSION_GRANTED

private const val ACTION_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"

/**
 * Connected Bluetooth devices that report a battery level (headphones, earbuds, watches…).
 * Android exposes the level through a long-standing but non-public call, so a device that
 * doesn't report one simply isn't listed.
 */
@Composable
fun rememberBluetoothBatteries(enabled: Boolean, refreshKey: Any?): List<BtDevice> {
    val context = LocalContext.current
    var devices by remember { mutableStateOf(emptyList<BtDevice>()) }
    var pokes by remember { mutableStateOf(0) }

    LaunchedEffect(enabled, refreshKey, pokes) {
        devices = if (enabled) readDevices(context) else emptyList()
        // Right after a connection the level often arrives a moment later.
        if (enabled && pokes > 0) {
            delay(2_500)
            devices = readDevices(context)
        }
    }

    DisposableEffect(enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                pokes++
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(ACTION_BATTERY_LEVEL_CHANGED)
        }
        // These are system broadcasts; they are delivered to an exported receiver only from the system.
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return devices
}

@SuppressLint("MissingPermission") // checked by hasBluetoothPermission
private fun readDevices(context: Context): List<BtDevice> {
    if (!hasBluetoothPermission(context)) return emptyList()
    val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
    if (!adapter.isEnabled) return emptyList()
    return try {
        adapter.bondedDevices.orEmpty()
            .filter { callBool(it, "isConnected") == true }
            .mapNotNull { d ->
                val level = callInt(d, "getBatteryLevel") ?: return@mapNotNull null
                if (level !in 0..100) return@mapNotNull null
                val name = d.alias ?: d.name ?: "Device"
                BtDevice(d.address, name, kindOf(d, name), level)
            }
            .sortedBy { it.kind.ordinal }
    } catch (_: SecurityException) {
        emptyList()
    }
}

@SuppressLint("MissingPermission")
private fun kindOf(d: BluetoothDevice, name: String): DeviceKind {
    if (name.contains("watch", ignoreCase = true)) return DeviceKind.WATCH
    return when (d.bluetoothClass?.majorDeviceClass) {
        BluetoothClass.Device.Major.AUDIO_VIDEO -> DeviceKind.HEADPHONES
        BluetoothClass.Device.Major.WEARABLE -> DeviceKind.WATCH
        else -> if (name.contains("bud", true) || name.contains("pods", true) || name.contains("headphone", true)) DeviceKind.HEADPHONES else DeviceKind.OTHER
    }
}

private fun callBool(d: BluetoothDevice, method: String): Boolean? =
    runCatching { BluetoothDevice::class.java.getMethod(method).invoke(d) as? Boolean }.getOrNull()

private fun callInt(d: BluetoothDevice, method: String): Int? =
    runCatching { BluetoothDevice::class.java.getMethod(method).invoke(d) as? Int }.getOrNull()
