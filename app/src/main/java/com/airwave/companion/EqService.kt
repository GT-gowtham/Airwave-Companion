package com.airwave.companion

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** Keeps the equalizer alive while the app is in the background. */
class EqService : Service() {

    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val session = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR)
            if (session == AudioEffect.ERROR || session == 0) return
            when (i.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> EqEngine.attach(session)
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> EqEngine.detach(session)
            }
        }
    }

    /** Headphones gone → stop, which also removes the notification. */
    private val disconnectReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            // Give Android a moment to update its routing, then check what's still connected.
            android.os.Handler(mainLooper).postDelayed({
                if (!headphonesConnected(this@EqService)) stopSelf()
            }, 800)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Equalizer", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle("Equalizer is on")
            .setContentText("Tap to adjust your Airwave sound · turns off when headphones disconnect")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 1, notification, type)

        EqEngine.init(this)
        EqEngine.attach(0)
        ContextCompat.registerReceiver(
            this, sessionReceiver,
            IntentFilter().apply {
                addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
            },
            ContextCompat.RECEIVER_EXPORTED,
        )
        ContextCompat.registerReceiver(
            this, disconnectReceiver,
            IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            },
            ContextCompat.RECEIVER_EXPORTED,
        )
        if (!headphonesConnected(this)) stopSelf()
    }

    // Not sticky: if Android kills us, don't come back with a notification while nothing is connected.
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_NOT_STICKY

    override fun onDestroy() {
        unregisterReceiver(sessionReceiver)
        unregisterReceiver(disconnectReceiver)
        EqEngine.releaseAll()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "eq"
        /** Starts only while Bluetooth headphones are playing audio for the phone. */
        fun start(ctx: Context) {
            if (!headphonesConnected(ctx)) return
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, EqService::class.java))
            } catch (e: Exception) {
                // Android may refuse a background start; the app or the connect pop-up will retry.
            }
        }

        /** True when the Airwave (not some other headphones) is a connected audio output. */
        fun headphonesConnected(ctx: Context): Boolean =
            ctx.getSystemService(android.media.AudioManager::class.java)
                .getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
                .any {
                    (it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        (Build.VERSION.SDK_INT >= 31 && it.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET)) &&
                        Headset.isAirwave(ctx, it.productName?.toString(), it.address)
                }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, EqService::class.java)) }
    }
}
