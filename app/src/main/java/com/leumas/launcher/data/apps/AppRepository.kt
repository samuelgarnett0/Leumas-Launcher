package com.leumas.launcher.data.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.util.AtomicFile
import com.leumas.launcher.data.db.AppDao
import com.leumas.launcher.data.db.AppEntity
import com.leumas.launcher.data.db.Category
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.text.Collator

/** An app that is on the phone right now. */
data class InstalledApp(
    val packageName: String,
    val component: ComponentName,
    val label: String,
    val isSystem: Boolean,
    val firstGuess: Category,
)

class AppRepository(private val context: Context, private val dao: AppDao, private val scope: CoroutineScope) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val installedState = MutableStateFlow<List<InstalledApp>?>(null)
    private val refreshLock = Mutex()
    private val memory = File(context.filesDir, "apps.json")

    /** Installed apps with what we remember about each. Null until the first scan has finished. */
    val apps: Flow<List<Pair<InstalledApp, AppEntity>>?> = combine(installedState, dao.observe()) { installed, saved ->
        val byPackage = saved.associateBy { it.packageName }
        installed?.mapNotNull { app -> byPackage[app.packageName]?.let { app to it } }
    }

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = refresh()
        override fun onPackageAdded(packageName: String, user: UserHandle) = refresh()
        override fun onPackageChanged(packageName: String, user: UserHandle) = refresh()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refresh()
    }

    init {
        launcherApps.registerCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))
        scope.launch(Dispatchers.IO) { refreshLock.withLock { if (installedState.value == null) installedState.value = remembered() }; refresh() }
    }

    // Reading every app's name takes a second or so, too long to wait for when Android has closed the launcher and it starts again.
    @Serializable private data class Known(val pkg: String, val activity: String, val label: String, val system: Boolean, val guess: Category)

    private fun remembered(): List<InstalledApp>? = runCatching {
        Json.decodeFromString<List<Known>>(memory.readText()).map { InstalledApp(it.pkg, ComponentName(it.pkg, it.activity), it.label, it.system, it.guess) }
            .filter { isInstalled(it.packageName) }.ifEmpty { null }
    }.getOrNull()

    private fun remember(apps: List<InstalledApp>) {
        runCatching {
            val file = AtomicFile(memory)
            val out = file.startWrite()
            try {
                out.write(Json.encodeToString(apps.map { Known(it.packageName, it.component.className, it.label, it.isSystem, it.firstGuess) }).toByteArray())
                file.finishWrite(out)
            } catch (e: IOException) { file.failWrite(out) }
        }
    }

    fun refresh() {
        scope.launch(Dispatchers.IO) { refreshLock.withLock { scan() } }
    }

    private suspend fun scan() {
        val collator = Collator.getInstance()
        val found = launcherApps.getActivityList(null, Process.myUserHandle())
            .filter { it.applicationInfo.packageName != context.packageName }
            .distinctBy { it.applicationInfo.packageName }
            .map { activity ->
                val info = activity.applicationInfo
                val label = activity.label?.toString()?.trim().orEmpty().ifBlank { info.packageName }
                @Suppress("DEPRECATION")
                val game = info.flags and ApplicationInfo.FLAG_IS_GAME != 0
                InstalledApp(
                    packageName = info.packageName,
                    component = activity.componentName,
                    label = label,
                    isSystem = info.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                    firstGuess = CategoryClassifier.classify(info.packageName, label, info.category, game),
                )
            }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }
        dao.insertNew(found.map { AppEntity(packageName = it.packageName, category = it.firstGuess.name) })
        if (installedState.value != found || !memory.exists()) remember(found)
        installedState.value = found
    }

    fun isInstalled(packageName: String): Boolean =
        runCatching { context.packageManager.getApplicationInfo(packageName, 0).enabled }.getOrDefault(false)

    /** Opens an app; false when it can't be opened (just removed, or disabled). */
    fun launch(packageName: String): Boolean {
        val component = installedState.value?.firstOrNull { it.packageName == packageName }?.component
        val opened = runCatching {
            if (component != null) {
                launcherApps.startMainActivity(component, Process.myUserHandle(), null, context.seamless(still = packageName.startsWith("com.nuvio.")))
            } else {
                context.startActivity(
                    context.packageManager.getLaunchIntentForPackage(packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), context.seamless(still = packageName.startsWith("com.nuvio.")),
                )
            }
        }.isSuccess
        if (opened) scope.launch(Dispatchers.IO) { dao.launched(packageName, System.currentTimeMillis()) }
        return opened
    }

    fun openAppInfo(packageName: String) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** Opens the system's own "Uninstall this app?" box. Nothing is removed without that answer. */
    fun requestUninstall(packageName: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_DELETE, Uri.fromParts("package", packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    suspend fun setCategory(packageName: String, category: Category) = dao.setCategory(packageName, category.name)
    suspend fun rename(packageName: String, name: String) = dao.rename(packageName, name.trim().ifBlank { null })
    suspend fun setFavourite(packageName: String, on: Boolean) = dao.setFavourite(packageName, on)
    suspend fun keepOrBin(packageName: String, bin: Boolean) = dao.triage(packageName, bin)
    suspend fun restore(before: AppEntity) =
        dao.restoreSort(before.packageName, before.hidden, before.triaged, before.category, before.categorised)
    suspend fun resetSort() = dao.resetSort()
}
