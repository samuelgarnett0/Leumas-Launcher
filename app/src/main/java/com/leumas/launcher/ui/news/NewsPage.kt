package com.leumas.launcher.ui.news

import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.leumas.launcher.data.news.Article
import com.leumas.launcher.data.news.NewsRepository
import com.leumas.launcher.data.news.NewsTaste
import com.leumas.launcher.data.news.NewsTopic
import com.leumas.launcher.ui.components.CentredNote
import com.leumas.launcher.ui.components.GlassIconButton
import com.leumas.launcher.ui.components.Pill
import com.leumas.launcher.ui.components.glass

/** All the news page shows. */
data class NewsState(
    val paper: NewsRepository.Paper = NewsRepository.Paper(), val taste: NewsTaste = NewsTaste(), val hidden: Set<String> = emptySet(),
    val loading: Boolean = false, val offline: Boolean = false,
)

interface NewsActions {
    fun read(article: Article)
    fun more(article: Article)
    fun less(article: Article)
    fun save(article: Article, on: Boolean)
    fun hideSource(source: String)
    fun refreshNews()
    fun newsSettings()
}

private const val FOR_YOU = "For you"
private const val SAVED = "Saved"

fun ago(at: Long, now: Long): String = if (now - at < 60_000) "Just now" else DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()

fun Context.share(article: Article) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, article.title).putExtra(Intent.EXTRA_TEXT, article.link)
    runCatching { startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** To the left of home: what they'd want to read first, then each section. */
@Composable
fun NewsPage(state: NewsState, now: Long, unfolded: Boolean, actions: NewsActions, goHome: () -> Unit) {
    val side = if (unfolded) 24.dp else 16.dp
    var tab by rememberSaveable { mutableStateOf(FOR_YOU) }
    // The sections there's something in, and anything followed.
    val tabs = remember(state.paper) {
        val present = state.paper.all.flatMap { it.topics }.toSet()
        listOf(FOR_YOU to FOR_YOU) + NewsTopic.entries.filter { it.name in present }.map { it.name to it.label } +
            (present - NewsTopic.entries.map { it.name }.toSet()).sorted().map { it to it } + (SAVED to SAVED)
    }
    val chosen = if (tabs.any { it.first == tab }) tab else FOR_YOU
    val gone = state.taste.gone.toSet()
    val shown = when (chosen) {
        FOR_YOU -> state.paper.mine
        SAVED -> state.taste.saved
        else -> state.paper.all.filter { chosen in it.topics }
    }.filter { chosen == SAVED || it.link !in gone && it.source !in state.hidden }
    val read = remember(state.taste.read) { state.taste.read.toSet() }
    val saved = remember(state.taste.saved) { state.taste.saved.map { it.link }.toSet() }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = side, end = side, top = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Text("News", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            GlassIconButton(Icons.Rounded.Tune, "Choose your news", onClick = actions::newsSettings)
            GlassIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Back to home", onClick = goHome)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = side, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(tabs, key = { it.first }) { (id, label) -> Pill(label, selected = id == chosen) { tab = id } }
        }
        PullToRefreshBox(state.loading && state.paper.all.isNotEmpty(), actions::refreshNews, Modifier.fillMaxSize()) {
            // A list of its own for each section, so one that's still gliding stops there and the next starts at its top.
            // Stories don't slide to new places either: with this many moving at once they'd be drawn over each other.
            key(chosen) { LazyVerticalStaggeredGrid(
                StaggeredGridCells.Fixed(if (unfolded) 2 else 1), Modifier.fillMaxSize(), rememberLazyStaggeredGridState(),
                contentPadding = PaddingValues(side, 0.dp, side, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 28.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp), verticalItemSpacing = 18.dp,
            ) {
                if (shown.isEmpty()) item(span = androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan.FullLine) {
                    when {
                        chosen == SAVED -> CentredNote("Nothing saved yet", "Save a story from its menu, or while you're reading it.")
                        state.loading -> CentredNote("Getting the news…", "")
                        state.offline -> CentredNote("The news couldn't be reached", "Pull down to try again.")
                        else -> CentredNote("Nothing here yet", "Choose some sections in Settings, then pull down.")
                    }
                }
                itemsIndexed(shown, key = { _, it -> it.link }) { i, article ->
                    Story(article, now, large = article.picture != null && (unfolded || i % 5 == 0), article.link in read, article.link in saved, actions, Modifier)
                }
            } }
        }
    }
}

@Composable
private fun Story(article: Article, now: Long, large: Boolean, read: Boolean, saved: Boolean, actions: NewsActions, modifier: Modifier) {
    val seen = if (read) 0.6f else 1f
    Box(modifier.fillMaxWidth().clickable(onClickLabel = "Read", role = Role.Button) { actions.read(article) }) {
        if (large) Column {
            Cover(article.picture, Modifier.fillMaxWidth().aspectRatio(16f / 9f).alpha(seen))
            Text(article.title, Modifier.padding(top = 12.dp).alpha(seen), style = MaterialTheme.typography.titleLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Foot(article, now, saved, actions)
        } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
            Column(Modifier.weight(1f)) {
                Text(article.title, Modifier.alpha(seen), style = MaterialTheme.typography.titleMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                Foot(article, now, saved, actions)
            }
            if (article.picture != null) Cover(article.picture, Modifier.size(108.dp, 84.dp).alpha(seen))
        }
    }
}

@Composable
private fun Cover(picture: String?, modifier: Modifier) =
    AsyncImage(picture, null, modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.07f)), contentScale = ContentScale.Crop)

@Composable
private fun Foot(article: Article, now: Long, saved: Boolean, actions: NewsActions) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(
        listOf(article.source, ago(article.at, now)).filter { it.isNotBlank() }.joinToString("  ·  "), Modifier.weight(1f),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    var open by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    Box {
        GlassIconButton(Icons.Rounded.MoreVert, "Options for this story", size = 44.dp, bare = true) { open = true }
        DropdownMenu(open, { open = false }) {
            @Composable fun line(text: String, go: () -> Unit) = DropdownMenuItem({ Text(text) }, { open = false; go() })
            line(if (saved) "Remove from Saved" else "Save") { actions.save(article, !saved) }
            line("More like this") { actions.more(article) }
            line("Less like this") { actions.less(article) }
            if (article.source.isNotBlank()) line("Hide ${article.source}") { actions.hideSource(article.source) }
            line("Share") { context.share(article) }
        }
    }
}
