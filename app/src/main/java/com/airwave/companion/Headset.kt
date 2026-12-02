package com.airwave.companion

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.MutableStateFlow

fun Context.hasBtConnect(): Boolean =
    Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

fun Context.btAdapter(): BluetoothAdapter? =
    (getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

data class HeadsetState(
    val bluetoothOn: Boolean = false,
    val device: BluetoothDevice? = null,
    val name: String? = null,
    val battery: Int? = null,
)

/** Finds the connected headphones (preferring Noise / Airwave) and tracks their battery. */
@SuppressLint("MissingPermission")
object Headset {
    // Hidden-but-stable Android broadcast that carries the headset's battery level (reported over HFP).
    private const val ACTION_BATTERY = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
    private const val EXTRA_BATTERY = "android.bluetooth.device.extra.BATTERY_LEVEL"

    val state = MutableStateFlow(HeadsetState())
    private var a2dp: BluetoothProfile? = null
    private var hfp: BluetoothProfile? = null
    private var started = false
    private lateinit var app: Context

    fun start(ctx: Context) {
        app = ctx.applicationContext
        if (started || !app.hasBtConnect()) { refresh(); return }
        val adapter = app.btAdapter() ?: return
        started = true

        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                if (profile == BluetoothProfile.A2DP) a2dp = proxy else hfp = proxy
                refresh()
            }
            override fun onServiceDisconnected(profile: Int) {
                if (profile == BluetoothProfile.A2DP) a2dp = null else hfp = null
                refresh()
            }
        }
        adapter.getProfileProxy(app, listener, BluetoothProfile.A2DP)
        adapter.getProfileProxy(app, listener, BluetoothProfile.HEADSET)

        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(ACTION_BATTERY)
        }
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action == ACTION_BATTERY) {
                    val level = i.getIntExtra(EXTRA_BATTERY, -1)
                    val dev = IntentCompat.getParcelableExtra(i, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    val current = state.value.device
                    if (level in 0..100 && (dev == null || current == null || dev.address == current.address)) {
                        state.value = state.value.copy(battery = level)
                    }
                    return
                }
                refresh()
            }
        }, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    fun refresh() {
        if (!::app.isInitialized) return
        val adapter = app.btAdapter()
        if (adapter == null || !app.hasBtConnect()) { state.value = HeadsetState(); return }
        try {
            val devices = (a2dp?.connectedDevices.orEmpty() + hfp?.connectedDevices.orEmpty())
                .distinctBy { it.address }
            // Only the Airwave counts: other headphones you own are ignored by this app.
            val pick = devices.firstOrNull { isAirwave(app, it.name, it.address) }
            pick?.let { rememberAddress(app, it.address) }
            val prev = state.value
            val battery = pick?.let { readBattery(it) }
                ?: prev.battery.takeIf { pick != null && pick.address == prev.device?.address }
            state.value = HeadsetState(adapter.isEnabled, pick, pick?.let { displayName(it) }, battery)
        } catch (e: SecurityException) {
            state.value = HeadsetState()
        }
    }

    fun isNoise(name: String?) =
        name != null && (name.contains("airwave", true) || name.contains("noise", true))

    // ---- identity: by name the first time, then by Bluetooth address (survives a rename) ----
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("headset", Context.MODE_PRIVATE)

    fun rememberAddress(ctx: Context, address: String) =
        prefs(ctx).edit().putString("address", address.uppercase()).apply()

    fun isAirwave(ctx: Context, name: String?, address: String?): Boolean =
        isNoise(name) || (address != null && address.equals(prefs(ctx).getString("address", null), ignoreCase = true))

    /** The name shown in Settings (the alias if you renamed it), else the headphones' own name. */
    fun displayName(d: BluetoothDevice): String? = try {
        (if (Build.VERSION.SDK_INT >= 30) d.alias else null) ?: d.name
    } catch (_: SecurityException) { null }

    /**
     * Renames the headphones on this phone (the same as renaming them in Bluetooth settings).
     * Android allows this for apps linked to the device as its companion.
     */
    fun rename(ctx: Context, d: BluetoothDevice, newName: String): Boolean {
        val n = newName.trim().take(40)
        if (n.isEmpty()) return false
        val ok = try {
            if (Build.VERSION.SDK_INT >= 31) d.setAlias(n) == android.bluetooth.BluetoothStatusCodes.SUCCESS
            else d.javaClass.getMethod("setAlias", String::class.java).invoke(d, n) as? Boolean ?: false
        } catch (_: Throwable) { false }
        if (ok) refresh()
        return ok
    }

    private fun readBattery(d: BluetoothDevice): Int? = try {
        (d.javaClass.getMethod("getBatteryLevel").invoke(d) as Int).takeIf { it in 0..100 }
    } catch (t: Throwable) {
        null
    }
}
