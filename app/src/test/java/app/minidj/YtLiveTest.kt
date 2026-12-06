package app.minidj

/* Against YouTube itself (needs the network): a search, a song's Mix, its audio address and the first megabytes of its audio.
   This is the part YouTube can break; when it does, the fix is a newer NewPipe Extractor. */

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class YtLiveTest {
    private val yt = Yt("es", "MX")

    @Test fun searchRelatedAudio() {
        val found = yt.search("Shakira Hips Don't Lie")
        println("search: " + found.take(5).joinToString { "${it.id} ${it.dur}s ${it.title}" })
        assertTrue(found.size >= 5)
        val songs = found.filter { Engine.okSong(it) }
        assertTrue("some results are songs", songs.isNotEmpty())
        val id = songs.first().id

        val rel = yt.related(id)
        println("related(${rel.size}): " + rel.take(6).joinToString { "${it.id} ${it.dur}s ${it.title}" })
        assertTrue(rel.size >= 10)
        assertTrue("the mix gives songs", rel.count { Engine.okSong(it, needDur = false) } >= 10)

        val a = yt.audio(id)
        println("audio: ${a.ext} ${a.dur}s ${a.title} · ${a.author}")
        assertTrue(a.url.startsWith("https://"))
        val f = File.createTempFile("minidj", "." + a.ext); f.delete()
        val t0 = System.currentTimeMillis()
        yt.download(a.url, f)
        println("downloaded ${f.length()} bytes in ${System.currentTimeMillis() - t0} ms")
        assertTrue(f.length() > 1_000_000)
        val head = f.readBytes().copyOfRange(0, 12)
        if (a.ext == "m4a") assertTrue("an MP4 file", String(head, 4, 4) == "ftyp")
        f.delete()
    }

    @Test fun songsOnly() {
        assertTrue(Engine.BANNED.containsMatchIn("Reggaeton Mix 2024 - 2 horas"))
        assertTrue(!Engine.BANNED.containsMatchIn("Daddy Yankee - Gasolina (Remix)"))
        val (a, s) = Engine.split("Shakira - Hips Don't Lie (Official Video) ft. Wyclef Jean", "shakiraVEVO")
        assertTrue(a == "Shakira" && s.startsWith("Hips Don't Lie"))
    }
}
