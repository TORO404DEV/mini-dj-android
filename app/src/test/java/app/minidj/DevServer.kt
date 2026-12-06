package app.minidj

/* The whole app minus Android, on the PC: the real engine, the real server and the real player page, with a player that only
   writes down what it was told. Runs only with MINIDJ_DEV=1 (it stays up for MINIDJ_DEV_S seconds on 127.0.0.1:48481), for
   trying the page in a browser at a tablet's size. */

import org.junit.Assume
import org.junit.Test
import java.io.File

class DevServer {
    @Test fun serve() {
        Assume.assumeTrue(System.getenv("MINIDJ_DEV") == "1")
        val dir = File(System.getProperty("java.io.tmpdir"), "minidj-dev").apply { mkdirs() }
        val log = File(dir, "out.log").apply { writeText("") }
        val e = Engine(dir, Yt("es", "MX"), "pop latino actual")
        e.out = object : Out {
            @Volatile override var posT = 0.0
            @Volatile override var posD = 0.0
            @Volatile override var isPlaying = false
            override fun load(file: File, id: String, title: String, artist: String, playNow: Boolean) {
                log.appendText("load $id ${file.length()} bytes «$title» · $artist play=$playNow\n"); posT = 0.0; posD = 200.0; isPlaying = playNow }
            override fun play() { log.appendText("play\n"); isPlaying = true }
            override fun pause() { log.appendText("pause\n"); isPlaying = false }
            override fun volume(v: Float) { log.appendText("volume $v\n") }
            override fun seek(seconds: Double) { log.appendText("seek $seconds\n"); posT = seconds }
        }
        val pub = File("src/main/assets/public")
        val http = Http.open({ rel -> File(pub, rel).takeIf { it.isFile }?.readBytes() }, e, 48481)
        e.restore()
        Thread.sleep((System.getenv("MINIDJ_DEV_S") ?: "600").toLong() * 1000)
        http.stop()
    }
}
