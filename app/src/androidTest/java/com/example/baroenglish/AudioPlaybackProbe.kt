package com.example.baroenglish

import android.app.Instrumentation
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import java.io.File
import java.util.concurrent.TimeUnit

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class AudioPlaybackProbe : Instrumentation() {
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }
    override fun onStart() {
        val result = Bundle()
        var c: MediaController? = null
        var activity: Activity? = null
        var homeActivity: Activity? = null
        val oldEnglish = PlaybackSettings.isEnglishOnly(targetContext)
        val oldMode = PlaybackSettings.getPlaybackMode(targetContext)
        val files = listOf("full", "english").map { name ->
            File(targetContext.filesDir, "probe-$name.mp3").also { f -> context.assets.open("$name.mp3").use { input -> f.outputStream().use { input.copyTo(it) } } }
        }
        fun main(block: () -> Unit) = runOnMainSync(block)
        fun position(): Long { var p=0L; main { p=c!!.currentPosition }; return p }
        fun waitFor(check: () -> Boolean) { val end=System.currentTimeMillis()+12000; while(System.currentTimeMillis()<end) { var ok=false;main{ok=check()};if(ok)return;Thread.sleep(100) };error("Timed out waiting for player") }
        try {
            activity = startActivitySync(Intent(targetContext, AudioPlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            lateinit var future: com.google.common.util.concurrent.ListenableFuture<MediaController>
            main { future = MediaController.Builder(targetContext, SessionToken(targetContext, ComponentName(targetContext, AudioPlaybackService::class.java))).buildAsync() }
            c=future.get(10,TimeUnit.SECONDS)
            val extras=Bundle().apply { putString("full",files[0].toURI().toString());putString("english",files[1].toURI().toString()) }
            val item=MediaItem.Builder().setMediaId("audio-probe").setUri(files[0].toURI().toString()).setMediaMetadata(MediaMetadata.Builder().setTitle("I stayed up late.").setExtras(extras).build()).build()
            main { PlaybackSettings.setEnglishOnly(targetContext,false); PlaybackSettings.setPlaybackMode(targetContext,PlaybackMode.REPEAT_ONE);c!!.setMediaItems(listOf(item,item.buildUpon().setMediaId("probe2").build()));c!!.prepare();c!!.play() }
            waitFor { c!!.isPlaying }
            Thread.sleep(1600)
            homeActivity = startActivitySync(Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val homeBefore=position();Thread.sleep(700);check(position()>homeBefore+300) { "Home stopped native audio" }
            result.putString("homeKeepsAudio", "PASS MainActivity resume does not stop audio")
            val before=position();check(before>500)
            val notifications = targetContext.getSystemService(android.app.NotificationManager::class.java).activeNotifications
            val notification = notifications.firstOrNull { it.notification.actions?.isNotEmpty()==true }?.notification ?: error("Missing media notification/actions")
            result.putString("mediaNotification", "PASS actions="+notification.actions.joinToString { it.title.toString() })
            uiAutomation.executeShellCommand("input keyevent 223").close()
            Thread.sleep(3500)
            val after=position();check(after>before+2000) { "Screen-off playback did not advance: $before -> $after" }
            result.putString("screenOff","PASS $before -> $after")
            notification.actions.first { it.title.toString().contains("일시") || it.title.toString().contains("Pause",true) }.actionIntent.send()
            waitFor { !c!!.playWhenReady };Thread.sleep(250);val paused=position();Thread.sleep(1000);check(kotlin.math.abs(position()-paused)<150)
            result.putString("pause","PASS")
            main { PlaybackSettings.setEnglishOnly(targetContext,true) }
            waitFor { c!!.playbackState==Player.STATE_READY }
            main { check(c!!.currentMediaItem!!.localConfiguration!!.uri.toString().contains("probe-english"));check(!c!!.playWhenReady) }
            result.putString("englishSwitchWhilePaused","PASS")
            main { c!!.play() };waitFor { c!!.isPlaying }
            main { c!!.seekTo(c!!.duration-400) };Thread.sleep(1600);main {check(c!!.currentMediaItemIndex==0);check(c!!.currentPosition<5000)}
            result.putString("repeatOne","PASS")
            main { PlaybackSettings.setPlaybackMode(targetContext,PlaybackMode.REPEAT_ALL);c!!.seekToNextMediaItem() };waitFor{c!!.isPlaying};main{check(c!!.currentMediaItemIndex==1);c!!.seekTo(c!!.duration-400)};Thread.sleep(1600);main{check(c!!.currentMediaItemIndex==0)}
            result.putString("nextAndRepeatAll","PASS")
            main { PlaybackSettings.setEnglishOnly(targetContext,false) };waitFor{c!!.playbackState==Player.STATE_READY};main{check(c!!.currentMediaItem!!.localConfiguration!!.uri.toString().contains("probe-full"))}
            result.putString("disableEnglish","PASS")
            main { PlaybackSettings.setPlaybackMode(targetContext,PlaybackMode.PLAY_ONCE);c!!.seekTo(1,0);c!!.play() };waitFor{c!!.isPlaying};main{c!!.seekTo(c!!.duration-400)};waitFor{c!!.playbackState==Player.STATE_ENDED}
            result.putString("playOnceEnd","PASS")
            main { AudioPlaybackService.stopPlayback(targetContext) };Thread.sleep(500)
            result.putString("explicitStop","PASS")
            uiAutomation.executeShellCommand("input keyevent 224").close()
            uiAutomation.executeShellCommand("wm dismiss-keyguard").close()
            val monitor=addMonitor(AudioPlayerActivity::class.java.name,null,false)
            main { homeActivity!!.findViewById<android.view.View>(R.id.tabLessons).performClick() }
            Thread.sleep(600)
            main {
                val recycler=homeActivity!!.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.lessonRecyclerView)
                check(recycler.findViewHolderForAdapterPosition(0)!!.itemView.performClick())
            }
            val opened=waitForMonitorWithTimeout(monitor,5000) ?: error("Playlist did not open audio player")
            check(opened.intent.getStringExtra(AudioPlayerActivity.EXTRA_VIDEO_ID)==LessonRepository.videoIds().first())
            main {opened.finish()};removeMonitor(monitor)
            val declared=targetContext.packageManager.getPackageInfo(targetContext.packageName,android.content.pm.PackageManager.GET_ACTIVITIES).activities.orEmpty()
            check(declared.none {it.name=="com.example.baroenglish.PlayerActivity"})
            result.putString("audioOnlyNavigation","PASS playlist opens requested audio, no video Activity in manifest")
            result.putString("result","PASS native Media3 service controls; local copies of original audio, NOT device remote network")
        } catch(e:Throwable) { result.putString("result","FAIL "+e.toString()); result.putString("stack",e.stackTraceToString()) }
        finally {
            main { c?.release();AudioPlaybackService.stopPlayback(targetContext);PlaybackSettings.setEnglishOnly(targetContext,oldEnglish);PlaybackSettings.setPlaybackMode(targetContext,oldMode);activity?.finish();homeActivity?.finish() }
            files.forEach{it.delete()}
            uiAutomation.executeShellCommand("input keyevent 224").close()
        }
        finish(if(result.getString("result")!!.startsWith("PASS")) Activity.RESULT_OK else Activity.RESULT_CANCELED,result)
    }
}
