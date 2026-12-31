package com.tranchihieu.offlinesing

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tranchihieu.offlinesing.core.ui.OfflineSingTheme
import com.tranchihieu.offlinesing.core.ui.isDark
import dagger.hilt.android.AndroidEntryPoint

// The scrims Android itself puts behind a three button navigation bar.
private val LIGHT_SCRIM = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
private val DARK_SCRIM = Color.argb(0x80, 0x1B, 0x1B, 0x1B)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val appearance: AppearanceViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val saved by appearance.themeMode.collectAsStateWithLifecycle()
            val mode = saved ?: return@setContent
            val dark = mode.isDark(isSystemInDarkTheme())
            // The icons of the system bars follow the app's theme, which may differ from the system's.
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                )
            }
            OfflineSingTheme(mode) {
                OfflineSingApp()
            }
        }
    }
}
