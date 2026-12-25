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
    /** Hidden and PIN-locked groups: neither may show on a home screen anyone can see. */
    val privateGroups: Set<String>,
    /** Sources of a kind the launcher can't read (Stalker portals, add-on lists). */
    val skipped: Int,
) {
    companion object {
        private val json = Json { isLenient = true; ignoreUnknownKeys = true }

        /** Null when [text] isn't such a backup. */
        fun parse(text: String): NuvioBackup? {
            val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
            val data = root["data"] as? JsonObject ?: root
            fun value(key: String): JsonElement? = (data[key] as? JsonObject)?.get("v")
            if (value("playlists") == null) return null

            fun nested(key: String): JsonArray? = (value(key) as? JsonPrimitive)?.contentOrNull
                ?.let { runCatching { json.parseToJsonElement(it) as? JsonArray }.getOrNull() }

            /** A list is stored as JSON text or as a set; each profile may have its own copy ("favorites_p2"). */
            fun strings(name: String): List<String> = data.keys
                .filter { it == name || it.matches(Regex(Regex.escape(name) + "_p\\d+")) }.sorted()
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
                val server = p.text("xtreamServer")
                if (p.text("sourceType") == "stalker" || p.text("addonCatalog").isNotBlank() || (m3u.isBlank() && server.isBlank())) {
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
                    synced = true,
                )
            }
            return NuvioBackup(
                sources = sources,
                favourites = strings("favorites").map(::baseKey).distinct(),
                recents = strings("recent").map(::baseKey).distinct(),
                hiddenChannels = strings("hidden_channels").toSet(),
                privateGroups = (strings("hidden_groups") + strings("locked_groups")).toSet(),
                skipped = skipped,
            )
        }

        /** A favourite saved from another group carries that group after a line break. */
        private fun baseKey(key: String) = key.substringBefore('\n')
        private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
    }
}
