package app.minidj

/* WHAT THE BRAIN ASKS OF THIS DEVICE (Mini DJ's core/brain.js says at its top what each hand must do): a network, the songs on the disk and a
   player. The network and the disk are here, the same in the app and in its tests on a computer; the player is given by whoever has one
   (DjService: ExoPlayer). An IOException means that there was no answer from the network, nothing else. */

import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** @param song @param artist the title, read: what a lock screen shows */
class Song(val id: String, val title: String, val author: String, val song: String, val artist: String)

/** The song that is on. @param state 0 ended · 1 playing · 2 paused · 3 loading @param local it was here already, so it says nothing about the network
 *  @param wait something else has the sound for a moment (a call): leave it alone */
class Look(val id: String, val state: Int, val t: Double, val d: Double, val err: Boolean = false, val local: Boolean = true, val wait: Boolean = false)

interface Hands {
    fun http(url: String, method: String, headers: Map<String, String>, body: String?): Pair<Int, String>
    fun has(id: String): Boolean
    fun mine(ids: List<String>)
    fun soon(id: String): Boolean
    fun load(s: Song, from: Double, play: Boolean, volume: Int): Boolean
    fun look(): Look?
    fun play()
    fun pause()
    fun seek(t: Double): Boolean
    fun volume(v: Int)
    fun told(on: Boolean, track: Boolean)
}

abstract class DeviceHands(yt: Yt, protected val songs: Songs) : Hands {
    private val web = yt.http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build()
    override fun http(url: String, method: String, headers: Map<String, String>, body: String?): Pair<Int, String> {
        val r = okhttp3.Request.Builder().url(url).method(method, body?.toRequestBody())
        for ((k, v) in headers) r.header(k, v)
        web.newCall(r.build()).execute().use { return it.code to (it.body?.string() ?: "") }
    }
    override fun has(id: String) = songs.find(id) != null
    override fun mine(ids: List<String>) = songs.keep(ids)
    override fun soon(id: String) = songs.get(id) != null
}
