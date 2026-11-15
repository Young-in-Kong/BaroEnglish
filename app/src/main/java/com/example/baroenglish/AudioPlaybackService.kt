package com.example.baroenglish

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class AudioPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val prefs by lazy { getSharedPreferences(PlaybackSettings.PREFS_NAME, MODE_PRIVATE) }
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == PlaybackSettings.KEY_ENGLISH_ONLY) applyEnglishMode()
        else applyRepeatMode()
    }
    override fun onCreate() {
        super.onCreate()
        activeService = this
        val dataSource = DefaultDataSource.Factory(this, DefaultHttpDataSource.Factory()
            .setUserAgent("BaroEnglish/1.0").setConnectTimeoutMs(8000).setReadTimeoutMs(8000))
        player = ExoPlayer.Builder(this).setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(dataSource)).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            setHandleAudioBecomingNoisy(true)
            setWakeMode(C.WAKE_MODE_NETWORK)
        }
        val intent = Intent(this, AudioPlayerActivity::class.java)
        val pending = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this, player).setSessionActivity(pending).build()
        // Register the session explicitly so notification/FGS ownership is established at creation.
        addSession(session!!)
        prefs.registerOnSharedPreferenceChangeListener(preferenceListener)
        applyRepeatMode()
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        if (controllerInfo.uid == android.os.Process.myUid()) session else null

    private fun applyRepeatMode() {
        player.repeatMode = when (PlaybackSettings.getPlaybackMode(this)) {
            PlaybackMode.REPEAT_ONE -> Player.REPEAT_MODE_ONE
            PlaybackMode.REPEAT_ALL -> Player.REPEAT_MODE_ALL
            PlaybackMode.PLAY_ONCE -> Player.REPEAT_MODE_OFF
        }
    }
    private fun applyEnglishMode() {
        if (player.mediaItemCount == 0) return
        val index = player.currentMediaItemIndex
        val shouldPlay = player.playWhenReady
        val items = (0 until player.mediaItemCount).map { i ->
            val item = player.getMediaItemAt(i)
            val extras = item.mediaMetadata.extras!!
            item.buildUpon().setUri(extras.getString(if (PlaybackSettings.isEnglishOnly(this)) "english" else "full")).build()
        }
        player.setMediaItems(items, index, 0)
        player.prepare()
        player.playWhenReady = shouldPlay
    }
    override fun onDestroy() {
        if (activeService === this) activeService = null
        prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        session?.release(); player.release(); session = null
        super.onDestroy()
    }
    companion object {
        private var activeService: AudioPlaybackService? = null
        fun stopPlayback(context: android.content.Context) {
            activeService?.player?.stop()
            context.stopService(Intent(context, AudioPlaybackService::class.java))
        }
        fun item(context: android.content.Context, track: AudioTrack): MediaItem {
            val base = context.getString(R.string.home_url).trimEnd('/')
            val extra = Bundle().apply { putString("full", base + track.full); putString("english", base + track.english) }
            return MediaItem.Builder().setMediaId(track.id)
                .setUri(base + if (PlaybackSettings.isEnglishOnly(context)) track.english else track.full)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist("바로쓰는 영어 · 원본 음성").setExtras(extra).build()).build()
        }
    }
}
