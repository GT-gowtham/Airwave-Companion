package com.airwave.companion

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.ln
import kotlin.math.roundToInt

data class EqPreset(val name: String, val points: List<Pair<Int, Float>>, val bass: Int = 0)

data class EqState(
    val enabled: Boolean = false,
    val freqsHz: List<Int> = listOf(60, 230, 910, 3600, 14000),
    val levels: List<Int> = List(5) { 0 },      // millibels (100 mB = 1 dB)
    val minMb: Int = -1500,
    val maxMb: Int = 1500,
    val bass: Int = 0,                           // 0..1000
    val preset: String = "Balanced",
    val custom: List<Int> = List(5) { 0 },       // the user's own saved bands
    val customBass: Int = 0,
    val sessions: Int = 0,
    val error: String? = null,
)

/**
 * Applies Android's built-in Equalizer + BassBoost to the global mix (session 0) and to every
 * music app that announces its audio session (Spotify, YouTube Music, most players do).
 */
object EqEngine {
    private const val PRIORITY = 1000

    const val CUSTOM = "Custom"

    /** Six tuned presets; "Custom" is the seventh slot and holds the user's own curve. */
    val presets = listOf(
        EqPreset("Balanced", listOf(60 to 0f, 14000 to 0f)),
        EqPreset("Bass Boost", listOf(60 to 7f, 230 to 4f, 910 to 0f, 3600 to 0f, 14000 to 1f), bass = 400),
        EqPreset("Vocal", listOf(60 to -2f, 230 to 0f, 910 to 3f, 3600 to 4f, 14000 to 1f)),
        EqPreset("Rock", listOf(60 to 5f, 230 to 2f, 910 to -2f, 3600 to 2f, 14000 to 5f), bass = 200),
        EqPreset("Pop", listOf(60 to -1f, 230 to 2f, 910 to 4f, 3600 to 2f, 14000 to -1f)),
        EqPreset("Movie", listOf(60 to 4f, 230 to 1f, 910 to 1f, 3600 to 3f, 14000 to 2f), bass = 300),
    )

    val state = MutableStateFlow(EqState())
    private val effects = mutableMapOf<Int, Pair<Equalizer?, BassBoost?>>()
    private var prefs: SharedPreferences? = null

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("eq", Context.MODE_PRIVATE)
        prefs = p
        var s = EqState()
        try {
            val am = ctx.getSystemService(AudioManager::class.java)
            val probe = Equalizer(0, am.generateAudioSessionId())
            val n = probe.numberOfBands.toInt()
            val range = probe.bandLevelRange
            s = s.copy(
                freqsHz = (0 until n).map { probe.getCenterFreq(it.toShort()) / 1000 },
                levels = List(n) { 0 },
                custom = List(n) { 0 },
                minMb = range[0].toInt(),
                maxMb = range[1].toInt(),
            )
            probe.release()
        } catch (t: Throwable) {
            s = s.copy(error = "Could not read this phone's audio effects: ${t.message}")
        }
        val saved = p.getString("levels", null)?.split(",")?.mapNotNull { it.toIntOrNull() }
        if (saved != null && saved.size == s.freqsHz.size) s = s.copy(levels = saved)
        val savedCustom = p.getString("custom", null)?.split(",")?.mapNotNull { it.toIntOrNull() }
        if (savedCustom != null && savedCustom.size == s.freqsHz.size) s = s.copy(custom = savedCustom)
        val name = p.getString("preset", null)
        state.value = s.copy(
            enabled = p.getBoolean("enabled", false),
            bass = p.getInt("bass", 0),
            customBass = p.getInt("customBass", 0),
            preset = if (name == CUSTOM || presets.any { it.name == name }) name!! else "Balanced",
        )
    }

    fun setEnabled(ctx: Context, on: Boolean) {
        state.value = state.value.copy(enabled = on)
        save()
        if (on) EqService.start(ctx) else EqService.stop(ctx)
    }

    /** Moving any band edits the Custom curve (starting from whatever is playing now). */
    fun setBand(i: Int, mb: Int) {
        val s = state.value
        val levels = s.levels.toMutableList().also { it[i] = mb.coerceIn(s.minMb, s.maxMb) }
        state.value = s.copy(levels = levels, custom = levels, customBass = s.bass, preset = CUSTOM)
        pushAll(); save()
    }

    fun setBass(v: Int) {
        val s = state.value
        val b = v.coerceIn(0, 1000)
        state.value = s.copy(bass = b, custom = s.levels, customBass = b, preset = CUSTOM)
        pushAll(); save()
    }

    fun selectCustom() {
        val s = state.value
        state.value = s.copy(levels = s.custom, bass = s.customBass, preset = CUSTOM)
        pushAll(); save()
    }

    fun applyPreset(p: EqPreset) {
        val s = state.value
        val levels = s.freqsHz.map { f -> (interp(p.points, f) * 100).roundToInt().coerceIn(s.minMb, s.maxMb) }
        state.value = s.copy(levels = levels, bass = p.bass, preset = p.name)
        pushAll(); save()
    }

    /** Gain in dB at [f], interpolated on a log-frequency scale between preset points. */
    private fun interp(points: List<Pair<Int, Float>>, f: Int): Float {
        if (f <= points.first().first) return points.first().second
        if (f >= points.last().first) return points.last().second
        val i = points.indexOfFirst { it.first >= f }
        val (f0, g0) = points[i - 1]
        val (f1, g1) = points[i]
        val t = (ln(f.toDouble()) - ln(f0.toDouble())) / (ln(f1.toDouble()) - ln(f0.toDouble()))
        return (g0 + (g1 - g0) * t).toFloat()
    }

    fun attach(session: Int) {
        if (effects.containsKey(session)) return
        val eq = try { Equalizer(PRIORITY, session) } catch (t: Throwable) { null }
        val bb = try { BassBoost(PRIORITY, session) } catch (t: Throwable) { null }
        if (eq == null && bb == null) {
            if (session == 0) state.value = state.value.copy(
                error = "This phone blocks the global equalizer. It still works with music apps that " +
                    "support audio effects (Spotify, YouTube Music and most players)."
            )
            return
        }
        effects[session] = eq to bb
        push(eq, bb)
        state.value = state.value.copy(sessions = effects.size)
    }

    fun detach(session: Int) {
        effects.remove(session)?.let { (eq, bb) -> eq?.release(); bb?.release() }
        state.value = state.value.copy(sessions = effects.size)
    }

    fun releaseAll() {
        effects.keys.toList().forEach { detach(it) }
    }

    private fun pushAll() = effects.values.forEach { (eq, bb) -> push(eq, bb) }

    private fun push(eq: Equalizer?, bb: BassBoost?) {
        val s = state.value
        try {
            eq?.let {
                s.levels.forEachIndexed { i, mb -> if (i < it.numberOfBands) it.setBandLevel(i.toShort(), mb.toShort()) }
                it.enabled = true
            }
            bb?.let {
                if (it.strengthSupported) it.setStrength(s.bass.toShort())
                it.enabled = s.bass > 0
            }
        } catch (_: Throwable) {
            // Another app took control of the effect, or the system released it.
        }
    }

    private fun save() {
        val s = state.value
        prefs?.edit()
            ?.putBoolean("enabled", s.enabled)
            ?.putString("levels", s.levels.joinToString(","))
            ?.putInt("bass", s.bass)
            ?.putString("preset", s.preset)
            ?.putString("custom", s.custom.joinToString(","))
            ?.putInt("customBass", s.customBass)
            ?.apply()
    }
}
