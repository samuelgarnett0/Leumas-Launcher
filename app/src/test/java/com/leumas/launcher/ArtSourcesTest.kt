package com.leumas.launcher

import android.graphics.Bitmap
import android.graphics.Color
import com.leumas.launcher.data.art.ArtMaker
import com.leumas.launcher.data.art.BrandLogos
import com.leumas.launcher.data.art.PlayStore
import com.leumas.launcher.data.db.ArtSlot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtSourcesTest {
    @get:Rule val temp = TemporaryFolder()

    // ---- Google Play

    private fun picture(w: Int, h: Int, link: String) = """[null,2,[$h,$w],[null,null,"$link"]]"""
    private fun page(data: String) = "<script>AF_initDataCallback({key: 'ds:1', hash: '1', data:[null,[]], sideChannel: {}});</script>" +
        "<script nonce=\"x\">AF_initDataCallback({key: 'ds:5', hash: '9', data:$data, sideChannel: {}});</script>"

    @Test fun `a Play page gives its banner first, then screenshots by shape`() {
        val app = MutableList(97) { "null" }
        app[0] = "[\"Claude\"]"
        app[78] = "[[${picture(1080, 1920, "https://play-lh.googleusercontent.com/tall")},${picture(1920, 1080, "https://play-lh.googleusercontent.com/wide")}]]"
        app[96] = "[${picture(1024, 500, "https://play-lh.googleusercontent.com/banner")}]"
        val found = PlayStore.parse(page("[null,[null,null,[${app.joinToString(",")}]]]"))
        assertEquals(listOf("banner=s1024" to ArtSlot.HERO, "tall=s1920" to ArtSlot.GRID, "wide=s1920" to ArtSlot.HERO), found.map { it.url.substringAfterLast('/') to it.slot })
    }

    @Test fun `a page that has changed or isn't there gives nothing`() {
        listOf("", "<html>Not found</html>", page("[null,[null,null,[1,2]]]"), page("[nonsense")).forEach { assertTrue(PlayStore.parse(it).isEmpty()) }
    }

    // ---- logo libraries

    private val lists = mapOf(
        "logos.json" to """[{"name":"Claude","files":["claude-icon.svg","claude.svg"]},{"name":"Claude Code","files":["claude-code.svg"]},{"name":"Clerk","files":["clerk.svg"]}]""",
        "simple-icons.json" to """[{"title":"Claude","hex":"D97757"},{"title":"C++","hex":"00599C"},{"title":".NET","hex":"512BD4"}]""",
        "metadata.json" to """{"claude-ai":{"aliases":["claude"],"colors":{"dark":"claude-ai-dark"}},"plex":{"aliases":[]}}""",
    )
    private val asked = ArrayList<String>()
    private fun library(online: () -> Boolean = { true }) = BrandLogos(temp.root) { url ->
        asked += url
        if (!online()) throw IOException("offline")
        val file = url.substringAfterLast('/')
        lists[file]?.toByteArray() ?: if (file == "claude-text.png") ByteArray(1) else null
    }

    @Test fun `logos are found by name, wordmarks first`() = runBlocking {
        val found = library().find(listOf("Claude"), 0.95)
        assertEquals(
            listOf("claude-text.png", "claude.svg", "claude-icon.svg", "claude.svg", "claude-ai.png", "claude-ai-dark.png"),
            found.map { it.url.substringAfterLast('/') },
        )
        assertEquals(Color.parseColor("#D97757"), found.first { it.source == "Simple Icons" }.color)
        assertEquals(listOf("cplusplus", "dotnet", "beatsbydre"), listOf("C++", ".NET", "Beats by Dre").map(BrandLogos::simpleSlug))
    }

    @Test fun `the lists are kept, so later searches work offline`() = runBlocking {
        library().find(listOf("Claude"), 0.95)
        asked.clear()
        assertTrue(library().find(listOf("Plex"), 0.95).any { it.source == "Dashboard Icons" })
        assertFalse(asked.any { it.endsWith(".json") })
    }

    @Test fun `a list missed while offline is asked for again`() = runBlocking {
        var online = false
        val logos = library { online }
        assertTrue(runCatching { logos.find(listOf("Clerk"), 0.95) }.getOrDefault(emptyList()).isEmpty())
        online = true
        assertTrue(logos.find(listOf("Clerk"), 0.95).isNotEmpty())
    }

    // ---- drawing

    private val square = """<?xml version="1.0"?><svg viewBox="0 0 20 10" fill="currentColor"><path d="M0 0h10v10H0z"/></svg>""".toByteArray()

    @Test fun `an SVG is drawn at size, keeps its shape and can be coloured`() {
        val b = ArtMaker.read(square, 400, Color.RED)!!
        assertEquals(400 to 200, b.width to b.height)
        assertEquals(Color.RED, b.getPixel(100, 100))
        assertEquals(0, Color.alpha(b.getPixel(300, 100)))
        ArtMaker.look(b).let { assertTrue(it.clear && it.single) }
        assertNull(ArtMaker.read("<html>no</html>".toByteArray()))
        assertNull(ArtMaker.read("<svg><broken".toByteArray()))
        assertNull(ArtMaker.read(ByteArray(0)))
    }

    @Test fun `black lettering turns white and the colours stay`() {
        val logo = ArtMaker.read("""<svg viewBox="0 0 30 10"><path fill="#D97757" d="M0 0h10v10H0z"/><path d="M12 0h10v10H12z"/></svg>""".toByteArray(), 300)!!
        assertTrue(ArtMaker.look(logo).let { it.clear && !it.single && it.ink > 0.4 })
        val lifted = ArtMaker.lift(logo)
        assertEquals(listOf(Color.parseColor("#D97757"), Color.WHITE, 0), listOf(50, 170, 290).map { lifted.getPixel(it, 50) }.map { if (Color.alpha(it) == 0) 0 else it })
    }

    @Test fun `every design has the right shape, with or without a symbol`() {
        val icon = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        for (symbol in listOf(ArtMaker.read(square), null)) for (color in listOf(Color.BLACK, Color.WHITE, Color.RED)) for (style in ArtMaker.Style.entries) {
            val brand = ArtMaker.Brand(symbol, icon, color)
            assertEquals(1000 to 1500, ArtMaker.draw(brand, ArtSlot.GRID, style).let { it.width to it.height })
            assertEquals(1920 to 1080, ArtMaker.draw(brand, ArtSlot.HERO, style).let { it.width to it.height })
        }
        assertTrue(ArtMaker.nameLogo(ArtMaker.Brand(null, icon, Color.RED), "Claude", null, true).let { it.width > it.height })
    }
}
