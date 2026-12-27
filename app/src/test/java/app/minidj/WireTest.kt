package app.minidj

/* THE WHOLE CHAIN, on a computer: the page's requests → the app's server (Http) → the wire (Brain) → Mini DJ's brain in QuickJS → the hands, with a
   false YouTube (Mini DJ's test/world.js), the real disk and a false player whose seconds pass a hundred times faster. */

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

class WireTest {
    private val dir: File = Files.createTempDirectory("minidj").toFile()
    private val world = Js("test/world.js").apply { run("globalThis.W = DjWorld(async () => {}); globalThis.last = ''; 0") }
    @Volatile private var network = true
    @Volatile private var blocked = setOf<String>()
    private val fetched = CopyOnWriteArrayList<String>()
    private val heard = CopyOnWriteArrayList<String>()

    private fun fetch(id: String, to: File): File? {
        Thread.sleep(30); if (id in blocked) return null; if (!network) throw IOException("no network"); fetched.add(id)
        return File(to, "$id.m4a").apply { writeBytes(ByteArray(Songs.SMALLEST.toInt() + 1)) }
    }
    private inner class FalsePhone(songs: Songs) : DeviceHands(Yt("es", "MX"), songs) {
        inner class On(val s: Song, val from: Double, var at: Long, var paused: Boolean, val fresh: Boolean)
        @Volatile var on: On? = null; @Volatile var loud = -1; @Volatile var going = false; @Volatile var pushed = false; val titles = CopyOnWriteArrayList<Pair<String, String>>()
        var base = 0.0
        private fun t(o: On) = if (o.paused) base else minOf(100.0, base + (System.currentTimeMillis() - o.at) / 10.0)
        override fun http(url: String, method: String, headers: Map<String, String>, body: String?): Pair<Int, String> {
            if (!network) throw IOException("no network")
            synchronized(world) { return 200 to world.run("last = ${JSONObject.quote(url)}; (await W.http(${JSONObject.quote(url)}, { body: ${if (body == null) "undefined" else JSONObject.quote(body)} })).text") as String }
        }
        override fun load(s: Song, from: Double, play: Boolean, volume: Int): Boolean { val f = songs.get(s.id) ?: return false; songs.sounds(f); base = from; loud = volume; on = On(s, from, System.currentTimeMillis(), !play, songs.isNew(s.id)); if (play) heard.add(s.id); titles.add(s.artist to s.song); return true }
        override fun look() = on?.let { o -> val t = t(o); Look(o.s.id, if (t >= 100) 0 else if (o.paused) 2 else 1, t, 100.0, local = !o.fresh) }
        override fun play() { on?.let { if (it.paused) { it.at = System.currentTimeMillis(); it.paused = false } } }
        override fun pause() { on?.let { if (!it.paused) { base = t(it); it.paused = true } } }
        override fun seek(t: Double): Boolean { val o = on ?: return false; base = t; o.at = System.currentTimeMillis(); return true }
        override fun volume(v: Int) { loud = v }
        override fun told(on: Boolean, track: Boolean) { going = on && track }
    }

    private lateinit var songs: Songs
    private lateinit var phone: FalsePhone
    private lateinit var brain: Brain
    private lateinit var http: Http
    @Before fun open() {
        songs = Songs(File(dir, "songs"), rest = 5, afterMs = 200, fetch = ::fetch); phone = FalsePhone(songs)
        brain = Brain(dir, ::source, phone, "es", "MX", "rock", tickMs = 60); http = Http.open(::page, brain, 0)
    }
    private fun shut() { http.stop(); brain.close(); songs.close() }
    @After fun end() { shut(); world.close(); dir.deleteRecursively() }

