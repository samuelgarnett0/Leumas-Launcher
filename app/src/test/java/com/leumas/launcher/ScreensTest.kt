package com.leumas.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.leumas.launcher.data.art.ArtMaker
import com.leumas.launcher.data.settings.DockAction
import androidx.compose.ui.test.assertCountEquals
import com.leumas.launcher.data.settings.CardShape
import com.leumas.launcher.data.settings.DockItem
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.data.media.MeeTubeConnector
import com.leumas.launcher.ui.HomeActions
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.Overlay
import com.leumas.launcher.ui.Posture
import com.leumas.launcher.ui.drawer.DrawerScreen
import com.leumas.launcher.ui.home.HomeScreen
import com.leumas.launcher.ui.sorter.SortDecision
import com.leumas.launcher.ui.sorter.SorterContent
import com.leumas.launcher.ui.theme.LeumasTheme
import coil3.ImageLoader
import coil3.SingletonImageLoader
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.performScrollTo
import coil3.imageDecoderEnabled
import com.leumas.launcher.data.settings.CardNames
import com.leumas.launcher.data.settings.Folder
import com.leumas.launcher.data.settings.HomeRow
import com.leumas.launcher.data.settings.RowKind
import com.leumas.launcher.icons.AppIconFetcher
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The Z Fold 8: 2448x1848 inside, 1248x1972 outside. Pictures land in app/build/screens. */
private const val INNER = "w932dp-h704dp-land-420dpi"
private const val INNER_TALL = "w704dp-h932dp-port-420dpi"
private const val COVER = "w475dp-h751dp-port-420dpi"

