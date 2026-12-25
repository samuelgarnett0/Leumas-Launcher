package com.leumas.launcher.data.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.browse.MediaBrowser
import android.net.Uri
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import com.leumas.launcher.data.apps.seamless
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** A video or song offered by MeeTube. */
data class MeeTubeItem(val videoId: String, val title: String, val subtitle: String?, val art: String?, val published: Long = 0, val short: Boolean = false)

/**
 * MeeTube's shelves, read through the media library it offers to car screens and other media
 * browsers, plus the shortcuts from its own icon menu.
 */
class MeeTubeConnector(private val context: Context) {
    private val _items = MutableStateFlow<List<MeeTubeItem>>(emptyList())
    /** What its Home page suggests, without anything already played. */
    val items: StateFlow<List<MeeTubeItem>> = _items

    fun packageFor(chosen: String): String? {
        val pm = context.packageManager
        fun has(pkg: String) = pkg.isNotBlank() && runCatching { pm.getApplicationInfo(pkg, 0).enabled }.getOrDefault(false)
        return chosen.takeIf(::has) ?: KNOWN.firstOrNull(::has)
            ?: pm.getInstalledApplications(0).firstOrNull { it.enabled && it.packageName.endsWith(".meetube") }?.packageName
    }

    suspend fun refresh(pkg: String?) {
        val service = pkg?.let(::browserService)
        if (service == null) {
            _items.value = emptyList()
            return
        }
        val found = withTimeoutOrNull(20_000) { withContext(Dispatchers.Main) { read(service) } }
        if (!found.isNullOrEmpty()) _items.value = found
    }

    private fun browserService(pkg: String): ComponentName? = context.packageManager
        .queryIntentServices(Intent("android.media.browse.MediaBrowserService").setPackage(pkg), 0)
        .firstOrNull { it.serviceInfo.exported }?.serviceInfo?.let { ComponentName(it.packageName, it.name) }

    /** The suggestions on its Home page that haven't been played yet; what was played, if it suggests nothing. */
    private suspend fun read(service: ComponentName): List<MeeTubeItem> {
        var browser: MediaBrowser? = null
        try {
            val connected = suspendCancellableCoroutine { done ->
                browser = MediaBrowser(context, service, object : MediaBrowser.ConnectionCallback() {
                    override fun onConnected() { if (done.isActive) done.resume(true) }
                    override fun onConnectionFailed() { if (done.isActive) done.resume(false) }
                    override fun onConnectionSuspended() { if (done.isActive) done.resume(false) }
                }, null).also { it.connect() }
            }
            val b = browser
            if (!connected || b == null) return emptyList()
            val folders = children(b, b.root).filter { it.isBrowsable }
            val recents = folders.firstOrNull { it.mediaId == RECENTS }?.let { children(b, RECENTS) }.orEmpty()
            val home = folders.firstOrNull()?.mediaId?.let { children(b, it) }.orEmpty()
            val played = recents.mapNotNull(::toItem).distinctBy { it.videoId }
            val known = played.map { it.videoId }.toSet()
            return home.filter { it.isPlayable }.mapNotNull(::toItem).distinctBy { it.videoId }.filter { it.videoId !in known }
                .ifEmpty { played }.take(20)
        } finally {
            browser?.disconnect()
        }
    }

    private suspend fun children(browser: MediaBrowser, id: String): List<MediaBrowser.MediaItem> = withTimeoutOrNull(8_000) {
        suspendCancellableCoroutine { done ->
            browser.subscribe(id, object : MediaBrowser.SubscriptionCallback() {
                override fun onChildrenLoaded(parentId: String, children: MutableList<MediaBrowser.MediaItem>) {
                    browser.unsubscribe(id)
                    if (done.isActive) done.resume(children.toList())
                }
                override fun onError(parentId: String) { if (done.isActive) done.resume(emptyList()) }
            })
        }
    }.orEmpty()

