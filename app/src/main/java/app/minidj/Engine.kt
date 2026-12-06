package app.minidj

/* Mini DJ's engine on Android — the same rules as lib/dj.cjs on the desktop, answering the same /api/dj/… the player page
   (assets/public/player.js) calls:
   SONGS, one after another, never a mix, a compilation, a playlist, an album, a live set or anything over 8 minutes (BANNED, MAX_S);
   when one ends, the queue, then the playlist (or radio) that plays, then songs like the one that played (YouTube's «Mix» of it),
   then a search for the vibe. Nothing played in the last 60 songs again. «Mis canciones», playlists and «no me gusta» as on the
   desktop. What is different: no browser — the audio comes from Yt (no ads at all) and plays in the app's own player (Out). */

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

interface Out {
    fun load(file: File, id: String, title: String, artist: String, playNow: Boolean)
    fun play()
    fun pause()
    fun volume(v: Float)
    fun seek(seconds: Double)
    /* read by the engine from any thread: kept up to date by the player's own thread */
    val posT: Double
    val posD: Double
    val isPlaying: Boolean
}

class Engine(private val dir: File, private val yt: Yt, vibe0: String) {
    lateinit var out: Out
    private val bg = Executors.newFixedThreadPool(3)
    fun async(f: () -> Unit) { bg.execute { try { f() } catch (e: Throwable) { } } }

    companion object {
        const val MIN_S = 95; const val MAX_S = 480
        val BANNED = Regex("""(^|[^e])mix\b|\bmixes\b|megamix|playlist|lista de reproducci|compilaci|recopilaci|full album|[áa]lbum completo|\b\d+\s*(hours?|horas?|hrs?)\b|non ?-?stop|grandes [ée]xitos|greatest hits|best of|lo mejor de|\btop \d+|dj set|live set|\bsesi[óo]n\b|\bsession\b|enganchado|mashup|medley|24/7|\bradio\b|concierto completo|full concert|\bcanciones\b|\bsongs\b|\bvol\.? ?\d""", RegexOption.IGNORE_CASE)
        val VID = Regex("^[A-Za-z0-9_-]{11}$")
        const val MAX_LIKES = 2000; const val MAX_LISTS = 60; const val MAX_IN_LIST = 500; const val RMAX = 50
        fun okSong(c: Song, needDur: Boolean = true) = c.id.isNotEmpty() && c.title.isNotEmpty() && !BANNED.containsMatchIn(c.title) &&
            (if (c.dur > 0) c.dur in MIN_S..MAX_S else !needDur)
        fun norm(t: String?): String = (t ?: "").lowercase()
            .replace(Regex("""\(.*?\)|\[.*?\]|official|oficial|video|lyrics?|letra|visualizer|audio|hd|4k|\|.*$"""), "")
            .replace(Regex("[^a-z0-9áéíóúñü ]"), " ").replace(Regex("\\s+"), " ").trim().take(40)
        fun cleanTitle(s: Any?): String = (s?.toString() ?: "").replace(Regex("[\\u0000-\\u001f\\u007f]"), " ").replace(Regex("\\s+"), " ").trim().take(200)
        fun cleanName(s: Any?): String = cleanTitle(s).take(40)
        fun cover(id: String) = "https://i.ytimg.com/vi/$id/hqdefault.jpg"
        fun fold(s: String?): String = Normalizer.normalize((s ?: "").lowercase(), Normalizer.Form.NFD).replace(Regex("[\\u0300-\\u036f]"), "").replace(Regex("[^a-z0-9ñ ]"), " ")
        /* «Artist - Song (Official Video)» → its artist and its song; no dash: the channel is the artist */
        fun split(title: String?, author: String?): Pair<String, String> {
            val t = (title ?: "").replace(Regex("""^[\s|/\-–—]+"""), "")
                .replace(Regex("""\s*[(\[][^)\]]*(official|oficial|video|v[ií]deo|lyric|letra|audio|visuali|\bhd\b|4k|\bmv\b|clip)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s*\{[^}]*\}"""), "").replace(Regex("""\s*(\||//).*$"""), "").replace(Regex("\\s+"), " ").trim()
            val ch = (author ?: "").replace(Regex("""\s*-\s*topic$""", RegexOption.IGNORE_CASE), "").replace(Regex("vevo$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s*(official|oficial)\b.*$""", RegexOption.IGNORE_CASE), "").trim()
            val m = Regex("""^(.+?)\s+[-–—]\s+(.+)$""").find(t)
            return if (m != null) m.groupValues[1].trim() to m.groupValues[2].trim() else ch to (t.ifEmpty { title ?: "" })
        }
    }

    /* ── the state (state.json) and his library (library.json), as on the desktop ── */
    class Track(val id: String, var title: String, var author: String, var dur: Int, val at: Long, val why: String, val chosen: Boolean)
    class QItem(val qid: String, val id: String, val title: String, val author: String, val q: String)
    class LState(val pid: String, val name: String, val items: MutableList<Song>, var i: Int, val shuffle: Boolean, val radio: Boolean)
    class Like(val id: String, val title: String, val author: String, val likedAt: Long)
    class PList(val id: String, var name: String, val created: Long, val songs: MutableList<Song>)

