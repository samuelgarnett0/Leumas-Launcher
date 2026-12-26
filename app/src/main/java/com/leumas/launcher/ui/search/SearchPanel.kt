package com.leumas.launcher.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.leumas.launcher.data.art.TitleMatch
import com.leumas.launcher.data.search.SearchSource
import com.leumas.launcher.data.search.StoreApp
import com.leumas.launcher.ui.HomeActions
import com.leumas.launcher.ui.HomeItem
import com.leumas.launcher.ui.HomeState
import com.leumas.launcher.ui.Overlay
import com.leumas.launcher.ui.Posture
import com.leumas.launcher.ui.SearchState
import com.leumas.launcher.ui.components.ChannelCard
import com.leumas.launcher.ui.components.CoverCard
import com.leumas.launcher.ui.components.GameCard
import com.leumas.launcher.ui.components.GlassField
import com.leumas.launcher.ui.components.LocalHaze
import com.leumas.launcher.ui.components.Pill
import com.leumas.launcher.ui.components.PosterCard
import com.leumas.launcher.ui.components.ReleaseCard
import com.leumas.launcher.ui.components.WatchingCard
import com.leumas.launcher.ui.components.frosted
import com.leumas.launcher.ui.components.glass
import com.leumas.launcher.ui.home.DOCK_GAP
import com.leumas.launcher.ui.home.DOCK_HEIGHT
import com.leumas.launcher.ui.home.SearchIcon
import com.leumas.launcher.ui.theme.Ink
import com.leumas.launcher.ui.theme.Periwinkle
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** Where a search can be carried on, in the app it belongs to. */
interface SearchActions {
    fun searchFor(words: String)
    fun searchGoogle(words: String)
    fun searchStore(words: String)
    fun searchMeeTube(words: String)
}

/**
 * The search bar, floating just above the dock (or above the keyboard while typing), with a row for each place
 * searched above it. A row's title carries the search on in its own app.
 */
@Composable
fun SearchPanel(state: HomeState, search: SearchState, posture: Posture, actions: HomeActions, go: SearchActions) {
    val typing = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { typing.requestFocus() } }
    // Kept here as well, since what comes back through the search is a moment behind fast typing.
    var text by remember { mutableStateOf(search.words) }
    val words = search.words.trim()
    val wanted = TitleMatch.normalise(words)
    val side = if (posture.unfolded) 24.dp else 16.dp
    fun matches(text: String?) = text != null && wanted.isNotEmpty() && wanted in TitleMatch.normalise(text)

    val apps = if (wanted.isEmpty()) state.recents else state.apps.filter { matches(it.title) || matches(it.app.label) }
        .sortedByDescending { TitleMatch.normalise(it.title).startsWith(wanted) }
    val list = rememberLazyListState()
    LaunchedEffect(words) { list.scrollToItem(0) }
    val haze = LocalHaze.current
    val dock = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + DOCK_GAP + DOCK_HEIGHT
    val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding()

    Column(
        Modifier.fillMaxSize()
            .then(
                if (haze == null) Modifier.background(Ink.copy(alpha = 0.94f))
                else Modifier.hazeEffect(haze, HazeStyle(backgroundColor = Color.Black, tint = HazeTint(Color.Black.copy(alpha = 0.62f)), blurRadius = 36.dp, noiseFactor = 0f)),
            )
            .pointerInput(Unit) { detectTapGestures { actions.show(Overlay.None) } }
            .statusBarsPadding().padding(bottom = maxOf(dock, keyboard) + 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Few results sit low, by the bar; many fill the screen.
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, PaddingValues(top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.Bottom)) {
            results(state, search, words, apps, side, ::matches, actions, go)
        }
        Box(Modifier.height(3.dp).widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 36.dp)) {
            if (search.found.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = Periwinkle, trackColor = Color.Transparent)
        }
        Box(Modifier.padding(horizontal = 14.dp).widthIn(max = 560.dp).frosted(RoundedCornerShape(18.dp), Color(0xFF1C1C1E).copy(alpha = 0.55f))) {
            GlassField(
                text, { text = it; go.searchFor(it) }, "Search apps, the web and more", Modifier.focusRequester(typing), SearchIcon, action = ImeAction.Search,
                onDone = {
                    // An app whose name starts this way opens; anything else is a question for Google.
                    val app = apps.firstOrNull()?.takeIf { wanted.isNotEmpty() && TitleMatch.normalise(it.title).startsWith(wanted) }
                    if (app != null) actions.open(app) else if (words.isNotEmpty()) go.searchGoogle(words)
                },
            )
        }
    }
}

