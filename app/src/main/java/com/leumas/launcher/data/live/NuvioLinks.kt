package com.leumas.launcher.data.live

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.leumas.launcher.data.apps.seamless
import com.leumas.launcher.data.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.zip.ZipFile

/**
 * How one build of Nuvio writes the links to places inside itself. The id goes on the end of each.
 * A null one isn't supported by that build.
 */
data class LinkPatterns(val channel: String? = null, val game: String? = null, val sports: String? = null, val title: String? = null) {
    val hasLive get() = channel != null || game != null || sports != null

    fun encode() = listOf(channel, game, sports, title).joinToString("\n") { it.orEmpty() }

    companion object {
        fun decode(text: String): LinkPatterns = text.split('\n').map { it.ifBlank { null } }
            .let { LinkPatterns(it.getOrNull(0), it.getOrNull(1), it.getOrNull(2), it.getOrNull(3)) }

        /** Every Nuvio build opens a film or series this way. */
        private const val TITLE = "nuvio://meta?type="

        /** Nuvio + IPTV Mobile (homelessbrian/NuvioPlusIPTV-Mobile). */
        val PHONE = LinkPatterns("nuvio://livetv/channel?key=", "nuvio://livetv/sports?event=", "nuvio://livetv/sports", TITLE)
        /** Nuvio + IPTV for TVs (homelessbrian/NuvioPlusIPTV). */
        val TV = LinkPatterns("nuvio://livetv/channel/", "nuvio://livetv/game/", "nuvio://livetv", TITLE)
        val PLAIN = LinkPatterns(title = TITLE)

        /** What to use for a known app before (or without) reading it. */
        fun known(pkg: String) = when {
            pkg.startsWith("com.nuvio.livetv.mobile") -> PHONE
            pkg.startsWith("com.nuvio.livetv") || pkg == "com.nuvio.appdebug" -> TV
            else -> PLAIN
        }

        private val LIVE = Regex("live|iptv|channel|sport|match|game|event|fixture")
        private val WEB = setOf("http", "https", "file", "content", "ws", "wss", "rtsp", "rtmp", "udp", "rtp", "android-app", "market", "stremio", "infuse")

        /** Works out the patterns from the links written in an app's own code. */
        fun from(links: Collection<String>): LinkPatterns {
            val own = links.filter { it.substringBefore("://").lowercase() !in WEB }.sortedBy { it.length }
            val live = own.filter { LIVE.containsMatchIn(it.lowercase()) && "auth" !in it && "external-player" !in it }
            fun ending(vararg words: String) = words.firstNotNullOfOrNull { word ->
                live.firstOrNull { link ->
                    val l = link.lowercase()
                    (l.endsWith("=") || l.endsWith("/")) && word in l.substringAfter("://") && !l.endsWith("://$word/")
                }
            }
            return LinkPatterns(
                channel = ending("channel", "station"),
                game = ending("event=", "game", "match", "fixture"),
                sports = live.firstOrNull { it.lowercase().trimEnd('/').endsWith("/sports") } ?: live.firstOrNull { it.lowercase().endsWith("://sports") }
                    ?: live.firstOrNull { it.lowercase() == "nuvio://livetv" },
                title = own.firstOrNull { it.lowercase().endsWith("meta?type=") },
            )
        }
    }
}

/** Finds the Nuvio + IPTV app on this phone and opens exact places inside it. */
class NuvioLinks(private val context: Context, private val settings: SettingsStore) {
    private val _patterns = MutableStateFlow(LinkPatterns())
    /** The links the app in use understands. */
    val patterns: StateFlow<LinkPatterns> = _patterns

    /** The installed app to use: the user's choice, else the first known one with live TV. */
    fun packageFor(chosen: String): String? {
        val pm = context.packageManager
        fun has(pkg: String) = pkg.isNotBlank() && runCatching { pm.getApplicationInfo(pkg, 0).enabled }.getOrDefault(false)
        return chosen.takeIf(::has) ?: KNOWN.firstOrNull(::has) ?: handlers().firstOrNull()
    }

