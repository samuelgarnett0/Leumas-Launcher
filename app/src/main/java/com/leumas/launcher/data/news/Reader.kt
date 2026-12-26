package com.leumas.launcher.data.news

import net.dankito.readability4j.Readability4J
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** An article with everything but the article taken away. */
data class Page(val title: String, val byline: String?, val picture: String?, val blocks: List<Block>, val partial: Boolean) {
    val words get() = blocks.sumOf { b -> if (b is Block.Text) b.words.split(' ').size else 0 }
    val minutes get() = (words / 230).coerceAtLeast(1)
}

/** A run of text in one style. */
data class Span(val text: String, val bold: Boolean = false, val italic: Boolean = false, val link: String? = null)

sealed interface Block {
    enum class Kind { BODY, HEADING, QUOTE, BULLET, NUMBER, CODE }
    data class Text(val kind: Kind, val spans: List<Span>, val number: Int = 0) : Block { val words get() = spans.joinToString("") { it.text } }
    data class Picture(val url: String, val caption: String?) : Block
}

/** Finds the article in a web page. Nothing on the page is run, so there are no adverts, trackers or pop-ups to come with it. */
object Reader {
    private val JUNK = Regex("^(ads?$|follow [^.]{1,30}:|advertisement|advert|ad feature|sponsored|read more|more on this|more from|related|recommended|sign up|subscribe|newsletter|follow us|share this|listen to|watch:|click here|ftc: we use|you.re reading).{0,140}$", RegexOption.IGNORE_CASE)
    private val LOCKED = Regex("\"isAccessibleForFree\"\\s*:\\s*\"?false", RegexOption.IGNORE_CASE)

    fun read(html: String, link: String): Page? {
        val whole = Jsoup.parse(html, link)
        val locked = LOCKED.containsMatchIn(html)
        val cover = whole.selectFirst("meta[property=og:image], meta[name=twitter:image]")?.absUrl("content")?.ifBlank { null }
        prepare(whole)
        val found = Readability4J(link, whole.outerHtml()).parse()
        val content = found.articleContent ?: return null
        val title = whole.selectFirst("meta[property=og:title]")?.attr("content")?.ifBlank { null } ?: found.title.orEmpty()
        val blocks = tidy(Blocks(link).also { it.walk(content) }.found, title, cover)
        val page = Page(title.trim(), found.byline?.replace(Regex("\\s+"), " ")?.trim()?.removePrefix("By ")?.takeIf { it.length in 2..80 }, cover, blocks, false)
        if (page.words < 40) return null
        return page.copy(partial = locked || page.words < 90)
    }

    /** Pictures that wait for a script to load them are given their address now. */
    private fun prepare(page: Document) {
        page.select("script, style, form, button, nav, aside, iframe, [aria-hidden=true]:not(img)").remove()
        for (img in page.select("img")) {
            val sizes = listOf("srcset", "data-srcset").map(img::attr).firstOrNull { it.isNotBlank() } ?: img.parent()?.takeIf { it.tagName() == "picture" }?.selectFirst("source")?.attr("srcset").orEmpty()
            val best = sizes.split(Regex(",\\s+")).mapNotNull { s ->
                val (url, width) = (s.trim().split(Regex("\\s+")) + "0w").let { it[0] to (it[1].dropLast(1).toFloatOrNull()?.toInt() ?: 0) }
                (url to width).takeIf { url.isNotBlank() && !url.startsWith("data:") }
            }.let { all -> all.filter { it.second <= 1600 }.maxByOrNull { it.second } ?: all.minByOrNull { it.second } }?.first
            val lazy = listOf("data-src", "data-lazy-src", "data-original").map(img::attr).firstOrNull { it.isNotBlank() }
            (best ?: lazy)?.let { img.attr("src", it) }
            listOf("srcset", "data-srcset").forEach(img::removeAttr)
        }
    }

