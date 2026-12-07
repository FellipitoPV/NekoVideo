package com.nkls.nekovideo.components

import android.content.Context
import com.nkls.nekovideo.R

internal enum class ThumbnailQuality(val value: String, val sizePx: Int, val labelRes: Int) {
    SHARP("high", 240, R.string.thumbnail_quality_sharp),
    MEDIUM("medium", 120, R.string.thumbnail_quality_medium),
    LOW("low", 96, R.string.thumbnail_quality_low);

    fun save(context: Context) {
        context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
            .edit().putString(KEY, value).apply()
    }

    companion object {
        const val KEY = "thumbnail_quality"

        fun read(context: Context): ThumbnailQuality {
            val value = context.getSharedPreferences("nekovideo_settings", Context.MODE_PRIVATE)
                .getString(KEY, null)
            return entries.firstOrNull { it.value == value } ?: SHARP
        }
    }
}
