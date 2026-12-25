package com.leumas.launcher

import android.app.role.RoleManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import com.leumas.launcher.ui.LauncherRoot
import com.leumas.launcher.ui.LauncherViewModel
import com.leumas.launcher.ui.Posture
import com.leumas.launcher.ui.SystemHooks
import com.leumas.launcher.ui.theme.LeumasTheme
import kotlinx.coroutines.launch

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
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                WindowInfoTracker.getOrCreate(this@MainActivity).windowLayoutInfo(this@MainActivity).collect { info ->
                    hinge = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
                }
            }
        }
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

    override fun onStop() {
        viewModel.onHidden()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) viewModel.onHomePressed()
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
