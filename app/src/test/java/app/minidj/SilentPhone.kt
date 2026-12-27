package app.minidj

/* For the tests on a computer: the real network and the real disk, and a player that makes no sound and only lets the time pass (each song is taken
   for 3 minutes long). It writes down what it is told in `log`. */
class SilentPhone(yt: Yt, songs: Songs, private val log: (String) -> Unit = {}) : DeviceHands(yt, songs) {
    @Volatile var on: Song? = null
    @Volatile private var base = 0.0
    @Volatile private var since = 0L      // 0: paused
    private fun t() = minOf(LONG, base + if (since > 0) (System.currentTimeMillis() - since) / 1000.0 else 0.0)
    override fun load(s: Song, from: Double, play: Boolean, volume: Int): Boolean {
        val f = songs.get(s.id) ?: return false.also { log("cannot be played ${s.id} «${s.title}»") }
        songs.sounds(f); on = s; base = from; since = if (play) System.currentTimeMillis() else 0
        log("on ${s.id} ${f.name} ${f.length()} bytes «${s.song}» · ${s.artist} play=$play volume=$volume"); return true
    }
    override fun look() = on?.let { Look(it.id, if (t() >= LONG) 0 else if (since == 0L) 2 else 1, t(), LONG, local = !songs.isNew(it.id)) }
    override fun play() { if (since == 0L) since = System.currentTimeMillis(); log("play") }
    override fun pause() { base = t(); since = 0; log("pause") }
    override fun seek(t: Double): Boolean { base = t; if (since > 0) since = System.currentTimeMillis(); log("seek $t"); return on != null }
    override fun volume(v: Int) { log("volume $v") }
    override fun told(on: Boolean, track: Boolean) { log("goes on: ${on && track}") }
    companion object { const val LONG = 180.0 }
}
