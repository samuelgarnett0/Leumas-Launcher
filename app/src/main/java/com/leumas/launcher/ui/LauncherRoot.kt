package com.leumas.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leumas.launcher.ui.art.ArtPickerSheet
import com.leumas.launcher.ui.components.GlassSheet
import com.leumas.launcher.ui.components.LocalHaze
import com.leumas.launcher.ui.components.accentOf
import com.leumas.launcher.ui.components.channelColor
import com.leumas.launcher.ui.components.frosted
import com.leumas.launcher.ui.drawer.DrawerScreen
import com.leumas.launcher.ui.folder.FolderEditScreen
import com.leumas.launcher.ui.folder.FolderScreen
import com.leumas.launcher.ui.home.HomeScreen
import com.leumas.launcher.ui.live.LiveBrowserScreen
import com.leumas.launcher.ui.news.NewsPage
import com.leumas.launcher.ui.news.ReaderScreen
import com.leumas.launcher.ui.search.SearchPanel
import com.leumas.launcher.ui.settings.DockScreen
import com.leumas.launcher.ui.settings.RowScreen
import com.leumas.launcher.ui.settings.SettingsScreen
import com.leumas.launcher.ui.sorter.SorterScreen
import com.leumas.launcher.ui.theme.Periwinkle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.flow.collectLatest

val HomeItem?.accent: Color
    get() = when (this) {
        is HomeItem.App -> accentOf(saved.accent)
        is HomeItem.Channel -> channelColor(title)
        is HomeItem.Game -> accentOf(game.first?.color)
        is HomeItem.Video -> Color(0xFFFF2D55)
        is HomeItem.Release -> channelColor(title)
        is HomeItem.News -> channelColor(article.source)
        is HomeItem.Watching, is HomeItem.Widget, is HomeItem.Folder, null -> Periwinkle
    }

@Composable
fun LauncherRoot(vm: LauncherViewModel, posture: Posture, system: SystemHooks) {
    val state by vm.state.collectAsStateWithLifecycle()
    val overlay by vm.overlay.collectAsStateWithLifecycle()
    val picker by vm.picker.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val haze = remember { HazeState() }

    LaunchedEffect(Unit) { vm.messages.collectLatest { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(it, duration = if (it.length > 60) SnackbarDuration.Long else SnackbarDuration.Short) } }

    // Back never leaves the home screen; it only closes what's open.
    BackHandler { vm.back() }

    CompositionLocalProvider(LocalContentColor provides Color.White, LocalHaze provides haze) {
        Box(Modifier.fillMaxSize()) {
            // Behind an overlay, home is only a picture: no D-pad focus, nothing read aloud.
            val searching = overlay == Overlay.Search
            val covered = (overlay != Overlay.None && !searching) || picker != null
            Box(
                Modifier.fillMaxSize().hazeSource(haze)
                    .then(if (covered) Modifier.clearAndSetSemantics { } else Modifier)
                    .focusProperties { onEnter = { if (covered) cancelFocusChange() } }.focusGroup(),
            ) {
                HomeScreen(state, posture, vm, vm.goHome, active = overlay == Overlay.None, searching = searching, news = if (!state.settings.newsOn) null else { goHome ->
                    val news by vm.news.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) { vm.newsShown() }
                    NewsPage(news, state.now, posture.unfolded, vm, goHome)
                }) {
                    val search by vm.search.collectAsStateWithLifecycle()
                    SearchPanel(state, search, posture, vm, vm)
                }
            }

            // It keeps what it was opened with while it fades away.
            val drawer = remember { arrayOf(Overlay.Drawer()) }
            (overlay as? Overlay.Drawer)?.let { drawer[0] = it }
            FullOverlay(overlay is Overlay.Drawer) { DrawerScreen(state, posture, vm, drawer[0]) }
            FullOverlay(overlay == Overlay.LiveTv) {
                val live by vm.liveBrowser.collectAsStateWithLifecycle()
                LiveBrowserScreen(live, state, posture, vm)
            }
            FullOverlay(overlay == Overlay.Sorter, takesFocus = false) { SorterScreen(state, posture, vm) }
            val row = remember { arrayOf("") }
            (overlay as? Overlay.Row)?.let { row[0] = it.id }
            val folder = remember { arrayOf("") }
            (overlay as? Overlay.Folder)?.let { folder[0] = it.id }
            (overlay as? Overlay.FolderEdit)?.let { folder[0] = it.id }
            FullOverlay(overlay is Overlay.Folder) { FolderScreen(folder[0], state, posture, vm) }
            FullOverlay(overlay is Overlay.FolderEdit) { FolderEditScreen(folder[0], state, posture, vm) }
            FullOverlay(overlay == Overlay.Dock) { DockScreen(state, posture, vm) }
            FullOverlay(overlay is Overlay.Row) { RowScreen(row[0], state, posture, system, vm) }
            FullOverlay(overlay == Overlay.Reader) {
                val open by vm.reader.collectAsStateWithLifecycle()
                val news by vm.news.collectAsStateWithLifecycle()
                open?.let { r ->
                    ReaderScreen(
                        r, state.now, news.taste.saved.any { it.link == r.article.link }, state.settings.newsText, vm, { size -> vm.saveSettings { it.copy(newsText = size) } },
                        { vm.finishedReading(r.article) }, system::openLink, vm::back,
                    )
                }
            }
            FullOverlay(overlay == Overlay.Settings) {
                val live by vm.liveBrowser.collectAsStateWithLifecycle()
                SettingsScreen(state, live, posture, system, vm)
            }

            // The sheet keeps its last contents while it slides away.
            val shown = remember { arrayOfNulls<PickerState>(1) }
            picker?.let { shown[0] = it }
            GlassSheet(picker != null, posture.unfolded, vm::closeMenu) {
                (picker ?: shown[0])?.let { FocusHere { ArtPickerSheet(it, state, posture, vm) } }
            }

            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 92.dp)) { data ->
                Text(
                    data.visuals.message, Modifier.padding(horizontal = 20.dp).frosted(CircleShape).padding(horizontal = 20.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun FullOverlay(visible: Boolean, takesFocus: Boolean = true, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible, enter = fadeIn(tween(200)) + scaleIn(tween(260), initialScale = 0.96f), exit = fadeOut(tween(160)) + scaleOut(tween(180), targetScale = 0.97f),
    ) { if (takesFocus) FocusHere(content) else content() }
}

/** With a D-pad or keyboard, focus moves into what just opened. By touch nothing changes, so no keyboard pops up. */
@Composable
private fun FocusHere(content: @Composable () -> Unit) {
    val here = remember { FocusRequester() }
    val input = LocalInputModeManager.current
    LaunchedEffect(Unit) { if (input.inputMode == InputMode.Keyboard) runCatching { here.requestFocus() } }
    Box(Modifier.focusRequester(here).focusGroup()) { content() }
}
