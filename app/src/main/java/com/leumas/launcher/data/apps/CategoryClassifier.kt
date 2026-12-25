package com.leumas.launcher.data.apps

import android.content.pm.ApplicationInfo
import com.leumas.launcher.data.db.Category

/**
 * First guess at an app's shelf. Order matters: known package names, then what the developer
 * declared, then words in the package name and label. The sorter or the app's menu can change it.
 */
object CategoryClassifier {
    private val known: List<Pair<String, Category>> = listOf(
        // Media
        "com.nuvio" to Category.MEDIA, "app.onetube" to Category.MEDIA, "io.yash.meetube" to Category.MEDIA,
        "com.google.android.youtube" to Category.MEDIA, "com.google.android.apps.youtube" to Category.MEDIA,
        "com.netflix" to Category.MEDIA, "com.disney" to Category.MEDIA, "com.amazon.avod" to Category.MEDIA,
        "com.spotify" to Category.MEDIA, "com.plexapp" to Category.MEDIA, "org.jellyfin" to Category.MEDIA,
        "bbc.iplayer" to Category.MEDIA, "bbc.mobile.weather" to Category.DAILY, "air.itv" to Category.MEDIA,
        "com.channel4" to Category.MEDIA, "tv.twitch" to Category.MEDIA, "com.stremio" to Category.MEDIA,
        "com.sec.android.gallery3d" to Category.MEDIA, "com.google.android.apps.photos" to Category.MEDIA,
        "org.videolan" to Category.MEDIA, "com.audible" to Category.MEDIA, "com.apple.android.music" to Category.MEDIA,
        "com.bskyb" to Category.MEDIA, "com.sky." to Category.MEDIA, "com.bt.bms" to Category.MEDIA, "com.dazn" to Category.MEDIA,
        // Gaming
        "com.valvesoftware" to Category.GAMING, "com.samsung.android.game" to Category.GAMING,
        "com.microsoft.xcloud" to Category.GAMING, "com.gamepass" to Category.GAMING, "com.microsoft.xboxone" to Category.GAMING,
        "com.scee.psxandroid" to Category.GAMING, "com.playstation" to Category.GAMING, "com.playnite" to Category.GAMING,
        "com.nvidia.geforcenow" to Category.GAMING, "com.limelight" to Category.GAMING, "com.retroarch" to Category.GAMING,
        "org.dolphinemu" to Category.GAMING, "org.ppsspp" to Category.GAMING, "com.epicgames" to Category.GAMING,
        "com.google.android.play.games" to Category.GAMING, "com.discord" to Category.GAMING, "com.nintendo" to Category.GAMING,
        // Daily
        "com.whatsapp" to Category.DAILY, "com.google.android.apps.maps" to Category.DAILY, "com.waze" to Category.DAILY,
        "com.google.android.gm" to Category.DAILY, "com.samsung.android.messaging" to Category.DAILY,
        "com.google.android.apps.messaging" to Category.DAILY, "com.samsung.android.dialer" to Category.DAILY,
        "com.sec.android.app.camera" to Category.DAILY, "com.android.chrome" to Category.DAILY,
        "com.sec.android.app.sbrowser" to Category.DAILY, "com.instagram" to Category.DAILY, "com.facebook" to Category.DAILY,
        "com.google.android.calendar" to Category.DAILY, "com.samsung.android.calendar" to Category.DAILY,
        // Tools
        "com.android.settings" to Category.TOOLS, "com.android.vending" to Category.TOOLS,
        "com.sec.android.app.samsungapps" to Category.TOOLS, "com.sec.android.app.myfiles" to Category.TOOLS,
        "com.sec.android.app.popupcalculator" to Category.TOOLS, "com.sec.android.app.clockpackage" to Category.TOOLS,
        "com.github" to Category.TOOLS, "com.termux" to Category.TOOLS, "com.leumas" to Category.TOOLS,
        "com.anthropic" to Category.TOOLS, "com.openai" to Category.TOOLS,
    )

    private val words: List<Pair<Category, Regex>> = listOf(
        Category.GAMING to Regex("\\b(games?|gaming|emulator|emu|xbox|playstation|nintendo|steam|minecraft|roblox)\\b"),
        Category.MEDIA to Regex("\\b(tv|video|videos|music|player|movies?|cinema|stream|streaming|podcasts?|radio|iptv|photos?|gallery|tube|anime|audiobooks?|iplayer)\\b"),
        Category.TOOLS to Regex("\\b(calculator|clock|files?|settings|vpn|cleaner|scanner|terminal|editor|remote|manager|authenticator|backup|recorder|compass|wear|wearable|store|tools?|developer|keyboard|launcher|printer|wifi|browser tools)\\b"),
        Category.DAILY to Regex("\\b(bank|banking|mail|messages?|messenger|chat|maps?|weather|news|calendar|contacts|phone|shop|shopping|food|health|fitness|pay|wallet|notes|browser|travel|train|camera)\\b"),
    )

    fun classify(packageName: String, label: String, declared: Int, isGameFlag: Boolean): Category {
        known.firstOrNull { packageName.startsWith(it.first) }?.let { return it.second }
        if (isGameFlag || declared == ApplicationInfo.CATEGORY_GAME) return Category.GAMING
        when (declared) {
            ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_IMAGE -> return Category.MEDIA
            ApplicationInfo.CATEGORY_SOCIAL, ApplicationInfo.CATEGORY_NEWS, ApplicationInfo.CATEGORY_MAPS -> return Category.DAILY
            ApplicationInfo.CATEGORY_ACCESSIBILITY -> return Category.TOOLS
        }
        val text = (label + " " + packageName.replace('.', ' ').replace('_', ' ')).lowercase()
        words.firstOrNull { it.second.containsMatchIn(text) }?.let { return it.first }
        return if (declared == ApplicationInfo.CATEGORY_PRODUCTIVITY) Category.TOOLS else Category.DAILY
    }
}
