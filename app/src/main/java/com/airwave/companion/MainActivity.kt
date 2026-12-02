package com.airwave.companion

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airwave.companion.ui.AirwaveTheme
import com.airwave.companion.ui.EqScreen
import com.airwave.companion.ui.GlassBackground
import com.airwave.companion.ui.HomeScreen
import com.airwave.companion.ui.MusicCardOverlay
import com.airwave.companion.ui.SettingsScreen
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.airwave.companion.ui.LocalGlass
import com.airwave.companion.ui.NavGlyph
import com.airwave.companion.ui.NavIcon
import com.airwave.companion.ui.ThemeMode
import com.airwave.companion.ui.ThemePrefs
import com.airwave.companion.ui.glass

class MainActivity : ComponentActivity() {

    private val linkDialog = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        CompanionLink.onDialogResult(this)
    }

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Headset.start(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemePrefs.load(this)
        EqEngine.init(this)
        Headset.start(this)
        AudioStatus.start(this)
        CompanionLink.launcher = { sender -> linkDialog.launch(IntentSenderRequest.Builder(sender).build()) }
        CompanionLink.refresh(this)
        NowPlaying.start(this)
        permissions.launch(neededPermissions())
        if (EqEngine.state.value.enabled) EqService.start(this)

        setContent {
            val mode by ThemePrefs.mode.collectAsState()
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status/nav bar icons follow the chosen theme.
            LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                )
            }
            AirwaveTheme(dark) { App() }
        }
    }

    override fun onResume() {
        super.onResume()
        inForeground = true
        Headset.refresh()
        AudioStatus.refresh()
    }

    override fun onPause() {
        inForeground = false
        super.onPause()
    }

    companion object {
        /** True while the app's own screen is showing (the connect pop-up stays quiet then). */
        @Volatile var inForeground = false
    }

    private fun neededPermissions(): Array<String> = buildList {
        if (Build.VERSION.SDK_INT >= 31) {
            add(Manifest.permission.BLUETOOTH_CONNECT)
            add(Manifest.permission.BLUETOOTH_SCAN)
        } else {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()
}

private val pageSpring = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)

@Composable
private fun App() {
    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    val go: (Int) -> Unit = { scope.launch { pager.animateScrollToPage(it, animationSpec = pageSpring) } }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    GlassBackground {
        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            // iOS-like depth: the page you're leaving recedes and fades slightly.
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val f = abs((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                    alpha = 1f - 0.4f * f
                    scaleX = 1f - 0.07f * f
                    scaleY = 1f - 0.07f * f
                },
            ) {
                if (page == 0) HomeScreen(onOpenEq = { go(1) }, onOpenPlayer = { showPlayer = true }, onOpenSettings = { showSettings = true }) else EqScreen()
            }
        }
        GlassTabBar(
            position = pager.currentPage + pager.currentPageOffsetFraction,
            onSelect = go,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 14.dp),
        )
        // Floating music card pops over a dimmed screen.
        AnimatedVisibility(
            visible = showPlayer,
            enter = fadeIn() + scaleIn(spring(dampingRatio = 0.72f, stiffness = 420f), initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
        ) { MusicCardOverlay(onClose = { showPlayer = false }) }
        // Settings slides in from the right, like an iOS push.
        AnimatedVisibility(
            visible = showSettings,
            enter = slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = 380f)) { it } + fadeIn(),
            exit = slideOutHorizontally(spring(stiffness = 420f)) { it } + fadeOut(),
        ) { SettingsScreen(onClose = { showSettings = false }) }
    }
}

/** Floating glass capsule; a brighter glass pill slides under the active tab, tracking the swipe. */
@Composable
private fun GlassTabBar(position: Float, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val g = LocalGlass.current
    val tabs = listOf("My Device" to NavGlyph.DEVICE, "Sound" to NavGlyph.SOUND)
    val itemW = 116.dp
    Box(modifier.glass(g, RoundedCornerShape(50)).padding(6.dp)) {
        Box(
            Modifier
                .offset(x = itemW * position.coerceIn(0f, (tabs.size - 1).toFloat()))
                .width(itemW).height(54.dp)
                .glass(g, RoundedCornerShape(50), strong = true),
        )
        Row {
            tabs.forEachIndexed { i, (label, glyph) ->
                val near = (1f - abs(position - i)).coerceIn(0f, 1f)
                val tint = lerp(g.muted, g.accent, near)
                Column(
                    Modifier
                        .width(itemW).height(54.dp)
                        .clickable(remember { MutableInteractionSource() }, null) { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    NavIcon(glyph, tint)
                    Spacer(Modifier.height(3.dp))
                    Text(label, fontSize = 11.sp, color = tint, fontWeight = if (near > 0.5f) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}
