package com.leumas.launcher.data.art

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

/** https://www.steamgriddb.com/api/v2 */
interface SteamGridDbApi {
    @GET("search/autocomplete/{term}")
    suspend fun search(@Header("Authorization") auth: String, @Path("term") term: String): SgdbReply<List<SgdbGame>>

    @GET("grids/game/{id}")
    suspend fun grids(
        @Header("Authorization") auth: String, @Path("id") id: Long,
        @Query("dimensions") dimensions: String = "600x900,660x930",
        @Query("types") types: String = "static", @Query("nsfw") nsfw: String = "false", @Query("humor") humor: String = "false",
    ): SgdbReply<List<SgdbImage>>

    @GET("heroes/game/{id}")
    suspend fun heroes(
        @Header("Authorization") auth: String, @Path("id") id: Long,
        @Query("dimensions") dimensions: String = "1920x620,3840x1240,1600x650",
        @Query("types") types: String = "static", @Query("nsfw") nsfw: String = "false", @Query("humor") humor: String = "false",
    ): SgdbReply<List<SgdbImage>>

    @GET("logos/game/{id}")
    suspend fun logos(
        @Header("Authorization") auth: String, @Path("id") id: Long,
        @Query("types") types: String = "static", @Query("nsfw") nsfw: String = "false", @Query("humor") humor: String = "false",
    ): SgdbReply<List<SgdbImage>>
}

@Serializable data class SgdbReply<T>(val success: Boolean = false, val data: T? = null)
@Serializable data class SgdbGame(val id: Long, val name: String, val verified: Boolean = false)

@Serializable
data class SgdbImage(
    val id: Long,
    val score: Int = 0,
    val upvotes: Int = 0,
    val downvotes: Int = 0,
    val style: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val language: String? = null,
    val url: String,
    val thumb: String? = null,
)

/** Wikidata ties a Google Play package name to an exact entity, so brand logos can't be mixed up. */
interface WikidataApi {
    @GET("w/api.php?action=query&list=search&format=json&srlimit=1")
    suspend fun search(@Query("srsearch") query: String): WikiSearchReply

    @GET("w/api.php?action=wbgetclaims&format=json")
    suspend fun claims(@Query("entity") entity: String): WikiClaimsReply
}

@Serializable data class WikiSearchReply(val query: WikiSearch? = null)
@Serializable data class WikiSearch(val search: List<WikiHit> = emptyList())
@Serializable data class WikiHit(val title: String)
@Serializable data class WikiClaimsReply(val claims: Map<String, List<JsonObject>> = emptyMap())

interface CommonsApi {
    @GET("w/api.php?action=query&format=json&formatversion=2&prop=imageinfo&iiprop=url%7Csize%7Cmime")
    suspend fun files(@Query("titles") titles: String, @Query("iiurlwidth") width: Int = 1200): CommonsReply

    @GET("w/api.php?action=query&format=json&formatversion=2&generator=search&gsrnamespace=6&prop=imageinfo&iiprop=url%7Csize%7Cmime")
    suspend fun search(
        @Query("gsrsearch") query: String, @Query("gsrlimit") limit: Int = 20, @Query("iiurlwidth") width: Int = 1200,
    ): CommonsReply
}

@Serializable data class CommonsReply(val query: CommonsPages? = null)
@Serializable data class CommonsPages(val pages: List<CommonsPage> = emptyList())
@Serializable data class CommonsPage(val title: String = "", val index: Int = 0, val imageinfo: List<CommonsImage> = emptyList())

@Serializable
data class CommonsImage(
    val url: String = "", val width: Int = 0, val height: Int = 0, val mime: String = "",
    @SerialName("thumburl") val thumbUrl: String? = null,
    @SerialName("thumbwidth") val thumbWidth: Int = 0,
    @SerialName("thumbheight") val thumbHeight: Int = 0,
)

interface GoogleImagesApi {
    @GET("customsearch/v1?searchType=image&num=10&safe=active")
    suspend fun search(
        @Query("key") key: String, @Query("cx") cx: String, @Query("q") query: String, @Query("imgSize") size: String = "xlarge",
    ): GoogleReply
}

@Serializable data class GoogleReply(val items: List<GoogleItem> = emptyList())
@Serializable data class GoogleItem(val link: String, val mime: String = "", val image: GoogleImage = GoogleImage())
@Serializable data class GoogleImage(val width: Int = 0, val height: Int = 0, val thumbnailLink: String? = null)

/** Apple's public search API: the publisher's own store artwork for everyday apps. No key needed. */
interface AppStoreApi {
    @GET("search?entity=software&limit=8")
    suspend fun search(@Query("term") term: String, @Query("country") country: String): AppStoreReply
}

@Serializable data class AppStoreReply(val results: List<AppStoreApp> = emptyList())

@Serializable
data class AppStoreApp(
    val trackName: String = "",
    val sellerName: String = "",
    val artworkUrl512: String? = null,
    val bundleId: String = "",
    val screenshotUrls: List<String> = emptyList(),
    val ipadScreenshotUrls: List<String> = emptyList(),
)

/** Steam's store search: finds the Steam version of a game, whose library art needs no key. */
interface SteamStoreApi {
    @GET("api/storesearch/?l=en")
    suspend fun search(@Query("term") term: String, @Query("cc") country: String): SteamReply
}

@Serializable data class SteamReply(val items: List<SteamItem> = emptyList())
@Serializable data class SteamItem(val id: Long, val name: String, val type: String = "app")
