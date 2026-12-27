package app.minidj

/* THE SONGS ON THIS DEVICE (files/dj/songs/<id>.m4a or .webm): each one is downloaded whole before it sounds, so no network ever cuts it. Their
   own (liked, in playlists) are fetched in the background and stay for good; of the others, the last 80 that sounded. */

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** @param fetch downloads a song into a folder: its file, or null when it cannot be played here; an IOException is the network
 *  @param afterMs their songs are looked for this long after the start, once the first one sounds */
class Songs(private val dir: File, private val rest: Int = 80, afterMs: Long = 20_000, private val fetch: (String, File) -> File?) : Closeable {
    private val locks = ConcurrentHashMap<String, Any>()
    private val came = ConcurrentHashMap<String, Long>()          // when each one came from the network
    private val tries = ConcurrentHashMap<String, Int>()
    @Volatile private var theirs = emptySet<String>()
    @Volatile private var missing = emptyList<String>()
    @Volatile private var restUntil = 0L
    private val keeper = Executors.newSingleThreadScheduledExecutor { Thread(it, "minidj-keeper").apply { isDaemon = true } }

    init {
        dir.mkdirs(); dir.listFiles()?.forEach { if (it.extension == "part") it.delete() }     // what a stopped download left
        keeper.scheduleWithFixedDelay({ keepOne() }, afterMs, 1500, TimeUnit.MILLISECONDS)
    }

    fun find(id: String): File? = EXT.map { File(dir, "$id.$it") }.firstOrNull { it.length() > SMALLEST }

    /** The song's file, downloaded now if it is not here (asked twice at once, it is downloaded once). Null: it cannot be played here. */
    fun get(id: String): File? {
        find(id)?.let { return it }
        synchronized(locks.computeIfAbsent(id) { Any() }) {
            find(id)?.let { return it }
            val f = fetch(id, dir) ?: return null
            came[id] = System.currentTimeMillis(); trim(id); return f
        }
    }
    /** It came from the network a moment ago: there is one. */
    fun isNew(id: String) = System.currentTimeMillis() - (came[id] ?: 0) < 10 * 60_000
    /** It is on: the last to go. */
    fun sounds(f: File) { f.setLastModified(System.currentTimeMillis()) }
    /** A file that does not play: away with it, it is downloaded again the next time. */
    fun broken(id: String) { find(id)?.delete(); came.remove(id) }

    /* ── their own: every one of them here, one at a time ── */
    fun keep(ids: List<String>) { theirs = ids.toSet(); missing = ids }
    private fun keepOne() {
        if (missing.isEmpty() || System.currentTimeMillis() < restUntil) return
        val l = missing; val id = l.firstOrNull { (tries[it] ?: 0) < 2 && find(it) == null }
        if (id == null) { if (missing === l) missing = emptyList(); return }
        try { tries[id] = (tries[id] ?: 0) + 1; get(id) } catch (e: IOException) { tries.remove(id); restUntil = System.currentTimeMillis() + 60_000 } catch (e: Throwable) { }
    }
    private fun trim(now: String) {
        val others = (dir.listFiles() ?: return).filter { it.isFile && it.extension in EXT && it.nameWithoutExtension != now && it.nameWithoutExtension !in theirs }
        others.sortedByDescending { it.lastModified() }.drop(rest).forEach { it.delete() }
    }
    override fun close() { keeper.shutdownNow() }

    companion object { val EXT = listOf("m4a", "webm"); const val SMALLEST = 100_000L }
}
