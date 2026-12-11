package com.nkls.nekovideo.components.player.playback

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import com.nkls.nekovideo.MediaPlaybackService

private val reportSurfaceSizeCommand = SessionCommand(MediaPlaybackService.COMMAND_SET_VIDEO_SURFACE_SIZE, Bundle.EMPTY)

/** Media3 sends the Surface across the session, but size changes stay on the controller. */
@OptIn(UnstableApi::class)
internal fun MediaController.reportVideoSurfaceSize(width: Int, height: Int) {
    if (width <= 0 || height <= 0 || !availableSessionCommands.contains(reportSurfaceSizeCommand)) return
    sendCustomCommand(reportSurfaceSizeCommand, Bundle().apply {
        putInt(MediaPlaybackService.EXTRA_SURFACE_WIDTH, width)
        putInt(MediaPlaybackService.EXTRA_SURFACE_HEIGHT, height)
    })
}
