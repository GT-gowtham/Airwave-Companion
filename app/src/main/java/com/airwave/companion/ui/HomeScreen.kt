package com.airwave.companion.ui

import android.content.Intent
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.airwave.companion.NowPlaying
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airwave.companion.AudioStatus
import com.airwave.companion.CompanionLink
import com.airwave.companion.ConnectPopup
import com.airwave.companion.EqEngine
import com.airwave.companion.Headset
import com.airwave.companion.Media
import com.airwave.companion.NoiseMode
import com.airwave.companion.R
import com.airwave.companion.SpatialState
import com.airwave.companion.hasBtConnect
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(onOpenEq: () -> Unit, onOpenPlayer: () -> Unit) {
    val ctx = LocalContext.current
    val g = LocalGlass.current
    val hs by Headset.state.collectAsState()
    val eq by EqEngine.state.collectAsState()
    val audio by AudioStatus.state.collectAsState()
    val tr by NowPlaying.track.collectAsState()
    val npAccess by NowPlaying.hasAccess.collectAsState()
    val theme by ThemePrefs.mode.collectAsState()
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val connected = hs.device != null
    var popupOn by remember { mutableStateOf(ConnectPopup.enabled(ctx)) }
    var canOverlay by remember { mutableStateOf(ConnectPopup.hasPermission(ctx)) }
    val linked by CompanionLink.linked.collectAsState()

    LaunchedEffect(Unit) {
        while (true) {
            Headset.refresh(); AudioStatus.refresh()
            canOverlay = ConnectPopup.hasPermission(ctx) // picks up the permission after returning from Settings
            if (NowPlaying.checkAccess(ctx)) NowPlaying.start(ctx)
            CompanionLink.refresh(ctx)
            delay(2_000)
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // ---- top bar: glass menu button ----
        Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Box(Modifier.align(Alignment.CenterEnd)) {
                Box(
                    Modifier.size(42.dp).glass(g, CircleShape).clickable { menu = true },
                    contentAlignment = Alignment.Center,
                ) { Text("•••", color = g.text, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    ThemeMode.entries.forEach { m ->
                        DropdownMenuItem(
                            text = { Text((if (theme == m) "✓  " else "     ") + "Theme: " + m.name.lowercase().replaceFirstChar { it.uppercase() }) },
                            onClick = { ThemePrefs.set(ctx, m); menu = false },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text((if (popupOn) "✓  " else "     ") + "Connect pop-up") },
                        onClick = {
                            popupOn = !popupOn; ConnectPopup.setEnabled(ctx, popupOn); menu = false
                            if (popupOn && !canOverlay) ConnectPopup.openPermissionSettings(ctx)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text((if (linked) "✓  Headphones linked" else "     Link headphones")) },
                        onClick = { menu = false; if (!linked) CompanionLink.link(ctx, hs.device?.address) },
                    )
                    DropdownMenuItem(text = { Text("     Show pop-up now") }, onClick = {
                        menu = false
                        if (!canOverlay) ConnectPopup.openPermissionSettings(ctx)
                        else ConnectPopup.show(ctx.applicationContext, hs.device, hs.name ?: "Noise Airwave Max XR")
                    })
                    DropdownMenuItem(text = { Text("     Rename headphones") }, onClick = {
                        menu = false
                        if (connected) renaming = true
                        else android.widget.Toast.makeText(ctx, "Connect your Airwave first", android.widget.Toast.LENGTH_SHORT).show()
                    })
                    DropdownMenuItem(text = { Text("     Bluetooth settings") }, onClick = {
                        menu = false; ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                    })
                }
            }
        }

        // ---- hero ----
        Image(
            painter = painterResource(R.drawable.hero_headphones),
            contentDescription = "Airwave Max XR",
            contentScale = ContentScale.Fit,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp).alpha(if (connected) 1f else 0.55f),
        )
        Text(
            hs.name ?: "Airwave Max XR",
            fontSize = 24.sp, fontWeight = FontWeight.Bold, color = g.text, textAlign = TextAlign.Center, maxLines = 1,
            modifier = Modifier.clickable(enabled = connected) { renaming = true },
        )
        Spacer(Modifier.height(10.dp))

        // status capsule
        Row(
            Modifier.glass(g, RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                !ctx.hasBtConnect() -> Text("Allow Bluetooth permission", color = g.muted, fontSize = 13.sp)
                !connected -> {
                    Dot(g.muted); Spacer(Modifier.width(8.dp))
                    Text("Not connected", color = g.muted, fontSize = 13.sp)
                }
                else -> {
                    Dot(g.good); Spacer(Modifier.width(8.dp))
                    Text("Connected", color = g.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    hs.battery?.let { b ->
                        Spacer(Modifier.width(12.dp))
                        BatteryGlyph(b, if (b <= 20) Color(0xFFE5484D) else g.text)
                        Spacer(Modifier.width(5.dp))
                        Text("$b%", color = g.text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        if (!connected && ctx.hasBtConnect()) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Connect", color = g.accent, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }.padding(6.dp),
            )
        }

        // Setup banner: 1) allow drawing over apps, 2) link the headphones so Android wakes the app.
        val setup: Pair<String, () -> Unit>? = when {
            !popupOn -> null
            !canOverlay -> "Show a pop-up when your Airwave connects" to { ConnectPopup.openPermissionSettings(ctx) }
            !linked -> "Link your Airwave so the pop-up works when the app is closed" to { CompanionLink.link(ctx, hs.device?.address) }
            else -> null
        }
        setup?.let { (msg, action) ->
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().glass(g, RoundedCornerShape(16.dp))
                    .clickable(onClick = action).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(msg, color = g.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(if (!canOverlay) "Allow" else "Link", color = g.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(Modifier.height(16.dp))

        // ---- status tiles: what's on / off ----
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(
                Modifier.weight(1f), icon = { ModeIcon(NoiseMode.ANC, g.text, 18.dp) },
                label = "ANC", value = "Use button", valueColor = g.muted,
            )
            Tile(
                Modifier.weight(1f), icon = { SpatialIcon(g.text) },
                label = "Spatial Audio",
                value = when (audio.spatial) {
                    SpatialState.ON -> "On"
                    SpatialState.OFF -> "Off"
                    SpatialState.UNSUPPORTED -> "N/A"
                },
                valueColor = if (audio.spatial == SpatialState.ON) g.good else g.muted,
                onClick = { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            )
            Tile(
                Modifier.weight(1f), icon = { NavIcon(NavGlyph.SOUND, g.text) },
                label = "Equalizer", value = if (eq.enabled) eq.preset else "Off",
                valueColor = if (eq.enabled) g.accent else g.muted, onClick = onOpenEq,
            )
        }

        Spacer(Modifier.height(10.dp))

        // ---- now playing + playback ----
        GlassCard(padding = 14.dp) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable {
                    if (!npAccess) NowPlaying.openAccessSettings(ctx) else if (tr.hasSong) onOpenPlayer()
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(g.fillStrong),
                    contentAlignment = Alignment.Center,
                ) {
                    val art = tr.art
                    if (art != null) Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else SpeakerIcon(g.muted)
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    when {
                        !npAccess -> {
                            Text("See what's playing", color = g.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("Tap to allow notification access", color = g.accent, fontSize = 12.sp)
                        }
                        !tr.hasSong -> Text("Nothing playing", color = g.muted, fontSize = 15.sp)
                        else -> {
                            Text(tr.title, color = g.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.basicMarquee())
                            Text(tr.artist.ifBlank { tr.appLabel }, color = g.muted, fontSize = 13.sp, maxLines = 1, modifier = Modifier.basicMarquee())
                        }
                    }
                }
                if (npAccess && tr.hasSong) Text("›", color = g.muted, fontSize = 24.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Transport.PREV, 48) { NowPlaying.previous(ctx) }
                GlassIconButton(if (tr.playing) Transport.PAUSE else Transport.PLAY, 60, strong = true) { NowPlaying.playPause(ctx) }
                GlassIconButton(Transport.NEXT, 48) { NowPlaying.next(ctx) }
            }
            // Volume only works while the Airwave is connected.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.alpha(if (connected) 1f else 0.4f)) {
                SpeakerIcon(g.muted)
                Slider(
                    value = audio.volume.toFloat(),
                    onValueChange = { AudioStatus.setVolume(it.toInt()) },
                    valueRange = 0f..audio.maxVolume.toFloat(),
                    enabled = connected,
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = g.accent,
                        inactiveTrackColor = g.fillStrong,
                        disabledThumbColor = g.muted,
                        disabledActiveTrackColor = g.muted,
                        disabledInactiveTrackColor = g.fillStrong,
                    ),
                )
                Text(
                    if (connected) "${pct(audio.volume, audio.maxVolume)}%" else "—",
                    color = g.text, fontSize = 13.sp, modifier = Modifier.width(40.dp), textAlign = TextAlign.End,
                )
            }
        }

        Spacer(Modifier.height(104.dp)) // room for the floating tab bar
    }

    if (renaming) {
        val dev = hs.device
        var text by remember { mutableStateOf(hs.name ?: "") }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename headphones") },
            text = {
                Column {
                    Text("This is the name shown in Bluetooth settings on this phone.", fontSize = 13.sp, color = g.muted)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(value = text, onValueChange = { text = it.take(40) }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    renaming = false
                    if (dev == null) return@TextButton
                    if (!linked) {
                        android.widget.Toast.makeText(ctx, "Link your headphones first (••• → Link headphones)", android.widget.Toast.LENGTH_LONG).show()
                    } else if (!com.airwave.companion.Headset.rename(ctx, dev, text)) {
                        android.widget.Toast.makeText(ctx, "Couldn't rename. Try in Bluetooth settings.", android.widget.Toast.LENGTH_LONG).show()
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
            containerColor = if (g.dark) Color(0xFF1C1E24) else Color.White,
        )
    }
}

private fun pct(v: Int, max: Int) = if (max == 0) 0 else v * 100 / max

@Composable
private fun Dot(c: Color) = Box(Modifier.size(8.dp).background(c, CircleShape))

@Composable
private fun Tile(
    modifier: Modifier,
    icon: @Composable () -> Unit,
    label: String,
    value: String,
    valueColor: Color,
    onClick: (() -> Unit)? = null,
) {
    val g = LocalGlass.current
    Column(
        modifier
            .glass(g, RoundedCornerShape(24.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(34.dp).glass(g, CircleShape, strong = true), contentAlignment = Alignment.Center) { icon() }
        Column {
            Text(label, fontSize = 12.sp, color = g.muted, maxLines = 1)
            Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = valueColor, maxLines = 1)
        }
    }
}

@Composable
private fun GlassIconButton(kind: Transport, sizeDp: Int, strong: Boolean = false, onClick: () -> Unit) {
    val g = LocalGlass.current
    Box(
        Modifier.size(sizeDp.dp).glass(g, CircleShape, strong).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { TransportIcon(kind, g.text, (sizeDp * 0.36).dp) }
}
