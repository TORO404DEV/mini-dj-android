package app.minidj

/* THE APP WITHOUT ANDROID, on the computer: the same server, wire and brain, the real YouTube and the real page, with a player that makes no sound.
   For looking at the page in a browser at a phone's or a tablet's size. It runs only with MINIDJ_DEV=1, for MINIDJ_DEV_S seconds:
     MINIDJ_DEV=1 ./gradlew :app:testDebugUnitTest --tests '*DevServer'      then http://127.0.0.1:48481/?desktop&audio */

import org.junit.Assume
import org.junit.Test
import java.io.File

class DevServer {
    @Test fun serve() {
        Assume.assumeTrue(System.getenv("MINIDJ_DEV") == "1")
        val dir = File(System.getProperty("java.io.tmpdir"), "minidj-dev").apply { mkdirs() }; val log = File(dir, "out.log").apply { writeText("") }
        val yt = Yt("es", "MX"); val songs = Songs(File(dir, "songs"), fetch = yt::fetch)
        val brain = Brain(dir, ::source, SilentPhone(yt, songs) { log.appendText(it + "\n") }, "es", "MX", "pop latino actual")
        val http = Http.open(::page, brain, 48481)
        Thread.sleep((System.getenv("MINIDJ_DEV_S") ?: "600").toLong() * 1000)
        http.stop(); brain.close(); songs.close()
    }
}
