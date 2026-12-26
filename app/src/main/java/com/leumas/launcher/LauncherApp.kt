package com.leumas.launcher

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.leumas.launcher.data.Troubles
import com.leumas.launcher.data.art.TitleMatch
import kotlinx.coroutines.CoroutineExceptionHandler
import com.leumas.launcher.data.media.CinemetaApi
import com.leumas.launcher.data.search.SearchRepository
import com.leumas.launcher.data.apps.AppRepository
import com.leumas.launcher.data.apps.Widgets
import com.leumas.launcher.data.art.ArtApis
import com.leumas.launcher.data.art.CoverArtRepository
import com.leumas.launcher.data.db.LauncherDatabase
import com.leumas.launcher.data.live.LiveTvRepository
import com.leumas.launcher.data.live.NuvioLinks
import com.leumas.launcher.data.live.SportsRepository
import com.leumas.launcher.data.media.CataloguesRepository
import com.leumas.launcher.data.media.MeeTubeConnector
import com.leumas.launcher.data.media.ReleasesRepository
import com.leumas.launcher.data.media.UploadsRepository
import com.leumas.launcher.data.news.NewsRepository
import com.leumas.launcher.data.settings.SettingsStore
import com.leumas.launcher.icons.AppIconFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.create
import java.util.concurrent.TimeUnit

class LauncherApp : Application(), SingletonImageLoader.Factory {
    val container by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        Troubles.watch(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(AppIconFetcher.IconKeyer)
            add(AppIconFetcher.Factory(this@LauncherApp))
            add(OkHttpNetworkFetcherFactory(callFactory = { container.http }))
        }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(384L * 1024 * 1024).build() }
        .crossfade(220)
        .build()
}

/** Builds each part of the app once. */
class AppContainer(context: Context) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Troubles.note(app, e) })

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request()
            chain.proceed(
                if (request.header("User-Agent") != null) request
                else request.newBuilder().header("User-Agent", "LeumasLauncher/${BuildConfig.VERSION_NAME} (Android)").build(),
            )
        }
        .build()

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    private inline fun <reified T : Any> api(base: String): T = Retrofit.Builder()
        .baseUrl(base).client(http)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build().create()

    val database = LauncherDatabase.open(app)
    val settings = SettingsStore(app)
    val apps = AppRepository(app, database.apps(), scope)
    val widgets = Widgets(app)
    val art = CoverArtRepository(
        context = app,
        http = http,
        apis = ArtApis(
            sgdb = api("https://www.steamgriddb.com/api/v2/"),
            wikidata = api("https://www.wikidata.org/"),
            commons = api("https://commons.wikimedia.org/"),
            google = api("https://www.googleapis.com/"),
            appStore = api("https://itunes.apple.com/"),
            steam = api("https://store.steampowered.com/"),
        ),
        artDao = database.artwork(), appDao = database.apps(), settings = settings, scope = scope,
    )
    val liveTv = LiveTvRepository(app, http, database.tv(), settings)
    val sports = SportsRepository(api("https://site.api.espn.com/"))
    val nuvio = NuvioLinks(app, settings)
    val meeTube = MeeTubeConnector(app)
    val uploads = UploadsRepository(app, http, api("https://www.wikidata.org/"))
    val news = NewsRepository(app, http)
    val catalogues = CataloguesRepository(api("https://v3-cinemeta.strem.io/"))
    private val cinemeta: CinemetaApi = api("https://v3-cinemeta.strem.io/")
    val releases = ReleasesRepository(cinemeta)
    val search = SearchRepository(app, api("https://www.google.com/"), api("https://itunes.apple.com/"), cinemeta, meeTube) { words ->
        liveTv.search(words, null, starred = false).filter { TitleMatch.normalise(words) in TitleMatch.normalise(it.name) }.take(20)
    }
}
