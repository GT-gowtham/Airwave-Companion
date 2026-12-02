package com.airwave.companion.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airwave.companion.AppAction
import com.airwave.companion.Headset
import com.airwave.companion.NowPlaying
import com.airwave.companion.R
import com.airwave.companion.Track
import kotlinx.coroutines.delay
import java.util.Locale

private val White = Color.White
private val Soft = Color.White.copy(alpha = 0.66f)

/**
 * Floating music card: header, square artwork, title/artist, progress and controls, with the
 * music app's own extra buttons (e.g. like and shuffle) at the ends of the control row.
 */
@Composable
fun MusicCard(
    tr: Track,
    modifier: Modifier = Modifier,
    header: @Composable RowScope.() -> Unit = { AppHeader(tr) },
) {
    val ctx = LocalContext.current
    var pos by remember { mutableLongStateOf(tr.positionNow()) }
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(tr) { while (true) { pos = tr.positionNow(); delay(250) } }
    val base = remember(tr.art) { backdropColor(tr.art) }

    Column(
        modifier
            .widthIn(max = 380.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(34.dp))
            .background(Brush.verticalGradient(listOf(lerp(base, Color.Black, 0.1f), lerp(base, Color.Black, 0.5f))))
            .border(
                1.dp,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0.05f))),
                RoundedCornerShape(34.dp),
            )
            .clickable(remember { MutableInteractionSource() }, null) { } // taps on the card don't close it
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, content = header)
        Spacer(Modifier.height(14.dp))

        // artwork (tap to open the music app)
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = 0.08f)).clickable { NowPlaying.openApp(ctx) },
            contentAlignment = Alignment.Center,
        ) {
            val art = tr.art
            if (art != null) Image(art.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Image(painterResource(R.drawable.hero_headphones), null, modifier = Modifier.fillMaxSize().padding(28.dp))
        }
        Spacer(Modifier.height(16.dp))

        Text(
            tr.title.ifBlank { "Nothing playing" }, color = White, fontSize = 21.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, modifier = Modifier.basicMarquee(),
        )
        Text(tr.artist, color = Soft, fontSize = 14.sp, maxLines = 1, modifier = Modifier.basicMarquee())
        Spacer(Modifier.height(14.dp))

        val dur = tr.durationMs
        val frac = dragFrac ?: if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
        SeekBar(
            frac, enabled = dur > 0,
            onDrag = { dragFrac = it },
            onRelease = { f -> NowPlaying.seekTo((f * dur).toLong()); pos = (f * dur).toLong(); dragFrac = null },
        )
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text(time((frac * dur).toLong()), color = Soft, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text(if (dur > 0) time(dur) else "", color = Soft, fontSize = 11.sp)
        }
        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            ActionButton(tr.actions.getOrNull(0))
            TransportButton(Transport.PREV, 24.dp) { NowPlaying.previous(ctx) }
            TransportButton(if (tr.playing) Transport.PAUSE else Transport.PLAY, 32.dp) { NowPlaying.playPause(ctx) }
            TransportButton(Transport.NEXT, 24.dp) { NowPlaying.next(ctx) }
            ActionButton(tr.actions.getOrNull(1))
        }
    }
}

/** Default header: the music app's icon and name; a headphone mark lights up when the Airwave is on. */
@Composable
fun RowScope.AppHeader(tr: Track) {
    val hs by Headset.state.collectAsState()
    tr.appIcon?.let {
        Image(it.asImageBitmap(), null, modifier = Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)))
        Spacer(Modifier.width(8.dp))
    }
    Text(tr.appLabel, color = White, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1)
    NavIcon(NavGlyph.DEVICE, if (hs.device != null) White else Soft.copy(alpha = 0.4f))
}

