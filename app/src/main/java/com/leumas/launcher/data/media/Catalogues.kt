package com.leumas.launcher.data.media

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import retrofit2.http.GET
import retrofit2.http.Url
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** One list of films or series in an add-on: a genre, a streaming service, a festival… */
@Serializable data class CatalogueLink(val url: String, val name: String)

/** The add-on format Nuvio and Stremio share. */
interface AddonApi {
    @GET suspend fun manifest(@Url url: String): Manifest
    @GET suspend fun titles(@Url url: String): Catalogue
}

@Serializable data class Manifest(val name: String = "", val catalogs: List<ManifestCatalogue> = emptyList())
@Serializable data class ManifestCatalogue(val type: String = "", val id: String = "", val name: String? = null, val extra: List<ManifestExtra> = emptyList())
@Serializable data class ManifestExtra(val name: String = "", val isRequired: Boolean = false, val options: List<String?> = emptyList())

class CataloguesRepository(private val api: AddonApi) {
    private val cache = ConcurrentHashMap<String, Pair<Long, List<Title>>>()

    /** The titles in a list, kept for six hours; null when it can't be loaded and never was. */
    suspend fun titles(ref: CatalogueLink, now: Long = System.currentTimeMillis()): List<Title>? {
        val saved = cache[ref.url]
        if (saved != null && now - saved.first < 6 * 3_600_000) return saved.second
        val found = quietly { api.titles(ref.url).metas.filter { it.id.isNotBlank() && it.name.isNotBlank() } } ?: return saved?.second
        cache[ref.url] = now to found
        return found
    }

    /** The lists an add-on offers, from its link; null when the link isn't an add-on. */
    suspend fun addon(link: String): List<CatalogueLink>? {
        val manifest = manifestLink(link) ?: return null
        val base = manifest.removeSuffix("/manifest.json")
        val read = quietly { api.manifest(manifest) } ?: return null
        return read.catalogs.filter { it.type == "movie" || it.type == "series" }.mapNotNull { c ->
            val required = c.extra.filter { it.isRequired }
            val genre = required.singleOrNull()?.takeIf { it.name == "genre" }?.options?.firstOrNull { it != null }
            if (required.isNotEmpty() && genre == null) return@mapNotNull null // needs a search or a sign-in
            val kind = if (c.type == "series") "series" else "films"
            CatalogueLink("$base/catalog/${c.type}/${enc(c.id)}${genre?.let { "/genre=${enc(it)}" }.orEmpty()}.json", "${c.name ?: read.name} $kind")
        }.distinctBy { it.url }
    }

    private suspend fun <T> quietly(ask: suspend () -> T): T? = try {
        ask()
    } catch (e: IOException) {
        null
    } catch (e: HttpException) {
        null
    } catch (e: SerializationException) {
        null
    }

    companion object {
        private const val CINEMETA = "https://v3-cinemeta.strem.io"
        private val GENRES = listOf("Action", "Adventure", "Animation", "Comedy", "Crime", "Documentary", "Drama", "Family", "Fantasy", "Horror", "Mystery", "Romance", "Sci-Fi", "Thriller")

        /** Lists that need no add-on. */
        val BUILT_IN = listOf("series" to "series", "movie" to "films").flatMap { (type, kind) ->
            listOf(CatalogueLink("$CINEMETA/catalog/$type/top.json", "Popular $kind")) +
                GENRES.map { CatalogueLink("$CINEMETA/catalog/$type/top/genre=$it.json", "$it $kind") }
        }

        private fun enc(text: String) = android.net.Uri.encode(text)

        /** Add-on links come as https:// or stremio://, sometimes with /configure on the end. */
        fun manifestLink(link: String): String? {
            val web = link.trim().replace(Regex("^stremio://"), "https://")
            if (!web.startsWith("https://") && !web.startsWith("http://")) return null
            return web.substringBefore('?').trimEnd('/').removeSuffix("/configure").removeSuffix("/manifest.json") + "/manifest.json"
        }
    }
}
