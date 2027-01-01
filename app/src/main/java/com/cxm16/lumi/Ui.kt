@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.cxm16.lumi

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

val Ink = Color(0xFF1B1E2B)
val Mist = Color(0xFFF1F4F9)
val Accent = Color(0xFF5566D9)
val Mint = Color(0xFF4DB6AC)
val Soft = Color(0xFF6B7185)

enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Rounded.Home),
    Library("Library", Icons.Rounded.LibraryMusic),
    Community("Community", Icons.Rounded.Forum),
    Search("Search", Icons.Rounded.Search),
}

private enum class Screen { Main, Player, Lyrics, Settings, About }

class Prefs(context: Context) {
    private val store = context.getSharedPreferences("lumi", Context.MODE_PRIVATE)
    var introDone by saved("intro", false)
    var glass by saved("glass", true)
    var albumColours by saved("album", true)
    var wordByWord by saved("words", true)
    var name by mutableStateOf(store.getString("name", "") ?: "")
        private set

    fun rename(value: String) {
        name = value
        store.edit().putString("name", value).apply()
    }

    private fun saved(key: String, default: Boolean) = object {
        val state = mutableStateOf(store.getBoolean(key, default))
        operator fun getValue(owner: Any?, p: kotlin.reflect.KProperty<*>) = state.value
        operator fun setValue(owner: Any?, p: kotlin.reflect.KProperty<*>, v: Boolean) {
            state.value = v
            store.edit().putBoolean(key, v).apply()
        }
    }
}

/** Slowly drifting colour blobs. */
@Composable
fun FluidBackground(base: Color, blobs: List<Color>, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "fluid")
    val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(1f, 0f, infiniteRepeatable(tween(13000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    Canvas(modifier.fillMaxSize().background(base)) {
        val spots = listOf(
            Offset(size.width * a, size.height * 0.15f * (1 + b)),
            Offset(size.width * b, size.height * (0.4f + 0.3f * a)),
            Offset(size.width * (1 - a), size.height * (0.75f + 0.2f * b)),
        )
        spots.forEachIndexed { i, center ->
            val color = blobs[i % blobs.size]
            val radius = size.width * 0.95f
            drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius), radius, center)
        }
    }
}

@Composable
private fun Glass(haze: HazeState, on: Boolean, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val style = HazeStyle(backgroundColor = Mist, tints = listOf(HazeTint(Color.White.copy(alpha = 0.55f))), blurRadius = 24.dp)
    Box(
        modifier
            .clip(RoundedCornerShape(40.dp))
            .then(if (on) Modifier.hazeEffect(state = haze, style = style) else Modifier.background(Color.White))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White, Color.White.copy(alpha = 0.2f))), RoundedCornerShape(40.dp)),
        content = content,
    )
}