/** The music app's own button (like, shuffle…); empty space when the app offers none. */
@Composable
private fun ActionButton(a: AppAction?) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).then(if (a != null) Modifier.clickable { NowPlaying.custom(a) } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        a?.icon?.let { Image(it.asImageBitmap(), a.name, colorFilter = ColorFilter.tint(White), modifier = Modifier.size(22.dp)) }
    }
}

/** In the app: the card floats over a dimmed screen; tap outside or press back to close. */
@Composable
fun MusicCardOverlay(onClose: () -> Unit) {
    val tr by NowPlaying.track.collectAsState()
    BackHandler(onBack = onClose)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClose)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) { MusicCard(tr) }
}

private fun time(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

/** Average colour of the artwork, darkened, so the card takes on the cover's tone. */
private fun backdropColor(art: Bitmap?): Color {
    if (art == null) return Color(0xFF1A1D24)
    return try {
        val px = Bitmap.createScaledBitmap(art.copy(Bitmap.Config.ARGB_8888, false), 1, 1, true).getPixel(0, 0)
        lerp(Color(px), Color.Black, 0.45f)
    } catch (_: Exception) {
        Color(0xFF1A1D24)
    }
}

/** Thin progress bar: tap or drag to seek; it thickens while dragging. */
@Composable
private fun SeekBar(frac: Float, enabled: Boolean, onDrag: (Float) -> Unit, onRelease: (Float) -> Unit) {
    var active by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf(frac) }
    val drag by rememberUpdatedState(onDrag)
    val release by rememberUpdatedState(onRelease)
    Box(
        Modifier.fillMaxWidth().height(22.dp).then(
            if (!enabled) Modifier else Modifier
                .pointerInput(Unit) {
                    detectTapGestures { o -> release((o.x / size.width).coerceIn(0f, 1f)) }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> active = true; last = (o.x / size.width).coerceIn(0f, 1f); drag(last) },
                        onDragEnd = { active = false; release(last) },
                        onDragCancel = { active = false; release(last) },
                    ) { c, _ -> last = (c.position.x / size.width).coerceIn(0f, 1f); drag(last) }
                },
        ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxWidth().height(if (active) 9.dp else 4.dp)) {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(Color.White.copy(alpha = 0.25f), cornerRadius = r)
            drawRoundRect(Color.White.copy(alpha = if (active) 1f else 0.85f), size = Size(size.width * frac, size.height), cornerRadius = r)
        }
    }
}

enum class Transport { PREV, PLAY, PAUSE, NEXT }

@Composable
fun TransportButton(kind: Transport, size: Dp, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.size(size + 22.dp).clip(CircleShape)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { TransportIcon(kind, tint, size) }
}

/** Crisp drawn transport glyphs (no emoji). */
@Composable
fun TransportIcon(kind: Transport, tint: Color, size: Dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        fun tri(x0: Float, x1: Float, pointRight: Boolean) = Path().apply {
            if (pointRight) { moveTo(x0, h * 0.18f); lineTo(x1, h / 2); lineTo(x0, h * 0.82f) }
            else { moveTo(x1, h * 0.18f); lineTo(x0, h / 2); lineTo(x1, h * 0.82f) }
            close()
        }
        when (kind) {
            Transport.PLAY -> drawPath(tri(w * 0.22f, w * 0.86f, true), tint)
            Transport.PAUSE -> {
                drawRoundRect(tint, Offset(w * 0.2f, h * 0.15f), Size(w * 0.2f, h * 0.7f), CornerRadius(w * 0.05f))
                drawRoundRect(tint, Offset(w * 0.6f, h * 0.15f), Size(w * 0.2f, h * 0.7f), CornerRadius(w * 0.05f))
            }
            Transport.NEXT -> { drawPath(tri(w * 0.02f, w * 0.5f, true), tint); drawPath(tri(w * 0.5f, w * 0.98f, true), tint) }
            Transport.PREV -> { drawPath(tri(w * 0.02f, w * 0.5f, false), tint); drawPath(tri(w * 0.5f, w * 0.98f, false), tint) }
        }
    }
}