    @Volatile var on = true
    var vibe = vibe0
    val queue = CopyOnWriteArrayList<QItem>()
    val history = CopyOnWriteArrayList<Track>()
    @Volatile var track: Track? = null
    @Volatile var list: LState? = null
    val likes = CopyOnWriteArrayList<Like>()
    val playlists = CopyOnWriteArrayList<PList>()
    val dislikes = CopyOnWriteArrayList<Like>()
    private var dis = setOf<String>()
    @Volatile var note = ""
    @Volatile var busy = false
    private val lock = Any()

    private val stf = File(dir, "state.json"); private val libf = File(dir, "library.json")
    val songsDir = File(dir, "songs").apply { mkdirs() }

    private fun songJ(s: Song) = JSONObject().put("id", s.id).put("title", s.title).put("author", s.author).put("dur", s.dur)
    private fun songOf(o: JSONObject) = Song(o.optString("id"), o.optString("title"), o.optString("author"), o.optInt("dur"))
    private fun trackJ(t: Track) = JSONObject().put("id", t.id).put("title", t.title).put("author", t.author).put("dur", t.dur).put("at", t.at).put("why", t.why).put("chosen", t.chosen)
    private fun trackOf(o: JSONObject) = Track(o.optString("id"), o.optString("title"), o.optString("author"), o.optInt("dur"), o.optLong("at"), o.optString("why"), o.optBoolean("chosen"))
    private fun write(f: File, j: JSONObject) { try { val t = File(f.path + ".tmp"); t.writeText(j.toString()); t.renameTo(f) } catch (e: Exception) { } }

    fun save() = synchronized(lock) {
        val j = JSONObject().put("on", on).put("vibe", vibe)
            .put("queue", JSONArray(queue.take(30).map { JSONObject().put("qid", it.qid).put("id", it.id).put("title", it.title).put("author", it.author).put("q", it.q) }))
            .put("history", JSONArray(history.takeLast(60).map { trackJ(it) }))
        track?.let { j.put("track", trackJ(it)) }
        list?.let { l -> j.put("list", JSONObject().put("pid", l.pid).put("name", l.name).put("i", l.i).put("shuffle", l.shuffle).put("radio", l.radio).put("items", JSONArray(l.items.map { songJ(it) }))) }
        write(stf, j)
    }
    fun saveLib() = synchronized(lock) {
        dis = dislikes.map { it.id }.toSet()
        val lj = { l: Like -> JSONObject().put("id", l.id).put("title", l.title).put("author", l.author).put("liked_at", l.likedAt) }
        write(libf, JSONObject().put("likes", JSONArray(likes.take(MAX_LIKES).map(lj))).put("dislikes", JSONArray(dislikes.take(1000).map(lj)))
            .put("playlists", JSONArray(playlists.take(MAX_LISTS).map { p -> JSONObject().put("id", p.id).put("name", p.name).put("created", p.created).put("songs", JSONArray(p.songs.map { songJ(it) })) })))
    }
    private fun arr(o: JSONObject, k: String): List<JSONObject> { val a = o.optJSONArray(k) ?: return emptyList(); return (0 until a.length()).mapNotNull { a.optJSONObject(it) } }

    init {
        try { val j = JSONObject(stf.readText())
            on = j.optBoolean("on", true); vibe = j.optString("vibe", vibe0).ifEmpty { vibe0 }
            arr(j, "queue").forEach { queue.add(QItem(it.optString("qid", qid()), it.optString("id"), it.optString("title"), it.optString("author"), it.optString("q"))) }
            arr(j, "history").forEach { history.add(trackOf(it)) }
            j.optJSONObject("track")?.let { track = trackOf(it) }
            j.optJSONObject("list")?.let { l -> list = LState(l.optString("pid"), l.optString("name"), CopyOnWriteArrayList(arr(l, "items").map { songOf(it) }), l.optInt("i"), l.optBoolean("shuffle"), l.optBoolean("radio")) }
        } catch (e: Exception) { }
        try { val j = JSONObject(libf.readText())
            val lk = { o: JSONObject -> Like(o.optString("id"), o.optString("title"), o.optString("author"), o.optLong("liked_at", o.optLong("at"))) }
            arr(j, "likes").forEach { likes.add(lk(it)) }; arr(j, "dislikes").forEach { dislikes.add(lk(it)) }
            arr(j, "playlists").forEach { p -> playlists.add(PList(p.optString("id"), p.optString("name"), p.optLong("created"), CopyOnWriteArrayList(arr(p, "songs").map { songOf(it) }))) }
        } catch (e: Exception) { }
        dis = dislikes.map { it.id }.toSet()
    }
    private fun qid() = java.lang.Long.toString(System.currentTimeMillis(), 36) + java.lang.Long.toString((Math.random() * 1e8).toLong(), 36)

