package com.airwave.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.airwave.companion.NoiseMode

/** Small battery glyph filled to [level] (0..100). */
@Composable
fun BatteryGlyph(level: Int, color: Color, modifier: Modifier = Modifier.size(width = 22.dp, height = 12.dp)) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val body = w * 0.88f
        drawRoundRect(color, Offset.Zero, Size(body, h), CornerRadius(h * 0.2f), style = Stroke(h * 0.12f))
        drawRect(color, Offset(body, h * 0.3f), Size(w - body, h * 0.4f))
        val pad = h * 0.2f
        drawRect(color, Offset(pad, pad), Size((body - pad * 2) * (level.coerceIn(0, 100) / 100f), h - pad * 2))
    }
}

@Composable
fun ModeIcon(mode: NoiseMode, tint: Color, size: Dp = 24.dp) {
    Canvas(Modifier.size(size)) {
        val c = center
        val r = this.size.minDimension / 2
        val s = Stroke(r * 0.14f, cap = StrokeCap.Round)
        when (mode) {
            NoiseMode.ANC -> {
                drawCircle(tint, r * 0.85f, c, style = s)
                drawCircle(tint, r * 0.38f, c)
            }
            NoiseMode.TRANSPARENCY -> {
                drawCircle(tint, r * 0.22f, c)
                listOf(0.5f, 0.85f).forEach { k ->
                    val tl = Offset(c.x - r * k, c.y - r * k)
                    val sz = Size(r * k * 2, r * k * 2)
                    drawArc(tint, -40f, 80f, false, tl, sz, style = s)
                    drawArc(tint, 140f, 80f, false, tl, sz, style = s)
                }
            }
            NoiseMode.OFF -> drawCircle(tint, r * 0.6f, c, style = s)
        }
    }
}

enum class NavGlyph { DEVICE, SOUND }

@Composable
fun NavIcon(glyph: NavGlyph, tint: Color = LocalContentColor.current) {
    Canvas(Modifier.size(22.dp)) { drawNav(glyph, tint) }
}

private fun DrawScope.drawNav(glyph: NavGlyph, tint: Color) {
    val w = size.width
    val h = size.height
    val s = Stroke(w * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (glyph) {
        NavGlyph.DEVICE -> {
            drawArc(tint, 180f, 180f, false, Offset(w * 0.12f, h * 0.1f), Size(w * 0.76f, h * 0.8f), style = s)
            drawRoundRect(tint, Offset(w * 0.06f, h * 0.5f), Size(w * 0.22f, h * 0.38f), CornerRadius(w * 0.08f))
            drawRoundRect(tint, Offset(w * 0.72f, h * 0.5f), Size(w * 0.22f, h * 0.38f), CornerRadius(w * 0.08f))
        }
        NavGlyph.SOUND -> {
            listOf(0.2f to 0.62f, 0.5f to 0.32f, 0.8f to 0.55f).forEach { (x, knob) ->
                drawLine(tint, Offset(w * x, h * 0.1f), Offset(w * x, h * 0.9f), s.width, StrokeCap.Round)
                drawCircle(tint, w * 0.11f, Offset(w * x, h * knob))
            }
        }
    }
}

/** Head with surround arcs: spatial audio. */
@Composable
fun SpatialIcon(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val s = Stroke(w * 0.08f, cap = StrokeCap.Round)
        drawCircle(tint, w * 0.16f, Offset(w / 2, w / 2))
        drawArc(tint, 200f, 140f, false, Offset(w * 0.12f, w * 0.12f), Size(w * 0.76f, w * 0.76f), style = s)
        drawArc(tint, 20f, 140f, false, Offset(w * 0.12f, w * 0.12f), Size(w * 0.76f, w * 0.76f), style = s)
    }
}

/** Speaker with one sound wave: volume. */
@Composable
fun SpeakerIcon(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val p = Path().apply {
            moveTo(w * 0.1f, w * 0.38f); lineTo(w * 0.3f, w * 0.38f); lineTo(w * 0.55f, w * 0.15f)
            lineTo(w * 0.55f, w * 0.85f); lineTo(w * 0.3f, w * 0.62f); lineTo(w * 0.1f, w * 0.62f); close()
        }
        drawPath(p, tint)
        drawArc(tint, -50f, 100f, false, Offset(w * 0.45f, w * 0.25f), Size(w * 0.45f, w * 0.5f),
            style = Stroke(w * 0.08f, cap = StrokeCap.Round))
    }
}
