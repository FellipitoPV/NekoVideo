package com.nkls.nekovideo.components.settings

import android.content.Context
import com.nkls.nekovideo.BuildConfig

internal object ChangelogNotice {
    const val ROUTE = "settings/changelog"
    private const val SEEN_VERSION = "changelog_seen_version"

    private fun preferences(context: Context) =
        context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)

    fun isPending(context: Context): Boolean {
        val seen = preferences(context).getInt(SEEN_VERSION, 0)
        if (seen != 0) return seen < BuildConfig.VERSION_CODE

        // Existing installations predate this preference. A fresh install starts as read.
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (info.lastUpdateTime > info.firstInstallTime) return true
        markRead(context)
        return false
    }

    fun markRead(context: Context) {
        preferences(context).edit().putInt(SEEN_VERSION, BuildConfig.VERSION_CODE).apply()
    }
}