    /* ── the audio on the tablet: liked songs are kept, the rest is the last 80 played ── */
    fun cached(id: String): File? = listOf("m4a", "webm").map { File(songsDir, "$id.$it") }.firstOrNull { it.length() > 100_000 }
    private val fetching = ConcurrentHashMap<String, Any>()
    private val meta = ConcurrentHashMap<String, Pair<Long, Yt.Audio>>()
    /* a video's audio address: good for a few hours, asked again after 2 */
    private fun audioOf(id: String): Yt.Audio { meta[id]?.let { if (System.currentTimeMillis() - it.first < 2 * 3600_000) return it.second }
        return yt.audio(id).also { meta[id] = System.currentTimeMillis() to it } }
    fun fetch(id: String): File {
        cached(id)?.let { return it }
        val l = fetching.getOrPut(id) { Any() }
        synchronized(l) {
            cached(id)?.let { return it }
            try { val a = audioOf(id)
                val f = File(songsDir, "$id.${a.ext}"); yt.download(a.url, f); trim(); return f
            } finally { fetching.remove(id) }
        }
    }
    private fun trim() {
        val keep = likes.map { it.id }.toSet() + playlists.flatMap { p -> p.songs.map { it.id } }
        val fs = (songsDir.listFiles() ?: return).filter { it.isFile && it.nameWithoutExtension !in keep }.sortedByDescending { it.lastModified() }
        fs.drop(80).forEach { it.delete() }
    }
    /* the song that will most likely come next, downloaded while this one plays: the queue's or the playlist's next one, or —
       when the DJ chooses — the one it will choose, picked now (planned), so the next song starts with no silence */
    @Volatile private var planned: Song? = null
    private fun prefetch() {
        val c = queue.firstOrNull { it.id.isNotEmpty() }?.id ?: list?.let { l -> l.items.getOrNull(l.i)?.id }
        if (c != null) { if (cached(c) == null) async { try { fetch(c) } catch (e: Exception) { } }; return }
        val t = track ?: return
        async { try {
            val r = relatedOf(t.id).filter { it.id != t.id && fresh(it) }
            for (x in r.take(3).shuffled() + r.drop(3).take(3)) { val a = audioOf(x.id); if (a.dur > MAX_S + 5 || BANNED.containsMatchIn(a.title)) continue
                if (track !== t) return@async
                fetch(x.id); if (track === t) planned = x; return@async }
        } catch (e: Exception) { } }
    }
    fun keepLikesLocal() = async { for (l in likes.toList()) { if (cached(l.id) == null) try { fetch(l.id) } catch (e: Exception) { } } }

    /* ── choosing songs ── */
    private fun recent(): Set<String> = history.takeLast(60).flatMap { listOf(it.id, norm(it.title)) }.toSet()
    private fun fresh(c: Song): Boolean { val r = recent(); val t = track
        return c.id !in dis && c.id !in r && norm(c.title) !in r && !(t != null && (t.id == c.id || norm(t.title) == norm(c.title))) }
    private val rel = ConcurrentHashMap<String, Pair<Long, List<Song>>>()
    fun relatedOf(id: String): List<Song> {
        rel[id]?.let { if (System.currentTimeMillis() - it.first < 3600_000) return it.second }
        val items = yt.related(id).filter { it.id != id && okSong(it, needDur = false) }
        rel[id] = System.currentTimeMillis() to items; if (rel.size > 200) rel.keys.firstOrNull()?.let { rel.remove(it) }
        return items
    }
    private val finds = ConcurrentHashMap<String, Pair<Long, List<Song>>>()
    private fun ytFind(q0: String): List<Song> {
        val q = q0.replace(Regex("\\s+"), " ").trim().take(120); if (q.length < 2) return emptyList()
        val k = q.lowercase(); finds[k]?.let { if (System.currentTimeMillis() - it.first < 300_000) return it.second }
        val items = yt.search(q).filter { okSong(it) }.take(20)
        finds[k] = System.currentTimeMillis() to items; if (finds.size > 120) finds.keys.firstOrNull()?.let { finds.remove(it) }
        return items
    }
    /* a song he asked for: YouTube's ranking, never a mix, ranked by how many of his words are in the title and the channel */
    private fun requested(q: String): List<Song> {
        val words = fold(q).split(Regex("\\s+")).filter { it.length > 1 }
        return yt.search(q).filter { !BANNED.containsMatchIn(it.title) && !(it.dur > 0 && (it.dur < 60 || it.dur > MAX_S)) }
            .mapIndexed { i, c -> Triple(c, words.count { w -> fold(c.title + " " + c.author).contains(w) }, i) }
            .sortedWith(compareBy({ -it.second }, { it.third })).map { it.first }
    }

    private fun played() { val t = track ?: return; if (history.lastOrNull()?.id != t.id) history.add(t) }

