package com.leumas.launcher.data.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.leumas.launcher.data.live.Team
import com.leumas.launcher.data.media.VideoTopic
import com.leumas.launcher.data.news.NewsChoice
import com.leumas.launcher.data.news.NewsSite
import com.leumas.launcher.data.news.NewsTopic
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.store by preferencesDataStore("settings")

data class LauncherSettings(
    val steamGridDbKey: String = "",
    val googleKey: String = "",
    val googleCx: String = "",
    /** Chosen by hand; blank means find it automatically. */
    val nuvioPackage: String = "",
    val meeTubePackage: String = "",
    /** Nuvio + IPTV's exported backup file (a content:// link we may read again later). */
    val nuvioBackupUri: String = "",
    /** Tells a newly exported backup from the one already read. */
    val nuvioBackupStamp: Int = 0,
    /** Whose groups and favourites to use (0: the profile with most groups of its own), and which profiles the backup has. */
    val nuvioProfile: Int = 0,
    val nuvioProfiles: List<Int> = listOf(1),
    /** Bring in the groups and channels hidden in Nuvio as well. */
    val showHiddenTv: Boolean = false,
    /** How many groups are being left out. */
    val hiddenTvGroups: Int = 0,
    /** The favourites last read from Nuvio, so ones changed in the launcher stand until they change there. */
    val nuvioFavouritesStamp: Int = 0,
    val nuvio: NuvioCopy = NuvioCopy(),
    /** Apps told by hand to have their logo over their banner, or not. */
    val bannerLogos: Map<String, Boolean> = emptyMap(),
    /** The same for posters, and whether every other poster has it too. */
    val posterLogos: Map<String, Boolean> = emptyMap(),
    val logosOnPosters: Boolean = false,
    /** The bottom bar, from left to right. */
    val dock: List<DockItem> = DockItem.START,
    /** Search rows switched off, by name. */
    val searchOff: Set<String> = emptySet(),
    /** The artwork sources already searched for every app. */
    val artSources: Int = 0,
    val leagues: Set<String> = setOf("soccer/eng.1", "soccer/uefa.champions", "racing/f1", "mma/ufc"),
    val hideScores: Boolean = false,
    /** Open an app on the first tap on the big screen too, instead of showing it in the hero first. */
    val welcomed: Boolean = false,
    /** The link patterns read from the installed Nuvio, after the version they belong to. */
    val nuvioLinks: String = "",
    val teams: List<Team> = emptyList(),
    val follows: List<Follow> = emptyList(),
    /** Subjects the MeeTube row takes videos from. */
    val videoTopics: Set<VideoTopic> = setOf(VideoTopic.TECH, VideoTopic.FOOTBALL, VideoTopic.FILM),
    /** Every carousel, in the order they're shown. */
    val rows: List<HomeRow> = HomeRow.START,
    val folders: List<Folder> = emptyList(),
    val hero: Set<HeroSource> = HeroSource.entries.toSet(),
    /** The page to the left of home, and what it gathers news from. */
    val newsOn: Boolean = true,
    val newsTopics: Set<NewsTopic> = NewsTopic.START,
    val newsSubjects: List<String> = emptyList(),
    val newsTeams: Boolean = true,
    val newsSites: List<NewsSite> = emptyList(),
    val newsHidden: Set<String> = emptySet(),
    /** How large an article's words are, against the usual size. */
    val newsText: Float = 1f,
    /** Seconds each thing stays in the hero; 0 keeps it still. */
    val heroSeconds: Int = 8,
) {
    val newsChoice get() = NewsChoice(newsTopics, (newsSubjects + if (newsTeams) teams.map { it.name } else emptyList()).distinct().take(12), newsSites, newsHidden)

    /** Nothing twice: two quick taps can add the same thing again, and a list can't draw two of one thing. */
    fun tidy() = copy(
        newsSubjects = newsSubjects.distinct(), newsSites = newsSites.distinctBy { it.url },
        rows = rows.distinctBy { it.id }.map { r -> r.copy(apps = r.apps.distinct(), widgets = r.widgets.distinctBy { it.id }, groups = r.groups.distinct(), order = r.order.distinct()) },
        folders = folders.distinctBy { it.id }.map { f -> f.copy(apps = f.apps.distinct(), lists = f.lists.distinctBy { it.url }) },
        dock = dock.distinctBy { it.id }, teams = teams.distinctBy { it.key }, follows = follows.distinctBy { it.id },
    )
}

