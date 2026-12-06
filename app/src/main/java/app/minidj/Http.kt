package app.minidj

/* The player page's server, on the tablet itself: assets/public (Mini DJ's own page, unchanged) and the engine's /api/dj/….
   127.0.0.1 only, and only to Host 127.0.0.1:<port> (no other app or site on the network can reach it, no DNS rebinding);
   every POST needs X-DJ: 1, as on the desktop. */

import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.io.ByteArrayInputStream

class Http(private val asset: (String) -> ByteArray?, private val dj: Engine, port: Int) : NanoHTTPD("127.0.0.1", port) {
    private val types = mapOf("html" to "text/html; charset=utf-8", "js" to "text/javascript; charset=utf-8", "css" to "text/css; charset=utf-8",
        "svg" to "image/svg+xml", "png" to "image/png", "json" to "application/json", "woff2" to "font/woff2", "txt" to "text/plain; charset=utf-8")

    companion object {
        /* 48480, so the page's saved volume (its origin) stays the same; if it is taken, any free port */
        fun open(asset: (String) -> ByteArray?, dj: Engine, port: Int = 48480): Http = try { Http(asset, dj, port).apply { start(SOCKET_READ_TIMEOUT, true) } }
            catch (e: java.io.IOException) { Http(asset, dj, 0).apply { start(SOCKET_READ_TIMEOUT, true) } }
    }

    private fun json(code: Response.Status, j: JSONObject): Response =
        newFixedLengthResponse(code, "application/json", j.toString()).apply { addHeader("Cache-Control", "no-store") }

    override fun serve(s: IHTTPSession): Response {
        val host = s.headers["host"] ?: ""
        if (host != "127.0.0.1:$listeningPort" && host != "localhost:$listeningPort") return newFixedLengthResponse(Response.Status.lookup(421) ?: Response.Status.FORBIDDEN, "text/plain", "")
        val path = s.uri
        try {
            if (path.startsWith("/api/dj")) return api(s, path)
            if (s.method != Method.GET && s.method != Method.HEAD) return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, "text/plain", "")
            val rel = if (path == "/") "index.html" else path.trimStart('/')
            if (rel.contains("..")) return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "")
            val bytes = asset(rel) ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not found.")
            return newFixedLengthResponse(Response.Status.OK, types[rel.substringAfterLast('.').lowercase()] ?: "application/octet-stream", ByteArrayInputStream(bytes), bytes.size.toLong())
                .apply { addHeader("Cache-Control", "no-cache"); addHeader("X-Content-Type-Options", "nosniff") }
        } catch (e: Exception) {
            return json(Response.Status.INTERNAL_ERROR, JSONObject().put("ok", false).put("error", (e.message ?: "error").take(160)))
        }
    }

    private fun api(s: IHTTPSession, path: String): Response {
        val get = s.method == Method.GET
        if (path == "/api/dj" && get) return json(Response.Status.OK, dj.summary())
        if (path == "/api/dj/library" && get) return json(Response.Status.OK, dj.library())
        if (path == "/api/dj/feed" && get) {
            val page = (s.parameters["page"]?.firstOrNull()?.toIntOrNull() ?: 0).coerceIn(0, 200)
            return json(Response.Status.OK, try { dj.feedPage(page, s.parameters["fresh"]?.firstOrNull() == "1") }
                catch (e: Exception) { JSONObject().put("ok", false).put("error", "YouTube no contestó.").put("items", org.json.JSONArray()) })
        }
        if (path == "/api/dj/frame") return newFixedLengthResponse(Response.Status.NO_CONTENT, "image/jpeg", "")   // audio only on the tablet
        if (path == "/api/dj/bye") return json(Response.Status.OK, JSONObject().put("ok", true))                // the page closing never stops the music here
        if (s.method != Method.POST || s.headers["x-dj"] != "1") return json(Response.Status.FORBIDDEN, JSONObject().put("ok", false))
        val files = HashMap<String, String>(); s.parseBody(files)
        val b = try { JSONObject(files["postData"] ?: "{}") } catch (e: Exception) { JSONObject() }
        val on = b.opt("on") != false
        val r: JSONObject = when (path) {
            "/api/dj/listen" -> { var v = b.optDouble("vol", 70.0).coerceIn(0.0, 100.0); if (b.opt("visible") == false) v = -1.0
                if (v >= 0) dj.out.volume((v / 100).toFloat()); JSONObject().put("ok", true) }
            "/api/dj/mode" -> JSONObject().put("ok", true).put("audio", true)
            "/api/dj/seek" -> dj.seek(b.optDouble("t", Double.NaN))
            "/api/dj/like" -> dj.like(b.optString("id"), on, b.optString("title"))
            "/api/dj/dislike" -> dj.dislike(b.optString("id"), on, b.optString("title"))
            "/api/dj/radio" -> dj.radio(b.optString("id"), b.optString("title"))
            "/api/dj/playlist" -> dj.playlist(b.optString("op"), b)
            "/api/dj/find" -> dj.find(b.optString("q"))
            "/api/dj/queue" -> dj.enqueue(b)
            "/api/dj/queue/edit" -> dj.editQueue(b.optString("op"), b)
            "/api/dj/play" -> when {
                b.has("id") && !b.has("pid") && !b.optBoolean("mine") -> { val vid = b.optString("id")
                    if (!Engine.VID.matches(vid)) JSONObject().put("ok", false).put("bad", true).put("error", "Ese no es un vídeo de YouTube.")
                    else dj.playId(vid, Engine.cleanTitle(b.optString("title")), "la elegiste tú") }
                b.optBoolean("mine") || b.has("pid") -> dj.playList(if (b.optBoolean("mine")) "mine" else b.optString("pid"), b.optBoolean("shuffle"),
                    b.optString("from").takeIf { Engine.VID.matches(it) } ?: "")
                else -> JSONObject().put("ok", false).put("bad", true).put("error", "play: { id } · { pid, shuffle, from } · { mine: true }")
            }
            "/api/dj" -> dj.command(b.optString("cmd"), b.optString("q"))
            else -> return json(Response.Status.NOT_FOUND, JSONObject().put("ok", false).put("error", "No existe."))
        }
        return json(if (r.optBoolean("bad")) Response.Status.BAD_REQUEST else Response.Status.OK, r)
    }
}
