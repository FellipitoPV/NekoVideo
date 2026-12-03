package com.nkls.nekovideo.components.player

import android.content.Context

object PlaybackModeSettings {
    private const val KEY = "player_playback_mode"

    fun get(context: Context): RepeatMode {
        val name = context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE).getString(KEY, null)
        return RepeatMode.entries.firstOrNull { it.name == name } ?: RepeatMode.NONE
    }

    fun set(context: Context, mode: RepeatMode) {
        context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
            .edit().putString(KEY, mode.name).apply()
    }
}