@RunWith(RobolectricTestRunner::class)
@Config(application = LauncherApp::class)
class ScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val opened = ArrayList<HomeItem>()
    private val selected = ArrayList<HomeItem>()
    private val steps = ArrayList<Int>()
    private val actions = object : HomeActions {
        override fun select(item: HomeItem) { selected += item }
        override fun open(item: HomeItem) { opened += item }
        override fun menu(app: HomeItem.App) = Unit
        override fun step(by: Int) { steps += by }
        override fun show(overlay: Overlay) = Unit
        override fun openSports() = Unit
        override fun openMeeTube(shortcut: MeeTubeConnector.Shortcut) = Unit
    }

    /** Stand-in cover art, so half the cards show the "real poster" path. */
    private fun art(i: Int): String? {
        if (i % 2 == 1) return null
        val file = File.createTempFile("art", ".png")
        val bitmap = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888)
        val colours = intArrayOf(0xFF1B2A6B.toInt(), 0xFFB04A7A.toInt(), 0xFFFFB36B.toInt())
        Canvas(bitmap).drawRect(0f, 0f, 600f, 900f, Paint().apply { shader = LinearGradient(0f, 0f, 300f + 60 * i, 900f, colours, null, Shader.TileMode.CLAMP) })
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file.path
    }

    /** Robolectric's ImageDecoder can't read files; BitmapFactory can. */
    @Before fun imageLoader() = SingletonImageLoader.setUnsafe(
        ImageLoader.Builder(compose.activity).components { add(AppIconFetcher.IconKeyer) }.imageDecoderEnabled(false).build(),
    )

    private fun show(state: HomeState, content: @Composable () -> Unit) = compose.setContent {
        LeumasTheme {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Box(Modifier.fillMaxSize().background(Color.Black)) { content() }
            }
        }
    }

    /** This very moment, mid-movement. */
    private fun still(name: String): Bitmap {
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(compose.activity.window, bitmap, { assertEquals(PixelCopy.SUCCESS, it) }, Handler(Looper.getMainLooper()))
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
        File("build/screens/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    private fun shoot(name: String) {
        repeat(12) { // pictures load on other threads
            compose.waitForIdle()
            Thread.sleep(60)
            compose.mainClock.advanceTimeBy(300)
        }
        compose.waitForIdle()
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        val window = compose.activity.window
        val bitmap = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(window, bitmap, { assertEquals(PixelCopy.SUCCESS, it) }, Handler(Looper.getMainLooper()))
        compose.waitForIdle()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun home(name: String, unfolded: Boolean, select: (HomeState) -> HomeItem? = { it.selected }) {
        val state = Samples.home(Samples.apps(sorted = true, art = ::art)).let { it.copy(selected = select(it)) }
        show(state) { HomeScreen(state, Posture(unfolded), actions, emptyFlow(), true) }
        compose.onNodeWithContentDescription("Home").assertIsDisplayed()
        shoot(name)
        compose.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Continue"))).performScrollToIndex(3)
        shoot("$name-rows")
        compose.onNode(hasScrollToIndexAction() and hasAnyDescendant(hasText("Sport"))).performScrollToIndex(7)
        shoot("$name-more")
    }

    @Test @Config(qualifiers = INNER) fun `home unfolded`() {
        home("home-unfolded", true)
        compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(0)
        compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasContentDescription("Courier Rush"))
        compose.onNodeWithContentDescription("Courier Rush").performClick()
        assertEquals("Courier Rush", opened.single().title)
    }

    private fun dock(width: Float, height: Float, screen: Pair<Float, Float>) {
        fun tab(name: String) = compose.onNodeWithContentDescription(name).getUnclippedBoundsInRoot()
        assertEquals(width, (tab("More").right - tab("Home").left).value + 8, 1f)
        assertEquals(height, (tab("Home").bottom - tab("Home").top).value, 1f)
        assertEquals(screen.second - 14, tab("Home").bottom.value, 1f)
        assertEquals(screen.first / 2, (tab("More").right + tab("Home").left).value / 2, 1f)
    }

    @Test @Config(qualifiers = COVER) fun `the dock shrinks as you scroll, and can be slid along`() {
        val shown = ArrayList<Any>()
        val recording = object : HomeActions by actions { override fun show(overlay: com.leumas.launcher.ui.Overlay) { shown += overlay } }
        show(Samples.home()) { HomeScreen(Samples.home(), Posture(false), recording, emptyFlow(), true) }
        val cover = 475f to 751f
        dock(400f, 64f, cover)
        val page = compose.onAllNodes(hasScrollToIndexAction()).onFirst()
        page.performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.3f) }
        compose.waitForIdle(); dock(359f, 48f, cover)
        page.performTouchInput { swipeDown(startY = height * 0.4f, endY = height * 0.6f) }
        compose.waitForIdle(); dock(400f, 64f, cover)
        compose.onNodeWithContentDescription("Home").performTouchInput { swipe(center, center + androidx.compose.ui.geometry.Offset(width * 2f, 0f), 300) }
        compose.waitForIdle()
        assertEquals(listOf<Any>(com.leumas.launcher.ui.Overlay.Drawer()), shown)
    }

    @Test @Config(qualifiers = INNER) fun `held wide, the dock is at the bottom too`() {
        show(Samples.home()) { HomeScreen(Samples.home(), Posture(true), actions, emptyFlow(), true) }
        dock(400f, 64f, 932f to 704f)
    }

    @Test @Config(qualifiers = COVER) fun `a bar of your own`() {
        val home = Samples.home(Samples.apps(sorted = true, art = ::art))
        val maps = home.apps.first { it.title == "Maps" }
        val state = home.copy(settings = home.settings.copy(dock = listOf(
            DockItem(DockAction.APP, maps.packageName), DockItem(DockAction.GAMING, icon = "Rocket"), DockItem(DockAction.SEARCH, name = "Find"),
            DockItem(DockAction.SUBSCRIPTIONS), DockItem(DockAction.APP, "gone.app", id = "x"), DockItem(DockAction.APP, maps.packageName, icon = "Compass", name = "Go", id = "y"),
            DockItem(DockAction.SPORTS), DockItem(DockAction.MORE),
        )))
        val shown = ArrayList<Any>()
        val recording = object : HomeActions by actions { override fun show(overlay: com.leumas.launcher.ui.Overlay) { shown += overlay } }
        show(state) { HomeScreen(state, Posture(false), recording, emptyFlow(), true) }
        shoot("dock-custom")
        compose.onNodeWithContentDescription("Go").performClick(); assertEquals("Maps", opened.last().title)
        compose.onNodeWithContentDescription("Gaming").performClick()
        compose.onNodeWithContentDescription("Find").performClick()
        compose.onNodeWithContentDescription("Choose app").performClick()
        compose.onNodeWithContentDescription("Sports").performTouchInput { longClick() }
        assertEquals(
            listOf(com.leumas.launcher.ui.Overlay.Drawer(com.leumas.launcher.data.db.Category.GAMING), com.leumas.launcher.ui.Overlay.Search, com.leumas.launcher.ui.Overlay.Dock, com.leumas.launcher.ui.Overlay.Dock),
            shown,
        )
    }

    /** White lettering on nothing, as brand logos come. */
    private fun logo(): String {
        val bitmap = Bitmap.createBitmap(600, 200, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawText("BRAND", 20f, 160f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 170f; isFakeBoldText = true })
        return File.createTempFile("logo", ".png").also { f -> f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }.path
    }

    private val news by lazy {
        listOf("Pixel 11 gets a surprise camera upgrade in its holiday update" to "9to5Google", "Storm closes northern railways as heavy rain moves in" to "BBC", "The year's best games, chosen by the people who made them" to "Eurogamer",
            "Late winner sends the visitors top on Boxing Day" to "Sky News", "A long lost film turns up in an attic, and it's wonderful" to "Variety", "Engineers test a bridge that repairs itself" to "Ars Technica", "Museum opens its doors at night" to "BBC")
            .mapIndexed { i, (title, paper) -> com.leumas.launcher.data.news.Article("https://x/$i", title, "What we know so far.", art(2 * i).takeIf { i != 2 }, paper, System.currentTimeMillis() - i * 5_000_000L, setOf(if (i % 2 == 0) "TECH" else "HEADLINES")) }
    }
    private val newsActions = object : com.leumas.launcher.ui.news.NewsActions {
        override fun read(article: com.leumas.launcher.data.news.Article) = Unit
        override fun more(article: com.leumas.launcher.data.news.Article) = Unit
        override fun less(article: com.leumas.launcher.data.news.Article) = Unit
        override fun save(article: com.leumas.launcher.data.news.Article, on: Boolean) = Unit
        override fun hideSource(source: String) = Unit
        override fun refreshNews() = Unit
        override fun newsSettings() = Unit
    }

    private fun newsPage(tag: String, unfolded: Boolean) {
        val home = Samples.home()
        val state = com.leumas.launcher.ui.news.NewsState(com.leumas.launcher.data.news.NewsRepository.Paper(news, news, 1), com.leumas.launcher.data.news.NewsTaste(read = listOf(news[1].link)))
        show(home) { com.leumas.launcher.ui.news.NewsPage(state, System.currentTimeMillis(), unfolded, newsActions) { } }
        shoot("news-$tag")
        compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Options for this story")).onFirst().performClick()
        compose.onNodeWithText("Less like this").assertIsDisplayed()
    }
    @Test @Config(qualifiers = INNER) fun `the news page, unfolded`() = newsPage("unfolded", true)
    @Test @Config(qualifiers = COVER) fun `the news page, folded`() = newsPage("folded", false)

    /** What's drawn right after a change of section must be what's there once everything has settled. */
    private fun cleanSwitch(unfolded: Boolean) {
        // As with real papers, a good few stories are in both sections, so they'd have a place to move from and to.
        val all = List(80) { i ->
            val topics = when (i % 4) { 0 -> setOf("TECH"); 1 -> setOf("GAMING"); 2 -> setOf("TECH", "GAMING"); else -> setOf("HEADLINES") }
            com.leumas.launcher.data.news.Article("https://x/$i", "Story $i " + "with a longer name ".repeat(i * 7 % 5), picture = "none:$i".takeIf { i % 3 != 0 }, source = topics.joinToString(), at = 1_798_142_400_000L, topics = topics)
        }
        val state = com.leumas.launcher.ui.news.NewsState(com.leumas.launcher.data.news.NewsRepository.Paper(all, all, 1), com.leumas.launcher.data.news.NewsTaste())
        show(Samples.home()) { com.leumas.launcher.ui.news.NewsPage(state, 1_798_142_500_000L, unfolded, newsActions) { } }
        compose.waitForIdle()
        val page = compose.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst()
        fun picture(name: String) = still(name).let { b -> val top = b.height / 4; IntArray(b.width * (b.height - top)).also { b.getPixels(it, 0, b.width, 0, top, b.width, b.height - top) } }
        val wrong = ArrayList<String>()
        listOf(0L, 60L, 200L, 500L).forEach { glide ->
            listOf("Tech", "Gaming", "For you").forEach { to ->
                compose.mainClock.autoAdvance = false
                page.performTouchInput { swipe(percentOffset(0.5f, 0.9f), percentOffset(0.5f, 0.4f), 80) }
                compose.mainClock.advanceTimeBy(glide)
                compose.onAllNodes(androidx.compose.ui.test.hasText(to)).onFirst().performClick()
                compose.mainClock.advanceTimeBy(100)
                val soon = picture("switch-${if (unfolded) "un" else ""}folded-$glide-$to")
                compose.mainClock.advanceTimeBy(3_000); compose.mainClock.autoAdvance = true; compose.waitForIdle()
                val settled = picture("switch-${if (unfolded) "un" else ""}folded-settled")
                val off = soon.indices.count { soon[it] != settled[it] }
                if (off > soon.size / 200) wrong += "$to after $glide ms: $off of ${soon.size}"
            }
        }
        assertEquals("drawn differently from how it settles", emptyList<String>(), wrong)
    }
    @Test @Config(qualifiers = COVER) fun `changing section while the news still moves is clean, folded`() = cleanSwitch(false)
    @Test @Config(qualifiers = INNER) fun `changing section while the news still moves is clean, unfolded`() = cleanSwitch(true)

    @Test @Config(qualifiers = COVER) fun `changing category while all apps still moves is clean`() {
        val cats = com.leumas.launcher.data.db.Category.entries
        val state = Samples.home(List(60) { i -> Samples.app("App ${i + 10}", cats[i % cats.size], 0xFF000000 + i * 0x040302L, sorted = true) })
        show(state) { DrawerScreen(state, Posture(false), actions) }
        compose.waitForIdle()
        val page = compose.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst()
        fun picture(name: String) = still(name).let { b -> val top = b.height / 3; IntArray(b.width * (b.height - top)).also { b.getPixels(it, 0, b.width, 0, top, b.width, b.height - top) } }
        compose.mainClock.autoAdvance = false
        page.performTouchInput { swipe(percentOffset(0.5f, 0.9f), percentOffset(0.5f, 0.6f), 80) }
        compose.onAllNodes(androidx.compose.ui.test.hasText(cats[1].label)).onFirst().performClick()
        compose.mainClock.advanceTimeBy(100)
        val soon = picture("switch-apps")
        compose.mainClock.advanceTimeBy(3_000); compose.mainClock.autoAdvance = true; compose.waitForIdle()
        val settled = picture("switch-apps-settled")
        val off = soon.indices.count { soon[it] != settled[it] }
        assertTrue("$off of ${soon.size}", off < soon.size / 200)
    }

    private fun reader(tag: String) {
        val text = "The council said on Tuesday that the work, which began in spring, would carry on through the winter, and that residents had been told what to expect."
        fun words(kind: com.leumas.launcher.data.news.Block.Kind, words: String, n: Int = 0) = com.leumas.launcher.data.news.Block.Text(kind, listOf(com.leumas.launcher.data.news.Span(words), com.leumas.launcher.data.news.Span(" More here", link = "https://x")).take(if (n == 1) 2 else 1), n)
        val page = com.leumas.launcher.data.news.Page(news[0].title, "Sam Writer", news[0].picture, listOf(
            words(com.leumas.launcher.data.news.Block.Kind.BODY, text, 1), words(com.leumas.launcher.data.news.Block.Kind.HEADING, "What happens next"), words(com.leumas.launcher.data.news.Block.Kind.QUOTE, "We are delighted, and so is everyone here."),
            words(com.leumas.launcher.data.news.Block.Kind.BULLET, "A first thing to know"), words(com.leumas.launcher.data.news.Block.Kind.BULLET, "And a second"), words(com.leumas.launcher.data.news.Block.Kind.BODY, text)), true)
        var state by androidx.compose.runtime.mutableStateOf(com.leumas.launcher.ui.news.ReaderState(news[0], page, loading = false))
        show(Samples.home()) { com.leumas.launcher.ui.news.ReaderScreen(state, System.currentTimeMillis(), true, 1f, newsActions, { }, { }, { }) { } }
        shoot("reader-$tag")
        state = com.leumas.launcher.ui.news.ReaderState(news[1], null, loading = false, offline = true)
        compose.waitForIdle()
        compose.onNodeWithText("Try again").performScrollTo().assertIsDisplayed(); shoot("reader-none-$tag")
    }
    @Test @Config(qualifiers = INNER) fun `reading mode, unfolded`() = reader("unfolded")
    @Test @Config(qualifiers = COVER) fun `reading mode, folded`() = reader("folded")

    @Test @Config(qualifiers = COVER) fun `going back along a row stops at its start, and only another pull brings the news`() {
        val state = Samples.home()
        show(state) { HomeScreen(state, Posture(false), actions, emptyFlow(), true, news = { androidx.compose.material3.Text("The news") }) }
        val page = compose.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst()
        fun drag(from: Float, to: Float) { page.performTouchInput { swipe(percentOffset(from, 0.72f), percentOffset(to, 0.72f), 200) }; compose.waitForIdle() }
        fun atHome() = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Home")).fetchSemanticsNodes().isNotEmpty()
        drag(0.7f, 0.4f); drag(0.05f, 0.95f)
        assertTrue(atHome())
        // Swiped on and back in a hurry, before it has stopped gliding, and there and back without letting go.
        compose.mainClock.autoAdvance = false
        page.performTouchInput { swipe(percentOffset(0.8f, 0.72f), percentOffset(0.3f, 0.72f), 80) }; compose.mainClock.advanceTimeBy(48)
        page.performTouchInput { swipe(percentOffset(0.05f, 0.72f), percentOffset(0.95f, 0.72f), 120) }
        compose.mainClock.autoAdvance = true; compose.waitForIdle()
        assertTrue(atHome())
        page.performTouchInput { down(percentOffset(0.6f, 0.72f)); listOf(0.5f, 0.35f, 0.5f, 0.7f, 0.9f, 0.98f).forEach { moveTo(percentOffset(it, 0.72f)) }; up() }; compose.waitForIdle()
        assertTrue(atHome())
        drag(0.1f, 0.9f)
        compose.onNodeWithText("The news").assertIsDisplayed()
        assertTrue(!atHome())
    }

    @Test @Config(qualifiers = COVER) fun `the hero goes back through its items before it gives way to the news`() {
        val home = Samples.home()
        var state by androidx.compose.runtime.mutableStateOf(home.copy(selected = home.hero[1], settings = home.settings.copy(heroSeconds = 0)))
        show(state) { HomeScreen(state, Posture(false), actions, emptyFlow(), true, news = { androidx.compose.material3.Text("The news") }) }
        val page = compose.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst()
        fun drag(from: Float, to: Float) { page.performTouchInput { swipe(percentOffset(from, 0.2f), percentOffset(to, 0.2f), 200) }; compose.waitForIdle() }
        drag(0.1f, 0.9f)
        assertEquals(listOf(-1), steps); compose.onAllNodes(androidx.compose.ui.test.hasText("The news")).fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        state = state.copy(selected = home.hero[0]); compose.waitForIdle()
        drag(0.9f, 0.1f); assertEquals(listOf(-1, 1), steps)
        drag(0.1f, 0.9f)
        compose.onNodeWithText("The news").assertIsDisplayed(); assertEquals(2, steps.size)
    }

    @Test @Config(qualifiers = COVER) fun `a row's name opens its app`() {
        val went = ArrayList<String>()
        val going = object : HomeActions by actions {
            override fun openApp(pkg: String) { went += pkg }
            override fun openMeeTube(shortcut: MeeTubeConnector.Shortcut) { went += shortcut.name }
            override fun openSports() { went += "sports" }
            override fun open(item: HomeItem) { went += item.key }
        }
        val home = Samples.home()
        val rows = listOf(RowKind.VIDEOS, RowKind.MUSIC, RowKind.SPORT, RowKind.TOP_SHOWS).map { HomeRow(it) } + HomeRow(RowKind.GAMING, opens = "test.maps") + HomeRow(RowKind.NEW_RELEASES, opens = "test.gone")
        val state = home.copy(settings = home.settings.copy(rows = rows, heroSeconds = 0))
        show(state) { HomeScreen(state, Posture(false), going, emptyFlow(), true) }
        rows.forEachIndexed { i, row ->
            compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(i + 1); compose.waitForIdle()
            compose.onAllNodes(androidx.compose.ui.test.hasText(row.title)).onFirst().performClick(); compose.waitForIdle()
        }
        assertEquals(listOf("test.meetube", "MEETUNE", "sports", "test.nuvio", "app:test.maps", "test.nuvio"), went)
    }

    @Test @Config(qualifiers = COVER) fun `a story in the hero`() {
        val item = HomeItem.News(news[0])
        val state = Samples.home().copy(news = listOf(item), selected = item)
        show(state) { HomeScreen(state, Posture(false), actions, emptyFlow(), true) }
        shoot("hero-news")
    }

    @Test @Config(qualifiers = COVER) fun `logos sit on posters`() {
        val plain = File.createTempFile("plain", ".png").also { f -> f.outputStream().use { ArtMaker.plain(0xFFD97757.toInt(), ArtMaker.Plain.FLAT, com.leumas.launcher.data.db.ArtSlot.GRID).compress(Bitmap.CompressFormat.PNG, 100, it) } }.path
        val logo = logo()
        val home = Samples.home(Samples.apps(sorted = true).mapIndexed { i, a -> a.copy(grid = if (i % 2 == 0) plain else art(2 * i), logo = logo, logoOnPoster = i != 3, plainPoster = i % 2 == 0) })
        val state = home.copy(settings = home.settings.copy(folders = emptyList(), rows = listOf(RowKind.MEDIA, RowKind.GAMING, RowKind.DAILY).map { HomeRow(it, shape = CardShape.POSTER) }))
        show(state) { HomeScreen(state, Posture(false), actions, emptyFlow(), true) }
        compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(1)
        shoot("posters")
    }

    @Test @Config(qualifiers = COVER) fun `logos sit on banners`() {
        val logo = logo()
        val home = Samples.home(Samples.apps(sorted = true).mapIndexed { i, a -> a.copy(hero = art(if (i == 3) 1 else 2 * i), logo = logo.takeIf { i % 3 != 2 }, logoOnBanner = i != 1) })
        val state = home.copy(settings = home.settings.copy(folders = emptyList(), rows = home.settings.rows.map { it.copy(shape = CardShape.WIDE) }))
        show(state) { HomeScreen(state, Posture(false), actions, emptyFlow(), true) }
        compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(1)
        shoot("banners")
        compose.onAllNodes(hasContentDescription("BRAND")).assertCountEquals(0)
        assertTrue(compose.onAllNodes(hasContentDescription("Star Harbour")).fetchSemanticsNodes().isNotEmpty())
    }

    private fun binder(name: String, unfolded: Boolean) {
        val home = Samples.home(Samples.apps(sorted = true, art = { if (it == 4) null else art(it * 2) }))
        val inside = home.apps.map { it.packageName }
        val folders = listOf(
            Folder("f1", "Streaming", "MEDIA", apps = inside.take(5), cover = Folder.BINDER, most = 3, depth = 24), Folder("f2", "Money", "DAILY", apps = inside.slice(1..3), cover = Folder.BINDER),
            Folder("f3", "My picture", "DAILY", apps = inside.slice(4..4), cover = art(2)!!), Folder("f4", "Icons", "DAILY", apps = inside.take(4)),
        )
        val state = home.copy(settings = home.settings.copy(folders = folders, rows = listOf(HomeRow(RowKind.MEDIA), HomeRow(RowKind.DAILY, nameOnCard = unfolded), HomeRow(RowKind.NEW_RELEASES, nameOnCard = true), HomeRow(RowKind.TOOLS, names = CardNames.NEVER))))
        show(state) { HomeScreen(state, Posture(unfolded), actions, emptyFlow(), true) }
        compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(1)
        shoot("binder-$name")
        // A tap spreads the stack along the row; its apps are then ordinary cards.
        val second = home.apps[2].title
        compose.onAllNodes(hasContentDescription(second)).assertCountEquals(0)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Money, folder").performClick()
        compose.mainClock.advanceTimeBy(130); compose.mainClock.autoAdvance = true.also { still("binder-$name-moving") }
        shoot("binder-$name-open")
        compose.onNodeWithContentDescription(second).performClick()
        assertEquals(second, opened.single().title)
        // Another stack puts the first one back.
        compose.onNodeWithContentDescription("Streaming, folder").performClick(); compose.waitForIdle()
        compose.onNodeWithContentDescription("Money, folder").assertExists()
        compose.onNodeWithContentDescription("Restack Streaming").assertExists()
        compose.onNodeWithContentDescription("Restack Money").assertDoesNotExist()
        // So does moving up or down.
        compose.onAllNodes(hasScrollToIndexAction()).onFirst().performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(0f, -60f)); moveBy(androidx.compose.ui.geometry.Offset(0f, -60f)); up() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Restack Streaming").assertDoesNotExist()
        compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(3)
        // Hidden names are still read out by the card itself.
        compose.onNodeWithContentDescription("Calculator").assertExists()
        shoot("binder-$name-names")
    }

    @Test @Config(qualifiers = INNER) fun `binder folders, unfolded`() = binder("unfolded", true)
    @Test @Config(qualifiers = COVER) fun `binder folders, folded`() = binder("folded", false)

    private fun plainHero(name: String, unfolded: Boolean) {
        val file = File.createTempFile("plain", ".png").also { f -> f.outputStream().use { ArtMaker.plain(0xFFD97757.toInt(), ArtMaker.Plain.FLAT).compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val home = Samples.home(Samples.apps(sorted = true).map { it.copy(hero = file.path, logo = logo(), plainBanner = true) })
        val state = home.copy(settings = home.settings.copy(folders = emptyList(), rows = home.settings.rows.map { it.copy(shape = CardShape.WIDE) }))
        show(state) { HomeScreen(state, Posture(unfolded), actions, emptyFlow(), true) }
        shoot("plain-$name")
        // One logo in the banner at the top, not two.
        val hero = compose.onNodeWithText("Continue").getUnclippedBoundsInRoot().top
        val logos = compose.onAllNodes(hasContentDescription("Star Harbour"), useUnmergedTree = true)
        val drawn = logos.fetchSemanticsNodes().indices.count { logos[it].getUnclippedBoundsInRoot().bottom < hero }
        assertEquals(1, drawn)
    }

    @Test @Config(qualifiers = COVER) fun `a plain banner lets the logo be the design, folded`() = plainHero("folded", false)
    @Test @Config(qualifiers = INNER) fun `a plain banner lets the logo be the design, unfolded`() = plainHero("unfolded", true)

    private fun searching(name: String, unfolded: Boolean) {
        val state = Samples.home(Samples.apps(sorted = true, art = ::art))
        val asked = ArrayList<String>()
        val search = androidx.compose.runtime.mutableStateOf(com.leumas.launcher.ui.SearchState())
        val go = object : com.leumas.launcher.ui.search.SearchActions {
            override fun searchFor(words: String) { search.value = Samples.search(words) }
            override fun searchGoogle(words: String) { asked += "google $words" }
            override fun searchStore(words: String) { asked += "store $words" }
            override fun searchMeeTube(words: String) { asked += "meetube $words" }
        }
        show(state) { HomeScreen(state, Posture(unfolded), actions, emptyFlow(), false, searching = true) { com.leumas.launcher.ui.search.SearchPanel(state, search.value, Posture(unfolded), actions, go) } }
        val field = compose.onNodeWithContentDescription("Search apps, the web and more")
        val dock = compose.onNodeWithContentDescription("Home").getUnclippedBoundsInRoot()
        val gap = (dock.top - field.getUnclippedBoundsInRoot().bottom).value
        assertTrue("$gap", gap in 6f..20f)
        shoot("search-$name-empty")
        field.performTextInput("ma")
        shoot("search-$name")
        compose.onNode(hasContentDescription("Maps")).performClick()
        assertEquals("Maps", opened.last().title)
        val rows = compose.onNode(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange) and hasScrollToIndexAction())
        rows.performScrollToNode(hasText("Google")); compose.onNodeWithText("Google").performClick()
        rows.performScrollToNode(hasText("Match Maker")); compose.onNodeWithText("Match Maker").performClick()
        rows.performScrollToNode(hasText("MeeTube")); compose.onNodeWithText("MeeTube").performClick()
        shoot("search-$name-more")
        assertEquals(listOf("google ma", "store Match Maker", "meetube ma"), asked)
    }

    @Test @Config(qualifiers = INNER) fun `searching, unfolded`() = searching("unfolded", true)
    @Test @Config(qualifiers = COVER) fun `searching, folded`() = searching("folded", false)

    @Test @Config(qualifiers = INNER_TALL) fun `home unfolded, turned, with a match`() = home("home-unfolded-tall-match", true) { it.games.first() }
    @Test @Config(qualifiers = COVER) fun `home folded`() = home("home-folded", false) { it.apps[2] }
    @Test @Config(qualifiers = COVER) fun `home folded, a new series`() = home("home-folded-release", false) { it.releases.first() }

    @Test @Config(qualifiers = COVER) fun `hero moves on by itself, waits for a finger, and opens on tap`() {
        val state = Samples.home()
        compose.mainClock.autoAdvance = false
        show(state) { HomeScreen(state, Posture(false), actions, emptyFlow(), true) }
        compose.mainClock.advanceTimeBy(7_000)
        assertEquals(0, steps.size)
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(listOf(1), steps)
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("LAUNCH").performTouchInput { swipeLeft(startX = 300f, endX = -300f) }
        compose.waitForIdle()
        assertEquals(1, steps.last())
        compose.onNodeWithText("LAUNCH").performClick()
        assertEquals("Star Harbour", opened.single().title)
    }

    @Test @Config(qualifiers = INNER) fun `drawer unfolded`() {
        val state = Samples.home(Samples.apps(sorted = true, art = ::art))
        show(state) { DrawerScreen(state, Posture(true), actions) }
        shoot("drawer-unfolded")
    }

    private fun sorter(name: String, unfolded: Boolean, state: HomeState, then: (List<SortDecision>) -> Unit = {}) {
        val decisions = ArrayList<SortDecision>()
        show(state) { SorterContent(state, Posture(unfolded), { decisions += it }, {}, {}, {}, {}, {}) }
        shoot(name)
        then(decisions)
    }

    @Test @Config(qualifiers = INNER) fun `sorter unfolded, choosing shelves`() {
        val apps = Samples.apps(art = ::art).mapIndexed { i, a -> a.copy(saved = a.saved.copy(triaged = true, categorised = i > 3)) }
        sorter("sorter-unfolded", true, Samples.home(apps))
    }

    @Test @Config(qualifiers = COVER) fun `sorter folded, swiping left bins`() = sorter("sorter-folded", false, Samples.home(Samples.apps(art = ::art))) { decisions ->
        compose.onNodeWithContentDescription("Star Harbour").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(true, (decisions.single() as SortDecision.KeepOrBin).bin)
        compose.onNodeWithText("Keep").performClick()
        compose.waitForIdle()
        assertEquals("Nuvio", (decisions.last() as SortDecision.KeepOrBin).app.title)
        assertEquals(false, (decisions.last() as SortDecision.KeepOrBin).bin)
    }

    @Test @Config(qualifiers = COVER) fun `sorter finished`() {
        val state = Samples.home().copy(binned = listOf(Samples.app("Old Coupon App", Category.DAILY, 0xFF8B5CF6, hidden = true)))
        sorter("sorter-finished", false, state)
    }
}
