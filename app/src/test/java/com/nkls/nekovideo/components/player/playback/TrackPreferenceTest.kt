package com.nkls.nekovideo.components.player.playback

import org.junit.Assert.*
import org.junit.Test

class TrackPreferenceTest {
    private val audio = PlaybackTrack(1, "audio", "en", null, null, true, 2, 48000, null, null)
    private val tracks = listOf(audio, audio.copy(id = 2, language = "pt", selected = false),
        audio.copy(id = 1, type = "sub", selected = false),
        audio.copy(id = 2, type = "sub", selected = false))

    @Test fun explicitTrackWinsOverPreferredLanguage() {
        val preference = TrackPreference(languages = listOf("PT"))
        assertEquals("2", preference.selection(tracks, "audio", false))
        assertNull(preference.copy(groupId = "mpv-audio-1").selection(tracks, "audio", false))
        assertEquals("no", preference.copy(disabled = true).selection(tracks, "audio", false))
    }

    @Test fun externalSubtitlesDefaultToLastTrackOnlyIfNoneSelected() {
        val preference = TrackPreference()
        assertNull(preference.selection(tracks, "sub", false))
        assertEquals("2", preference.selection(tracks, "sub", true))
        assertNull(preference.copy(disabled = true).selection(tracks, "sub", true))
        val selected = tracks + audio.copy(type = "sub", id = 3)
        assertNull(preference.selection(selected, "sub", true))
        assertEquals("no", TrackPreference(groupId = "mpv-sub-3", deselect = true).selection(selected, "sub", true))
    }
}
