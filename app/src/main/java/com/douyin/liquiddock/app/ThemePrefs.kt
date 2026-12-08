package com.douyin.liquiddock.app

import android.content.Context

enum class ThemeMode(val label: String) { SYSTEM("跟随系统"), LIGHT("浅色模式"), DARK("深色模式") }

class ThemePrefs(context: Context) {
    private val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    var mode: ThemeMode
        get() = ThemeMode.entries.find { it.name == prefs.getString("theme", null) } ?: ThemeMode.SYSTEM
        set(value) { prefs.edit().putString("theme", value.name).apply() }
}
