package com.airwave.companion.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow

// ---------- theme mode (System / Light / Dark), remembered across launches ----------

enum class ThemeMode { SYSTEM, LIGHT, DARK }

object ThemePrefs {
    val mode = MutableStateFlow(ThemeMode.SYSTEM)
    private const val KEY = "theme"

    fun load(ctx: Context) {
        val saved = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).getString(KEY, null)
        mode.value = ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.SYSTEM
    }

    fun set(ctx: Context, m: ThemeMode) {
        mode.value = m
        ctx.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putString(KEY, m.name).apply()
    }
}

// ---------- glass palette ----------

data class Glass(
    val dark: Boolean,
    val base: Color,                 // page colour under the blobs
    val blobs: List<Color>,          // soft colour lights behind the glass
    val fill: Color,                 // glass panel tint
    val fillStrong: Color,           // selected / pressed glass
    val sheen: Color,                // top highlight inside glass
    val edgeTop: Color,              // rim light
    val edgeBottom: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val good: Color,
)

val LightGlass = Glass(
    dark = false,
    base = Color(0xFFEFF2F7),
    blobs = listOf(Color(0xFFB9D7FF), Color(0xFFFFD9C7), Color(0xFFD9CCFF), Color(0xFFC8F1E6)),
    fill = Color(0x8CFFFFFF),
    fillStrong = Color(0xE6FFFFFF),
    sheen = Color(0x66FFFFFF),
    edgeTop = Color(0xF2FFFFFF),
    edgeBottom = Color(0x33FFFFFF),
    text = Color(0xFF111318),
    muted = Color(0xFF5F6672),
    accent = Color(0xFF2F7BF5),
    good = Color(0xFF1FA463),
)

val DarkGlass = Glass(
    dark = true,
    base = Color(0xFF07080C),
    blobs = listOf(Color(0xFF1C3D7A), Color(0xFF4B2366), Color(0xFF0F4B52), Color(0xFF5A2A1A)),
    fill = Color(0x1FFFFFFF),
    fillStrong = Color(0x38FFFFFF),
    sheen = Color(0x1AFFFFFF),
    edgeTop = Color(0x59FFFFFF),
    edgeBottom = Color(0x0DFFFFFF),
    text = Color(0xFFF4F6FA),
    muted = Color(0xFFA3AAB6),
    accent = Color(0xFF5AA2FF),
    good = Color(0xFF3DDC84),
)

val LocalGlass = staticCompositionLocalOf { LightGlass }

@Composable
fun AirwaveTheme(dark: Boolean, content: @Composable () -> Unit) {
    val g = if (dark) DarkGlass else LightGlass
    val scheme = if (dark) darkColorScheme(
        primary = g.accent, onPrimary = Color.White, background = Color.Transparent, surface = Color.Transparent,
        onSurface = g.text, onSurfaceVariant = g.muted, outline = g.edgeTop, outlineVariant = g.edgeBottom,
        secondaryContainer = g.fillStrong, onSecondaryContainer = g.text, surfaceContainerHighest = g.fill,
        surfaceContainer = Color(0xFF1A1C22), error = Color(0xFFFF6B6B),
    ) else lightColorScheme(
        primary = g.accent, onPrimary = Color.White, background = Color.Transparent, surface = Color.Transparent,
        onSurface = g.text, onSurfaceVariant = g.muted, outline = Color(0x33000000), outlineVariant = Color(0x1A000000),
        secondaryContainer = g.fillStrong, onSecondaryContainer = g.text, surfaceContainerHighest = g.fill,
        surfaceContainer = Color(0xFFF7F8FB), error = Color(0xFFE5484D),
    )
    CompositionLocalProvider(LocalGlass provides g) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

// ---------- glass building blocks ----------

/** Full-screen backdrop: soft coloured lights the glass panels sit on. */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val g = LocalGlass.current
    Box(modifier.fillMaxSize().background(g.base)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val spots = listOf(
                Offset(w * 0.1f, h * 0.12f) to w * 0.85f,
                Offset(w * 0.95f, h * 0.35f) to w * 0.8f,
                Offset(w * 0.15f, h * 0.7f) to w * 0.9f,
                Offset(w * 0.9f, h * 0.95f) to w * 0.8f,
            )
            spots.forEachIndexed { i, (c, r) ->
                drawCircle(
                    Brush.radialGradient(listOf(g.blobs[i].copy(alpha = if (g.dark) 0.55f else 0.75f), Color.Transparent), c, r),
                    radius = r, center = c,
                )
            }
        }
        content()
    }
}

/** Frosted glass surface: translucent tint, inner sheen and a bright rim. */
fun Modifier.glass(g: Glass, shape: Shape, strong: Boolean = false): Modifier = this
    .clip(shape)
    .background(if (strong) g.fillStrong else g.fill)
    .background(Brush.verticalGradient(listOf(g.sheen, Color.Transparent)))
    .border(1.dp, Brush.verticalGradient(listOf(g.edgeTop, g.edgeBottom)), shape)

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = 28.dp,
    padding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val g = LocalGlass.current
    Column(
        modifier.fillMaxWidth().glass(g, RoundedCornerShape(radius)).padding(padding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
fun Section(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(modifier) {
        if (title.isNotEmpty()) Text(
            title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            color = LocalGlass.current.text,
        )
        content()
    }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = LocalGlass.current.muted)
