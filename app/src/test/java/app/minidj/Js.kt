package app.minidj

/* For the tests: a QuickJS of their own, on its own thread, with files of Mini DJ's project in it (minidj.dir, given by build.gradle.kts). */

import com.dokar.quickjs.QuickJs
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import java.io.Closeable
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors

val MINI_DJ = File(System.getProperty("minidj.dir"))
val BRIDGE = File("src/main/assets/dj/bridge.js")

/** What the app reads from its assets, from the projects' own files. */
fun source(f: String): String = (if (f == "bridge.js") BRIDGE else File(MINI_DJ, f)).readText()
fun page(rel: String): ByteArray? = File(File(MINI_DJ, "public"), rel).takeIf { it.isFile }?.readBytes()

class Js(vararg files: String) : Closeable {
    private val thread = Executors.newSingleThreadExecutor { Thread(null, it, "test-js", 8L shl 20).apply { isDaemon = true } }
    private val engine = thread.submit(Callable { QuickJs.create(thread.asCoroutineDispatcher()) }).get()
    init { for (f in files) run(File(MINI_DJ, f).readText(), f) }
    fun run(code: String, name: String = "test.js"): Any? = thread.submit(Callable { runBlocking { engine.evaluate<Any?>(code, name) } }).get()
    override fun close() { thread.submit { engine.close() }.get(); thread.shutdown() }
}