    /**
     * Songs for [words], from MeeTube itself: the search it offers car screens. Android's own media browser can't
     * search, so this uses the compatible one.
     */
    suspend fun search(pkg: String, words: String): List<MeeTubeItem> {
        val service = browserService(pkg) ?: return emptyList()
        return withTimeoutOrNull(12_000) {
            withContext(Dispatchers.Main) {
                var browser: MediaBrowserCompat? = null
                try {
                    val connected = suspendCancellableCoroutine { done ->
                        browser = MediaBrowserCompat(context, service, object : MediaBrowserCompat.ConnectionCallback() {
                            override fun onConnected() { if (done.isActive) done.resume(true) }
                            override fun onConnectionFailed() { if (done.isActive) done.resume(false) }
                            override fun onConnectionSuspended() { if (done.isActive) done.resume(false) }
                        }, null).also { it.connect() }
                    }
                    val b = browser
                    if (!connected || b == null) return@withContext emptyList()
                    suspendCancellableCoroutine { done ->
                        b.search(words, null, object : MediaBrowserCompat.SearchCallback() {
                            override fun onSearchResult(query: String, extras: Bundle?, items: MutableList<MediaBrowserCompat.MediaItem>) {
                                if (done.isActive) done.resume(items.mapNotNull { toItem(it.mediaId, it.description.title, it.description.subtitle, it.description.iconUri) }.distinctBy { it.videoId }.take(20))
                            }
                            override fun onError(query: String, extras: Bundle?) { if (done.isActive) done.resume(emptyList()) }
                        })
                    }
                } finally {
                    browser?.disconnect()
                }
            }
        }.orEmpty()
    }

    private fun toItem(mediaId: String?, title: CharSequence?, subtitle: CharSequence?, art: Uri?): MeeTubeItem? =
        videoId(mediaId)?.let { id -> title?.let { MeeTubeItem(id, it.toString(), subtitle?.toString(), artLink(art)) } }

    private fun toItem(item: MediaBrowser.MediaItem): MeeTubeItem? {
        val d = item.description
        return toItem(item.mediaId, d.title, d.subtitle, d.iconUri)
    }

    fun openVideo(pkg: String, videoId: String): Boolean = view(pkg, "https://www.youtube.com/watch?v=$videoId")
    fun openSearch(pkg: String, words: String): Boolean = view(pkg, "https://www.youtube.com/results?search_query=" + Uri.encode(words))

    private fun view(pkg: String, link: String): Boolean = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), context.seamless())
    }.isSuccess

    /** One of the entries on MeeTube's own icon menu. */
    fun openShortcut(pkg: String, shortcut: Shortcut): Boolean = runCatching {
        context.startActivity(
            Intent("io.yash.meetube.action.SHORTCUT")
                .setClassName(pkg, "com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity")
                .putExtra("target", shortcut.target)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            context.seamless(),
        )
    }.isSuccess

    enum class Shortcut(val target: String, val label: String) {
        SUBSCRIPTIONS("subscriptions", "Subscriptions"), SHORTS("shorts", "Shorts"),
        SEARCH("search", "Search"), MEETUNE("meetune", "MeeTune"),
    }

    companion object {
        val KNOWN = listOf("io.yash.meetube", "io.yash.meetube.debug", "io.github.harshsinghalh.meetube")
        fun isMeeTube(pkg: String) = pkg in KNOWN || pkg.endsWith(".meetube")
        private const val RECENTS = "rec"
        private val ID = Regex("[A-Za-z0-9_-]{11}")

        /** MeeTube names a song "<shelf>#<video id>". */
        fun videoId(mediaId: String?): String? = mediaId?.substringAfterLast('#', "")?.takeIf { ID.matches(it) }

        /** MeeTube wraps web artwork in a content link for cars; the web link inside is sharper. */
        fun artLink(uri: Uri?): String? {
            if (uri == null) return null
            val inner = uri.pathSegments.firstOrNull()?.takeIf { uri.scheme == "content" && it.startsWith("https://") }
            val link = inner ?: uri.toString()
            return link.replace(Regex("=w\\d+-h\\d+.*$"), "=w1080-h1080-l90-rj")
                .replace(Regex("/(default|mqdefault|hqdefault|sddefault)\\.(jpg|webp).*$"), "/hq720.jpg")
        }
    }
}
