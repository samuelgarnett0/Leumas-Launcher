package com.leumas.launcher.data.live

import java.io.BufferedReader

data class M3uEntry(val name: String, val tvgId: String?, val logo: String?, val group: String, val url: String, val number: Int? = null)
/** [groups] is the provider's own order, when it gives one. */
data class M3uPlaylist(val entries: List<M3uEntry>, val guideUrls: List<String> = emptyList(), val groups: List<String> = emptyList())

/** Reads live channels from an M3U playlist. Films and episodes in the same list are left out. */
object M3uParser {
    private val attribute = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")
    private val vodPath = Regex("""/(movie|series)/""", RegexOption.IGNORE_CASE)
    private val vodFile = Regex("""\.(mp4|mkv|avi|mov|m4v|wmv|flv|webm)(\?.*)?$""", RegexOption.IGNORE_CASE)

    fun parse(reader: BufferedReader): M3uPlaylist {
        val out = ArrayList<M3uEntry>()
        var guides = emptyList<String>()
        var info: String? = null
        var group: String? = null
        reader.lineSequence().forEach { raw ->
            val line = raw.trim().removePrefix("\uFEFF")
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    val attrs = attributes(line)
                    guides = (attrs["url-tvg"] ?: attrs["x-tvg-url"]).orEmpty().split(',').map { it.trim() }.filter { it.startsWith("http") }
                }
                line.startsWith("#EXTINF", ignoreCase = true) -> { info = line; group = null }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> group = line.substringAfter(':').trim()
                line.startsWith("#") -> Unit
                else -> {
                    info?.let { entry(it, group, line) }?.let { out += it }
                    info = null
                }
            }
        }
        return M3uPlaylist(out, guides)
    }

    private fun entry(info: String, group: String?, link: String): M3uEntry? {
        val url = link.substringBefore('|')
        if (vodPath.containsMatchIn(url) || vodFile.containsMatchIn(url)) return null
        val attrs = attributes(info)
        val name = displayName(info).ifBlank { attrs["tvg-name"].orEmpty() }.trim()
        if (name.isEmpty()) return null
        return M3uEntry(
            name = name,
            tvgId = attrs["tvg-id"]?.trim()?.ifEmpty { null },
            logo = attrs["tvg-logo"]?.trim()?.ifEmpty { null },
            group = (attrs["group-title"] ?: group).orEmpty().split(';').first().trim().ifEmpty { "Uncategorized" },
            url = url,
            number = (attrs["tvg-chno"] ?: attrs["channel-number"] ?: attrs["tvg-num"])?.trim()?.toIntOrNull(),
        )
    }

    private fun attributes(line: String): Map<String, String> =
        attribute.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }

    /** The text after the first comma that isn't inside quotes. */
    private fun displayName(line: String): String {
        var quoted = false
        line.forEachIndexed { i, c ->
            if (c == '"') quoted = !quoted else if (c == ',' && !quoted) return line.substring(i + 1).trim()
        }
        return ""
    }
}

/** Gives channels the same keys Nuvio + IPTV does, which its channel links depend on. */
class ChannelKeys {
    private val used = HashSet<String>()
    fun next(sourceId: String, tvgId: String?, name: String): String {
        val base = "$sourceId|${tvgId ?: ""}|$name"
        var key = base
        var n = 2
        while (!used.add(key)) key = "$base#${n++}"
        return key
    }
}
