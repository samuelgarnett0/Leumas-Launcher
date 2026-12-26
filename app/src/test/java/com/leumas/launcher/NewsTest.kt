package com.leumas.launcher

import com.leumas.launcher.data.news.Article
import com.leumas.launcher.data.news.Block
import com.leumas.launcher.data.news.FeedParser
import com.leumas.launcher.data.news.NewsChoice
import com.leumas.launcher.data.news.NewsTaste
import com.leumas.launcher.data.news.NewsTopic
import com.leumas.launcher.data.news.Reader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NewsTest {
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L
    private fun parse(xml: String, source: String = "Paper") = FeedParser.parse(xml.byteInputStream(), source, "TECH", now)

    @Test fun `RSS is read, whatever each paper does with it`() {
        val feed = parse("""<?xml version="1.0"?><rss xmlns:media="m" xmlns:content="c"><channel><title>The Paper | News</title><image><title>Logo</title></image>
            <item><title><![CDATA[Tom &amp; Jerry <b>return</b>]]></title><link>https://p.example/a?at_medium=RSS&amp;at_campaign=rss</link><description>&lt;p&gt;They&#8217;re back&lt;/p&gt;</description>
              <pubDate>Fri, 15 Jan 2027 07:00:00 GMT</pubDate><media:thumbnail width="240" url="https://ichef.bbci.co.uk/ace/standard/240/x.jpg"/></item>
            <item><title>Sizes</title><link>https://p.example/b?id=3&amp;utm_source=x</link><media:content width="140" url="https://i/s.jpg"/><media:content width="700" url="https://i/l.jpg"/><media:content width="460" url="https://i/m.jpg"/></item>
            <item><title>In the text</title><link>https://p.example/c</link><description><![CDATA[<img src="https://i/in.jpg"/>Words]]></description></item>
            <item><title>Live now</title><link>https://p.example/news/live/xyz</link></item><item><title>No link</title></item></channel></rss>""")
        assertEquals("The Paper | News", feed.title)
        assertEquals(listOf("https://p.example/a", "https://p.example/b?id=3", "https://p.example/c"), feed.articles.map { it.link })
        val (a, b, c) = feed.articles
        assertEquals("Tom & Jerry return", a.title); assertEquals("They’re back", a.summary)
        assertEquals("https://ichef.bbci.co.uk/ace/standard/976/x.jpg", a.picture); assertEquals("https://i/l.jpg", b.picture); assertEquals("https://i/in.jpg", c.picture)
        assertEquals(java.time.Instant.parse("2027-01-15T07:00:00Z").toEpochMilli(), a.at)
    }

    @Test fun `Atom and search results are read too`() {
        val atom = parse("""<feed xmlns="a"><title>V</title><entry><title type="html">One &amp;amp; two</title><link rel="alternate" href="https://v.example/1"/><link rel="replies" href="https://v.example/r"/>
            <published>2027-01-15T06:00:00-05:00</published><updated>2027-01-15T07:30:00Z</updated><content type="html">&lt;img src="https://i/v.jpg"&gt;</content></entry></feed>""").articles.single()
        assertEquals("https://v.example/1", atom.link); assertEquals("One & two", atom.title); assertEquals("https://i/v.jpg", atom.picture)
        val found = parse("""<rss xmlns:News="n"><channel><title>Chelsea - BingNews</title><item><title>Win</title><link>http://www.bing.com/news/apiclick.aspx?ref=F&amp;url=https%3a%2f%2fs.example%2fwin&amp;c=1</link>
            <News:Source>The Sport</News:Source><News:Image>/th?id=1&amp;pid=News</News:Image></item><item><title>Empty page</title><link>http://www.bing.com/news/apiclick.aspx?url=https%3a%2f%2fwww.msn.com%2fx</link></item></channel></rss>""", "").articles.single()
        assertEquals("https://s.example/win", found.link); assertEquals("The Sport", found.source); assertEquals("https://www.bing.com/th?id=1&pid=News", found.picture)
        assertTrue(runCatching { parse("<html><body>Sign in</body></html>") }.exceptionOrNull() is java.io.IOException)
        assertTrue(runCatching { parse("nothing") }.exceptionOrNull() is java.io.IOException)
    }

    private fun story(id: Int, title: String, topic: String = "HEADLINES", source: String = "S$id", hours: Int = 3) = Article("https://x/$id", title, picture = "p", source = source, at = now - hours * hour, topics = setOf(topic))

    @Test fun `it learns from what's read`() {
        val all = listOf(story(1, "Parliament debates budget changes"), story(2, "Storm closes northern railways"), story(3, "Pixel phones get camera upgrade", "TECH"), story(4, "Orchestra opens autumn season"), story(5, "Museum finds lost painting"))
        var taste = NewsTaste()
        val pixel = story(90, "Google unveils new Pixel phone", "TECH")
        repeat(3) { taste = taste.opened(pixel.copy(link = "https://x/9$it"), now) }
        assertEquals("https://x/3", taste.rank(all, NewsChoice(), now).first().link)
        // Told otherwise, it goes, and others like it sink.
        repeat(3) { taste = taste.less(all[2].copy(link = "https://x/8$it"), now) }
        assertEquals("https://x/3", taste.rank(all, NewsChoice(), now).last().link)
        taste = taste.less(all[2], now)
        assertFalse(taste.rank(all, NewsChoice(), now).any { it.link == "https://x/3" })
        // Read ones wait at the end, a hidden paper is never seen, and followed subjects come first.
        val read = NewsTaste().opened(all[0], now)
        assertEquals(all[0].link, read.rank(all, NewsChoice(), now).last().link)
        assertFalse(NewsTaste().rank(all, NewsChoice(hidden = setOf("S4")), now).any { it.source == "S4" })
        assertEquals("https://x/5", NewsTaste().rank(all, NewsChoice(subjects = listOf("lost painting")), now).first().link)
        // Interests pass.
        val later = taste.learn(story(7, "Unrelated"), 1f, now + 60 * 24 * hour)
        assertTrue(later.words.getValue("pixel").let { kotlin.math.abs(it) < kotlin.math.abs(taste.words.getValue("pixel")) / 4 })
    }

    @Test fun `new comes first, and nothing takes over`() {
        val all = (1..12).map { story(it, "Alpha$it beta$it gamma$it", source = "Big", hours = 1) } + (13..20).map { story(it, "Delta$it epsilon$it zeta$it", "TECH", "Small", 3) } + story(30, "Ancient history", hours = 200)
        val order = NewsTaste().rank(all, NewsChoice(), now)
        assertEquals(20, order.size)
        assertTrue(order.take(10).count { it.source == "Small" } >= 3)
        val twice = NewsTaste.merge(listOf(story(1, "Rocket launch fails near Florida coast"), story(2, "Rocket launch fails near the Florida coast"), story(3, "Other thing"), story(3, "Other thing", "TECH")))
        assertEquals(2, twice.size); assertEquals(setOf("HEADLINES", "TECH"), twice.first { it.link == "https://x/3" }.topics)
        assertEquals(NewsTopic.entries.size, NewsTopic.entries.map { it.label }.distinct().size)
    }

    private val filler = "The council said on Tuesday that the work, which began in spring, would carry on through the winter, and that residents had been told what to expect. "

    @Test fun `reading mode keeps the article and drops the rest`() {
        val page = Reader.read(
            """<html><head><title>Bridge reopens - Paper</title><meta property="og:title" content="Bridge reopens"><meta property="og:image" content="https://i/cover.jpg?w=1200"></head><body>
            <nav><a href="/">Home</a></nav><div class="ad-banner">Buy now cheap shoes</div><script>track()</script><article><h1>Bridge reopens</h1><p>$filler <a href="/more">Full plan</a> and <b>bold words</b>.</p>
            <figure><img src="data:image/gif;base64,AA" data-src="/pics/bridge.jpg" width="800"><figcaption>The bridge</figcaption></figure><img src="https://i/cover.jpg?w=300"><img src="https://t/p.gif" width="1" height="1">
            <h2>What next</h2><p>$filler$filler</p><ul><li>First thing to know about it</li><li>Second thing to know about it</li></ul><p>Read more: Other bridges</p><blockquote><p>We are delighted, and so is everyone here.</p></blockquote><p>$filler</p></article>
            <div class="comments"><p>First!</p></div><footer>Cookies</footer></body></html>""", "https://p.example/news/1",
        )!!
        assertEquals("Bridge reopens", page.title); assertEquals("https://i/cover.jpg?w=1200", page.picture); assertFalse(page.partial)
        val text = page.blocks.filterIsInstance<Block.Text>()
        listOf("Buy now", "track()", "First!", "Cookies", "Read more").forEach { junk -> assertFalse(junk, text.any { junk in it.words }) }
        assertEquals(listOf(Block.Picture("https://p.example/pics/bridge.jpg", "The bridge")), page.blocks.filterIsInstance<Block.Picture>())
        assertEquals(listOf("What next"), text.filter { it.kind == Block.Kind.HEADING }.map { it.words })
        assertEquals(2, text.count { it.kind == Block.Kind.BULLET }); assertEquals(1, text.count { it.kind == Block.Kind.QUOTE })
        val spans = text.first().spans
        assertEquals("https://p.example/more", spans.first { it.link != null }.link); assertTrue(spans.any { it.bold && it.text == "bold words" })
        assertNull(Reader.read("<html><body><p>Please turn on JavaScript.</p></body></html>", "https://p.example/2"))
        // Only what a paid-for page shows everyone, and it's said to be part.
        assertTrue(Reader.read("""<html><head><title>T</title><script type="application/ld+json">{"isAccessibleForFree":false}</script></head><body><article><p>$filler$filler$filler</p></article></body></html>""", "https://p.example/3")!!.partial)
    }

    /** Real pages, fetched by hand into build/news. Printed to be looked at. */
    @Test fun `real pages read well`() {
        val folder = java.io.File("build/news")
        org.junit.Assume.assumeTrue(System.getenv("LIVE") == "1" && folder.exists())
        folder.listFiles()!!.filter { it.extension == "html" }.forEach { f ->
            val page = Reader.read(f.readText(), "https://example.com/")
            println("=== ${f.name}: ${page?.title} | ${page?.byline} | ${page?.words} words | partial ${page?.partial} | ${page?.picture}")
            page?.blocks?.forEach { println(if (it is Block.Text) "[${it.kind}] ${it.words.take(150)}" else it.toString().take(200)) }
            assertNotNull(page)
        }
        folder.listFiles()!!.filter { it.extension == "xml" }.forEach { f ->
            val feed = FeedParser.parse(f.inputStream(), "", null, System.currentTimeMillis())
            println("=== ${f.name}: ${feed.title}, ${feed.articles.size}, pictures ${feed.articles.count { it.picture != null }} | ${feed.articles.firstOrNull()}")
        }
    }
}
