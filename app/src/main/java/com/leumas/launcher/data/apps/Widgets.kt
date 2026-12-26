package com.leumas.launcher.data.apps

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHost
import com.leumas.launcher.data.Troubles
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Bundle
import android.util.SizeF
import android.view.MotionEvent
import android.view.ViewConfiguration
import com.leumas.launcher.data.settings.WidgetSpot

/** One widget an installed app offers. */
data class WidgetChoice(val info: AppWidgetProviderInfo, val app: String, val label: String, val width: Int, val height: Int)

/** Hosts other apps' widgets on the home screen. */
class Widgets(private val context: Context) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(context)
    val host: AppWidgetHost = object : AppWidgetHost(context, HOST) {
        override fun onCreateView(context: Context, id: Int, info: AppWidgetProviderInfo?): AppWidgetHostView = HoldableView(context)
    }

    /** While home is showing, widgets keep themselves up to date. */
    fun start() { runCatching { host.startListening() } }
    fun stop() { runCatching { host.stopListening() } }

    fun choices(): List<WidgetChoice> {
        val pm = context.packageManager
        val density = context.resources.displayMetrics.density
        return manager.installedProviders
            .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
            .filter { it.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER == 0 }
            .mapNotNull { info ->
                val app = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString() }.getOrNull() ?: return@mapNotNull null
                WidgetChoice(info, app, info.loadLabel(pm), (info.minWidth / density).toInt().coerceIn(WIDTH), (info.minHeight / density).toInt().coerceIn(HEIGHT))
            }.sortedWith(compareBy(java.text.Collator.getInstance()) { "${it.app} ${it.label}" })
    }

    fun info(id: Int): AppWidgetProviderInfo? = manager.getAppWidgetInfo(id)

    fun view(context: Context, spot: WidgetSpot): AppWidgetHostView? =
        // Another app draws this, so it can fail in ways of its own.
        runCatching { info(spot.id)?.let { host.createView(context, spot.id, it).apply { setPadding(0, 0, 0, 0) } } }.onFailure { Troubles.note(context, it) }.getOrNull()

    fun delete(id: Int) { runCatching { host.deleteAppWidgetId(id) } }

    /** Whether the widget has to be set up before it shows anything. */
    fun needsSetup(id: Int): Boolean {
        val info = info(id) ?: return false
        val optional = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE or AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL
        return info.configure != null && info.widgetFeatures and optional != optional
    }

    companion object {
        private const val HOST = 7
        val WIDTH = 80..640
        val HEIGHT = 56..480

        fun size(width: Int, height: Int) = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)
            putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(width.toFloat(), height.toFloat())))
        }
    }
}

/** A widget that can also be held, to change its row. Ordinary touches still reach the widget. */
class HoldableView(context: Context) : AppWidgetHostView(context) {
    var onHold: () -> Unit = {}
    private var held = false
    private var downX = 0f
    private var downY = 0f
    private val hold = Runnable { held = true; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); onHold() }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                held = false; downX = event.x; downY = event.y
                postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                val slop = ViewConfiguration.get(context).scaledTouchSlop
                if (kotlin.math.abs(event.x - downX) > slop || kotlin.math.abs(event.y - downY) > slop) removeCallbacks(hold)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(hold)
                if (held) event.action = MotionEvent.ACTION_CANCEL // letting go after a hold isn't a tap
            }
        }
        return super.dispatchTouchEvent(event) || true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onDetachedFromWindow() {
        removeCallbacks(hold)
        super.onDetachedFromWindow()
    }
}