    /* put a song on: its audio to the tablet (a few seconds the first time), then into the player */
    private fun watch(c: Song, why: String, chosen: Boolean) {
        val f = fetch(c.id)
        val m = meta[c.id]?.second
        played()
        val t = Track(c.id, m?.title?.takeIf { it.isNotEmpty() } ?: c.title, m?.author?.takeIf { it.isNotEmpty() } ?: c.author, if (c.dur > 0) c.dur else m?.dur ?: 0, System.currentTimeMillis(), why, chosen)
        track = t; planned = null; while (history.size > 80) history.removeAt(0)
        note = ""
        val (artist, song) = split(t.title, t.author)
        out.load(f, t.id, song.ifEmpty { t.title }, artist, on)
        save(); prefetch()
    }
    /* one candidate after another until one plays (a video can refuse to give its audio: age, region, removed) */
    private fun tryEach(cands: List<Song>, why: String, chosen: Boolean, max: Int = 4): Boolean {
        var n = 0
        for (c in cands) { if (n++ >= max) break
            try { if (!chosen) { val a = audioOf(c.id); if (a.dur > MAX_S + 5 || BANNED.containsMatchIn(a.title)) continue }
                watch(c, why, chosen); return true } catch (e: Exception) { note = "No pude bajar «${c.title.take(60)}»: ${e.message?.take(80)}" } }
        return false
    }
    private fun ok() = JSONObject().put("ok", true).also { r -> track?.let { r.put("track", trackJ(it)) } }
    private fun err(m: String, bad: Boolean = false) = JSONObject().put("ok", false).put("error", m).also { if (bad) it.put("bad", true) }

    private inline fun guarded(f: () -> JSONObject): JSONObject {
        synchronized(lock) { if (busy) return err("Ya estoy cambiando de canción."); busy = true }
        try { return f() } catch (e: Exception) { return err((e.message ?: e.toString()).take(200)) } finally { busy = false }
    }

    fun next(why: String = "sigue"): JSONObject = guarded {
        while (queue.isNotEmpty()) { val q = queue.removeAt(0); save()
            if (q.id.isNotEmpty()) { if (VID.matches(q.id) && tryEach(listOf(Song(q.id, q.title, q.author, 0)), "en tu cola", true)) return@guarded ok(); continue }
            if (q.q.isNotEmpty() && tryEach(requested(q.q), "pedida: " + q.q, true, 2)) return@guarded ok() }
        var ended = false
        while (list != null) { val l = list!!
            val it = l.items.getOrNull(l.i)
            if (it == null) { list = null; ended = true; save(); break }
            l.i++; save(); radioGrow()
            if (tryEach(listOf(it), (if (l.radio) "" else "tu playlist: ") + l.name, true)) return@guarded ok() }
        val t = track
        if (!ended && t != null) { val r = try { relatedOf(t.id).filter { it.id != t.id && fresh(it) } } catch (e: Exception) { emptyList() }
            val p = planned?.takeIf { fresh(it) && cached(it.id) != null }; planned = null
            val order = listOfNotNull(p) + (r.take(3).shuffled() + r.drop(3)).filter { it.id != p?.id }
            if (order.isNotEmpty() && tryEach(order, why, false)) return@guarded ok() }
        val r = try { ytFind(vibe).filter { fresh(it) } } catch (e: Exception) { emptyList() }
        if (r.isNotEmpty() && tryEach(r.take(6).shuffled() + r.drop(6), (if (ended) "terminó tu playlist · " else "") + "el ambiente: " + vibe, false)) return@guarded ok()
        err(if (note.isNotEmpty()) note else "No encontré una canción que no sea un mix.")
    }
    fun playQuery(q: String): JSONObject = guarded {
        val r = requested(q); if (r.isEmpty()) return@guarded err("No encontré «$q» como canción (sin mixes ni recopilaciones).")
        list = null; if (tryEach(r, "pedida: $q", true, 3)) ok() else err(note)
    }
    fun playId(vid: String, title: String, why: String): JSONObject = guarded {
        list = null; if (tryEach(listOf(Song(vid, title, "", 0)), why, true)) ok() else err(note)
    }
    /* the previous song (lock screen ⏮): the last one in the history */
    fun prev(): JSONObject { val h = history.lastOrNull() ?: return err("No hay una anterior.")
        if (busy) return err("Ya estoy cambiando de canción.")
        history.remove(h); val cur = track
        val r = playId(h.id, h.title, "otra vez, la anterior")
        if (r.optBoolean("ok") && cur != null) history.remove(cur) else if (!r.optBoolean("ok")) history.add(h)
        return r }
    /* the app opens: what was playing goes on (from the start of the song), or a first song for the vibe */
    fun restore() { val t = track
        val f = t?.let { cached(it.id) }
        if (t != null && f != null) { val (a, s) = split(t.title, t.author); out.load(f, t.id, s.ifEmpty { t.title }, a, on) }
        else if (on) async { next("empieza") } }

