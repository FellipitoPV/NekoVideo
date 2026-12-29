package com.nkls.nekovideo.components

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.TextureView
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.core.content.FileProvider
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import com.nkls.nekovideo.MediaPlaybackService
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.helpers.FolderLockManager
import com.nkls.nekovideo.components.helpers.LockedPlaybackSession
import com.nkls.nekovideo.components.helpers.PlaylistManager
import com.nkls.nekovideo.components.helpers.supportedVideoExtensions
import com.nkls.nekovideo.components.player.playback.openPrivateVideoDescriptor
import com.nkls.nekovideo.components.player.playback.reportVideoSurfaceSize
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class AdvertisedFormatsDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun playsAdvertisedFormats() {
        val failures = mutableListOf<String>()
        withPlayer { scenario, controller ->
            for (sample in formatSamples()) {
                val file = File.createTempFile("format-test-", "-$sample", context.cacheDir)
                try {
                    copyFixture(sample, file)
                    val failure = checkPlayback(scenario, controller, Uri.fromFile(file))
                    val result = if (failure == null) "PASS $sample" else "FAIL $sample: $failure"
                    instrumentation.sendStatus(2, Bundle().apply { putString("stream", "$result\n") })
                    if (failure != null) failures.add(result)
                } finally {
                    file.delete()
                }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun generatesThumbnailsForAdvertisedFormats() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("advertisedFormats") == "true")
        val targetSize = OptimizedThumbnailManager.getCurrentThumbnailSize(context)
        val failures = mutableListOf<String>()
        for (sample in formatSamples()) {
            val file = File.createTempFile("format-thumbnail-", "-$sample", context.cacheDir)
            try {
                copyFixture(sample, file)
                val thumbnail = OptimizedThumbnailManager.generateThumbnailSync(context, file.path)
                val failure = if (thumbnail == null) {
                    "no thumbnail"
                } else {
                    val pixels = IntArray(thumbnail.width * thumbnail.height)
                    thumbnail.getPixels(pixels, 0, thumbnail.width, 0, 0, thumbnail.width, thumbnail.height)
                    when {
                        thumbnail.width != targetSize || thumbnail.height != targetSize -> "unexpected thumbnail size"
                        pixels.all { it == pixels.first() } -> "thumbnail is a blank frame"
                        OptimizedThumbnailManager.loadThumbnailFromDiskSync(context, file.path) == null ->
                            "thumbnail could not be read from disk"
                        else -> null
                    }
                }
                val result = if (failure == null) "PASS thumbnail $sample" else "FAIL thumbnail $sample: $failure"
                instrumentation.sendStatus(2, Bundle().apply { putString("stream", "$result\n") })
                if (failure != null) failures.add(result)
            } finally {
                OptimizedThumbnailManager.clearCacheForPath(context, file.path)
                file.delete()
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun seeksInWmvAndAdvancesAcrossDifferentFormats() = withPlayer { scenario, controller ->
        val samples = listOf("wmv2-wma2.wmv", "h264-aac.mp4", "flv1-mp3.flv")
        val files = samples.map { File.createTempFile("mixed-playlist-", "-$it", context.cacheDir) }
        try {
            samples.zip(files).forEach { (sample, file) -> copyFixture(sample, file) }
            var frames = 0
            scenario.onActivity { activity ->
                controller.addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() { frames++ }
                })
                MediaPlaybackService.startWithPlaylist(activity, files.map { Uri.fromFile(it).toString() })
            }
            awaitPlayback(scenario, controller, "WMV did not start") { frames >= 1 && controller.currentPosition >= 300 }
            scenario.onActivity {
                controller.repeatMode = Player.REPEAT_MODE_OFF
                controller.pause()
                controller.seekTo(1_100)
            }
            awaitPlayback(scenario, controller, "WMV seek did not take effect") {
                !controller.isPlaying && controller.currentMediaItemIndex == 0 && controller.currentPosition in 1_000..1_300
            }
            scenario.onActivity { MediaPlaybackService.refreshPlayer(it) }
            awaitPlayback(scenario, controller, "WMV did not retain its position after reopening") {
                controller.playbackState == Player.STATE_READY && !controller.isPlaying &&
                    controller.currentMediaItemIndex == 0 && controller.currentPosition in 1_000..1_300
            }
            scenario.onActivity { controller.play() }
            awaitPlayback(scenario, controller, "MP4 did not play after WMV") {
                frames >= 2 && controller.currentMediaItemIndex == 1 && controller.currentPosition >= 300
            }
            awaitPlayback(scenario, controller, "FLV did not play after MP4") {
                frames >= 3 && controller.currentMediaItemIndex == 2 && controller.currentPosition >= 300
            }
        } finally {
            scenario.onActivity { controller.clearMediaItems() }
            files.forEach { it.delete() }
        }
    }

    @Test
    fun playsWmvFromAPrivateFolder() = withPlayer { scenario, controller ->
        val root = File.createTempFile("private-wmv-", "", context.cacheDir).apply { check(delete() && mkdir()) }
        val folder = File(root, "video").apply { check(mkdir()) }
        val password = "Private video test"
        var path = folder.absolutePath
        try {
            copyFixture("wmv2-wma2.wmv", File(folder, "sample.wmv"))
            var locked = false
            FolderLockManager.lockFolder(context, folder.absolutePath, password,
                onError = { error(it) }, onResolvedPath = { path = it }, onSuccess = { locked = true })
            check(locked)
            val manifest = checkNotNull(FolderLockManager.readManifest(path, password))
            val salt = checkNotNull(FolderLockManager.getSalt(path))
            LockedPlaybackSession.start(FolderLockManager.deriveXorKey(password, salt), manifest, path, password)
            val file = File(path, manifest.files.single().obfuscatedName)
            val uri = Uri.parse("locked://${file.absolutePath}")
            val sample = instrumentation.context.assets.open("playback-formats/wmv2-wma2.wmv").use { it.readBytes() }
            openPrivateVideoDescriptor(context, uri).use { descriptor ->
                check(descriptor.statSize == sample.size.toLong())
                val buffer = ByteArray(64)
                for (offset in listOf(0, sample.size - buffer.size, 8176)) {
                    val count = android.system.Os.pread(descriptor.fileDescriptor, buffer, 0, buffer.size, offset.toLong())
                    check(count == buffer.size && buffer.contentEquals(sample.copyOfRange(offset, offset + count)))
                }
            }
            val failure = checkPlayback(scenario, controller, uri)
            assertTrue(failure, failure == null)
            LockedPlaybackSession.removeSession(path)
            val denied = runCatching { openPrivateVideoDescriptor(context, uri).close() }.exceptionOrNull()
            assertTrue("A closed session must reject new descriptors", denied is java.io.IOException)
        } finally {
            LockedPlaybackSession.removeSession(path)
            if (path.startsWith(root.absolutePath + File.separator)) {
                FolderLockManager.removeFromRegistry(context, path)
            }
            root.deleteRecursively()
        }
    }

    @Test
    fun loadsSupportedExternalSubtitlesFromTheAndroidPicker() = withPlayer { scenario, controller ->
        val video = File.createTempFile("subtitle-video-", ".mp4", context.cacheDir)
        val subtitles = mutableListOf<File>()
        try {
            instrumentation.context.assets.open("video-framing/wide.mp4").use { input ->
                video.outputStream().use { output -> input.copyTo(output) }
            }
            val ass = """
                [Script Info]
                ScriptType: v4.00+
                PlayResX: 320
                PlayResY: 180
                [V4+ Styles]
                Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
                Style: Default,Roboto,28,&H0000FF00,&H000000FF,&H00000000,&H00000000,-1,0,0,0,100,100,0,0,1,1,0,2,6,6,6,1
                [Events]
                Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
                Dialogue: 0,0:00:00.00,0:00:09.00,Default,,0,0,0,,NekoVideo ASS
            """.trimIndent()
            val ssa = """
                [Script Info]
                ScriptType: v4.00
                [V4 Styles]
                Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, TertiaryColour, BackColour, Bold, Italic, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, AlphaLevel, Encoding
                Style: Default,Arial,25,65280,0,0,0,-1,0,1,1,0,2,10,10,10,0,1
                [Events]
                Format: Marked, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
                Dialogue: Marked=0,0:00:00.00,0:00:09.00,Default,,0,0,0,,NekoVideo SSA
            """.trimIndent()
            val vtt = "WEBVTT\n\nSTYLE\n::cue { color: lime; }\n\n00:00:00.000 --> 00:00:09.000\nNekoVideo WebVTT\n"
            val samples = mapOf("srt" to "1\n00:00:00,000 --> 00:00:09,000\nNekoVideo SRT\n",
                "ass" to ass, "ssa" to ssa, "vtt" to vtt)
            val subtitleDirectory = checkNotNull(context.getExternalFilesDir(null))
            for ((extension, contents) in samples) {
                val subtitle = File.createTempFile("selected-subtitle-", ".$extension", subtitleDirectory)
                subtitles.add(subtitle)
                subtitle.writeText(contents)
                // OpenDocument also hands the player a content URI rather than a filesystem path.
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", subtitle)
                scenario.onActivity { activity ->
                    MediaPlaybackService.startWithPlaylist(activity, listOf(Uri.fromFile(video).toString()), playWhenReady = false)
                }
                awaitPlayback(scenario, controller, "Video did not prepare for $extension") {
                    controller.playbackState == Player.STATE_READY &&
                        controller.currentMediaItem?.localConfiguration?.subtitleConfigurations?.isEmpty() == true
                }
                lateinit var result: ListenableFuture<SessionResult>
                scenario.onActivity {
                    result = controller.sendCustomCommand(
                        SessionCommand(MediaPlaybackService.COMMAND_APPLY_EXTERNAL_SUBTITLE, Bundle.EMPTY),
                        Bundle().apply {
                            putString(MediaPlaybackService.EXTRA_SUBTITLE_URI, uri.toString())
                            putString(MediaPlaybackService.EXTRA_SUBTITLE_NAME, subtitle.name)
                        }
                    )
                }
                val response = result.get(10, TimeUnit.SECONDS)
                check(response.resultCode == SessionResult.RESULT_SUCCESS) { "$extension command returned ${response.resultCode}" }
                scenario.onActivity { controller.play() }
                awaitPlayback(scenario, controller, "LibVLC did not select .$extension") {
                    controller.currentTracks.isTypeSelected(C.TRACK_TYPE_TEXT) && controller.currentPosition > 200L
                }
                if (extension != "srt") {
                    lateinit var texture: TextureView
                    scenario.onActivity { activity ->
                        val view = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as PlayerView
                        texture = view.videoSurfaceView as TextureView
                    }
                    awaitPlayback(scenario, controller, "The authored subtitle color was not rendered for .$extension") {
                        val frame = texture.getBitmap(320, 180) ?: return@awaitPlayback false
                        try {
                            val pixels = IntArray(frame.width * frame.height)
                            frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
                            pixels.count { pixel ->
                                android.graphics.Color.green(pixel) > 120 &&
                                    android.graphics.Color.red(pixel) < 100 && android.graphics.Color.blue(pixel) < 100
                            } > 15
                        } finally {
                            frame.recycle()
                        }
                    }
                }
                instrumentation.sendStatus(2, Bundle().apply { putString("stream", "PASS .$extension from content URI\n") })
            }
        } finally {
            scenario.onActivity { controller.clearMediaItems() }
            video.delete()
            subtitles.forEach { it.delete() }
        }
    }

    private fun formatSamples(): List<String> {
        // The fixtures are synthetic FFmpeg test patterns with a two-second sine tone.
        val samples = instrumentation.context.assets.list("playback-formats").orEmpty().sorted()
        val missing = supportedVideoExtensions - samples.map { it.substringAfterLast('.') }.toSet()
        assertTrue("Missing fixtures for $missing", missing.isEmpty())
        return samples
    }

    private fun copyFixture(sample: String, target: File) {
        instrumentation.context.assets.open("playback-formats/$sample").use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
    }

    private fun withPlayer(block: (ActivityScenario<ComponentActivity>, MediaController) -> Unit) {
        // Run this audit explicitly with `am instrument -e advertisedFormats true`.
        assumeTrue(InstrumentationRegistry.getArguments().getString("advertisedFormats") == "true")
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var view: PlayerView
            scenario.onActivity { activity ->
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                view = LayoutInflater.from(activity).inflate(R.layout.view_vlc_player, null) as PlayerView
                activity.setContentView(view)
            }
            val token = SessionToken(context, ComponentName(context, MediaPlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            try {
                val controller = future.get(10, TimeUnit.SECONDS)
                scenario.onActivity {
                    controller.addListener(object : Player.Listener {
                        override fun onSurfaceSizeChanged(width: Int, height: Int) =
                            controller.reportVideoSurfaceSize(width, height)
                    })
                    view.player = controller
                    val size = controller.surfaceSize
                    controller.reportVideoSurfaceSize(size.width, size.height)
                    controller.volume = 0f
                }
                block(scenario, controller)
            } finally {
                scenario.onActivity { activity ->
                    view.player = null
                    MediaController.releaseFuture(future)
                    MediaPlaybackService.stopService(activity, persistContinueWatching = false)
                }
            }
        }
    }

    private fun awaitPlayback(
        scenario: ActivityScenario<ComponentActivity>,
        controller: MediaController,
        message: String,
        condition: () -> Boolean
    ) {
        val deadline = SystemClock.elapsedRealtime() + 8_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            var done = false
            scenario.onActivity {
                check(controller.playerError == null) { "$message: ${controller.playerError}" }
                done = condition()
            }
            if (done) return
            SystemClock.sleep(30)
        }
        error(message)
    }

    private fun checkPlayback(
        scenario: ActivityScenario<ComponentActivity>,
        controller: MediaController,
        uri: Uri
    ): String? {
        val playlist = listOf(uri.toString())
        // The listener and the controller are only read or written on the main thread.
        var renderedFrame = false
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                renderedFrame = true
            }
        }
        scenario.onActivity { activity ->
            controller.addListener(listener)
            MediaPlaybackService.startWithPlaylist(activity, playlist)
        }
        var details = "media item never reached the player"
        try {
            val deadline = SystemClock.elapsedRealtime() + 8_000L
            while (SystemClock.elapsedRealtime() < deadline) {
                var passed = false
                var error: String? = null
                scenario.onActivity {
                    if (PlaylistManager.getFullPlaylist() != playlist || controller.currentMediaItem == null) {
                        return@onActivity
                    }
                    val tracks = controller.currentTracks
                    val audioSelected = tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)
                    val videoPresent = tracks.containsType(C.TRACK_TYPE_VIDEO)
                    val videoSelected = tracks.isTypeSelected(C.TRACK_TYPE_VIDEO)
                    val position = controller.currentPosition
                    details = "state=${controller.playbackState}, firstFrame=$renderedFrame, " +
                        "videoPresent=$videoPresent, videoSelected=$videoSelected, " +
                        "audioSelected=$audioSelected, positionMs=$position"
                    error = controller.playerError?.let { playbackError ->
                        val cause = generateSequence<Throwable>(playbackError) { it.cause }.last()
                        "${playbackError.errorCodeName}: ${cause.javaClass.simpleName}: ${cause.message}"
                    }
                    passed = renderedFrame && audioSelected && position >= 500
                }
                error?.let { return it }
                if (passed) return null
                SystemClock.sleep(50)
            }
            return "timed out ($details)"
        } finally {
            scenario.onActivity {
                controller.removeListener(listener)
                controller.pause()
                controller.clearMediaItems()
            }
        }
    }
}
