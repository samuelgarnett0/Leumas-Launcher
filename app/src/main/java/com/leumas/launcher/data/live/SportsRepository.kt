package com.leumas.launcher.data.live

import android.util.Log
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
import java.time.OffsetDateTime

/** ESPN's public scoreboard, the same feed (and so the same game ids) Nuvio + IPTV's Sports hub uses. */
interface ScoreboardApi {
    @GET("apis/site/v2/sports/{league}/scoreboard")
    suspend fun scoreboard(@Path("league", encoded = true) league: String): Scoreboard
}

@Serializable data class Scoreboard(val events: List<EspnEvent> = emptyList())

@Serializable
data class EspnEvent(
    val id: String, val date: String = "", val endDate: String? = null, val name: String = "", val shortName: String = "",
    val status: EspnStatus = EspnStatus(), val competitions: List<EspnCompetition> = emptyList(),
)

@Serializable data class EspnStatus(val type: EspnStatusType = EspnStatusType())
@Serializable data class EspnStatusType(val state: String = "pre", val shortDetail: String = "", val completed: Boolean = false)
@Serializable data class EspnCompetition(val competitors: List<EspnCompetitor> = emptyList(), val venue: EspnVenue? = null)
@Serializable data class EspnVenue(val fullName: String? = null)
@Serializable data class EspnCompetitor(val homeAway: String = "", val score: String? = null, val team: EspnTeam? = null)

@Serializable
data class EspnTeam(
    val displayName: String = "", val shortDisplayName: String? = null, val abbreviation: String? = null,
    val color: String? = null, val alternateColor: String? = null, val logo: String? = null,
)

data class League(val id: String, val name: String, val homeFirst: Boolean = true)

/** League ids are the fork's own, since they're part of its game links. */
val LEAGUES = listOf(
    League("soccer/eng.1", "Premier League"), League("soccer/eng.2", "Championship"),
    League("soccer/eng.fa", "FA Cup"), League("soccer/eng.league_cup", "Carabao Cup"),
    League("soccer/sco.1", "Scottish Premiership"), League("soccer/eng.w.1", "Women's Super League"),
    League("soccer/uefa.champions", "Champions League"), League("soccer/uefa.europa", "Europa League"),
    League("soccer/esp.1", "LaLiga"), League("soccer/ita.1", "Serie A"), League("soccer/ger.1", "Bundesliga"),
    League("soccer/fra.1", "Ligue 1"), League("soccer/usa.1", "MLS"), League("soccer/fifa.world", "World Cup"),
    League("racing/f1", "Formula 1"), League("mma/ufc", "UFC"),
    League("rugby/180659", "Six Nations"), League("rugby/289234", "Rugby Test Matches"),
    League("football/nfl", "NFL", homeFirst = false), League("basketball/nba", "NBA", homeFirst = false),
    League("hockey/nhl", "NHL", homeFirst = false), League("baseball/mlb", "MLB", homeFirst = false),
    League("golf/pga", "PGA Tour"), League("tennis/atp", "ATP Tour"), League("tennis/wta", "WTA Tour"),
)

enum class GameState { UPCOMING, LIVE, FINISHED }

data class TeamSide(val name: String, val short: String, val logo: String?, val color: Int?, val score: String?)

data class Fixture(
    val espnId: String, val league: League, val title: String, val venue: String?, val start: Long,
    val state: GameState, val status: String, val first: TeamSide?, val second: TeamSide?,
) {
    /** The id the fork gives this game. */
    val nuvioId: String get() = "espn:${league.id}:$espnId"
}

class SportsRepository(private val api: ScoreboardApi) {
    private val _games = MutableStateFlow<List<Fixture>>(emptyList())
    val games: StateFlow<List<Fixture>> = _games
    private var last = emptyMap<String, List<Fixture>>()

    /** Live games first, then the next to start, then today's results. A league that fails keeps its last answer. */
    suspend fun refresh(leagueIds: Set<String>, now: Long = System.currentTimeMillis()) {
        val wanted = LEAGUES.filter { it.id in leagueIds }
        last = coroutineScope {
            wanted.map { league ->
                async {
                    val games = try {
                        api.scoreboard(league.id).events.mapNotNull { it.toFixture(league) }
                    } catch (e: IOException) {
                        null
                    } catch (e: HttpException) {
                        Log.w("Sports", "${league.id} answered ${e.code()}")
                        null
                    } catch (e: SerializationException) {
                        Log.w("Sports", "${league.id} sent an unexpected reply")
                        null
                    }
                    league.id to (games ?: last[league.id].orEmpty())
                }
            }.awaitAll().toMap()
        }
        _games.value = arrange(last.values.flatten(), now)
    }

    companion object {
        private const val DAY = 24 * 3_600_000L

        fun arrange(games: List<Fixture>, now: Long): List<Fixture> = games
            .filter { it.state == GameState.LIVE || (it.start > now - DAY && it.start < now + 7 * DAY) }
            .sortedWith(
                compareBy<Fixture> { when (it.state) { GameState.LIVE -> 0; GameState.UPCOMING -> 1; GameState.FINISHED -> 2 } }
                    .thenBy { if (it.state == GameState.FINISHED) -it.start else it.start },
            ).take(24)

        fun EspnEvent.toFixture(league: League): Fixture? {
            val start = parseDate(date) ?: return null
            val competition = competitions.firstOrNull()
            val sides = competition?.competitors.orEmpty().filter { it.team != null }.takeIf { it.size == 2 }
            val state = when (status.type.state) { "in" -> GameState.LIVE; "post" -> GameState.FINISHED; else -> GameState.UPCOMING }
            val home = sides?.firstOrNull { it.homeAway == "home" } ?: sides?.first()
            val away = sides?.firstOrNull { it !== home }
            val ordered = if (league.homeFirst) listOf(home, away) else listOf(away, home)
            fun side(c: EspnCompetitor?): TeamSide? = c?.team?.let { t ->
                TeamSide(
                    name = t.shortDisplayName ?: t.displayName, short = t.abbreviation ?: t.displayName.take(3).uppercase(),
                    logo = t.logo, color = parseColor(t.color), score = c.score.takeIf { state != GameState.UPCOMING },
                )
            }
            val a = side(ordered[0])
            val b = side(ordered[1])
            return Fixture(
                espnId = id, league = league,
                title = if (a != null && b != null) "${a.name} ${if (league.homeFirst) "v" else "at"} ${b.name}" else name.ifBlank { shortName },
                venue = competition?.venue?.fullName, start = start, state = state, status = status.type.shortDetail, first = a, second = b,
            )
        }

        private fun parseDate(raw: String): Long? = runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrNull()
        private fun parseColor(hex: String?): Int? = hex?.removePrefix("#")?.toIntOrNull(16)?.let { it or 0xFF000000.toInt() }
    }
}
