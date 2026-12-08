package com.douyin.liquiddock.xposed

import android.view.View
import android.view.ViewGroup
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal const val HOST = "com.ss.android.ugc.aweme"
internal const val HOST_LITE = "com.ss.android.ugc.aweme.lite"
internal val SUPPORTED_HOSTS = setOf(HOST, HOST_LITE)
internal const val ACT = "$HOST.splash.SplashActivity"
internal const val BAR = "$HOST.homepage.tab.bottom.ui.tabbar.container.MainBottomTabContainer"
internal const val TAB = "$HOST.homepage.tab.ui.bottom.BottomTab"
internal const val PUB = "$HOST.tools.external.hometab.bottom.PublishButton"

@Volatile private var logFile = File("/data/user/0/$HOST/cache/douyin_liquiddock.log")
private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

private fun writeLogLine(level: String, msg: String) {
    try {
        val line = "${timeFmt.format(Date())} [$level] $msg\n"
        logFile.parentFile?.mkdirs()
        logFile.appendText(line)
    } catch (_: Throwable) {
    }
}

internal fun resetLog(pkg: String = HOST) {
    try {
        logFile = File("/data/user/0/$pkg/cache/douyin_liquiddock.log")
        logFile.parentFile?.mkdirs()
        logFile.writeText("--- DouyinLiquidDock session start ($pkg) ${Date()} ---\n")
    } catch (_: Throwable) {
    }
}

internal fun info(msg: String) {
    android.util.Log.i("DouyinLiquidDock", msg)
    XposedBridge.log("DouyinLiquidDock: $msg")
    writeLogLine("I", msg)
}

internal fun log(e: Throwable) {
    val trace = android.util.Log.getStackTraceString(e)
    android.util.Log.e("DouyinLiquidDock", trace)
    XposedBridge.log("DouyinLiquidDock: $trace")
    writeLogLine("E", trace)
}

internal inline fun guard(block: () -> Unit) {
    try {
        block()
    } catch (e: Throwable) {
        log(e)
    }
}

internal fun tree(v: View): Sequence<View> = sequence {
    yield(v)
    if (v is ViewGroup) {
        for (i in 0 until v.childCount) {
            yieldAll(tree(v.getChildAt(i)))
        }
    }
}

internal fun View.screenX(): Int = IntArray(2).also(::getLocationOnScreen)[0]
internal fun View.currentTab(): Int? = runCatching { XposedHelpers.callMethod(this, "getCurrentTab") as? Int }.getOrNull()
