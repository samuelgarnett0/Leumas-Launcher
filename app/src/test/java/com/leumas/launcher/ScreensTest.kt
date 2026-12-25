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
import coil3.imageDecoderEnabled
import com.leumas.launcher.icons.AppIconFetcher
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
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

    /** Nuvio's own bar, measured from its screenshots and source. If this fails, the bar jumps when Nuvio opens. */
    @Test @Config(qualifiers = COVER) fun `the dock is the size of Nuvio's bar, shrinks with it, and can be slid along`() {
        val state = Samples.home()
        val shown = ArrayList<Any>()
        val recording = object : HomeActions by actions { override fun show(overlay: com.leumas.launcher.ui.Overlay) { shown += overlay } }
        show(state) { HomeScreen(state, Posture(false), recording, emptyFlow(), true) }
        fun tab(name: String) = compose.onNodeWithContentDescription(name).getUnclippedBoundsInRoot()
        fun check(width: Float, height: Float) {
            assertEquals(width, (tab("More").right - tab("Home").left).value + 8, 1f)
            assertEquals(height, (tab("Home").bottom - tab("Home").top).value, 1f)
            assertEquals(751f - 14, tab("Home").bottom.value, 1f)
            assertEquals(475f / 2, (tab("More").right + tab("Home").left).value / 2, 1f)
        }
        check(400f, 64f)
        val page = compose.onAllNodes(hasScrollToIndexAction()).onFirst()
        page.performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.3f) }
        compose.waitForIdle(); check(359f, 48f)
        page.performTouchInput { swipeDown(startY = height * 0.4f, endY = height * 0.6f) }
        compose.waitForIdle(); check(400f, 64f)
        compose.onNodeWithContentDescription("Home").performTouchInput { swipe(center, center + androidx.compose.ui.geometry.Offset(width * 2f, 0f), 300) }
        compose.waitForIdle()
        assertEquals(listOf<Any>(com.leumas.launcher.ui.Overlay.Drawer()), shown)
    }

    @Test @Config(qualifiers = INNER) fun `held wide, the dock is Nuvio's small bar at the top`() {
        val state = Samples.home()
        show(state) { HomeScreen(state, Posture(true), actions, emptyFlow(), true) }
        val home = compose.onNodeWithContentDescription("Home").getUnclippedBoundsInRoot()
        assertEquals(48f, (home.bottom - home.top).value, 1f)
        assertEquals(10f, home.top.value, 1f)
        assertEquals(300f, (compose.onNodeWithContentDescription("More").getUnclippedBoundsInRoot().right - home.left).value + 8, 1f)
    }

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
