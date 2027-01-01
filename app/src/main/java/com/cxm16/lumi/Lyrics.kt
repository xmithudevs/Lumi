package com.cxm16.lumi

import org.json.JSONObject
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.xml.parsers.DocumentBuilderFactory

data class Word(val start: Long, val text: String)
data class Line(val start: Long, val text: String, val words: List<Word> = emptyList())

/** synced = false means plain text with no timing. */
data class Lyrics(val lines: List<Line>, val synced: Boolean, val source: String)

private val lineTag = Regex("""\[(\d+):(\d+(?:\.\d+)?)]""")
private val wordTag = Regex("""<(\d+):(\d+(?:\.\d+)?)>""")

private fun ms(m: String, s: String) = m.toLong() * 60_000 + (s.toDouble() * 1000).toLong()

private fun time(value: String): Long =
    (value.removeSuffix("s").split(":").fold(0.0) { a, p -> a * 60 + (p.toDoubleOrNull() ?: 0.0) } * 1000).toLong()

fun parseLyrics(raw: String, source: String): Lyrics {
    val text = raw.removePrefix("\uFEFF")
    val synced = when {
        text.trimStart().startsWith("<") -> runCatching { parseTtml(text) }.getOrDefault(emptyList())
        else -> parseLrc(text)
    }
    if (synced.isNotEmpty()) return Lyrics(synced.sortedBy { it.start }, true, source)
    val plain = if (text.trimStart().startsWith("<")) emptyList()
    else text.lines().filter { it.isNotBlank() }.map { Line(0, it.trim()) }
    return Lyrics(plain, false, source)
}

private fun parseLrc(text: String): List<Line> = text.lines().flatMap { row ->
    val tags = lineTag.findAll(row).toList()
    val body = row.replace(lineTag, "")
    val marks = wordTag.findAll(body).toList()
    val words = marks.mapIndexedNotNull { i, m ->
        val end = marks.getOrNull(i + 1)?.range?.first ?: body.length
        val part = body.substring(m.range.last + 1, end)
        if (part.isBlank()) null else Word(ms(m.groupValues[1], m.groupValues[2]), part)
    }
    val clean = body.replace(wordTag, "").trim()
    if (clean.isEmpty()) emptyList()
    else tags.map { Line(ms(it.groupValues[1], it.groupValues[2]), clean, words) }
}

private fun parseTtml(text: String): List<Line> {
    val factory = DocumentBuilderFactory.newInstance()
    val doc = factory.newDocumentBuilder().parse(text.byteInputStream())
    val paragraphs = doc.getElementsByTagName("p")
    return (0 until paragraphs.length).mapNotNull { i ->
        val p = paragraphs.item(i) as Element
        val words = mutableListOf<Word>()
        val full = StringBuilder()
        fun walk(node: Node) {
            val children = node.childNodes
            for (c in 0 until children.length) {
                val child = children.item(c)
                if (child.nodeType == Node.TEXT_NODE) {
                    val t = child.textContent.replace(Regex("\\s+"), " ")
                    full.append(t)
                    // Spaces between spans belong to the word before them.
                    val owner = node as Element
                    if (owner.tagName == "span" && owner.hasAttribute("begin")) {
                        words.add(Word(time(owner.getAttribute("begin")), t))
                    } else if (words.isNotEmpty()) {
                        val last = words.removeAt(words.lastIndex)
                        words.add(last.copy(text = last.text + t))
                    }
                } else if (child.nodeType == Node.ELEMENT_NODE) {
                    walk(child)
                }
            }
        }
        walk(p)
        val line = full.toString().trim()
        if (line.isEmpty()) null else Line(time(p.getAttribute("begin")), line, words)
    }
}

/** Blocking call. Run it off the main thread. */
fun fetchLrclib(title: String, artist: String): Lyrics? = runCatching {
    fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    val url = URL("https://lrclib.net/api/get?track_name=${enc(title)}&artist_name=${enc(artist)}")
    val c = url.openConnection() as HttpURLConnection
    c.connectTimeout = 8000
    c.readTimeout = 8000
    c.setRequestProperty("User-Agent", "Lumi (https://github.com/xmithudevs/Lumi)")
    val json = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
    fun field(name: String) = if (json.isNull(name)) "" else json.optString(name)
    val body = field("syncedLyrics").ifBlank { field("plainLyrics") }
    if (body.isBlank()) null else parseLyrics(body, "LRCLIB")
}.getOrNull()
