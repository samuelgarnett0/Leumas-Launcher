package com.leumas.launcher.data.search

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.leumas.launcher.data.apps.seamless
import com.leumas.launcher.data.art.AppStoreApi
import com.leumas.launcher.data.art.Pace
import com.leumas.launcher.data.art.TitleMatch
import com.leumas.launcher.data.db.ChannelEntity
import com.leumas.launcher.data.media.CinemetaApi
import com.leumas.launcher.data.media.MeeTubeConnector
import com.leumas.launcher.data.media.MeeTubeItem
import com.leumas.launcher.data.media.Title
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import retrofit2.HttpException
import retrofit2.http.GET
import retrofit2.http.Query
import java.io.IOException
import java.util.Locale

/** The rows a search can show besides the phone's own apps, in order. Each can be switched off. */
enum class SearchSource(val label: String) {
    GOOGLE("Google"), STORE("Play Store"), NUVIO("Films and series in Nuvio"), TV("Live TV and matches"), MEETUBE("MeeTube"),
}

/** An app that isn't on the phone. */
data class StoreApp(val name: String, val maker: String, val icon: String?)

/** What has come back so far. Each part stays until its replacement arrives, so rows don't blink while typing. */
data class Found(
    val google: List<String> = emptyList(),
    val store: List<StoreApp> = emptyList(),
    val titles: List<Title> = emptyList(),
    val channels: List<ChannelEntity> = emptyList(),
    val videoWords: List<String> = emptyList(),
    val songs: List<MeeTubeItem> = emptyList(),
    /** Still waiting for some of it. */
    val busy: Boolean = false,
)

/** Google's completions, the same ones browsers show in their address bars. [site] "yt" gives YouTube's. */
interface SuggestApi {
    @GET("complete/search?client=firefox&ie=utf-8&oe=utf-8")
    suspend fun suggest(@Query("q") words: String, @Query("hl") language: String, @Query("ds") site: String? = null): JsonElement
}

/** Asks everything at once for what's being typed, and opens the full search in the app it belongs to. */
class SearchRepository(
    private val context: Context,
    private val suggest: SuggestApi,
    private val store: AppStoreApi,
    private val titles: CinemetaApi,
    private val meeTube: MeeTubeConnector,
    private val channels: suspend (String) -> List<ChannelEntity>,
) {
    /** Apple allows about 20 searches a minute. */
    private val storePace = Pace(3_100)

    /** Starts from [last]. Each source waits a moment first, so only a pause in typing is sent; a new word cancels the old one. */
    fun look(words: String, on: Set<SearchSource>, meeTubePackage: String?, last: Found): Flow<Found> = channelFlow<(Found) -> Found> {
        val language = Locale.getDefault().language
        coroutineScope {
            fun <T> ask(source: SearchSource, wait: Long, none: T, keep: Found.(T) -> Found, get: suspend () -> T) {
                if (source !in on) { trySend { it.keep(none) }; return }
                launch {
                    delay(wait)
                    val got = quietly(source, get) ?: none
                    send { it.keep(got) }
                }
            }
            ask(SearchSource.TV, 80, emptyList(), { copy(channels = it) }) { channels(words) }
            ask(SearchSource.GOOGLE, 180, emptyList(), { copy(google = it) }) { completions(suggest.suggest(words, language), words) }
            ask(SearchSource.NUVIO, 350, emptyList(), { copy(titles = it) }) { films(words) }
            ask(SearchSource.STORE, 600, emptyList(), { copy(store = it) }) { apps(words) }
            val tube = SearchSource.MEETUBE
            if (meeTubePackage == null) send { it.copy(videoWords = emptyList(), songs = emptyList()) } else {
                ask(tube, 180, emptyList(), { copy(videoWords = it) }) { completions(suggest.suggest(words, language, "yt"), words) }
                ask(tube, 600, emptyList(), { copy(songs = it) }) { meeTube.search(meeTubePackage, words) }
            }
        }
        send { it.copy(busy = false) }
    }.scan(last.copy(busy = true)) { soFar, change -> change(soFar) }

    private suspend fun films(words: String): List<Title> = coroutineScope {
        val films = async { titles.search("movie", words).metas }
        val series = async { titles.search("series", words).metas }
        ranked(words, films.await(), series.await())
    }

    private suspend fun apps(words: String): List<StoreApp> {
        storePace.await()
        return try {
            store.search(words, Locale.getDefault().country.ifBlank { "GB" }.lowercase()).results
                .map { StoreApp(it.trackName, it.sellerName, it.artworkUrl512?.replaceAfterLast('/', "256x256bb.png")) }
        } catch (e: HttpException) {
            if (e.code() == 403 || e.code() == 429) storePace.tooMany()
            throw e
        }
    }

    private suspend fun <T> quietly(source: SearchSource, get: suspend () -> T): T? = try {
        get()
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        null
    } catch (e: HttpException) {
        Log.w(TAG, "$source answered ${e.code()}")
        null
    } catch (e: SerializationException) {
        Log.w(TAG, "$source sent an unexpected reply")
        null
    }

    // ---- full searches, in the apps themselves

    fun openGoogle(words: String): Boolean = start(
        Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, words).setPackage("com.google.android.googlequicksearchbox"),
    ) || start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(words))))

    fun openStore(words: String): Boolean = start(
        Intent(Intent.ACTION_VIEW, Uri.parse("market://search?c=apps&q=" + Uri.encode(words))).setPackage("com.android.vending"),
    ) || start(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?c=apps&q=" + Uri.encode(words))))

    private fun start(intent: Intent) = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), context.seamless()) }.isSuccess

    companion object {
        private const val TAG = "Search"

        /** ["typed", ["completion", …], …], without the words already typed. */
        fun completions(reply: JsonElement, words: String): List<String> = ((reply as? JsonArray)?.getOrNull(1) as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
            .filter { it.isNotBlank() && !it.equals(words.trim(), ignoreCase = true) }.distinct().take(8)

        /** Films and series together: exact names first, then names that start with the words, then in the order they came. */
        fun ranked(words: String, films: List<Title>, series: List<Title>): List<Title> {
            val wanted = TitleMatch.normalise(words)
            val mixed = (0 until maxOf(films.size, series.size)).flatMap { listOfNotNull(films.getOrNull(it), series.getOrNull(it)) }
            return mixed.filter { it.id.isNotBlank() && it.name.isNotBlank() }.distinctBy { it.id }.sortedBy {
                val name = TitleMatch.normalise(it.name)
                when { name == wanted -> 0; name.startsWith(wanted) -> 1; else -> 2 }
            }.take(20)
        }
    }
}
