package com.cxm16.lumi

import android.net.Uri
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

private object Http : Downloader() {
    override fun execute(request: Request): Response {
        val c = URL(request.url()).openConnection() as HttpURLConnection
        c.requestMethod = request.httpMethod()
        c.connectTimeout = 15_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", USER_AGENT)
        request.headers().forEach { (name, values) ->
            c.setRequestProperty(name, null)
            values.forEach { c.addRequestProperty(name, it) }
        }
        request.dataToSend()?.let { body ->
            c.doOutput = true
            c.outputStream.use { it.write(body) }
        }
        val code = c.responseCode
        if (code == 429) throw IOException("YouTube is limiting requests. Try again later.")
        val stream = if (code >= 400) c.errorStream else c.inputStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        val headers = c.headerFields.filterKeys { it != null }
        return Response(code, c.responseMessage ?: "", headers, text, c.url.toString())
    }
}

object Online {
    private val streams = ConcurrentHashMap<String, Pair<Long, Uri>>()

    init { NewPipe.init(Http) }

    /** YouTube Music song search. Blocking. */
    fun search(query: String): List<Song> {
        val extractor = ServiceList.YouTube.getSearchExtractor(query, listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS), "")
        extractor.fetchPage()
        return extractor.initialPage.items.filterIsInstance<StreamInfoItem>().map {
            Song(
                uri = Uri.parse(it.url),
                title = it.name,
                artist = it.uploaderName?.removeSuffix(" - Topic") ?: "Unknown artist",
                artUrl = it.thumbnails.maxByOrNull { image -> image.height }?.url,
            )
        }
    }

    /** Turns a watch link into a playable audio link. Blocking. */
    fun resolve(page: Uri): Uri {
        val key = page.toString()
        // Audio links expire, so only reuse recent ones.
        streams[key]?.let { (at, uri) -> if (System.currentTimeMillis() - at < 3_600_000) return uri }
        val info = try {
            StreamInfo.getInfo(ServiceList.YouTube, key)
        } catch (e: Exception) {
            throw IOException(e.message ?: "Could not load this song", e)
        }
        val best = info.audioStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl }
            .maxByOrNull { it.averageBitrate }
            ?: throw IOException("No audio stream found")
        val uri = Uri.parse(best.content)
        streams[key] = System.currentTimeMillis() to uri
        return uri
    }
}
