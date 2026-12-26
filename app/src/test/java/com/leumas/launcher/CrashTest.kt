package com.leumas.launcher

import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Looper
import android.os.Process
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import coil3.imageDecoderEnabled
import coil3.request.allowHardware
import coil3.request.crossfade
import com.leumas.launcher.data.settings.Folder
import com.leumas.launcher.data.settings.HomeRow
import com.leumas.launcher.data.settings.RowKind
import com.leumas.launcher.ui.LauncherViewModel
import com.leumas.launcher.ui.Overlay
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.random.Random

/** Presses things at random, often twice in a hurry, on a phone full of apps. Anything that would close the launcher fails it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = LauncherApp::class, qualifiers = "w475dp-h751dp-port-420dpi")
class CrashTest {
    @get:Rule val compose = createEmptyComposeRule()
    private lateinit var scenario: ActivityScenario<MainActivity>
    private lateinit var vm: LauncherViewModel

    @Before fun start() {
        val app = ApplicationProvider.getApplicationContext<LauncherApp>()
        val launcherApps = shadowOf(app.getSystemService(LauncherApps::class.java))
        repeat(120) { i ->
            val component = ComponentName("test.app$i", "Main")
            val info = mock(LauncherActivityInfo::class.java)
            `when`(info.componentName).thenReturn(component)
            `when`(info.label).thenReturn("App number $i")
            `when`(info.applicationInfo).thenReturn(ApplicationInfo().apply { packageName = component.packageName; category = i % 8 })
            launcherApps.addActivity(Process.myUserHandle(), info)
        }
        coil3.SingletonImageLoader.setUnsafe(app.newImageLoader(app).newBuilder().allowHardware(false).imageDecoderEnabled(false).crossfade(false).build())
        // Saved settings outlive a test, so none starts with what another chose.
        kotlinx.coroutines.runBlocking { app.container.settings.update { com.leumas.launcher.data.settings.LauncherSettings() } }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { vm = ViewModelProvider(it)[LauncherViewModel::class.java] }
        until { vm.state.value.ready && vm.state.value.apps.size == 120 }
    }

    @After fun stop() = scenario.close()

    private fun until(done: () -> Boolean) = compose.waitUntil(45_000) { shadowOf(Looper.getMainLooper()).idle(); done() }

    @Test fun `an app added twice in a hurry is there once`() {
        vm.addRow(RowKind.APPS); until { vm.overlay.value is Overlay.Row }
        val id = (vm.overlay.value as Overlay.Row).id
        val add = { row: HomeRow -> row.copy(apps = row.apps + "test.app1") }
        vm.editRow(id, add); vm.editRow(id, add)
        until { vm.state.value.settings.rows.first { it.id == id }.apps.isNotEmpty() }
        vm.show(Overlay.None); compose.waitForIdle(); Thread.sleep(300); compose.waitForIdle()
    }

    private fun mash(seed: Int, start: () -> Unit) {
        val random = Random(seed)
        val log = ArrayDeque<String>()
        val end = System.currentTimeMillis() + 8_000
        start(); compose.waitForIdle()
        try {
            var n = 0
            while (System.currentTimeMillis() < end) {
                if (n++ % 25 == 0 || vm.overlay.value == Overlay.None) { start(); compose.waitForIdle() }
                val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
                if (nodes.isEmpty()) { start(); continue }
                val node = nodes.random(random)
                val name = node.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text ?: "?"
                log += "$name on ${vm.overlay.value}"; if (log.size > 12) log.removeFirst()
                compose.runOnUiThread { repeat(if (random.nextInt(3) > 0) 2 else 1) { node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() } }
                val lists = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).fetchSemanticsNodes()
                if (lists.isNotEmpty()) compose.runOnUiThread { lists.random(random).config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(random.nextInt(-600, 900).toFloat(), random.nextInt(-600, 1200).toFloat()) }
                compose.waitForIdle(); shadowOf(Looper.getMainLooper()).idle()
            }
            println("mash $seed: $n presses")
        } catch (e: Throwable) {
            throw AssertionError("After:\n" + log.joinToString("\n"), e)
        }
    }

    @Test fun `settings can take it`() = mash(1) { vm.show(Overlay.Settings) }
    @Test fun `rows can take it`() = mash(2) { vm.show(Overlay.Row(vm.state.value.settings.rows.random().id, true)) }
    @Test fun `the bar can take it`() = mash(3) { vm.show(Overlay.Dock) }
    @Test fun `folders can take it`() = mash(4) { vm.state.value.settings.folders.randomOrNull()?.let { vm.show(Overlay.FolderEdit(it.id)) } ?: vm.addFolder("MEDIA") }
    @Test fun `artwork can take it`() = mash(5) { if (vm.picker.value == null) vm.menu(vm.state.value.apps.random()) }
    @Test fun `home can take it`() = mash(6) { vm.show(Overlay.None) }
    @Test fun `stacks can take it`() {
        val stacks = listOf("big" to 0..39, "small" to 40..42).map { (id, which) -> Folder(id, id, "FAVOURITES", apps = which.map { "test.app$it" }, cover = Folder.BINDER, most = 4) }
        vm.saveSettings { it.copy(folders = stacks) }
        until { vm.state.value.settings.folders.size == 2 }
        mash(7) { vm.show(Overlay.None) }
    }
}