    /* ── RADIO: the song, then YouTube's Mix of it and of five of those, at most 3 by one artist; grows by itself near its end ── */
    private fun radioTaker(l: MutableList<Song>, heard: Set<String>): (Song) -> Boolean {
        val ids = l.map { it.id }.toMutableSet(); val names = l.map { norm(it.title) }.filter { it.isNotEmpty() }.toMutableSet(); val by = HashMap<String, Int>()
        for (x in l) { val a = split(x.title, x.author).first.lowercase(); by[a] = (by[a] ?: 0) + 1 }
        return { x -> val n = norm(x.title); val a = split(x.title, x.author).first.lowercase()
            if (!VID.matches(x.id) || x.id in ids || x.id in dis || x.id in heard || !okSong(x, needDur = false) || (n.isNotEmpty() && n in names) || (a.isNotEmpty() && (by[a] ?: 0) >= 3)) false
            else { ids.add(x.id); if (n.isNotEmpty()) names.add(n); by[a] = (by[a] ?: 0) + 1; l.add(Song(x.id, x.title, x.author, x.dur)); true } }
    }
    private fun radioFrom(seeds: List<String>, l: MutableList<Song>, heard: Set<String>, cap: Int) {
        val take = radioTaker(l, heard)
        val r1 = seeds.map { s -> bg.submit<List<Song>> { try { relatedOf(s) } catch (e: Exception) { emptyList() } } }.flatMap { it.get() }
        val hop = r1.take(5).map { s -> bg.submit<List<Song>> { try { relatedOf(s.id) } catch (e: Exception) { emptyList() } } }.map { it.get() }
        val sc = LinkedHashMap<String, Pair<Song, Double>>()
        val add = { x: Song, w: Double -> val e = sc[x.id]; sc[x.id] = (e?.first ?: x) to ((e?.second ?: 0.0) + w) }
        r1.forEachIndexed { k, x -> add(x, 3 + (20 - minOf(20, k)) / 40.0) }
        hop.forEach { h -> h.forEachIndexed { k, x -> add(x, 1 + (20 - minOf(20, k)) / 60.0) } }
        for (e in sc.values.sortedByDescending { it.second }) { if (l.size >= cap) break; take(e.first) }
    }
    @Volatile private var growing = false
    private fun radioGrow() { val l0 = list ?: return; if (!l0.radio || growing || l0.items.size - l0.i > 5 || l0.items.size > 400) return
        growing = true; val heard = history.takeLast(50).map { it.id }.toSet()
        async { try { val more = l0.items.toMutableList(); radioFrom(l0.items.takeLast(3).map { it.id }, more, heard, l0.items.size + 25)
            if (list === l0) { l0.items.addAll(more.drop(l0.items.size)); save() } } finally { growing = false } } }
    fun radio(vid: String, title: String?): JSONObject {
        if (!VID.matches(vid)) return err("Ese no es un vídeo de YouTube.", true)
        if (busy) return err("Ya estoy cambiando de canción.")
        val k = known(vid); val seed = Song(vid, cleanTitle(k?.title ?: title), cleanTitle(k?.author ?: "").take(80), 0); val sp = split(seed.title, seed.author)
        val items = mutableListOf(seed)
        try { radioFrom(listOf(vid), items, history.takeLast(50).map { it.id }.filter { it != vid }.toSet(), RMAX) } catch (e: Exception) { }
        if (items.size < 5) return err("YouTube no me dio suficientes canciones parecidas a esta. Prueba con otra.")
        queue.clear(); list = LState("radio:$vid", "Radio · " + sp.second.ifEmpty { seed.title.ifEmpty { "tu canción" } }.take(60), CopyOnWriteArrayList(items), 0, false, true); save()
        val r = next("empieza la radio de " + sp.second.ifEmpty { seed.title })
        if (r.optBoolean("ok")) r.put("radio", list?.name).put("n", items.size)
        return r
    }