@Composable
private fun Toggle(checked: Boolean, onChange: (Boolean) -> Unit) {
    val x by animateDpAsState(if (checked) 22.dp else 0.dp, spring(dampingRatio = 0.65f), label = "knob")
    val track by animateColorAsState(if (checked) Color(0xFF34C759) else Color(0xFFD8DAE2), label = "track")
    Box(Modifier.size(62.dp, 30.dp).clip(CircleShape).background(track).clickable { onChange(!checked) }.padding(2.dp)) {
        Box(Modifier.offset(x = x).size(36.dp, 26.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
private fun Cover(art: Art?, modifier: Modifier, corner: Int = 12) {
    Box(
        modifier.clip(RoundedCornerShape(corner.dp)).background(Brush.linearGradient(listOf(art?.color ?: Accent, Mint))),
        contentAlignment = Alignment.Center,
    ) {
        val image = art?.image
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Rounded.MusicNote, null, tint = Color.White)
    }
}

@Composable
private fun rememberArt(song: Song?): Art? {
    val context = LocalContext.current
    val art by produceState<Art?>(null, song) {
        value = song?.let { withContext(Dispatchers.IO) { cachedArt(context, it) } }
    }
    return art
}

@Composable
fun LumiApp(player: Player) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    MaterialTheme(colorScheme = lightColorScheme(primary = Accent, background = Mist, onBackground = Ink, surface = Color.White, onSurface = Ink)) {
        if (!prefs.introDone) Intro(prefs) else Main(player, prefs)
    }
}

@Composable
private fun Intro(prefs: Prefs) {
    var page by remember { mutableIntStateOf(0) }
    BackHandler(page > 0) { page-- }
    Box(Modifier.fillMaxSize()) {
        FluidBackground(Color(0xFFEAF0FA), listOf(Color(0x996C8CFF), Color(0x997FD8D0), Color(0x88A58BEA)))
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(28.dp)) {
            AnimatedContent(page, Modifier.weight(1f), label = "intro") { p ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Spacer(Modifier.height(48.dp))
                    when (p) {
                        0 -> {
                            Title("Welcome to Lumi")
                            Body("Your music, with no ads breaking into your listening.")
                        }
                        1 -> {
                            Title("What should we call you?")
                            Body("Optional. It stays on this phone.")
                            Box(Modifier.fillMaxWidth().clip(CircleShape).background(Color.White.copy(alpha = 0.75f)).padding(22.dp, 18.dp)) {
                                if (prefs.name.isEmpty()) Text("Your name", color = Soft, fontSize = 17.sp)
                                BasicTextField(prefs.name, { prefs.rename(it.take(30)) }, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(color = Ink, fontSize = 17.sp))
                            }
                        }
                        else -> AboutDeveloper()
                    }
                }
            }
            Button(
                onClick = { if (page < 2) page++ else prefs.introDone = true },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(if (page < 2) "Continue" else "Get Started", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight.ExtraBold, color = Ink)

@Composable
private fun Body(text: String) = Text(text, fontSize = 18.sp, lineHeight = 26.sp, color = Soft)

@Composable
private fun AboutDeveloper() {
    // Placeholder until the developer's photo is added.
    Box(Modifier.size(112.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Mint, Accent))), contentAlignment = Alignment.Center) {
        Text("X", color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Bold)
    }
    Title("About the developer")
    Body("Lumi is made by xmithu16, who also builds Syncyy, a word-by-word lyrics studio.")
    Body("Inspired by MochyMusic, Metrolist and Bitchord.")
}

@Composable
private fun Main(player: Player, prefs: Prefs) {
    val context = LocalContext.current
    var screen by remember { mutableStateOf(Screen.Main) }
    var tab by remember { mutableStateOf(Tab.Home) }
    var songs by remember { mutableStateOf(emptyList<Song>()) }
    var compact by remember { mutableStateOf(false) }
    val haze = remember { HazeState() }

    var granted by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) granted++ }
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    LaunchedEffect(tab) { if (tab == Tab.Library && songs.isEmpty()) ask.launch(permission) }
    LaunchedEffect(granted) {
        songs = withContext(Dispatchers.IO) { runCatching { loadSongs(context) }.getOrDefault(emptyList()) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            player.tick()
            delay(50)
        }
    }

    BackHandler(screen != Screen.Main) {
        screen = when (screen) {
            Screen.Lyrics -> Screen.Player
            Screen.About -> Screen.Settings
            else -> Screen.Main
        }
    }

    val likes = remember { Likes(context) }
    val art = rememberArt(player.song)
    val scroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -8) compact = true else if (available.y > 8) compact = false
                return Offset.Zero
            }
        }
    }

    // The main page stays composed underneath, so its scroll and results survive.
    Box(Modifier.fillMaxSize().background(Mist)) {
        Box(Modifier.fillMaxSize().hazeSource(state = haze).nestedScroll(scroll)) {
            FluidBackground(Mist, listOf(Color(0x336C8CFF), Color(0x337FD8D0), Color(0x22A58BEA)))
            TabPage(tab, songs, likes, prefs, onSettings = { screen = Screen.Settings }, onAllow = { ask.launch(permission) }, onQueue = { player.enqueue(it) }) { list, i -> player.play(list, i) }
        }
        BottomBar(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(12.dp),
            haze, prefs.glass, compact, tab, player, art,
            onTab = { tab = it; compact = false },
            onOpen = { screen = Screen.Player },
        )
    }
    AnimatedContent(
        screen,
        transitionSpec = {
            val rise = spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = 0.82f, stiffness = 300f)
            when {
                initialState == Screen.Main && targetState == Screen.Player ->
                    slideInVertically(rise) { it } togetherWith fadeOut()
                initialState == Screen.Player && targetState == Screen.Main ->
                    (fadeIn() togetherWith slideOutVertically(rise) { it }).apply { targetContentZIndex = -1f }
                else -> (fadeIn(tween(280)) + scaleIn(initialScale = 0.94f)) togetherWith fadeOut(tween(180))
            }
        },
        label = "screen",
    ) { current ->
        when (current) {
            Screen.Main -> Spacer(Modifier.fillMaxSize())
            Screen.Player -> NowPlaying(player, art, prefs, likes, onClose = { screen = Screen.Main }, onLyrics = { screen = Screen.Lyrics })
            Screen.Lyrics -> LyricsScreen(player, art, prefs, onClose = { screen = Screen.Player })
            Screen.Settings -> Settings(prefs, onBack = { screen = Screen.Main }, onAbout = { screen = Screen.About })
            Screen.About -> Page("About", onBack = { screen = Screen.Settings }) {
                AboutDeveloper()
                Card { Text("Credits", fontWeight = FontWeight.Bold); Body("NewPipeExtractor by Team NewPipe, AndroidX Media3, Haze by Chris Banes, and lyrics from LRCLIB. Features and motion inspired by MochyMusic. Lumi is licensed under GPL-3.0.") }
                Card { Text("Version", fontWeight = FontWeight.Bold); Body("0.3.0") }
            }
        }
    }
}

