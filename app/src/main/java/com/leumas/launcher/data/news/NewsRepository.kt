package com.leumas.launcher.data.news

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** The news: gathered from the papers' own feeds, put in order here on the phone, and read without the web page around it. */
class NewsRepository(context: Context, private val http: OkHttpClient) {
    /** [mine] is in order of what they like, [all] everything that came in. */
    @Serializable data class Paper(val mine: List<Article> = emptyList(), val all: List<Article> = emptyList(), val at: Long = 0)

    private val json = Json { ignoreUnknownKeys = true }
    private val paperFile = File(context.filesDir, "news.json")
    private val tasteFile = File(context.filesDir, "news_taste.json")
    private val _paper = MutableStateFlow(Paper())
    val paper: StateFlow<Paper> = _paper
    private val _taste = MutableStateFlow(NewsTaste())
    val taste: StateFlow<NewsTaste> = _taste
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    /** Nothing could be fetched at all the last time. */
    val offline = MutableStateFlow(false)

    private class Kept(val at: Long, val articles: List<Article>)
    private val feeds = ConcurrentHashMap<String, Kept>()
    private val lock = Mutex()
    private var opened = false

    /** What was there last time, so the page isn't empty while the news comes in. */
    suspend fun open() = lock.withLock { reopen() }

    private suspend fun reopen() {
        if (opened) return
        withContext(Dispatchers.IO) {
            read<NewsTaste>(tasteFile)?.let { _taste.value = it }
            read<Paper>(paperFile)?.let { _paper.value = it }
        }
        opened = true
    }

    suspend fun refresh(choice: NewsChoice, force: Boolean = false, now: Long = System.currentTimeMillis()) = lock.withLock {
        reopen()
        _loading.value = true
        try {
            withContext(Dispatchers.IO) {
                val wanted = choice.topics.flatMap { t -> t.feeds.map { (paper, url) -> Triple(url, paper, t.name) } } +
                    choice.sites.map { Triple(it.url, it.name, it.name) } + choice.subjects.map { Triple(search(it), "", it) }
                val few = Semaphore(6)
                val came = coroutineScope {
                    wanted.distinctBy { it.first }.map { (url, paper, topic) ->
                        async {
                            few.withPermit {
                                val kept = feeds["$topic $url"]
                                if (kept != null && now - kept.at < (if (force) 60_000 else 12 * 60_000)) kept.articles
                                else try {
                                    get(url) { FeedParser.parse(it.byteStream(), paper, topic, now) }.articles.take(if (paper.isEmpty()) 12 else 40).also { feeds["$topic $url"] = Kept(now, it) }
                                } catch (e: IOException) {
                                    Log.w("News", "${paper.ifBlank { "Search" }} couldn't be read: ${e.message}")
                                    kept?.articles
                                }
                            }
                        }
                    }.awaitAll()
                }
                offline.value = wanted.isNotEmpty() && came.all { it == null }
                if (offline.value) return@withContext
                val all = NewsTaste.merge(came.filterNotNull().flatten())
                _paper.value = Paper(_taste.value.rank(all, choice, now), all.sortedByDescending { it.at }, now)
                write(paperFile, _paper.value)
            }
        } finally {
            _loading.value = false
        }
    }

    /** Learns something, and keeps it. */
    private suspend fun change(what: (NewsTaste) -> NewsTaste) = lock.withLock {
        reopen()
        _taste.value = what(_taste.value)
        withContext(Dispatchers.IO) { write(tasteFile, _taste.value) }
    }

    suspend fun opened(article: Article) = change { it.opened(article, System.currentTimeMillis()) }
    /** Read to the end, which says more than opening it. */
    suspend fun finished(article: Article) = change { it.learn(article, 1f, System.currentTimeMillis()) }
    suspend fun more(article: Article) = change { it.learn(article, 2f, System.currentTimeMillis()) }
    suspend fun less(article: Article) = change { it.less(article, System.currentTimeMillis()) }
    suspend fun save(article: Article, on: Boolean) = change { it.save(article, on) }
    /** Starts afresh, keeping what was saved. */
    suspend fun forget() = change { NewsTaste(saved = it.saved) }

    /** The article alone. Null when there isn't one to be found on the page. */
    @Throws(IOException::class)
    suspend fun page(link: String): Page? = withContext(Dispatchers.IO) {
        val html = get(link) { it.source().apply { request(MOST) }.let { s -> s.buffer.readString(minOf(s.buffer.size, MOST), it.contentType()?.charset() ?: Charsets.UTF_8) } }
        withContext(Dispatchers.Default) { Reader.read(html, link) }
    }

    /** Finds the feed of a site from its address. Null when it hasn't one. */
    @Throws(IOException::class)
    suspend fun find(address: String): NewsSite? = withContext(Dispatchers.IO) {
        val link = address.trim().let { if ("://" in it) it else "https://$it" }
        if (!Uri.parse(link).host.orEmpty().contains('.') && Uri.parse(link).host != "localhost") return@withContext null
        val text = get(link) { it.string() }
        feed(text, link)?.let { return@withContext it }
        val page = Jsoup.parse(text, link)
        val told = page.select("link[type=application/rss+xml], link[type=application/atom+xml]").map { it.absUrl("href") }.filterNot { "comment" in it }
        (told.take(2) + link.trimEnd('/') + "/feed").distinct().firstNotNullOfOrNull { url -> runCatching { feed(get(url) { it.string() }, url) }.getOrNull() }
    }

    private fun feed(text: String, link: String): NewsSite? = try {
        val feed = FeedParser.parse(text.byteInputStream(), "", null, 0)
        if (feed.articles.isEmpty()) null else NewsSite(link, feed.title.split(" - ", " | ", " – ").first().trim().take(40).ifBlank { Uri.parse(link).host.orEmpty() })
    } catch (e: IOException) {
        null
    }

    private fun search(words: String) = "https://www.bing.com/news/search?q=${Uri.encode(words)}&format=rss&cc=${java.util.Locale.getDefault().country.ifBlank { "GB" }}"

    private fun <T> get(link: String, read: (okhttp3.ResponseBody) -> T): T =
        http.newCall(Request.Builder().url(link.toUrlOrThrow()).header("User-Agent", "Mozilla/5.0 (compatible; LeumasLauncher)").build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("answered ${r.code}")
            read(r.body)
        }

    private fun String.toUrlOrThrow() = try { okhttp3.HttpUrl.Companion.run { toHttpUrl() } } catch (e: IllegalArgumentException) { throw IOException("Not a link", e) }

    private inline fun <reified T> read(file: File): T? = runCatching { json.decodeFromString<T>(file.readText()) }.getOrNull()
    private inline fun <reified T> write(file: File, what: T) {
        val safe = AtomicFile(file)
        val out = try { safe.startWrite() } catch (e: IOException) { return }
        try { out.write(json.encodeToString(what).toByteArray()); safe.finishWrite(out) } catch (e: IOException) { safe.failWrite(out) }
    }

    private companion object { const val MOST = 6L * 1024 * 1024 }
}
