package com.nkls.nekovideo.components.player.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Size
import android.view.Surface

/** Owns playback decisions and the lifetime of one libmpv backend on the main thread.
 * The session's metadata stays opaque to the engine. */
internal class PlaybackController<T : Any>(
    private val context: Context,
    private val handleAudioFocus: Boolean,
    private val normalizeLanguage: (String?) -> String?,
    private val source: (T) -> PlaybackSource?,
    private val sameSource: (T, T) -> Boolean,
    path: (T) -> String,
    private val onChanged: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    val queue = PlaybackQueue(path)
    private val index get() = queue.index
    var playRequested = false
        private set
    var prepared = false
        private set
    var startPosition = 0L
        private set
    var endedPosition: Long? = null
        private set
    private var transitionPosition: Long? = null
    fun consumeTransition() = transitionPosition.also { transitionPosition = null }
    private var output: Any? = null
    private var remoteOutputSize: Size? = null
    private var hasHadVideoOutput = false
    var backend: MpvPlayback? = null
        private set
    var startupError: Throwable? = null
        private set
    private var speed = 1f
    private var trackSelection = TrackPreferences()
    var volume = 1f
        private set

    private fun switchItem() {
        val item = queue.current?.item?.let(source)
        if (item != null && backend?.replaceLocalFile(item, startPosition) == true) {
            endedPosition = null
            return
        }
        openCurrentItem()
    }

    private fun openCurrentItem(hardwareDecoding: Boolean = true) {
        closeBackend()
        val current = queue.current ?: return
        try {
            val item = checkNotNull(source(current.item)) { "Missing playback source" }
            val playback = MpvPlayback(
                context, handler, normalizeLanguage, playRequested, handleAudioFocus, hasHadVideoOutput,
                hardwareDecoding, ::onBackendChanged, ::onItemEnded, ::onDecoderStalled,
                onLoop = { transitionPosition = 0L }
            )
            backend = playback
            playback.open(item, startPosition)
            playback.setLoopFile(queue.loopCurrentFile)
            playback.setVolume(volume)
            playback.setPlaybackSpeed(speed)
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
        Log.w("PlaybackController", "Could not open video", error)
        closeBackend()
        startupError = error
    }

    private fun onBackendChanged() {
        backend?.let { playRequested = it.playWhenReady }
        onChanged()
    }

    private fun onDecoderStalled() {
        startPosition = backend?.positionMs ?: startPosition
        openCurrentItem(hardwareDecoding = false)
        onChanged()
    }

    private fun onItemEnded() {
        val playback = backend ?: return
        val next = queue.nextOnEnd()
        if (next == null || !playRequested) {
            endedPosition = playback.durationMs ?: playback.positionMs
        } else {
            val sameItem = next == index
            queue.select(next)
            startPosition = 0L
            if (sameItem) openCurrentItem() else switchItem()
            transitionPosition = 0L
        }
        onChanged()
    }

    private fun closeBackend() {
        startupError = null
        endedPosition = null
        val playback = backend ?: return
        backend = null
        playback.close()
    }

    fun prepare() {
        if (!prepared || startupError != null || backend?.error != null) {
            prepared = true
            openCurrentItem()
        }
    }

    fun setPlayWhenReady(playWhenReady: Boolean) {
        playRequested = playWhenReady
        val active = backend
        if (playWhenReady && active?.playbackState == PlaybackState.ENDED) {
            startPosition = 0L
            openCurrentItem()
        } else {
            active?.setPlayWhenReady(playWhenReady)
        }
    }

    fun stop() {
        startPosition = backend?.positionMs ?: startPosition
        prepared = false
        closeBackend()
    }

    fun release() {
        closeBackend()
        handler.removeCallbacksAndMessages(null)
        output = null
    }

    fun seek(mediaItemIndex: Int, positionMs: Long) {
        if (mediaItemIndex !in queue.entries.indices) return
        startPosition = positionMs.coerceAtLeast(0L)
        val active = backend
        if (mediaItemIndex == index && active != null && active.playbackState != PlaybackState.ENDED) {
            active.seekTo(startPosition)
        } else {
            queue.select(mediaItemIndex)
            if (prepared) switchItem()
        }
    }

    private fun syncLoop() {
        backend?.setLoopFile(queue.loopCurrentFile)
    }

    fun setItems(items: List<T>, startIndex: Int?, positionMs: Long) {
        val position = if (startIndex == null) backend?.positionMs ?: startPosition else positionMs
        queue.set(items, startIndex ?: index)
        startPosition = position.coerceAtLeast(0L)
        if (prepared) openCurrentItem()
    }

    fun addItems(at: Int, items: List<T>) {
        val wasEmpty = queue.size == 0
        queue.add(at, items)
        syncLoop()
        if (wasEmpty && prepared) openCurrentItem()
    }

    fun replaceItems(from: Int, to: Int, items: List<T>) {
        val current = queue.current?.item
        val replacement = items.getOrNull(index - from)
        val changed = queue.replace(from, to, items, sameSource)
        syncLoop()
        if (!changed) return
        startPosition = if (replacement?.let(source)?.uri == current?.let(source)?.uri) {
            backend?.positionMs ?: startPosition
        } else 0L
        if (prepared) switchItem()
    }

    fun setRepeat(mode: PlaybackRepeat) {
        queue.repeat = mode
        syncLoop()
    }

    fun setVideoOutput(output: Any) {
        if (this.output === output || output is Surface && !output.isValid) return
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

    fun clearVideoOutput(output: Any?) {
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

    fun setVolume(volume: Float) {
        this.volume = volume
        backend?.setVolume(volume)
    }

    fun setSpeed(value: Float) {
        speed = value
        backend?.setPlaybackSpeed(value)
    }

    fun setTrackSelection(value: TrackPreferences) {
        trackSelection = value
        backend?.setTrackSelection(value)
    }
}
