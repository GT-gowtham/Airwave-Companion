package com.airwave.companion

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.airwave.companion.ui.NavGlyph
import com.airwave.companion.ui.NavIcon
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.platform.LocalContext
import com.airwave.companion.ui.Transport
import com.airwave.companion.ui.TransportIcon
import com.airwave.companion.ui.AirwaveTheme
import com.airwave.companion.ui.BatteryGlyph
import com.airwave.companion.ui.LocalGlass
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Apple-style "connected" card shown over the home screen (or any app) when the
 * Airwave Max XR connects. Needs the "Display over other apps" permission.
 */
object ConnectPopup {
    private const val SHOW_MS = 7_000L
    private const val SHOW_MUSIC_MS = 12_000L
    private val main = Handler(Looper.getMainLooper())
    private var view: ComposeView? = null
    private var owner: OverlayOwner? = null
    private var batteryReceiver: BroadcastReceiver? = null
    private val visible = MutableStateFlow(false)
    private val battery = MutableStateFlow<Int?>(null)
    private val title = MutableStateFlow("Noise Airwave Max XR")

    // ---- user setting ----
    fun enabled(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("popup", true)
    fun setEnabled(ctx: Context, on: Boolean) =
        ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("popup", on).apply()

    fun hasPermission(ctx: Context) = Settings.canDrawOverlays(ctx)

    fun openPermissionSettings(ctx: Context) = ctx.startActivity(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    // ---- show / hide ----
    @SuppressLint("MissingPermission")
    fun show(ctx: Context, device: BluetoothDevice?, name: String) {
        if (!enabled(ctx) || !hasPermission(ctx)) return
        main.post {
            title.value = name
            battery.value = device?.let { readBattery(it) }
            if (view == null) attach(ctx, device) else main.removeCallbacks(hideRunnable)
            NowPlaying.start(ctx)
            visible.value = true
            keepAlive()
            pollBattery(device, tries = 8)
        }
    }

    private val hideRunnable = Runnable { hide() }

    /** Restart the auto-hide timer (called on show and whenever the card is touched). */
    fun keepAlive() {
        main.removeCallbacks(hideRunnable)
        main.postDelayed(hideRunnable, if (NowPlaying.track.value.hasSong) SHOW_MUSIC_MS else SHOW_MS)
    }

    fun hide() {
        visible.value = false
        main.removeCallbacks(hideRunnable)
        main.postDelayed({ detach() }, 450) // let the slide-out finish
    }

    private fun attach(ctx: Context, device: BluetoothDevice?) {
        val wm = ctx.getSystemService(WindowManager::class.java)
        val o = OverlayOwner().also { it.start() }
        val dark = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val v = ComposeView(ctx).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setContent {
                AirwaveTheme(dark) {
                    PopupCard(
                        onClose = { hide() },
                        onOpen = {
                            hide()
                            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        },
                    )
                }
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.BOTTOM }
        try {
            wm.addView(v, lp)
        } catch (e: Exception) {
            o.stop(); return
        }
        view = v
        owner = o

        // Battery usually arrives a second or two after connecting.
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val lvl = i.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1)
                if (lvl in 0..100) battery.value = lvl
            }
        }
        ContextCompat.registerReceiver(
            ctx, r, IntentFilter("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"), ContextCompat.RECEIVER_EXPORTED,
        )
        batteryReceiver = r
    }

    private fun detach() {
        if (visible.value) return // shown again meanwhile
        val v = view ?: return
        try { v.context.getSystemService(WindowManager::class.java).removeView(v) } catch (_: Exception) {}
        batteryReceiver?.let { try { v.context.unregisterReceiver(it) } catch (_: Exception) {} }
        batteryReceiver = null
        owner?.stop()
        owner = null
        view = null
    }

    private fun pollBattery(device: BluetoothDevice?, tries: Int) {
        if (device == null || tries <= 0 || battery.value != null || !visible.value) return
        main.postDelayed({
            readBattery(device)?.let { battery.value = it }
            pollBattery(device, tries - 1)
        }, 700)
    }

    private fun readBattery(d: BluetoothDevice): Int? = try {
        (d.javaClass.getMethod("getBatteryLevel").invoke(d) as Int).takeIf { it in 0..100 }
    } catch (_: Throwable) {
        null
    }

    // ---- the card ----
    @Composable
    private fun PopupCard(onClose: () -> Unit, onOpen: () -> Unit) {
        val g = LocalGlass.current
        val show by visible.collectAsState()
        val lvl by battery.collectAsState()
        val name by title.collectAsState()
        val tr by NowPlaying.track.collectAsState()

        AnimatedVisibility(
            visible = show,
            enter = slideInVertically(spring(dampingRatio = 0.8f, stiffness = 380f)) { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            Box(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 18.dp)
                    // any touch keeps the card up a little longer
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) { awaitPointerEvent(PointerEventPass.Initial); keepAlive() }
                        }
                    },
                contentAlignment = Alignment.BottomCenter,
            ) {
                ConnectedCard(g, name, lvl, tr, onClose, onOpen)
            }
        }
    }

    @Composable
    private fun CloseDot(tint: Color, onClose: () -> Unit) = Box(
        Modifier.size(30.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)).clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) { Text("✕", fontSize = 13.sp, color = tint.copy(alpha = 0.8f), fontWeight = FontWeight.Bold) }

    /** Headphone photo, name and battery; plus the song name and play/pause when music is on. */
    @Composable
    private fun ConnectedCard(
        g: com.airwave.companion.ui.Glass, name: String, lvl: Int?, tr: Track,
        onClose: () -> Unit, onOpen: () -> Unit,
    ) {
        val cardBg = if (g.dark) Color(0xF21C1E24) else Color(0xFAFFFFFF)
        Column(
            Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(34.dp))
                .background(cardBg)
                .background(Brush.verticalGradient(listOf(g.sheen, Color.Transparent)))
                .border(1.dp, Brush.verticalGradient(listOf(g.edgeTop, g.edgeBottom)), RoundedCornerShape(34.dp))
                .clickable(onClick = onOpen)
                .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth()) { Box(Modifier.align(Alignment.CenterEnd)) { CloseDot(g.muted, onClose) } }
            Text(name, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = g.text, maxLines = 1)
            Image(
                painterResource(R.drawable.hero_headphones), contentDescription = null,
                modifier = Modifier.size(160.dp).padding(vertical = 8.dp),
            )
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(g.muted.copy(alpha = 0.12f)).padding(vertical = 13.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(g.good))
                Spacer(Modifier.width(8.dp))
                Text("Connected", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = g.text)
                lvl?.let { b ->
                    Spacer(Modifier.width(16.dp))
                    BatteryGlyph(b, if (b <= 20) Color(0xFFE5484D) else g.text)
                    Spacer(Modifier.width(6.dp))
                    Text("$b%", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = g.text)
                }
            }
            if (tr.hasSong) {
                val ctx = LocalContext.current
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(g.muted.copy(alpha = 0.12f)).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr.title, color = g.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.basicMarquee())
                        if (tr.artist.isNotBlank()) Text(tr.artist, color = g.muted, fontSize = 12.sp, maxLines = 1)
                    }
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(g.text).clickable { NowPlaying.playPause(ctx); keepAlive() },
                        contentAlignment = Alignment.Center,
                    ) { TransportIcon(if (tr.playing) Transport.PAUSE else Transport.PLAY, if (g.dark) Color.Black else Color.White, 18.dp) }
                }
            }
        }
    }
}

/** Minimal lifecycle so Compose can run inside a WindowManager overlay. */
private class OverlayOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry get() = saved.savedStateRegistry

    fun start() {
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun stop() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}
