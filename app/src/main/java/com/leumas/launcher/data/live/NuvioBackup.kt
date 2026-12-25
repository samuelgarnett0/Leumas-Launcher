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
    /** The groups, names, logos and order made in Nuvio. */
    val setup: TvSetup,
    /** Sources of a kind the launcher can't read (Stalker portals, add-on lists). */
    val skipped: Int,
    /** When it was exported. */
    val savedAt: Long = 0,
    /** Teams and competitions followed in its Sports hub. */
    val teams: List<Team> = emptyList(),
    val leagues: Set<String> = emptySet(),
    /** Whose arrangement this is, and the numbers of the profiles that keep choices of their own. */
    val profile: Int = 1,
    val profiles: List<Int> = listOf(1),
) {
    companion object {
        private val json = Json { isLenient = true; ignoreUnknownKeys = true }
        private val PROFILE = Regex("_p(\\d+)$")
        /** Kept for each profile; everything else is shared by all of them. */
        private val PERSONAL = listOf(
            "favorites", "recent", "custom_groups", "group_order", "channel_order", "channel_copies",
            "hidden_channels", "hidden_groups", "hidden_playlists", "favorite_groups", "own_order_lists",
        )

        /** Null when [text] isn't such a backup. [profile] 0 picks the profile with the most in its own groups. */
        fun parse(text: String, profile: Int = 0): NuvioBackup? {
            val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
            val data = root["data"] as? JsonObject ?: root
            fun value(key: String): JsonElement? = (data[key] as? JsonObject)?.get("v")
            if (value("playlists") == null) return null

            /** Lists and maps are stored as JSON text; sets as they are. */
            fun decoded(key: String): JsonElement? = when (val v = value(key)) {
                is JsonPrimitive -> v.contentOrNull?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() }
                else -> v
            }
            fun nested(key: String): JsonArray? = decoded(key) as? JsonArray

            // Profiles can be matched to share one arrangement, and a setting can be shared by all or made one's own.
            val matched = nested("profile_match_groups").orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                .map { g -> g.split(',').mapNotNull { it.trim().toIntOrNull() } }.filter { it.size > 1 }
            val rules = (decoded("settings_sharing_device_v1") as? JsonObject)?.get("policy") as? JsonObject
            val shared = (rules?.get("all") as? JsonArray).strings().toSet()
            val own = (rules?.get("individual") as? JsonArray).strings().toSet()
            /** Where a setting was moved to when its sharing was changed by hand. */
            fun moved(name: String, who: Int) = when {
                "live/$name@$who" in own -> "${name}_p$who"
                "live/$name" in shared -> "${name}_all"
                else -> null
            }?.takeIf { value(it) != null }
            fun keyFor(name: String, who: Int): String {
                moved(name, who)?.let { return it }
                val friends = matched.firstOrNull { who in it }
                val owner = if (name == "recent") who else friends?.min() ?: who
                val key = if (owner <= 1) name else "${name}_p$owner"
                // Until a profile is set up it sees the first one's.
                val ready = friends != null || (value("profile_seeded_p$who") as? JsonPrimitive)?.contentOrNull == "true"
                return if (value(key) == null && !ready) name else key
            }
            fun ownGroups(who: Int) = nested(keyFor("custom_groups", who)).orEmpty().mapNotNull { it as? JsonObject }
                .map { g -> OwnGroup(g.text("id"), g.text("name"), (g["keys"] as? JsonArray).strings()) }

            val profiles = (data.keys.filter { it.replace(PROFILE, "") in PERSONAL }.mapNotNull { PROFILE.find(it)?.groupValues?.get(1)?.toIntOrNull() } + 1).distinct().sorted()
            val who = profile.takeIf { it > 0 } ?: profiles.maxBy { n -> ownGroups(n).sumOf { it.keys.size } }

            fun strings(name: String) = nested(keyFor(name, who)).strings()
            fun lists(name: String) = (decoded(keyFor(name, who)) as? JsonObject).orEmpty().mapValues { (_, v) -> (v as? JsonArray).strings() }
            fun texts(name: String) = (decoded(moved(name, who) ?: name) as? JsonObject).orEmpty().mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap()
            fun text(name: String) = (value(moved(name, who) ?: name) as? JsonPrimitive)?.contentOrNull.orEmpty()

            val guideUrls = nested("epg_sources").orEmpty()
                .mapNotNull { it as? JsonObject }
                .filter { it.text("enabled") != "false" }.map { it.text("url") }.filter { it.isNotBlank() }.distinct().joinToString("\n")

            var skipped = 0
            var live = 0
            val sources = nested("playlists").orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { p ->
                if (p.text("enabled") == "false" || p.text("importLive") == "false") return@mapNotNull null
                live++
                if (p.text("sportsOnly") == "true") return@mapNotNull null // kept out of its channel list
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
                    epgUrl = guideUrls,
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
                favourites = strings("favorites").distinct(),
                recents = strings("recent").distinct(),
                savedAt = root.text("savedAt").toLongOrNull() ?: 0,
                profile = who,
                profiles = profiles,
                setup = TvSetup(
                    ownGroups = ownGroups(who),
                    groupNames = texts("group_names"),
                    groupOrder = strings("group_order"),
                    firstGroups = strings("favorite_groups").toSet(),
                    channelNames = texts("channel_names"),
                    channelLogos = texts("channel_logos"),
                    channelNumbers = texts("channel_numbers").mapNotNull { (k, v) -> v.toIntOrNull()?.let { k to it } }.toMap(),
                    channelOrder = lists("channel_order"),
                    copies = lists("channel_copies"),
                    guides = texts("epg_overrides").mapValues { (_, v) -> if (v.startsWith("__none__")) "" else v.substringAfter('\u0001', "") },
                    hiddenChannels = strings("hidden_channels").toSet(),
                    hiddenGroups = strings("hidden_groups").toSet(),
                    hiddenSources = strings("hidden_playlists").toSet(),
                    lockedGroups = if (text("parental_pin").length >= 4) nested("locked_groups").strings().toSet() else emptySet(),
                    handSorted = strings("own_order_lists").toSet(),
                    channelSort = text("channel_sort").ifBlank { "PLAYLIST" },
                    groupSort = text("group_sort").ifBlank { "custom" },
                    removals = NameCleaner.terms(text("name_removals")),
                    cleanNames = text("clean_channel_names") == "true",
                    cleanGroups = text("clean_group_names") == "true",
                    several = live > 1,
                ),
                skipped = skipped,
            )
        }

        private fun JsonArray?.strings(): List<String> = orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
    }
}
