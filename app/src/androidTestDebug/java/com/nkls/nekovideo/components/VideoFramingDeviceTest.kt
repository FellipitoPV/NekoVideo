package com.nkls.nekovideo.components

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nkls.nekovideo.MediaPlaybackService
import com.nkls.nekovideo.R
import com.nkls.nekovideo.components.helpers.PlaylistNavigator
import com.nkls.nekovideo.components.player.MediaControllerManager
import com.nkls.nekovideo.components.player.MiniPlayerImproved
import com.nkls.nekovideo.components.player.PlaybackModeSettings
import com.nkls.nekovideo.components.player.RepeatMode
import com.nkls.nekovideo.components.player.RotationMode
import com.nkls.nekovideo.components.player.VideoPlayerOverlay
import com.nkls.nekovideo.components.player.playback.reportVideoSurfaceSize
import com.nkls.nekovideo.components.settings.SettingsManager
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class VideoFramingDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun fitsEveryEdgeInPortraitAndLandscape() {
        val failures = mutableListOf<String>()
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            lateinit var view: PlayerView
            val wideViewport = mutableStateOf(false)
            scenario.onActivity { activity ->
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val metrics = activity.resources.displayMetrics
                val available = minOf(metrics.widthPixels, metrics.heightPixels)
                val shortSide = (available * 0.55f).roundToInt()
                val longSide = (available * 0.85f).roundToInt()
                view = LayoutInflater.from(activity).inflate(R.layout.view_vlc_player, null) as PlayerView
                activity.setContent {
                    val density = LocalDensity.current
                    val wide = wideViewport.value
                    val viewport = with(density) {
                        if (wide) Modifier.size(longSide.toDp(), shortSide.toDp())
                        else Modifier.size(shortSide.toDp(), longSide.toDp())
                    }
                    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black),
                        contentAlignment = Alignment.Center) {
                        AndroidView(factory = { view }, modifier = viewport.graphicsLayer { clip = true })
                    }
                }
            }
            val token = SessionToken(context, ComponentName(context, MediaPlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            try {
                val controller = future.get(10, TimeUnit.SECONDS)
                val listener = object : Player.Listener {
                    override fun onSurfaceSizeChanged(width: Int, height: Int) =
                        controller.reportVideoSurfaceSize(width, height)
                }
                scenario.onActivity {
                    controller.addListener(listener)
                    view.player = controller
                    val size = controller.surfaceSize
                    controller.reportVideoSurfaceSize(size.width, size.height)
                }
                val samples = listOf("wide" to 16f / 9f, "anamorphic" to 16f / 9f,
                    "rotated" to 9f / 16f, "tall" to 9f / 16f)
                for ((sample, ratio) in samples) {
                    val file = File.createTempFile("framing-$sample-", ".mp4", context.cacheDir)
                    try {
                        instrumentation.context.assets.open("video-framing/$sample.mp4").use { input ->
                            file.outputStream().use { input.copyTo(it) }
                        }
                        val uri = Uri.fromFile(file)
                        scenario.onActivity { MediaPlaybackService.startWithPlaylist(it, listOf(uri.toString())) }
                        record("$sample in a portrait viewport", measureFraming(scenario, view, controller, uri, ratio, false), failures)
                        if (sample == "tall") {
                            // Resize the visible Surface while the same clip is playing.
                            scenario.onActivity { wideViewport.value = true }
                            record("tall after resizing to a landscape viewport",
                                measureFraming(scenario, view, controller, uri, ratio, true), failures)
                        }
                    } finally {
                        scenario.onActivity { controller.clearMediaItems() }
                        file.delete()
                    }
                }
            } finally {
                scenario.onActivity {
                    view.player = null
                    MediaController.releaseFuture(future)
                    MediaPlaybackService.stopService(it, persistContinueWatching = false)
                }
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun reopensTheOverlayWithVideoAfterBackgroundPlaybackAndNewArtwork() {
        val savedRotation = SettingsManager.getRotationMode(context)
        val savedPlaybackMode = PlaybackModeSettings.get(context)
        val fixtures = listOf("wide", "tall").map { name ->
            File.createTempFile("reopen-$name-", ".mp4", context.cacheDir).also { file ->
                instrumentation.context.assets.open("video-framing/$name.mp4").use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
        val uris = fixtures.map(Uri::fromFile)
        SettingsManager.setRotationMode(context, RotationMode.PORTRAIT)
        PlaybackModeSettings.set(context, RepeatMode.NONE)
        try {
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                val visible = mutableStateOf(true)
                val token = SessionToken(context, ComponentName(context, MediaPlaybackService::class.java))
                val future = MediaController.Builder(context, token).buildAsync()
                try {
                    val controller = future.get(10, TimeUnit.SECONDS)
                    scenario.onActivity { activity ->
                        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        MediaControllerManager.connect(activity)
                        MediaPlaybackService.startWithPlaylist(activity, uris.map(Uri::toString))
                        activity.setContent {
                            MaterialTheme {
                                Box(Modifier.fillMaxSize()) {
                                    if (!visible.value) MiniPlayerImproved(onOpenPlayer = { visible.value = true })
                                    VideoPlayerOverlay(isVisible = visible.value, canControlRotation = true,
                                        onDismiss = { visible.value = false })
                                }
                            }
                        }
                    }
                    fun assertVisible(uri: Uri, ratio: Float, label: String) {
                        val start = SystemClock.elapsedRealtime()
                        val failure = measureFraming(scenario, null, controller, uri, ratio, false, timeoutMs = 3_500)
                        val elapsed = SystemClock.elapsedRealtime() - start
                        record("$label ($elapsed ms)", failure)
                        assertTrue("$label: $failure", failure == null)
                    }
                    assertVisible(uris[0], 16f / 9f, "First open")

                    var positionBeforeMinimizing = 0L
                    scenario.onActivity {
                        positionBeforeMinimizing = controller.currentPosition
                        visible.value = false
                    }
                    awaitPlayback(scenario, "Playback did not advance with the overlay closed") {
                        controller.isPlaying && controller.currentPosition >= positionBeforeMinimizing + 500
                    }
                    scenario.onActivity { visible.value = true }
                    assertVisible(uris[0], 16f / 9f, "Reopen while playback continues")

                    scenario.onActivity {
                        positionBeforeMinimizing = controller.currentPosition
                        visible.value = false
                    }
                    awaitPlayback(scenario, "The overlay did not return to the miniplayer") {
                        controller.isPlaying && controller.currentPosition >= positionBeforeMinimizing + 500
                    }
                    scenario.onActivity { assertTrue("The miniplayer could not advance", PlaylistNavigator.next(it)) }
                    awaitPlayback(scenario, "The next item did not play in the background") {
                        controller.currentMediaItemIndex == 1 && controller.isPlaying && controller.currentPosition >= 500
                    }
                    awaitPlayback(scenario, "The new video's thumbnail did not reach the session") {
                        controller.currentMediaItem?.localConfiguration?.uri == uris[1] &&
                            controller.currentMediaItem?.mediaMetadata?.artworkData?.isNotEmpty() == true
                    }
                    scenario.onActivity { visible.value = true }
                    assertVisible(uris[1], 9f / 16f, "Reopen after switching videos and generating a thumbnail in the background")
                } finally {
                    scenario.onActivity {
                        visible.value = false
                        MediaController.releaseFuture(future)
                        MediaControllerManager.disconnect()
                        MediaPlaybackService.stopService(it, persistContinueWatching = false)
                    }
                }
            }
        } finally {
            SettingsManager.setRotationMode(context, savedRotation)
            PlaybackModeSettings.set(context, savedPlaybackMode)
            fixtures.forEach { it.delete() }
        }
    }

    private fun awaitPlayback(scenario: ActivityScenario<ComponentActivity>, message: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 4_000
        while (SystemClock.elapsedRealtime() < deadline) {
            var done = false
            scenario.onActivity { done = condition() }
            if (done) return
            SystemClock.sleep(50)
        }
        error(message)
    }

    private fun record(label: String, failure: String?, failures: MutableList<String>? = null) {
        if (failure != null) failures?.add("$label: $failure")
        instrumentation.sendStatus(2, android.os.Bundle().apply {
            putString("stream", if (failure == null) "PASS $label\n" else "FAIL $label: $failure\n")
        })
    }

    private fun measureFraming(
        scenario: ActivityScenario<ComponentActivity>, view: PlayerView?, controller: MediaController,
        uri: Uri, ratio: Float, landscape: Boolean, timeoutMs: Long = 9_000L
    ): String? {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var last = "no visible video frame"
        while (SystemClock.elapsedRealtime() < deadline) {
            var viewport: Rect? = null
            scenario.onActivity { activity ->
                val currentUri = controller.currentMediaItem?.localConfiguration?.uri
                if (currentUri != uri) {
                    last = "expected ${uri.lastPathSegment}, got ${currentUri?.lastPathSegment} " +
                        "(item ${controller.currentMediaItemIndex}, state ${controller.playbackState})"
                    return@onActivity
                }
                val output = view ?: visiblePlayer(activity.window.decorView) ?: return@onActivity
                if (!activity.window.decorView.hasWindowFocus() || !output.isShown || output.width <= 0 || output.height <= 0) {
                    return@onActivity
                }
                if ((output.width > output.height) != landscape) {
                    last = "viewport did not resize (${output.width}x${output.height})"
                    return@onActivity
                }
                if (output.findViewById<View>(androidx.media3.ui.R.id.exo_artwork)?.isShown == true) {
                    last = "the thumbnail is covering the video output"
                    return@onActivity
                }
                viewport = screenBounds(output)
            }
            viewport?.let { visible ->
                last = checkVisibleScreen(visible, ratio) ?: return null
            }
            SystemClock.sleep(80L)
        }
        return last
    }

    private fun visiblePlayer(view: View): PlayerView? {
        if (!view.isShown) return null
        if (view is PlayerView) return view
        if (view is ViewGroup) for (index in 0 until view.childCount) {
            visiblePlayer(view.getChildAt(index))?.let { return it }
        }
        return null
    }

    private fun checkVisibleScreen(viewport: Rect, ratio: Float): String? {
        // Check the composed screen, including the Surface's placement in the window.
        val screen = instrumentation.uiAutomation.takeScreenshot() ?: return "could not capture the display"
        try {
            if (!Rect(0, 0, screen.width, screen.height).contains(viewport)) return "video viewport is outside the display"
            val scale = 256f / maxOf(viewport.width(), viewport.height())
            val width = (viewport.width() * scale).roundToInt().coerceAtLeast(1)
            val height = (viewport.height() * scale).roundToInt().coerceAtLeast(1)
            val crop = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val source = if (screen.config == Bitmap.Config.HARDWARE) screen.copy(Bitmap.Config.ARGB_8888, false) else screen
            try {
                Canvas(crop).drawBitmap(source, viewport, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
                return checkEdges(crop, viewport, ratio)
            } finally {
                if (source !== screen) source.recycle()
                crop.recycle()
            }
        } finally {
            screen.recycle()
        }
    }

    private fun checkEdges(bitmap: Bitmap, viewport: Rect, ratio: Float): String? {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        fun isRed(x: Int, y: Int): Boolean {
            val color = pixels[y * bitmap.width + x]
            val red = Color.red(color)
            return red > 130 && red - Color.green(color) > 65 && red - Color.blue(color) > 65
        }
        var left = bitmap.width
        var top = bitmap.height
        var right = -1
        var bottom = -1
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            if (isRed(x, y)) {
                left = minOf(left, x)
                top = minOf(top, y)
                right = maxOf(right, x)
                bottom = maxOf(bottom, y)
            }
        }
        if (right <= left || bottom <= top) return "the red frame border is missing"
        val actual = Rect(
            viewport.left + (left * viewport.width().toFloat() / bitmap.width).roundToInt(),
            viewport.top + (top * viewport.height().toFloat() / bitmap.height).roundToInt(),
            viewport.left + ((right + 1) * viewport.width().toFloat() / bitmap.width).roundToInt(),
            viewport.top + ((bottom + 1) * viewport.height().toFloat() / bitmap.height).roundToInt()
        )
        val width = minOf(viewport.width().toFloat(), viewport.height() * ratio)
        val height = width / ratio
        val tolerance = 0.05f * maxOf(width, height)
        if (abs(actual.width() - width) > tolerance || abs(actual.height() - height) > tolerance ||
            abs(actual.exactCenterX() - viewport.exactCenterX()) > tolerance ||
            abs(actual.exactCenterY() - viewport.exactCenterY()) > tolerance
        ) return "border $actual, expected ${width.roundToInt()}x${height.roundToInt()} centered in $viewport"
        val centerX = (left + right) / 2
        val centerY = (top + bottom) / 2
        val stripX = ((right - left) / 12).coerceAtLeast(1)
        val stripY = ((bottom - top) / 12).coerceAtLeast(1)
        val allSidesVisible = (left..left + stripX).any { isRed(it, centerY) } &&
            (right - stripX..right).any { isRed(it, centerY) } &&
            (top..top + stripY).any { isRed(centerX, it) } &&
            (bottom - stripY..bottom).any { isRed(centerX, it) }
        return if (allSidesVisible) null else "at least one edge was cropped in $actual"
    }

    private fun screenBounds(view: View): Rect {
        val point = IntArray(2)
        view.getLocationOnScreen(point)
        return Rect(point[0], point[1], point[0] + view.width, point[1] + view.height)
    }
}