/** What the last backup held, to show in Settings. */
@Serializable data class NuvioCopy(val savedAt: Long = 0, val profile: Int = 1, val groups: Int = 0, val names: Int = 0, val missing: Int = 0)

/** A YouTube channel whose new videos are shown. */
@Serializable data class Follow(val id: String, val name: String)

/** What the hero cycles through. */
enum class HeroSource(val label: String) {
    FAVOURITES("Favourite apps"), RECENT("Recently opened"), CONTINUE("Continue watching"),
    TEAMS("My teams' matches"), RELEASES("New on Nuvio"), VIDEOS("Videos on MeeTube"), MUSIC("MeeTube Music"), NEWS("News for you"),
}

class SettingsStore(private val context: Context) {
    private object K {
        val sgdb = stringPreferencesKey("steamgriddb_key")
        val gKey = stringPreferencesKey("google_key")
        val gCx = stringPreferencesKey("google_cx")
        val nuvio = stringPreferencesKey("nuvio_package")
        val meetube = stringPreferencesKey("meetube_package")
        val backup = stringPreferencesKey("nuvio_backup_uri")
        val stamp = intPreferencesKey("nuvio_backup_stamp")
        val profile = intPreferencesKey("nuvio_profile_picked")
        val profiles = stringPreferencesKey("nuvio_profiles")
        val showHidden = booleanPreferencesKey("show_hidden_tv")
        val hiddenGroups = intPreferencesKey("hidden_tv_groups")
        val favouritesStamp = intPreferencesKey("nuvio_favourites_stamp")
        val copy = stringPreferencesKey("nuvio_copy")
        val videoTopics = stringSetPreferencesKey("video_topics")
        val bannerLogos = stringPreferencesKey("banner_logos")
        val posterLogos = stringPreferencesKey("poster_logos")
        val logosOnPosters = booleanPreferencesKey("logos_on_posters")
        val dock = stringPreferencesKey("dock")
        val searchOff = stringSetPreferencesKey("search_off")
        val artSources = intPreferencesKey("art_sources")
        val leagues = stringSetPreferencesKey("leagues")
        val hideScores = booleanPreferencesKey("hide_scores")
        val welcomed = booleanPreferencesKey("welcomed")
        val links = stringPreferencesKey("nuvio_links")
        val teams = stringPreferencesKey("teams")
        val follows = stringPreferencesKey("follows")
        val rows = stringPreferencesKey("rows")
        val folders = stringPreferencesKey("folders")
        val hero = stringSetPreferencesKey("hero")
        val heroSeconds = intPreferencesKey("hero_seconds")
        val newsOn = booleanPreferencesKey("news")
        val newsTopics = stringSetPreferencesKey("news_topics")
        val newsSubjects = stringPreferencesKey("news_subjects")
        val newsTeams = booleanPreferencesKey("news_teams")
        val newsSites = stringPreferencesKey("news_sites")
        val newsHidden = stringSetPreferencesKey("news_hidden")
        val newsText = floatPreferencesKey("news_text")
    }

    val settings: Flow<LauncherSettings> = context.store.data.map(::read)

    private val json = Json { ignoreUnknownKeys = true }
    private inline fun <reified T> list(text: String?): List<T> =
        text?.let { runCatching { json.decodeFromString<List<T>>(it) }.getOrNull() }.orEmpty()

    suspend fun current(): LauncherSettings = settings.first()

