package com.airwave.companion

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.CompanionDeviceService
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.regex.Pattern

/**
 * Links the app to the Airwave Max XR as its Android "companion device".
 * Once linked, Android wakes [AirwaveCompanionService] the moment the headphones connect or
 * disconnect, even when the app is closed or frozen by the phone's battery manager.
 */
object CompanionLink {
    val linked = MutableStateFlow(false)

    /** Set by MainActivity: launches the system "link device" dialog. */
    var launcher: ((IntentSender) -> Unit)? = null

    private fun cdm(ctx: Context) = ctx.getSystemService(CompanionDeviceManager::class.java)

    fun refresh(ctx: Context) {
        linked.value = addresses(ctx).isNotEmpty()
        if (linked.value) observeAll(ctx)
    }

    @Suppress("DEPRECATION")
    private fun addresses(ctx: Context): List<String> = try {
        val m = cdm(ctx) ?: return emptyList()
        if (Build.VERSION.SDK_INT >= 33) m.myAssociations.mapNotNull { it.deviceMacAddress?.toString()?.uppercase() }
        else m.associations.map { it.uppercase() }
    } catch (_: Exception) {
        emptyList()
    }

    /** Opens Android's own dialog: "Allow Airwave Companion to manage Noise Airwave Max XR?" */
    @SuppressLint("MissingPermission")
    fun link(ctx: Context, address: String?) {
        val m = cdm(ctx) ?: return
        val filter = BluetoothDeviceFilter.Builder().apply {
            if (address != null) setAddress(address)
            else setNamePattern(Pattern.compile("Airwave", Pattern.CASE_INSENSITIVE))
        }.build()
        val request = AssociationRequest.Builder()
            .addDeviceFilter(filter)
            .setSingleDevice(address != null)
            .build()

        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        m.associate(request, object : CompanionDeviceManager.Callback() {
            override fun onDeviceFound(chooser: IntentSender) { launcher?.invoke(chooser) }
            override fun onAssociationPending(chooser: IntentSender) { launcher?.invoke(chooser) }
            override fun onAssociationCreated(info: AssociationInfo) { refresh(ctx) }
            override fun onFailure(error: CharSequence?) { refresh(ctx) }
        }, Handler(Looper.getMainLooper()))
    }

    /** Called after the system dialog closes. */
    fun onDialogResult(ctx: Context) = refresh(ctx)

    /** Ask Android to report when the linked headphones connect / disconnect. */
    @SuppressLint("MissingPermission")
    private fun observeAll(ctx: Context) {
        if (Build.VERSION.SDK_INT < 31) return
        val m = cdm(ctx) ?: return
        addresses(ctx).forEach { addr ->
            @Suppress("DEPRECATION")
            try { m.startObservingDevicePresence(addr) } catch (_: Exception) {}
        }
    }
}

/** Woken by Android when the linked Airwave connects or disconnects. */
class AirwaveCompanionService : CompanionDeviceService() {

    private fun appeared(address: String?) {
        val device = address?.let { a -> btAdapter()?.let { try { it.getRemoteDevice(a) } catch (_: Exception) { null } } }
        val name = try { device?.name } catch (_: SecurityException) { null }
        ConnectEvents.connected(applicationContext, device, name ?: "Noise Airwave Max XR", source = "companion")
    }

    private fun disappeared() = ConnectEvents.disconnected(applicationContext)

    // Android 13+
    override fun onDeviceAppeared(info: AssociationInfo) = appeared(info.deviceMacAddress?.toString()?.uppercase())
    override fun onDeviceDisappeared(info: AssociationInfo) = disappeared()

    // Android 12
    @Deprecated("Deprecated in Java")
    override fun onDeviceAppeared(address: String) = appeared(address)

    @Deprecated("Deprecated in Java")
    override fun onDeviceDisappeared(address: String) = disappeared()
}

/** One place that reacts to connect / disconnect, whichever path reported it first. */
object ConnectEvents {
    private var lastConnectAt = 0L

    fun connected(ctx: Context, device: BluetoothDevice?, name: String, source: String) {
        val now = System.currentTimeMillis()
        // The companion service and the broadcast often both fire: handle the first one only.
        if (now - lastConnectAt < 20_000) return
        lastConnectAt = now
        // If the app itself is open, its Home screen already shows the connection.
        if (!MainActivity.inForeground) ConnectPopup.show(ctx, device, name)
        EqEngine.init(ctx)
        Handler(Looper.getMainLooper()).postDelayed({
            if (EqEngine.state.value.enabled) EqService.start(ctx)
        }, 1_500)
    }

    fun disconnected(ctx: Context) {
        // A late message (e.g. delivered after the app was unfrozen) must not stop a live session.
        if (EqService.headphonesConnected(ctx)) return
        lastConnectAt = 0L
        ConnectPopup.hide()
        EqService.stop(ctx)
    }
}
