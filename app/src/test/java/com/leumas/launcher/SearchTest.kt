package com.leumas.launcher

import androidx.test.core.app.ApplicationProvider
import com.leumas.launcher.data.art.AppStoreApi
import com.leumas.launcher.data.art.AppStoreApp
import com.leumas.launcher.data.art.AppStoreReply
import com.leumas.launcher.data.db.ChannelEntity
import com.leumas.launcher.data.media.Catalogue
import com.leumas.launcher.data.media.CinemetaApi
import com.leumas.launcher.data.media.MeeTubeConnector
import com.leumas.launcher.data.media.Title
import com.leumas.launcher.data.search.Found
import com.leumas.launcher.data.search.SearchRepository
import com.leumas.launcher.data.search.SearchSource
import com.leumas.launcher.data.search.SuggestApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class SearchTest {
    private val asked = ArrayList<String>()
    private var storeDown = false
    private val search by lazy {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        SearchRepository(
            context,
            object : SuggestApi {
                override suspend fun suggest(words: String, language: String, site: String?): JsonElement { asked += "google"; return Json.parseToJsonElement("""["$words",["$words","$words weather","$words news"],[],{"x":1}]""") }
            },
            object : AppStoreApi {
                override suspend fun search(term: String, country: String): AppStoreReply {
                    asked += "store"
                    if (storeDown) throw IOException("offline")
                    return AppStoreReply(listOf(AppStoreApp("Dune Buggy", "Maker", artworkUrl512 = "https://example.com/a/512x512bb.jpg")))
                }
            },
            object : CinemetaApi {
                override suspend fun newest(type: String, year: Int) = Catalogue()
                override suspend fun popular(type: String) = Catalogue()
                override suspend fun search(type: String, words: String): Catalogue { asked += type; return Catalogue(listOf(Title("tt-$type", type, "Dune"))) }
            },
            MeeTubeConnector(context),
        ) { listOf(ChannelEntity("k", "p", "Dune TV", null, "UK", null, 0)) }
    }

    private fun look(on: Set<SearchSource> = SearchSource.entries.toSet(), last: Found = Found()) = runBlocking { search.look("dune", on, null, last).toList() }

    @Test fun `every row fills, and the wait ends`() {
        val steps = look()
        assertTrue(steps.first().busy)
        val done = steps.last()
        assertFalse(done.busy)
        assertEquals(listOf("dune weather", "dune news"), done.google)
        assertEquals("https://example.com/a/256x256bb.png", done.store.single().icon)
        assertEquals(setOf("movie", "series"), done.titles.map { it.type }.toSet())
        assertEquals("Dune TV", done.channels.single().name)
    }

    @Test fun `one that's down leaves the rest alone`() {
        storeDown = true
        assertEquals(2, look().last().let { assertTrue(it.store.isEmpty()); it.titles.size })
    }

    @Test fun `a row switched off is never asked, and empties`() {
        val done = look(setOf(SearchSource.NUVIO), Found(google = listOf("old"))).last()
        assertEquals(setOf("movie", "series"), asked.toSet())
        assertTrue(done.google.isEmpty() && done.channels.isEmpty() && done.store.isEmpty())
    }

    @Test fun `exact names come first`() {
        fun t(name: String) = Title("tt$name", name = name)
        assertEquals(
            listOf("The Bear", "The Bear Hunt", "I Kill the Bear"),
            SearchRepository.ranked("the bear", listOf(t("I Kill the Bear"), t("The Bear Hunt")), listOf(t("The Bear"))).map { it.name },
        )
    }

    @Test fun `a strange reply gives no completions`() {
        listOf("{}", "[]", """["a"]""", """["a",{"b":1}]""", "null").forEach { assertTrue(SearchRepository.completions(Json.parseToJsonElement(it), "a").isEmpty()) }
    }
}
