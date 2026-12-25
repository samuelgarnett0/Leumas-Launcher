package com.leumas.launcher.data.art

import android.graphics.Color
import com.leumas.launcher.data.db.ArtSlot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File
import java.io.IOException

/** A logo from one of the free libraries. [wordmark] ones spell the name out; the others are only a symbol. */
data class BrandLogo(val url: String, val source: String, val wordmark: Boolean, val color: Int? = null, val single: Boolean = false)

/**
 * Free, open libraries of brand logos, all on GitHub and none needing a key: SVG Logos, Simple Icons,
 * Dashboard Icons, and Lobe Icons for AI apps. Their lists of names are kept on the phone and
 * refreshed every fortnight, so a search costs only the pictures it shows.
 */
class BrandLogos(private val folder: File, private val get: suspend (String) -> ByteArray?) {
    private class Entry(val names: List<String>, val logos: List<BrandLogo>)

    private val lock = Mutex()
    private var lists: List<Entry>? = null

    /** The logos whose name matches at least [needed] of the way, closest first. */
    suspend fun find(names: List<String>, needed: Double): List<BrandLogo> = coroutineScope {
        val lobe = names.take(2).map { slug(it) }.distinct().filter { it.length > 1 }.map { async { lobe(it) } }
        val listed = entries().mapNotNull { e ->
            val score = names.maxOf { n -> e.names.maxOf { TitleMatch.score(n, it) } }
            if (score >= needed) score to e else null
        }.sortedByDescending { it.first }.take(8).flatMap { it.second.logos }
        (lobe.awaitAll().flatten() + listed).distinctBy { it.url }.sortedBy { !it.wordmark }
    }

    /** It publishes no list, so its file names are tried directly. */
    private suspend fun lobe(slug: String): List<BrandLogo> = coroutineScope {
        listOf("$slug-text" to true, "$slug-color" to false, slug to false).map { (file, wordmark) ->
            async { BrandLogo("$RAW/lobehub/lobe-icons/master/packages/static-png/dark/$file.png", "Lobe Icons", wordmark).takeIf { get(it.url) != null } }
        }.awaitAll().filterNotNull()
    }

    private suspend fun entries(): List<Entry> = lock.withLock {
        lists ?: coroutineScope {
            listOf(
                async { list("svg-logos", "$RAW/gilbarbara/logos/main/logos.json", ::svgLogos) },
                async { list("simple-icons", "$RAW/simple-icons/simple-icons/develop/data/simple-icons.json", ::simpleIcons) },
                async { list("dashboard-icons", "$RAW/homarr-labs/dashboard-icons/main/metadata.json", ::dashboardIcons) },
            ).awaitAll()
        }.let { all -> all.filterNotNull().flatten().also { if (all.none { l -> l == null }) lists = it } }
    }

    private suspend fun list(name: String, url: String, read: (JsonElement) -> List<Entry>): List<Entry>? {
        val file = File(folder, "$name.json")
        val old = System.currentTimeMillis() - file.lastModified() > FORTNIGHT
        if (!file.exists() || old) {
            val bytes = try { get(url) } catch (e: CancellationException) { throw e } catch (_: IOException) { null }
            if (bytes != null) { folder.mkdirs(); file.writeBytes(bytes) } else if (!file.exists()) return null
        }
        return try {
            read(Json.parseToJsonElement(file.readText()))
        } catch (_: IllegalArgumentException) { // cut short, or in a new shape
            file.delete()
            null
        }
    }

    private fun svgLogos(root: JsonElement) = (root as JsonArray).mapNotNull { it as? JsonObject }.map { o ->
        val files = (o["files"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        Entry(listOf(o.text("name")), files.map { BrandLogo("$RAW/gilbarbara/logos/main/logos/$it", "SVG Logos", wordmark = files.size > 1 && "-icon" !in it) })
    }

    private fun simpleIcons(root: JsonElement) = (root as JsonArray).mapNotNull { it as? JsonObject }.map { o ->
        val title = o.text("title")
        val also = ((o["aliases"] as? JsonObject)?.get("aka") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        val color = runCatching { Color.parseColor("#" + o.text("hex")) }.getOrNull()
        Entry(listOf(title) + also, listOf(BrandLogo("$RAW/simple-icons/simple-icons/develop/icons/${o.text("slug").ifEmpty { simpleSlug(title) }}.svg", "Simple Icons", wordmark = false, color, single = true)))
    }

    private fun dashboardIcons(root: JsonElement) = (root as JsonObject).entries.map { (key, value) ->
        val o = value as? JsonObject
        val also = (o?.get("aliases") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        // Named after the background they're for in some entries and after their own colour in others: offer both.
        val versions = (o?.get("colors") as? JsonObject).orEmpty().values.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        Entry(listOf(key.replace('-', ' ')) + also.map { it.replace('-', ' ') }, (listOf(key) + versions).distinct().map { BrandLogo("$RAW/homarr-labs/dashboard-icons/main/png/$it.png", "Dashboard Icons", wordmark = false) })
    }

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

    companion object {
        private const val RAW = "https://raw.githubusercontent.com"
        private const val FORTNIGHT = 14L * 24 * 3_600_000
        fun slug(name: String) = TitleMatch.normalise(name).replace("+", "plus").filter { it.isLetterOrDigit() }
        fun simpleSlug(title: String) = java.text.Normalizer.normalize(title.lowercase().replace("+", "plus").replace(".", "dot").replace("&", "and").replace("đ", "d").replace("ı", "i").replace("ß", "ss").replace("ø", "o").replace("ł", "l"), java.text.Normalizer.Form.NFD)
            .filter { it in 'a'..'z' || it in '0'..'9' }
    }
}