private val moods = listOf("Top hits", "Chill", "Sinhala songs", "Tamil hits", "Hindi hits", "Lo-fi", "Workout", "K-pop")

@Composable
private fun TabPage(
    tab: Tab,
    songs: List<Song>,
    likes: Likes,
    prefs: Prefs,
    onSettings: () -> Unit,
    onAllow: () -> Unit,
    onQueue: (Song) -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var mood by rememberSaveable { mutableStateOf(moods.first()) }
    var results by remember { mutableStateOf(emptyList<Song>()) }
    var status by remember { mutableStateOf("") }
    var attempt by remember { mutableIntStateOf(0) }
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
    var likedOnly by rememberSaveable { mutableStateOf(false) }
    val shown = if (tab != Tab.Library) results else if (likedOnly) likes.songs.toList() else songs
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(20.dp, 16.dp, 20.dp, 210.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val heading = if (tab == Tab.Home && prefs.name.isNotBlank()) "Hi, ${prefs.name}" else tab.label
                Text(heading, Modifier.weight(1f), fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White).clickable(onClick = onSettings), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Settings, "Settings", tint = Accent)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        if (tab == Tab.Community) {
            item { Card { Text("Community is coming soon", fontWeight = FontWeight.Bold); Body("Live chat needs a server, so it will arrive in a later build.") } }
        }
        if (tab == Tab.Home) item {
            LazyRow(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(moods) { name ->
                    Text(
                        name,
                        Modifier.clip(CircleShape).background(if (name == mood) Accent else Color.White).clickable { mood = name }.padding(16.dp, 10.dp),
                        color = if (name == mood) Color.White else Ink,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        if (tab == Tab.Search) item {
            Box(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(CircleShape).background(Color.White).padding(20.dp, 14.dp)) {
                if (query.isEmpty()) Text("Search YouTube Music", color = Soft)
                BasicTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(color = Ink, fontSize = 16.sp))
            }
        }
        if (tab != Tab.Library && status.isNotEmpty()) item {
            Text(status, Modifier.fillMaxWidth().clickable { attempt++ }.padding(vertical = 16.dp), color = Soft)
        }
        if (tab == Tab.Library) item {
            Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false to "On this phone", true to "Liked").forEach { (value, label) ->
                    Text(
                        label,
                        Modifier.clip(CircleShape).background(if (likedOnly == value) Accent else Color.White).bouncy { likedOnly = value }.padding(16.dp, 10.dp),
                        color = if (likedOnly == value) Color.White else Ink,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        if (tab == Tab.Library && likedOnly && likes.songs.isEmpty()) item { Body("Songs you like will show up here.") }
        if (tab == Tab.Library && !likedOnly && songs.isEmpty()) item {
            Card {
                Text("No songs on this phone", fontWeight = FontWeight.Bold)
                Body("Allow access to see music saved here.")
                TextButton(onClick = onAllow) { Text("Allow access") }
            }
        }
        itemsIndexed(shown) { i, song ->
            // Swipe a song to the right to queue it.
            Row(Modifier.fillMaxWidth().swipe(null, { onQueue(song) }).clip(RoundedCornerShape(16.dp)).bouncy { onPlay(shown, i) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(rememberArt(song), Modifier.size(52.dp))
                Column(Modifier.padding(start = 14.dp)) {
                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, color = Ink)
                    Text(song.artist, maxLines = 1, fontSize = 13.sp, color = Soft)
                }
            }
        }
    }
}

@Composable
private fun BottomBar(
    modifier: Modifier,
    haze: HazeState,
    glass: Boolean,
    compact: Boolean,
    tab: Tab,
    player: Player,
    art: Art?,
    onTab: (Tab) -> Unit,
    onOpen: () -> Unit,
) {
    val song = player.song
    val mini: @Composable (Modifier) -> Unit = { m ->
        if (song != null) Glass(haze, glass, m.height(60.dp).clip(CircleShape).clickable(onClick = onOpen)) {
            Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(art, Modifier.size(44.dp), 22)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                    val note = player.error ?: if (player.loading) "Loading…" else song.artist
                    Text(note, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = Soft)
                }
                IconButton(onClick = { player.toggle() }) {
                    Icon(if (player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause", tint = Ink)
                }
            }
        } else Spacer(m)
    }
    val circle: @Composable (Tab) -> Unit = { t ->
        Glass(haze, glass, Modifier.size(60.dp).clip(CircleShape).clickable { onTab(t) }) {
            Icon(t.icon, t.label, Modifier.align(Alignment.Center), tint = if (t == tab) Accent else Ink)
        }
    }
    AnimatedContent(
        compact,
        modifier.fillMaxWidth(),
        transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.9f)) togetherWith fadeOut() using SizeTransform(clip = false) },
        label = "bar",
    ) { small ->
        if (small) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                circle(if (tab == Tab.Search) Tab.Home else tab)
                mini(Modifier.weight(1f))
                circle(Tab.Search)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                mini(Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Glass(haze, glass, Modifier.weight(1f).height(60.dp)) {
                        Row(Modifier.fillMaxSize().padding(4.dp)) {
                            listOf(Tab.Home, Tab.Library, Tab.Community).forEach { t ->
                                Column(
                                    Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                                        .background(if (t == tab) Accent.copy(alpha = 0.14f) else Color.Transparent)
                                        .clickable { onTab(t) },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Icon(t.icon, null, tint = if (t == tab) Accent else Ink)
                                    Text(t.label, fontSize = 11.sp, color = if (t == tab) Accent else Ink)
                                }
                            }
                        }
                    }
                    circle(Tab.Search)
                }
            }
        }
    }
}

