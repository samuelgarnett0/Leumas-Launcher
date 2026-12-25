package com.leumas.launcher

import com.leumas.launcher.data.apps.CategoryClassifier
import com.leumas.launcher.data.art.TitleMatch
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.sorter.SortDecision
import com.leumas.launcher.ui.sorter.SortSession
import com.leumas.launcher.ui.sorter.Swipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SortingTest {
    /** Saves a decision the way the database does. */
    private fun List<HomeItem.App>.apply(d: SortDecision?): List<HomeItem.App> = when (d) {
        is SortDecision.KeepOrBin -> map { if (it.key == d.app.key) it.copy(saved = it.saved.copy(triaged = true, hidden = d.bin)) else it }.filterNot { it.saved.hidden }
        is SortDecision.File -> map { if (it.key == d.app.key) it.copy(saved = it.saved.copy(categorised = true, category = d.category.name)) else it }
        else -> this
    }

    @Test fun `every app ends up binned or filed, whatever is swiped`() {
        for (seed in 0..30) {
            val random = java.util.Random(seed.toLong())
            val session = SortSession()
            var apps = Samples.apps()
            var swipes = 0
            while (true) {
                session.advance(apps)
                val triage = session.toTriage(apps)
                val deck = triage.ifEmpty { session.round(apps) }
                if (deck.isEmpty()) break
                val options = if (triage.isNotEmpty()) listOf(Swipe.LEFT, Swipe.RIGHT) else Swipe.entries
                apps = apps.apply(session.swipe(deck.first(), triage.isNotEmpty(), options[random.nextInt(options.size)]))
                assertTrue("never ends", ++swipes < 100)
            }
            assertTrue(apps.all { it.saved.triaged && it.saved.categorised })
        }
    }

    @Test fun `neither comes back with the other two shelves, and undo puts it all back`() {
        val session = SortSession()
        val apps = Samples.apps().take(2).map { it.copy(saved = it.saved.copy(triaged = true)) }
        assertEquals(SortDecision.Later, session.swipe(apps[0], false, Swipe.UP))
        assertEquals(SortDecision.File(apps[1], Category.GAMING), session.swipe(apps[1], false, Swipe.RIGHT))
        session.advance(apps)
        assertTrue(session.lastRound)
        assertEquals(setOf(Category.DAILY, Category.TOOLS), setOf(session.left, session.right))
        assertEquals(listOf(apps[0]), session.round(apps))
        assertEquals(apps[1].saved, session.undo())
        assertFalse(session.lastRound)
        assertEquals(listOf(apps[1]), session.round(apps))
        assertEquals(apps[0].saved, session.undo())
        assertNull(session.undo())
    }

    @Test fun `first guesses`() {
        fun guess(pkg: String, label: String, declared: Int = -1) = CategoryClassifier.classify(pkg, label, declared, false)
        assertEquals(Category.MEDIA, guess("com.nuvio.livetv.mobile", "Nuvio + IPTV"))
        assertEquals(Category.MEDIA, guess("io.yash.meetube", "MeeTube"))
        assertEquals(Category.GAMING, guess("com.maker.thing", "Thing", android.content.pm.ApplicationInfo.CATEGORY_GAME))
        assertEquals(Category.DAILY, guess("uk.co.examplebank.app", "Example Banking"))
        assertEquals(Category.TOOLS, guess("com.sec.android.app.popupcalculator", "Calculator"))
    }

    @Test fun `titles match only the right thing`() {
        assertEquals(1.0, TitleMatch.score("Pokémon GO", "Pokemon Go"), 0.0)
        assertTrue(TitleMatch.score("Clash Royale", "Clash Royale: Arena") > 0.9)
        assertTrue(TitleMatch.score("Doom", "Doom 3") < 0.6)
        assertTrue(TitleMatch.score("Banking", "Bank Robber Simulator") < 0.3)
        assertEquals(listOf("Samsung Calculator"), TitleMatch.searchNames("Calculator", "com.sec.android.app.popupcalculator"))
        assertEquals("Google Maps", TitleMatch.searchNames("Maps", "com.google.android.apps.maps").first())
        assertTrue(TitleMatch.searchNames("Notes", "org.someone.notes").isEmpty())
    }
}
