package app.minidj

/* A SONG'S SOUND, without a browser and without ads: NewPipe Extractor reads the audio streams of a video, and the audio is downloaded straight
   from YouTube's servers in 4 MB pieces, to a file. No ad is ever requested: ads live in YouTube's web player, which this app never loads.
   Which song, and every list and search, is the brain's (it reads YouTube by itself, through Hands.http). When YouTube changes and the songs
   stop coming, the fix is a newer NewPipe Extractor (app/build.gradle.kts). */

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

class Yt(hl: String, gl: String) {
    companion object { const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0" }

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
    init { NewPipe.init(Dl(), Localization(hl, gl), ContentCountry(gl)) }

    /** The song into `dir`: its file. Null when it cannot be played here (another country, adults only, taken down); an IOException when
     *  YouTube did not answer — also when it asks this device to prove it is no robot, since that is not the song's fault. */
    fun fetch(id: String, dir: File): File? {
        val (url, ext) = try { audio(id) } catch (e: Exception) {
            if (e is IOException) throw e
            if (e is ReCaptchaException || Regex("not a bot|captcha", RegexOption.IGNORE_CASE).containsMatchIn(e.message ?: "")) throw IOException("YouTube asks for a captcha", e)
            System.err.println("[mini-dj] $id: $e"); return null
        }
        return File(dir, "$id.$ext").also { download(url, it) }
    }

    data class Audio(val url: String, val ext: String)
    /* the best plain audio file of a video: AAC in .m4a (every Android plays it) first, Opus in .webm if there is none */
    fun audio(id: String): Audio {
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$id")
        val plain = info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotEmpty() }
        val all = plain.filter { it.audioTrackType == null || it.audioTrackType?.name == "ORIGINAL" }.ifEmpty { plain }
        val pick = all.filter { it.format == MediaFormat.M4A }.maxByOrNull { it.averageBitrate }
            ?: all.filter { it.format == MediaFormat.WEBMA || it.format == MediaFormat.WEBMA_OPUS }.maxByOrNull { it.averageBitrate }
            ?: all.maxByOrNull { it.averageBitrate } ?: throw IllegalStateException("no audio to download")
        return Audio(pick.content, if (pick.format == MediaFormat.M4A) "m4a" else "webm")
    }

    /* the audio to a file, in 4 MB ranges (YouTube slows down one long request) */
    fun download(url: String, out: File) {
        val tmp = File(out.path + ".part"); tmp.delete()
        val chunk = 4L * 1024 * 1024
        var pos = 0L; var total = -1L
        try {
            FileOutputStream(tmp).use { os ->
                while (total < 0 || pos < total) {
                    val req = okhttp3.Request.Builder().url(url).header("User-Agent", UA).header("Range", "bytes=$pos-${pos + chunk - 1}").build()
                    http.newCall(req).execute().use { r ->
                        if (r.code == 416) { total = pos; return@use }
                        if (!r.isSuccessful) throw IOException("YouTube answered ${r.code} to the audio")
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
            if (tmp.length() < Songs.SMALLEST) throw IOException("the audio came empty")
            out.delete(); if (!tmp.renameTo(out)) throw IOException("the audio could not be kept")
        } finally { tmp.delete() }
    }
}
