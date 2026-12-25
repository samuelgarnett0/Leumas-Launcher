package com.leumas.launcher.data.live

import com.leumas.launcher.data.db.TvSourceEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** What the launcher takes from the backup file Nuvio + IPTV exports (Live TV settings > Backup). */
data class NuvioBackup(
    val sources: List<TvSourceEntity>,
    val favourites: List<String>,
    val recents: List<String>,
    val hiddenChannels: Set<String>,
    val hiddenGroups: Set<String>,
    /** Behind a PIN in Nuvio, so never on a home screen anyone can see. */
    val lockedGroups: Set<String>,
    /** Sources of a kind the launcher can't read (Stalker portals, add-on lists). */
    val skipped: Int,
    /** Teams and competitions followed in its Sports hub. */
    val teams: List<Team> = emptyList(),
    val leagues: Set<String> = emptySet(),
    /** The numbers of the profiles that keep choices of their own. */
    val profiles: List<Int> = listOf(1),
) {
    companion object {
        private val json = Json { isLenient = true; ignoreUnknownKeys = true }

        /**
         * Null when [text] isn't such a backup. Favourites and hidden groups are those of one [profile]: what a
         * child's profile hides says nothing about anyone else's. Groups behind a PIN stay out for everybody.
         */
        fun parse(text: String, profile: Int = 1): NuvioBackup? {
            val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
            val data = root["data"] as? JsonObject ?: root
            fun value(key: String): JsonElement? = (data[key] as? JsonObject)?.get("v")
            if (value("playlists") == null) return null

            fun nested(key: String): JsonArray? = (value(key) as? JsonPrimitive)?.contentOrNull
                ?.let { runCatching { json.parseToJsonElement(it) as? JsonArray }.getOrNull() }

            /** A list is stored as JSON text or as a set; every profile but the first has its own copy ("favorites_p2"). */
            fun copies(name: String) = data.keys.filter { it == name || it.matches(Regex(Regex.escape(name) + "_p\\d+")) }.sorted()
            fun strings(name: String, from: List<String> = listOf(if (profile > 1) "${name}_p$profile" else name)): List<String> = from
                .flatMap { key -> (value(key) as? JsonArray ?: nested(key)).orEmpty() }
                .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                .distinct()

            val guideUrl = nested("epg_sources").orEmpty()
                .mapNotNull { it as? JsonObject }
                .firstOrNull { it.text("enabled") != "false" }?.text("url").orEmpty()

            var skipped = 0
            val sources = nested("playlists").orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { p ->
                if (p.text("enabled") == "false" || p.text("importLive") == "false") return@mapNotNull null
                val m3u = p.text("url")
                val kind = p.text("sourceType").ifBlank { p.text("providerKind") }
                val server = if (kind == "m3u") "" else p.text("xtreamServer")
                if (kind == "stalker" || p["stalkerConfig"] is JsonObject || p.text("addonCatalog").isNotBlank() || (m3u.isBlank() && server.isBlank())) {
                    skipped++
                    return@mapNotNull null
                }
                TvSourceEntity(
                    id = p.text("id").ifBlank { return@mapNotNull null },
                    name = p.text("name").ifBlank { "Playlist" },
                    m3uUrl = m3u,
                    xtreamServer = server,
                    xtreamUser = p.text("xtreamUsername"),
                    xtreamPass = p.text("xtreamPassword"),
                    userAgent = p.text("userAgent").ifBlank { p.text("fallbackUserAgent") },
                    epgUrl = guideUrl,
                    backupServers = (p["xtreamBackupHosts"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.joinToString("\n"),
                    synced = true,
                )
            }
            // What each profile follows in Sports ("sports_mine", "sports_mine_p2"…).
            val follows = data.keys.filter { it.matches(Regex("sports_mine(_p\\d+)?")) }.sorted().mapNotNull { key ->
                (value(key) as? JsonPrimitive)?.contentOrNull?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
            }
            fun JsonObject.array(key: String) = (this[key] as? JsonArray).orEmpty()
            val teams = follows.flatMap { it.array("teams") }.mapNotNull { it as? JsonObject }.mapNotNull { t ->
                val league = t.text("l").takeIf { '/' in it && !it.startsWith("guide/") } ?: return@mapNotNull null
                Team(
                    league, t.text("id").ifBlank { return@mapNotNull null }, t.text("n"), t.text("a"),
                    t.text("c").toLongOrNull()?.let { (it and 0xFFFFFF or 0xFF000000).toInt() }, t.text("logo").ifBlank { null },
                )
            }.distinctBy { it.key }
            val leagues = follows.flatMap { it.array("pins") + it.array("leagues") }.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
            return NuvioBackup(
                teams = teams,
                leagues = leagues,
                sources = sources,
                favourites = strings("favorites").map(::baseKey).distinct(),
                recents = strings("recent").map(::baseKey).distinct(),
                hiddenChannels = strings("hidden_channels").toSet(),
                hiddenGroups = strings("hidden_groups").toSet(),
                lockedGroups = strings("locked_groups", copies("locked_groups")).toSet(),
                profiles = (listOf("favorites", "hidden_groups", "hidden_channels", "recent").flatMap(::copies)
                    .mapNotNull { Regex("_p(\\d+)$").find(it)?.groupValues?.get(1)?.toIntOrNull() } + 1).distinct().sorted(),
                skipped = skipped,
            )
        }

        /** A favourite saved from another group carries that group after a line break. */
        private fun baseKey(key: String) = key.substringBefore('\n')
        private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
    }
}
