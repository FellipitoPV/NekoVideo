package com.nkls.nekovideo.components.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi

internal fun MediaItem.playbackSource(): PlaybackSource? = localConfiguration?.let { config ->
    PlaybackSource(config.uri, config.subtitleConfigurations.map { PlaybackSource.Subtitle(it.uri, it.label) })
}

internal fun PlaybackState.media3State() = when (this) {
    PlaybackState.IDLE -> Player.STATE_IDLE
    PlaybackState.BUFFERING -> Player.STATE_BUFFERING
    PlaybackState.READY -> Player.STATE_READY
    PlaybackState.ENDED -> Player.STATE_ENDED
}

internal fun PlaybackRepeat.media3Repeat() = when (this) {
    PlaybackRepeat.OFF -> Player.REPEAT_MODE_OFF
    PlaybackRepeat.ONE -> Player.REPEAT_MODE_ONE
    PlaybackRepeat.ALL -> Player.REPEAT_MODE_ALL
}

internal fun TrackSelectionParameters.preferences(): TrackPreferences {
    fun preference(type: Int, languages: List<String>): TrackPreference {
        val override = overrides.values.firstOrNull { it.type == type }
        return TrackPreference(type in disabledTrackTypes, override?.mediaTrackGroup?.id,
            override?.trackIndices?.isEmpty() == true, languages)
    }
    return TrackPreferences(preference(C.TRACK_TYPE_AUDIO, preferredAudioLanguages),
        preference(C.TRACK_TYPE_TEXT, preferredTextLanguages))
}

@OptIn(UnstableApi::class)
internal fun List<PlaybackTrack>.media3Tracks() = Tracks(map { track ->
    val mime = when (track.type) {
        "audio" -> MimeTypes.AUDIO_UNKNOWN
        "video" -> MimeTypes.VIDEO_UNKNOWN
        else -> MimeTypes.TEXT_UNKNOWN
    }
    val format = Format.Builder().setId(track.id.toString()).setSampleMimeType(mime)
        .setLabel(track.title ?: track.language ?: track.codec)
        .setLanguage(track.language).setCodecs(track.codec)
    track.channels?.let(format::setChannelCount)
    track.sampleRate?.let(format::setSampleRate)
    track.width?.let(format::setWidth)
    track.height?.let(format::setHeight)
    val group = TrackGroup(track.groupId, format.build())
    Tracks.Group(group, false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(track.selected))
})
