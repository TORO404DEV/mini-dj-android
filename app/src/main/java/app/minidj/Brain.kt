package app.minidj

/* THE DJ. What plays, what follows it, the search, the queue, the liked songs and the playlists are Mini DJ's own brain: core/brain.js and
   core/youtube.js, the very files the desktop app runs (Mini DJ's CONTRIBUTING.md, «One brain, one page»), inside QuickJS, a small
   JavaScript engine. NOTHING ABOUT THE MUSIC IS DECIDED IN THIS APP: it is changed there, once, and this app has it the next time it is built.

   This class is the wire between the two (its other end: assets/dj/bridge.js). JavaScript runs on ONE thread and nothing waits there: what
   takes its time (the network, the player) goes to other threads and comes back as an event. The only code this side runs is a call with a
   number, or a word of its own, in it: what the call carries is read by JavaScript with __take(number), so no text ever becomes code. */

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.function
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicLong

/** @param dir where the state and the library are kept (state.json, library.json) @param source a file of dj/ by its name, as text
 *  @param first the style of a first start @param tickMs how often it looks at the player */
class Brain(private val dir: File, source: (String) -> String, private val hands: Hands, hl: String, gl: String, first: String, tickMs: Long = 2000) : Closeable {
    class Answer(val code: Int, val json: String)

    private val js: ExecutorService = Executors.newSingleThreadExecutor { Thread(null, it, "minidj-brain", 4L shl 20) }   // its own stack: QuickJS may use 1 MB of it
    private val jobs = Executors.newCachedThreadPool { Thread(it, "minidj-hand").apply { isDaemon = true } }
    private val clock = Executors.newSingleThreadScheduledExecutor { Thread(it, "minidj-clock").apply { isDaemon = true } }
    private val carried = ConcurrentHashMap<Long, String>()                     // what a number carries: JavaScript's jobs count up from 1, the page's requests down from −1
    private val asked = ConcurrentHashMap<Long, CompletableFuture<Answer>>()
    private val count = AtomicLong()
    private var engine: QuickJs? = null                                         // touched on its own thread only
    @Volatile private var closed = false

    init {
        dir.mkdirs()
        carried[0] = JSONObject().put("hl", hl).put("gl", gl).put("first", first).toString()
        js.execute { try { start(source) } catch (e: Throwable) { log("the brain did not start", e) } }
        clock.scheduleWithFixedDelay({ event("tick") }, minOf(300, tickMs), tickMs, TimeUnit.MILLISECONDS)
    }

    private fun num(x: Any?) = (x as Number).toLong()
    private fun start(source: (String) -> String) {
        val q = QuickJs.create(js.asCoroutineDispatcher()); engine = q
        q.function("__take") { a -> carried.remove(num(a[0])) ?: "null" }
        q.function("__do") { a -> begin(a[0] as String, num(a[1]), a[2] as String) }
        q.function("__answer") { a -> asked[num(a[0])]?.complete(Answer(num(a[1]).toInt(), a[2] as String)); null }
        q.function("__read") { a -> read(a[0] as String) }
        q.function("__write") { a -> write(a[0] as String, a[1] as String) }
        q.function("__has") { a -> hands.has(a[0] as String) }
        q.function("__mine") { a -> val l = JSONArray(a[0] as String); hands.mine(List(l.length()) { l.getString(it) }) }
        q.function("__told") { a -> hands.told(a[0] == true, a[1] == true) }
        for (f in listOf("core/youtube.js", "core/brain.js", "bridge.js")) runBlocking { q.evaluate<Any?>(source(f), f) }
    }
    /* a call, on JavaScript's thread: it runs, and with it all it sets in motion, until there is nothing left to do but wait */
    private fun run(call: String) {
        if (closed) return
        try { js.execute { val q = engine; if (q != null) try { runBlocking { q.evaluate<Any?>(call) } } catch (e: Throwable) { log(call, e) } } } catch (e: RejectedExecutionException) { }
    }

