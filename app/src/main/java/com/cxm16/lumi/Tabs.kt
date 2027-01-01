@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.cxm16.lumi

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import java.util.Calendar

private val moods = listOf("Top hits", "New releases", "Chill", "Sinhala songs", "Tamil hits", "Hindi hits", "Lo-fi", "Workout", "K-pop")

private fun greeting(name: String): String {
    val part = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
    return if (name.isBlank()) part else "$part, $name"
}

@Composable
fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label,
        Modifier.clip(CircleShape).background(if (on) Accent else Panel).bouncy(onClick).padding(16.dp, 10.dp),
        color = if (on) Color.White else Ink,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
fun Field(value: String, hint: String, onChange: (String) -> Unit, onDone: () -> Unit = {}) {
    Box(Modifier.fillMaxWidth().clip(CircleShape).background(Panel).padding(20.dp, 14.dp)) {
        if (value.isEmpty()) Text(hint, color = Soft)
        BasicTextField(
            value, onChange, Modifier.fillMaxWidth(), singleLine = true,
            textStyle = TextStyle(color = Ink, fontSize = 16.sp), cursorBrush = SolidColor(Accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onDone() }),
        )
    }
}

@Composable
private fun SongRow(song: Song, onMore: () -> Unit, onQueue: () -> Unit, onClick: () -> Unit) {
    // Swipe right to add to the queue.
    Row(Modifier.fillMaxWidth().swipe(null, onQueue).clip(RoundedCornerShape(16.dp)).bouncy(onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(rememberArt(song), Modifier.size(52.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, color = Ink)
            Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = Soft)
        }
        IconButton(onClick = onMore) { Icon(Icons.Rounded.MoreVert, "More", tint = Soft) }
    }
}

private fun LazyListScope.heading(text: String) = item {
    Text(text, Modifier.padding(top = 18.dp, bottom = 8.dp), fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Ink)
}

