package com.mertcan.colorcanyy

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mertcan.colorcanyy.ui.ColorCanyyApp
import com.mertcan.colorcanyy.ui.FollowHaptics
import com.mertcan.colorcanyy.ui.settings.LocalSettings
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme

/** Of AppCompat for the language of the app, see AppLanguage. */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // no scrim behind either; the color of the icons follows the theme, see SystemBars
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)
        val store = (application as ColorCanyyApplication).settings
        setContent {
            val settings by store.state.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalSettings provides settings) {
                if (Build.VERSION.SDK_INT >= 31) {
                    // Android draws the next start before the app runs, and keeps this for it. Older ones know only the dark theme.
                    LaunchedEffect(settings.theme) { splashScreen.setSplashScreenTheme(settings.theme.launch) }
                }
                FollowHaptics()
                ColorCanyyTheme { ColorCanyyApp() }
            }
        }
    }
}
