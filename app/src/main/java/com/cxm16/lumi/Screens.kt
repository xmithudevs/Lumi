package com.cxm16.lumi

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private fun tint(art: Art?, prefs: Prefs) = if (prefs.albumColours && art != null) art.color else Color(0xFF2E3A6E)

@Composable
private fun Backdrop(art: Art?, prefs: Prefs) {
    val color by animateColorAsState(tint(art, prefs), tween(900), label = "tint")
    FluidBackground(color, listOf(Color.White.copy(alpha = 0.18f), Mint.copy(alpha = 0.3f), Color.Black.copy(alpha = 0.35f)))
}

private fun clock(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

@Composable
private fun Controls(player: Player) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val total = player.duration.coerceAtLeast(1)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Slider(
            value = dragging ?: (player.position.toFloat() / total).coerceIn(0f, 1f),
            onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { player.seek((it * total).toLong()) }; dragging = null },
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.3f)),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(clock(player.position), Modifier.weight(1f), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
            Text(clock(player.duration), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            Control(Icons.Rounded.SkipPrevious, "Previous", 48) { player.previous() }
            Control(if (player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause", 64) { player.toggle() }
            Control(Icons.Rounded.SkipNext, "Next", 48) { player.next() }
        }
    }
}

@Composable
private fun Control(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, size: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size((size + 12).dp)) {
        Icon(icon, label, Modifier.size(size.dp), tint = Color.White)
    }
}

@Composable
private fun RoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Color.White) }
}

@Composable
private fun Header(player: Player, onClose: () -> Unit, menu: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        RoundButton(Icons.Rounded.KeyboardArrowDown, "Close", onClose)
        Column(Modifier.weight(1f)) {
            Text(player.song?.title ?: "Nothing playing", color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(player.error ?: if (player.loading) "Loading…" else player.song?.artist ?: "", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, maxLines = 1)
        }
        Box {
            RoundButton(Icons.Rounded.MoreHoriz, "More") { open = true }
            DropdownMenu(open, { open = false }, shape = RoundedCornerShape(18.dp)) { menu { open = false } }
        }
    }
}

@Composable
fun NowPlaying(player: Player, art: Art?, prefs: Prefs, library: Library, onClose: () -> Unit, onLyrics: () -> Unit) {
    var queueOpen by remember { mutableStateOf(false) }
    var pull by remember { mutableFloatStateOf(0f) }
    val settle by animateFloatAsState(pull, spring(dampingRatio = 0.8f), label = "pull")
    val scale by animateFloatAsState(if (player.playing) 1f else 0.85f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow), label = "cover")
    // Pull down anywhere to close.
    Box(
        Modifier.fillMaxSize().offset { IntOffset(0, settle.roundToInt()) }.pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragEnd = { if (pull > size.height * 0.18f) onClose() else pull = 0f },
                onDragCancel = { pull = 0f },
            ) { _, dy -> pull = (pull + dy).coerceAtLeast(0f) }
        },
    ) {
        Backdrop(art, prefs)
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Header(player, onClose) { close ->
                DropdownMenuItem({ Text("Lyrics") }, { close(); onLyrics() }, leadingIcon = { Icon(Icons.Rounded.Lyrics, null) })
                listOf(15, 30, 60).forEach { minutes ->
                    DropdownMenuItem({ Text("Sleep in $minutes min") }, { close(); player.sleep(minutes) }, leadingIcon = { Icon(Icons.Rounded.Bedtime, null) })
                }
                if (player.sleepAt > 0) DropdownMenuItem({ Text("Cancel sleep timer") }, { close(); player.sleep(0) })
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.aspectRatio(1f).fillMaxSize(scale)
                        .swipe({ player.next() }, { player.previous() }, tilt = true)
                        .clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    val image = art?.image
                    if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Icon(Icons.Rounded.MusicNote, null, Modifier.size(96.dp), tint = Color.White)
                }
            }
            Controls(player)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Mode(Icons.Rounded.Shuffle, "Shuffle", player.shuffle) { player.toggleShuffle() }
                Mode(if (player.repeat == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat", player.repeat != 0) { player.cycleRepeat() }
                player.song?.let { song -> LikeButton(library.isLiked(song), Color.White) { library.toggleLike(song) } }
                Mode(Icons.Rounded.Lyrics, "Lyrics", false, onLyrics)
                Mode(Icons.Rounded.QueueMusic, "Queue", false) { queueOpen = true }
            }
        }
    }
    if (queueOpen) Queue(player) { queueOpen = false }
}

@Composable
private fun Mode(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val back by animateColorAsState(Color.White.copy(alpha = if (on) 0.28f else 0f), label = "mode")
    Box(Modifier.size(48.dp).clip(CircleShape).background(back).bouncy(onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = Color.White)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Queue(player: Player, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Mist) {
        Text("Up next", Modifier.padding(horizontal = 24.dp), fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
        Text("Swipe a song sideways to remove it", Modifier.padding(horizontal = 24.dp), fontSize = 13.sp, color = Soft)
        LazyColumn(Modifier.fillMaxWidth(), state = rememberLazyListState(player.index), contentPadding = PaddingValues(12.dp)) {
            itemsIndexed(player.queue) { i, song ->
                key(song.uri, i) {
                    val current = i == player.index
                    Column(
                        Modifier.fillMaxWidth().swipe({ player.remove(i) }, { player.remove(i) })
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (current) Accent.copy(alpha = 0.14f) else Color.Transparent)
                            .bouncy { player.jump(i) }.padding(14.dp),
                    ) {
                        Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (current) Accent else Ink, fontWeight = FontWeight.SemiBold)
                        Text(song.artist, maxLines = 1, fontSize = 13.sp, color = Soft)
                    }
                }
            }
        }
    }
}

