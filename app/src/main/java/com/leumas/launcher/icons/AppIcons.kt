package com.leumas.launcher.icons

import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.os.Process
import android.util.DisplayMetrics
import androidx.core.graphics.drawable.toBitmap
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.size.Dimension

/** Ask Coil for an app's icon with this. [bleed] gives the adaptive icon's layers without the mask. */
data class AppIcon(val packageName: String, val bleed: Boolean = false)

object AppIcons {
    /** The sharpest icon the app ships, far above the 48dp one a normal launcher uses. */
    fun load(context: Context, packageName: String): Drawable? = runCatching {
        context.getSystemService(LauncherApps::class.java)
            .getActivityList(packageName, Process.myUserHandle()).firstOrNull()
            ?.getIcon(DisplayMetrics.DENSITY_XXXHIGH)
    }.getOrNull() ?: runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull()
}

class AppIconFetcher(private val data: AppIcon, private val options: Options, private val context: Context) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val icon = AppIcons.load(context, data.packageName) ?: return null
        // A page of full-size icons would be hundreds of megabytes.
        val asked = maxOf((options.size.width as? Dimension.Pixels)?.px ?: 0, (options.size.height as? Dimension.Pixels)?.px ?: 0)
        val side = if (asked == 0) SIZE else asked.coerceIn(96, SIZE)
        val drawable = if (data.bleed && icon is AdaptiveIconDrawable) {
            LayerDrawable(listOfNotNull(icon.background, icon.foreground).toTypedArray())
        } else icon
        return ImageFetchResult(drawable.toBitmap(side, side, Bitmap.Config.ARGB_8888).asImage(), side < SIZE, DataSource.DISK)
    }

    class Factory(private val context: Context) : Fetcher.Factory<AppIcon> {
        override fun create(data: AppIcon, options: Options, imageLoader: ImageLoader) = AppIconFetcher(data, options, context)
    }

    object IconKeyer : Keyer<AppIcon> {
        override fun key(data: AppIcon, options: Options) = "icon:${data.packageName}:${data.bleed}"
    }

    private companion object { const val SIZE = 640 }
}
