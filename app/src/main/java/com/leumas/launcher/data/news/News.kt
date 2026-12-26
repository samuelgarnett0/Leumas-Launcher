package com.leumas.launcher.data.news

import kotlinx.serialization.Serializable

/** One story, as a paper's feed tells it. */
@Serializable
data class Article(
    val link: String, val title: String, val summary: String = "", val picture: String? = null,
    val source: String = "", val at: Long = 0, val topics: Set<String> = emptySet(),
)

/** A site added by hand. */
@Serializable data class NewsSite(val url: String, val name: String)

private const val BBC = "https://feeds.bbci.co.uk"
private const val SKY = "https://feeds.skynews.com/feeds/rss"
private const val GUARDIAN = "https://www.theguardian.com"
private const val ARS = "https://feeds.arstechnica.com/arstechnica"

/** A section of the news, read straight from the papers' own feeds. */
enum class NewsTopic(val label: String, val feeds: List<Pair<String, String>>) {
    HEADLINES("Headlines", listOf("BBC" to "$BBC/news/rss.xml", "Sky News" to "$SKY/home.xml", "The Guardian" to "$GUARDIAN/uk/rss")),
    UK("UK", listOf("BBC" to "$BBC/news/uk/rss.xml", "Sky News" to "$SKY/uk.xml")),
    WORLD("World", listOf("BBC" to "$BBC/news/world/rss.xml", "Sky News" to "$SKY/world.xml", "The Guardian" to "$GUARDIAN/world/rss")),
    BUSINESS("Business", listOf("BBC" to "$BBC/news/business/rss.xml", "Sky News" to "$SKY/business.xml")),
    TECH("Tech", listOf("BBC" to "$BBC/news/technology/rss.xml", "Ars Technica" to "$ARS/index", "9to5Google" to "https://9to5google.com/feed/", "The Verge" to "https://www.theverge.com/rss/index.xml")),
    GAMING("Gaming", listOf("Eurogamer" to "https://www.eurogamer.net/feed", "Ars Technica" to "$ARS/gaming")),
    ENTERTAINMENT("Film and TV", listOf("Variety" to "https://variety.com/feed/", "BBC" to "$BBC/news/entertainment_and_arts/rss.xml", "Sky News" to "$SKY/entertainment.xml")),
    SCIENCE("Science", listOf("BBC" to "$BBC/news/science_and_environment/rss.xml", "The Guardian" to "$GUARDIAN/science/rss")),
    HEALTH("Health", listOf("BBC" to "$BBC/news/health/rss.xml")),
    SPORT("Sport", listOf("BBC" to "$BBC/sport/rss.xml", "The Guardian" to "$GUARDIAN/uk/sport/rss")),
    FOOTBALL("Football", listOf("BBC" to "$BBC/sport/football/rss.xml", "The Guardian" to "$GUARDIAN/football/rss")),
    F1("Formula 1", listOf("BBC" to "$BBC/sport/formula1/rss.xml")),
    ;

    companion object { val START = setOf(HEADLINES, TECH, GAMING, ENTERTAINMENT, SPORT) }
}

/** What the news is gathered from: sections, words followed (teams among them) and sites added by hand. */
data class NewsChoice(val topics: Set<NewsTopic> = NewsTopic.START, val subjects: List<String> = emptyList(), val sites: List<NewsSite> = emptyList(), val hidden: Set<String> = emptySet())