@Composable
fun LyricsScreen(player: Player, art: Art?, prefs: Prefs, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val song = player.song
    var lyrics by remember(song) { mutableStateOf<Lyrics?>(null) }
    var status by remember(song) { mutableStateOf("Looking for lyrics…") }
    var controls by remember { mutableStateOf(false) }
    var touched by remember { mutableIntStateOf(0) }

    fun online() {
        val current = song ?: return
        lyrics = null
        status = "Looking for lyrics…"
        scope.launch {
            val found = withContext(Dispatchers.IO) { fetchLrclib(current.title, current.artist) }
            lyrics = found
            status = "No lyrics found. Import a file from the menu."
        }
    }
    LaunchedEffect(song) { online() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val found = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } }.getOrNull()
                    ?.let { parseLyrics(it, "Your file") }
            }
            if (found != null && found.lines.isNotEmpty()) lyrics = found
            else status = "Could not read lyrics from that file."
        }
    }
    LaunchedEffect(touched) {
        if (touched > 0) {
            controls = true
            delay(4000)
            controls = false
        }
    }

    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectVerticalDragGestures { _, dy -> if (dy < -4) touched++ } }) {
        Backdrop(art, prefs)
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp)) {
            Header(player, onClose) { close ->
                DropdownMenuItem({ Text("LRCLIB") }, { close(); online() }, leadingIcon = { Icon(Icons.Rounded.Cloud, null) })
                DropdownMenuItem({ Text("Upload LRC, TTML or TXT") }, { close(); picker.launch(arrayOf("*/*")) }, leadingIcon = { Icon(Icons.Rounded.UploadFile, null) })
            }
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                val shown = lyrics
                if (shown == null || shown.lines.isEmpty()) {
                    Text(status, Modifier.align(Alignment.Center), color = Color.White, fontSize = 18.sp)
                } else if (shown.synced) {
                    FlowingLyrics(shown, player, prefs) { picker.launch(arrayOf("*/*")) }
                } else {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 24.dp)) {
                        shown.lines.forEach { Text(it.text, color = Color.White, fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 8.dp)) }
                        Footer(shown.source) { picker.launch(arrayOf("*/*")) }
                    }
                }
            }
            AnimatedVisibility(controls, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) { Controls(player) }
        }
    }
}

@Composable
private fun Footer(source: String, onChange: () -> Unit) {
    val links = LocalUriHandler.current
    Column(Modifier.padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Lyrics from $source", color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp)
        Text("Star GitHub ★", Modifier.clickable { links.openUri("https://github.com/xmithudevs/Lumi") }, color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp)
        Text("🔃 Change lyrics", Modifier.clickable(onClick = onChange), color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp)
    }
}

/** Each line springs to its new place slightly after the one above it. */
@Composable
private fun FlowingLyrics(lyrics: Lyrics, player: Player, prefs: Prefs, onChange: () -> Unit) {
    val wordByWord = prefs.wordByWord
    val lines = lyrics.lines
    val active = lines.indexOfLast { it.start <= player.position }.coerceAtLeast(0)
    val heights = remember(lyrics) { mutableStateMapOf<Int, Int>() }
    val fallback = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.roundToPx() }
    val anchor = fallback

    fun height(i: Int) = heights[i] ?: fallback
    fun offsetOf(i: Int): Int =
        if (i >= active) anchor + (active until i).sumOf { height(it) }
        else anchor - (i until active).sumOf { height(it) }

    Box(Modifier.fillMaxSize()) {
        // lines.size is the extra slot for the footer.
        for (i in (active - 4).coerceAtLeast(0)..(active + 8).coerceAtMost(lines.size)) {
            key(lyrics, i) {
                val target = offsetOf(i)
                val y = remember { Animatable(target.toFloat()) }
                LaunchedEffect(target) {
                    if (!calm) delay(((i - active + 1).coerceIn(0, 6) * 55).toLong())
                    y.animateTo(target.toFloat(), spring(dampingRatio = 0.72f, stiffness = 120f))
                }
                val place = Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true)
                    .offset { IntOffset(0, y.value.roundToInt()) }
                if (i == lines.size) {
                    Box(place) { Footer(lyrics.source, onChange) }
                } else {
                    val line = lines[i]
                    val far = abs(i - active)
                    val alpha by animateFloatAsState(if (far == 0) 1f else if (i < active) 0.25f else 0.45f, label = "alpha")
                    val soft by animateDpAsState((far.coerceAtMost(3)).dp, label = "blur")
                    val text = buildAnnotatedString {
                        if (far == 0 && wordByWord && line.words.isNotEmpty()) {
                            line.words.forEach { word ->
                                val sung = word.start <= player.position
                                withStyle(SpanStyle(color = Color.White.copy(alpha = if (sung) 1f else 0.35f))) { append(word.text) }
                            }
                        } else append(line.text)
                    }
                    Text(
                        text,
                        place.onSizeChanged { heights[i] = it.height }
                            .clickable { player.seek(line.start) }
                            .padding(vertical = 12.dp)
                            .alpha(alpha)
                            .blur(soft, edgeTreatment = androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded),
                        style = androidx.compose.ui.text.TextStyle(
                            shadow = if (far == 0) androidx.compose.ui.graphics.Shadow(Color.White.copy(alpha = 0.45f), blurRadius = 24f) else null,
                        ),
                        color = Color.White,
                        fontSize = prefs.lyricSize.sp,
                        lineHeight = (prefs.lyricSize + 6).sp,
                        textAlign = if (prefs.lyricCentre) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
    }
}