    /* ── his library ── */
    private class Known(val title: String, val author: String)
    private fun known(vid: String): Known? {
        track?.let { if (it.id == vid) return Known(it.title, it.author) }
        history.lastOrNull { it.id == vid }?.let { return Known(it.title, it.author) }
        likes.firstOrNull { it.id == vid }?.let { return Known(it.title, it.author) }
        playlists.flatMap { it.songs }.firstOrNull { it.id == vid }?.let { return Known(it.title, it.author) }
        return null
    }
    fun like(vid: String, on: Boolean, title: String?): JSONObject {
        if (!VID.matches(vid)) return err("Ese no es un vídeo de YouTube.", true)
        val i = likes.indexOfFirst { it.id == vid }
        if (!on) { if (i >= 0) { likes.removeAt(i); saveLib() }; return JSONObject().put("ok", true).put("liked", false).put("id", vid) }
        if (i >= 0) return JSONObject().put("ok", true).put("liked", true).put("id", vid)
        val k = known(vid); val t = cleanTitle(k?.title ?: title); if (t.isEmpty()) return err("No sé qué canción es esa.", true)
        if (likes.size >= MAX_LIKES) return err("Ya tienes $MAX_LIKES canciones: quita alguna antes.")
        likes.add(0, Like(vid, t, cleanTitle(k?.author).take(80), System.currentTimeMillis())); saveLib()
        if (cached(vid) == null) async { try { fetch(vid) } catch (e: Exception) { } }   // liked: kept on the tablet, so it plays offline too
        return JSONObject().put("ok", true).put("liked", true).put("id", vid).put("title", t)
    }
    fun dislike(vid: String, on: Boolean, title: String?): JSONObject {
        if (!VID.matches(vid)) return err("Ese no es un vídeo de YouTube.", true)
        val i = dislikes.indexOfFirst { it.id == vid }
        if (!on) { if (i >= 0) { dislikes.removeAt(i); saveLib() }; return JSONObject().put("ok", true).put("disliked", false) }
        if (i < 0) dislikes.add(0, Like(vid, cleanTitle(known(vid)?.title ?: title), "", System.currentTimeMillis()))
        likes.removeAll { it.id == vid }; queue.removeAll { it.id == vid }; save(); saveLib(); feed = null
        if (track?.id == vid) { val r = next("no te gustó la anterior"); return JSONObject().put("ok", true).put("disliked", true).put("skipped", true).put("track", r.opt("track")) }
        return JSONObject().put("ok", true).put("disliked", true)
    }
    private fun findList(k0: String?): PList? { val k = (k0 ?: "").trim(); val n = cleanName(k).lowercase()
        return playlists.firstOrNull { it.id == k } ?: playlists.firstOrNull { it.name.lowercase() == n } }
    private fun plJ(p: PList) = JSONObject().put("id", p.id).put("name", p.name).put("created", p.created).put("songs", JSONArray(p.songs.map { songJ(it) }))
    fun playlist(op: String, b: JSONObject): JSONObject {
        val name = cleanName(b.optString("name")); val p = if (b.has("pid")) findList(b.optString("pid")) else null
        val taken = { n: String, not: PList? -> playlists.any { it !== not && it.name.lowercase() == n.lowercase() } }
        if (op == "create") { if (name.isEmpty()) return err("Ponle un nombre (hasta 40 letras).", true)
            if (taken(name, null)) return err("Ya tienes una playlist «$name».", true)
            if (playlists.size >= MAX_LISTS) return err("Ya tienes $MAX_LISTS playlists: borra alguna antes.")
            val np = PList("p" + qid(), name, System.currentTimeMillis(), CopyOnWriteArrayList()); playlists.add(np); saveLib(); return JSONObject().put("ok", true).put("playlist", plJ(np)) }
        if (p == null) return err("Esa playlist no existe.", true)
        if (op == "rename") { if (name.isEmpty()) return err("Ponle un nombre (hasta 40 letras).", true); if (taken(name, p)) return err("Ya tienes una playlist «$name».", true)
            p.name = name; saveLib(); return JSONObject().put("ok", true).put("playlist", plJ(p)) }
        if (op == "delete") { playlists.remove(p); if (list?.pid == p.id) { list = null; save() }; saveLib(); return JSONObject().put("ok", true) }
        val vid = b.optString("id"); if (!VID.matches(vid)) return err("Ese no es un vídeo de YouTube.", true)
        if (op == "add") { if (p.songs.any { it.id == vid }) return JSONObject().put("ok", true).put("playlist", plJ(p)).put("already", true)
            if (p.songs.size >= MAX_IN_LIST) return err("«${p.name}» ya tiene $MAX_IN_LIST canciones.")
            val l = like(vid, true, b.optString("title")); if (!l.optBoolean("ok")) return l
            val k = likes.first { it.id == vid }; p.songs.add(Song(vid, k.title, k.author, 0)); saveLib(); return JSONObject().put("ok", true).put("playlist", plJ(p)) }
        if (op == "remove") { p.songs.removeAll { it.id == vid }; saveLib(); return JSONObject().put("ok", true).put("playlist", plJ(p)) }
        return err("op: create · rename · delete · add · remove", true)
    }
    fun playList(src: String, shuffle: Boolean, from: String): JSONObject {
        val p = if (src == "mine") PList("mine", "Mis canciones", 0, likes.map { Song(it.id, it.title, it.author, 0) }.toMutableList()) else findList(src)
        if (p == null) return err("Esa playlist no existe.", true)
        var items = p.songs.filter { VID.matches(it.id) }.map { Song(it.id, it.title, it.author, 0) }.toMutableList()
        if (items.isEmpty()) return err("«${p.name}» no tiene canciones todavía.")
        if (busy) return err("Ya estoy cambiando de canción.")
        if (shuffle) items.shuffle()
        val at = if (from.isNotEmpty()) items.indexOfFirst { it.id == from } else -1
        if (at > 0 && shuffle) items = (listOf(items[at]) + items.take(at) + items.drop(at + 1)).toMutableList()
        list = LState(p.id, p.name, CopyOnWriteArrayList(items.take(MAX_LIKES)), if (at > 0 && !shuffle) at else 0, shuffle, false); save()
        return next("empieza tu playlist")
    }
    private fun itemOf(id: String, title: String, author: String, liked: Set<String>, at: Long = 0, likedAt: Long = 0): JSONObject {
        val (a, s) = split(title, author)
        return JSONObject().put("id", id).put("title", title).put("artist", a).put("song", s).put("cover", cover(id)).put("liked", id in liked)
            .also { if (at > 0) it.put("at", at); if (likedAt > 0) it.put("liked_at", likedAt) }
    }
    private fun likedSet() = likes.map { it.id }.toSet()
    fun library(): JSONObject = synchronized(lock) {
        val lk = likedSet(); val hist = JSONArray(); var last = ""
        for (h in history.reversed()) { if (!VID.matches(h.id) || h.id == last) continue; last = h.id; if (hist.length() < 60) hist.put(itemOf(h.id, h.title, h.author, lk, h.at)) }
        val j = JSONObject().put("now", summary()).put("history", hist)
            .put("likes", JSONArray(likes.map { itemOf(it.id, it.title, it.author, lk, likedAt = it.likedAt) }))
            .put("playlists", JSONArray(playlists.map { p -> JSONObject().put("id", p.id).put("name", p.name).put("created", p.created).put("n", p.songs.size)
                .put("songs", JSONArray(p.songs.map { itemOf(it.id, it.title, it.author, lk) })) }))
            .put("dislikes", JSONArray(dislikes.take(60).map { itemOf(it.id, it.title, it.author, lk) }))
        val l = list
        j.put("queue", JSONArray(queue.map { q -> if (q.id.isNotEmpty()) itemOf(q.id, q.title, q.author, lk).put("qid", q.qid)
            else JSONObject().put("qid", q.qid).put("id", "").put("title", q.q).put("song", q.q).put("artist", "La busca al llegar su turno").put("search", true) }))
        j.put("list", JSONArray(if (l == null) emptyList() else l.items.drop(l.i).take(40).mapIndexed { k, x -> itemOf(x.id, x.title, x.author, lk).put("li", l.i + k) }))
        j.put("list_name", l?.name ?: "").put("list_left", if (l == null) 0 else maxOf(0, l.items.size - l.i))
        j.put("after", if (l != null && l.radio) "La radio sigue sola: al acercarse al final suma canciones parecidas a las últimas" else if (l != null) "Al acabar «${l.name}», vuelve a tu ambiente: $vibe" else "Después, canciones parecidas a la que suena, en tu ambiente: $vibe")
        j.put("vibe", vibe)
    }
    fun editQueue(op: String, b: JSONObject): JSONObject {
        val i = queue.indexOfFirst { it.qid == b.optString("qid") }
        if (op in listOf("remove", "move", "top", "play") && i < 0) return err("Esa canción ya no está en la cola.")
        when (op) {
            "remove" -> { queue.removeAt(i); save(); return JSONObject().put("ok", true) }
            "move", "top" -> { val x = queue.removeAt(i); val to = if (op == "top") 0 else b.optInt("to").coerceIn(0, queue.size); queue.add(to, x); save(); return JSONObject().put("ok", true) }
            "play" -> { val x = queue.removeAt(i); queue.add(0, x); save(); return next("la elegiste de tu cola") }
            "clear" -> { queue.clear(); save(); return JSONObject().put("ok", true) }
            "list_skip", "list_play" -> { val l = list; val li = b.optInt("li", -1)
                if (l == null || li < l.i || li >= l.items.size) return err("Esa canción ya no está en la playlist que suena.")
                if (op == "list_skip") { l.items.removeAt(li); save(); return JSONObject().put("ok", true) }
                l.i = li; save(); return next("tu playlist: " + l.name) }
            "list_stop" -> { list = null; save(); return JSONObject().put("ok", true) }
        }
        return err("op: remove · move · top · play · clear · list_skip · list_play · list_stop", true)
    }
    fun enqueue(b: JSONObject): JSONObject {
        val vid = b.optString("id"); if (!VID.matches(vid)) return err("Ese no es un vídeo de YouTube.", true)
        if (queue.size >= 30) return err("La cola ya tiene 30 canciones.")
        queue.add(QItem(qid(), vid, cleanTitle(known(vid)?.title ?: b.optString("title")), cleanTitle(b.optString("author")).take(80), "")); save(); prefetch()
        return JSONObject().put("ok", true).put("n", queue.size)
    }
    fun find(q0: String?): JSONObject {
        val q = (q0 ?: "").replace(Regex("\\s+"), " ").trim().take(160); if (q.length < 2) return err("Escribe una canción o un artista.", true)
        val lk = likedSet()
        return try { JSONObject().put("ok", true).put("q", q).put("items", JSONArray(ytFind(q).map { itemOf(it.id, it.title, it.author, lk).put("dur", it.dur) })) }
        catch (e: Exception) { err((e.message ?: "YouTube no contestó.").take(160)) }
    }

