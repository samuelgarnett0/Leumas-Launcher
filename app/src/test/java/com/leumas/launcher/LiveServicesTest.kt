package com.leumas.launcher

import android.content.ComponentName
import androidx.test.core.app.ApplicationProvider
import com.leumas.launcher.data.apps.InstalledApp
import com.leumas.launcher.data.db.ArtSlot
import com.leumas.launcher.data.db.AppEntity
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.data.live.LEAGUES
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.io.File

/** Asks the real services, so it only runs on request: LIVE=1 ./gradlew testDebugUnitTest --tests '*LiveServicesTest*' */
@RunWith(RobolectricTestRunner::class)
@Config(application = LauncherApp::class)
class LiveServicesTest {
    private val c by lazy { ApplicationProvider.getApplicationContext<LauncherApp>().container }

    @Before fun onlyOnRequest() {
        assumeTrue(System.getenv("LIVE") == "1")
        ShadowLog.stream = System.out
    }

    @Test fun `every league answers`() = runBlocking {
        for (league in LEAGUES) {
            c.sports.refresh(setOf(league.id))
            println("${league.id}: " + c.sports.games.value.joinToString(limit = 2) { "${it.title} ${it.state} ${it.status} ${it.first?.score}-${it.second?.score}" })
        }
        assertTrue(ShadowLog.getLogsForTag("Sports").isNullOrEmpty())
        c.sports.refresh(LEAGUES.map { it.id }.toSet())
        assertTrue(c.sports.games.value.isNotEmpty())
    }

    @Test fun `artwork is found for games and everyday apps`() = runBlocking {
        val apps = listOf(
            Triple("Stardew Valley", "com.chucklefish.stardewvalley", Category.GAMING), Triple("WhatsApp", "com.whatsapp", Category.DAILY),
            Triple("Maps", "com.google.android.apps.maps", Category.DAILY), Triple("Spotify", "com.spotify.music", Category.MEDIA),
            Triple("Chrome", "com.android.chrome", Category.TOOLS), Triple("Monzo", "co.uk.getmondo", Category.DAILY),
        ).map { (name, pkg, category) -> InstalledApp(pkg, ComponentName(pkg, "Main"), name, false, category) to AppEntity(pkg, category.name) }
        c.database.apps().insertNew(apps.map { it.second })
        c.art.resolveMissing(apps)
        withTimeoutOrNull(45_000) { while (c.database.apps().observe().first().any { it.artCheckedAt == 0L }) delay(300) }
        val found = c.art.artwork.first()
        apps.forEach { (app, _) ->
            println("${app.label}: " + found.filter { it.packageName == app.packageName }.joinToString { "${it.slot} ${it.source} ${it.sourceUrl}" })
            found.filter { it.packageName == app.packageName }.forEach {
                File(it.localPath).copyTo(File("build/live/${app.label}-${it.slot}").apply { parentFile!!.mkdirs() }, overwrite = true)
            }
        }
        assertTrue(ArtSlot.entries.all { slot -> found.any { it.packageName == "com.chucklefish.stardewvalley" && it.slot == slot.name } })
        // Free services may turn a shared address away part-way, so one everyday app is enough.
        assertTrue(apps.drop(1).any { (app, _) -> found.any { it.packageName == app.packageName } })
        println("picker: " + c.art.browse("WhatsApp", "com.whatsapp", false).groupingBy { "${it.source} ${it.slot}" }.eachCount())
    }
}
