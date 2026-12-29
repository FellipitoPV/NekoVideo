package com.nkls.nekovideo.components.player.playback

import android.content.Context
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Adapts libmpv playback to the Media3 session and the app's existing video controls. */
@OptIn(UnstableApi::class)
internal class MpvPlayer(
    context: Context,
    handleAudioFocus: Boolean = true
) : SimpleBasePlayer(Looper.getMainLooper()) {
    private val controller = PlaybackController<MediaItem>(
        context, handleAudioFocus,
        normalizeLanguage = { language -> language?.let(Util::normalizeLanguageCode) },
        source = { it.playbackSource() },
        sameSource = { a, b -> a.localConfiguration == b.localConfiguration },
        path = { it.localConfiguration?.tag as? String ?: it.localConfiguration?.uri.toString() },
        onChanged = { invalidateState() }
    )
    private val queue get() = controller.queue
    val playlist: PlaylistView get() = queue
    private var queueTimeline = Timeline.EMPTY
    private var timeline: PlaybackTimeline? = null
    private var trackList: List<PlaybackTrack>? = null
    private var tracks = Tracks.EMPTY
    private var failure: PlaybackException? = null
    private var parameters = PlaybackParameters.DEFAULT
    private var trackSelection = TrackSelectionParameters.DEFAULT
    private var playlistInfo = MediaMetadata.EMPTY

    override fun getState(): State {
        val index = queue.index
        val active = controller.backend
        val state = active?.playbackState?.media3State()
            ?: if (controller.prepared && queue.size == 0) Player.STATE_ENDED else Player.STATE_IDLE
        val available = active?.availableTracks
        if (available !== trackList) {
            trackList = available
            tracks = available?.media3Tracks() ?: Tracks.EMPTY
        }
        val cause = active?.error ?: controller.startupError
        if (failure?.cause !== cause) {
            failure = cause?.let {
                val message = if (active == null) "Could not open video" else "libmpv playback failed"
                PlaybackException(message, it, PlaybackException.ERROR_CODE_UNSPECIFIED)
            }
        }
        val duration = Util.msToUs(active?.durationMs ?: C.TIME_UNSET)
        val seekable = active?.seekable ?: false
        val finishedAt = controller.endedPosition
        val position = finishedAt ?: controller.startPosition
        val mediaTimeline = if (active == null) queueTimeline else {
            timeline?.takeIf { it.matches(queueTimeline, index, duration, seekable) }
                ?: PlaybackTimeline(queueTimeline, index, duration, seekable).also { timeline = it }
        }
        return State.Builder()
            .setAvailableCommands(commands)
            .setPlaylist(mediaTimeline, tracks, queue.current?.item?.mediaMetadata)
            .setCurrentMediaItemIndex(if (queue.size == 0) C.INDEX_UNSET else index)
            .setPlaylistMetadata(playlistInfo)
            .setPlaybackState(state)
            .setIsLoading(state == Player.STATE_BUFFERING)
            .setPlayWhenReady(active?.playWhenReady ?: controller.playRequested, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackSuppressionReason(if (active?.suppressed == true) {
                Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
            } else {
                Player.PLAYBACK_SUPPRESSION_REASON_NONE
            })
            .setPlayerError(failure)
            .setContentPositionMs(PositionSupplier { finishedAt ?: active?.positionMs ?: position })
            .setContentBufferedPositionMs(PositionSupplier {
                if (state == Player.STATE_ENDED && duration != C.TIME_UNSET) Util.usToMs(duration)
                else active?.positionMs ?: position
            })
            .setPlaybackParameters(parameters)
            .setTrackSelectionParameters(trackSelection)
            .setRepeatMode(queue.repeat.media3Repeat())
            .setAudioAttributes(AudioAttributes.DEFAULT)
            .setVolume(controller.volume)
            .setVideoSize(active?.videoSize?.let { VideoSize(it.width, it.height) } ?: VideoSize.UNKNOWN)
            .setNewlyRenderedFirstFrame(active?.consumeFirstFrame() == true)
            .apply {
                controller.consumeTransition()?.let {
                    setPositionDiscontinuity(Player.DISCONTINUITY_REASON_AUTO_TRANSITION, it)
                }
            }
            .build()
    }

    private fun updateQueueTimeline() {
        queueTimeline = if (queue.size == 0) Timeline.EMPTY else State.Builder().setPlaylist(queue.entries.map { entry ->
            MediaItemData.Builder(entry.uid).setMediaItem(entry.item).setMediaMetadata(entry.item.mediaMetadata).build()
        }).build().timeline
        timeline = null
    }

    fun setQueueShuffle(enabled: Boolean) {
        if (queue.shuffled == enabled) return
        queue.setShuffleEnabled(enabled)
        if (enabled) {
            updateQueueTimeline()
            invalidateState()
        }
    }

    override fun handlePrepare() = completed { controller.prepare() }
    override fun handleSetPlayWhenReady(playWhenReady: Boolean) = completed { controller.setPlayWhenReady(playWhenReady) }
    override fun handleStop() = completed { controller.stop() }
    override fun handleRelease() = completed { controller.release() }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int) = completed {
        controller.seek(mediaItemIndex, positionMs)
    }

    override fun handleSetMediaItems(items: List<MediaItem>, startIndex: Int, positionMs: Long) = completed {
        controller.setItems(items, startIndex.takeUnless { it == C.INDEX_UNSET }, positionMs)
        updateQueueTimeline()
    }

    override fun handleAddMediaItems(index: Int, items: List<MediaItem>) = completed {
        controller.addItems(index, items)
        updateQueueTimeline()
    }

    override fun handleMoveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int) = completed {
        queue.move(fromIndex, toIndex, newIndex)
        updateQueueTimeline()
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int) =
        handleReplaceMediaItems(fromIndex, toIndex, emptyList())

    override fun handleReplaceMediaItems(fromIndex: Int, toIndex: Int, items: List<MediaItem>) = completed {
        controller.replaceItems(fromIndex, toIndex, items)
        updateQueueTimeline()
    }

    override fun handleSetRepeatMode(repeatMode: Int) = completed {
        controller.setRepeat(when (repeatMode) {
            Player.REPEAT_MODE_ONE -> PlaybackRepeat.ONE
            Player.REPEAT_MODE_ALL -> PlaybackRepeat.ALL
            else -> PlaybackRepeat.OFF
        })
    }

    override fun handleSetVideoOutput(output: Any) = completed { controller.setVideoOutput(output) }
    override fun handleClearVideoOutput(output: Any?) = completed { controller.clearVideoOutput(output) }
    fun setRemoteVideoSurfaceSize(width: Int, height: Int) = controller.setRemoteVideoSurfaceSize(width, height)
    override fun handleSetVolume(volume: Float) = completed { controller.setVolume(volume) }

    override fun handleSetPlaybackParameters(parameters: PlaybackParameters) = completed {
        this.parameters = parameters
        controller.setSpeed(parameters.speed)
    }

    override fun handleSetTrackSelectionParameters(parameters: TrackSelectionParameters) = completed {
        trackSelection = parameters
        controller.setTrackSelection(parameters.preferences())
    }

    override fun handleSetPlaylistMetadata(metadata: MediaMetadata): ListenableFuture<*> = completed { playlistInfo = metadata }

    private inline fun completed(block: () -> Unit): ListenableFuture<*> {
        block()
        return Futures.immediateVoidFuture()
    }

    private class PlaybackTimeline(
        private val source: Timeline,
        private val index: Int,
        private val duration: Long,
        private val seekable: Boolean
    ) : Timeline() {
        fun matches(source: Timeline, index: Int, duration: Long, seekable: Boolean): Boolean =
            this.source === source && this.index == index && this.duration == duration && this.seekable == seekable

        override fun getWindowCount(): Int = source.windowCount
        override fun getPeriodCount(): Int = source.periodCount
        override fun getIndexOfPeriod(uid: Any): Int = source.getIndexOfPeriod(uid)
        override fun getUidOfPeriod(periodIndex: Int): Any = source.getUidOfPeriod(periodIndex)

        override fun getWindow(windowIndex: Int, window: Window, projectionUs: Long): Window =
            source.getWindow(windowIndex, window, projectionUs).apply {
                if (windowIndex == index) {
                    durationUs = duration
                    isSeekable = seekable
                }
            }

        override fun getPeriod(periodIndex: Int, period: Period, setIds: Boolean): Period =
            source.getPeriod(periodIndex, period, setIds).apply {
                if (windowIndex == index) durationUs = duration
            }
    }

    private companion object {
        val commands = Player.Commands.Builder().addAll(
            Player.COMMAND_PLAY_PAUSE, Player.COMMAND_PREPARE, Player.COMMAND_STOP,
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION, Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_MEDIA_ITEM,
            Player.COMMAND_SEEK_BACK, Player.COMMAND_SEEK_FORWARD, Player.COMMAND_SET_SPEED_AND_PITCH,
            Player.COMMAND_SET_REPEAT_MODE, Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_TIMELINE,
            Player.COMMAND_GET_METADATA, Player.COMMAND_SET_PLAYLIST_METADATA, Player.COMMAND_SET_MEDIA_ITEM,
            Player.COMMAND_CHANGE_MEDIA_ITEMS, Player.COMMAND_GET_AUDIO_ATTRIBUTES, Player.COMMAND_GET_VOLUME,
            Player.COMMAND_SET_VOLUME, Player.COMMAND_SET_VIDEO_SURFACE, Player.COMMAND_GET_TRACKS,
            Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS, Player.COMMAND_RELEASE
        ).build()
    }
}
