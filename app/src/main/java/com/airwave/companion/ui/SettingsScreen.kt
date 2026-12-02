package com.airwave.companion.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airwave.companion.CompanionLink
import com.airwave.companion.ConnectPopup
import com.airwave.companion.Headset
import com.airwave.companion.NowPlaying
import kotlinx.coroutines.delay

/** App settings, grouped into glass sections like iOS Settings. */
@Composable
fun SettingsScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val g = LocalGlass.current
    val hs by Headset.state.collectAsState()
    val linked by CompanionLink.linked.collectAsState()
    val npAccess by NowPlaying.hasAccess.collectAsState()
    val theme by ThemePrefs.mode.collectAsState()
    var popupOn by remember { mutableStateOf(ConnectPopup.enabled(ctx)) }
    var canOverlay by remember { mutableStateOf(ConnectPopup.hasPermission(ctx)) }
    var renaming by remember { mutableStateOf(false) }
    val connected = hs.device != null
    BackHandler(onBack = onClose)

    // Pick up permissions granted in Android's settings while this page is open.
    LaunchedEffect(Unit) {
        while (true) {
            canOverlay = ConnectPopup.hasPermission(ctx)
            NowPlaying.checkAccess(ctx)
            CompanionLink.refresh(ctx)
            delay(1_500)
        }
    }

    GlassBackground {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 40.dp),
        ) {
            // ---- title bar ----
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(42.dp).glass(g, CircleShape).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) { Text("‹", color = g.text, fontSize = 26.sp, fontWeight = FontWeight.Medium) }
                Spacer(Modifier.width(14.dp))
                Text("Settings", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = g.text)
            }
            Spacer(Modifier.height(18.dp))

            // ---- headphones ----
            Group("Headphones") {
                Item(
                    "Name", value = hs.name ?: "Airwave Max XR",
                    chevron = connected,
                    onClick = if (connected) ({ renaming = true }) else null,
                )
                Line()
                Item(
                    "Device link",
                    value = if (linked) "Linked" else "Not linked",
                    valueColor = if (linked) g.good else g.accent,
                    chevron = !linked,
                    onClick = if (!linked) ({ CompanionLink.link(ctx, hs.device?.address) }) else null,
                )
                Line()
                Item("Bluetooth settings", chevron = true, onClick = { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) })
            }
            Note("Linking lets Android wake the app when your Airwave connects, and lets you rename it here.")

            // ---- connect pop-up ----
            Group("Connect pop-up") {
                ToggleItem("Show pop-up on connect", popupOn) {
                    popupOn = it; ConnectPopup.setEnabled(ctx, it)
                    if (it && !canOverlay) ConnectPopup.openPermissionSettings(ctx)
                }
                Line()
                Item(
                    "Display over other apps",
                    value = if (canOverlay) "Allowed" else "Allow",
                    valueColor = if (canOverlay) g.good else g.accent,
                    chevron = !canOverlay,
                    onClick = if (!canOverlay) ({ ConnectPopup.openPermissionSettings(ctx) }) else null,
                )
                Line()
                Item("Show pop-up now", chevron = true, onClick = {
                    if (!canOverlay) ConnectPopup.openPermissionSettings(ctx)
                    else ConnectPopup.show(ctx.applicationContext, hs.device, hs.name ?: "Noise Airwave Max XR")
                })
            }
            Note("Shows your headphones, battery and the playing song over the home screen when the Airwave connects.")

            // ---- now playing ----
            Group("Now Playing") {
                Item(
                    "Notification access",
                    value = if (npAccess) "Allowed" else "Allow",
                    valueColor = if (npAccess) g.good else g.accent,
                    chevron = true,
                    onClick = { NowPlaying.openAccessSettings(ctx) },
                )
            }
            Note("Used only to read the song, artwork and controls from your music app.")

            // ---- appearance ----
            Group("Appearance") {
                Row(
                    Modifier.fillMaxWidth().padding(10.dp).clip(RoundedCornerShape(14.dp)).background(g.fillStrong.copy(alpha = 0.5f)).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ThemeMode.entries.forEach { m ->
                        val on = theme == m
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                                .then(if (on) Modifier.glass(g, RoundedCornerShape(11.dp), strong = true) else Modifier)
                                .clickable { ThemePrefs.set(ctx, m) }.padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                m.name.lowercase().replaceFirstChar { it.uppercase() },
                                color = if (on) g.accent else g.text, fontSize = 14.sp,
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }

            // ---- about ----
            Group("About") {
                Item("Version", value = appVersion(ctx))
                Line()
                Item("Source code", value = "GitHub", chevron = true, onClick = {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/GT-gowtham/Airwave-Companion")))
                })
            }
            Note("Unofficial companion app for the Noise Airwave Max XR. Not affiliated with Noise.")
        }
    }

    if (renaming) RenameDialog(onDone = { renaming = false })
}

private fun appVersion(ctx: Context): String = try {
    ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
} catch (_: Exception) { "" }

// ---------- building blocks ----------

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    val g = LocalGlass.current
    Text(
        title.uppercase(), color = g.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 16.dp, bottom = 6.dp, top = 6.dp),
    )
    Column(Modifier.fillMaxWidth().glass(g, RoundedCornerShape(22.dp)), content = content)
}

@Composable
private fun Note(text: String) {
    Text(
        text, color = LocalGlass.current.muted, fontSize = 12.sp,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 18.dp),
    )
}

@Composable
private fun Line() = HorizontalDivider(
    Modifier.padding(start = 16.dp), thickness = 0.6.dp, color = LocalGlass.current.muted.copy(alpha = 0.25f),
)

@Composable
private fun Item(
    label: String,
    value: String? = null,
    valueColor: Color? = null,
    chevron: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val g = LocalGlass.current
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = g.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
        value?.let { Text(it, color = valueColor ?: g.muted, fontSize = 15.sp, maxLines = 1) }
        if (chevron) {
            Spacer(Modifier.width(6.dp))
            Text("›", color = g.muted, fontSize = 22.sp)
        }
    }
}

@Composable
private fun ToggleItem(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val g = LocalGlass.current
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = g.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = g.good, checkedThumbColor = Color.White,
                uncheckedTrackColor = g.muted.copy(alpha = 0.35f), uncheckedThumbColor = Color.White, uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

/** Rename the headphones (the Bluetooth name shown on this phone). */
@Composable
fun RenameDialog(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val g = LocalGlass.current
    val hs by Headset.state.collectAsState()
    val linked by CompanionLink.linked.collectAsState()
    var text by remember { mutableStateOf(hs.name ?: "") }
    AlertDialog(
        onDismissRequest = onDone,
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
                onDone()
                val dev = hs.device ?: return@TextButton
                when {
                    !linked -> Toast.makeText(ctx, "Link your headphones first (Settings → Device link)", Toast.LENGTH_LONG).show()
                    !Headset.rename(ctx, dev, text) -> Toast.makeText(ctx, "Couldn't rename. Try in Bluetooth settings.", Toast.LENGTH_LONG).show()
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
        containerColor = if (g.dark) Color(0xFF1C1E24) else Color.White,
    )
}

/** Simple gear for the settings button. */
@Composable
fun GearIcon(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val c = center
        val r = size.minDimension / 2
        for (i in 0 until 8) {
            rotate(i * 45f, c) {
                drawLine(tint, Offset(c.x, c.y - r * 0.62f), Offset(c.x, c.y - r * 0.95f), r * 0.26f, StrokeCap.Round)
            }
        }
        drawCircle(tint, r * 0.62f, c, style = Stroke(r * 0.2f))
        drawCircle(tint, r * 0.2f, c)
    }
}