    /* ── «Para ti»: songs like what plays, what he heard and what he likes, page by page, never ending ── */
    private class Seed(val id: String, val title: String, val author: String, val why: String)
    private class Feed(val at: Long, val seeds: MutableList<Seed>, var si: Int, val items: MutableList<JSONObject>, val seen: MutableSet<String>, val have: MutableSet<String>, var dry: Int)
    @Volatile private var feed: Feed? = null
    private fun feedNew(): Feed {
        val seeds = mutableListOf<Seed>(); val have = mutableSetOf<String>()
        val add = { id: String, t: String, a: String, why: String -> if (VID.matches(id) && id !in have && id !in dis) { have.add(id); seeds.add(Seed(id, t, a, why)) } }
        track?.let { add(it.id, it.title, it.author, "Porque suena") }
        history.reversed().take(25).forEach { add(it.id, it.title, it.author, "Porque escuchaste") }
        likes.shuffled().forEach { add(it.id, it.title, it.author, "Porque te gusta") }
        return Feed(System.currentTimeMillis(), seeds, 0, mutableListOf(), (history.takeLast(50).map { it.id } + listOfNotNull(track?.id)).toMutableSet(), have, 0)
    }
    fun feedPage(page: Int, freshF: Boolean): JSONObject {
        val f0 = feed
        val F = if (freshF || f0 == null || System.currentTimeMillis() - f0.at > 3600_000) feedNew().also { feed = it } else f0
        synchronized(F) {
            val want = (page + 1) * 20; val lk = likedSet()
            while (F.items.size < want && F.dry < 3) {
                val batch = F.seeds.subList(F.si, minOf(F.seeds.size, F.si + 4)).toList(); F.si += batch.size
                if (batch.isEmpty()) break
                val lists = batch.map { sd -> bg.submit<List<Song>> { try { relatedOf(sd.id) } catch (e: Exception) { emptyList() } } }.map { it.get() }
                var got = 0
                for (k in 0 until 5) batch.forEachIndexed { j, sd -> val x = lists[j].firstOrNull { it.id !in dis && it.id !in F.seen } ?: return@forEachIndexed
                    F.seen.add(x.id); got++
                    val sp = split(sd.title, sd.author)
                    F.items.add(itemOf(x.id, x.title, x.author, lk).put("dur", x.dur).put("why", sd.why + " " + sp.second.ifEmpty { sd.title }))
                    if (x.id !in F.have && F.seeds.size < 400) { F.have.add(x.id); F.seeds.add(Seed(x.id, x.title, x.author, "Parecida a")) } }
                F.dry = if (got > 0) 0 else F.dry + 1
            }
            val items = F.items.drop(page * 20).take(20).filter { it.optString("id") !in dis }
            return JSONObject().put("ok", true).put("at", F.at).put("page", page).put("items", JSONArray(items)).put("more", F.items.size > want || F.si < F.seeds.size)
        }
    }

