package com.leumas.launcher.ui.art

import android.annotation.SuppressLint
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.leumas.launcher.data.db.ArtSlot
import com.leumas.launcher.ui.LauncherViewModel
import com.leumas.launcher.ui.PickerState
import com.leumas.launcher.ui.components.GlassIconButton
import com.leumas.launcher.ui.components.Pill
import com.leumas.launcher.ui.theme.Ink

private enum class Engine(val label: String, val search: String) {
    GOOGLE("Google Images", "https://www.google.com/search?udm=2&q="),
    BING("Bing Images", "https://www.bing.com/images/search?q="),
    PINTEREST("Pinterest", "https://www.pinterest.com/search/pins/?q="),
}

private val ArtSlot.words get() = when (this) { ArtSlot.GRID -> "poster"; ArtSlot.HERO -> "banner wallpaper"; ArtSlot.LOGO -> "logo png transparent" }

/** Image search without leaving the launcher: hold any picture on any page to use it. */
@Composable
fun WebArt(picker: PickerState, title: String, vm: LauncherViewModel) = Dialog({ vm.webArt(false) }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    var engine by remember { mutableStateOf(Engine.GOOGLE) }
    var held by remember { mutableStateOf<String?>(null) }
    var web by remember { mutableStateOf<WebView?>(null) }
    fun link(e: Engine) = e.search + Uri.encode("${picker.query.ifBlank { title }} ${picker.slot.words}")
    fun back() { when { held != null -> held = null; web?.canGoBack() == true -> web?.goBack(); else -> vm.webArt(false) } }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().background(Ink).safeDrawingPadding()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { back() }
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Engine.entries.forEach { e -> Pill(e.label, selected = engine == e) { engine = e; held = null; web?.loadUrl(link(e)) } }
            }
            GlassIconButton(Icons.Rounded.Close, "Close web search") { vm.webArt(false) }
        }
        AndroidView({ context -> page(context) { held = it }.also { web = it; it.loadUrl(link(engine)) } }, Modifier.weight(1f).fillMaxWidth(), onRelease = { it.destroy() })
        val picture = held
        if (picture == null) Text(
            "Hold a picture to use it. Open it first for the full size.", Modifier.padding(16.dp).align(Alignment.CenterHorizontally),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        ) else Row(Modifier.padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(72.dp).clip(RoundedCornerShape(12.dp))) { AsyncImage(picture, "The picture you held", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Use it for $title as a", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    listOf(ArtSlot.GRID to "Poster", ArtSlot.HERO to "Banner", ArtSlot.LOGO to "Logo").forEach { (slot, name) -> Pill(name, selected = slot == picker.slot) { vm.pinFromWeb(picture, slot) } }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled") // the search pages need it; nothing of the launcher's is exposed to them
private fun page(context: android.content.Context, onHold: (String) -> Unit) = WebView(context).apply {
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    webViewClient = object : WebViewClient() {
        // Stay on web pages: never hand a page's link to another app.
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.url.scheme != "https" && request.url.scheme != "http"
    }
    setOnLongClickListener {
        val hit = hitTestResult
        val image = hit.type == WebView.HitTestResult.IMAGE_TYPE || hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
        hit.extra?.takeIf { image && (it.startsWith("http") || it.startsWith("data:image/")) }?.let(onHold)
        image
    }
}