    /** Any app that opens nuvio:// links, so a renamed version is found too. */
    fun handlers(): List<String> = context.packageManager
        .queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("nuvio://livetv/sports")), 0)
        .map { it.activityInfo.packageName }.distinct()

    /**
     * Matches the links to the build that's installed, by reading the ones written in the app itself.
     * Done once per version of it, so an update that changes them is followed.
     */
    suspend fun match(pkg: String?) = withContext(Dispatchers.IO) {
        if (pkg == null) {
            _patterns.value = LinkPatterns()
            return@withContext
        }
        val known = LinkPatterns.known(pkg)
        val info = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.getOrNull()
        val version = "$pkg@${info?.lastUpdateTime}"
        val saved = settings.current().nuvioLinks
        if (saved.substringBefore('\n') == version) {
            _patterns.value = LinkPatterns.decode(saved.substringAfter('\n'))
            return@withContext
        }
        val app = info?.applicationInfo
        val read = try {
            LinkPatterns.from(listOfNotNull(app?.sourceDir, *app?.splitSourceDirs.orEmpty()).flatMap(::linksIn))
        } catch (e: IOException) {
            Log.w("NuvioLinks", "Couldn't read $pkg", e)
            null
        }
        _patterns.value = LinkPatterns(
            read?.channel ?: known.channel, read?.game ?: known.game, read?.sports ?: known.sports, read?.title ?: known.title,
        )
        if (read != null) settings.update { it.copy(nuvioLinks = version + "\n" + _patterns.value.encode()) }
    }

    fun channel(key: String): String? = _patterns.value.channel?.let { it + Uri.encode(key) }
    fun game(id: String): String? = _patterns.value.game?.let { it + Uri.encode(id) } ?: sports()
    fun sports(): String? = _patterns.value.sports
    fun title(type: String, id: String): String? = _patterns.value.title?.let { it + Uri.encode(type) + "&id=" + Uri.encode(id) }

    /** Goes to [link] inside the app. When it's already running, the place simply appears. */
    fun open(pkg: String, link: String): Boolean = runCatching {
        context.startActivity(straightTo(pkg, link) ?: Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), context.seamless(still = true))
    }.isSuccess

    /**
     * The phone app takes links on a see-through page that then opens the app itself. Handing the link
     * to the app directly, the way that page does, saves the detour.
     */
    private fun straightTo(pkg: String, link: String): Intent? {
        val pm = context.packageManager
        runCatching { pm.getActivityInfo(ComponentName(pkg, "com.nuvio.app.LinkActivity"), 0) }.getOrNull() ?: return null
        return pm.getLaunchIntentForPackage(pkg)?.putExtra("link", link)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

    companion object {
        /** Versions with live TV first; plain Nuvio last. */
        val KNOWN = listOf(
            "com.nuvio.livetv.mobile", "com.nuvio.livetv.mobile.debug", "com.nuvio.livetv.mobile.test",
            "app.onetube.mobile", "com.nuvio.media", "com.nuvio.iptv", "com.nuvio.iptv.debug", "com.nuvio.livetv", "com.nuvio.livetv.test", "com.nuvio.appdebug",
            "com.nuviodebug.com", "com.nuvio.app",
        )

        /** Every "scheme://…" text in an app's code. */
        fun linksIn(apk: String): Set<String> = ZipFile(apk).use { zip ->
            zip.entries().asSequence().filter { it.name.startsWith("classes") && it.name.endsWith(".dex") }
                .flatMapTo(LinkedHashSet()) { entry -> links(zip.getInputStream(entry).use { it.readBytes() }) }
        }

        private fun links(code: ByteArray): List<String> {
            val out = ArrayList<String>()
            var i = 1
            while (i < code.size - 3) {
                if (code[i] != ':'.code.toByte() || code[i + 1] != '/'.code.toByte() || code[i + 2] != '/'.code.toByte()) { i++; continue }
                var from = i
                while (from > 0 && code[from - 1].toInt().toChar().let { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '+' || it == '.' }) from--
                var to = i + 3
                while (to < code.size && code[to] in 33..126) to++
                // Texts end in a zero in this format; anything else is a link inside a longer sentence.
                if (from < i && to - from in 6..160 && (to == code.size || code[to] == 0.toByte())) out += String(code, from, to - from, Charsets.US_ASCII)
                i = to
            }
            // The first letter of a text can be mistaken for its length, which is stored just before it.
            return out.flatMap { link ->
                val at = link.indexOf("nuvio")
                if (at == 1) listOf(link.drop(1)) else listOf(link)
            }
        }
    }
}
