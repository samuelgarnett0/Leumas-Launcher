package com.leumas.launcher

import android.content.ComponentName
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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.ui.LauncherViewModel
import com.leumas.launcher.ui.Overlay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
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
            `when`(info.applicationInfo).thenReturn(ApplicationInfo().apply { packageName = component.packageName; category = kind })
            launcherApps.addActivity(Process.myUserHandle(), info)
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { activity = it; vm = ViewModelProvider(it)[LauncherViewModel::class.java] }
        until { vm.state.value.ready && vm.state.value.apps.size == 3 }
    }

    @After fun stop() = scenario.close()

    private fun until(done: () -> Boolean) = compose.waitUntil(15_000) { shadowOf(Looper.getMainLooper()).idle(); done() }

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
        vm.show(Overlay.Drawer); compose.waitForIdle()
        compose.onNodeWithText("All apps").assertIsDisplayed()
        vm.back(); compose.waitForIdle()
        vm.menu(vm.state.value.apps.first()); compose.waitForIdle()
        compose.onNodeWithText("Change artwork").assertIsDisplayed(); shoot("app-picker-$tag")
        compose.onNodeWithContentDescription("Close").performClick()
        until { vm.picker.value == null }
    }

    @Test @Config(qualifiers = "w932dp-h704dp-land-420dpi") fun `every screen opens, unfolded`() = tour("unfolded")
    @Test @Config(qualifiers = "w475dp-h751dp-port-420dpi") fun `every screen opens, folded`() = tour("folded")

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
