package com.leumas.launcher.data.news

import android.util.Xml
import org.jsoup.Jsoup
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.text.ParseException
import java.text.SimpleDateFormat
import java.time.OffsetDateTime
import java.util.Locale

/** Reads the feeds papers publish, whether RSS or Atom. */
object FeedParser {
    class Feed(val title: String, val articles: List<Article>)

    /** Things in a feed that aren't an article to read. */
    private val NOT_ARTICLES = listOf("/live/", "/av/", "/video/", "/videos/", "/sounds/", "/iplayer/", "/audio/", "/gallery/", "/crosswords/")
    /** Pages that are nothing until their scripts run, so there's no text in them to read. */
    private val UNREADABLE = listOf("msn.com")
    private val TRACKING = Regex("^(utm_.*|at_.*|fbclid|gclid|cmpid|ns_.*)$")

    /** [source] is blank to use the names the feed gives. */
    @Throws(IOException::class)
    fun parse(input: InputStream, source: String, topic: String?, now: Long): Feed = try {
        val xml = Xml.newPullParser()
        xml.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        runCatching { xml.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true) }
        xml.setInput(input, null)
        val found = ArrayList<Article>()
        var name = ""
        var item: Item? = null
        var any = false
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            val tag = xml.name
            if (xml.eventType == XmlPullParser.START_TAG) {
                val now0 = item
                fun attribute(key: String) = xml.getAttributeValue(null, key).orEmpty()
                when {
                    tag == "rss" || tag == "feed" || tag == "rdf:RDF" -> any = true
                    tag == "item" || tag == "entry" -> item = Item()
                    now0 == null -> if (tag == "title" && name.isEmpty()) name = plain(xml.text())
                    else -> when (tag) {
                        "title" -> now0.title = plain(xml.text())
                        "link" -> attribute("href").let { href ->
                            if (href.isEmpty()) now0.link = xml.text().trim()
                            else if (attribute("rel").let { it.isEmpty() || it == "alternate" }) now0.link = href
                        }
                        "description", "summary" -> now0.summary = xml.text()
                        "content:encoded", "content" -> now0.body = xml.text()
                        "pubDate", "published", "dc:date" -> now0.at = date(xml.text())
                        "updated" -> if (now0.at == 0L) now0.at = date(xml.text())
                        "media:thumbnail", "media:content", "enclosure" -> {
                            val kind = attribute("type") + attribute("medium")
                            val width = attribute("width").toIntOrNull() ?: 1
                            if ((kind.isEmpty() || "image" in kind) && width > now0.width) { now0.picture = attribute("url"); now0.width = width }
                        }
                        "News:Image" -> now0.picture = xml.text().replace(Regex("^/"), "https://www.bing.com/")
                        "News:Source" -> now0.source = xml.text().trim()
                    }
                }
            } else if (xml.eventType == XmlPullParser.END_TAG && (tag == "item" || tag == "entry")) {
                item?.article(source.ifBlank { name }, topic, now)?.let(found::add)
                item = null
            }
        }
        if (!any) throw IOException("Not a feed")
        Feed(name, found)
    } catch (e: XmlPullParserException) {
        throw IOException("Not a feed", e)
    }

    private class Item(var title: String = "", var link: String = "", var summary: String = "", var body: String = "", var at: Long = 0, var picture: String = "", var width: Int = 0, var source: String = "") {
        fun article(feed: String, topic: String?, now: Long): Article? {
            val link = clean(link)
            if (title.isBlank() || !link.startsWith("https://") && !link.startsWith("http://")) return null
            if (NOT_ARTICLES.any { it in link } || UNREADABLE.any { it in link }) return null
            val inside = picture.ifBlank { listOf(summary, body).firstNotNullOfOrNull { html -> if ("<img" in html) Jsoup.parse(html).selectFirst("img[src^=http]")?.attr("src") else null }.orEmpty() }
            return Article(
                link, title, plain(summary).removeSuffix("more…").removeSuffix("Continue reading...").trim().let { if (it.length > 300) it.take(297).substringBeforeLast(' ') + "…" else it },
                larger(inside).ifBlank { null }, this.source.ifBlank { feed }.removeSuffix(" on MSN"), if (at == 0L) now - 6 * 3_600_000L else minOf(at, now), setOfNotNull(topic),
            )
        }
    }

    /** The text of this element, whatever is nested in it. */
    private fun XmlPullParser.text(): String {
        val out = StringBuilder()
        val depth = depth
        while (next() != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.TEXT) out.append(text ?: "")
            else if (eventType == XmlPullParser.END_TAG && this.depth == depth) break
        }
        return out.toString()
    }

    private fun plain(html: String) = (if ('<' in html || '&' in html) Jsoup.parse(html).text() else html).replace(Regex("\\s+"), " ").trim()

    /** The article's own address, without what tells the site where you came from. */
    fun clean(link: String): String {
        val direct = if ("bing.com/news/apiclick" in link) Regex("[?&]url=([^&]+)").find(link)?.let { URLDecoder.decode(it.groupValues[1], "UTF-8") } ?: link else link
        val at = direct.substringBefore('#').trim()
        if ('?' !in at) return at
        val kept = at.substringAfter('?').split('&').filterNot { TRACKING.matches(it.substringBefore('=')) }
        return at.substringBefore('?') + if (kept.isEmpty()) "" else "?" + kept.joinToString("&")
    }

    /** The BBC's feeds point to a very small copy of each picture. */
    private fun larger(picture: String) = picture.trim().replaceFirst(Regex("^http://"), "https://").let { if ("ichef.bbci.co.uk" in it) it.replace("/standard/240/", "/standard/976/") else it }

    internal fun date(text: String): Long {
        val words = text.trim()
        runCatching { return OffsetDateTime.parse(words).toInstant().toEpochMilli() }
        for (shape in listOf("EEE, d MMM yyyy HH:mm:ss zzz", "EEE, d MMM yyyy HH:mm zzz", "d MMM yyyy HH:mm:ss zzz")) try {
            return SimpleDateFormat(shape, Locale.US).parse(words)?.time ?: continue
        } catch (_: ParseException) { }
        return 0
    }
}
