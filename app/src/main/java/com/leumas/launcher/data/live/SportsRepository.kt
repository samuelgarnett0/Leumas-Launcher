package com.leumas.launcher.data.live

import android.util.Log
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import retrofit2.HttpException
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.IOException
import java.time.OffsetDateTime

/** ESPN's public scoreboard, the same feed (and so the same game ids) Nuvio + IPTV's Sports hub uses. */
interface ScoreboardApi {
    @GET("apis/site/v2/sports/{league}/scoreboard")
    suspend fun scoreboard(@Path("league", encoded = true) league: String): Scoreboard

    /** A team's own fixtures. For football, "soccer/all" with fixture=true covers every competition. */
    @GET("apis/site/v2/sports/{league}/teams/{team}/schedule")
    suspend fun schedule(@Path("league", encoded = true) league: String, @Path("team") team: String, @Query("fixture") upcoming: Boolean? = null): Scoreboard

    @GET("apis/site/v2/sports/{league}/teams?limit=1000")
    suspend fun teams(@Path("league", encoded = true) league: String): TeamsReply
}

@Serializable data class TeamsReply(val sports: List<TeamsSport> = emptyList())
@Serializable data class TeamsSport(val leagues: List<TeamsLeague> = emptyList())
@Serializable data class TeamsLeague(val teams: List<TeamsRow> = emptyList())
@Serializable data class TeamsRow(val team: EspnTeam)
@Serializable data class EspnLeague(val slug: String = "", val name: String = "")
@Serializable data class EspnLogo(val href: String = "")

@Serializable data class Scoreboard(val events: List<EspnEvent> = emptyList())

@Serializable
data class EspnEvent(
    val id: String, val date: String = "", val endDate: String? = null, val name: String = "", val shortName: String = "",
    val status: EspnStatus = EspnStatus(), val competitions: List<EspnCompetition> = emptyList(),
    /** Only in football schedules: which competition this one is in. */
    val league: EspnLeague? = null,
)

@Serializable data class EspnStatus(val type: EspnStatusType = EspnStatusType())
@Serializable data class EspnStatusType(val state: String = "pre", val shortDetail: String = "", val completed: Boolean = false)
@Serializable data class EspnCompetition(val competitors: List<EspnCompetitor> = emptyList(), val venue: EspnVenue? = null, val status: EspnStatus? = null)
@Serializable data class EspnVenue(val fullName: String? = null)
@Serializable data class EspnCompetitor(val homeAway: String = "", val score: JsonElement? = null, val team: EspnTeam? = null) {
    /** A plain text on scoreboards, an object in schedules. */
    val points: String? get() = when (val s = score) {
        is JsonPrimitive -> s.contentOrNull
        is JsonObject -> (s["displayValue"] as? JsonPrimitive)?.contentOrNull
        else -> null
    }
}

@Serializable
data class EspnTeam(
    val id: String = "", val displayName: String = "", val shortDisplayName: String? = null, val abbreviation: String? = null,
    val color: String? = null, val alternateColor: String? = null, val logo: String? = null,
    val logos: List<EspnLogo> = emptyList(),
)

data class League(val id: String, val name: String, val homeFirst: Boolean = true) {
    /** Racing, fights, golf and tennis are between people, not teams. */
    val hasTeams get() = id.substringBefore('/') !in setOf("racing", "mma", "golf", "tennis")
}

/** League ids are Nuvio + IPTV's own, since they're part of its game links. */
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

data class TeamSide(val name: String, val short: String, val logo: String?, val color: Int?, val score: String?, val id: String = "")

data class Fixture(
    val espnId: String, val league: League, val title: String, val venue: String?, val start: Long,
    val state: GameState, val status: String, val first: TeamSide?, val second: TeamSide?,
) {
    /** The id Nuvio + IPTV gives this game. */
    val nuvioId: String get() = "espn:${league.id}:$espnId"

    fun has(teams: Set<String>): Boolean {
        val family = if (league.id.startsWith("soccer/")) "soccer" else league.id
        return listOfNotNull(first, second).any { "$family:${it.id}" in teams }
    }
}

class SportsRepository(private val api: ScoreboardApi) {
    private val _games = MutableStateFlow<List<Fixture>>(emptyList())
    val games: StateFlow<List<Fixture>> = _games
    private var last = emptyMap<String, List<Fixture>>()

    /** Live games first, then the next to start, then today's results. A league that fails keeps its last answer. */
    suspend fun refresh(leagueIds: Set<String>, teams: List<Team> = emptyList(), now: Long = System.currentTimeMillis()) {
        val fixtures = coroutineScope { teams.map { async { fixtures(it, now) } }.awaitAll() }.flatten()
        // A team playing around now needs its competition's scoreboard too, for the live score.
        val playing = fixtures.filter { it.start < now + 6 * 3_600_000 }.map { it.league }
        val wanted = (LEAGUES.filter { it.id in leagueIds } + playing).distinctBy { it.id }
        last = coroutineScope {
            wanted.map { league ->
                async {
                    val games = quietly(league.id) { api.scoreboard(league.id).events.mapNotNull { it.toFixture(league) } }
                    league.id to (games ?: last[league.id].orEmpty())
                }
            }.awaitAll().toMap()
        }
        val mine = teams.map { it.key }.toSet()
        val leagues = LEAGUES.map { it.id }.filter { it in leagueIds }.toSet()
        // The scoreboard's copy of a match comes first: it has the score.
        val all = (last.values.flatten().filter { it.league.id in leagues || it.has(mine) } + fixtures).distinctBy { it.nuvioId }
        val colours = teams.associate { it.key to it.color } + teamLists.values.flatten().associate { it.key to it.color }
        _games.value = arrange(all, now, mine).map { it.coloured(colours) }
    }

