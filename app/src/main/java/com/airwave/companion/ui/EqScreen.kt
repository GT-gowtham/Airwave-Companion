package com.airwave.companion.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airwave.companion.EqEngine
import com.airwave.companion.EqPreset
import java.util.Locale
import kotlin.math.ln

private fun freqLabel(hz: Int) = if (hz >= 1000) "%.1fk".format(Locale.US, hz / 1000f).replace(".0k", "k") else "$hz"

@Composable
fun EqScreen() {
    val ctx = LocalContext.current
    val g = LocalGlass.current
    val s by EqEngine.state.collectAsState()
    val dim = if (s.enabled) 1f else 0.5f

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ---- header + master switch ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Sound", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = g.text)
                Text(
                    if (s.enabled) "Equalizer on · ${s.preset}" else "Equalizer off",
                    fontSize = 13.sp, color = if (s.enabled) g.accent else g.muted,
                )
            }
            Switch(
                checked = s.enabled, onCheckedChange = { EqEngine.setEnabled(ctx, it) },
                colors = SwitchDefaults.colors(
                    checkedTrackColor = g.good, checkedThumbColor = Color.White,
                    uncheckedTrackColor = g.muted.copy(alpha = 0.35f), uncheckedThumbColor = Color.White, uncheckedBorderColor = Color.Transparent,
                ),
            )
        }
        s.error?.let { Hint(it) }

        // ---- presets: 3 x 2 grid + Custom ----
        Column(Modifier.alpha(dim), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            EqEngine.presets.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { p ->
                        PresetTile(p.name, s.preset == p.name, Modifier.weight(1f), curve = p) { EqEngine.applyPreset(p) }
                    }
                }
            }
            PresetTile(
                EqEngine.CUSTOM, s.preset == EqEngine.CUSTOM, Modifier.fillMaxWidth(),
                subtitle = "Your own sound · drag the bands below",
            ) { EqEngine.selectCustom() }
        }

        // ---- bands (vertical, iOS style) ----
        GlassCard(Modifier.alpha(dim)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Bands", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = g.text, modifier = Modifier.weight(1f))
                Hint("±${s.maxMb / 100} dB")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                s.freqsHz.forEachIndexed { i, f ->
                    val mb = s.levels.getOrElse(i) { 0 }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("%+.0f".format(Locale.US, mb / 100f), fontSize = 11.sp, color = g.muted)
                        Spacer(Modifier.height(6.dp))
                        VBar(mb, s.minMb, s.maxMb) { EqEngine.setBand(i, it) }
                        Spacer(Modifier.height(6.dp))
                        Text(freqLabel(f), fontSize = 11.sp, color = g.text)
                    }
                }
            }
        }

        // ---- bass boost ----
        GlassCard(Modifier.alpha(dim), padding = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Bass Boost", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = g.text, modifier = Modifier.width(96.dp))
                Slider(
                    value = s.bass.toFloat(), onValueChange = { EqEngine.setBass(it.toInt()) }, valueRange = 0f..1000f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = g.accent, inactiveTrackColor = g.fillStrong),
                )
                Text("${s.bass / 10}%", fontSize = 13.sp, color = g.text, modifier = Modifier.width(44.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
    }
}

@Composable
private fun PresetTile(
    name: String,
    selected: Boolean,
    modifier: Modifier,
    curve: EqPreset? = null,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    val g = LocalGlass.current
    Column(
        modifier
            .glass(g, RoundedCornerShape(20.dp), strong = selected)
            .then(if (selected) Modifier.border(1.5.dp, g.accent.copy(alpha = 0.7f), RoundedCornerShape(20.dp)) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (curve != null) {
            MiniCurve(curve, if (selected) g.accent else g.muted, Modifier.fillMaxWidth().height(22.dp))
            Spacer(Modifier.height(6.dp))
        }
        Text(name, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = if (selected) g.accent else g.text, maxLines = 1)
        subtitle?.let { Text(it, fontSize = 11.sp, color = g.muted) }
    }
}

/** Tiny frequency-response sketch of a preset. */
@Composable
private fun MiniCurve(p: EqPreset, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val lo = ln(40.0)
        val hi = ln(16000.0)
        val path = Path()
        for (step in 0..24) {
            val x = step / 24f
            val f = kotlin.math.exp(lo + (hi - lo) * x)
            val db = gainAt(p.points, f)
            val y = h / 2 - (db / 10f) * (h / 2)
            if (step == 0) path.moveTo(x * w, y) else path.lineTo(x * w, y)
        }
        drawLine(color.copy(alpha = 0.25f), Offset(0f, h / 2), Offset(w, h / 2), 1f)
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    }
}

private fun gainAt(points: List<Pair<Int, Float>>, f: Double): Float {
    if (f <= points.first().first) return points.first().second
    if (f >= points.last().first) return points.last().second
    val i = points.indexOfFirst { it.first >= f }
    val (f0, g0) = points[i - 1]
    val (f1, g1) = points[i]
    val t = (ln(f) - ln(f0.toDouble())) / (ln(f1.toDouble()) - ln(f0.toDouble()))
    return (g0 + (g1 - g0) * t).toFloat()
}

/** Vertical glass slider: drag or tap; fills from the 0 dB line. */
@Composable
private fun VBar(value: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
    val g = LocalGlass.current
    val change by rememberUpdatedState(onChange)
    val frac by animateFloatAsState(
        (value - min).toFloat() / (max - min).coerceAtLeast(1), spring(stiffness = 900f), label = "band",
    )
    Box(
        Modifier
            .width(36.dp).height(150.dp)
            .glass(g, RoundedCornerShape(18.dp))
            .pointerInput(min, max) {
                fun toValue(y: Float) = (min + (1f - (y / size.height).coerceIn(0f, 1f)) * (max - min)).toInt()
                detectTapGestures { change(toValue(it.y)) }
            }
            .pointerInput(min, max) {
                fun toValue(y: Float) = (min + (1f - (y / size.height).coerceIn(0f, 1f)) * (max - min)).toInt()
                detectVerticalDragGestures { c, _ -> change(toValue(c.position.y)) }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val zeroFrac = (0 - min).toFloat() / (max - min)
            val zeroY = h * (1 - zeroFrac)
            val y = h * (1 - frac)
            val top = minOf(y, zeroY)
            val bottom = maxOf(y, zeroY)
            drawLine(g.muted.copy(alpha = 0.35f), Offset(w * 0.2f, zeroY), Offset(w * 0.8f, zeroY), 1.5f)
            drawRoundRect(g.accent.copy(alpha = 0.85f), Offset(w * 0.3f, top), Size(w * 0.4f, (bottom - top).coerceAtLeast(2f)), CornerRadius(w * 0.2f))
            drawCircle(Color.White, w * 0.32f, Offset(w / 2, y.coerceIn(w * 0.34f, h - w * 0.34f)))
            drawCircle(Color(0x22000000), w * 0.32f, Offset(w / 2, y.coerceIn(w * 0.34f, h - w * 0.34f)), style = Stroke(1f))
        }
    }
}
