package com.leumas.launcher.data.live

import android.content.Context
import android.content.Intent
import android.net.Uri

/** Finds the Nuvio + IPTV app on this phone and opens exact places inside it. */
class NuvioLinks(private val context: Context) {
    /** The installed app to use: the user's choice, else the first known one with live TV. */
    fun packageFor(chosen: String): String? {
        val pm = context.packageManager
        fun has(pkg: String) = pkg.isNotBlank() && runCatching { pm.getApplicationInfo(pkg, 0).enabled }.getOrDefault(false)
        return chosen.takeIf(::has) ?: KNOWN.firstOrNull(::has) ?: handlers().firstOrNull()
    }

    /** Any app that opens nuvio:// links, so a renamed fork is found too. */
    fun handlers(): List<String> = context.packageManager
        .queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse(sports())), 0)
        .map { it.activityInfo.packageName }.distinct()

    fun open(pkg: String, link: String): Boolean = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    companion object {
        /** Forks with live TV first; plain Nuvio last. */
        val KNOWN = listOf(
            "com.nuvio.livetv.mobile", "com.nuvio.livetv.mobile.debug", "com.nuvio.livetv.mobile.test",
            "app.onetube.mobile", "com.nuvio.media", "com.nuvio.iptv", "com.nuvio.iptv.debug", "com.nuvio.livetv",
            "com.nuviodebug.com", "com.nuvio.app",
        )

        /** The TV build takes the key in the path; the phone build takes it as a parameter. */
        fun channel(pkg: String, key: String): String =
            if (pkg == "com.nuvio.livetv") "nuvio://livetv/channel/" + Uri.encode(key) else "nuvio://livetv/channel?key=" + Uri.encode(key)

        fun game(pkg: String, id: String): String =
            if (pkg == "com.nuvio.livetv") "nuvio://livetv/game/" + Uri.encode(id) else "nuvio://livetv/sports?event=" + Uri.encode(id)

        fun sports(): String = "nuvio://livetv/sports"
        fun downloads(): String = "nuvio://downloads"
    }
}
