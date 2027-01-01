package com.cxm16.lumi

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject

data class Playlist(val name: String, val songs: List<Song>)

/** Everything the user saves, kept on this phone. */
class Library(context: Context) {
    private val store = context.getSharedPreferences("likes", Context.MODE_PRIVATE)
    val liked = mutableStateListOf<Song>().apply { addAll(read("songs")) }
    val history = mutableStateListOf<Song>().apply { addAll(read("history")) }
    val playlists = mutableStateListOf<Playlist>()
    val searches = mutableStateListOf<String>()

    init {
        runCatching {
            val saved = JSONArray(store.getString("playlists", "[]"))
            for (i in 0 until saved.length()) {
                val o = saved.getJSONObject(i)
                playlists.add(Playlist(o.getString("name"), songs(o.getJSONArray("songs"))))
            }
            val words = JSONArray(store.getString("searches", "[]"))
            for (i in 0 until words.length()) searches.add(words.getString(i))
        }
    }

    fun isLiked(song: Song) = liked.any { it.uri == song.uri }

    fun toggleLike(song: Song) {
        if (!liked.removeAll { it.uri == song.uri }) liked.add(0, song)
        write("songs", liked)
    }

    fun played(song: Song) {
        history.removeAll { it.uri == song.uri }
        history.add(0, song)
        while (history.size > 100) history.removeAt(history.lastIndex)
        write("history", history)
    }

    fun searched(query: String) {
        searches.remove(query)
        searches.add(0, query)
        while (searches.size > 10) searches.removeAt(searches.lastIndex)
        saveSearches()
    }

    fun clearSearches() { searches.clear(); saveSearches() }
    fun clearHistory() { history.clear(); write("history", history) }

    /** Returns false if the name is blank or already used. */
    fun create(name: String, first: Song? = null): Boolean {
        val clean = name.trim()
        if (clean.isEmpty() || playlists.any { it.name == clean }) return false
        playlists.add(Playlist(clean, listOfNotNull(first)))
        savePlaylists()
        return true
    }

    fun delete(name: String) { playlists.removeAll { it.name == name }; savePlaylists() }
    fun add(name: String, song: Song) = edit(name) { list -> if (list.any { it.uri == song.uri }) list else list + song }
    fun take(name: String, song: Song) = edit(name) { list -> list.filterNot { it.uri == song.uri } }

    private fun edit(name: String, change: (List<Song>) -> List<Song>) {
        val i = playlists.indexOfFirst { it.name == name }
        if (i < 0) return
        playlists[i] = playlists[i].copy(songs = change(playlists[i].songs))
        savePlaylists()
    }

    private fun savePlaylists() {
        val out = JSONArray()
        playlists.forEach { out.put(JSONObject().put("name", it.name).put("songs", json(it.songs))) }
        store.edit().putString("playlists", out.toString()).apply()
    }

    private fun saveSearches() = store.edit().putString("searches", JSONArray(searches.toList()).toString()).apply()

    private fun write(key: String, list: List<Song>) = store.edit().putString(key, json(list).toString()).apply()

    private fun read(key: String): List<Song> =
        runCatching { songs(JSONArray(store.getString(key, "[]"))) }.getOrDefault(emptyList())

    private fun json(list: List<Song>) = JSONArray().also { out ->
        list.forEach { out.put(JSONObject().put("uri", it.uri.toString()).put("title", it.title).put("artist", it.artist).put("art", it.artUrl ?: "")) }
    }

    private fun songs(array: JSONArray) = (0 until array.length()).map {
        val o = array.getJSONObject(it)
        Song(Uri.parse(o.getString("uri")), o.getString("title"), o.getString("artist"), o.optString("art").ifEmpty { null })
    }
}