    /* one request, as the page sends it: straight on the socket, so its Host and its bytes are what is tried */
    private fun raw(method: String, path: String, body: String? = null, dj: Boolean = true, host: String = "127.0.0.1:${http.listeningPort}"): Pair<Int, ByteArray> {
        Socket("127.0.0.1", http.listeningPort).use { s ->
            val b = body?.toByteArray() ?: ByteArray(0)
            s.getOutputStream().apply { write("$method $path HTTP/1.1\r\nHost: $host\r\nContent-Type: application/json\r\n${if (dj) "X-DJ: 1\r\n" else ""}Content-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(b); flush() }
            val all = s.getInputStream().readBytes(); val cut = String(all, Charsets.ISO_8859_1).indexOf("\r\n\r\n")
            return String(all, 0, cut, Charsets.ISO_8859_1).split(" ")[1].toInt() to all.copyOfRange(cut + 4, all.size)
        }
    }
    private fun ask(path: String, body: JSONObject? = null) = JSONObject(String(raw(if (body == null) "GET" else "POST", path, body?.toString()).second))
    private fun js(vararg p: Pair<String, Any?>) = JSONObject().apply { for ((k, v) in p) put(k, v) }
    private fun until(what: String, ms: Long = 8000, f: () -> Boolean) { val end = System.currentTimeMillis() + ms; while (!f()) { assertTrue("in time: $what — heard $heard", System.currentTimeMillis() < end); Thread.sleep(15) } }
    private fun song(n: Int) = "SONG" + n.toString().padStart(7, '0')
    private fun play(n: Int) = ask("/api/dj/play", js("id" to song(n), "title" to "Artist ${n shr 3} - Tune $n", "author" to "Artist ${n shr 3}"))

    @Test fun aSongAndWhatFollowsIt() {
        assertTrue(play(1000).getBoolean("ok")); assertEquals(song(1000), phone.on!!.s.id)
        assertEquals("the lock screen says who and what", "Artist 125" to "Tune 1000", phone.titles.last())
        until("three more, by themselves") { heard.size >= 4 }
        for (id in heard) assertTrue("$id is like the one that was picked", Math.abs(id.drop(4).toInt() - 1000) <= 120)
        assertEquals("none was downloaded twice", fetched.size, fetched.toSet().size)
        until("the queue says what comes") { ask("/api/dj/library").getJSONArray("list").length() > 8 }
        assertEquals("Radio · Tune 1000", ask("/api/dj/library").getString("list_name")); assertTrue("the service is told that the music goes on", phone.going)
        assertTrue("there is no video here", ask("/api/dj").getBoolean("audio"))
    }
    @Test fun pausedIsPaused() {
        play(1000); until("it moves") { phone.look()!!.t > 3 }
        ask("/api/dj", js("cmd" to "stop")); assertEquals(2, phone.look()!!.state); val n = heard.size; Thread.sleep(400); assertEquals("nothing else sounds", n, heard.size); assertFalse(phone.going)
        brain.event("play"); until("▶ from the lock screen") { phone.look()!!.state == 1 && phone.going }
        brain.event("off"); until("another app took the sound") { !phone.going }; phone.pause(); Thread.sleep(300); assertEquals("and it is not taken back", 2, phone.look()!!.state)
        brain.event("next"); until("⏭, paused: the next one waits") { phone.on!!.s.id != song(1000) }; assertEquals(2, phone.look()!!.state); brain.event("play"); until("and ▶ starts it") { phone.look()!!.state == 1 }
        ask("/api/dj/listen", js("vol" to 35)); until("its volume") { phone.loud == 35 }
        assertTrue(ask("/api/dj/seek", js("t" to 42)).getBoolean("ok"))
    }
    @Test fun accentsAndEmojis() {
        ask("/api/dj/find", js("q" to "canción ñandú 日本 🎵")); until("asked as it was written") { synchronized(world) { "canci%C3%B3n%20%C3%B1and%C3%BA%20%E6%97%A5%E6%9C%AC%20%F0%9F%8E%B5" in (world.run("last") as String).replace("+", "%20") || asked("canción ñandú 日本 🎵") } }
        val t = "Björk – Jóga (日本) 🎧"; assertTrue(ask("/api/dj/like", js("id" to song(7), "title" to t)).getBoolean("ok"))
        assertEquals(t, ask("/api/dj/library").getJSONArray("likes").getJSONObject(0).getString("title"))
        assertTrue("kept as it is", t in File(dir, "library.json").readText())
    }
    private fun asked(q: String) = ask("/api/dj/find", js("q" to q)).optString("q") == q

    @Test fun startedAgain() {
        play(1000); until("two songs") { heard.size >= 2 }; ask("/api/dj/like", js("id" to song(1000), "title" to "Artist 125 - Tune 1000")); val on = ask("/api/dj").getString("id"); shut(); heard.clear(); open()
        until("the song that was on is on") { heard.isNotEmpty() }; assertEquals(on, heard[0]); assertEquals(1, ask("/api/dj/library").getJSONArray("likes").length())
        until("and its radio goes on") { heard.size >= 3 }; for (id in heard) assertTrue(Math.abs(id.drop(4).toInt() - 1000) <= 120)
    }
    @Test fun noNetworkAndBlocked() {
        for (n in 700..702) ask("/api/dj/like", js("id" to song(n), "title" to "Artist 87 - Tune $n"))
        until("their songs are brought here by themselves") { (700..702).all { songs.find(song(it)) != null } }
        network = false; val r = play(1000); assertTrue("one of theirs sounds, not the silence: $r", (r.optJSONObject("track")?.optString("id") ?: "") in (700..702).map { song(it) } || !r.getBoolean("ok"))
        until("their songs sound") { heard.isNotEmpty() && heard.last() in (700..702).map { song(it) } }
        network = true; blocked = setOf(song(2000)); val b = play(2000); assertTrue("one that cannot be played here gives way to one like it: $b", b.getBoolean("ok") && Math.abs(b.getJSONObject("track").getString("id").drop(4).toInt() - 2000) <= 120)
    }
    @Test fun onlyTheLastOnesStay() {
        for (n in 1..12) { songs.get(song(n)); songs.sounds(songs.find(song(n))!!.also { Thread.sleep(12) }) }
        songs.keep(listOf(song(12))); songs.get(song(50)); val here = File(dir, "songs").list()!!.toSet()
        assertTrue("theirs and the new one are here: $here", "${song(12)}.m4a" in here && "${song(50)}.m4a" in here); assertEquals("and the last five", 7, here.size); assertFalse("${song(1)}.m4a" in here)
        val t = List(4) { Thread { songs.get(song(99)) } }; t.forEach { it.start() }; t.forEach { it.join() }; assertEquals("asked at once, downloaded once", 1, fetched.count { it == song(99) })
    }
    @Test fun nobodyElse() {
        assertEquals(403, raw("POST", "/api/dj", """{"cmd":"next"}""", dj = false).first); assertEquals(403, raw("GET", "/api/dj", host = "evil.example").first)
        assertEquals(404, raw("GET", "/api/dj/nothing").first); assertEquals(400, raw("POST", "/api/dj/play", """{"id":"no"}""").first); assertEquals(400, raw("POST", "/api/dj/find", "x".repeat(100_001)).first)
        assertEquals("a body that is no JSON does not break it", 400, raw("POST", "/api/dj", "{").first)
        val (code, html) = raw("GET", "/"); assertEquals(200, code); assertTrue(String(html) == String(page("index.html")!!)); assertEquals(200, raw("GET", "/player.js").first); assertEquals(404, raw("GET", "/package-lock.json").first)
        assertTrue(raw("GET", "/../package.json").first >= 400); assertEquals(204, raw("GET", "/api/dj/frame").first)
        play(1000); val n = heard.size; assertEquals(200, raw("POST", "/api/dj/bye", dj = false).first); Thread.sleep(200); assertTrue("closing the page stops nothing", heard.size >= n && phone.going)
    }
}