@Composable
fun TabPage(
    tab: Tab,
    phone: List<Song>,
    library: Library,
    player: Player,
    prefs: Prefs,
    onSettings: () -> Unit,
    onAllow: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var mood by rememberSaveable { mutableStateOf(moods.first()) }
    var section by rememberSaveable { mutableStateOf("Liked") }
    var open by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<Song>()) }
    var status by remember { mutableStateOf("") }
    var attempt by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf<Song?>(null) }
    var creating by remember { mutableStateOf(false) }

    val wanted = when (tab) {
        Tab.Home -> mood
        Tab.Search -> query.trim()
        else -> ""
    }
    LaunchedEffect(wanted, attempt) {
        results = emptyList()
        status = ""
        if (wanted.isEmpty()) return@LaunchedEffect
        delay(500)
        status = "Loading…"
        runCatching { runInterruptible(Dispatchers.IO) { Online.search(wanted) } }
            .onSuccess { results = it; status = if (it.isEmpty()) "Nothing found." else "" }
            .onFailure { if (it is CancellationException) throw it; status = "Couldn't reach YouTube Music. Tap to retry." }
    }
    val playlist = library.playlists.firstOrNull { it.name == open }
    BackHandler(tab == Tab.Library && playlist != null) { open = "" }

    fun LazyListScope.songs(list: List<Song>) = itemsIndexed(list) { i, song ->
        SongRow(song, onMore = { menu = song }, onQueue = { player.enqueue(song) }) {
            if (tab == Tab.Search) library.searched(query.trim())
            player.play(list, i)
        }
    }

    fun LazyListScope.playButtons(list: List<Song>) {
        if (list.isNotEmpty()) item {
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("▶  Play", true) { player.play(list, 0) }
                Chip("Shuffle", false) { player.play(list.shuffled(), 0) }
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(20.dp, 16.dp, 20.dp, 210.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val title = if (tab == Tab.Home) greeting(prefs.name) else tab.label
                Text(title, Modifier.weight(1f), fontSize = if (tab == Tab.Home) 26.sp else 32.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.size(44.dp).clip(CircleShape).background(Panel).bouncy(onSettings), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Settings, "Settings", tint = Accent)
                }
            }
            Spacer(Modifier.height(14.dp))
        }
        when (tab) {
            Tab.Home -> {
                val recent = library.history.toList()
                if (recent.isNotEmpty()) {
                    heading("Quick picks")
                    items(recent.take(6).chunked(2)) { pair ->
                        Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { song ->
                                Row(
                                    Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(14.dp)).background(Panel).bouncy { player.play(recent, recent.indexOf(song)) },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Cover(rememberArt(song), Modifier.size(56.dp), 14)
                                    Text(song.title, Modifier.padding(horizontal = 8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                if (library.liked.isNotEmpty()) {
                    heading("Your favourites")
                    item {
                        val liked = library.liked.toList()
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(liked.take(12)) { i, song ->
                                Column(Modifier.width(132.dp).bouncy { player.play(liked, i) }) {
                                    Cover(rememberArt(song), Modifier.size(132.dp), 20)
                                    Text(song.title, Modifier.padding(top = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, color = Ink)
                                    Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = Soft)
                                }
                            }
                        }
                    }
                }
                heading("Discover")
                item {
                    LazyRow(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(moods) { name -> Chip(name, name == mood) { mood = name } }
                    }
                }
            }
            Tab.Search -> {
                item { Field(query, "Search YouTube Music", { query = it }, { if (query.isNotBlank()) library.searched(query.trim()) }) }
                if (query.isBlank() && library.searches.isNotEmpty()) {
                    heading("Recent searches")
                    items(library.searches.toList()) { word ->
                        Row(Modifier.fillMaxWidth().clickable { query = word }.padding(vertical = 14.dp)) {
                            Icon(Icons.Rounded.History, null, tint = Soft)
                            Text(word, Modifier.padding(start = 14.dp), color = Ink)
                        }
                    }
                    item { TextButton(onClick = { library.clearSearches() }) { Text("Clear search history") } }
                }
            }
            Tab.Library -> if (playlist != null) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { open = "" }) { Icon(Icons.Rounded.ArrowBackIosNew, "Back", tint = Accent) }
                        Column(Modifier.weight(1f)) {
                            Text(playlist.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
                            Text("${playlist.songs.size} songs", fontSize = 13.sp, color = Soft)
                        }
                        var sure by remember(playlist.name) { mutableStateOf(false) }
                        TextButton(onClick = { if (sure) { library.delete(playlist.name); open = "" } else sure = true }) {
                            Text(if (sure) "Tap again to delete" else "Delete", color = Color(0xFFE0606E))
                        }
                    }
                }
                playButtons(playlist.songs)
                if (playlist.songs.isEmpty()) item { Body("Use a song's ⋮ menu to add it here.") }
                songs(playlist.songs)
            } else {
                item {
                    LazyRow(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("Liked", "Playlists", "History", "On this phone")) { name -> Chip(name, name == section) { section = name } }
                    }
                }
                when (section) {
                    "Playlists" -> {
                        item { TextButton(onClick = { creating = true }) { Text("+ New playlist") } }
                        if (library.playlists.isEmpty()) item { Body("No playlists yet.") }
                        items(library.playlists.toList()) { list ->
                            Row(Modifier.fillMaxWidth().bouncy { open = list.name }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Cover(rememberArt(list.songs.firstOrNull()), Modifier.size(60.dp))
                                Column(Modifier.padding(start = 14.dp)) {
                                    Text(list.name, fontWeight = FontWeight.SemiBold, color = Ink)
                                    Text("${list.songs.size} songs", fontSize = 13.sp, color = Soft)
                                }
                            }
                        }
                    }
                    "On this phone" -> {
                        if (phone.isEmpty()) item {
                            Card {
                                Text("No songs on this phone", fontWeight = FontWeight.Bold)
                                Body("Allow access to see music saved here.")
                                TextButton(onClick = onAllow) { Text("Allow access") }
                            }
                        }
                        playButtons(phone)
                        songs(phone)
                    }
                    else -> {
                        val list = if (section == "Liked") library.liked.toList() else library.history.toList()
                        if (list.isEmpty()) item { Body(if (section == "Liked") "Songs you like will show up here." else "Songs you play will show up here.") }
                        playButtons(list)
                        songs(list)
                    }
                }
            }
            Tab.Community -> item {
                Card {
                    Text("Community is coming soon", fontWeight = FontWeight.Bold)
                    Body("Live chat needs a server, so it will arrive in a later build.")
                }
            }
        }
        if ((tab == Tab.Home || tab == Tab.Search) && status.isNotEmpty()) item {
            Text(status, Modifier.fillMaxWidth().clickable { attempt++ }.padding(vertical = 16.dp), color = Soft)
        }
        if (tab == Tab.Home || tab == Tab.Search) songs(results)
    }

    menu?.let { song ->
        SongMenu(song, library, player, from = if (tab == Tab.Library) open else "") { menu = null }
    }
    if (creating) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("New playlist") },
            text = { Field(name, "Name", { name = it }) },
            confirmButton = { TextButton(onClick = { if (library.create(name)) creating = false }) { Text("Create") } },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(24.dp, 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Accent)
        Text(label, Modifier.padding(start = 16.dp), color = Ink, fontSize = 16.sp)
    }
}

@Composable
private fun SongMenu(song: Song, library: Library, player: Player, from: String, onClose: () -> Unit) {
    val context = LocalContext.current
    var picking by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Mist) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Text(song.title, Modifier.padding(horizontal = 24.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text(song.artist, Modifier.padding(horizontal = 24.dp), maxLines = 1, color = Soft)
            if (picking) {
                library.playlists.forEach { list -> Action(Icons.Rounded.QueueMusic, list.name) { library.add(list.name, song); onClose() } }
                Box(Modifier.padding(24.dp, 8.dp)) { Field(name, "New playlist name", { name = it }, { if (library.create(name, song)) onClose() }) }
                TextButton(onClick = { if (library.create(name, song)) onClose() }, Modifier.padding(horizontal = 16.dp)) { Text("Create and add") }
            } else {
                Action(Icons.Rounded.PlaylistPlay, "Play next") { player.playNext(song); onClose() }
                Action(Icons.Rounded.AddToQueue, "Add to queue") { player.enqueue(song); onClose() }
                Action(if (library.isLiked(song)) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (library.isLiked(song)) "Unlike" else "Like") { library.toggleLike(song); onClose() }
                Action(Icons.Rounded.PlaylistAdd, "Add to playlist") { picking = true }
                if (from.isNotEmpty()) Action(Icons.Rounded.RemoveCircleOutline, "Remove from this playlist") { library.take(from, song); onClose() }
                if (song.uri.scheme == "https") Action(Icons.Rounded.Share, "Share") {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, song.uri.toString())
                    context.startActivity(Intent.createChooser(send, null))
                    onClose()
                }
            }
        }
    }
}
