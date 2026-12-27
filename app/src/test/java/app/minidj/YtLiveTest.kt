package app.minidj

/* Against YouTube itself (needs the network): the brain's own search, inside QuickJS, and the sound of what it finds. This is the part YouTube can
   break; when the sound does not come, the fix is a newer NewPipe Extractor; when the search does not, it is Mini DJ's core/youtube.js. */

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class YtLiveTest {
    @Test fun aSearchItsSongAndItsSound() {
        val dir = Files.createTempDirectory("minidj-live").toFile(); val yt = Yt("es", "MX")
        dir.resolve("state.json").writeText("""{"on":false}""")   // paused: it does not begin by itself
        val songs = Songs(dir.resolve("songs"), fetch = yt::fetch)
        val quiet = SilentPhone(yt, songs)
        val brain = Brain(dir, ::source, quiet, "es", "MX", "rock", tickMs = 1000)
        try {
            fun ask(path: String, b: JSONObject? = null) = JSONObject(brain.api(if (b == null) "GET" else "POST", path, body = b?.toString() ?: "{}").json)
            var t0 = System.currentTimeMillis(); val found = ask("/api/dj/find", JSONObject().put("q", "nirvana")); val items = found.getJSONArray("items")
            println("search: ${items.length()} songs in ${System.currentTimeMillis() - t0} ms: " + List(minOf(4, items.length())) { items.getJSONObject(it).getString("title") }); assertTrue(items.length() >= 10)
            t0 = System.currentTimeMillis(); val first = items.getJSONObject(0); val r = ask("/api/dj/play", JSONObject().put("id", first.getString("id")).put("title", first.getString("title")))
            println("put on in ${System.currentTimeMillis() - t0} ms: $r"); assertTrue(r.getBoolean("ok")); assertEquals(first.getString("id"), quiet.on!!.id)
            val f = songs.find(first.getString("id"))!!; println("${f.name}: ${f.length()} bytes"); assertTrue(f.length() > 1_000_000)
            if (f.extension == "m4a") assertEquals("an MP4 file", "ftyp", String(f.readBytes().copyOfRange(4, 8)))
            val end = System.currentTimeMillis() + 30_000; while (ask("/api/dj/library").getJSONArray("list").length() < 10 && System.currentTimeMillis() < end) Thread.sleep(500)
            val next = ask("/api/dj/library").getJSONArray("list"); println("what follows it: " + List(minOf(6, next.length())) { next.getJSONObject(it).getString("title") }); assertTrue(next.length() >= 10)
        } finally { brain.close(); songs.close(); dir.deleteRecursively() }
    }
}