private fun LazyListScope.results(
    state: HomeState, search: SearchState, words: String, apps: List<HomeItem.App>, side: Dp, matches: (String?) -> Boolean, actions: HomeActions, go: SearchActions,
) {
    fun on(source: SearchSource) = words.isNotEmpty() && source.name !in state.settings.searchOff
    val found = search.found

    if (apps.isNotEmpty()) shelf("apps", if (words.isEmpty()) "Recent apps" else "On this phone", null, side) {
        items(apps.take(24), key = { it.key }) { app ->
            Named(app.title, null, 84.dp, Modifier.animateItem()) { PosterCard(app, false, { actions.open(app) }, { actions.menu(app) }, it.aspectRatio(2f / 3f), caption = false) }
        }
    }
    if (on(SearchSource.GOOGLE)) shelf("google", "Google", { go.searchGoogle(words) }, side) {
        item(key = "words") { Pill(words, icon = SearchIcon, selected = true) { go.searchGoogle(words) } }
        items(found.google.distinct(), key = { "s:$it" }) { s -> Pill(s) { go.searchGoogle(s) } }
    }
    if (on(SearchSource.STORE)) {
        val mine = state.apps.map { TitleMatch.normalise(TitleMatch.shortName(it.app.label)) }.toSet()
        shelf("store", "Play Store", { go.searchStore(words) }, side) {
            val offers = found.store.filterNot { TitleMatch.normalise(TitleMatch.shortName(it.name)) in mine }.distinctBy { it.name }
            if (offers.isEmpty()) item(key = "all") { Pill("Search the Play Store") { go.searchStore(words) } }
            items(offers, key = { it.name }) { app -> StoreCard(app) { go.searchStore(app.name) } }
        }
    }
    if (on(SearchSource.NUVIO) && state.nuvioPackage != null) {
        val watching = state.watching.filter { matches(it.title) }
        if (watching.isNotEmpty() || found.titles.isNotEmpty()) shelf("nuvio", "Nuvio", null, side) {
            items(watching.distinctBy { it.key }, key = { it.key }) { w -> WatchingCard(w, false, { actions.open(w) }, Modifier.size(200.dp, 141.dp)) }
            items(found.titles.map(HomeItem::Release).distinctBy { it.key }, key = { it.key }) { t ->
                Named(t.title, listOfNotNull(if (t.info.type == "series") "Series" else "Film", t.info.years).joinToString("  "), 94.dp) { ReleaseCard(t, null, null, false, { actions.open(t) }, it.aspectRatio(2f / 3f)) }
            }
        }
    }
    if (on(SearchSource.TV)) {
        // Channels by name, and those showing something that matches now.
        val known = state.channels + state.groupChannels.values.flatten()
        val channels = (known.filter { matches(it.title) || matches(it.now?.title) } + found.channels.map { ch -> known.firstOrNull { it.channel.link == ch.link } ?: HomeItem.Channel(ch, null, null) })
            .distinctBy { it.channel.link }.take(20)
        val games = state.games.filter { matches(it.title) || matches(it.game.league.name) }
        if (channels.isNotEmpty() || games.isNotEmpty()) shelf("tv", "Live TV and matches", { actions.show(Overlay.LiveTv) }, side) {
            items(games.distinctBy { it.key }, key = { it.key }) { g -> GameCard(g, state.settings.hideScores, false, { actions.open(g) }, Modifier.size(200.dp, 113.dp)) }
            items(channels, key = { "ch:" + it.channel.link }) { ch -> ChannelCard(ch, state.now, false, { actions.open(ch) }, Modifier.size(200.dp, 113.dp)) }
        }
    }
    if (on(SearchSource.MEETUBE) && state.meeTubePackage != null) {
        shelf("meetube", "MeeTube", { go.searchMeeTube(words) }, side) {
            item(key = "words") { Pill(words, icon = SearchIcon, selected = true) { go.searchMeeTube(words) } }
            items(found.videoWords.distinct(), key = { "s:$it" }) { s -> Pill(s) { go.searchMeeTube(s) } }
        }
        val videos = state.videos.filter { matches(it.title) || matches(it.video.subtitle) }
        val songs = found.songs.map { HomeItem.Video(it, music = true) }.filter { s -> videos.none { it.key == s.key } }
        if (videos.isNotEmpty() || songs.isNotEmpty()) item(key = "songs") {
            LazyRow(contentPadding = PaddingValues(horizontal = side), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items((videos + songs).distinctBy { it.key }, key = { it.key }) { v -> Named(v.title, v.video.subtitle, 112.dp) { CoverCard(v, false, { actions.open(v) }, it.aspectRatio(1f)) } }
            }
        }
    }
}

/** One place searched. [more] carries the search on there. */
private fun LazyListScope.shelf(key: String, title: String, more: (() -> Unit)?, side: Dp, content: LazyListScope.() -> Unit) = item(key = key) {
    Column {
        Row(
            Modifier.padding(horizontal = side - 8.dp).clip(RoundedCornerShape(12.dp))
                .then(if (more != null) Modifier.clickable(role = Role.Button, onClickLabel = "See everything in $title", onClick = more) else Modifier).height(44.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            if (more != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(22.dp), tint = Color.White.copy(alpha = 0.45f))
        }
        LazyRow(contentPadding = PaddingValues(horizontal = side), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun Named(title: String, detail: String?, width: Dp, modifier: Modifier = Modifier, card: @Composable (Modifier) -> Unit) {
    Column(modifier.width(width)) {
        card(Modifier.fillMaxWidth())
        // The card itself is read out with its name.
        Text(title, Modifier.padding(top = 6.dp).clearAndSetSemantics { }, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!detail.isNullOrBlank()) Text(detail, Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StoreCard(app: StoreApp, onClick: () -> Unit) {
    Row(
        Modifier.width(232.dp).glass(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClickLabel = "Find it in the Play Store", onClick = onClick).padding(10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        AsyncImage(app.icon, null, Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.1f)), contentScale = ContentScale.Crop)
        Column {
            Text(app.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(app.maker, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
