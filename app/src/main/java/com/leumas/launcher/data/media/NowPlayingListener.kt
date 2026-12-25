package com.leumas.launcher.data.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import com.leumas.launcher.LauncherApp
import com.leumas.launcher.data.db.WatchingEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Remembers what was playing in Nuvio, MeeTube and other players, for Continue Watching. Android
 * only shares media sessions with a notification listener; notifications themselves are never read.
 */
class NowPlayingListener : NotificationListenerService() {
    private var scope: CoroutineScope? = null
    private val controllers = HashMap<android.media.session.MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    private val sessions by lazy { getSystemService(MediaSessionManager::class.java) }
    private val changed = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }

    override fun onListenerConnected() {
        val me = ComponentName(this, NowPlayingListener::class.java)
        scope?.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { s ->
            s.launch {
                while (isActive) { // keeps the resume point fresh during a long film
                    delay(60_000)
                    controllers.values.filter { it.first.playbackState?.state == PlaybackState.STATE_PLAYING }.forEach { save(it.first) }
                }
            }
        }
        runCatching {
            sessions.addOnActiveSessionsChangedListener(changed, me)
            follow(sessions.getActiveSessions(me))
        }
    }

    override fun onListenerDisconnected() = stop()

    override fun onDestroy() {
        stop()
        super.onDestroy()
    }

    private fun stop() {
        runCatching { sessions.removeOnActiveSessionsChangedListener(changed) }
        follow(emptyList())
        scope?.cancel()
        scope = null
    }

    private fun follow(active: List<MediaController>) {
        val tokens = active.map { it.sessionToken }.toSet()
        controllers.keys.filter { it !in tokens }.forEach { token ->
            controllers.remove(token)?.let { (controller, callback) -> controller.unregisterCallback(callback) }
        }
        active.filter { it.sessionToken !in controllers }.forEach { controller ->
            val callback = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) = save(controller)
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    if (state?.state == PlaybackState.STATE_PAUSED || state?.state == PlaybackState.STATE_PLAYING) save(controller)
                }
            }
            controller.registerCallback(callback)
            controllers[controller.sessionToken] = controller to callback
            save(controller)
        }
    }

    private fun save(controller: MediaController) {
        val meta = controller.metadata ?: return
        val title = (meta.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: meta.getText(MediaMetadata.METADATA_KEY_TITLE))
            ?.toString()?.ifBlank { null } ?: return
        // MeeTube's artist is the channel; its subtitle adds views and dates.
        val subtitle = listOf(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, MediaMetadata.METADATA_KEY_ARTIST)
            .let { if (MeeTubeConnector.isMeeTube(controller.packageName)) it.reversed() else it }
            .firstNotNullOfOrNull { meta.getText(it)?.toString()?.ifBlank { null } }
        val link = listOf(MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            .firstNotNullOfOrNull { meta.getString(it) }?.takeIf { it.startsWith("http") }
        val bitmap = meta.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
        val pkg = controller.packageName
        val id = "$pkg|$title"
        val position = controller.playbackState?.position ?: 0
        val duration = meta.getLong(MediaMetadata.METADATA_KEY_DURATION)
        val dao = (application as LauncherApp).container.database.watching()
        scope?.launch(Dispatchers.IO) {
            val art = link ?: bitmap?.let { keep(it, id) }
            dao.put(WatchingEntity(id, pkg, title, subtitle, art, position.coerceAtLeast(0), duration.coerceAtLeast(0), System.currentTimeMillis()))
            dao.trim()
        }
    }

    private fun keep(bitmap: Bitmap, id: String): String? = runCatching {
        val file = File(cacheDir, "watching/${id.hashCode().toUInt()}.jpg")
        file.parentFile?.mkdirs()
        if (!file.exists()) file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        file.path
    }.getOrNull()

    companion object {
        fun isAllowed(context: Context): Boolean = context.getSystemService(android.app.NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(context, NowPlayingListener::class.java))

        /** Opens the player that's still running, right where it is; false when it has gone. */
        fun resume(context: Context, pkg: String, title: String): Boolean = runCatching {
            val session = context.getSystemService(MediaSessionManager::class.java)
                .getActiveSessions(ComponentName(context, NowPlayingListener::class.java))
                .firstOrNull { c ->
                    c.packageName == pkg && c.sessionActivity != null &&
                        listOf(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, MediaMetadata.METADATA_KEY_TITLE).any { c.metadata?.getText(it)?.toString() == title }
                } ?: return false
            val options = android.app.ActivityOptions.makeBasic()
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                options.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            }
            session.sessionActivity!!.send(context, 0, null, null, null, null, options.toBundle())
            true
        }.getOrDefault(false)
    }
}
