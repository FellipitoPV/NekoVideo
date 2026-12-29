package com.nkls.nekovideo.components.player.playback

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.util.Base64
import android.util.Log
import android.util.Size
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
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
import dev.jdtech.mpv.MPVLib
import dev.jdtech.mpv.MPVLib.MpvEvent
import dev.jdtech.mpv.MPVLib.MpvFormat
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(UnstableApi::class)
internal class MpvPlayback(
    private val context: Context,
    private val handler: Handler,
    initialPlayWhenReady: Boolean,
    private val handleAudioFocus: Boolean,
    initiallyAllowBackgroundPlayback: Boolean,
    private val hardwareDecoding: Boolean,
    private val onChanged: () -> Unit,
    private val onEnded: () -> Unit,
    private val onDecoderStalled: () -> Unit,
    private val onLoop: () -> Unit
) : Closeable {
    private val mpv = checkNotNull(MPVLib.create(context)) { "Could not create libmpv" }
    private var input: Closeable? = null
    private var source: String? = null
    private val subtitleFiles = mutableListOf<File>()
    private val subtitleSources = mutableListOf<String>()
    private var certificateFile: File? = null
    private var sourceLoading: Job? = null
    private var output: Any? = null
    private var surface: Surface? = null
    private var ownedSurface: Surface? = null
    private var remoteOutputSize: Size? = null
    private var allowBackgroundPlayback = initiallyAllowBackgroundPlayback
    private var opening = false
    private var loadRequested = false
    private var loaded = false
    private var localFile = false
    private var replacingFile = false
    private var closed = false
    private var playbackRestarted = false
    private var looping = false
    private var firstFramePending = false
    private var firstFrameReported = false
    private var seekBeforeLoaded: Long? = null
    private var seekTarget: Long? = null
    private var bufferingForCache = false
    private var trackSelectionParameters = TrackSelectionParameters.DEFAULT
    private var availableTracks = Tracks.EMPTY
    private val fallBackToSoftwareDecoding = Runnable {
        if (!closed && error == null && !playbackRestarted) {
            onDecoderStalled()
        }
    }

    private val audioManager = checkNotNull(context.getSystemService(AudioManager::class.java))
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
    private val canPlay: Boolean
        get() = playWhenReady && !suppressed
    var durationMs = C.TIME_UNSET
        private set
    var positionMs = 0L
        private set
    var seekable = false
        private set
    var videoSize = VideoSize.UNKNOWN
        private set
    val canRestoreOnNewOutput: Boolean
        get() = loadRequested && playbackState != Player.STATE_ENDED && error == null

    private val holderCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) = setSurface(holder.surface)
        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = updateWindowSize()
        override fun surfaceDestroyed(holder: SurfaceHolder) = setSurface(null)
    }

    private val textureListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
            ownedSurface = Surface(texture)
            setSurface(ownedSurface)
        }

        override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = updateWindowSize()
        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
            setSurface(null)
            ownedSurface?.release()
            ownedSurface = null
            return true
        }
    }

    private val events = object : MPVLib.EventObserver {
        override fun event(eventId: Int) = postEvent(startFile = eventId == MpvEvent.MPV_EVENT_START_FILE) {
            when (eventId) {
                MpvEvent.MPV_EVENT_START_FILE -> {
                    if (replacingFile) {
                        replacingFile = false
                        updatePause()
                    }
                    return@postEvent
                }
                MpvEvent.MPV_EVENT_FILE_LOADED -> {
                    loaded = true
                    seekable = mpv.getPropertyBoolean("seekable") == true
                    // Consecutive files can have the same duration, without a property change.
                    mpv.getPropertyDouble("duration")?.takeIf { it.isFinite() && it >= 0 }?.let {
                        durationMs = (it * 1_000).roundToLong()
                    }
                    seekBeforeLoaded?.let(::seekTo)
                    seekBeforeLoaded = null
                    for (subtitle in subtitleSources) mpv.command(arrayOf("sub-add", subtitle, "auto"))
                    refreshTracks()
                    applyTrackSelection()
                    if (hardwareDecoding && surface != null && availableTracks.isTypeSupported(C.TRACK_TYPE_VIDEO)) {
                        // Some MediaCodec implementations can stall before returning their first frame.
                        handler.postDelayed(fallBackToSoftwareDecoding, FIRST_FRAME_FALLBACK_MS)
                    }
                }
                MpvEvent.MPV_EVENT_VIDEO_RECONFIG -> updateVideoSize()
                MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                    handler.removeCallbacks(fallBackToSoftwareDecoding)
                    playbackRestarted = true
                    seekTarget = null
                    if (canPlay) {
                        mpv.getPropertyDouble("time-pos")?.let { positionMs = (it * 1_000).roundToLong().coerceAtLeast(0) }
                    }
                    updateVideoSize()
                    updatePlaybackState()
                }
                MpvEvent.MPV_EVENT_SEEK -> {
                    // mpv seeks internally at the loop boundary. Keep the surface and ready state
                    // while notifying Media3 of the position reset. User seeks still buffer normally.
                    if (looping && playbackRestarted && seekTarget == null && canPlay) {
                        positionMs = 0L
                        onLoop()
                    } else {
                        playbackRestarted = false
                        updatePlaybackState()
                    }
                }
                MpvEvent.MPV_EVENT_END_FILE -> {
                    fail(IOException("libmpv ended playback unexpectedly"))
                    return@postEvent
                }
                else -> return@postEvent
            }
            if (playbackRestarted && !firstFrameReported && surface != null && videoSize != VideoSize.UNKNOWN) {
                firstFrameReported = true
                firstFramePending = true
            }
            onChanged()
        }

        override fun eventProperty(property: String) {
            if (property == "track-list") postEvent {
                if (loaded) {
                    refreshTracks()
                    applyTrackSelection()
                    onChanged()
                }
            }
        }

        override fun eventProperty(property: String, value: Double) = postEvent {
            if (!value.isFinite()) return@postEvent
            val timeMs = (value * 1_000).roundToLong().coerceAtLeast(0)
            when (property) {
                "duration" -> durationMs = timeMs
                "time-pos" -> if (canPlay && seekTarget == null) positionMs = timeMs
            }
            onChanged()
        }

        override fun eventProperty(property: String, value: Boolean) = postEvent {
            when (property) {
                "seekable" -> seekable = value
                "eof-reached" -> if (value && loaded) {
                    playbackState = Player.STATE_ENDED
                    onEnded()
                    return@postEvent
                }
                "paused-for-cache" -> {
                    bufferingForCache = value
                    updatePlaybackState()
                }
            }
            onChanged()
        }

        override fun eventProperty(property: String, value: Long) = Unit
        override fun eventProperty(property: String, value: String) = Unit
    }

    private fun postEvent(startFile: Boolean = false, action: () -> Unit) {
        handler.post {
            // loadfile replace emits END_FILE for the old item before START_FILE for the new one.
            if (!closed && error == null && playbackState != Player.STATE_ENDED &&
                (!replacingFile || startFile)) action()
        }
    }

    fun open(item: MediaItem, factory: DataSource.Factory, position: Long) {
        val config = checkNotNull(item.localConfiguration)
        positionMs = position
        for ((option, value) in mapOf(
            "config" to "no",
            "idle" to "yes",
            "keep-open" to "yes",
            "vo" to "null",
            "gpu-context" to "android",
            "opengl-es" to "yes",
            "hwdec" to if (hardwareDecoding) "mediacodec" else "no",
            "ao" to "opensles,aaudio,audiotrack",
            "pause" to "yes",
            "tls-verify" to "yes",
            "ytdl" to "no",
            "sub-auto" to "no",
            // Fontconfig can resolve Android's generic family to an OEM clock font.
            "sub-font" to "Roboto",
            "sub-ass-override" to "no",
            "osd-level" to "0"
        )) {
            check(mpv.setOptionString(option, value) >= 0) { "Could not configure libmpv option $option" }
        }
        mpv.addObserver(events)
        mpv.init()
        mpv.observeProperty("time-pos", MpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("duration", MpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("seekable", MpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("eof-reached", MpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("paused-for-cache", MpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("track-list", MpvFormat.MPV_FORMAT_NONE)
        val uri = config.uri
        localFile = uri.scheme == "file" && config.subtitleConfigurations.isEmpty()
        val mediaSource = when (uri.scheme) {
            "locked" -> {
                val descriptor = openPrivateVideoDescriptor(context, factory, uri)
                input = descriptor
                "fd://${descriptor.fd}"
            }
            "content" -> {
                val descriptor = context.contentResolver.openAssetFileDescriptor(uri, "r")
                    ?: throw IOException("Could not open video content")
                input = descriptor
                val fd = "fd://${descriptor.parcelFileDescriptor.fd}"
                val length = descriptor.declaredLength
                if (length == AssetFileDescriptor.UNKNOWN_LENGTH) fd
                else "slice://${descriptor.startOffset}-+$length@$fd"
            }
            "file" -> uri.path ?: throw IOException("Missing video path")
            else -> uri.toString()
        }
        sourceLoading = CoroutineScope(Dispatchers.Main.immediate).launch {
            if (uri.scheme == "http" || uri.scheme == "https") {
                try {
                    val certificates = File.createTempFile("mpv-certificates-", ".pem", context.cacheDir)
                    certificateFile = certificates
                    withContext(Dispatchers.IO) { writeTrustedCertificates(certificates) }
                    mpv.setPropertyString("tls-ca-file", certificates.absolutePath)
                } catch (error: IOException) {
                    fail(error)
                    return@launch
                } catch (error: GeneralSecurityException) {
                    fail(error)
                    return@launch
                }
            }
            for (subtitle in config.subtitleConfigurations) {
                try {
                    subtitleSources.add(openSubtitleSource(subtitle))
                } catch (error: IOException) {
                    Log.w("MpvPlayback", "Could not open an external subtitle", error)
                } catch (error: SecurityException) {
                    Log.w("MpvPlayback", "Could not access an external subtitle", error)
                }
            }
            source = mediaSource
            startWhenOutputIsReady()
        }
    }

    private fun writeTrustedCertificates(file: File) {
        // FFmpeg's TLS backend needs a PEM file to use the same trust anchors as Android.
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        file.bufferedWriter().use { writer ->
            for (manager in factory.trustManagers.filterIsInstance<X509TrustManager>()) {
                for (certificate in manager.acceptedIssuers) {
                    writer.appendLine("-----BEGIN CERTIFICATE-----")
                    writer.appendLine(Base64.encodeToString(certificate.encoded, Base64.DEFAULT).trimEnd())
                    writer.appendLine("-----END CERTIFICATE-----")
                }
            }
        }
    }

    private suspend fun openSubtitleSource(subtitle: MediaItem.SubtitleConfiguration): String {
        val uri = subtitle.uri
        if (uri.scheme == "file") return uri.path ?: throw IOException("Missing subtitle path")
        if (uri.scheme != "content") return uri.toString()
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
        return file.absolutePath
    }

    fun start() {
        opening = true
        startWhenOutputIsReady()
    }

    /** Keep the renderer, surface and audio focus for ordinary local playlist transitions.
     * Descriptor-backed sources and external subtitles need their own resource lifetime. */
    fun replaceLocalFile(item: MediaItem, position: Long): Boolean {
        val config = item.localConfiguration ?: return false
        val path = config.uri.path ?: return false
        if (!localFile || !loaded || closed || error != null || !hardwareDecoding ||
            config.uri.scheme != "file" || config.subtitleConfigurations.isNotEmpty()) return false

        handler.removeCallbacks(fallBackToSoftwareDecoding)
        replacingFile = true
        loaded = false
        playbackRestarted = false
        bufferingForCache = false
        firstFrameReported = false
        firstFramePending = false
        videoSize = VideoSize.UNKNOWN
        availableTracks = Tracks.EMPTY
        durationMs = C.TIME_UNSET
        seekable = false
        playbackState = Player.STATE_BUFFERING
        source = path
        positionMs = position
        seekBeforeLoaded = null
        seekTarget = position.takeIf { it > 0 }
        val options = "aid=auto,sid=auto" + (seekTarget?.let { ",start=${it / 1_000.0}" } ?: "")
        mpv.command(arrayOf("loadfile", path, "replace", "-1", options))
        return true
    }

    private fun startWhenOutputIsReady() {
        val mediaSource = source ?: return
        if (!opening || loadRequested || (!allowBackgroundPlayback && surface == null)) return
        loadRequested = true
        seekBeforeLoaded = null
        seekTarget = positionMs.takeIf { it > 0 }
        if (playWhenReady) requestAudioFocus()
        updatePause()
        val startOptions = seekTarget?.let { "start=${it / 1_000.0}" }.orEmpty()
        mpv.command(arrayOf("loadfile", mediaSource, "replace", "-1", startOptions))
    }

    fun setVideoOutput(value: Any?) {
        if (output === value) return
        removeOutputCallbacks()
        setSurface(null)
        ownedSurface?.release()
        ownedSurface = null
        output = value
        when (value) {
            is SurfaceView -> attachHolder(value.holder)
            is SurfaceHolder -> attachHolder(value)
            is TextureView -> {
                value.surfaceTextureListener = textureListener
                value.surfaceTexture?.let {
                    if (value.isAvailable) textureListener.onSurfaceTextureAvailable(it, value.width, value.height)
                }
            }
            is Surface -> setSurface(value)
        }
    }

    private fun attachHolder(holder: SurfaceHolder) {
        holder.addCallback(holderCallback)
        setSurface(holder.surface)
    }

    private fun removeOutputCallbacks() {
        when (val old = output) {
            is SurfaceView -> old.holder.removeCallback(holderCallback)
            is SurfaceHolder -> old.removeCallback(holderCallback)
            is TextureView -> if (old.surfaceTextureListener === textureListener) old.surfaceTextureListener = null
        }
    }

    private fun setSurface(value: Surface?) {
        val target = value?.takeIf { it.isValid }
        if (surface === target) return
        if (surface != null) {
            mpv.setPropertyString("vo", "null")
            mpv.detachSurface()
        }
        surface = target
        firstFrameReported = false
        firstFramePending = false
        if (target != null) {
            allowBackgroundPlayback = true
            mpv.attachSurface(target)
            updateWindowSize()
            mpv.setPropertyString("vo", "gpu")
        }
        startWhenOutputIsReady()
    }

    fun setRemoteOutputSize(size: Size?) {
        remoteOutputSize = size
        updateWindowSize()
    }

    private fun updateWindowSize() {
        if (surface == null) return
        val size = when (val target = output) {
            is SurfaceView -> target.holder.surfaceFrame.let { Size(it.width(), it.height()) }
            is SurfaceHolder -> target.surfaceFrame.let { Size(it.width(), it.height()) }
            is TextureView -> Size(target.width, target.height)
            else -> remoteOutputSize ?: context.resources.displayMetrics.let { Size(it.widthPixels, it.heightPixels) }
        }
        if (size.width > 0 && size.height > 0) {
            mpv.setPropertyString("android-surface-size", "${size.width}x${size.height}")
        }
    }

    private fun updateVideoSize() {
        val width = mpv.getPropertyInt("dwidth") ?: return
        val height = mpv.getPropertyInt("dheight") ?: return
        val rotation = mpv.getPropertyInt("video-out-params/rotate") ?: 0
        if (width > 0 && height > 0) {
            videoSize = if (rotation % 180 == 0) VideoSize(width, height) else VideoSize(height, width)
        }
    }

    fun consumeFirstFrame(): Boolean = firstFramePending.also { firstFramePending = false }

    fun setLoopFile(enabled: Boolean) {
        if (looping == enabled) return
        looping = enabled
        mpv.setPropertyString("loop-file", if (enabled) "inf" else "no")
    }

    fun setPlayWhenReady(value: Boolean) {
        playWhenReady = value
        if (value && loadRequested) requestAudioFocus()
        if (!value) {
            abandonAudioFocus()
            suppressed = false
        }
        updatePause()
    }

    fun seekTo(position: Long) {
        positionMs = position
        if (!loaded) {
            seekBeforeLoaded = position
            return
        }
        seekTarget = position
        mpv.command(arrayOf("seek", (position / 1_000.0).toString(), "absolute+exact"))
    }

    fun setVolume(volume: Float) = mpv.setPropertyInt("volume", (volume * 100).roundToInt())

    fun setPlaybackSpeed(speed: Float) = mpv.setPropertyDouble("speed", speed.toDouble())

    fun setTrackSelection(parameters: TrackSelectionParameters) {
        trackSelectionParameters = parameters
        if (loaded) applyTrackSelection()
    }

    fun tracks(): Tracks = availableTracks

    private fun refreshTracks() {
        val count = mpv.getPropertyInt("track-list/count") ?: return
        availableTracks = Tracks(buildList {
            for (index in 0 until count) {
                val path = "track-list/$index"
                val id = mpv.getPropertyInt("$path/id") ?: continue
                val type = mpv.getPropertyString("$path/type") ?: continue
                val mime = when (type) {
                    "audio" -> MimeTypes.AUDIO_UNKNOWN
                    "video" -> MimeTypes.VIDEO_UNKNOWN
                    "sub" -> MimeTypes.TEXT_UNKNOWN
                    else -> continue
                }
                val language = mpv.getPropertyString("$path/lang")
                val codec = mpv.getPropertyString("$path/codec")
                val format = Format.Builder().setId(id.toString()).setSampleMimeType(mime)
                    .setLabel(mpv.getPropertyString("$path/title") ?: language ?: codec)
                    .setLanguage(language).setCodecs(codec)
                val selected = mpv.getPropertyBoolean("$path/selected") == true
                if (type == "audio") {
                    mpv.getPropertyInt("$path/demux-channel-count")?.let(format::setChannelCount)
                    mpv.getPropertyInt("$path/demux-samplerate")?.let(format::setSampleRate)
                }
                if (type == "video") {
                    mpv.getPropertyInt("$path/demux-w")?.let(format::setWidth)
                    mpv.getPropertyInt("$path/demux-h")?.let(format::setHeight)
                }
                val group = TrackGroup("mpv-$type-$id", format.build())
                add(Tracks.Group(group, false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(selected)))
            }
        })
    }

    private fun applyTrackSelection() {
        selectTrack(C.TRACK_TYPE_AUDIO, "aid", trackSelectionParameters.preferredAudioLanguages)
        selectTrack(C.TRACK_TYPE_TEXT, "sid", trackSelectionParameters.preferredTextLanguages)
    }

    private fun selectTrack(type: Int, property: String, languages: List<String>) {
        val groups = availableTracks.groups.filter { it.type == type }
        val selected = groups.firstOrNull { it.isSelected }
        val override = trackSelectionParameters.overrides.values.firstOrNull { it.type == type }
        val matching = groups.firstOrNull { it.mediaTrackGroup.id == override?.mediaTrackGroup?.id }
        if (type in trackSelectionParameters.disabledTrackTypes ||
            (matching != null && override?.trackIndices?.isEmpty() == true)
        ) {
            if (selected != null) mpv.setPropertyString(property, "no")
            return
        }
        val preferred = languages.firstNotNullOfOrNull { language ->
            groups.firstOrNull { it.getTrackFormat(0).language.equals(language, ignoreCase = true) }
        }
        val next = matching ?: preferred ?: if (selected == null) {
            if (type == C.TRACK_TYPE_AUDIO) groups.firstOrNull()
            else if (subtitleSources.isNotEmpty()) groups.lastOrNull()
            else null
        } else null
        if (next != null && next != selected) {
            next.getTrackFormat(0).id?.let { mpv.setPropertyString(property, it) }
        }
    }

    private fun updatePlaybackState() {
        playbackState = if (loaded && playbackRestarted && !bufferingForCache) Player.STATE_READY else Player.STATE_BUFFERING
    }

    private fun updatePause() {
        mpv.setPropertyBoolean("pause", !canPlay)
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
        if (closed || !hasAudioFocus) return
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> suppressed = false
            AudioManager.AUDIOFOCUS_LOSS -> setPlayWhenReady(false)
            else -> suppressed = true
        }
        updatePause()
        onChanged()
    }

    private fun fail(cause: Throwable) {
        handler.removeCallbacks(fallBackToSoftwareDecoding)
        playbackState = Player.STATE_IDLE
        error = PlaybackException("libmpv playback failed", cause, PlaybackException.ERROR_CODE_UNSPECIFIED)
        abandonAudioFocus()
        onChanged()
    }

    override fun close() {
        if (closed) return
        closed = true
        handler.removeCallbacks(fallBackToSoftwareDecoding)
        sourceLoading?.cancel()
        removeOutputCallbacks()
        abandonAudioFocus()
        mpv.removeObserver(events)
        mpv.destroy()
        ownedSurface?.release()
        input?.close()
        certificateFile?.delete()
        subtitleFiles.forEach { it.delete() }
    }

    private companion object {
        const val FIRST_FRAME_FALLBACK_MS = 1_500L
    }
}
