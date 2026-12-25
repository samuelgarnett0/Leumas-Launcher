package com.leumas.launcher.data.media

import android.util.Log
import com.leumas.launcher.data.art.TitleMatch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import retrofit2.http.GET
import retrofit2.http.Path
import java.io.IOException
import java.time.LocalDate
import java.time.OffsetDateTime

/** Cinemeta, the film and series catalogue Stremio add-on apps such as Nuvio share. Its ids open in Nuvio. */
interface CinemetaApi {
    @GET("catalog/{type}/year/genre={year}.json")
    suspend fun newest(@Path("type") type: String, @Path("year") year: Int): Catalogue

    @GET("catalog/{type}/top.json")
    suspend fun popular(@Path("type") type: String): Catalogue

    @GET("catalog/{type}/top/search={words}.json")
    suspend fun search(@Path("type") type: String, @Path("words") words: String): Catalogue
}

@Serializable data class Catalogue(val metas: List<Title> = emptyList())

/** One film or series. */
@Serializable
data class Title(
    val id: String, val type: String = "movie", val name: String = "", val poster: String? = null, val background: String? = null,
    val logo: String? = null, val releaseInfo: String? = null, val runtime: String? = null, val released: String? = null, val imdbRating: String? = null,
    val description: String? = null, val genres: List<String> = emptyList(), val genre: List<String> = emptyList(),
) {
    val kinds: List<String> get() = genres.ifEmpty { genre }
    /** "2021–2024"; a single year for one that ended the same year or is still going. */
    val years: String? get() = releaseInfo?.split('–', '-')?.filter { it.isNotBlank() }?.distinct()?.joinToString("–")?.ifBlank { null }
    val releasedAt: Long? get() = released?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }
}

class ReleasesRepository(private val api: CinemetaApi) {
    /** [fresh]: new titles; the others: what's most watched now, in order. */
    data class Shelves(val fresh: List<Title> = emptyList(), val shows: List<Title> = emptyList(), val films: List<Title> = emptyList())

    private val _shelves = MutableStateFlow(Shelves())
    val shelves: StateFlow<Shelves> = _shelves
    private var all = emptyList<Title>()
    private var films = emptyList<Title>()
    private var shows = emptyList<Title>()
    private var fetchedAt = 0L

    /**
     * Looks for new titles twice a day. [watched] (titles seen on this phone) only orders them:
     * it's compared here and never sent anywhere.
     */
    suspend fun refresh(wanted: Boolean, watched: List<String>, now: Long = System.currentTimeMillis()) {
        if (!wanted) {
            _shelves.value = Shelves()
            return
        }
        if (all.isEmpty() || now - fetchedAt > 12 * 3_600_000) {
            val year = LocalDate.now().year
            val found = coroutineScope {
                listOf("movie", "series").flatMap { type ->
                    listOf(async { quietly { api.popular(type).metas } }, async { quietly { api.newest(type, year).metas } })
                }.awaitAll()
            }
            if (found.any { it.isNotEmpty() }) {
                all = found.flatten().distinctBy { it.id }
                films = found[0]
                shows = found[2]
                fetchedAt = now
            }
        }
        _shelves.value = Shelves(pick(all, watched, now), shows.filter { it.poster != null }.take(20), films.filter { it.poster != null }.take(20))
    }

    private suspend fun quietly(ask: suspend () -> List<Title>): List<Title> = try {
        ask()
    } catch (e: IOException) {
        emptyList()
    } catch (e: HttpException) {
        Log.w("Releases", "Cinemeta answered ${e.code()}")
        emptyList()
    } catch (e: SerializationException) {
        Log.w("Releases", "Cinemeta sent an unexpected reply")
        emptyList()
    }

    companion object {
        private const val DAY = 86_400_000L

        /** Already out, in the last year, with a picture; nearest to what's been watched first, then newest. */
        fun pick(all: List<Title>, watched: List<String>, now: Long, limit: Int = 24): List<Title> {
            val seen = watched.map(TitleMatch::normalise).filter { it.length > 2 }
            fun isSeen(t: Title) = TitleMatch.normalise(t.name).let { n -> n.length > 2 && seen.any { it == n || it.startsWith("$n ") } }
            val taste = all.filter(::isSeen).flatMap { it.kinds }.groupingBy { it }.eachCount()
            val year = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneOffset.UTC).year.toString()
            return all.asSequence()
                .filter { it.id.startsWith("tt") && it.name.isNotBlank() && it.poster != null && !isSeen(it) }
                .filter { t -> t.releasedAt?.let { it <= now && it > now - 365 * DAY } ?: (t.releaseInfo?.startsWith(year) == true) }
                .sortedByDescending { t ->
                    val age = ((now - (t.releasedAt ?: (now - 120 * DAY))) / DAY).toDouble()
                    // A month newer is worth about as much as one watched title of the same kind.
                    t.kinds.sumOf { taste[it] ?: 0 }.coerceAtMost(4) - age / 30
                }.take(limit).toList()
        }
    }
}
