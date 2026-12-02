package com.airwave.companion

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.IntentCompat

/**
 * Runs even when the app is closed (these Bluetooth broadcasts are allowed for manifest receivers).
 * Airwave connects → show the connect pop-up and resume the equalizer.
 * Airwave disconnects → stop the equalizer so its notification goes away.
 */
class ConnectReceiver : BroadcastReceiver() {
    @SuppressLint("MissingPermission")
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) return
        if (!ctx.hasBtConnect()) return
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
        val name = try { device.name } catch (_: SecurityException) { null }
        if (!Headset.isAirwave(ctx, name, device.address)) return
        val shown = Headset.displayName(device) ?: name

        when (intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)) {
            BluetoothProfile.STATE_CONNECTED ->
                ConnectEvents.connected(ctx.applicationContext, device, shown ?: "Noise Airwave Max XR", source = "broadcast")
            BluetoothProfile.STATE_DISCONNECTED -> ConnectEvents.disconnected(ctx.applicationContext)
        }
    }
}
