package com.douyin.liquiddock.status

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

data class ModuleCheckReport(
    val lsposedActivated: Boolean, val xposedApiVersion: Int,
    val douyinInstalled: Boolean, val douyinVersionName: String?, val douyinVersionCode: Long,
    val douyinLiteInstalled: Boolean, val douyinLiteVersionName: String?,
    val cloneInstalled: Boolean, val cloneVersionName: String?,
    val agslSupported: Boolean, val lastDouyinActiveMs: Long, val lastDouyinVersion: String?, val lastDouyinTabs: Int
) {
    val anyDouyinInstalled: Boolean get() = douyinInstalled || douyinLiteInstalled || cloneInstalled
}

object StatusChecker {
    private const val CLONE = "$DOUYIN.yyds"
    @Suppress("DEPRECATION")
    fun check(context: Context): ModuleCheckReport {
        val pkg = try { context.packageManager.getPackageInfo(DOUYIN, 0) }
        catch (_: PackageManager.NameNotFoundException) { null }
        val litePkg = try { context.packageManager.getPackageInfo(DOUYIN_LITE, 0) }
        catch (_: PackageManager.NameNotFoundException) { null }
        val clone = try { context.packageManager.getPackageInfo(CLONE, 0) }
        catch (_: PackageManager.NameNotFoundException) { null }
        val prefs = context.getSharedPreferences(STATUS_PREFS, Context.MODE_PRIVATE)
        return ModuleCheckReport(
            ModuleStatus.isActivated(), ModuleStatus.getXposedApiVersion(), pkg != null, pkg?.versionName,
            pkg?.let { if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else it.versionCode.toLong() } ?: 0L,
            litePkg != null, litePkg?.versionName, clone != null, clone?.versionName,
            Build.VERSION.SDK_INT >= 33, prefs.getLong("last_active_ms", 0), prefs.getString("douyin_version", null), prefs.getInt("tabs", 0)
        )
    }

    fun launchDouyin(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(DOUYIN)
            ?: context.packageManager.getLaunchIntentForPackage(DOUYIN_LITE)
            ?: context.packageManager.getLaunchIntentForPackage(CLONE)
            ?: return false
        return runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}
