package com.leumas.launcher

import android.app.role.RoleManager
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.leumas.launcher.data.apps.WidgetChoice
import com.leumas.launcher.data.apps.Widgets
import com.leumas.launcher.data.settings.WidgetSpot
import com.leumas.launcher.ui.LauncherRoot
import com.leumas.launcher.ui.LauncherViewModel
import com.leumas.launcher.ui.Posture
import com.leumas.launcher.ui.SystemHooks
import com.leumas.launcher.ui.theme.LeumasTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

class MainActivity : ComponentActivity(), SystemHooks {
    private val viewModel: LauncherViewModel by viewModels<LauncherViewModel> { viewModelFactory { initializer { LauncherViewModel(application) } } }
    private var hinge by mutableStateOf<FoldingFeature?>(null)
    override var isDefaultHome by mutableStateOf(true)
        private set
    override var canSeeMedia by mutableStateOf(false)
        private set

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString(ADDING)?.let { adding = Json.decodeFromString(it) }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                WindowInfoTracker.getOrCreate(this@MainActivity).windowLayoutInfo(this@MainActivity).collect { info ->
                    hinge = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
                }
            }
        }
        // Listening throughout, as asking again on each return would redraw every widget just as home appears.
        widgets.start()
        setContent {
            LeumasTheme {
                LauncherRoot(viewModel, Posture.of(calculateWindowSizeClass(this), hinge), this)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        isDefaultHome = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
        canSeeMedia = com.leumas.launcher.data.media.NowPlayingListener.isAllowed(this)
        viewModel.onShown()
    }

    override fun onDestroy() {
        widgets.stop()
        super.onDestroy()
    }

    override fun onStop() {
        viewModel.onHidden()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) viewModel.onHomePressed()
    }

    // ---- adding a widget: permission from Android, then the widget's own set-up page, then onto the row

    private val widgets by lazy { (application as LauncherApp).container.widgets }

    /** Kept while Android's or the widget's own page is in front. */
    @Serializable private data class Adding(val row: String, val spot: WidgetSpot)
    private var adding: Adding? = null
    private val allowWidget = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) setUpWidget() else dropWidget()
    }

    override fun addWidget(rowId: String, choice: WidgetChoice) {
        val spot = WidgetSpot(widgets.host.allocateAppWidgetId(), choice.width, choice.height)
        adding = Adding(rowId, spot)
        val options = Widgets.size(spot.width, spot.height)
        if (widgets.manager.bindAppWidgetIdIfAllowed(spot.id, choice.info.provider, options)) return setUpWidget()
        runCatching {
            allowWidget.launch(
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, spot.id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, choice.info.provider)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, choice.info.profile)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, options),
            )
        }.onFailure { dropWidget() }
    }

    private fun setUpWidget() {
        val id = adding?.spot?.id ?: return
        if (!widgets.needsSetup(id)) return placeWidget()
        // A widget whose set-up page can't be opened may still work without it.
        runCatching { widgets.host.startAppWidgetConfigureActivityForResult(this, id, 0, SET_UP_WIDGET, null) }.onFailure { placeWidget() }
    }

    @Deprecated("The widget host only reports back this way")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SET_UP_WIDGET) if (resultCode == RESULT_OK) placeWidget() else dropWidget()
    }

    private fun placeWidget() {
        adding?.let { viewModel.widgetAdded(it.row, it.spot) }
        adding = null
    }

    private fun dropWidget() {
        adding?.let { widgets.delete(it.spot.id) }
        adding = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        adding?.let { outState.putString(ADDING, Json.encodeToString(it)) }
    }

    private companion object {
        const val SET_UP_WIDGET = 41
        const val ADDING = "adding"
    }

    override fun askToBeHome() {
        val roles = getSystemService(RoleManager::class.java)
        runCatching {
            @Suppress("DEPRECATION")
            if (roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), 1)
            } else startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        }
    }

    override fun askToSeeMedia() {
        runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    }

    override fun openLink(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
    }
}
