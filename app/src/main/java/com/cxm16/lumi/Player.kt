package com.cxm16.lumi

import android.content.ContentUris
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.media3.common.MediaMetadata
import android.provider.MediaStore
import android.util.Size
import java.net.URL
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.ExoPlayer

data class Song(val uri: Uri, val title: String, val artist: String, val artUrl: String? = null)
data class Art(val image: ImageBitmap?, val color: Color)

fun loadSongs(context: Context): List<Song> {
    val out = mutableListOf<Song>()
    val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST)
    context.contentResolver.query(base, columns, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, "title COLLATE NOCASE")?.use {
        while (it.moveToNext()) {
            val artist = it.getString(2)?.takeIf { a -> a != MediaStore.UNKNOWN_STRING } ?: "Unknown artist"
            out.add(Song(ContentUris.withAppendedId(base, it.getLong(0)), it.getString(1) ?: "Untitled", artist))
        }
    }
    return out
}

private val artCache = LruCache<Uri, Art>(60)

fun cachedArt(context: Context, song: Song): Art = artCache.get(song.uri) ?: loadArt(context, song).also {
    // A failed download is not cached, so it is retried next time.
    if (it.image != null) artCache.put(song.uri, it)
}

/** Liked songs, saved on the phone. */
class Likes(context: Context) {
    private val store = context.getSharedPreferences("likes", Context.MODE_PRIVATE)
    val songs = mutableStateListOf<Song>().apply {
        runCatching {
            val saved = JSONArray(store.getString("songs", "[]"))
            for (i in 0 until saved.length()) {
                val o = saved.getJSONObject(i)
                add(Song(Uri.parse(o.getString("uri")), o.getString("title"), o.getString("artist"), o.optString("art").ifEmpty { null }))
            }
        }
    }

    fun has(song: Song) = songs.any { it.uri == song.uri }

    fun toggle(song: Song) {
        if (!songs.removeAll { it.uri == song.uri }) songs.add(0, song)
        val out = JSONArray()
        songs.forEach { out.put(JSONObject().put("uri", it.uri.toString()).put("title", it.title).put("artist", it.artist).put("art", it.artUrl ?: "")) }
        store.edit().putString("songs", out.toString()).apply()
    }
}

/** Cover art plus its average colour, used to tint the player. */
fun loadArt(context: Context, song: Song): Art {
    val bitmap = if (song.artUrl != null) {
        runCatching { URL(song.artUrl).openStream().use { BitmapFactory.decodeStream(it) } }.getOrNull()
    } else if (Build.VERSION.SDK_INT >= 29) {
        runCatching { context.contentResolver.loadThumbnail(song.uri, Size(600, 600), null) }.getOrNull()
    } else null
    val fallback = listOf(Color(0xFF4F7CAC), Color(0xFF5E8D83), Color(0xFF7568A8))
    val color = bitmap?.let {
        val tiny = android.graphics.Bitmap.createScaledBitmap(it, 1, 1, true)
        Color(tiny.getPixel(0, 0))
    } ?: fallback[Math.floorMod(song.title.hashCode(), fallback.size)]
    return Art(bitmap?.asImageBitmap(), Color(androidx.core.graphics.ColorUtils.blendARGB(color.toArgb(), 0xFF101225.toInt(), 0.3f)))
}

class Player private constructor(context: Context) {
    companion object {
        private var instance: Player? = null
        fun get(context: Context) = instance ?: Player(context.applicationContext).also { instance = it }
    }

    private val source = ResolvingDataSource.Factory(
        DefaultDataSource.Factory(context, DefaultHttpDataSource.Factory().setUserAgent(USER_AGENT).setAllowCrossProtocolRedirects(true)),
    ) { spec ->
        // Runs on the loader thread, so the lookup may block.
        if (spec.uri.host?.endsWith("youtube.com") == true) spec.withUri(Online.resolve(spec.uri)) else spec
    }
    val exo: ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(source))
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .build()
    val queue = mutableStateListOf<Song>()
    var index by mutableIntStateOf(0)
        private set
    var shuffle by mutableStateOf(false)
        private set
    var repeat by mutableIntStateOf(0)
        private set
    var sleepAt by mutableLongStateOf(0L)
        private set

    var song by mutableStateOf<Song?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var position by mutableLongStateOf(0L)
        private set
    var duration by mutableLongStateOf(0L)
        private set

    var error by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
        private set

    private fun item(song: Song) = MediaItem.Builder()
        .setUri(song.uri)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(song.title).setArtist(song.artist)
                .setArtworkUri(song.artUrl?.let(Uri::parse)).build(),
        )
        .build()

    fun play(list: List<Song>, start: Int) {
        queue.clear()
        queue.addAll(list)
        exo.setMediaItems(list.map(::item), start, 0)
        exo.prepare()
        exo.play()
        tick()
    }

    fun enqueue(song: Song) {
        if (queue.isEmpty()) return play(listOf(song), 0)
        queue.add(song)
        exo.addMediaItem(item(song))
    }

    fun jump(to: Int) { exo.seekTo(to, 0); exo.prepare(); exo.play(); tick() }

    fun remove(at: Int) {
        if (at !in queue.indices) return
        queue.removeAt(at)
        exo.removeMediaItem(at)
        tick()
    }

    fun toggleShuffle() { exo.shuffleModeEnabled = !exo.shuffleModeEnabled; tick() }
    fun cycleRepeat() { exo.repeatMode = (exo.repeatMode + 1) % 3; tick() }

    fun sleep(minutes: Int) {
        sleepAt = if (minutes == 0) 0 else System.currentTimeMillis() + minutes * 60_000L
        timer.removeCallbacks(pause)
        if (minutes > 0) timer.postDelayed(pause, minutes * 60_000L)
    }

    fun tick() {
        index = exo.currentMediaItemIndex
        song = queue.getOrNull(index)
        shuffle = exo.shuffleModeEnabled
        repeat = exo.repeatMode
        playing = exo.isPlaying
        position = exo.currentPosition
        duration = exo.duration.coerceAtLeast(0)
        loading = exo.playbackState == ExoPlayer.STATE_BUFFERING
        error = exo.playerError?.let { it.cause?.message ?: it.message }
    }

    fun toggle() {
        if (exo.playerError != null) exo.prepare()
        if (exo.isPlaying) exo.pause() else exo.play()
        tick()
    }
    fun next() { exo.seekToNext(); tick() }
    fun previous() { exo.seekToPrevious(); tick() }
    fun seek(to: Long) { exo.seekTo(to); tick() }

    private val timer = Handler(Looper.getMainLooper())
    private val pause = Runnable { exo.pause(); sleepAt = 0 }
}
