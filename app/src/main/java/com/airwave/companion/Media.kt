package com.airwave.companion

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent

/** Play/pause/skip and volume, sent through Android so they reach whatever app is playing. */
object Media {
    private fun am(ctx: Context) = ctx.getSystemService(AudioManager::class.java)

    fun key(ctx: Context, code: Int) {
        val am = am(ctx)
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    fun volume(ctx: Context): Int = am(ctx).getStreamVolume(AudioManager.STREAM_MUSIC)
    fun maxVolume(ctx: Context): Int = am(ctx).getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    fun setVolume(ctx: Context, v: Int) = am(ctx).setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
    fun isPlaying(ctx: Context): Boolean = am(ctx).isMusicActive
}
