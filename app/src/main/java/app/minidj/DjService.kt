package app.minidj

/* The music's home: a media service that keeps playing with the screen off or the app in the background, with its notification
   and lock-screen controls (⏮ ⏯ ⏭). It holds the DJ (Brain), the player it puts songs on (ExoPlayer) and the little HTTP server the
   player page talks to (127.0.0.1 only, see Http). Closing the app from the recent apps while it is paused ends it; while it plays it goes on. */

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import java.io.File
import java.util.Locale
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class DjService : MediaSessionService() {
    companion object {
        @Volatile var port = 0
        val ready = mutableListOf<(Int) -> Unit>()
    }

    private lateinit var exo: ExoPlayer
    private lateinit var session: MediaSession
    private lateinit var songs: Songs
    private lateinit var brain: Brain
    private var http: Http? = null
    private val main = Handler(Looper.getMainLooper())
    /* THE SCREEN OFF. Between two songs the player is not playing: media3 would take the service out of the foreground, Android would freeze the
       app (and its little server), and the next song would never come. So while the music is MEANT to play (the brain says so: `going`),
       the service stays in the foreground and the CPU and the Wi-Fi stay awake, also between songs and while the next one downloads. Paused,
       all of it is let go. */
    @Volatile private var going = false
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    @SuppressLint("WakelockTimeout")
    private fun hold(on: Boolean) {
        if (on) { if (wake?.isHeld != true) wake?.acquire(); if (wifi?.isHeld != true) wifi?.acquire() }
        else { if (wake?.isHeld == true) wake?.release(); if (wifi?.isHeld == true) wifi?.release() }
    }

    /* ── THE PLAYER THE BRAIN PUTS SONGS ON. ExoPlayer lives on the main thread, and the brain's orders come on others ── */
    private inner class Phone(yt: Yt, songs: Songs) : DeviceHands(yt, songs) {
        private fun <T> onMain(f: () -> T): T { val t = FutureTask(f); main.post(t); try { return t.get(10, TimeUnit.SECONDS) } catch (e: ExecutionException) { throw e.cause ?: e } }
        override fun load(s: Song, from: Double, play: Boolean, volume: Int): Boolean {
            val f = songs.get(s.id) ?: return false
            songs.sounds(f)
            val md = MediaMetadata.Builder().setTitle(s.song).setArtist(s.artist).setArtworkUri(Uri.parse("https://i.ytimg.com/vi/${s.id}/hqdefault.jpg")).build()
            onMain {
                exo.setMediaItem(MediaItem.Builder().setUri(Uri.fromFile(f)).setMediaId(s.id).setMediaMetadata(md).build(), (from * 1000).toLong())
                exo.volume = volume / 100f; exo.prepare(); exo.playWhenReady = play
            }
            return true
        }
        override fun look(): Look? = onMain {
            exo.currentMediaItem?.let { m ->
                Look(m.mediaId, when { exo.playbackState == Player.STATE_ENDED -> 0; !exo.playWhenReady -> 2; exo.isPlaying -> 1; else -> 3 }, exo.currentPosition / 1000.0, if (exo.duration > 0) exo.duration / 1000.0 else 0.0,
                    err = exo.playerError != null, local = !songs.isNew(m.mediaId), wait = exo.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE)
            }
        }
        override fun play() = onMain { if (exo.playbackState == Player.STATE_IDLE) exo.prepare(); exo.play() }
        override fun pause() = onMain { exo.pause() }
        override fun seek(t: Double) = onMain { (exo.currentMediaItem != null).also { if (it) exo.seekTo((t * 1000).toLong()) } }
        override fun volume(v: Int) = onMain { exo.volume = (v / 100f).coerceIn(0f, 1f) }
        override fun told(on: Boolean, track: Boolean) { val g = on && track; if (g != going) { going = g; main.post { hold(going); onUpdateNotification(session, going) } } }
    }

    override fun onCreate() {
        super.onCreate()
        val loc = Locale.getDefault(); val es = loc.language == "es"
        val hl = loc.language.ifEmpty { "en" }; val gl = loc.country.ifEmpty { if (es) "MX" else "US" }
        wake = (getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "minidj:music").apply { setReferenceCounted(false) }
        wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
            .createWifiLock(if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else @Suppress("DEPRECATION") WifiManager.WIFI_MODE_FULL_HIGH_PERF, "minidj:music").apply { setReferenceCounted(false) }
        exo = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)   // headphones out: it pauses
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        val dir = File(filesDir, "dj"); val yt = Yt(hl, gl)
        songs = Songs(File(dir, "songs"), fetch = yt::fetch)
        brain = Brain(dir, { f -> assets.open("dj/$f").use { it.readBytes().toString(Charsets.UTF_8) } }, Phone(yt, songs), hl, gl, if (es) "pop latino actual" else "pop hits")

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) brain.event("ended") }
            /* the brain sees it in its next look; a file that does not play is not kept */
            override fun onPlayerError(error: PlaybackException) { exo.currentMediaItem?.let { songs.broken(it.mediaId) } }
            /* another app took the sound for good, or the headphones came out: it is paused, and it stays paused until somebody presses ▶ */
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS || reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)) brain.event("off")
            }
        })

        /* the notification and lock screen: ⏭ and ⏮ are the DJ's, ⏯ is the page's pause */
        val controls = object : ForwardingPlayer(exo) {
            override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
                .add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS).add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM).build()
            override fun isCommandAvailable(command: Int) = availableCommands.contains(command)
            override fun seekToNext() = brain.event("next")
            override fun seekToNextMediaItem() = seekToNext()
            override fun seekToPrevious() { if (exo.currentPosition > 5000) exo.seekTo(0) else brain.event("prev") }
            override fun seekToPreviousMediaItem() = seekToPrevious()
            override fun play() { brain.event("play"); super.play() }
            override fun pause() { brain.event("pause"); super.pause() }
        }
        session = MediaSession.Builder(this, controls).setSessionActivity(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build()
        addSession(session)

        http = Http.open({ rel -> try { assets.open("dj/page/$rel").use { it.readBytes() } } catch (e: Exception) { null } }, brain)
        port = http!!.listeningPort
        synchronized(ready) { ready.forEach { it(port) }; ready.clear() }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session

    /* in the foreground while the music is meant to play — also between two songs, when the player is not playing */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) = super.onUpdateNotification(session, startInForegroundRequired || going)

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!exo.playWhenReady || exo.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        port = 0
        http?.stop(); brain.close(); songs.close()
        hold(false)
        session.release(); exo.release()
        super.onDestroy()
    }
}
