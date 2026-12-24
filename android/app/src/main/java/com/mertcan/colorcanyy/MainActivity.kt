package com.mertcan.colorcanyy

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mertcan.colorcanyy.ui.ColorCanyyApp
import com.mertcan.colorcanyy.ui.settings.LocalSettings
import com.mertcan.colorcanyy.ui.theme.ColorCanyyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // no scrim behind either; the color of the icons follows the theme, see SystemBars
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)
        val store = (application as ColorCanyyApplication).settings
        setContent {
            val settings by store.state.collectAsStateWithLifecycle()
            val view = LocalView.current
            SideEffect { view.isHapticFeedbackEnabled = settings.haptics }
            CompositionLocalProvider(LocalSettings provides settings) { ColorCanyyTheme { ColorCanyyApp() } }
        }
    }
}