    private fun read(p: Preferences): LauncherSettings {
        val d = LauncherSettings()
        return LauncherSettings(
            steamGridDbKey = p[K.sgdb] ?: d.steamGridDbKey,
            googleKey = p[K.gKey] ?: d.googleKey,
            googleCx = p[K.gCx] ?: d.googleCx,
            nuvioPackage = p[K.nuvio] ?: d.nuvioPackage,
            meeTubePackage = p[K.meetube] ?: d.meeTubePackage,
            nuvioBackupUri = p[K.backup] ?: d.nuvioBackupUri,
            nuvioBackupStamp = p[K.stamp] ?: d.nuvioBackupStamp,
            nuvioProfile = p[K.profile] ?: d.nuvioProfile,
            nuvioProfiles = list<Int>(p[K.profiles]).ifEmpty { d.nuvioProfiles },
            showHiddenTv = p[K.showHidden] ?: d.showHiddenTv,
            hiddenTvGroups = p[K.hiddenGroups] ?: d.hiddenTvGroups,
            nuvioFavouritesStamp = p[K.favouritesStamp] ?: 0,
            nuvio = p[K.copy]?.let { runCatching { json.decodeFromString<NuvioCopy>(it) }.getOrNull() } ?: d.nuvio,
            videoTopics = p[K.videoTopics]?.mapNotNull { name -> VideoTopic.entries.firstOrNull { it.name == name } }?.toSet() ?: d.videoTopics,
            bannerLogos = p[K.bannerLogos]?.let { runCatching { json.decodeFromString<Map<String, Boolean>>(it) }.getOrNull() }.orEmpty(),
            posterLogos = p[K.posterLogos]?.let { runCatching { json.decodeFromString<Map<String, Boolean>>(it) }.getOrNull() }.orEmpty(),
            logosOnPosters = p[K.logosOnPosters] ?: false,
            dock = list<DockItem>(p[K.dock]).ifEmpty { d.dock },
            searchOff = p[K.searchOff].orEmpty(),
            artSources = p[K.artSources] ?: 0,
            leagues = p[K.leagues] ?: d.leagues,
            hideScores = p[K.hideScores] ?: d.hideScores,
            welcomed = p[K.welcomed] ?: d.welcomed,
            nuvioLinks = p[K.links] ?: d.nuvioLinks,
            teams = list(p[K.teams]),
            follows = list(p[K.follows]),
            rows = HomeRow.complete(list(p[K.rows])),
            folders = list(p[K.folders]),
            hero = p[K.hero]?.mapNotNull { name -> HeroSource.entries.firstOrNull { it.name == name } }?.toSet()?.let { if (p[K.newsOn] == null) it + HeroSource.NEWS else it } ?: d.hero, // chosen before there was any news
            newsOn = p[K.newsOn] ?: d.newsOn,
            newsTopics = p[K.newsTopics]?.mapNotNull { name -> NewsTopic.entries.firstOrNull { it.name == name } }?.toSet() ?: d.newsTopics,
            newsSubjects = list(p[K.newsSubjects]),
            newsTeams = p[K.newsTeams] ?: d.newsTeams,
            newsSites = list(p[K.newsSites]),
            newsHidden = p[K.newsHidden].orEmpty(),
            newsText = p[K.newsText] ?: d.newsText,
            heroSeconds = p[K.heroSeconds] ?: d.heroSeconds,
        ).tidy()
    }

    suspend fun update(change: (LauncherSettings) -> LauncherSettings) {
        context.store.edit { p ->
            val s = change(read(p)).tidy()
            p[K.sgdb] = s.steamGridDbKey.trim()
            p[K.gKey] = s.googleKey.trim()
            p[K.gCx] = s.googleCx.trim()
            p[K.nuvio] = s.nuvioPackage
            p[K.meetube] = s.meeTubePackage
            p[K.backup] = s.nuvioBackupUri
            p[K.stamp] = s.nuvioBackupStamp
            p[K.videoTopics] = s.videoTopics.map { it.name }.toSet()
            p[K.bannerLogos] = json.encodeToString(s.bannerLogos)
            p[K.posterLogos] = json.encodeToString(s.posterLogos)
            p[K.logosOnPosters] = s.logosOnPosters
            p[K.dock] = json.encodeToString(s.dock)
            p[K.searchOff] = s.searchOff
            p[K.artSources] = s.artSources
            p[K.profile] = s.nuvioProfile
            p[K.profiles] = json.encodeToString(s.nuvioProfiles)
            p[K.showHidden] = s.showHiddenTv
            p[K.hiddenGroups] = s.hiddenTvGroups
            p[K.favouritesStamp] = s.nuvioFavouritesStamp
            p[K.copy] = json.encodeToString(s.nuvio)
            p[K.leagues] = s.leagues
            p[K.hideScores] = s.hideScores
            p[K.welcomed] = s.welcomed
            p[K.links] = s.nuvioLinks
            p[K.teams] = json.encodeToString(s.teams)
            p[K.follows] = json.encodeToString(s.follows)
            p[K.rows] = json.encodeToString(s.rows)
            p[K.folders] = json.encodeToString(s.folders)
            p[K.hero] = s.hero.map { it.name }.toSet()
            p[K.heroSeconds] = s.heroSeconds
            p[K.newsOn] = s.newsOn
            p[K.newsTopics] = s.newsTopics.map { it.name }.toSet()
            p[K.newsSubjects] = json.encodeToString(s.newsSubjects)
            p[K.newsTeams] = s.newsTeams
            p[K.newsSites] = json.encodeToString(s.newsSites)
            p[K.newsHidden] = s.newsHidden
            p[K.newsText] = s.newsText
        }
    }
}
