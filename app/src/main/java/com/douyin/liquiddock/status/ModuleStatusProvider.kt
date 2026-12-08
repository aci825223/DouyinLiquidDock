package com.douyin.liquiddock.status

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle

internal const val DOUYIN = "com.ss.android.ugc.aweme"
internal const val DOUYIN_LITE = "$DOUYIN.lite"
internal fun isDouyinPackage(pkg: String?) = pkg == DOUYIN || pkg?.startsWith("$DOUYIN.") == true
internal const val STATUS_PREFS = "douyin_status"
internal const val ACTION_DOUYIN_ACTIVE = "com.douyin.liquiddock.ACTION_DOUYIN_ACTIVE"

internal fun persistDouyinReport(context: Context, version: String?, tabs: Int, api: Int) {
    context.getSharedPreferences(STATUS_PREFS, Context.MODE_PRIVATE).edit()
        .putLong("last_active_ms", System.currentTimeMillis())
        .putString("douyin_version", version)
        .putInt("tabs", tabs)
        .putInt("api", api)
        .apply()
}

class ModuleStatusProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (!isDouyinPackage(callingPackage)) throw SecurityException("Douyin reports only")
        require(method == "report_active") { "Unknown status method" }
        persistDouyinReport(requireNotNull(context), arg, extras?.getInt("tabs") ?: 0, extras?.getInt("api") ?: 0)
        return Bundle.EMPTY
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
}

class DouyinStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_DOUYIN_ACTIVE) return
        val token = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra("token", PendingIntent::class.java)
        } else {
            @Suppress("DEPRECATION") intent.getParcelableExtra("token")
        } ?: return
        if (!isDouyinPackage(token.creatorPackage)) return
        persistDouyinReport(
            context,
            intent.getStringExtra("version"),
            intent.getIntExtra("tabs", 0),
            intent.getIntExtra("api", 0)
        )
    }
}