    private fun tidy(blocks: List<Block>, title: String, cover: String?): List<Block> {
        val same = { a: String -> a.substringBefore('?').substringAfterLast('/') }
        val seen = HashSet<String>().apply { cover?.let { add(same(it)) } }
        val out = blocks.filter { b ->
            when (b) {
                is Block.Text -> b.words.trim().let { t -> !JUNK.matches(t) && !(b.kind == Block.Kind.HEADING && t.equals(title.trim(), true)) }
                is Block.Picture -> seen.add(same(b.url))
            }
        }
        // Headings left with nothing under them.
        return out.filterIndexed { i, b -> !(b is Block.Text && b.kind == Block.Kind.HEADING && (i == out.lastIndex || (out[i + 1] as? Block.Text)?.kind == Block.Kind.HEADING && i + 1 == out.lastIndex)) }
    }

    private class Blocks(val base: String) {
        val found = ArrayList<Block>()
        private var spans = ArrayList<Span>()

        fun walk(node: Node, kind: Block.Kind = Block.Kind.BODY, style: Span = Span(""), number: Int = 0) {
            for (child in node.childNodes()) when (child) {
                is TextNode -> child.wholeText.let { if (kind == Block.Kind.CODE) it else it.replace(Regex("\\s+"), " ") }.let { if (it.isNotEmpty()) spans += style.copy(text = it) }
                is Element -> when (val tag = child.tagName().lowercase()) {
                    "b", "strong" -> walk(child, kind, style.copy(bold = true), number)
                    "i", "em", "cite" -> walk(child, kind, style.copy(italic = true), number)
                    "a" -> walk(child, kind, style.copy(link = child.absUrl("href").takeIf { it.startsWith("http") }), number)
                    "br" -> spans += style.copy(text = "\n")
                    "img" -> picture(child, null, kind, number)
                    "figure" -> {
                        end(kind, number)
                        val caption = child.selectFirst("figcaption")?.text()?.trim()?.ifBlank { null }
                        child.select("img").firstOrNull()?.let { picture(it, caption, kind, number) } ?: walk(child, kind, style, number)
                    }
                    "figcaption", "script", "style", "noscript", "svg", "video", "audio", "iframe" -> Unit
                    "h1", "h2", "h3", "h4", "h5", "h6" -> whole(child, Block.Kind.HEADING, kind, number)
                    "blockquote" -> whole(child, Block.Kind.QUOTE, kind, number)
                    "pre" -> whole(child, Block.Kind.CODE, kind, number)
                    "ul", "ol" -> {
                        end(kind, number)
                        child.children().filter { it.tagName() == "li" }.forEachIndexed { i, li -> whole(li, if (tag == "ol") Block.Kind.NUMBER else Block.Kind.BULLET, kind, i + 1) }
                    }
                    "tr" -> { end(kind, number); child.children().forEachIndexed { i, cell -> if (i > 0) spans += Span("  ·  "); walk(cell, kind, style, number) }; end(kind, number) }
                    "p", "div", "section", "article", "main", "table", "tbody", "thead", "header", "footer", "dl", "dt", "dd" -> { end(kind, number); walk(child, kind, style, number); end(kind, number) }
                    else -> walk(child, kind, style, number)
                }
            }
            if (node is Element && node.parent() == null) end(kind, number)
        }

        private fun whole(element: Element, kind: Block.Kind, outer: Block.Kind, number: Int) {
            end(outer, number)
            walk(element, kind, number = number)
            end(kind, number)
        }

        private fun picture(img: Element, caption: String?, kind: Block.Kind, number: Int) {
            end(kind, number)
            val url = img.absUrl("src").ifBlank { return }
            // Icons and the dots that count visits aren't pictures.
            if (!url.startsWith("http") || listOf("width", "height").any { (img.attr(it).toIntOrNull() ?: 999) < 80 }) return
            found += Block.Picture(url.replaceFirst("http://", "https://"), caption)
        }

        fun end(kind: Block.Kind, number: Int) {
            val all = spans
            spans = ArrayList()
            while (all.isNotEmpty() && all.first().text.isBlank()) all.removeAt(0)
            while (all.isNotEmpty() && all.last().text.isBlank()) all.removeAt(all.lastIndex)
            if (all.isEmpty()) return
            all[0] = all[0].copy(text = all[0].text.trimStart())
            all[all.lastIndex] = all.last().let { it.copy(text = it.text.trimEnd()) }
            found += Block.Text(kind, all, number)
        }
    }
}
