package com.leumas.launcher.data.news

import com.leumas.launcher.data.art.TitleMatch
import kotlinx.serialization.Serializable
import kotlin.math.ln
import kotlin.math.tanh

/**
 * What someone likes to read, learnt from what they open. It never leaves the phone.
 * Each word, section and paper gains a little when a story with it is opened or finished, and loses more when it's not for them.
 */
@Serializable
data class NewsTaste(
    val words: Map<String, Float> = emptyMap(), val topics: Map<String, Float> = emptyMap(), val sources: Map<String, Float> = emptyMap(),
    val read: List<String> = emptyList(), val gone: List<String> = emptyList(), val saved: List<Article> = emptyList(), val fadedAt: Long = 0,
) {
    /** [by] is how much this story says about them: 1 for opening it, less than nothing for "less like this". */
    fun learn(article: Article, by: Float, now: Long): NewsTaste {
        val faded = fade(now)
        fun Map<String, Float>.add(keys: Collection<String>, by: Float, most: Int) =
            (this + keys.associateWith { ((this[it] ?: 0f) + by).coerceIn(-8f, 12f) }).entries.sortedByDescending { kotlin.math.abs(it.value) }.take(most).associate { it.key to it.value }
        return faded.copy(
            words = faded.words.add(words(article.title), by, 600), topics = faded.topics.add(article.topics, by / 2, 60), sources = faded.sources.add(listOf(article.source), by / 3, 100),
        )
    }

    fun opened(article: Article, now: Long) = if (article.link in read) this else learn(article, 1f, now).copy(read = (listOf(article.link) + read).take(400))
    fun less(article: Article, now: Long) = learn(article, -2.5f, now).copy(gone = (listOf(article.link) + gone).take(400))
    fun save(article: Article, on: Boolean) = copy(saved = if (on) (listOf(article) + saved.filterNot { it.link == article.link }).take(200) else saved.filterNot { it.link == article.link })

    /** Interests pass: half of each is gone in about three weeks. */
    private fun fade(now: Long): NewsTaste {
        if (fadedAt == 0L) return copy(fadedAt = now)
        val days = ((now - fadedAt) / DAY).toInt()
        if (days < 1) return this
        val by = Math.pow(0.967, days.toDouble()).toFloat()
        fun Map<String, Float>.fade() = mapValues { it.value * by }.filterValues { kotlin.math.abs(it) > 0.05f }
        return copy(words = words.fade(), topics = topics.fade(), sources = sources.fade(), fadedAt = now)
    }

    /** Best first: new, about what they read, and mixed, so no one paper, section or story takes over. */
    fun rank(articles: List<Article>, choice: NewsChoice, now: Long): List<Article> {
        val fresh = merge(articles).filter { now - it.at < 4 * DAY && it.link !in gone && it.source !in choice.hidden }
        val each = fresh.associateWith { words(it.title) }
        val seen = HashMap<String, Int>()
        each.values.forEach { set -> set.forEach { seen.merge(it, 1, Int::plus) } }
        val wanted = choice.subjects.map(::words).filter { it.isNotEmpty() }
        val scored = fresh.map { a ->
            val mine = each.getValue(a)
            // A word in half of today's stories says little about any one of them.
            val liked = mine.sumOf { (words[it] ?: 0f) * (1.0 / (1 + ln(seen.getValue(it).toDouble()))) }
            val likes = 3.0 * tanh(liked / 3) + 1.5 * tanh(a.topics.sumOf { (topics[it] ?: 0f).toDouble() } / 4) + tanh((sources[a.source] ?: 0f) / 3.0) +
                if (wanted.any { mine.containsAll(it) }) 1.5 else 0.0
            val hours = (now - a.at) / 3_600_000.0
            a to likes - 1.6 * ln(1 + hours / 5) - (if (a.link in read) 6 else 0) + if (a.picture != null) 0.3 else 0.0
        }.sortedByDescending { it.second }.toMutableList()
        val out = ArrayList<Article>()
        while (scored.isNotEmpty() && out.size < 150) {
            val last = out.takeLast(6)
            val next = scored.take(40).withIndex().maxBy { (_, it) ->
                val (a, score) = it
                score - 0.55 * last.count { p -> p.source == a.source } - 0.45 * last.count { p -> p.topics.any(a.topics::contains) }
            }.index
            out += scored.removeAt(next).first
        }
        return out
    }

    companion object {
        private const val DAY = 86_400_000L
        private val COMMON = ("a about after again against all am an and any are as at be because been before being but by can could day days did do does down during each few first for from further get gets " +
            "had has have he her here hers him his how i if in into is it its just last latest live look make makes man may me more most mr my new news no not now of off on once one only or other our out over own " +
            "people reveals said say saying says set she should so some still such take takes than that the their them then there these they this those three through time to too top two under until up update us very video was watch " +
            "way we week were what when where which while who whom why will with woman won would year years you your").split(' ').toSet()

        /** The words of a headline that say what it's about. "Pixels" and "Pixel" are one. */
        fun words(text: String): Set<String> = TitleMatch.normalise(text.replace(Regex("['’]s\\b"), "")).split(' ').filter { it.length > 1 && it !in COMMON }
            .map { if (it.length > 4 && it.endsWith("s") && !it.endsWith("ss")) it.dropLast(1) else it }.toSet()

        /** One entry for each story: the same link in two sections, or the same news from two papers. */
        fun merge(articles: List<Article>): List<Article> {
            val links = LinkedHashMap<String, Article>()
            for (a in articles) links.merge(a.link, a) { one, two -> one.copy(topics = one.topics + two.topics, picture = one.picture ?: two.picture) }
            val kept = ArrayList<Pair<Article, Set<String>>>()
            for (a in links.values.sortedByDescending { it.picture != null }) {
                val mine = words(a.title)
                if (mine.size >= 3 && kept.any { (_, other) -> mine.intersect(other).size.toDouble() / mine.union(other).size > 0.55 }) continue
                kept += a to mine
            }
            return kept.map { it.first }
        }
    }
}
