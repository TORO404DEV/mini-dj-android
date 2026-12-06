package app.minidj

/* The music's home: a media service that keeps playing with the screen off or the app in the background, with its notification
   and lock-screen controls (⏮ ⏯ ⏭). It owns the engine, the player and the little HTTP server the player page talks to
   (127.0.0.1 only, see Http). Closing the app from the recent apps while it is paused ends it; while it plays it goes on. */

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import java.io.File
import java.util.Locale

@OptIn(UnstableApi::class)
class DjService : MediaSessionService() {
    companion object {
        @Volatile var port = 0
        val ready = mutableListOf<(Int) -> Unit>()
    }

    private lateinit var exo: ExoPlayer
    private lateinit var session: MediaSession
    private lateinit var engine: Engine
    private var http: Http? = null
    private val main = Handler(Looper.getMainLooper())
    private var fails = 0
    /* THE SCREEN OFF (2026-12-05, on the tablet: the music stopped). Between two songs the player is not playing: media3 took the
       service out of the foreground, Android froze the app (and its little server: «¿está abierto su servidor?»), and the next
       song never came. Now, while the music is meant to play (engine.on), the service stays in the foreground, and the CPU and the
       Wi-Fi stay awake, also between songs and while the next one downloads. Paused, all of it is let go. */
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    @SuppressLint("WakelockTimeout")
    private fun hold(on: Boolean) {
        if (on) { if (wake?.isHeld != true) wake?.acquire(); if (wifi?.isHeld != true) wifi?.acquire() }
        else { if (wake?.isHeld == true) wake?.release(); if (wifi?.isHeld == true) wifi?.release() }
    }

    override fun onCreate() {
        super.onCreate()
        val loc = Locale.getDefault(); val es = loc.language == "es"
        val hl = loc.language.ifEmpty { "en" }; val gl = loc.country.ifEmpty { if (es) "MX" else "US" }
        engine = Engine(File(filesDir, "dj"), Yt(hl, gl), if (es) "pop latino actual" else "pop hits")

        exo = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)   // headphones out: it pauses
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        val out = object : Out {
            @Volatile override var posT = 0.0
            @Volatile override var posD = 0.0
            @Volatile override var isPlaying = false
            override fun load(file: File, id: String, title: String, artist: String, playNow: Boolean) = main.post {
                val md = MediaMetadata.Builder().setTitle(title).setArtist(artist).setArtworkUri(Uri.parse(Engine.cover(id))).build()
                exo.setMediaItem(MediaItem.Builder().setUri(Uri.fromFile(file)).setMediaId(id).setMediaMetadata(md).build())
                exo.prepare(); exo.playWhenReady = playNow; posT = 0.0; posD = 0.0
            }.let { }
            override fun play() = main.post { if (exo.playbackState == Player.STATE_IDLE) exo.prepare(); exo.play() }.let { }
            override fun pause() = main.post { exo.pause() }.let { }
            override fun volume(v: Float) = main.post { exo.volume = v.coerceIn(0f, 1f) }.let { }
            override fun seek(seconds: Double) = main.post { exo.seekTo((seconds * 1000).toLong()); posT = seconds }.let { }
        }
        engine.out = out
        wake = (getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "minidj:music").apply { setReferenceCounted(false) }
        wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
            .createWifiLock(if (android.os.Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else @Suppress("DEPRECATION") WifiManager.WIFI_MODE_FULL_HIGH_PERF, "minidj:music").apply { setReferenceCounted(false) }
        /* where the song is, for the page: read on the player's thread twice a second */
        main.post(object : Runnable { override fun run() {
            out.posT = exo.currentPosition / 1000.0; out.posD = if (exo.duration > 0) exo.duration / 1000.0 else 0.0; out.isPlaying = exo.isPlaying
            hold(engine.on && engine.track != null)
            main.postDelayed(this, 500) } })
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) { fails = 0; engine.async { engine.next("sigue") } }
                if (state == Player.STATE_READY) fails = 0
            }
            override fun onPlayerError(error: PlaybackException) {
                engine.note = "Esa canción no se pudo reproducir: " + (error.message ?: "").take(80)
                if (++fails <= 4) engine.async { engine.next("la anterior falló") }
            }
        })

        /* the notification and lock screen: ⏭ asks the DJ for the next song, ⏮ the last one, ⏯ is the page's pause */
        val dj = object : ForwardingPlayer(exo) {
            override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
                .add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS).add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM).build()
            override fun isCommandAvailable(command: Int) = availableCommands.contains(command)
            override fun seekToNext() { engine.async { engine.next("la pediste cambiar") } }
            override fun seekToNextMediaItem() = seekToNext()
            override fun seekToPrevious() { if (exo.currentPosition > 5000) exo.seekTo(0) else engine.async { engine.prev() } }
            override fun seekToPreviousMediaItem() = seekToPrevious()
            override fun play() { engine.turn(true); super.play() }
            override fun pause() { engine.turn(false); super.pause() }
        }
        session = MediaSession.Builder(this, dj).setSessionActivity(
            android.app.PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE)).build()
        addSession(session)

        http = Http.open({ rel -> try { assets.open("public/$rel").use { it.readBytes() } } catch (e: Exception) { null } }, engine)
        port = http!!.listeningPort
        synchronized(ready) { ready.forEach { it(port) }; ready.clear() }
        engine.restore()
        engine.keepLikesLocal()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session

    /* in the foreground while the music is meant to play — also between two songs, when the player is not playing */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        super.onUpdateNotification(session, startInForegroundRequired || (engine.on && engine.track != null))
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!exo.playWhenReady || exo.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        engine.save()
        http?.stop()
        hold(false)
        session.release(); exo.release()
        port = 0
        super.onDestroy()
    }
}
