package com.leumas.launcher.data.art

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import android.util.Log
import android.webkit.WebSettings
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import com.leumas.launcher.R
import com.leumas.launcher.data.apps.InstalledApp
import com.leumas.launcher.data.db.AppDao
import com.leumas.launcher.data.db.AppEntity
import com.leumas.launcher.data.db.ArtSlot
import com.leumas.launcher.data.db.ArtworkDao
import com.leumas.launcher.data.db.ArtworkEntity
import com.leumas.launcher.data.db.Category
import com.leumas.launcher.data.settings.LauncherSettings
import com.leumas.launcher.data.settings.SettingsStore
import com.leumas.launcher.icons.AppIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.HttpException
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.Locale
import java.util.UUID

/** One picture the picker can offer, or the resolver can choose. */
data class ArtCandidate(
    val slot: ArtSlot,
    val url: String,
    val thumb: String,
    val width: Int,
    val height: Int,
    val source: String,
)

data class ArtApis(
    val sgdb: SteamGridDbApi,
    val wikidata: WikidataApi,
    val commons: CommonsApi,
    val google: GoogleImagesApi,
    val appStore: AppStoreApi,
    val steam: SteamStoreApi,
)

/**
 * Finds, stores and remembers artwork for every app, in three shapes: a 2:3 poster, a wide hero and
 * a transparent logo.
 *
 * Sources, in order, for each shape still missing:
 *  1. SteamGridDB (needs the user's key): highest rated poster, hero and logo.
 *  2. Steam's own library art, for games that are on Steam (no key).
 *  3. Wikidata / Wikimedia Commons: the exact brand logo, found by Play Store package name.
 *  4. Free logo libraries, then the app's own page on Google Play.
 *  5. Google Custom Search (optional keys), then the publisher's App Store artwork.
 * The picker also offers designs drawn from the app's own logo and colours.
 * With none of those the UI draws a Liquid Glass card from the app's own icon.
 *
 * Chosen files are saved in the app's own storage, not a cache, so they stay offline and for good.
 */
