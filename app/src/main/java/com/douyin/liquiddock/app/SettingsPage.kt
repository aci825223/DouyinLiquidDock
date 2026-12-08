package com.douyin.liquiddock.app

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference

@Composable
fun SettingsPage(
    mode: ThemeMode,
    setMode: (ThemeMode) -> Unit,
    hwDecodeEnabled: Boolean,
    setHwDecodeEnabled: (Boolean) -> Unit,
) {
    SmallTitle("外观")
    Card {
        WindowDropdownPreference(title = "主题模式", items = ThemeMode.entries.map { it.label }, selectedIndex = mode.ordinal,
            onSelectedIndexChange = { setMode(ThemeMode.entries[it]) })
    }
    SmallTitle("播放优化")
    Card {
        SwitchPreference(
            title = "优先硬件解码（省电）",
            summary = "运行时拦截 ByteVC2 / 软解 AV1 请求并优先硬解，不锁配置文件，重启抖音生效",
            checked = hwDecodeEnabled,
            onCheckedChange = setHwDecodeEnabled,
        )
    }
    SmallTitle("项目仓库")
    Card { Repository("DouyinLiquidDock", "aci825223/DouyinLiquidDock") }
    SmallTitle("参考项目")
    Card {
        Repository("LiquidDock", "allenyelger-hash/LiquidDock", "液态玻璃底栏灵感参考")
        Repository("AndroidLiquidGlass", "Kyant0/AndroidLiquidGlass", "Android 液态玻璃渲染库")
        Repository("Miuix", "compose-miuix-ui/miuix", "HyperOS 风格 Compose 组件库")
    }
}

@Composable
private fun Repository(title: String, slug: String, note: String? = null) {
    val handler = LocalUriHandler.current
    val context = LocalContext.current
    ArrowPreference(title = title, summary = if (note == null) "github.com/$slug" else "$slug · $note", onClick = {
        runCatching { handler.openUri("https://github.com/$slug") }.onFailure {
            Toast.makeText(context, "没有可用的浏览器", Toast.LENGTH_SHORT).show()
        }
    })
}
