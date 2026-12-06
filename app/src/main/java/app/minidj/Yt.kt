package app.minidj

/* YouTube, without a browser and without ads: NewPipe Extractor reads YouTube's own data (search, a song's «Mix», the audio
   streams of a video) and the audio is downloaded straight from YouTube's servers in 4 MB pieces, to a file on the tablet.
   No ad is ever requested: ads live in YouTube's web player, which this app never loads. */

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class Song(val id: String, val title: String, val author: String, val dur: Int)

class Yt(hl: String, gl: String) {
    companion object {
        const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
        private val ID_RE = Regex("""(?:v=|youtu\.be/|/shorts/|/embed/)([A-Za-z0-9_-]{11})""")
        fun idOf(url: String?): String = ID_RE.find(url ?: "")?.groupValues?.get(1) ?: ""
    }

    val http: OkHttpClient = OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).connectTimeout(15, TimeUnit.SECONDS).build()

    private inner class Dl : Downloader() {
        override fun execute(request: Request): Response {
            val body = request.dataToSend()
            val b = okhttp3.Request.Builder().url(request.url()).header("User-Agent", UA)
            b.method(request.httpMethod(), when {
                body != null -> body.toRequestBody()
                request.httpMethod() == "POST" -> ByteArray(0).toRequestBody()
                else -> null
            })
            for ((k, vs) in request.headers()) { b.removeHeader(k); for (v in vs) b.addHeader(k, v) }
            http.newCall(b.build()).execute().use { r ->
                if (r.code == 429) throw ReCaptchaException("reCaptcha Challenge requested", request.url())
                return Response(r.code, r.message, r.headers.toMultimap(), r.body?.string(), r.request.url.toString())
            }
        }
    }

    private val yt = ServiceList.YouTube

    init { NewPipe.init(Dl(), Localization(hl, gl), ContentCountry(gl)) }

    private fun item(x: Any?): Song? {
        if (x !is StreamInfoItem) return null
        val id = idOf(x.url); if (id.isEmpty()) return null
        return Song(id, x.name ?: "", x.uploaderName ?: "", if (x.duration > 0) x.duration.toInt() else 0)
    }

    /* a search, videos only, as YouTube ranks them */
    fun search(q: String): List<Song> {
        val qh = yt.searchQHFactory.fromQuery(q, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), "")
        return SearchInfo.getInfo(yt, qh).relatedItems.mapNotNull { item(it) }
    }

    /* SONGS LIKE THIS ONE: YouTube's own «Mix» of the song (watch?v=ID&list=RDID) — as on the desktop, it is read first because the
       «related» list a visitor gets is mostly hour-long mixes. Its related list is the fallback. */
    fun related(id: String): List<Song> {
        try {
            val p = PlaylistInfo.getInfo(yt, "https://www.youtube.com/watch?v=$id&list=RD$id")
            val r = p.relatedItems.mapNotNull { item(it) }.filter { it.id != id }
            if (r.size >= 3) return r
        } catch (e: Exception) { }
        return StreamInfo.getInfo(yt, "https://www.youtube.com/watch?v=$id").relatedItems.mapNotNull { item(it) }.filter { it.id != id }
    }

    data class Audio(val url: String, val ext: String, val title: String, val author: String, val dur: Int)

    /* the best plain audio file of a video: AAC in .m4a (every Android plays it) first, Opus in .webm if there is none */
    fun audio(id: String): Audio {
        val info = StreamInfo.getInfo(yt, "https://www.youtube.com/watch?v=$id")
        val all = info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotEmpty() }
            .filter { it.audioTrackType == null || it.audioTrackType?.name == "ORIGINAL" }.ifEmpty {
                info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotEmpty() } }
        val pick = all.filter { it.format == MediaFormat.M4A }.maxByOrNull { it.averageBitrate }
            ?: all.filter { it.format == MediaFormat.WEBMA || it.format == MediaFormat.WEBMA_OPUS }.maxByOrNull { it.averageBitrate }
            ?: all.maxByOrNull { it.averageBitrate } ?: throw IllegalStateException("Ese vídeo no tiene audio que se pueda bajar.")
        val ext = if (pick.format == MediaFormat.M4A) "m4a" else "webm"
        return Audio(pick.content, ext, info.name ?: "", info.uploaderName ?: "", if (info.duration > 0) info.duration.toInt() else 0)
    }

    /* the audio to a file, in 4 MB ranges (YouTube slows down one long request) */
    fun download(url: String, out: File) {
        val tmp = File(out.path + ".part"); tmp.delete()
        val chunk = 4L * 1024 * 1024
        var pos = 0L; var total = -1L
        FileOutputStream(tmp).use { os ->
            while (total < 0 || pos < total) {
                val req = okhttp3.Request.Builder().url(url).header("User-Agent", UA).header("Range", "bytes=$pos-${pos + chunk - 1}").build()
                http.newCall(req).execute().use { r ->
                    if (r.code == 416) { total = pos; return@use }
                    if (!r.isSuccessful) throw IllegalStateException("YouTube contestó ${r.code} al bajar el audio.")
                    val bytes = r.body?.bytes() ?: ByteArray(0)
                    os.write(bytes); pos += bytes.size
                    val cr = r.header("Content-Range")
                    total = when {
                        r.code == 200 -> pos                                            // the whole file at once
                        cr != null && cr.substringAfter('/').toLongOrNull() != null -> cr.substringAfter('/').toLong()
                        bytes.size < chunk -> pos
                        else -> -1L
                    }
                    if (bytes.isEmpty() && total < 0) total = pos
                }
            }
        }
        if (tmp.length() < 100_000) { tmp.delete(); throw IllegalStateException("El audio llegó vacío.") }
        if (!tmp.renameTo(out)) { tmp.delete(); throw IllegalStateException("No pude guardar el audio.") }
    }
}
