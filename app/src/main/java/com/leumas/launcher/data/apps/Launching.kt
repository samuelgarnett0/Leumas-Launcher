package com.leumas.launcher.data.apps

import android.app.ActivityOptions
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.window.SplashScreen
import com.leumas.launcher.R

/** Apps fade in over the home screen; one that has to start first shows plain colour, not its icon. [still] keeps it from growing as it appears. */
fun Context.seamless(still: Boolean = false): Bundle = ActivityOptions.makeCustomAnimation(this, if (still) R.anim.app_fade else R.anim.app_enter, R.anim.home_stay).apply {
    if (Build.VERSION.SDK_INT >= 33) setSplashScreenStyle(SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR)
}.toBundle()
