package com.douyin.liquiddock.app

import android.graphics.Color.TRANSPARENT
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import com.douyin.liquiddock.status.StatusChecker
import top.yukonga.miuix.kmp.theme.*

class MainActivity : ComponentActivity() {
    private var refreshKey by mutableIntStateOf(0)
    override fun onResume() { super.onResume(); refreshKey++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = ThemePrefs(this)
        setContent {
            var mode by remember { mutableStateOf(prefs.mode) }
            var hwDecodeEnabled by remember { mutableStateOf(prefs.hwDecodeEnabled) }
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(TRANSPARENT) else SystemBarStyle.light(TRANSPARENT, TRANSPARENT)
                enableEdgeToEdge(style, style)
            }
            val report = remember(refreshKey) { StatusChecker.check(this) }
            MiuixTheme(colors = if (dark) darkColorScheme() else lightColorScheme()) {
                MainScreen(
                    light = !dark,
                    mode = mode,
                    setMode = { mode = it; prefs.mode = it },
                    hwDecodeEnabled = hwDecodeEnabled,
                    setHwDecodeEnabled = { hwDecodeEnabled = it; prefs.hwDecodeEnabled = it },
                    report = report,
                    refresh = { refreshKey++ },
                )
            }
        }
    }
}
