package com.nkls.nekovideo.components.helpers

import androidx.media3.common.Player
import com.nkls.nekovideo.components.player.playback.MpvPlayer
import com.nkls.nekovideo.components.player.RepeatMode

/** One physical order for transport buttons, automatic transitions, notifications and PiP. */
object PlaylistPlaybackOrder {
    fun apply(player: Player, mode: RepeatMode) {
        if (player is MpvPlayer) {
            player.setQueueShuffle(mode == RepeatMode.SHUFFLE)
            PlaylistManager.attach(player.playlist)
        } else {
            applyExternalOrder(player, mode)
        }
        player.repeatMode = when (mode) {
            RepeatMode.NONE, RepeatMode.SHUFFLE -> Player.REPEAT_MODE_OFF
            RepeatMode.REPEAT_ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.REPEAT_ONE -> Player.REPEAT_MODE_ONE
        }
    }

    private fun applyExternalOrder(player: Player, mode: RepeatMode) {
        check(player.mediaItemCount == PlaylistManager.getTotalSize())
        PlaylistManager.confirmCurrentIndex(player.currentMediaItemIndex)
        val order = PlaylistManager.setShuffleEnabled(mode == RepeatMode.SHUFFLE)
        val positions = order.indices.toMutableList()
        order.forEachIndexed { target, oldIndex ->
            val source = positions.indexOf(oldIndex)
            if (source != target) {
                player.moveMediaItem(source, target)
                positions.add(target, positions.removeAt(source))
            }
        }
        // Shuffle is represented by the queue itself, not a second Media3 navigation order.
        player.shuffleModeEnabled = false
        PlaylistManager.confirmCurrentIndex(player.currentMediaItemIndex)
    }
}
