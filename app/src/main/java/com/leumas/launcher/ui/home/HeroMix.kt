package com.leumas.launcher.ui.home

import com.leumas.launcher.data.live.GameState
import com.leumas.launcher.data.settings.HeroSource
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.HomeState

/**
 * What the hero cycles through: a bit of each chosen source in turn, so neighbours differ. How often
 * Nuvio and MeeTube are opened decides which gets more of the new things.
 */
fun heroMix(state: HomeState): List<HomeItem> {
    val on = state.settings.hero
    fun opens(pkg: String?) = (state.apps + state.binned).firstOrNull { it.packageName == pkg }?.saved?.launchCount ?: 0
    val nuvio = opens(state.nuvioPackage)
    val meeTube = opens(state.meeTubePackage)
    val teams = state.settings.teams.map { it.key }.toSet()
    val matches = state.games.filter { it.game.state != GameState.FINISHED && it.game.has(teams) }
    val soon = matches.any { it.game.state == GameState.LIVE || it.game.start < state.now + 86_400_000L }

    val lists = buildMap<HeroSource, List<HomeItem>> {
        // Until apps are starred, the ones opened most stand in.
        put(HeroSource.FAVOURITES, state.favourites.take(6).ifEmpty { state.apps.filter { it.saved.launchCount > 0 }.take(3) })
        put(HeroSource.RECENT, state.recents.take(4))
        put(HeroSource.CONTINUE, state.watching.take(3))
        put(HeroSource.TEAMS, matches.take(4))
        put(HeroSource.RELEASES, state.releases.take(if (nuvio >= meeTube) 6 else 3))
        put(HeroSource.VIDEOS, state.videos.take(if (meeTube >= nuvio) 5 else 3))
        put(HeroSource.NEWS, state.news.take(5))
        put(HeroSource.MUSIC, state.music.take(if (meeTube >= nuvio) 3 else 2))
    }
    val fresh = listOf(HeroSource.RELEASES, HeroSource.VIDEOS).let { if (meeTube > nuvio) it.reversed() else it }
    val order = buildList {
        if (soon) add(HeroSource.TEAMS)
        add(HeroSource.FAVOURITES)
        add(HeroSource.NEWS)
        add(fresh[0])
        add(HeroSource.CONTINUE)
        if (!soon) add(HeroSource.TEAMS)
        add(fresh[1])
        add(HeroSource.RECENT)
        add(HeroSource.MUSIC)
    }.filter { it in on }.map { lists.getValue(it) }
    return (0 until (order.maxOfOrNull { it.size } ?: 0)).flatMap { i -> order.mapNotNull { it.getOrNull(i) } }.distinctBy { it.key }.take(18)
}
