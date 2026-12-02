package com.airwave.companion

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Empty listener: Android only lets an app read other apps' media sessions (song, artwork,
 * position) when the user enables "Notification access" for it. We read no notifications.
 */
class NowPlayingListener : NotificationListenerService() {
    override fun onListenerConnected() = NowPlaying.start(applicationContext)
}

/** A button the music app publishes itself, e.g. ♡ like or shuffle. */
data class AppAction(val action: String, val name: String, val icon: Bitmap?)

data class Track(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val art: Bitmap? = null,
    val durationMs: Long = 0,
    val positionMs: Long = 0,
    val positionAt: Long = 0,      // elapsedRealtime when positionMs was reported
    val speed: Float = 1f,
    val playing: Boolean = false,
    val appLabel: String = "",
    val appIcon: Bitmap? = null,
    val actions: List<AppAction> = emptyList(),   // the player's own buttons (like, shuffle, repeat…)
) {
    val hasSong get() = title.isNotBlank()

    /** Live position, advanced from the last report while playing. */
    fun positionNow(): Long {
        if (!playing || positionAt == 0L) return positionMs
        val p = positionMs + ((SystemClock.elapsedRealtime() - positionAt) * speed).toLong()
        return if (durationMs > 0) p.coerceAtMost(durationMs) else p
    }
}

object NowPlaying {
    val track = MutableStateFlow(Track())
    val hasAccess = MutableStateFlow(false)

    private lateinit var app: Context
    private var msm: MediaSessionManager? = null
    private var controller: MediaController? = null
    private var sessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publish()
            // A different app may have started playing: re-pick the best session.
            if (state?.state != PlaybackState.STATE_PLAYING) pick(sessions())
        }
        override fun onSessionDestroyed() = pick(sessions())
    }

    private fun component() = ComponentName(app, NowPlayingListener::class.java)

    private fun sessions(): List<MediaController>? =
        try { msm?.getActiveSessions(component()) } catch (_: SecurityException) { null }

    fun checkAccess(ctx: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
            .also { hasAccess.value = it }

    fun openAccessSettings(ctx: Context) = ctx.startActivity(
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    fun start(ctx: Context) {
        app = ctx.applicationContext
        if (!checkAccess(app) || sessionsListener != null) return
        val m = app.getSystemService(MediaSessionManager::class.java) ?: return
        msm = m
        val l = MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }
        try {
            m.addOnActiveSessionsChangedListener(l, component())
            sessionsListener = l
            pick(sessions())
        } catch (_: SecurityException) {
            hasAccess.value = false
        }
    }

    /** Prefer the session that is playing; otherwise the most recent one. */
    private fun pick(list: List<MediaController>?) {
        val best = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list?.firstOrNull()
        if (best?.sessionToken == controller?.sessionToken) { publish(); return }
        controller?.unregisterCallback(callback)
        controller = best
        best?.registerCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))
        publish()
    }

    private val iconCache = mutableMapOf<String, Bitmap?>()

    private fun appIcon(pkg: String): Bitmap? = iconCache.getOrPut(pkg) {
        try { app.packageManager.getApplicationIcon(pkg).toBitmap(96, 96) } catch (_: Exception) { null }
    }

    /** Icons for custom actions live in the music app's own resources. */
    private fun actionIcon(pkg: String, res: Int): Bitmap? = iconCache.getOrPut("$pkg#$res") {
        try {
            app.packageManager.getResourcesForApplication(pkg).getDrawable(res, null).toBitmap(72, 72)
        } catch (_: Exception) { null }
    }

    private fun publish() {
        val c = controller ?: run { track.value = Track(); return }
        val md = c.metadata
        val st = c.playbackState
        val label = try {
            app.packageManager.getApplicationLabel(app.packageManager.getApplicationInfo(c.packageName, 0)).toString()
        } catch (_: Exception) { c.packageName }
        val acts = st?.customActions.orEmpty().take(2).map {
            AppAction(it.action, it.name?.toString() ?: "", actionIcon(c.packageName, it.icon))
        }
        track.value = Track(
            title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: "",
            artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: "",
            album = md?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "",
            art = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON),
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0) ?: 0,
            positionMs = st?.position?.coerceAtLeast(0) ?: 0,
            positionAt = st?.lastPositionUpdateTime ?: 0,
            speed = st?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            playing = st?.state == PlaybackState.STATE_PLAYING,
            appLabel = label,
            appIcon = appIcon(c.packageName),
            actions = acts,
        )
    }

    // ---- controls (fall back to media keys when no session is known) ----
    fun playPause(ctx: Context) {
        val c = controller ?: return Media.key(ctx, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
    }

    fun next(ctx: Context) = controller?.transportControls?.skipToNext() ?: Media.key(ctx, android.view.KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previous(ctx: Context) = controller?.transportControls?.skipToPrevious() ?: Media.key(ctx, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    fun seekTo(ms: Long) { controller?.transportControls?.seekTo(ms) }
    fun custom(a: AppAction) { controller?.transportControls?.sendCustomAction(a.action, null) }

    /** Opens the music app itself. */
    fun openApp(ctx: Context) {
        val pkg = controller?.packageName ?: return
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