    private val schedules = HashMap<String, Pair<Long, List<Fixture>>>()
    private val teamLists = java.util.concurrent.ConcurrentHashMap<String, List<Team>>()

    /** The next few matches of one team, looked up again every few hours. */
    private suspend fun fixtures(team: Team, now: Long): List<Fixture> {
        val saved = synchronized(schedules) { schedules[team.key] }
        if (saved != null && now - saved.first < 4 * 3_600_000) return saved.second.filter { it.start > now - 4 * 3_600_000 }
        val football = team.family == "soccer"
        val found = quietly("${team.league} schedule") {
            api.schedule(if (football) "soccer/all" else team.league, team.id, true.takeIf { football }).events
        } ?: return saved?.second.orEmpty()
        val next = found.mapNotNull { event ->
            val slug = event.league?.slug?.takeIf { it.isNotBlank() }?.let { "soccer/$it" } ?: team.league
            val league = LEAGUES.firstOrNull { it.id == slug } ?: League(slug, event.league?.name.orEmpty().ifBlank { "Sport" }, homeFirst = football || team.league.startsWith("rugby/"))
            event.toFixture(league)
        }.filter { it.state != GameState.FINISHED && it.start > now - 4 * 3_600_000 }.sortedBy { it.start }.take(3)
        // Schedules leave out team colours; the competition's team list has them.
        next.map { it.league.id }.distinct().forEach { teams(it) }
        synchronized(schedules) { schedules[team.key] = now to next }
        return next
    }

    /** Every team of a competition, for the picker. */
    suspend fun teams(league: String): List<Team> = teamLists[league] ?: quietly("$league teams") {
        api.teams(league).sports.flatMap { it.leagues }.flatMap { it.teams }.map { (t) ->
            Team(league, t.id, t.displayName, t.abbreviation.orEmpty(), parseColor(t.color), t.logo ?: t.logos.firstOrNull()?.href)
        }
    }.orEmpty().also { if (it.isNotEmpty()) teamLists[league] = it }

    private fun Fixture.coloured(colours: Map<String, Int?>): Fixture {
        val family = if (league.id.startsWith("soccer/")) "soccer" else league.id
        fun TeamSide.fill() = if (color == null) copy(color = colours["$family:$id"]) else this
        return copy(first = first?.fill(), second = second?.fill())
    }

    private suspend fun <T> quietly(what: String, ask: suspend () -> T): T? = try {
        ask()
    } catch (e: IOException) {
        null
    } catch (e: HttpException) {
        Log.w("Sports", "$what answered ${e.code()}")
        null
    } catch (e: SerializationException) {
        Log.w("Sports", "$what sent an unexpected reply")
        null
    }

    companion object {
        private const val DAY = 24 * 3_600_000L

        /** [mine]: teams whose matches come first, however far off they are. */
        fun arrange(games: List<Fixture>, now: Long, mine: Set<String> = emptySet()): List<Fixture> = games
            .filter { it.state == GameState.LIVE || (it.start > now - DAY && (it.start < now + 7 * DAY || it.has(mine))) }
            .sortedWith(
                compareByDescending<Fixture> { it.state != GameState.FINISHED && it.has(mine) }.thenBy { when (it.state) { GameState.LIVE -> 0; GameState.UPCOMING -> 1; GameState.FINISHED -> 2 } }
                    .thenBy { if (it.state == GameState.FINISHED) -it.start else it.start },
            ).take(24)

        fun EspnEvent.toFixture(league: League): Fixture? {
            val start = parseDate(date) ?: return null
            val competition = competitions.firstOrNull()
            val sides = competition?.competitors.orEmpty().filter { it.team != null }.takeIf { it.size == 2 }
            val status = competition?.status ?: status
            val state = when (status.type.state) { "in" -> GameState.LIVE; "post" -> GameState.FINISHED; else -> GameState.UPCOMING }
            val home = sides?.firstOrNull { it.homeAway == "home" } ?: sides?.first()
            val away = sides?.firstOrNull { it !== home }
            val ordered = if (league.homeFirst) listOf(home, away) else listOf(away, home)
            fun side(c: EspnCompetitor?): TeamSide? = c?.team?.let { t ->
                TeamSide(
                    name = t.shortDisplayName ?: t.displayName, short = t.abbreviation ?: t.displayName.take(3).uppercase(),
                    logo = t.logo ?: t.logos.firstOrNull()?.href, color = parseColor(t.color),
                    score = c.points.takeIf { state != GameState.UPCOMING }, id = t.id,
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
