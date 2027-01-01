package com.cxm16.lumi

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private class Entry(val section: String, val words: String, val content: @Composable () -> Unit)

private class Section(val name: String, val note: String, val icon: ImageVector, val tint: Color)

private val sections = listOf(
    Section("Appearance", "Theme, glass, colours, motion", Icons.Rounded.Palette, Color(0xFF8C75D6)),
    Section("Playback", "Speed, silence, sleep", Icons.Rounded.PlayCircle, Accent),
    Section("Lyrics", "Word timing, size, alignment", Icons.Rounded.Lyrics, Mint),
    Section("Privacy", "Search and listening history", Icons.Rounded.Lock, Color(0xFF5B8DB8)),
)

private val themes = listOf("Light", "Dark", "Black", "System")

@Composable
fun Settings(prefs: Prefs, player: Player, library: Library, onBack: () -> Unit, onAbout: () -> Unit) {
    var section by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    BackHandler(section.isNotEmpty()) { section = "" }

    val entries = listOf(
        Entry("Appearance", "theme light dark black oled system") {
            Choice("Theme", themes, themes.getOrElse(prefs.theme) { "Light" }) { prefs.theme = themes.indexOf(it) }
        },
        Entry("Appearance", "liquid glass blur bar") { Setting("Liquid Glass", "Frosted bars that blur what's behind", prefs.glass) { prefs.glass = it } },
        Entry("Appearance", "album colours artwork dynamic") { Setting("Album colours", "Tint the player from the cover art", prefs.albumColours) { prefs.albumColours = it } },
        Entry("Appearance", "reduce motion animation") { Setting("Reduce motion", "Still backgrounds, simpler lyrics movement", prefs.reduceMotion) { prefs.reduceMotion = it } },
        Entry("Playback", "speed tempo") {
            val speeds = listOf("0.75×" to 75, "1×" to 100, "1.25×" to 125, "1.5×" to 150)
            Choice("Speed", speeds.map { it.first }, speeds.firstOrNull { it.second == prefs.speed }?.first ?: "1×") { label ->
                prefs.speed = speeds.first { it.first == label }.second
            }
        },
        Entry("Playback", "skip silence") { Setting("Skip silence", "Jump over quiet gaps", prefs.skipSilence) { prefs.skipSilence = it } },
        Entry("Playback", "sleep timer stop") {
            val left = if (player.sleepAt > 0) ((player.sleepAt - System.currentTimeMillis()) / 60_000 + 1).toInt() else 0
            Choice(if (left > 0) "Sleep timer ($left min left)" else "Sleep timer", listOf("Off", "15", "30", "60"), if (left == 0) "Off" else "") {
                player.sleep(it.toIntOrNull() ?: 0)
            }
        },
        Entry("Lyrics", "word by word karaoke") { Setting("Word-by-word lyrics", "When the lyrics have word timing", prefs.wordByWord) { prefs.wordByWord = it } },
        Entry("Lyrics", "text size font") {
            val sizes = listOf("Small" to 22, "Medium" to 28, "Large" to 34)
            Choice("Text size", sizes.map { it.first }, sizes.firstOrNull { it.second == prefs.lyricSize }?.first ?: "Medium") { label ->
                prefs.lyricSize = sizes.first { it.first == label }.second
            }
        },
        Entry("Lyrics", "alignment center left") { Setting("Centre the lyrics", "Off keeps them on the left", prefs.lyricCentre) { prefs.lyricCentre = it } },
        Entry("Privacy", "clear search history") { Danger("Clear search history", "${library.searches.size} saved on this phone") { library.clearSearches() } },
        Entry("Privacy", "clear listening history recently played") { Danger("Clear listening history", "${library.history.size} songs saved on this phone") { library.clearHistory() } },
    )

    Page(section.ifEmpty { "Settings" }, onBack = { if (section.isEmpty()) onBack() else section = "" }) {
        if (section.isEmpty()) {
            Field(query, "Search settings", { query = it })
            if (query.isBlank()) {
                Card {
                    sections.forEach { Link(it.icon, it.tint, it.name, it.note) { section = it.name } }
                }
                Card { Link(Icons.Rounded.Info, Color(0xFF7A8094), "About Lumi", "Developer, credits, version", onAbout) }
            } else {
                val found = entries.filter { it.words.contains(query.trim(), true) || it.section.contains(query.trim(), true) }
                if (found.isEmpty()) Body("No setting matches that.") else Card { found.forEach { it.content() } }
            }
        } else {
            Card { entries.filter { it.section == section }.forEach { it.content() } }
        }
    }
}

@Composable
private fun Link(icon: ImageVector, tint: Color, title: String, note: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().bouncy(onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(tint), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Text(note, fontSize = 12.sp, color = Soft)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = Soft)
    }
}

@Composable
private fun Setting(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Text(note, fontSize = 12.sp, color = Soft)
        }
        Toggle(checked, onChange)
    }
}

@Composable
private fun Choice(title: String, options: List<String>, selected: String, onPick: (String) -> Unit) {
    Column(Modifier.padding(vertical = 10.dp)) {
        Text(title, Modifier.padding(bottom = 8.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(options) { option ->
                FilterChip(selected = option == selected, onClick = { onPick(option) }, label = { Text(option) })
            }
        }
    }
}

@Composable
private fun Danger(title: String, note: String, onConfirm: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable { if (sure) onConfirm(); sure = !sure }.padding(vertical = 10.dp)) {
        Text(if (sure) "Tap again to confirm" else title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE0606E))
        Text(note, fontSize = 12.sp, color = Soft)
    }
}
