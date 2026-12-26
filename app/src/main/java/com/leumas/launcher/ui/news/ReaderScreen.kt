package com.leumas.launcher.ui.news

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.leumas.launcher.data.news.Article
import com.leumas.launcher.data.news.Block
import com.leumas.launcher.data.news.Page
import com.leumas.launcher.data.news.Span
import com.leumas.launcher.ui.components.GlassIconButton
import com.leumas.launcher.ui.components.Pill
import com.leumas.launcher.ui.components.ProgressLine
import com.leumas.launcher.ui.theme.Periwinkle

/** The story that's open. Without a [page] once [loading] is done, there's none that can be shown here. */
data class ReaderState(val article: Article, val page: Page? = null, val loading: Boolean = true, val offline: Boolean = false)

val TEXT_SIZES = listOf(0.85f, 1f, 1.15f, 1.3f, 1.5f)

/** One article, with nothing else on the page. */
@Composable
fun ReaderScreen(state: ReaderState, now: Long, saved: Boolean, size: Float, actions: NewsActions, onSize: (Float) -> Unit, onFinished: () -> Unit, openLink: (String) -> Unit, onClose: () -> Unit) {
    val article = state.article
    val page = state.page
    val context = LocalContext.current
    key(article.link) {
        val list = rememberLazyListState()
        val along by remember {
            derivedStateOf {
                val info = list.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()
                if (last == null || info.totalItemsCount < 3) 0f
                else ((last.index + ((info.viewportEndOffset - last.offset).toFloat() / last.size.coerceAtLeast(1)).coerceIn(0f, 1f)) / info.totalItemsCount).coerceIn(0f, 1f)
            }
        }
        // One that fits on the screen isn't finished just by being opened.
        LaunchedEffect(page != null && along > 0.9f) { if (page != null && along > 0.9f) { kotlinx.coroutines.delay(8_000L.coerceAtMost(page.minutes * 6_000L)); onFinished() } }
        Column(Modifier.fillMaxSize().background(Color(0xFF0B0C10)).pointerInput(Unit) { detectTapGestures { } }.safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                GlassIconButton(Icons.Rounded.Close, "Close", onClick = onClose)
                Text(article.source, Modifier.weight(1f).padding(horizontal = 4.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                GlassIconButton(Icons.Rounded.FormatSize, "Text size", bare = true) { onSize(TEXT_SIZES[(TEXT_SIZES.indexOfFirst { it >= size - 0.01f } + 1) % TEXT_SIZES.size]) }
                GlassIconButton(if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, if (saved) "Remove from Saved" else "Save", bare = true) { actions.save(article, !saved) }
                GlassIconButton(Icons.Rounded.Share, "Share", bare = true) { context.share(article) }
                GlassIconButton(Icons.Rounded.Language, "Open the website", bare = true) { openLink(article.link) }
            }
            ProgressLine(if (page == null) 0f else along, color = Periwinkle)
            SelectionContainer(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = 22.dp, bottom = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    // Lines much longer than this are hard to follow on the big screen.
                    val width = Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 22.dp)
                    item {
                        Column(width, Arrangement.spacedBy(12.dp)) {
                            Text(page?.title?.ifBlank { null } ?: article.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge.sized(size))
                            Text(
                                listOfNotNull(page?.byline, ago(article.at, now), page?.let { "${it.minutes} min read" }).joinToString("  ·  "),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            (page?.picture ?: article.picture)?.let {
                                AsyncImage(it, null, Modifier.padding(top = 6.dp, bottom = 12.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.06f)), contentScale = ContentScale.Crop)
                            }
                        }
                    }
                    if (page == null) item {
                        Column(width, Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                            if (article.summary.isNotBlank()) Text(article.summary, Modifier.fillMaxWidth(), style = body(size))
                            if (state.loading) CircularProgressIndicator(Modifier.padding(20.dp), color = Color.White)
                            else {
                                Text(if (state.offline) "The rest couldn't be fetched. The site may be down, or not let other apps read it." else "This page can't be shown in reading mode.", Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Pill("Try again") { actions.read(article) }
                                    Pill("Open the website", selected = true) { openLink(article.link) }
                                }
                            }
                        }
                    }
                    else {
                        items(page.blocks) { block -> BlockView(block, size, openLink, width) }
                        item {
                            Column(width.padding(top = 26.dp), Arrangement.spacedBy(12.dp)) {
                                if (page.partial) Text("${article.source.ifBlank { "This site" }} may only show part of this story to everyone.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Pill("Open the website") { openLink(article.link) }
                                    Pill("More like this") { actions.more(article) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun TextStyle.sized(by: Float) = copy(fontSize = fontSize * by, lineHeight = lineHeight * by)
@Composable private fun body(size: Float) = MaterialTheme.typography.bodyLarge.let { it.copy(fontSize = it.fontSize * 1.09f * size, lineHeight = it.fontSize * 1.72f * size) }

@Composable
private fun BlockView(block: Block, size: Float, openLink: (String) -> Unit, width: Modifier) {
    when (block) {
        is Block.Picture -> Column(width.padding(vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
            AsyncImage(block.url, block.caption, Modifier.fillMaxWidth().heightIn(min = 60.dp, max = 620.dp).clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.FillWidth)
            if (block.caption != null) Text(block.caption, style = MaterialTheme.typography.bodySmall.sized(size), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        is Block.Text -> {
            val words = remember(block) { styled(block.spans, openLink) }
            when (block.kind) {
                Block.Kind.BODY -> Text(words, width.padding(vertical = 9.dp), style = body(size), color = Color.White.copy(alpha = 0.92f))
                Block.Kind.HEADING -> Text(words, width.padding(top = 22.dp, bottom = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge.sized(size))
                Block.Kind.QUOTE -> Row(width.padding(vertical = 10.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(Periwinkle))
                    Text(words, style = body(size).copy(fontStyle = FontStyle.Italic), color = Color.White.copy(alpha = 0.85f))
                }
                Block.Kind.BULLET, Block.Kind.NUMBER -> Row(width.padding(vertical = 5.dp), Arrangement.spacedBy(12.dp)) {
                    Text(if (block.kind == Block.Kind.NUMBER) "${block.number}." else "•", style = body(size), color = Periwinkle)
                    Text(words, style = body(size), color = Color.White.copy(alpha = 0.92f))
                }
                Block.Kind.CODE -> Text(words, width.padding(vertical = 9.dp), style = body(size * 0.85f).copy(fontFamily = FontFamily.Monospace), color = Color.White.copy(alpha = 0.85f))
            }
        }
    }
}

private fun styled(spans: List<Span>, openLink: (String) -> Unit): AnnotatedString = buildAnnotatedString {
    for (s in spans) {
        val look = SpanStyle(fontWeight = if (s.bold) FontWeight.SemiBold else null, fontStyle = if (s.italic) FontStyle.Italic else null)
        if (s.link == null) withStyle(look) { append(s.text) }
        else withLink(LinkAnnotation.Clickable(s.link, TextLinkStyles(SpanStyle(color = Periwinkle))) { openLink(s.link) }) { withStyle(look) { append(s.text) } }
    }
}