class CoverArtRepository(
    private val context: Context,
    private val http: OkHttpClient,
    private val apis: ArtApis,
    private val artDao: ArtworkDao,
    private val appDao: AppDao,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
) {
    val artwork = artDao.observe()
    private val folder = File(context.filesDir, "art").apply { mkdirs() }
    /** Pictures drawn for the picker; the one chosen is copied out. */
    private val made = File(context.cacheDir, "made")
    private val brandLogos = BrandLogos(File(context.cacheDir, "logos")) { url -> withContext(Dispatchers.IO) { download(url, null) {} } }
    private val gate = Semaphore(3)
    /** Pictures are drawn one at a time: each is up to 8 MB while it's being made. */
    private val easel = Semaphore(1)
    private val busy = Collections.synchronizedSet(HashSet<String>())
    /** Apple allows about 20 searches a minute; Wikimedia asks for a gentle pace. */
    private val paces = mapOf(Source.APP_STORE to Pace(3_200), Source.WIKIMEDIA to Pace(600), Source.STEAM to Pace(400), Source.PLAY to Pace(1_500))
    /** Lookups that couldn't finish, and when to try them again. */
    private val retryAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val country get() = Locale.getDefault().country.ifBlank { "GB" }.lowercase()

    /** Looks up artwork for apps that have none yet, a few at a time. Safe to call often. */
    fun resolveMissing(apps: List<Pair<InstalledApp, AppEntity>>) {
        val now = System.currentTimeMillis()
        apps.filter { (app, saved) -> now - saved.artCheckedAt > RECHECK_MS && now >= (retryAt[app.packageName] ?: 0) }.forEach { (app, saved) ->
            if (!busy.add(app.packageName)) return@forEach
            scope.launch(Dispatchers.IO) {
                try {
                    gate.withPermit { resolve(app, saved) }
                } finally {
                    busy.remove(app.packageName)
                }
            }
        }
    }

    private suspend fun resolve(app: InstalledApp, saved: AppEntity) {
        if (saved.accent == null) appDao.setAccent(app.packageName, iconAccent(app.packageName))
        val have = artDao.forApp(app.packageName).filter { File(it.localPath).exists() }
        val keys = settings.current()
        val missing = ArtSlot.entries.filter { slot -> have.none { it.slot == slot.name } }.toSet()
        // Found before the user added a SteamGridDB key: worth one more look there.
        val upgradable = if (keys.steamGridDbKey.isBlank()) emptySet() else {
            have.filter { !it.pinned && it.source != SGDB }.map { ArtSlot.valueOf(it.slot) }.toSet()
        }
        if (missing.isEmpty() && upgradable.isEmpty()) {
            appDao.setArtChecked(app.packageName, System.currentTimeMillis())
            return
        }
        val search = Search(app.label, app.packageName, saved.category == Category.GAMING.name, keys)
        var left = missing
        for (source in search.sources()) {
            val wanted = if (source == Source.STEAM_GRID_DB) left + upgradable else left
            if (wanted.isEmpty()) break
            val found = search.ask(source)
            for (slot in wanted) {
                // The best few, in case the first link is dead.
                val stored = found.filter { it.slot == slot }.take(3).any { store(app.packageName, it, pinned = false) { search.failed = true } }
                if (stored) left = left - slot
            }
        }
        // Offline, a server fault or a busy service: leave it unchecked, so it's tried again soon.
        if (search.failed && (left.isNotEmpty() || upgradable.isNotEmpty())) retryAt[app.packageName] = System.currentTimeMillis() + RETRY_MS
        else appDao.setArtChecked(app.packageName, System.currentTimeMillis())
    }

    /**
     * Choices for the picker. [query] is what the user typed, or the app's own name. [onFound] gets
     * everything so far each time a source answers, so a slow one doesn't hold up the rest.
     */
    suspend fun browse(query: String, packageName: String, isGame: Boolean, onFound: (List<ArtCandidate>) -> Unit = {}): List<ArtCandidate> = withContext(Dispatchers.IO) {
        made.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3_600_000) it.delete() }
        val search = Search(query, packageName, isGame, settings.current(), loose = true)
        val sources = search.sources()
        val found = arrayOfNulls<List<ArtCandidate>>(sources.size)
        fun soFar() = found.filterNotNull().flatten().distinctBy { it.slot to it.url }
        val turn = Mutex()
        coroutineScope {
            sources.forEachIndexed { i, source -> launch { search.ask(source).let { turn.withLock { found[i] = it; onFound(soFar()) } } } }
        }
        soFar().ifEmpty { if (search.failed) throw IOException("Couldn't reach the artwork services") else emptyList() }
    }

    /** Pins artwork the user picked. Returns false when the picture can't be read. */
    suspend fun pin(packageName: String, candidate: ArtCandidate): Boolean =
        withContext(Dispatchers.IO) { store(packageName, candidate, pinned = true) }

    suspend fun pinUrl(packageName: String, slot: ArtSlot, url: String): Boolean {
        val clean = url.trim()
        // Search pages put small pictures in the page itself.
        if (clean.startsWith("data:image/")) return inPage(clean)?.let { withContext(Dispatchers.IO) { save(packageName, slot, it, "", "The web", pinned = true) } } ?: false
        if (!clean.startsWith("https://") && !clean.startsWith("http://")) return false
        return pin(packageName, ArtCandidate(slot, clean, clean, 0, 0, "The web"))
    }

    private fun inPage(link: String): ByteArray? = runCatching {
        val data = link.substringAfter(',')
        if (";base64" in link.substringBefore(',')) Base64.decode(Uri.decode(data), Base64.DEFAULT) else Uri.decode(data).toByteArray()
    }.getOrNull()

    /** A picture on the web that isn't for an app, such as a folder's; null when it can't be fetched. */
    suspend fun fetch(link: String): ByteArray? = withContext(Dispatchers.IO) {
        if (link.startsWith("data:image/")) inPage(link)
        else if (!link.startsWith("https://") && !link.startsWith("http://")) null
        else try { download(link, runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull()) {} } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }
    }

    /** Pins a picture from the phone. It's copied, so deleting the original changes nothing. */
    suspend fun pinLocal(packageName: String, slot: ArtSlot, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        bytes != null && save(packageName, slot, bytes, uri.toString(), "Your photo", pinned = true)
    }

    /** Forgets a pin and looks the app up again. */
    suspend fun reset(packageName: String) = withContext(Dispatchers.IO) {
        artDao.forApp(packageName).forEach {
            artDao.delete(packageName, it.slot)
            File(it.localPath).delete()
        }
        appDao.setAccent(packageName, iconAccent(packageName))
        retryAt.remove(packageName)
        appDao.setArtChecked(packageName, 0)
    }

    /** Looks again for apps still missing something, once, after an update that brings new sources. */
    suspend fun welcomeNewSources() {
        if (settings.current().artSources >= SOURCES) return
        settings.update { it.copy(artSources = SOURCES) }
        recheckAll()
    }

    suspend fun recheckAll() {
        retryAt.clear()
        appDao.recheckAllArt()
    }

    /** True when SteamGridDB accepts this key. */
    suspend fun testKey(key: String): Boolean = withContext(Dispatchers.IO) {
        try {
            apis.sgdb.search("Bearer ${key.trim()}", "Minecraft").success
        } catch (e: HttpException) {
            if (e.code() == 401 || e.code() == 403) false else throw IOException(e)
        }
    }

    // ---- storing

    private suspend fun store(packageName: String, art: ArtCandidate, pinned: Boolean, onTrouble: () -> Unit = {}): Boolean {
        val bytes = try {
            // Drawn here already, or fetched as the web view it was picked in.
            if (art.url.startsWith("/")) File(art.url).takeIf { it.exists() }?.readBytes()
            else download(art.url, if (art.source == "The web") runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull() else null, onTrouble)
        } catch (e: IOException) {
            onTrouble()
            null
        } catch (e: IllegalArgumentException) { // not a link at all
            null
        }
        return bytes != null && save(packageName, art.slot, bytes, art.url, art.source, pinned)
    }

    private fun download(url: String, agent: String?, onTrouble: () -> Unit): ByteArray? =
        http.newCall(Request.Builder().url(url).apply { agent?.let { header("User-Agent", it) } }.build()).execute().use { reply ->
            if (reply.code == 429 || reply.code >= 500) onTrouble()
            if (!reply.isSuccessful || reply.body.contentLength() > MAX_BYTES) null
            else reply.body.source().let { s -> if (s.request(MAX_BYTES + 1)) null else s.readByteArray() }
        }

    private suspend fun save(
        packageName: String, slot: ArtSlot, raw: ByteArray, url: String, source: String, pinned: Boolean,
    ): Boolean {
        val bytes = if (ArtMaker.isSvg(raw)) ArtMaker.read(raw, 1600)?.png() ?: return false else raw
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth <= 0 || size.outHeight <= 0) return false
        val old = artDao.forApp(packageName).firstOrNull { it.slot == slot.name }
        if (old?.pinned == true && !pinned) return false // pinned while we were downloading
        // A new name each time, so an image loader never shows the old picture.
        val file = File(folder, "$packageName-${slot.name.lowercase()}-${System.currentTimeMillis()}")
        file.writeBytes(bytes)
        artDao.put(ArtworkEntity(packageName, slot.name, url, file.path, source, pinned, System.currentTimeMillis()))
        old?.let { File(it.localPath).delete() }
        if (slot == ArtSlot.GRID) accentOf(file)?.let { appDao.setAccent(packageName, it) }
        return true
    }

    private fun accentOf(file: File): Int? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val options = BitmapFactory.Options().apply { inSampleSize = maxOf(1, minOf(bounds.outWidth, bounds.outHeight) / 128) }
        return BitmapFactory.decodeFile(file.path, options)?.let(::dominantAccent)
    }

    private fun iconAccent(packageName: String): Int? =
        AppIcons.load(context, packageName)?.toBitmap(128, 128, Bitmap.Config.ARGB_8888)?.let(::dominantAccent)

    // ---- searching

    private enum class Source { STEAM_GRID_DB, STEAM, WIKIMEDIA, BRANDS, PLAY, GOOGLE, MADE, APP_STORE }

    /** One lookup for one app. [loose] (the picker) shows near matches too, since a person is choosing. */
    private inner class Search(
        val label: String, val packageName: String, val isGame: Boolean, val keys: LauncherSettings, val loose: Boolean = false,
    ) {
        @Volatile var failed = false
        private val names = if (loose) listOf(label) + TitleMatch.searchNames(label, packageName) else TitleMatch.searchNames(label, packageName)
        /** An everyday app must match a game database's title exactly; a game may differ by a subtitle. */
        private val needed = when { loose -> 0.3; isGame -> 0.6; else -> 0.99 }

        fun sources(): List<Source> = buildList {
            if (keys.steamGridDbKey.isNotBlank()) add(Source.STEAM_GRID_DB)
            if (isGame) add(Source.STEAM)
            add(Source.WIKIMEDIA)
            add(Source.BRANDS)
            add(Source.PLAY)
            if (keys.googleKey.isNotBlank() && keys.googleCx.isNotBlank()) add(Source.GOOGLE)
            if (loose) add(Source.MADE)
            add(Source.APP_STORE)
        }

        suspend fun ask(source: Source): List<ArtCandidate> = try {
            paces[source]?.await()
            when (source) {
                Source.STEAM_GRID_DB -> steamGridDb()
                Source.STEAM -> steam()
                Source.WIKIMEDIA -> wikimedia()
                Source.BRANDS -> brands()
                Source.PLAY -> play()
                Source.GOOGLE -> google()
                Source.MADE -> made()
                Source.APP_STORE -> appStore()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            Log.w(TAG, "$source answered ${e.code()} for $packageName")
            // Apple and Wikimedia say "too many requests" with a 403 as well as a 429.
            val busy = e.code() == 429 || (e.code() == 403 && source in paces)
            if (busy) paces[source]?.tooMany()
            if (busy || e.code() >= 500) failed = true
            emptyList()
        } catch (e: IOException) {
            failed = true
            emptyList()
        } catch (e: RuntimeException) { // a reply or a picture in a shape we don't know
            Log.w(TAG, "$source sent something unexpected for $packageName", e)
            emptyList()
        } catch (e: OutOfMemoryError) { // one picture too many; the other sources still count
            Log.w(TAG, "$source had pictures too large for $packageName")
            emptyList()
        }

        private suspend fun steamGridDb(): List<ArtCandidate> {
            val auth = "Bearer ${keys.steamGridDbKey}"
            val game = names.firstNotNullOfOrNull { name ->
                apis.sgdb.search(auth, name).data.orEmpty()
                    .map { it to TitleMatch.score(name, it.name) }
                    .filter { it.second >= needed }
                    .maxByOrNull { it.second + if (it.first.verified) 0.01 else 0.0 }?.first
            } ?: return emptyList()
            fun ranked(images: List<SgdbImage>?, slot: ArtSlot) = images.orEmpty()
                .sortedWith(
                    compareByDescending<SgdbImage> { it.language == null || it.language == "en" }
                        .thenByDescending { it.score + it.upvotes - it.downvotes }
                        .thenByDescending { it.width },
                )
                .take(if (loose) 40 else 3)
                .map { ArtCandidate(slot, it.url, it.thumb ?: it.url, it.width, it.height, SGDB) }
            return coroutineScope {
                val grids = async { ranked(apis.sgdb.grids(auth, game.id).data, ArtSlot.GRID) }
                val heroes = async { ranked(apis.sgdb.heroes(auth, game.id).data, ArtSlot.HERO) }
                val logos = async { ranked(apis.sgdb.logos(auth, game.id).data, ArtSlot.LOGO) }
                grids.await() + heroes.await() + logos.await()
            }
        }

        private suspend fun steam(): List<ArtCandidate> {
            val game = names.firstNotNullOfOrNull { name ->
                apis.steam.search(name, country).items.filter { it.type == "app" }
                    .map { it to TitleMatch.score(name, it.name) }
                    .filter { it.second >= maxOf(needed, 0.9).takeUnless { loose } ?: 0.3 }
                    .maxByOrNull { it.second }?.first
            } ?: return emptyList()
            return steamArt(game.id)
        }

        /** Steam's library files. Older games lack some, which the download then skips. */
        private fun steamArt(id: Long): List<ArtCandidate> {
            val base = "https://shared.steamstatic.com/store_item_assets/steam/apps/$id"
            return listOf(
                ArtCandidate(ArtSlot.GRID, "$base/library_600x900_2x.jpg", "$base/library_600x900.jpg", 600, 900, "Steam"),
                ArtCandidate(ArtSlot.GRID, "$base/library_600x900.jpg", "$base/library_600x900.jpg", 300, 450, "Steam"),
                ArtCandidate(ArtSlot.HERO, "$base/library_hero.jpg", "$base/library_hero.jpg", 1920, 620, "Steam"),
                ArtCandidate(ArtSlot.LOGO, "$base/logo.png", "$base/logo.png", 640, 360, "Steam"),
            )
        }

        private suspend fun wikimedia(): List<ArtCandidate> {
            val out = ArrayList<ArtCandidate>()
            val entity = apis.wikidata.search("haswbstatement:P3418=$packageName").query?.search?.firstOrNull()?.title
            if (entity != null) {
                val claims = apis.wikidata.claims(entity).claims
                if (isGame) claims.text(STEAM_ID)?.toLongOrNull()?.let { out += steamArt(it) }
                val logos = claims.texts(LOGO)
                if (logos.isNotEmpty()) {
                    out += apis.commons.files(logos.take(5).joinToString("|") { "File:$it" }).candidates(ArtSlot.LOGO)
                }
                if (loose) claims.texts(IMAGE).takeIf { it.isNotEmpty() }?.let { images ->
                    out += apis.commons.files(images.take(5).joinToString("|") { "File:$it" }, 1920).candidates(null)
                }
            }
            if (out.none { it.slot == ArtSlot.LOGO } || loose) {
                val name = names.firstOrNull()
                if (name != null) {
                    val pages = apis.commons.search("intitle:\"$name\" logo").query?.pages.orEmpty().sortedBy { it.index }
                    val wanted = TitleMatch.normalise(name)
                    val good = pages.filter { page ->
                        val title = TitleMatch.normalise(page.title.removePrefix("File:").substringBeforeLast('.'))
                        loose || (title.startsWith(wanted) && "logo" in title && title.length < wanted.length + 14)
                    }
                    out += CommonsReply(CommonsPages(good)).candidates(ArtSlot.LOGO)
                }
            }
            if (loose) {
                out += apis.commons.search(label, 20, 1920).candidates(null)
            }
            return out
        }

        /** [slot] null: whichever shape the picture suits. */
        private fun CommonsReply.candidates(slot: ArtSlot?): List<ArtCandidate> = query?.pages.orEmpty().mapNotNull { page ->
            val image = page.imageinfo.firstOrNull() ?: return@mapNotNull null
            if (!image.mime.startsWith("image/") || image.width <= 0 || image.height <= 0) return@mapNotNull null
            val transparent = image.mime == "image/svg+xml" || image.mime == "image/png"
            // Only a file that can be see-through works as a logo; a JPEG would be a white box.
            if (slot == ArtSlot.LOGO && !transparent) return@mapNotNull null
            val fits = slot ?: shapeOf(image.width, image.height) ?: return@mapNotNull null
            if (slot == null && image.width < 900) return@mapNotNull null
            val url = image.thumbUrl ?: image.url
            ArtCandidate(fits, url, url, image.thumbWidth.coerceAtLeast(1), image.thumbHeight.coerceAtLeast(1), "Wikimedia")
        }

        /** Everything the logo libraries have under this name. Alone, only a wordmark will do: it stands in for the title. */
        private suspend fun brands(): List<ArtCandidate> {
            val logos = brandLogos.find(names, if (loose) 0.6 else 0.99).filter { loose || it.wordmark }.take(if (loose) 14 else 3)
            return coroutineScope {
                logos.map { logo -> async { offers(logo) } }.awaitAll()
            }.flatten()
        }

        /** A logo ready to use on a dark card: SVGs drawn, and single-colour ones in white as well. */
        private suspend fun offers(logo: BrandLogo): List<ArtCandidate> {
            val bytes = fetched(logo.url) ?: return emptyList()
            return easel.withPermit { offers(logo, bytes) }
        }

        private fun offers(logo: BrandLogo, bytes: ByteArray): List<ArtCandidate> {
            val picture = ArtMaker.read(bytes, 1200, logo.color) ?: return emptyList()
            val look = ArtMaker.look(picture)
            if (!look.clear && !loose) return emptyList()
            val plain = if (ArtMaker.isSvg(bytes) || logo.color != null) drawn(picture, logo.source) else ArtCandidate(ArtSlot.LOGO, logo.url, logo.url, picture.width, picture.height, logo.source)
            // Coloured with black lettering, which would vanish on a dark card.
            if (look.clear && !look.single && look.ink > 0.15) return listOf(drawnOnce(ArtMaker.lift(picture), logo.source), plain)
            if (!look.clear || !look.single || look.light > 0.85) return listOf(plain)
            val white = drawnOnce(ArtMaker.tint(picture, Color.WHITE), logo.source)
            return if (look.light < 0.2) listOf(white, plain) else listOf(plain, white)
        }

        private fun drawnOnce(picture: Bitmap, source: String, slot: ArtSlot = ArtSlot.LOGO) = try { drawn(picture, source, slot) } finally { picture.recycle() }

        private fun drawn(picture: Bitmap, source: String, slot: ArtSlot = ArtSlot.LOGO): ArtCandidate {
            made.mkdirs()
            val file = File(made, "${UUID.randomUUID()}.${if (slot == ArtSlot.LOGO) "png" else "jpg"}")
            file.outputStream().use { if (slot == ArtSlot.LOGO) picture.compress(Bitmap.CompressFormat.PNG, 100, it) else picture.compress(Bitmap.CompressFormat.JPEG, 93, it) }
            return ArtCandidate(slot, file.path, file.path, picture.width, picture.height, source)
        }

        private suspend fun play(): List<ArtCandidate> {
            // Someone typing another name wants other pictures, but this app's own are still worth showing.
            val html = download(PlayStore.page(packageName), null) { failed = true }?.decodeToString() ?: return emptyList()
            // Alone, only the banner: a screenshot makes a poor poster unless someone picks it.
            return PlayStore.parse(html).let { all -> if (loose) all else all.filter { it.slot == ArtSlot.HERO && it.width == 1024 && it.height == 500 }.take(1) }
        }

        /** Posters, banners and logos drawn from the app's own symbol and colour, so there's always something that suits. */
        private suspend fun made(): List<ArtCandidate> {
            val logos = try { brandLogos.find(names, 0.95) } catch (_: IOException) { emptyList() }
            val symbol = logos.filterNot { it.wordmark }.sortedByDescending { it.single }.firstNotNullOfOrNull { logo ->
                fetched(logo.url)?.let { ArtMaker.read(it, 900) }?.takeIf { p -> ArtMaker.look(p).let { it.clear && (it.single || logo.single) } }
            }
            val icon = AppIcons.load(context, packageName)?.toBitmap(640, 640, Bitmap.Config.ARGB_8888)
            val color = logos.firstNotNullOfOrNull { it.color } ?: iconAccent(packageName) ?: Color.rgb(88, 96, 180)
            val brand = ArtMaker.Brand(symbol, icon, color)
            val face = ResourcesCompat.getFont(context, R.font.outfit)
            return easel.withPermit { listOf(ArtSlot.HERO, ArtSlot.GRID).flatMap { slot -> ArtMaker.Plain.entries.map { drawnOnce(ArtMaker.plain(color, it, slot), PLAIN, slot) } } +
                listOf(ArtSlot.GRID, ArtSlot.HERO).flatMap { slot -> ArtMaker.Style.entries.map { drawnOnce(ArtMaker.draw(brand, slot, it), MADE, slot) } } +
                drawnOnce(ArtMaker.nameLogo(brand, label, face, withMark = false), MADE) + drawnOnce(ArtMaker.nameLogo(brand, label, face, withMark = true), MADE) }
        }

        private val got = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
        private fun fetched(url: String): ByteArray? = got[url] ?: try {
            download(url, null) { failed = true }?.also { got[url] = it }
        } catch (_: IOException) { null }

        private suspend fun google(): List<ArtCandidate> {
            val name = names.firstOrNull() ?: return emptyList()
            suspend fun find(words: String, size: String) =
                apis.google.search(keys.googleKey, keys.googleCx, "$name $words", size).items
                    .filter { it.mime != "image/svg+xml" && it.mime != "image/gif" }
            val posters = find("app poster vertical artwork", "xlarge").filter { it.image.height >= 900 && it.image.height > it.image.width * 1.25 }
            val heroes = find("brand banner wallpaper", "xxlarge").filter { it.image.width >= 1600 && it.image.width > it.image.height * 1.5 }
            fun List<GoogleItem>.asArt(slot: ArtSlot) =
                map { ArtCandidate(slot, it.link, it.image.thumbnailLink ?: it.link, it.image.width, it.image.height, "Google") }
            return posters.asArt(ArtSlot.GRID) + heroes.asArt(ArtSlot.HERO)
        }

        private suspend fun appStore(): List<ArtCandidate> {
            val app = names.firstNotNullOfOrNull { name ->
                val results = apis.appStore.search(name, country).results
                results.firstOrNull { it.bundleId.equals(packageName, ignoreCase = true) }
                    ?: results.map { it to TitleMatch.score(name, it.trackName) }
                        .filter { it.second >= if (loose) 0.3 else 0.9 }.maxByOrNull { it.second }?.first
            } ?: return emptyList()
            // The link's last part is the size: ask for the full-size picture instead of the preview.
            fun List<String>.big(width: Int, height: Int) = map { it.replaceAfterLast('/', "${width}x${height}bb.jpg") to it }
            val posters = app.screenshotUrls.filter { it.isPortrait() }.big(1200, 2600)
                .map { (url, thumb) -> ArtCandidate(ArtSlot.GRID, url, thumb, 1200, 2600, "App Store") }
            val heroes = (app.ipadScreenshotUrls + app.screenshotUrls).filterNot { it.isPortrait() }.big(2732, 2048)
                .map { (url, thumb) -> ArtCandidate(ArtSlot.HERO, url, thumb, 2732, 2048, "App Store") }
            return posters + heroes
        }

        private fun String.isPortrait(): Boolean {
            val size = Regex("(\\d+)x(\\d+)").find(substringAfterLast('/')) ?: return true
            return size.groupValues[2].toInt() > size.groupValues[1].toInt()
        }
    }

    companion object {
        private const val TAG = "CoverArt"
        /** Goes up when sources are added. */
        private const val SOURCES = 2
        private const val SGDB = "SteamGridDB"
        const val MADE = "Made for you"
        /** Banners with only the brand's colour. */
        const val PLAIN = "Plain colour"
        private const val RETRY_MS = 11L * 60_000
        private const val RECHECK_MS = 14L * 24 * 3_600_000
        private const val MAX_BYTES = 25L * 1024 * 1024
        private const val LOGO = "P154"
        private const val IMAGE = "P18"
        private const val STEAM_ID = "P1733"

        private fun shapeOf(width: Int, height: Int): ArtSlot? = when {
            height >= width * 1.2 -> ArtSlot.GRID
            width >= height * 1.4 -> ArtSlot.HERO
            else -> null
        }

        private fun Map<String, List<JsonObject>>.texts(property: String): List<String> = this[property].orEmpty().mapNotNull { claim ->
            val value = (claim["mainsnak"] as? JsonObject)?.get("datavalue") as? JsonObject
            (value?.get("value") as? JsonPrimitive)?.contentOrNull
        }.asReversed() // the newest logo is usually listed last

        private fun Map<String, List<JsonObject>>.text(property: String): String? = texts(property).lastOrNull()
    }
}

private fun Bitmap.png(): ByteArray = java.io.ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

/** The colour that stands for a picture: lively if it has one, else its most common. */
fun dominantAccent(bitmap: Bitmap): Int? {
    val palette = Palette.from(bitmap).maximumColorCount(24).generate()
    return (palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.darkVibrantSwatch ?: palette.dominantSwatch)?.rgb
}
