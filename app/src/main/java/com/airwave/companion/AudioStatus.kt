package com.airwave.companion

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.media.Spatializer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow

enum class NoiseMode(val label: String) {
    ANC("Noise Cancelling"),
    TRANSPARENCY("Transparency"),
    OFF("Off"),
}

/** Spatial audio as reported by Android (the phone renders it for headphones). */
enum class SpatialState { ON, OFF, UNSUPPORTED }

data class AudioState(
    val volume: Int = 0,
    val maxVolume: Int = 15,
    val spatial: SpatialState = SpatialState.UNSUPPORTED,
)

/** Live audio status: updates instantly when volume or spatial audio changes anywhere on the phone. */
object AudioStatus {
    val state = MutableStateFlow(AudioState())
    private var started = false
    private lateinit var am: AudioManager
    private lateinit var resolver: android.content.ContentResolver

    private fun secure(key: String): String? =
        try { Settings.Secure.getString(resolver, key) } catch (_: Exception) { null }

    /**
     * Per-device spatial audio flag from Android's audio device inventory.
     * Entries look like "type,address,saEnabled,hasHeadTracker,headTrackerEnabled,category,...".
     */
    private fun inventoryFlag(address: String?): Boolean? {
        if (address == null) return null
        val inv = secure("audio_device_inventory") ?: return null
        return inv.split("|").map { it.split(",") }
            .filter { it.size > 2 && it[1].equals(address, true) }
            .map { it[2] == "1" }
            .takeIf { it.isNotEmpty() }?.any { it }
    }

    fun start(ctx: Context) {
        if (started) return
        started = true
        am = ctx.getSystemService(AudioManager::class.java)
        resolver = ctx.applicationContext.contentResolver
        refresh()

        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = refresh()
        }
        // Volume changes land in Settings.System; spatial audio switches land in Settings.Secure.
        resolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
        resolver.registerContentObserver(Settings.Secure.CONTENT_URI, true, observer)

        if (Build.VERSION.SDK_INT >= 32) {
            am.spatializer.addOnSpatializerStateChangedListener(
                ContextCompat.getMainExecutor(ctx),
                object : Spatializer.OnSpatializerStateChangedListener {
                    override fun onSpatializerEnabledChanged(s: Spatializer, enabled: Boolean) = refresh()
                    override fun onSpatializerAvailableChanged(s: Spatializer, available: Boolean) = refresh()
                },
            )
        }
    }

    fun refresh() {
        if (!::am.isInitialized) return
        // 1) the device's own switch (vivo and others write these), 2) Android's Spatializer API.
        val address = Headset.state.value.device?.address
        val fromInventory = inventoryFlag(address)
        val fromVendor = secure("google_spatializer_mode")?.toIntOrNull()?.let { it == 1 }
        val api = if (Build.VERSION.SDK_INT >= 32) {
            val sp = am.spatializer
            when {
                sp.immersiveAudioLevel == Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE -> SpatialState.UNSUPPORTED
                sp.isEnabled && sp.isAvailable -> SpatialState.ON
                else -> SpatialState.OFF
            }
        } else SpatialState.UNSUPPORTED
        val spatial = when {
            fromInventory == true -> SpatialState.ON
            fromInventory == false -> if (api == SpatialState.ON) SpatialState.ON else SpatialState.OFF
            fromVendor == true -> SpatialState.ON
            fromVendor == false -> SpatialState.OFF
            else -> api
        }
        state.value = AudioState(
            volume = am.getStreamVolume(AudioManager.STREAM_MUSIC),
            maxVolume = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
            spatial = spatial,
        )
    }

    fun setVolume(v: Int) {
        am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
        refresh()
    }
}
