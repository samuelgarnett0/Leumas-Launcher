package com.leumas.launcher

import android.content.ComponentName
import android.appwidget.AppWidgetProviderInfo
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.view.PixelCopy
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.leumas.launcher.data.db.TvSourceEntity
import com.leumas.launcher.data.db.ChannelEntity
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.data.settings.HeroSource
import com.leumas.launcher.data.settings.HomeRow
import com.leumas.launcher.data.settings.CardShape
import com.leumas.launcher.data.settings.RowKind
import com.leumas.launcher.data.settings.RowSize
import com.leumas.launcher.ui.LauncherViewModel
import com.leumas.launcher.ui.Overlay
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.leumas.launcher.data.settings.CardNames
import com.leumas.launcher.data.settings.Folder
import coil3.imageDecoderEnabled
import coil3.request.allowHardware
import coil3.request.crossfade
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.onFirst
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File

/** The real activity, view model and database, with a few pretend apps installed. */
@RunWith(RobolectricTestRunner::class)
@Config(application = LauncherApp::class)
class WholeAppTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var scenario: ActivityScenario<MainActivity>
    private lateinit var activity: MainActivity
    private lateinit var vm: LauncherViewModel

    @Before fun start() {
        val app = ApplicationProvider.getApplicationContext<LauncherApp>()
        val launcherApps = shadowOf(app.getSystemService(LauncherApps::class.java))
        listOf("Alpha Video" to ApplicationInfo.CATEGORY_VIDEO, "Bravo Game" to ApplicationInfo.CATEGORY_GAME, "Charlie Notes" to ApplicationInfo.CATEGORY_PRODUCTIVITY).forEach { (name, kind) ->
            val component = ComponentName("test." + name.substringBefore(" ").lowercase(), "Main")
            val info = mock(LauncherActivityInfo::class.java)
            `when`(info.componentName).thenReturn(component)
            `when`(info.label).thenReturn(name)
            `when`(info.getIcon(org.mockito.ArgumentMatchers.anyInt())).thenReturn(android.graphics.drawable.ColorDrawable(0xFF2E7DFF.toInt()))
            `when`(info.applicationInfo).thenReturn(ApplicationInfo().apply { packageName = component.packageName; category = kind })
            launcherApps.addActivity(Process.myUserHandle(), info)
        }
        // The real loader, except that Robolectric's ImageDecoder can't read files; BitmapFactory can.
        coil3.SingletonImageLoader.setUnsafe(app.newImageLoader(app).newBuilder().allowHardware(false).imageDecoderEnabled(false).crossfade(false).build())
        // Saved settings outlive a test, so none starts with what another chose.
        kotlinx.coroutines.runBlocking { app.container.settings.update { com.leumas.launcher.data.settings.LauncherSettings() } }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { activity = it; vm = ViewModelProvider(it)[LauncherViewModel::class.java] }
        until { vm.state.value.ready && vm.state.value.apps.size == 3 }
    }

    @After fun stop() = scenario.close()

    private fun until(done: () -> Boolean) = compose.waitUntil(45_000) { shadowOf(Looper.getMainLooper()).idle(); done() }

    private fun shoot(name: String) {
        compose.waitForIdle()
        val view = activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(activity.window, bitmap, { assertEquals(PixelCopy.SUCCESS, it) }, Handler(Looper.getMainLooper()))
        compose.waitForIdle()
        File("build/screens/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tour(tag: String) {
        shoot("app-home-$tag")
        vm.show(Overlay.Settings); compose.waitForIdle()
        compose.onNodeWithText("Settings").assertIsDisplayed(); shoot("app-settings-$tag")
        vm.show(Overlay.LiveTv); compose.waitForIdle()
        compose.onNodeWithText("Live TV").assertIsDisplayed(); shoot("app-live-$tag")
        vm.show(Overlay.Drawer(Category.GAMING)); compose.waitForIdle()
        compose.onNodeWithText("All apps").assertIsDisplayed()
        vm.back(); compose.waitForIdle()
        vm.menu(vm.state.value.apps.first()); compose.waitForIdle()
        compose.onNodeWithText("Change artwork").assertIsDisplayed(); shoot("app-picker-$tag")
        compose.onNodeWithContentDescription("Close").performClick()
        until { vm.picker.value == null }
    }

    @Test @Config(qualifiers = "w932dp-h704dp-land-420dpi") fun `every screen opens, unfolded`() = tour("unfolded")
    @Test @Config(qualifiers = "w475dp-h751dp-port-420dpi") fun `every screen opens, folded`() = tour("folded")

    @Test @Config(qualifiers = "w475dp-h751dp-port-420dpi") fun `search comes up from the dock, and a row can be switched off`() {
        val hint = "Search apps, the web and more"
        compose.onNodeWithContentDescription("Search").performClick(); compose.waitForIdle()
        compose.onNodeWithContentDescription(hint).assertIsDisplayed()
        vm.searchFor("brav"); compose.waitForIdle()
        until { compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Bravo Game")).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Alpha Video")).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Google").assertExists()
        vm.saveSettings { it.copy(searchOff = setOf("GOOGLE")) }
        until { compose.onAllNodes(androidx.compose.ui.test.hasText("Google")).fetchSemanticsNodes().isEmpty() }
        // The same button puts it away, and it starts empty next time.
        compose.onNodeWithContentDescription("Search").performClick(); compose.waitForIdle()
        until { vm.overlay.value == Overlay.None }
        vm.show(Overlay.Search); until { vm.search.value.words.isEmpty() }
        vm.back(); assertEquals(Overlay.None, vm.overlay.value)
    }

    @Test @Config(qualifiers = "w475dp-h751dp-port-420dpi") fun `the bottom bar can be changed`() {
        fun tab(name: String) = compose.onNodeWithContentDescription(name)
        fun find(text: String) = compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text)).let { compose.onNodeWithText(text) }
        fun dock() = vm.state.value.settings.dock
        tab("Library").performTouchInput { longClick() }; compose.waitForIdle()
        assertEquals(Overlay.Dock, vm.overlay.value)
        tab("Library").performClick(); compose.waitForIdle()
        compose.onNodeWithText("Move left").performClick()
        until { dock()[1].action.name == "LIBRARY" }
        find("From phone"); tab("Rocket icon").performScrollTo().performClick()
        until { dock()[1].icon == "Rocket" }
        shoot("dock-editor")
        find("Remove").performScrollTo().performClick()
        until { dock().size == 5 }
        // The next one along is being changed now: Search.
        find("Add a button").performScrollTo().performClick()
        until { dock().size == 6 && dock()[2].action.name == "LIBRARY" }
        val app = vm.state.value.apps.first()
        find(app.title).performScrollTo().performClick()
        until { dock()[2].target == app.packageName }
        shoot("dock-editor-app")
        find("Put the usual bar back").performScrollTo().performClick()
        until { dock() == com.leumas.launcher.data.settings.DockItem.START }
    }

    private fun settle() = repeat(15) { compose.waitForIdle(); shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(100) }

    private fun picking(tag: String) {
        fun app() = vm.state.value.apps.first { it.app.label == "Alpha Video" }
        vm.menu(app())
        if (System.getenv("LIVE") == "1") { vm.pickerQuery("Claude"); vm.findArt() }
        until { vm.picker.value?.let { !it.loading } == true }
        vm.pickerSource("Made for you"); compose.waitForIdle()
        compose.onNodeWithText("Search the web").assertExists()
        for (slot in com.leumas.launcher.data.db.ArtSlot.entries) {
            vm.pickerSlot(slot); settle(); shoot("picker-${slot.name.lowercase()}-$tag")
            // Drawn on the phone, so it's there with no signal and for an app nobody has heard of.
            vm.pin(vm.picker.value!!.results.first { it.slot == slot && it.source == "Made for you" })
            until { app().let { when (slot.name) { "GRID" -> it.grid; "HERO" -> it.hero; else -> it.logo } } != null }
        }
        vm.pickerSlot(com.leumas.launcher.data.db.ArtSlot.HERO)
        settle()
        compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction() and androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText("Search the web"))).performScrollToIndex(2)
        settle(); shoot("picker-scrolled-$tag")
        // One drawn here has the brand in it, so the logo stays off until it's asked for.
        assertEquals(false, app().logoOnBanner)
        vm.logoOnBanner(app(), true); until { app().logoOnBanner }
        settle(); shoot("picker-banner-logo-$tag")
        // Plain colour has nothing in it, so the logo is the design.
        vm.pin(vm.picker.value!!.results.first { it.source == "Plain colour" })
        until { app().plainBanner && app().logoOnBanner }
        settle(); shoot("picker-banner-plain-$tag")
        // The same for a poster.
        vm.pickerSlot(com.leumas.launcher.data.db.ArtSlot.GRID)
        vm.pin(vm.picker.value!!.results.first { it.source == com.leumas.launcher.data.art.CoverArtRepository.MADE && it.slot == com.leumas.launcher.data.db.ArtSlot.GRID })
        until { app().grid != null && vm.picker.value!!.saving == null }
        assertEquals(false, app().logoOnPoster)
        vm.saveSettings { it.copy(logosOnPosters = true) } // it has the brand in it, so only its own switch counts
        vm.logoOnPoster(app(), true); until { app().logoOnPoster }
        vm.pin(vm.picker.value!!.results.first { it.source == "Plain colour" && it.slot == com.leumas.launcher.data.db.ArtSlot.GRID })
        until { app().plainPoster && app().logoOnPoster }
        settle(); shoot("picker-poster-plain-$tag")
        val before = app().logo
        vm.webArt(true); compose.waitForIdle()
        compose.onNodeWithText("Google Images").assertExists()
        vm.pinFromWeb("data:image/svg+xml,%3Csvg viewBox='0 0 9 9'%3E%3Cpath d='M0 0h9v9H0z'/%3E%3C/svg%3E", com.leumas.launcher.data.db.ArtSlot.LOGO)
        until { app().logo != before }
        assertEquals(false, vm.picker.value!!.web)
    }

    @Test @Config(qualifiers = "w932dp-h704dp-land-420dpi") fun `artwork is picked, unfolded`() = picking("unfolded")
    @Test @Config(qualifiers = "w475dp-h751dp-port-420dpi") fun `artwork is picked, folded`() = picking("folded")

    @Test @Config(qualifiers = "w475dp-h751dp-port-420dpi") fun `it starts with the apps it knew`() {
        val app = ApplicationProvider.getApplicationContext<LauncherApp>()
        // As Android leaves it after closing the launcher: a new process, and a phone that's slow to list its apps.
        assertEquals(3, kotlinx.serialization.json.Json.parseToJsonElement(File(app.filesDir, "apps.json").readText()).let { it as kotlinx.serialization.json.JsonArray }.size)
        val busy = mock(android.content.Context::class.java)
        val slow = mock(LauncherApps::class.java)
        `when`(slow.getActivityList(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenAnswer { Thread.sleep(4_000); emptyList<LauncherActivityInfo>() }
        `when`(busy.getSystemService(LauncherApps::class.java)).thenReturn(slow)
        `when`(busy.filesDir).thenReturn(app.filesDir); `when`(busy.packageName).thenReturn(app.packageName); `when`(busy.packageManager).thenReturn(app.packageManager)
        listOf("alpha", "bravo", "charlie").forEach { n -> shadowOf(app.packageManager).installPackage(android.content.pm.PackageInfo().apply { packageName = "test.$n"; applicationInfo = ApplicationInfo().apply { packageName = "test.$n"; enabled = true } }) }
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        val again = com.leumas.launcher.data.apps.AppRepository(busy, app.container.database.apps(), scope)
        val found = runBlocking { kotlinx.coroutines.withTimeout(3_000) { again.apps.first { it != null } } }
        scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
        assertEquals(setOf("Alpha Video", "Bravo Game", "Charlie Notes"), found!!.map { it.first.label }.toSet())
    }

    private fun news(tag: String) {
        val server = java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
        val base = "http://127.0.0.1:${server.localPort}"
        val words = "The council said on Tuesday that the work, which began in spring, would carry on through the winter, and residents had been told. ".repeat(4)
        val picture = java.io.ByteArrayOutputStream().also { out -> Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2E7DFF.toInt()) }.compress(Bitmap.CompressFormat.PNG, 100, out) }.toByteArray()
        val time = java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME.format(java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC).minusHours(1))
        val feed = "<rss version=\"2.0\"><channel><title>Local Paper</title>" + listOf("Bridge reopens early", "Orchestra plays outdoors", "Museum finds painting", "Harbour gains lighthouse", "Library adds telescope", "Bakery wins award", "Valley plants orchard")
            .mapIndexed { i, t -> "<item><title>$t</title><link>$base/story$i</link><pubDate>$time</pubDate><enclosure url=\"$base/p$i.png\" type=\"image/png\"/></item>" }.joinToString("") + "</channel></rss>"
        val serving = Thread {
            while (!server.isClosed) runCatching {
                server.accept().use { s ->
                    val path = s.getInputStream().bufferedReader().readLine().split(' ')[1]
                    val (kind, body) = when {
                        path == "/feed" -> "application/rss+xml" to feed.toByteArray()
                        path.endsWith(".png") -> "image/png" to picture
                        path == "/" -> "text/html" to "<html><head><link rel=\"alternate\" type=\"application/rss+xml\" href=\"/feed\"></head><body>Hello</body></html>".toByteArray()
                        else -> "text/html" to "<html><head><title>Story</title></head><body><nav>Menu</nav><article><h1>Story</h1><p>$words</p><p>$words</p></article></body></html>".toByteArray()
                    }
                    s.getOutputStream().apply { write("HTTP/1.1 200 OK\r\nContent-Type: $kind\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(body); flush() }
                }
            }
        }.apply { isDaemon = true; start() }
        try {
            val app = ApplicationProvider.getApplicationContext<LauncherApp>()
            // Only the site here, found from its front page.
            vm.saveSettings { it.copy(newsOn = true, newsSites = emptyList(), newsTopics = emptySet(), newsTeams = false, heroSeconds = 0, hero = setOf(com.leumas.launcher.data.settings.HeroSource.NEWS)) }
            var added = false
            vm.addNewsSite("$base/") { added = true }
            until { added && vm.state.value.settings.newsSites.singleOrNull()?.name == "Local Paper" }
            vm.refreshNews()
            until { app.container.news.paper.value.mine.size == 7 && vm.state.value.hero.size == 5 && vm.state.value.selected is com.leumas.launcher.ui.HomeItem.News }
            settle(); shoot("app-news-hero-$tag")
            // A swipe to the right on the hero brings the page in, and Back leaves it.
            compose.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().performTouchInput { swipe(percentOffset(0.2f, 0.3f), percentOffset(0.9f, 0.3f), 250) }
            compose.waitForIdle()
            compose.onNodeWithText("News").assertIsDisplayed(); compose.onNodeWithText("For you").assertIsDisplayed(); settle(); shoot("app-news-$tag")
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle()
            compose.onNodeWithContentDescription("Home").assertIsDisplayed()
            compose.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().performTouchInput { swipe(percentOffset(0.2f, 0.3f), percentOffset(0.9f, 0.3f), 250) }
            compose.waitForIdle(); compose.onNodeWithText("For you").assertIsDisplayed()
            val top = app.container.news.paper.value.mine.first()
            compose.onNodeWithText(top.title).performClick()
            until { vm.reader.value?.loading == false }
            assertEquals(Overlay.Reader, vm.overlay.value)
            assertTrue(vm.reader.value!!.page!!.words > 100)
            settle(); shoot("app-reader-$tag")
            until { top.link in app.container.news.taste.value.read && vm.state.value.hero.none { (it as? com.leumas.launcher.ui.HomeItem.News)?.article?.link == top.link } }
            assertTrue(File(app.filesDir, "news_taste.json").exists())
            compose.onNodeWithContentDescription("Close").performClick(); compose.waitForIdle()
            compose.onNodeWithText("For you").assertIsDisplayed() // back where it was opened from
            vm.save(top, true); until { app.container.news.taste.value.saved.size == 1 }
            vm.onHomePressed(); compose.waitForIdle()
            compose.onNodeWithContentDescription("Home").assertIsDisplayed()
            // Switched off, there's no page, and the Home button still works.
            vm.saveSettings { it.copy(newsOn = false) }; until { !vm.state.value.settings.newsOn }
            vm.onHomePressed(); vm.onHomePressed(); compose.waitForIdle()
            compose.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().performTouchInput { swipe(percentOffset(0.2f, 0.3f), percentOffset(0.9f, 0.3f), 250) }
            compose.waitForIdle(); compose.onNodeWithContentDescription("Home").assertIsDisplayed()
            val usual = com.leumas.launcher.data.settings.LauncherSettings()
            vm.saveSettings { it.copy(newsOn = true, newsSites = emptyList(), newsTopics = usual.newsTopics, newsTeams = true, hero = usual.hero, heroSeconds = usual.heroSeconds) }
            until { vm.state.value.settings.let { it.newsOn && it.newsSites.isEmpty() } }
        } finally { server.close() }
    }
    @Test @Config(qualifiers = "w932dp-h704dp-land-420dpi") fun `news is pulled in and read, unfolded`() = news("unfolded")
    @Test @Config(qualifiers = "w475dp-h751dp-port-420dpi") fun `news is pulled in and read, folded`() = news("folded")

    @Test @Config(qualifiers = "w475dp-h751dp-port-420dpi") fun `favourites and home choices are kept`() {
        val bravo = vm.state.value.apps.first { it.title == "Bravo Game" }
        vm.favourite(bravo, true)
        until { vm.state.value.favourites.map { it.title } == listOf("Bravo Game") }
        assertEquals("Bravo Game", vm.state.value.hero.first().title)
        vm.moveRow("TOOLS", 1 - HomeRow.START.indexOfFirst { it.id == "TOOLS" })
        vm.editRow("GAMING") { it.copy(hidden = true, name = "Play", shape = CardShape.SQUARE, size = RowSize.SMALL) }
        vm.saveSettings { it.copy(hero = setOf(HeroSource.TEAMS), heroSeconds = 15) }
        until { vm.state.value.settings.heroSeconds == 15 }
        val s = vm.state.value
        assertEquals(1, s.settings.rows.indexOfFirst { it.id == "TOOLS" })
        assertEquals(HomeRow.START.size, s.settings.rows.size)
        assertEquals(HomeRow(RowKind.GAMING, name = "Play", hidden = true, shape = CardShape.SQUARE, size = RowSize.SMALL), s.settings.rows.first { it.id == "GAMING" })
        assertEquals(emptyList<Any>(), s.hero)
    }

    @Test @Config(qualifiers = "w475dp-h751dp-port-420dpi") fun `apps can be renamed and put in a folder`() {
        fun app(name: String) = vm.state.value.apps.first { it.app.label == name }
        vm.rename(app("Alpha Video"), " Telly ")
        until { app("Alpha Video").title == "Telly" }
        vm.rename(app("Alpha Video"), "")
        until { app("Alpha Video").title == "Alpha Video" }
        vm.addFolder("MEDIA", app("Alpha Video"))
        until { vm.overlay.value is Overlay.FolderEdit }
        compose.waitForIdle(); shoot("app-folder-edit")
        until { vm.state.value.settings.folders.single().apps == listOf("test.alpha") }
        val id = vm.state.value.settings.folders.single().id
        vm.editFolder(id) { it.copy(name = "Streaming") }
        until { vm.state.value.settings.folders.single().name == "Streaming" }
        vm.back(); compose.waitForIdle()
        assertEquals(Overlay.Folder(id), vm.overlay.value)
        compose.onNodeWithText("Streaming").assertIsDisplayed(); shoot("app-folder")
        vm.back(); compose.waitForIdle()
        vm.show(Overlay.FolderEdit(id)); vm.deleteFolder(id)
        until { vm.state.value.settings.folders.isEmpty() }
        assertEquals(Overlay.None, vm.overlay.value)
    }

    private fun arranging(tag: String) {
        fun order() = vm.state.value.settings.rows.first { it.id == "FAVOURITES" }.order
        vm.state.value.apps.forEach { vm.favourite(it, true) }
        until { vm.state.value.favourites.size == 3 }
        val names = vm.state.value.favourites.map { it.key }
        vm.show(Overlay.Row("FAVOURITES")); compose.waitForIdle()
        val page = compose.onAllNodes(hasScrollToNodeAction()).onLast()
        page.performScrollToNode(hasText("Order"))
        compose.onNodeWithTag("drag:" + names[2]).performScrollTo(); settle(); shoot("order-$tag")
        // The first, dragged below the last.
        compose.onNodeWithTag("drag:" + names[0]).performTouchInput { down(center); repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(0f, 12.dp.toPx())) }; up() }
        until { order() == listOf(names[1], names[2], names[0]) }
        compose.onNodeWithContentDescription("Move ${vm.state.value.favourites[0].title} up").performScrollTo().performClick()
        until { order() == listOf(names[1], names[0], names[2]) }
        val up = compose.onNodeWithContentDescription("Move ${vm.state.value.favourites[2].title} up")
        up.performClick(); up.performClick() // two quick taps are two places
        until { order() == listOf(names[2], names[1], names[0]) }

        vm.addFolder("FAVOURITES", vm.state.value.apps[0]); until { vm.overlay.value is Overlay.FolderEdit }
        val id = (vm.overlay.value as Overlay.FolderEdit).id
        vm.putInFolder(id, vm.state.value.apps[1], true)
        until { vm.state.value.settings.folders.single().apps.size == 2 }
        compose.waitForIdle(); compose.onNodeWithText("Binder").performScrollTo().performClick()
        until { vm.state.value.settings.folders.single().cover == Folder.BINDER }
        settle(); shoot("folder-card-$tag")
        compose.onNodeWithContentDescription("How far the cards poke out").performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(0f) }
        until { vm.state.value.settings.folders.single().depth == 0 }
        compose.onNodeWithContentDescription("How far the cards poke out").performTouchInput { click(center) }
        until { vm.state.value.settings.folders.single().depth!! in 28..35 }
        settle(); shoot("folder-depth-$tag")
        compose.onNodeWithText("Search the web").performScrollTo().performClick(); compose.waitForIdle()
        compose.onNodeWithText("Google Images").assertExists()
        vm.folderPicture(id, "data:image/svg+xml,%3Csvg viewBox='0 0 6 9'%3E%3Cpath fill='%23d97757' d='M0 0h6v9H0z'/%3E%3C/svg%3E")
        until { vm.state.value.settings.folders.single().picture?.let { File(it).exists() } == true }
        compose.onNodeWithContentDescription("Close web search").performClick(); settle(); shoot("folder-picture-$tag")
        vm.folderPicture(id, "data:text/plain,no") // not a picture: what was there stays
        settle(); org.junit.Assert.assertTrue(File(vm.state.value.settings.folders.single().picture!!).exists())
        vm.deleteFolder(id); vm.arrange("FAVOURITES", emptyList())
        until { vm.state.value.settings.folders.isEmpty() && order().isEmpty() }
        vm.show(Overlay.Settings); compose.waitForIdle()
        compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("Names on poster and square cards")); settle(); shoot("settings-rows-$tag")
        compose.onNodeWithText("Never").performScrollTo().performClick()
        until { vm.state.value.settings.rows.all { it.names == CardNames.NEVER } }
    }

    @Test @Config(qualifiers = "w932dp-h704dp-land-420dpi") fun `cards and folders are arranged, unfolded`() = arranging("unfolded")
    @Test @Config(qualifiers = "w475dp-h751dp-port-420dpi") fun `cards and folders are arranged, folded`() = arranging("folded")

    @Test @Config(qualifiers = "w475dp-h751dp-port-420dpi") fun `a TV account can be typed in`() {
        vm.show(Overlay.Settings); compose.waitForIdle()
        compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("Live TV"))
        compose.onNodeWithText("Sign in").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Username").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Sign in to provider").performScrollTo().assertIsDisplayed()
        shoot("app-sign-in")
    }

    private fun groups(tag: String) {
        val names = listOf("UK Entertainment", "UK Sports", "UK News", "UK Kids", "Movies 24/7", "USA Entertainment", "USA Sports", "Ireland", "Documentaries", "Music")
        val channels = names.flatMapIndexed { g, group -> (0 until 40).map { ChannelEntity("$g-$it", "p", "$group ${it + 1}", null, group, null, g * 40 + it, if (g == 1 && it < 2) it else -1, -1, base = "$g-$it") } }
        val dao = ApplicationProvider.getApplicationContext<LauncherApp>().container.database.tv()
        val tv = ApplicationProvider.getApplicationContext<LauncherApp>().container.liveTv
        // After the refresh every start begins with, so it isn't halfway through when these arrive.
        runBlocking { tv.refresh(); dao.replaceChannels(channels); dao.putSource(TvSourceEntity(id = "p", name = "TV", m3uUrl = "", xtreamServer = "", xtreamUser = "", xtreamPass = "", userAgent = "", epgUrl = "", synced = false, lastUpdated = System.currentTimeMillis())) }
        until { vm.state.value.tvGroups.map { it.name } == names }
        // The provider can't be reached and nothing was kept of its list: what's here stays.
        runBlocking { tv.refresh(force = true) }
        assertEquals(400, runBlocking { dao.count() })
        vm.show(Overlay.LiveTv); until { vm.liveBrowser.value.groups.size == 10 }
        compose.onNodeWithText("USA Entertainment").assertIsDisplayed(); shoot("app-groups-$tag")
        compose.onNodeWithText("UK Sports").performClick()
        until { vm.liveBrowser.value.channels.size == 40 }
        compose.waitForIdle(); shoot("app-group-open-$tag")
        until { compose.onAllNodes(hasText("Add to home")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Add to home").performClick()
        until { !vm.state.value.groupChannels["UK Sports"].isNullOrEmpty() }
        compose.onNodeWithText("On home").assertIsDisplayed(); shoot("app-group-$tag")
        vm.back(); assertEquals(Overlay.LiveTv, vm.overlay.value)
        until { vm.liveBrowser.value.open == null }
        vm.back(); assertEquals(Overlay.None, vm.overlay.value)
        val row = vm.state.value.settings.rows.single { it.kind == RowKind.CHANNELS }
        assertEquals("UK Sports", row.title)
        vm.show(Overlay.Row(row.id, true)); compose.waitForIdle(); shoot("app-group-row-$tag")
        vm.back(); vm.back()
        vm.toggleGroupRow("UK Sports"); until { vm.state.value.settings.rows.none { it.kind == RowKind.CHANNELS } }
    }

    @Test @Config(qualifiers = "w932dp-h704dp-land-420dpi") fun `TV groups, unfolded`() = groups("unfolded")
    @Test @Config(qualifiers = "w475dp-h751dp-port-420dpi") fun `TV groups, folded`() = groups("folded")

    @Test @Config(qualifiers = "w475dp-h751dp-port-420dpi") fun `a row of widgets is added, sized and removed`() {
        val app = ApplicationProvider.getApplicationContext<LauncherApp>()
        val provider = ComponentName(app, "Clock")
        val info = AppWidgetProviderInfo().apply { this.provider = provider; label = "Clock"; minWidth = 500; minHeight = 250; widgetCategory = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN }
        ReflectionHelpers.setField(info, "providerInfo", ActivityInfo().apply { applicationInfo = app.applicationInfo; packageName = app.packageName; name = "Clock"; nonLocalizedLabel = "Clock" })
        val manager = shadowOf(android.appwidget.AppWidgetManager.getInstance(app))
        manager.addInstalledProvider(info)
        manager.setAllowedToBindAppWidgets(true)

        vm.addRow(RowKind.WIDGETS)
        until { vm.overlay.value is Overlay.Row }
        val row = (vm.overlay.value as Overlay.Row).id
        until { compose.onAllNodesWithText("Clock").fetchSemanticsNodes().isNotEmpty() }
        shoot("app-row-widgets")
        compose.onNodeWithText("Clock").performScrollTo().performClick()
        fun widgets() = vm.state.value.settings.rows.first { it.id == row }.widgets
        until { widgets().size == 1 }
        val density = app.resources.displayMetrics.density
        assertEquals((500 / density).toInt(), widgets().single().width)
        vm.back(); vm.back(); compose.waitForIdle()
        compose.onNodeWithText("Widgets").performScrollTo().assertIsDisplayed()
        shoot("app-home-widgets")
        vm.removeWidget(row, widgets().single())
        until { widgets().isEmpty() }
        vm.deleteRow(vm.state.value.settings.rows.first { it.id == row })
        until { vm.state.value.settings.rows.none { it.id == row } }
    }

    @Test @Config(qualifiers = "w475dp-h751dp-port-420dpi") fun `sorting by swipe is saved, and can be undone`() {
        vm.show(Overlay.Sorter)
        fun app(name: String) = (vm.state.value.apps + vm.state.value.binned).first { it.title == name }
        fun card(name: String) = compose.onNodeWithContentDescription(name)
        compose.waitForIdle()

        card("Alpha Video").performTouchInput { swipeRight() }
        until { app("Alpha Video").saved.triaged }
        card("Bravo Game").performTouchInput { swipeLeft() }
        until { vm.state.value.binned.map { it.title } == listOf("Bravo Game") }
        compose.onNodeWithContentDescription("Undo last swipe").performClick()
        until { vm.state.value.binned.isEmpty() }
        card("Bravo Game").performTouchInput { swipeRight() }
        until { app("Bravo Game").saved.triaged }
        card("Charlie Notes").performTouchInput { swipeLeft() }
        until { vm.state.value.binned.map { it.title } == listOf("Charlie Notes") }

        // Second pass: Media to the left, Gaming to the right.
        compose.waitForIdle()
        card("Alpha Video").performTouchInput { swipeLeft() }
        until { app("Alpha Video").saved.categorised }
        card("Bravo Game").performTouchInput { swipeRight() }
        until { app("Bravo Game").saved.categorised }
        assertEquals(Category.MEDIA, app("Alpha Video").category)
        assertEquals(Category.GAMING, app("Bravo Game").category)
        compose.onNodeWithText("All sorted").assertIsDisplayed()
        compose.onNodeWithText("Charlie Notes").assertIsDisplayed()
    }
}
