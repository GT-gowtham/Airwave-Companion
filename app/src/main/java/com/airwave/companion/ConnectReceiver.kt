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
        if (!Headset.isNoise(name)) return

        when (intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)) {
            BluetoothProfile.STATE_CONNECTED -> {
                ConnectPopup.show(ctx.applicationContext, device, name ?: "Noise Airwave Max XR")
                EqEngine.init(ctx)
                // Audio routing switches to the headphones a moment after the profile connects.
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    if (EqEngine.state.value.enabled) EqService.start(ctx.applicationContext)
                }, 1_500)
            }
            BluetoothProfile.STATE_DISCONNECTED -> EqService.stop(ctx.applicationContext)
        }
    }
}
