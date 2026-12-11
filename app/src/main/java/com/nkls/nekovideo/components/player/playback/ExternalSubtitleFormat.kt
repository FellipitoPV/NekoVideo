package com.nkls.nekovideo.components.player.playback

import android.net.Uri
import androidx.media3.common.MimeTypes

internal enum class ExternalSubtitleFormat(val mimeType: String) {
    SRT(MimeTypes.APPLICATION_SUBRIP),
    VTT(MimeTypes.TEXT_VTT),
    ASS(MimeTypes.TEXT_SSA),
    SSA(MimeTypes.TEXT_SSA);

    companion object {
        val extensionsLabel = entries.joinToString(" · ") { it.name }

        fun fromFile(uri: Uri, displayName: String?): ExternalSubtitleFormat? {
            val extension = (displayName ?: uri.lastPathSegment).orEmpty().substringAfterLast('.', "")
            return entries.firstOrNull { it.name.equals(extension, ignoreCase = true) }
        }
    }
}
