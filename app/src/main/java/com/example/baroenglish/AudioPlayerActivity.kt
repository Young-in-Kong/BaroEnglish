package com.example.baroenglish

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class AudioPlayerActivity : AppCompatActivity() {
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private lateinit var title: TextView
    private lateinit var status: TextView
    private lateinit var play: Button
    private var loading = false
    private var message = ""
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { render(); handler.postDelayed(this, 1000) } }
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) { render() }
        override fun onPlayerError(error: PlaybackException) {
            message = "음원을 불러오지 못했어요. 네트워크를 확인하고 재생을 눌러 주세요."
            controller?.pause(); render()
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        setContentView(R.layout.activity_audio_player)
        applySystemBarInsets()
        title = findViewById(R.id.audioTitle); status = findViewById(R.id.audioStatus); play = findViewById(R.id.audioPlay)
        findViewById<androidx.appcompat.widget.Toolbar>(R.id.audioToolbar).apply {
            setNavigationOnClickListener { finish() }
            inflateMenu(R.menu.audio_menu)
            setOnMenuItemClickListener { startActivity(Intent(this@AudioPlayerActivity, SettingsActivity::class.java)); true }
        }
        play.setOnClickListener {
            controller?.let { c ->
                if (c.playWhenReady && c.playbackState != Player.STATE_ENDED) c.pause() else {
                    message = ""
                    if (c.playbackState == Player.STATE_ENDED) c.seekTo(0, 0)
                    if (c.playbackState == Player.STATE_IDLE) c.prepare()
                    c.play()
                }
            }
        }
        findViewById<View>(R.id.audioPrevious).setOnClickListener { controller?.seekToPreviousMediaItem() }
        findViewById<View>(R.id.audioNext).setOnClickListener { controller?.seekToNextMediaItem() }
        findViewById<View>(R.id.audioStop).setOnClickListener { controller?.stop(); controller?.clearMediaItems(); message = "재생을 종료했어요."; render() }
        findViewById<View>(R.id.audioLoad).setOnClickListener { loadQueue(null, true) }
        if (savedInstanceState != null) intent.removeExtra(EXTRA_VIDEO_ID)
    }
    override fun onStart() {
        super.onStart()
        val f = MediaController.Builder(this, SessionToken(this, ComponentName(this, AudioPlaybackService::class.java))).buildAsync()
        future = f
        f.addListener({
            if (future !== f) return@addListener
            runCatching { f.get() }.onSuccess { c ->
                controller = c; c.addListener(listener)
                val requested = intent.getStringExtra(EXTRA_VIDEO_ID)
                intent.removeExtra(EXTRA_VIDEO_ID)
                if (requested != null) loadQueue(requested, false)
                else if (c.mediaItemCount == 0) { message = "준비된 음성을 불러와 듣기를 시작하세요."; render() }
                else render()
            }.onFailure { message = "플레이어에 연결하지 못했어요. 다시 열어 주세요."; render() }
        }, ContextCompat.getMainExecutor(this))
        handler.post(tick)
    }
    private fun loadQueue(requested: String?, all: Boolean) {
        if (loading || controller == null) return
        loading = true; message = "음성 목록을 불러오는 중…"; render()
        AudioCatalog.load(this) { tracks, stale ->
            loading = false
            val c = controller ?: return@load
            if (tracks.isNullOrEmpty()) { message = "음성 목록을 불러오지 못했어요. 네트워크를 확인하고 다시 시도해 주세요."; render(); return@load }
            val map = tracks.associateBy { it.id }
            val ids = if (all) tracks.map { it.id } else LessonRepository.videoIds()
            val queue = ids.mapNotNull { map[it] }.toMutableList()
            if (requested != null && requested !in map) { message = "이 표현의 원본 음성은 아직 준비되지 않았어요. 아래에서 준비된 다른 음성을 들을 수 있어요."; render(); return@load }
            if (requested != null && queue.none { it.id == requested }) queue.add(0, map.getValue(requested))
            if (queue.isEmpty()) { message = "재생 목록에 준비된 음성이 없어요. 아래에서 준비된 음성 모두 듣기를 선택해 주세요."; render(); return@load }
            val skipped = ids.size - queue.size
            message = if (skipped > 0) "원본 음성이 없는 ${skipped}개 표현은 제외했어요." else if (stale) "최근 저장한 음성 목록을 사용합니다." else ""
            val index = queue.indexOfFirst { it.id == requested }.coerceAtLeast(0)
            c.setMediaItems(queue.map { AudioPlaybackService.item(this, it) }, index, 0)
            c.prepare(); c.play(); render()
        }
    }
    private fun render() {
        if (!::title.isInitialized) return
        val c = controller
        val hasItem = c != null && c.mediaItemCount > 0
        title.text = c?.currentMediaItem?.mediaMetadata?.title ?: "학습 음원 듣기"
        val mode = if (PlaybackSettings.isEnglishOnly(this)) "영어만" else "설명 + 영어"
        val position = if (hasItem) "${c!!.currentMediaItemIndex + 1}/${c.mediaItemCount} · ${c.currentPosition / 1000}초 · $mode" else ""
        status.text = listOf(message, if (c?.playbackState == Player.STATE_BUFFERING) "음원 연결 중…" else position).filter { it.isNotEmpty() }.joinToString("\n")
        play.text = if (c?.playWhenReady == true && c.playbackState != Player.STATE_ENDED) "일시정지" else "재생"
        play.isEnabled = hasItem && !loading
        findViewById<View>(R.id.audioPrevious).isEnabled = hasItem && c!!.hasPreviousMediaItem()
        findViewById<View>(R.id.audioNext).isEnabled = hasItem && c!!.hasNextMediaItem()
        findViewById<View>(R.id.audioLoad).isEnabled = c != null && !loading
    }
    override fun onStop() {
        handler.removeCallbacks(tick)
        controller?.removeListener(listener); controller = null
        future?.let { MediaController.releaseFuture(it) }; future = null
        super.onStop()
    }
    companion object { const val EXTRA_VIDEO_ID = "audio_video_id" }
}
