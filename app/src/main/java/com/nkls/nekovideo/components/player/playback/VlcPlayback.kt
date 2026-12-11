package com.nkls.nekovideo.components.player.playback

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import android.util.Size
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import java.io.Closeable
import java.io.File
import java.io.IOException

@OptIn(UnstableApi::class)
internal class VlcPlayback(
    private val context: Context,
    private val library: LibVLC,
    private val handler: Handler,
    initialPlayWhenReady: Boolean,
    private val handleAudioFocus: Boolean,
    initiallyAllowBackgroundPlayback: Boolean,
    private val onChanged: () -> Unit,
    private val onEnded: (interruptedPositionMs: Long?) -> Unit
) : Closeable {
    private val player = MediaPlayer(library)
    private var input: AssetFileDescriptor? = null
    private val subtitleFiles = mutableListOf<File>()
    private var subtitleLoading: Job? = null
    private var mediaAttached = false
    private var media: Media? = null
    private var output: Any? = null
    private var remoteOutputSize: Size? = null
    private val onOutputLayout = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateWindowSize() }
    private val onOutputSurface = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) = updateWindowSize()
        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = updateWindowSize()
        override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
    }
    private var standbyOutput: ImageReader? = null
    private var allowBackgroundPlayback = initiallyAllowBackgroundPlayback
    private var displayedPictures = 0
    private var firstFramePending = false
    private var firstFrameReported = false
    private var outputAttachedAt = 0L
    private var outputSwitchPositionMs: Long? = null
    private var outputSwitchedAt = 0L
    private var lastVideoSize = VideoSize.UNKNOWN
    private val checkVideoFrame = object : Runnable {
        override fun run() {
            if (closed || output == null || firstFrameReported) return
            if (detectFirstFrame()) {
                onChanged()
                return
            }
            val elapsed = SystemClock.uptimeMillis() - outputAttachedAt
            if (started && player.videoTrack == -1) player.setVideoTrackEnabled(true)
            if (elapsed < 3_000) handler.postDelayed(this, 40)
        }
    }
    private var pendingPosition: Long? = null
    private var nativePlaybackRequested = false
    private var started = false
    private var opening = false
    private var closed = false
    private var closedPositionMs = 0L
    private var volume = 1f
    private var playbackSpeed = 1f
    private var trackSelectionParameters: TrackSelectionParameters? = null
    private var externalSubtitles = false
    private var lastTracks = Tracks.EMPTY
    private val waitingForVideoOutput: Boolean get() = output == null && !allowBackgroundPlayback

    private val audioManager = context.getSystemService(AudioManager::class.java)!!
    private var hasAudioFocus = false
    private val audioFocus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener(::onAudioFocusChanged, handler)
        .build()

    var playbackState = Player.STATE_BUFFERING
        private set
    var error: PlaybackException? = null
        private set
    var playWhenReady = initialPlayWhenReady
        private set
    var suppressed = false
        private set
    val durationMs: Long get() = player.length.takeIf { it >= 0 } ?: C.TIME_UNSET
    val positionMs: Long get() = if (closed) closedPositionMs else pendingPosition ?: player.time.coerceAtLeast(0)
    val seekable: Boolean get() = player.isSeekable
    val canRestoreOnNewOutput: Boolean
        get() = nativePlaybackRequested && playbackState != Player.STATE_ENDED && error == null
    val videoSize: VideoSize
        get() = player.currentVideoTrack?.let { track ->
            val aspect = if (track.sarDen > 0 && track.sarNum > 0) {
                track.sarNum.toFloat() / track.sarDen
            } else {
                1f
            }
            if (track.orientation in IMedia.VideoTrack.Orientation.LeftTop..IMedia.VideoTrack.Orientation.RightBottom) {
                VideoSize(track.height, track.width, 1f / aspect)
            } else {
                VideoSize(track.width, track.height, aspect)
            }
        }?.takeIf { it.width > 0 && it.height > 0 }?.also { lastVideoSize = it } ?: lastVideoSize

    fun open(item: MediaItem, factory: DataSource.Factory, position: Long) {
        val config = checkNotNull(item.localConfiguration)
        val uri = config.uri
        val opened = when (uri.scheme) {
            "locked" -> {
                val fd = openPrivateVideoDescriptor(context, factory, uri)
                val descriptor = AssetFileDescriptor(fd, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
                input = descriptor
                Media(library, fd.fileDescriptor)
            }
            "content" -> {
                val descriptor = context.contentResolver.openAssetFileDescriptor(uri, "r")
                    ?: throw IOException("Could not open video content")
                input = descriptor
                Media(library, descriptor)
            }
            else -> Media(library, uri)
        }
        media = opened
        opened.setHWDecoderEnabled(true, false)
        opened.addOption(":no-video-title-show")
        pendingPosition = position.takeIf { it > 0 }
        player.setEventListener(::onEvent)
        subtitleLoading = CoroutineScope(Dispatchers.Main.immediate).launch {
            for (subtitle in config.subtitleConfigurations) {
                try {
                    val source = openSubtitleSource(subtitle)
                    opened.addSlave(IMedia.Slave(IMedia.Slave.Type.Subtitle, 4, source))
                    externalSubtitles = true
                } catch (error: IOException) {
                    Log.w("VlcPlayback", "Could not open an external subtitle", error)
                } catch (error: SecurityException) {
                    Log.w("VlcPlayback", "Could not access an external subtitle", error)
                }
            }
            player.media = opened
            mediaAttached = true
            startWhenOutputIsReady()
        }
    }

    private suspend fun openSubtitleSource(subtitle: MediaItem.SubtitleConfiguration): String {
        val uri = subtitle.uri
        if (uri.scheme != "content") return uri.toString()

        // VLC may reopen a subtitle to detect its format. Keep the original document URI
        // in the MediaItem and give VLC a seekable copy with the original extension.
        val extension = ExternalSubtitleFormat.fromFile(uri, subtitle.label)?.name?.lowercase()
            ?: throw IOException("Unknown subtitle format")
        val file = File.createTempFile("external-subtitle-", ".$extension", context.cacheDir)
        try {
            withContext(Dispatchers.IO) {
                val stream = context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Could not read subtitle document")
                stream.use { input -> file.outputStream().use { output -> input.copyTo(output) } }
            }
        } catch (error: Exception) {
            file.delete()
            throw error
        }
        subtitleFiles.add(file)
        return Uri.fromFile(file).toString()
    }

    fun start() {
        opening = true
        startWhenOutputIsReady()
    }

    private fun startWhenOutputIsReady() {
        if (!opening || !mediaAttached || nativePlaybackRequested || waitingForVideoOutput) return
        nativePlaybackRequested = true
        if (output == null) setVideoOutput(null)
        if (playWhenReady) requestAudioFocus()
        // Starting before the first surface can make a video-only item end during the swap.
        player.play()
        updateVolume()
    }

    fun setVideoOutput(value: Any?) {
        val vout = player.vlcVout
        val target = value.takeUnless { it is Surface && !it.isValid }
        if (output === target && (target != null || standbyOutput != null)) return
        if (target == null && !opening) return
        val replacingOutput = vout.areViewsAttached()
        outputSwitchedAt = SystemClock.uptimeMillis()
        outputSwitchPositionMs = positionMs.takeIf {
            replacingOutput && nativePlaybackRequested && playbackState != Player.STATE_ENDED &&
                (!started || durationMs > it + 750)
        }
        handler.removeCallbacks(checkVideoFrame)
        removeOutputCallbacks()
        if (replacingOutput) vout.detachViews()
        output = target
        if (target != null) allowBackgroundPlayback = true
        firstFrameReported = false
        firstFramePending = false
        displayedPictures = media?.stats?.displayedPictures ?: 0
        when (target) {
            is SurfaceView -> vout.setVideoView(target)
            is TextureView -> vout.setVideoView(target)
            is SurfaceHolder -> vout.setVideoSurface(target.surface, target)
            is Surface -> vout.setVideoSurface(target, null)
            null -> {
                val reader = ImageReader.newInstance(16, 16, PixelFormat.RGBA_8888, 2,
                    HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
                reader.setOnImageAvailableListener({ pending ->
                    runCatching { pending.acquireLatestImage()?.close() }
                }, handler)
                standbyOutput = reader
                vout.setVideoSurface(reader.surface, null)
            }
            else -> error("Unsupported video output")
        }
        when (target) {
            is SurfaceView -> target.holder.addCallback(onOutputSurface)
            is SurfaceHolder -> target.addCallback(onOutputSurface)
            is TextureView -> target.addOnLayoutChangeListener(onOutputLayout)
        }
        updateWindowSize()
        vout.attachViews()
        if (target != null) {
            standbyOutput?.close()
            standbyOutput = null
            outputAttachedAt = SystemClock.uptimeMillis()
            handler.post(checkVideoFrame)
            startWhenOutputIsReady()
            if (started && playWhenReady) setPlayWhenReady(true)
        }
    }

    fun setRemoteOutputSize(size: Size?) {
        remoteOutputSize = size
        if (output is Surface) updateWindowSize()
    }

    private fun updateWindowSize() {
        val size = when (val target = output) {
            is SurfaceView -> target.holder.surfaceFrame.let { Size(it.width(), it.height()) }
            is SurfaceHolder -> target.surfaceFrame.let { Size(it.width(), it.height()) }
            is TextureView -> Size(target.width, target.height)
            is Surface -> remoteOutputSize ?: context.resources.displayMetrics.let { Size(it.widthPixels, it.heightPixels) }
            else -> Size(16, 16)
        }
        if (size.width > 0 && size.height > 0) player.vlcVout.setWindowSize(size.width, size.height)
    }

    private fun removeOutputCallbacks() {
        when (val target = output) {
            is SurfaceView -> target.holder.removeCallback(onOutputSurface)
            is SurfaceHolder -> target.removeCallback(onOutputSurface)
            is TextureView -> target.removeOnLayoutChangeListener(onOutputLayout)
        }
    }

    fun consumeFirstFrame(): Boolean = firstFramePending.also { firstFramePending = false }

    fun setPlayWhenReady(value: Boolean) {
        playWhenReady = value
        if (value) {
            if (opening && !waitingForVideoOutput) requestAudioFocus()
            if (started && !suppressed && !waitingForVideoOutput) player.play()
        } else {
            if (started) player.pause()
            abandonAudioFocus()
            suppressed = false
        }
        updateVolume()
    }

    fun seekTo(position: Long) {
        if (started && seekable) {
            player.setTime(position)
        } else {
            pendingPosition = position
        }
    }

    fun setVolume(value: Float) {
        volume = value
        updateVolume()
    }

    fun setPlaybackSpeed(value: Float) {
        playbackSpeed = value
        if (started) player.rate = value
    }

    fun setTrackSelection(parameters: TrackSelectionParameters) {
        trackSelectionParameters = parameters
        if (!started) return
        selectTrack(parameters, C.TRACK_TYPE_AUDIO, player.audioTrack, player::setAudioTrack)
        selectTrack(parameters, C.TRACK_TYPE_TEXT, player.spuTrack, player::setSpuTrack)
    }

    private fun selectTrack(
        parameters: TrackSelectionParameters,
        type: Int,
        selectedId: Int,
        select: (Int) -> Boolean
    ) {
        val groups = tracks().groups.filter { it.type == type }
        val override = parameters.overrides.values.firstOrNull { it.type == type }
        val matching = groups.firstOrNull { it.mediaTrackGroup.id == override?.mediaTrackGroup?.id }
        val preferred = if (type == C.TRACK_TYPE_AUDIO) {
            parameters.preferredAudioLanguages
        } else {
            parameters.preferredTextLanguages
        }
        val preferredGroup = preferred.firstNotNullOfOrNull { language ->
            groups.firstOrNull { it.getTrackFormat(0).language.equals(language, ignoreCase = true) }
        }
        val nextId = when {
            type in parameters.disabledTrackTypes -> -1
            matching != null && override!!.trackIndices.isEmpty() -> -1
            matching != null -> matching.getTrackFormat(0).id?.toIntOrNull()
            preferredGroup != null -> preferredGroup.getTrackFormat(0).id?.toIntOrNull()
            type == C.TRACK_TYPE_AUDIO && selectedId == -1 -> groups.firstOrNull()
                ?.getTrackFormat(0)?.id?.toIntOrNull()
            type == C.TRACK_TYPE_TEXT && selectedId == -1 && externalSubtitles -> groups.lastOrNull()
                ?.getTrackFormat(0)?.id?.toIntOrNull()
            else -> null
        }
        if (nextId != null && nextId != selectedId) select(nextId)
    }

    fun tracks(): Tracks {
        if (!started) return Tracks.EMPTY
        val source = media ?: return Tracks.EMPTY
        val details = (0 until source.trackCount).mapNotNull(source::getTrack).associateBy { it.id to it.type }
        val available = Tracks(buildList {
            fun addTracks(descriptions: Array<MediaPlayer.TrackDescription>?, selected: Int, vlcType: Int, mime: String) {
                for (description in descriptions.orEmpty()) {
                    if (description.id == -1) continue
                    val detail = details[description.id to vlcType]
                    val format = Format.Builder().setId(description.id.toString()).setSampleMimeType(mime)
                        .setLabel(detail?.description?.takeIf { it.isNotBlank() } ?: description.name)
                        .setLanguage(detail?.language).setCodecs(detail?.codec)
                    if (detail is IMedia.AudioTrack) format.setChannelCount(detail.channels).setSampleRate(detail.rate)
                    if (detail is IMedia.VideoTrack) format.setWidth(detail.width).setHeight(detail.height)
                    val group = TrackGroup("vlc-$vlcType-${description.id}", format.build())
                    add(Tracks.Group(group, false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(description.id == selected)))
                }
            }
            addTracks(player.audioTracks, player.audioTrack, IMedia.Track.Type.Audio, MimeTypes.AUDIO_UNKNOWN)
            addTracks(player.videoTracks, player.videoTrack, IMedia.Track.Type.Video, MimeTypes.VIDEO_UNKNOWN)
            addTracks(player.spuTracks, player.spuTrack, IMedia.Track.Type.Text, MimeTypes.TEXT_UNKNOWN)
        })
        if (available.groups.isNotEmpty()) lastTracks = available
        return if (playbackState == Player.STATE_ENDED && available.groups.isEmpty()) lastTracks else available
    }

    private fun onEvent(event: MediaPlayer.Event) {
        if (closed) return
        when (event.type) {
            MediaPlayer.Event.Playing -> {
                started = true
                playbackState = Player.STATE_READY
                applyPendingSeek()
                player.rate = playbackSpeed
                trackSelectionParameters?.let(::setTrackSelection)
                if (!playWhenReady || suppressed || waitingForVideoOutput) player.pause()
                updateVolume()
            }
            MediaPlayer.Event.Buffering -> {
                playbackState = if (started && (event.buffering >= 100f || !playWhenReady || suppressed || waitingForVideoOutput)) {
                    Player.STATE_READY
                } else {
                    Player.STATE_BUFFERING
                }
            }
            MediaPlayer.Event.SeekableChanged -> applyPendingSeek()
            MediaPlayer.Event.ESAdded -> trackSelectionParameters?.let(::setTrackSelection)
            MediaPlayer.Event.EndReached -> {
                playbackState = Player.STATE_ENDED
                // LibVLC can report EOF when detaching the only selected stream (video without audio).
                val interruptedAt = outputSwitchPositionMs.takeIf {
                    SystemClock.uptimeMillis() - outputSwitchedAt < 750
                }
                onEnded(interruptedAt)
                return
            }
            MediaPlayer.Event.EncounteredError -> {
                fail(IOException("LibVLC could not play this video"))
                return
            }
            MediaPlayer.Event.TimeChanged, MediaPlayer.Event.Vout, MediaPlayer.Event.PositionChanged,
            MediaPlayer.Event.ESDeleted, MediaPlayer.Event.ESSelected,
            MediaPlayer.Event.LengthChanged, MediaPlayer.Event.Paused -> Unit
            else -> return
        }
        detectFirstFrame()
        onChanged()
    }

    private fun detectFirstFrame(): Boolean {
        if (firstFrameReported || output == null) return false
        val pictures = media?.stats?.displayedPictures ?: return false
        // LibVLC may reset this counter when the output is recreated.
        if (pictures <= 0 || pictures == displayedPictures) return false
        firstFrameReported = true
        firstFramePending = true
        handler.removeCallbacks(checkVideoFrame)
        return true
    }

    fun fail(cause: Throwable) {
        playbackState = Player.STATE_IDLE
        error = PlaybackException("LibVLC playback failed", cause, PlaybackException.ERROR_CODE_UNSPECIFIED)
        abandonAudioFocus()
        onChanged()
    }

    private fun applyPendingSeek() {
        val position = pendingPosition ?: return
        if (started && seekable) {
            player.setTime(position)
            pendingPosition = null
        }
    }

    private fun updateVolume() {
        player.setVolume(if (playWhenReady && !suppressed && started && !waitingForVideoOutput) (volume * 100).toInt() else 0)
    }

    private fun requestAudioFocus() {
        if (!handleAudioFocus || hasAudioFocus) return
        hasAudioFocus = audioManager.requestAudioFocus(audioFocus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        suppressed = !hasAudioFocus
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus) return
        audioManager.abandonAudioFocusRequest(audioFocus)
        hasAudioFocus = false
    }

    private fun onAudioFocusChanged(change: Int) {
        if (closed) return
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                suppressed = false
                if (playWhenReady && !waitingForVideoOutput) player.play()
            }
            AudioManager.AUDIOFOCUS_LOSS -> setPlayWhenReady(false)
            else -> {
                suppressed = true
                player.pause()
            }
        }
        updateVolume()
        onChanged()
    }

    override fun close() {
        if (closed) return
        closedPositionMs = positionMs
        closed = true
        subtitleLoading?.cancel()
        handler.removeCallbacks(checkVideoFrame)
        removeOutputCallbacks()
        abandonAudioFocus()
        player.setEventListener(null)
        if (player.vlcVout.areViewsAttached()) player.vlcVout.detachViews()
        player.release()
        standbyOutput?.close()
        media?.release()
        input?.close()
        subtitleFiles.forEach { it.delete() }
    }
}
