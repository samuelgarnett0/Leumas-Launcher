package com.leumas.launcher

import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.unit.dp
import com.leumas.launcher.data.Troubles
import com.leumas.launcher.data.media.CatalogueLink
import com.leumas.launcher.data.settings.DockItem
import com.leumas.launcher.data.settings.Folder
import com.leumas.launcher.data.settings.HomeRow
import com.leumas.launcher.data.settings.LauncherSettings
import com.leumas.launcher.data.settings.RowKind
import com.leumas.launcher.data.settings.WidgetSpot
import com.leumas.launcher.data.settings.arranged
import com.leumas.launcher.data.settings.shifted
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.art.page
import com.leumas.launcher.ui.home.folderWidth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = LauncherApp::class)
class ArrangeTest {
    private val app get() = ApplicationProvider.getApplicationContext<LauncherApp>()

    @Test fun `an order set by hand holds, and new things go last`() {
        val key = { s: String -> s }
        assertEquals(listOf("c", "a", "b", "d"), listOf("a", "b", "c", "d").arranged(listOf("c", "gone", "a"), key))
        assertEquals(listOf("a", "b"), listOf("a", "b").arranged(emptyList(), key))
        assertEquals(listOf("b", "c", "a"), listOf("a", "b", "c").shifted(0, 2))
        assertEquals(listOf("a"), listOf("a").shifted(0, 1))
    }

    @Test fun `nothing is saved twice`() {
        val link = CatalogueLink("https://a.test/x.json", "X")
        val twice = LauncherSettings(
            rows = listOf(HomeRow(RowKind.APPS, "r", apps = listOf("a.b", "a.b"), widgets = List(2) { WidgetSpot(1, 100, 100) }, groups = listOf("UK", "UK")), HomeRow(RowKind.APPS, "r")),
            folders = listOf(Folder("f", "F", "r", apps = listOf("a.b", "a.b"), lists = listOf(link, link))), dock = DockItem.START + DockItem.START,
        ).tidy()
        assertEquals(listOf("a.b"), twice.rows.single().apps)
        assertEquals(1, twice.rows.single().widgets.size)
        assertEquals(listOf("UK"), twice.rows.single().groups)
        assertEquals(listOf(link), twice.folders.single().lists)
        assertEquals(DockItem.START, twice.dock)
    }

    @Test fun `a binder is as wide as its card and the edges behind it`() {
        val apps = Samples.apps(sorted = true)
        fun wide(n: Int, cover: String = Folder.BINDER) = folderWidth(HomeItem.Folder(Folder("f", "F", "MEDIA", cover = cover), apps.take(n)), 126.dp)
        assertEquals(126.dp, wide(3, ""))
        assertEquals(126.dp, wide(1))
        assertEquals(189.dp, wide(2)) // a centimetre more
        assertEquals(252.dp, wide(3))
        assertEquals(252.dp, wide(5)) // the same room, thinner edges
        assertEquals(252.dp, wide(7))
        fun set(most: Int, depth: Int?) = folderWidth(HomeItem.Folder(Folder("f", "F", "MEDIA", cover = Folder.BINDER, most = most, depth = depth), apps.take(7)), 126.dp)
        assertEquals(166.dp, set(3, 20))
        assertEquals(126.dp, set(8, 0)) // only the front one
        assertEquals(189.dp, set(-4, 900)) // whatever was saved, it still draws
    }

    @Test fun `a web page that dies doesn't take the launcher with it`() {
        var lost = 0
        val view = page(app, {}, { lost++ })
        assertTrue(shadowOf(view).webViewClient.onRenderProcessGone(view, mock(RenderProcessGoneDetail::class.java)))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(1, lost)
        view.destroy()
    }

    @Test fun `a large photo is kept small, and anything else is turned down`() {
        val photo = java.io.ByteArrayOutputStream().also { android.graphics.Bitmap.createBitmap(3000, 2000, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
        val folder = java.io.File(app.cacheDir, "kept")
        val size = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(com.leumas.launcher.ui.keepPicture(photo, folder, 900)!!, size)
        assertEquals(1350 to 900, size.outWidth to size.outHeight)
        assertEquals(null, com.leumas.launcher.ui.keepPicture("not a picture".toByteArray(), folder, 900))
    }

    @Test fun `problems are kept without any links`() {
        Troubles.clear(app)
        Troubles.note(app, IllegalStateException("bad http://tv.test:80/get.php?username=me&password=secret here", RuntimeException("why")))
        repeat(7) { Troubles.note(app, RuntimeException("number $it")) }
        val kept = Troubles.read(app)
        assertEquals(5, kept.size)
        assertTrue("number 6" in kept.first())
        Troubles.clear(app)
        Troubles.note(app, IllegalStateException("bad http://tv.test:80/get.php?username=me&password=secret here", RuntimeException("why")))
        val report = Troubles.report(Troubles.gather(app))
        assertFalse("secret" in report || "tv.test" in report)
        assertTrue("(link) here" in report && "because of RuntimeException: why" in report)
        Troubles.clear(app)
    }
}