@Composable
fun Page(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Mist).systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBackIosNew, "Back", tint = Accent) }
        Title(title)
        content()
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White).padding(18.dp), content = content)
}

@Composable
private fun Settings(prefs: Prefs, onBack: () -> Unit, onAbout: () -> Unit) {
    Page("Settings", onBack) {
        Card {
            Setting(Icons.Rounded.BlurOn, Accent, "Liquid Glass", "Frosted bars that blur what's behind", prefs.glass) { prefs.glass = it }
            Setting(Icons.Rounded.Palette, Color(0xFF8C75D6), "Album colours", "Tint the player from the cover art", prefs.albumColours) { prefs.albumColours = it }
            Setting(Icons.Rounded.Lyrics, Mint, "Word-by-word lyrics", "When the file has word timing", prefs.wordByWord) { prefs.wordByWord = it }
        }
        Card {
            Row(Modifier.fillMaxWidth().clickable(onClick = onAbout).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Info, null, tint = Accent)
                Text("About Lumi", Modifier.weight(1f).padding(start = 14.dp), fontSize = 17.sp)
                Icon(Icons.Rounded.ChevronRight, null, tint = Soft)
            }
        }
    }
}

@Composable
private fun Setting(icon: ImageVector, tint: Color, title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tint), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(note, fontSize = 12.sp, color = Soft)
        }
        Toggle(checked, onChange)
    }
}
