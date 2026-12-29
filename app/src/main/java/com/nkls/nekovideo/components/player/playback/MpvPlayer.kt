package com.nkls.nekovideo.components.player.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Size
import android.view.Surface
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
import androidx.media3.datasource.DataSource
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Adapts libmpv playback to the Media3 session and the app's existing video controls. */
@OptIn(UnstableApi::class)
internal class MpvPlayer(
    private val context: Context,
    private val dataSourceFactory: DataSource.Factory,
    private val handleAudioFocus: Boolean = true
) : SimpleBasePlayer(Looper.getMainLooper()) {
    private data class QueueItem(val item: MediaItem, val uid: Any = Any())

    private val handler = Handler(applicationLooper)
    private val queue = mutableListOf<QueueItem>()
    private var queueTimeline = Timeline.EMPTY
    private var timeline: PlaybackTimeline? = null
    private var index = 0
    private var playRequested = false
    private var prepared = false
    private var startPosition = 0L
    private var endedPosition: Long? = null
    private var transitionPosition: Long? = null
    private var repeat = Player.REPEAT_MODE_OFF
    private val loopCurrentFile: Boolean
        get() = repeat == Player.REPEAT_MODE_ONE || (repeat == Player.REPEAT_MODE_ALL && queue.size == 1)
    private var output: Any? = null
    private var remoteOutputSize: Size? = null
    private var hasHadVideoOutput = false
    private var backend: MpvPlayback? = null
    private var startupError: PlaybackException? = null
    private var parameters = PlaybackParameters.DEFAULT
    private var trackSelection = TrackSelectionParameters.DEFAULT
    private var playlistInfo = MediaMetadata.EMPTY
    private var playerVolume = 1f

    override fun getState(): State {
        val active = backend
        val state = active?.playbackState ?: if (prepared && queue.isEmpty()) Player.STATE_ENDED else Player.STATE_IDLE
        val duration = Util.msToUs(active?.durationMs ?: C.TIME_UNSET)
        val seekable = active?.seekable ?: false
        val finishedAt = endedPosition
        val position = finishedAt ?: startPosition
        val mediaTimeline = if (active == null) queueTimeline else {
            timeline?.takeIf { it.matches(queueTimeline, index, duration, seekable) }
                ?: PlaybackTimeline(queueTimeline, index, duration, seekable).also { timeline = it }
        }
        return State.Builder()
            .setAvailableCommands(commands)
            .setPlaylist(mediaTimeline, active?.tracks() ?: Tracks.EMPTY, queue.getOrNull(index)?.item?.mediaMetadata)
            .setCurrentMediaItemIndex(if (queue.isEmpty()) C.INDEX_UNSET else index)
            .setPlaylistMetadata(playlistInfo)
            .setPlaybackState(state)
            .setIsLoading(state == Player.STATE_BUFFERING)
            .setPlayWhenReady(active?.playWhenReady ?: playRequested, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackSuppressionReason(if (active?.suppressed == true) {
                Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
            } else {
                Player.PLAYBACK_SUPPRESSION_REASON_NONE
            })
            .setPlayerError(active?.error ?: startupError)
            .setContentPositionMs(PositionSupplier { finishedAt ?: active?.positionMs ?: position })
            .setContentBufferedPositionMs(PositionSupplier {
                if (state == Player.STATE_ENDED && duration != C.TIME_UNSET) Util.usToMs(duration)
                else active?.positionMs ?: position
            })
            .setPlaybackParameters(parameters)
            .setTrackSelectionParameters(trackSelection)
            .setRepeatMode(repeat)
            .setAudioAttributes(AudioAttributes.DEFAULT)
            .setVolume(playerVolume)
            .setVideoSize(active?.videoSize ?: VideoSize.UNKNOWN)
            .setNewlyRenderedFirstFrame(active?.consumeFirstFrame() == true)
            .apply {
                transitionPosition?.let {
                    setPositionDiscontinuity(Player.DISCONTINUITY_REASON_AUTO_TRANSITION, it)
                    transitionPosition = null
                }
            }
            .build()
    }

    private fun switchItem() {
        val item = queue.getOrNull(index)?.item
        if (item != null && backend?.replaceLocalFile(item, startPosition) == true) {
            endedPosition = null
            return
        }
        openCurrentItem()
    }

    private fun openCurrentItem(hardwareDecoding: Boolean = true) {
        closeBackend()
        val item = queue.getOrNull(index)?.item ?: return
        try {
            val playback = MpvPlayback(
                context, handler, playRequested, handleAudioFocus, hasHadVideoOutput,
                hardwareDecoding, ::onBackendChanged, ::onItemEnded, ::onDecoderStalled,
                onLoop = { transitionPosition = 0L }
            )
            backend = playback
            playback.open(item, dataSourceFactory, startPosition)
            playback.setLoopFile(loopCurrentFile)
            playback.setVolume(playerVolume)
            playback.setPlaybackSpeed(parameters.speed)
            playback.setTrackSelection(trackSelection)
            playback.setRemoteOutputSize(remoteOutputSize)
            playback.setVideoOutput(output)
            playback.start()
        } catch (error: Exception) {
            onStartupFailure(error)
        } catch (error: LinkageError) {
            onStartupFailure(error)
        }
    }

    private fun onStartupFailure(error: Throwable) {
        Log.w("MpvPlayer", "Could not open video", error)
        closeBackend()
        startupError = PlaybackException("Could not open video", error, PlaybackException.ERROR_CODE_UNSPECIFIED)
    }

    private fun onBackendChanged() {
        backend?.let { playRequested = it.playWhenReady }
        invalidateState()
    }

    private fun onDecoderStalled() {
        startPosition = backend?.positionMs ?: startPosition
        openCurrentItem(hardwareDecoding = false)
        invalidateState()
    }

    private fun onItemEnded() {
        val playback = backend ?: return
        val next = when {
            repeat == Player.REPEAT_MODE_ONE -> index
            index + 1 < queue.size -> index + 1
            repeat == Player.REPEAT_MODE_ALL -> 0
            else -> null
        }
        if (next == null || !playRequested) {
            endedPosition = playback.durationMs.takeIf { it != C.TIME_UNSET } ?: playback.positionMs
        } else {
            val sameItem = next == index
            index = next
            startPosition = 0L
            if (sameItem) openCurrentItem() else switchItem()
            transitionPosition = 0L
        }
        invalidateState()
    }

    private fun closeBackend() {
        startupError = null
        endedPosition = null
        val playback = backend ?: return
        backend = null
        playback.close()
    }

    private fun updateQueueTimeline() {
        // A one-item repeat-all queue can grow or shrink without reopening its current item.
        backend?.setLoopFile(loopCurrentFile)
        queueTimeline = if (queue.isEmpty()) Timeline.EMPTY else State.Builder().setPlaylist(queue.map { entry ->
            MediaItemData.Builder(entry.uid).setMediaItem(entry.item).setMediaMetadata(entry.item.mediaMetadata).build()
        }).build().timeline
        timeline = null
    }

    override fun handlePrepare(): ListenableFuture<*> = completed {
        if (!prepared || startupError != null || backend?.error != null) {
            prepared = true
            openCurrentItem()
        }
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> = completed {
        playRequested = playWhenReady
        val active = backend
        if (playWhenReady && active?.playbackState == Player.STATE_ENDED) {
            startPosition = 0L
            openCurrentItem()
        } else {
            active?.setPlayWhenReady(playWhenReady)
        }
    }

    override fun handleStop(): ListenableFuture<*> = completed {
        startPosition = backend?.positionMs ?: startPosition
        prepared = false
        closeBackend()
    }

    override fun handleRelease(): ListenableFuture<*> = completed {
        closeBackend()
        handler.removeCallbacksAndMessages(null)
        output = null
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> = completed {
        if (mediaItemIndex !in queue.indices) return@completed
        startPosition = positionMs.coerceAtLeast(0L)
        val active = backend
        if (mediaItemIndex == index && active != null && active.playbackState != Player.STATE_ENDED) {
            active.seekTo(startPosition)
        } else {
            index = mediaItemIndex
            if (prepared) switchItem()
        }
    }

    override fun handleSetMediaItems(items: List<MediaItem>, startIndex: Int, positionMs: Long): ListenableFuture<*> = completed {
        val targetIndex = if (startIndex == C.INDEX_UNSET) index else startIndex
        val position = if (startIndex == C.INDEX_UNSET) backend?.positionMs ?: startPosition else positionMs
        queue.clear()
        items.mapTo(queue) { QueueItem(it) }
        index = targetIndex.coerceIn(0, queue.lastIndex.coerceAtLeast(0))
        startPosition = position.coerceAtLeast(0L)
        updateQueueTimeline()
        if (prepared) openCurrentItem()
    }

    override fun handleAddMediaItems(index: Int, items: List<MediaItem>): ListenableFuture<*> = completed {
        val wasEmpty = queue.isEmpty()
        queue.addAll(index, items.map { QueueItem(it) })
        if (!wasEmpty && index <= this.index) this.index += items.size
        updateQueueTimeline()
        if (wasEmpty && prepared) openCurrentItem()
    }

    override fun handleMoveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int): ListenableFuture<*> = completed {
        val current = queue.getOrNull(index)?.uid
        val moved = queue.subList(fromIndex, toIndex).toList()
        queue.subList(fromIndex, toIndex).clear()
        queue.addAll(newIndex, moved)
        index = queue.indexOfFirst { it.uid === current }.coerceAtLeast(0)
        updateQueueTimeline()
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> =
        handleReplaceMediaItems(fromIndex, toIndex, emptyList())

    override fun handleReplaceMediaItems(fromIndex: Int, toIndex: Int, items: List<MediaItem>): ListenableFuture<*> = completed {
        val current = queue.getOrNull(index)
        val replacement = items.getOrNull(index - fromIndex)
        val replacingCurrent = index in fromIndex until toIndex
        val sameSource = replacingCurrent && replacement != null &&
            replacement.localConfiguration == current?.item?.localConfiguration
        val replacements = items.mapIndexed { offset, item ->
            if (sameSource && offset == index - fromIndex) QueueItem(item, checkNotNull(current).uid) else QueueItem(item)
        }
        val wasEmpty = queue.isEmpty()
        queue.subList(fromIndex, toIndex).clear()
        queue.addAll(fromIndex, replacements)
        val currentIndex = queue.indexOfFirst { it.uid === current?.uid }
        if (currentIndex >= 0) {
            index = currentIndex
        } else {
            index = (fromIndex + (index - fromIndex).coerceIn(0, items.lastIndex.coerceAtLeast(0)))
                .coerceIn(0, queue.lastIndex.coerceAtLeast(0))
            startPosition = if (replacement?.localConfiguration?.uri == current?.item?.localConfiguration?.uri) {
                backend?.positionMs ?: startPosition
            } else {
                0L
            }
        }
        updateQueueTimeline()
        if (prepared && (wasEmpty || currentIndex < 0)) switchItem()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> = completed {
        repeat = repeatMode
        backend?.setLoopFile(loopCurrentFile)
    }

    override fun handleSetVideoOutput(output: Any): ListenableFuture<*> = completed {
        if (this.output === output || output is Surface && !output.isValid) return@completed
        this.output = output
        hasHadVideoOutput = true
        val active = backend
        if (active?.canRestoreOnNewOutput == true) {
            // Some codecs keep the old surface after an offscreen-to-visible swap.
            // Reopen the decoder on the new surface from the current playback position.
            startPosition = active.positionMs
            openCurrentItem()
        } else {
            active?.setVideoOutput(output)
        }
    }

    override fun handleClearVideoOutput(output: Any?): ListenableFuture<*> = completed {
        if (output == null || this.output === output) {
            this.output = null
            backend?.setVideoOutput(null)
        }
    }

    fun setRemoteVideoSurfaceSize(width: Int, height: Int) {
        val size = Size(width, height)
        if (remoteOutputSize == size) return
        remoteOutputSize = size
        backend?.setRemoteOutputSize(size)
    }

    override fun handleSetVolume(volume: Float): ListenableFuture<*> = completed {
        playerVolume = volume
        backend?.setVolume(volume)
    }

    override fun handleSetPlaybackParameters(parameters: PlaybackParameters): ListenableFuture<*> = completed {
        this.parameters = parameters
        backend?.setPlaybackSpeed(parameters.speed)
    }

    override fun handleSetTrackSelectionParameters(parameters: TrackSelectionParameters): ListenableFuture<*> = completed {
        trackSelection = parameters
        backend?.setTrackSelection(parameters)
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
