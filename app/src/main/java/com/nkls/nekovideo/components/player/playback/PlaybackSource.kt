package com.nkls.nekovideo.components.player.playback

import android.net.Uri
import android.provider.MediaStore

internal data class PlaybackSource(val uri: Uri, val subtitles: List<Subtitle>) {
    data class Subtitle(val uri: Uri, val label: String?)
}

// A content URI can also be a network stream. Only shorten the audio queue
// for known local providers, excluding MediaStore's cloud-capable photo picker.
internal fun Uri.useLocalAudioBuffer(packageName: String): Boolean = when (scheme) {
    "file", "locked" -> true
    "content" -> when (authority) {
        MediaStore.AUTHORITY -> pathSegments.getOrNull(1) in setOf("video", "file", "downloads")
        "com.android.providers.media.documents",
        "com.android.externalstorage.documents",
        "com.android.providers.downloads.documents",
        "downloads",
        "$packageName.provider" -> true
        else -> false
    }
    else -> false
}

internal enum class PlaybackState { IDLE, BUFFERING, READY, ENDED }

internal data class PlaybackTrack(
    val id: Int,
    val type: String,
    val language: String?,
    val codec: String?,
    val title: String?,
    val selected: Boolean,
    val channels: Int?,
    val sampleRate: Int?,
    val width: Int?,
    val height: Int?
) {
    val groupId get() = "mpv-$type-$id"
}

internal data class TrackPreference(
    val disabled: Boolean = false,
    val groupId: String? = null,
    val deselect: Boolean = false,
    val languages: List<String> = emptyList()
) {
    /** Null keeps mpv's current selection. "no" explicitly disables a track. */
    fun selection(tracks: List<PlaybackTrack>, type: String, externalSubtitle: Boolean): String? {
        val groups = tracks.filter { it.type == type }
        val selected = groups.firstOrNull { it.selected }
        val matching = groups.firstOrNull { it.groupId == groupId }
        if (disabled || (matching != null && deselect)) return if (selected != null) "no" else null
        val preferred = languages.firstNotNullOfOrNull { language ->
            groups.firstOrNull { it.language.equals(language, ignoreCase = true) }
        }
        val next = matching ?: preferred ?: when {
            selected != null -> null
            type == "audio" -> groups.firstOrNull()
            externalSubtitle -> groups.lastOrNull()
            else -> null
        }
        return next?.takeUnless { it == selected }?.id?.toString()
    }
}

internal data class TrackPreferences(
    val audio: TrackPreference = TrackPreference(),
    val subtitles: TrackPreference = TrackPreference()
)