    /** What happened outside: tick · ended (the song) · next · prev · play · pause (somebody asked) · off (a call, the headphones out). */
    fun event(what: String) = run("__on('$what')")

    /** What the page asks (/api/dj…): waits for the answer. Never from the main thread, where the player lives. */
    fun api(method: String, path: String, query: Map<String, String> = emptyMap(), body: String = "{}"): Answer {
        val k = -count.incrementAndGet(); val answer = CompletableFuture<Answer>(); asked[k] = answer
        carried[k] = JSONObject().put("method", method).put("path", path).put("query", JSONObject(query)).put("body", body).toString()
        run("__api($k)")
        try { return answer.get(90, TimeUnit.SECONDS) } catch (e: TimeoutException) { return Answer(504, """{"ok":false,"error":"YouTube no contestó."}""") } finally { asked.remove(k); carried.remove(k) }
    }

    /* a job JavaScript started: done on another thread, and back with what came of it. No answer from the network is said apart: the brain has
       their own songs for it */
    private fun begin(name: String, k: Long, args: String) {
        val a = JSONArray(args)
        fun done(r: JSONObject) { if (closed) return; carried[k] = r.toString(); run("__done($k)") }
        try {
            if (name == "wait") { clock.schedule({ done(JSONObject().put("value", true)) }, a.getLong(0), TimeUnit.MILLISECONDS); return }
            jobs.execute {
                done(try { JSONObject().put("value", does(name, a) ?: JSONObject.NULL) }
                    catch (e: IOException) { JSONObject().put("error", "YouTube no contestó.").put("offline", true) }
                    catch (e: Throwable) { log(name, e); JSONObject().put("error", (e.message ?: e.javaClass.simpleName).take(160)) })
            }
        } catch (e: RejectedExecutionException) { }
    }
    private fun does(name: String, a: JSONArray): Any? = when (name) {
        "http" -> { val o = a.optJSONObject(1) ?: JSONObject(); val h = o.optJSONObject("headers") ?: JSONObject()
            val (status, text) = hands.http(a.getString(0), o.optString("method", "GET"), h.keys().asSequence().associateWith { h.getString(it) }, if (o.isNull("body")) null else o.getString("body"))
            JSONObject().put("status", status).put("text", text) }
        "load" -> { val s = a.getJSONObject(0); val how = a.getJSONObject(1)
            hands.load(Song(s.getString("id"), s.optString("title"), s.optString("author"), s.optString("song"), s.optString("artist")), how.optDouble("from", 0.0), how.optBoolean("play", true), how.optInt("volume", 100)) }
        "look" -> hands.look()?.let { JSONObject().put("there", true).put("id", it.id).put("title", "").put("author", "").put("state", it.state).put("t", it.t).put("d", it.d).put("err", it.err).put("local", it.local).put("wait", it.wait) }
        "play" -> { hands.play(); true }
        "pause" -> { hands.pause(); true }
        "seek" -> hands.seek(a.getDouble(0))
        "volume" -> { hands.volume(a.getInt(0)); true }
        "soon" -> hands.soon(a.getJSONObject(0).getString("id"))
        else -> throw IllegalArgumentException("no hand «$name»")
    }

    private fun read(name: String): String = try { File(dir, "$name.json").readText() } catch (e: IOException) { "" }
    private fun write(name: String, text: String) {
        try { val t = File(dir, "$name.json.tmp").toPath(); Files.write(t, text.toByteArray()); Files.move(t, File(dir, "$name.json").toPath(), StandardCopyOption.REPLACE_EXISTING) } catch (e: IOException) { log("write $name", e) }
    }
    private fun log(what: String, e: Throwable) { if (!closed) System.err.println("[mini-dj] $what: $e") }

    override fun close() {
        closed = true; clock.shutdownNow(); jobs.shutdownNow()
        js.execute { engine?.close(); engine = null }; js.shutdown()
        asked.values.forEach { it.complete(Answer(503, """{"ok":false}""")) }
    }
}