    /* ── what plays (GET /api/dj) ── */
    fun summary(): JSONObject {
        val t = track; val (artist, song) = if (t != null) split(t.title, t.author) else "" to ""
        val l = list
        return JSONObject().put("on", on).put("audio", true).put("ads_seen", 0).put("shields", JSONObject().put("on", false))
            .put("playing", t != null && on && out.isPlaying).put("title", t?.title ?: "").put("author", t?.author ?: "").put("id", t?.id ?: "")
            .put("at", t?.at ?: 0).put("dur", if ((t?.dur ?: 0) > 0) t!!.dur else out.posD.toInt()).put("why", t?.why ?: "").put("vibe", vibe)
            .put("queue", JSONArray(queue.take(10).map { it.title.ifEmpty { it.q.ifEmpty { it.id } } }))
            .put("history", JSONArray(history.takeLast(12).reversed().map { JSONObject().put("id", it.id).put("title", it.title).put("author", it.author).put("at", it.at) }))
            .put("note", note).put("artist", artist).put("song", song)
            .put("liked", t != null && likes.any { it.id == t.id }).put("disliked", t != null && t.id in dis).put("dislikes", dislikes.size)
            .put("pos", JSONObject().put("t", out.posT).put("d", out.posD).put("at", System.currentTimeMillis()))
            .put("list", if (l == null) JSONObject.NULL else JSONObject().put("pid", l.pid).put("name", l.name).put("i", l.i).put("n", l.items.size).put("shuffle", l.shuffle).put("radio", l.radio))
    }

    /* the player's bar, dragged: that moment of the song */
    fun seek(t: Double): JSONObject {
        if (t.isNaN() || t < 0) return err("Ese momento no existe.", true)
        if (track == null || out.posD <= 0) return err("No está sonando nada.")
        out.seek(minOf(t, out.posD - 1)); return JSONObject().put("ok", true).put("t", t)
    }
    fun turn(v: Boolean) { if (on == v) return; on = v; save() }
    /* the page's order: next · play <q> · replay · queue <q> · vibe <q> · stop · start */
    fun command(cmd: String, q0: String?): JSONObject {
        val q = (q0 ?: "").trim().take(160)
        return when {
            cmd == "next" -> next("la pediste cambiar")
            cmd == "play" && q.isNotEmpty() -> playQuery(q)
            cmd == "replay" && q.isNotEmpty() -> { val h = history.lastOrNull { it.id == q } ?: return err("Esa ya no está en su historial."); playId(h.id, h.title, "otra vez, desde el historial") }
            cmd == "queue" && q.isNotEmpty() -> { queue.add(QItem(qid(), "", "", "", q)); save(); ok() }
            cmd == "vibe" && q.isNotEmpty() -> { vibe = q; queue.clear(); list = null; save(); next("cambió el ambiente a $q") }
            cmd == "audio" -> JSONObject().put("ok", true).put("audio", true)
            cmd == "stop" -> { turn(false); out.pause(); ok() }
            cmd == "start" -> { turn(true); if (track != null && out.posD > 0) { out.play(); ok() } else next("empieza") }
            else -> err("cmd: next · play <q> · queue <q> · vibe <q> · stop · start", true)
        }
    }
}
