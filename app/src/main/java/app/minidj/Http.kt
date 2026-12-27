package app.minidj

/* The player page's server, on the device itself: Mini DJ's own page (dj/page, unchanged) and the brain's /api/dj/….
   127.0.0.1 only, and only to Host 127.0.0.1:<port> (no other app or site on the network can reach it, no DNS rebinding);
   every POST needs X-DJ: 1, as on the desktop. */

import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream

class Http(private val asset: (String) -> ByteArray?, private val dj: Brain, port: Int) : NanoHTTPD("127.0.0.1", port) {
    private val types = mapOf("html" to "text/html; charset=utf-8", "js" to "text/javascript; charset=utf-8", "css" to "text/css; charset=utf-8",
        "svg" to "image/svg+xml", "png" to "image/png", "json" to "application/json", "woff2" to "font/woff2", "txt" to "text/plain; charset=utf-8")

    companion object {
        private const val MOST = 100_000   // a body: what a page of ours asks is far smaller
        /* 48480, so the page's saved volume (its origin) stays the same; if it is taken, any free port */
        fun open(asset: (String) -> ByteArray?, dj: Brain, port: Int = 48480): Http = try { Http(asset, dj, port).apply { start(SOCKET_READ_TIMEOUT, true) } }
            catch (e: java.io.IOException) { Http(asset, dj, 0).apply { start(SOCKET_READ_TIMEOUT, true) } }
    }

    private fun send(code: Response.IStatus, type: String, bytes: ByteArray, cache: String = "no-store"): Response =
        newFixedLengthResponse(code, type, ByteArrayInputStream(bytes), bytes.size.toLong()).apply { addHeader("Cache-Control", cache); addHeader("X-Content-Type-Options", "nosniff") }
    private fun json(code: Response.IStatus, text: String) = send(code, "application/json; charset=utf-8", text.toByteArray())
    private fun plain(code: Response.IStatus, text: String = "") = send(code, "text/plain; charset=utf-8", text.toByteArray())

    /* read here, as UTF-8: NanoHTTPD takes a JSON body for ASCII and loses every accent */
    private fun body(s: IHTTPSession): String? {
        val n = s.headers["content-length"]?.toIntOrNull() ?: 0; if (n < 0 || n > MOST) return null
        val b = ByteArray(n); var at = 0; while (at < n) { val r = s.inputStream.read(b, at, n - at); if (r < 0) break; at += r }
        return String(b, 0, at, Charsets.UTF_8)
    }

    override fun serve(s: IHTTPSession): Response {
        val host = s.headers["host"] ?: ""
        if (host != "127.0.0.1:$listeningPort" && host != "localhost:$listeningPort") return plain(Response.Status.FORBIDDEN)
        val path = s.uri; val get = s.method == Method.GET || s.method == Method.HEAD
        try {
            if (path == "/api/dj" || path.startsWith("/api/dj/")) return api(s, path, get)
            if (!get) return plain(Response.Status.METHOD_NOT_ALLOWED)
            val rel = if (path == "/") "index.html" else path.trimStart('/')
            if (rel.contains("..")) return plain(Response.Status.FORBIDDEN)
            val bytes = asset(rel) ?: return plain(Response.Status.NOT_FOUND, "Not found.")
            return send(Response.Status.OK, types[rel.substringAfterLast('.').lowercase()] ?: "application/octet-stream", bytes, "no-cache")
        } catch (e: Exception) { return json(Response.Status.INTERNAL_ERROR, """{"ok":false}""") }
    }

    private fun api(s: IHTTPSession, path: String, get: Boolean): Response {
        if (path == "/api/dj/frame") return plain(Response.Status.NO_CONTENT)                                  // there is no video here
        if (path == "/api/dj/bye") return json(Response.Status.OK, """{"ok":true}""")                          // the page closing never stops the music here
        if (!get && (s.method != Method.POST || s.headers["x-dj"] != "1")) return json(Response.Status.FORBIDDEN, """{"ok":false}""")
        val body = if (get) "{}" else body(s) ?: return json(Response.Status.BAD_REQUEST, """{"ok":false}""")
        if (path == "/api/dj/mode") return json(Response.Status.OK, """{"ok":true,"audio":true}""")
        val r = dj.api(if (get) "GET" else "POST", path, s.parameters.mapValues { it.value.firstOrNull() ?: "" }, body)
        return json(Response.Status.lookup(r.code) ?: Response.Status.INTERNAL_ERROR, r.json)
    }
}
